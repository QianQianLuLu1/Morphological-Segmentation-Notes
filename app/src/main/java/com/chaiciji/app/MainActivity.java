package com.chaiciji.app;

import android.animation.*;
import android.content.*;
import android.graphics.*;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.view.animation.*;
import android.widget.*;
import androidx.activity.BackEventCompat;
import androidx.activity.ComponentActivity;
import androidx.activity.OnBackPressedCallback;
import androidx.core.view.OneShotPreDrawListener;
import java.util.*;
import java.util.function.IntConsumer;
import static android.view.Gravity.*;
import static com.chaiciji.app.Ui.*;
import static com.chaiciji.app.Rules.*;
import static com.chaiciji.app.Store.*;
import static com.chaiciji.app.HapticPolicy.Cue;

public final class MainActivity extends ComponentActivity {
    Ui u;
    FrameLayout root;
    private Glass.Source pages;
    private Glass.Paper paper;
    private ChoiceBar navigation;
    private View bottomFade;
    private PageMotion pageMotion;
    private KeyboardMotion keyboard;
    private boolean returning;
    private int lastTab=-1;
    SharedPreferences prefs;
    Store app;
    State state;
    int tab,mode,pool,book;
    int scope(){return book>=Books.FIRST_CUSTOM?0:book;}
    Album collection(){return state.album(scope());}
    Card collectedWord(int id){return scope()==0?state.card(id):state.dictionary.card(id);}
    String bookName(){return WordIndex.NAMES[scope()];}
    boolean inCollection(Card c){
        return scope()==0?c.level>0:state.dictionary.contains(scope(),c.id);
    }
    View bookSwitch(){
        LinearLayout picker=dropdown(bookName(),this::chooseCollection,AQUA);
        picker.setContentDescription("切换词书，当前"+bookName());return picker;
    }
    void chooseCollection(){
        pick("切换词书",WordIndex.NAMES,scope(),i->{
            if(book!=i){book=i;selectTab(tab);}
        });
    }
    void openBook(int id){book=id;selectTab(1);}
    private int startupBook(){
        int selected=prefs.getInt("startup",-1);
        if(selected>0 && state.books.get(selected)==null){
            prefs.edit().remove("startup").apply();selected=-1;
        }
        if(selected>=0)return selected;
        int first=prefs.getInt("firstBook",0);
        return state.hasRating || first<0 || first>=Books.FIRST_CUSTOM?state.lastBook:first;
    }
    private void openHome(){
        int start=prefs.getInt("startup",-1);
        book=startupBook();
        if(start==-2){
            int drawn=prefs.getInt("drawBook",scope());
            book=drawn>=0 && drawn<Books.FIRST_CUSTOM?drawn:0;
            if(collection().active!=null)resumeCard();else selectTab(0);
        }else selectTab(1);
    }
    boolean busy,animating;
    private Runnable backAction;
    private Runnable pendingFlip;
    @androidx.annotation.VisibleForTesting ValueAnimator motion;
    Screens screens;
    private WelcomePage welcome;
    private static final String PAGE_STATE="com.chaiciji.app.page";
    private Bundle restoringPage,restoringReading;
    private boolean launching;
    ReadAlong readAlong;
    private TextView homeTip;
    private final Handler main=new Handler(Looper.getMainLooper());
    private final android.database.ContentObserver animationScale=new android.database.ContentObserver(main){
        @Override public void onChange(boolean selfChange){motionPreferenceChanged();}
    };
    private boolean visible,stageActive,openStudy;
    final StudyTime.Stopwatch studyClock=new StudyTime.Stopwatch();
    void startTiming(boolean freshPage){
        studyClock.cancel();
        if(freshPage && visible && hasWindowFocus())studyClock.begin(SystemClock.elapsedRealtime());
    }
    long studyElapsed(){
        if(!visible || !hasWindowFocus())studyClock.cancel();
        return studyClock.finish(SystemClock.elapsedRealtime());
    }
    @Override public void onWindowFocusChanged(boolean focused){
        super.onWindowFocusChanged(focused);
        if(!focused)studyClock.cancel();
    }
    private long folderRevision;
    private final Runnable settleDisplay=()->{stageActive=false;highFps(false);};
    private void sealFrameRate(boolean pressed){
        main.removeCallbacks(settleDisplay);
        if(reduced() || !visible){settleDisplay.run();return;}
        if(!stageActive){stageActive=true;highFps(true);}
        if(!pressed)main.postDelayed(settleDisplay,PackStage.IDLE_MS+80);
    }
    private int selectedPack=-1;
    private PackStage currentSeal,currentGlow;
    private WordSheet revealed,prepared;
    // Build at most one unattached paper face between turns. It has no parent,
    // cannot receive touch or accessibility focus, and makes no storage changes.
    private void prepareNext(WordSheet current,Pack pack){
        if(pack.shown>=pack.count || reduced())return;
        int expectedMode=mode;
        main.postDelayed(()->{
            if(!visible || busy || animating || revealed!=current || mode!=expectedMode
                    || !current.isAttachedToWindow() || current.getWidth()<1 || current.getHeight()<1)return;
            WordSheet next=WordSheet.draw(u,collectedWord(pack.ids[pack.shown]),expectedMode,scope()!=0);
            next.measure(View.MeasureSpec.makeMeasureSpec(current.getWidth(),View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(current.getHeight(),View.MeasureSpec.EXACTLY));
            next.layout(0,0,current.getWidth(),current.getHeight());
            prepared=next;
        },96);
    }
    private final Runnable tick=new Runnable(){
        @Override public void run(){
            if(!visible)return;
            if(state!=null && !busy && !animating){
                if(folderRevision!=FolderSync.revision()){
                    folderRevision=FolderSync.revision();
                    if(u.modal!=null && u.modal.isShowing())u.modal.dismiss();
                    update(null,ignored->{selectTab(tab);toast("已合并文件夹中的学习记录");});
                }else if(state.learning.date!=Learning.day(System.currentTimeMillis()) && (backAction==null || screens.dated())){
                    update(null,ignored->{
                        if(homeTip!=null)homeTip.setText(progressLabel());
                        screens.newDay();
                    });
                }else if(tab==1 && book==0 && backAction==null)screens.refreshCounts();
                else screens.tick();
            }
            main.postDelayed(this,15000);
        }
    };
    @Override protected void onCreate(Bundle instance) {
        super.onCreate(instance);
        restoringPage=instance==null?null:instance.getBundle(PAGE_STATE);
        launching=instance==null;
        app=(Store)getApplication();
        folderRevision=FolderSync.revision();
        openStudy=instance==null?Reminders.OPEN.equals(getIntent().getAction()):instance.getBoolean("openStudy");
        prefs=getSharedPreferences("preferences",MODE_PRIVATE);
        mode=prefs.getInt("mode",0);pool=prefs.getInt("pool",0);
        root=new FrameLayout(this);
        u=new Ui(this,root);screens=new Screens(this);readAlong=new ReadAlong(this);
        getWindow().setDecorFitsSystemWindows(false);
        getWindow().setNavigationBarContrastEnforced(false);
        keyboard=new KeyboardMotion(u);
        root.setWindowInsetsAnimationCallback(keyboard);
        FrameLayout window=new FrameLayout(this);
        window.setBackgroundColor(u.colors.paper);
        root.setOnApplyWindowInsetsListener((v,insets)->{
            android.graphics.Insets s=insets.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout()|WindowInsets.Type.ime());
            v.setPadding(s.left,s.top,s.right,s.bottom);return insets;
        });
        setContentView(window);
        int bars=WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS|WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
        getWindow().getInsetsController().setSystemBarsAppearance(u.colors.night?0:bars,bars);
        u.glass.ambient=new Glass.Source(this);
        paper=new Glass.Paper(this,u.colors);
        u.glass.ambient.addView(paper,new FrameLayout.LayoutParams(MATCH,MATCH));
        window.addView(u.glass.ambient,new FrameLayout.LayoutParams(MATCH,MATCH));
        window.addView(root,new FrameLayout.LayoutParams(MATCH,MATCH));
        pages=new Glass.Source(this);
        pageMotion=new PageMotion(u,pages);
        root.addView(pages,new FrameLayout.LayoutParams(MATCH,MATCH));
        bottomFade=new View(this);
        bottomFade.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        bottomFade.setBackground(new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{Glass.alpha(u.colors.paper,0),Glass.alpha(u.colors.paper,72),Glass.alpha(u.colors.paper,232)}));
        root.addView(bottomFade,new FrameLayout.LayoutParams(MATCH,u.dp(96),BOTTOM));
        bottomFade.setVisibility(View.GONE);
        boolean rail=u.wide();
        navigation=new ChoiceBar(u,new String[]{"抽卡","学习","图鉴","我的"},0,this::selectTab,pages,rail);
        FrameLayout.LayoutParams navSize=rail?new FrameLayout.LayoutParams(u.dp(64),MATCH,START):
                new FrameLayout.LayoutParams(MATCH,u.dp(66),BOTTOM);
        if(rail)navSize.setMargins(u.dp(8),u.dp(12),0,u.dp(12));
        else navSize.setMargins(u.dp(14),0,u.dp(14),u.dp(9));
        navigation.setVisibility(View.GONE);root.addView(navigation,navSize);
        getOnBackPressedDispatcher().addCallback(this,new OnBackPressedCallback(true) {
            @Override public void handleOnBackStarted(BackEventCompat event){
                if(!busy && !animating && (backAction!=null || tab!=homeTab()))pageMotion.begin(event);
            }
            @Override public void handleOnBackProgressed(BackEventCompat event){pageMotion.drag(event);}
            @Override public void handleOnBackCancelled(){pageMotion.cancelBack();}
            @Override public void handleOnBackPressed(){back();}
        });
        LinearLayout loading=u.placeholder(BOOK,"正在打开本地词库…");
        pages.addView(loading,new FrameLayout.LayoutParams(MATCH,MATCH));
        Motion.enter(u,loading,0,5,170,110);
        update(null,ignored->{
            Bundle saved=restoringPage;
            restoringPage=null;
            if(prefs.getBoolean("welcomePending",false)){
                openStudy=false;
                welcome=new WelcomePage(this);
                welcome.show(saved);
                return;
            }
            if(openStudy)return;
            if(saved==null || saved.getBoolean("starting")){openHome();return;}
            restoringReading=saved.getBundle("reading");
            book=saved.getInt("activeBook");
            if(book!=0 && state.books.get(book)==null)book=0;
            int previous=saved.getInt("tab",0);
            int selection=saved.getInt("selected",-1);
            if(collection().active!=null && previous==0 && selection<0 && !saved.containsKey("route")) {
                card(null,false,false,saved,-1);
            }
            else if(previous==0 && selection>=0) {
                sealed(selection);
                if(currentSeal!=null)currentSeal.restoreFront(saved.getFloat("front",0));
            }else if(!screens.restore(saved,previous)) selectTab(previous);
            else pageMotion.restoreDetail(saved);
        });
    }
    @Override protected void onNewIntent(Intent intent){
        super.onNewIntent(intent);
        if(!Reminders.OPEN.equals(intent.getAction()))return;
        openStudy=true;
        if(welcome!=null)openStudy=false;
        else if(!busy && state!=null)showStudy();
    }
    private void showStudy(){
        openStudy=false;
        finishMotion();
        if(u.modal!=null && u.modal.isShowing())u.modal.dismiss();
        openBook(startupBook());
    }
    @Override protected void onSaveInstanceState(Bundle instance){
        // A resize can recreate the loading activity before its store callback.
        // Forward the original page until it is actually displayed. Android and
        // AndroidX save their own window and registry state separately.
        Bundle page=restoringPage;
        if(page==null){
            page=new Bundle();
            savePage(page);
        }
        instance.putBundle(PAGE_STATE,page);
        instance.putBoolean("openStudy",openStudy);
        super.onSaveInstanceState(instance);
    }
    private void savePage(Bundle out){
        out.putBoolean("starting",state==null || welcome!=null);
        if(welcome!=null)welcome.save(out);
        out.putInt("tab",tab);
        out.putInt("activeBook",book);
        if(currentSeal!=null && !busy){
            out.putInt("selected",selectedPack);
            out.putFloat("front",currentSeal.tearProgress());
        }
        if(revealed!=null) {
            out.putInt("revealed",revealed.w.id);
            out.putBoolean("openAnswer",revealed.answered);
            out.putBoolean("openHint",revealed.hint);
        }
        screens.save(out);
        pageMotion.saveDetail(out);
        WordSheet sheet=pages.findViewById(R.id.reading_card);
        if(sheet!=null)out.putBundle("reading",sheet.saveReading());
        else if(restoringReading!=null)out.putBundle("reading",restoringReading);
    }
    Bundle takeReading(){
        Bundle saved=restoringReading;restoringReading=null;
        return saved;
    }
    @Override protected void onResume(){
        app.foreground=true;
        super.onResume();visible=true;u.haptics.resume();u.speech.resume();
        if(Reminders.enabled(this) && Reminders.scheduled(this)!=Reminders.allowed(this))Reminders.schedule(this);
        screens.reminder.refresh();
        getContentResolver().registerContentObserver(Settings.Global.getUriFor(
                Settings.Global.ANIMATOR_DURATION_SCALE),false,animationScale);
        motionPreferenceChanged();tick.run();
    }
    @Override protected void onPause(){
        studyClock.cancel();
        app.foreground=false;
        getContentResolver().unregisterContentObserver(animationScale);
        pendingLearningReward="";
        visible=false;readAlong.pause();u.haptics.pause();u.speech.pause();main.removeCallbacks(tick);highFps(false);
        finishMotion();
        settleContent();
        super.onPause();
    }
    void motionPreferenceChanged(){
        u.glass.durationScale=Settings.Global.getFloat(getContentResolver(),
                Settings.Global.ANIMATOR_DURATION_SCALE,1);
        boolean quiet=reduced();
        if(currentSeal!=null){currentSeal.reduceMotion(quiet);sealFrameRate(false);}
        if(currentGlow!=null)currentGlow.reduceMotion(quiet);
        if(quiet){
            finishMotion();
            main.removeCallbacks(settleDisplay);
            settleDisplay.run();
            settleContent();
            if(u.modal!=null)u.modal.getWindow().setWindowAnimations(0);
        }else highFps(stageActive);
    }
    private void settleContent(){
        keyboard.finish();
        if(hidingMessage)clearMessage();
        Motion.settleTree(root);
        if(u.modal!=null)Motion.settleTree(u.modal.getWindow().getDecorView());
    }
    private void finishMotion(){
        pageMotion.finish();u.glass.finishChanges();paper.settle();
        if(pendingFlip!=null){
            main.removeCallbacks(pendingFlip);pendingFlip.run();
        }
        if(motion!=null)motion.end();
        navigation.display(lastTab>=0 && backAction==null,false);
        navigation.settle();
    }
    @Override protected void onDestroy(){
        readAlong.close();u.haptics.close();u.speech.close();
        if(u.modal!=null)u.modal.dismiss();
        main.removeCallbacksAndMessages(null);super.onDestroy();
    }
    void ensureBook(){
        if(book>0 && state.books.get(book)==null)book=0;
        int fixed=prefs.getInt("startup",-1);
        if(fixed>0 && state.books.get(fixed)==null)prefs.edit().remove("startup").apply();
    }
    private String pendingLearningReward="";
    void update(Store.Action work,IntConsumer done){
        update(work,done,work!=null);
    }
    void update(Store.Action work,IntConsumer done,boolean userAction){
        update(work,done,userAction,false);
    }
    // Only grading or saving a study plan can announce a new check-in. Restoring
    // and syncing already-earned dates only refresh the visible progress.
    void updateLearning(Store.Action work,IntConsumer done){
        update(work,done,true,true);
    }
    private void update(Store.Action work,IntConsumer done,boolean userAction,boolean checkIn){
        if(busy)return;
        int session=u.haptics.session();
        busy=true;
        app.update(work,s->{
            if(isDestroyed()||isFinishing())return;
            State before=state;
            busy=false;state=s;folderRevision=FolderSync.revision();
            ensureBook();
            done.accept(session);
            // Some saved quizzes fetch the committed answers before they create a face.
            if(!busy)restoringReading=null;
            if(openStudy && !busy)showStudy();
            if(before!=null && userAction && visible){
                Rewards previous=before.album(scope()).rewards,now=collection().rewards;
                int medals=now.badges()-previous.badges();
                String label=now.gold>previous.gold?"解锁金卡":now.flash>previous.flash?"解锁闪卡":"";
                if(medals>0)label+=(label.isEmpty()?"":"  ·  ")+"获得 "+medals+" 枚勋章";
                if(checkIn)label=WeeklyGoal.feedback(before.learning,state.learning,WeeklyGoal.target(this),label);
                // The last CET grade immediately opens the quiz in another
                // update. Its page transition would clear a banner shown now.
                if(checkIn && busy)pendingLearningReward=label;
                else if(!label.isEmpty())reward(label);
            }
            if(!busy && !pendingLearningReward.isEmpty()){
                if(visible)reward(pendingLearningReward);
                pendingLearningReward="";
            }
        },e->{
            if(isDestroyed()||isFinishing())return;
            pendingLearningReward="";
            busy=false;returning=false;pageMotion.cancelBack();
            String reason=e instanceof Store.CatalogException?
                    "词库与已有卡号不匹配，更新已撤销。学习记录已保留，请使用兼容的词库版本重试。":
                    e instanceof Learning.HistoryException?
                    "旧版学习记录中存在无效的评分或复习安排，升级已撤销。原记录已保留，请勿卸载或清除数据。":
                    "请检查设备的可用空间，再试一次。已有学习记录会保留。";
            new Popups(u,"本地读写未完成",userAction && u.haptics.current(session)?Cue.WARNING:null).message(
                    reason,
                    "重试",()->update(work,done,userAction,checkIn),"返回",()->{if(state==null)finish();else if(welcome==null)selectTab(0);},false);
        });
    }
    private LinearLayout banner;
    private TextView message;
    private Icon badge;
    private boolean hidingMessage;
    private void clearMessage(){
        if(banner==null)return;
        main.removeCallbacks(hideMessage);
        Motion.finishEffect(banner);banner.animate().cancel();root.removeView(banner);
        hidingMessage=false;banner=null;message=null;badge=null;
    }
    private final Runnable hideMessage=()->{
        View current=banner;
        if(current==null)return;
        if(reduced() || !visible){clearMessage();return;}
        hidingMessage=true;
        Motion.finishEffect(current);
        float alpha=current.getAlpha(),y=current.getTranslationY();
        Motion.tween(u,current,MotionSpec.Channel.OVERLAY,MotionSpec.MODAL_OUT_MS,0,Motion.EXIT,
                ()->{if(current==banner)clearMessage();},
                t->{current.setAlpha(alpha*(1-t));current.setTranslationY(y+u.dp(6)*t);});
    };
    void toast(String s){notice(s,false);}
    void reward(String s){notice(s,true);}
    private void notice(String s,boolean earned){
        main.removeCallbacks(hideMessage);
        if(banner!=null){
            if(hidingMessage){hidingMessage=false;Motion.rest(banner);}
            Motion.text(u,message,s);
        }else{
            banner=u.row();u.pad(banner,19,12);
            badge=u.add(banner,u.icon(SPARK,SUN),21,21);
            badge.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            message=u.add(banner,u.mid(s,14,WHITE,true),WRAP,WRAP);
            message.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
            u.glass.finish(banner,24,INK);banner.setElevation(u.dp(10));
            FrameLayout.LayoutParams size=new FrameLayout.LayoutParams(WRAP,WRAP,BOTTOM|CENTER_HORIZONTAL);
            size.setMargins(u.dp(12),0,u.dp(12),u.dp(u.wide()?24:backAction==null?90:78));
            root.addView(banner,size);Motion.enter(u,banner,0,7,Motion.RELEASE,0);
        }
        badge.setVisibility(earned?View.VISIBLE:View.GONE);
        message.setPadding(earned?u.dp(8):0,0,0,0);
        if(earned)Motion.mark(u,badge,64);
        android.view.accessibility.AccessibilityManager manager=getSystemService(android.view.accessibility.AccessibilityManager.class);
        main.postDelayed(hideMessage,manager.getRecommendedTimeoutMillis(1850,android.view.accessibility.AccessibilityManager.FLAG_CONTENT_TEXT));
    }
    boolean reduced(){return u.glass.reduced();}
    private void highFps(boolean active) {
        Display screen=getDisplay();if(screen==null)return;
        Display.Mode current=screen.getMode();float best=0;int id=0;
        for(Display.Mode m:screen.getSupportedModes()){
            if(m.getPhysicalWidth()==current.getPhysicalWidth() && m.getPhysicalHeight()==current.getPhysicalHeight() &&
                betterRate(best,m.getRefreshRate())) {best=m.getRefreshRate();id=m.getModeId();}
        }
        WindowManager.LayoutParams a=getWindow().getAttributes();
        boolean faster=active&&best>=89;
        int next=faster?id:0;
        if(a.preferredDisplayModeId!=next){
            a.preferredDisplayModeId=next;a.preferredRefreshRate=faster?best:0;getWindow().setAttributes(a);
        }
    }
    private int homeTab(){return prefs.getInt("startup",-1)==-2?0:1;}
    void back(){
        if(busy||animating){pageMotion.cancelBack();return;}
        if(backAction!=null){returning=true;backAction.run();}
        else if(tab!=homeTab())selectTab(homeTab());
        else moveTaskToBack(true);
    }
    void selectTab(int index){
        if(busy||animating)return;
        welcome=null;
        tab=index;
        switch(index){
            case 0:prefs.edit().putInt("drawBook",scope()).apply();sealed(0);break;
            case 1:if(book>0 && state.books.get(book)!=null)screens.books.open(book);else screens.study();break;
            case 2:screens.album();break;
            case 3:screens.profile();break;
        }
    }
    void openTab(int index){
        if(busy || animating || (tab==index && backAction==null))return;
        selectTab(index);
        u.pageFeedback(Cue.SELECT);
    }
    @Override public boolean dispatchTouchEvent(MotionEvent e){
        if(e.getActionMasked()==MotionEvent.ACTION_DOWN && pageMotion!=null)pageMotion.flight.finish();
        return super.dispatchTouchEvent(e);
    }
    void page(View body,Runnable back,boolean tabs){page(body,back,tabs,null,null);}
    void page(View body,Runnable back,boolean tabs,View origin,View sheet){
        keyboard.finish();
        readAlong.close();u.speech.stop();
        homeTip=null;
        main.removeCallbacks(settleDisplay);
        boolean flip="flip".equals(body.getTag()),pack="pack".equals(body.getTag());
        stageActive=(pack||flip)&&!reduced();
        highFps(visible && stageActive);
        currentSeal=null;currentGlow=null;selectedPack=-1;revealed=null;prepared=null;
        clearMessage();
        screens.pageChanged();
        boolean wasTab=lastTab!=-1 && backAction==null;
        backAction=back;
        boolean rail=tabs && u.wide();
        boolean switchTab=tabs && wasTab && lastTab!=tab;
        boolean leave=returning || (tabs && !wasTab);
        returning=false;
        boolean transition=visible && lastTab>=0 && !reduced();
        View old=pages.getChildAt(0);
        boolean sameFoil=old!=null && "pack".equals(old.getTag()) && (pack || flip);
        boolean refresh=tabs && wasTab && lastTab==tab || "replace".equals(body.getTag()) ||
                old!=null && "wait".equals(old.getTag());
        PageMotion.Kind kind=sameFoil?PageMotion.Kind.FOIL:flip?PageMotion.Kind.FLIP:
                "wait".equals(body.getTag())?PageMotion.Kind.WAIT:
                switchTab?PageMotion.Kind.TAB:leave?PageMotion.Kind.CLOSE:refresh?PageMotion.Kind.REPLACE:PageMotion.Kind.OPEN;
        paper.accent(tab==0 ? poolAccent() : tab==1?0xff85dfc9:tab==2?0xffabcff2:0xff99e6cc,transition);
        // The home pack and the landscape rail never overlap. Sample the
        // ambient layer directly there, avoiding a second draw of the active pack.
        boolean overlap=tabs && !rail && tab!=0;
        pages.setCapture(overlap);
        FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams(MATCH,MATCH);
        if(rail)lp.leftMargin=u.dp(79);
        else if(tabs && tab==0)lp.bottomMargin=u.dp(78);
        pageMotion.replace(body,lp,kind,tab>lastTab?1:-1,transition,origin,sheet);
        if(launching && visible && !reduced() && !pack && !flip && !animating){
            body.setAlpha(.58f);body.setTranslationY(u.dp(7));
            Motion.tween(u,body,MotionSpec.Channel.SURFACE,Motion.SWAP,0,Motion.TRAVEL,
                    t->{body.setAlpha(.58f+.42f*t);body.setTranslationY(u.dp(7)*(1-t));});
        }
        launching=false;
        u.currentPage=body;
        if(overlap && bottomFade.getVisibility()!=View.VISIBLE && transition)
            Motion.enter(u,bottomFade,0,0,Motion.SWAP,0);
        bottomFade.setVisibility(overlap?View.VISIBLE:View.GONE);
        if(tabs){
            navigation.backdrop(overlap?pages:u.glass.ambient);
            navigation.display(true,!wasTab && visible);
            navigation.select(tab,switchTab);
        }else navigation.display(false,transition && wasTab);
        lastTab=tab;
    }
    LinearLayout bar(String title,boolean child,View tool){
        return bar(u.fitStart(title,13,child?21:27,INK,true),child,tool);
    }
    LinearLayout bar(TextView text,boolean child,View tool){
        LinearLayout line=u.row();u.pad(line,u.narrowSide()?12:20,0);
        if(child){u.add(line,u.tool(BACK,"返回",()->{
            boolean accepted=!busy && !animating && backAction!=null;
            back();
            if(accepted)u.pageFeedback(Cue.SELECT);
        }),42,42);u.gap(line,u.narrowSide()?6:12);}
        text.setEllipsize(android.text.TextUtils.TruncateAt.END);
        if(tool!=null)text.setPadding(0,0,u.dp(8),0);
        u.add(line,text,0,MATCH,1);
        if(tool!=null)line.addView(tool,new LinearLayout.LayoutParams(WRAP, u.dp(42)));
        return line;
    }
    void pick(String title,String[] values,int selected,IntConsumer run){
        new Popups(u,title).choices(values,selected,run);
    }
    void chooseMode(Runnable done){
        pick("学习模式",new String[]{"入门　完整释义 · 短间隔","进阶　遮挡释义 · 适中间隔","挑战　自主回想 · 长间隔"},mode,
            i->{if(mode!=i){mode=i;prefs.edit().putInt("mode",i).apply();done.run();}});
    }
    LinearLayout dropdown(String name,Runnable run,int bg){
        return dropdown(u.fit(name,10,14,INK,true),run,bg);
    }
    LinearLayout dropdown(TextView label,Runnable run,int bg){
        boolean narrow=u.narrowSide();
        LinearLayout row=u.row();u.pad(row,narrow?8:13,0);row.setGravity(CENTER);
        u.glass.control(row,15,bg);
        u.add(row,label,WRAP,MATCH,1);u.gap(row,narrow?3:6);
        Icon arrow=u.add(row,u.icon(DOWN,INK),narrow?13:15,15);
        u.click(row,15,()->{
            if(busy || animating)return;
            run.run();
            if(u.modal!=null && u.modal.isShowing()){
                Motion.rotate(u,arrow,true);
                u.modal.getWindow().getDecorView().addOnAttachStateChangeListener(new View.OnAttachStateChangeListener(){
                    @Override public void onViewAttachedToWindow(View view){}
                    @Override public void onViewDetachedFromWindow(View view){
                        view.removeOnAttachStateChangeListener(this);
                        Motion.rotate(u,arrow,false);
                    }
                });
            }
        });
        return row;
    }
    private LinearLayout drawButton(String label,int type,int color,Runnable tap) {
        LinearLayout raised=u.col();raised.setBackground(u.shape(INK,20));
        u.pad(raised,2,2);
        LinearLayout top=u.row();top.setGravity(CENTER);u.glass.control(top,18,u.colors.action(color));
        int labelColor=u.colors.actionText(color,INK);
        boolean narrow=u.narrowSide();
        u.pad(top,narrow?6:11,0);
        u.add(top,u.icon(type,labelColor),narrow?19:25,narrow?19:25);u.gap(top,narrow?4:7);
        u.add(top,u.fit(label,10,narrow?16:19,labelColor,true),narrow?0:WRAP,MATCH,narrow?1:0);
        u.add(raised,top,MATCH,55);
        raised.setOnClickListener(v->{
            if(!u.onPage(v))return;
            View previous=u.currentPage;
            tap.run();
            if(previous!=u.currentPage)u.pageFeedback(Cue.SELECT);
        });raised.setFocusable(true);
        Motion.bind(u,raised,20,top);
        return raised;
    }
    private int wrapper(){return scope()==0?pool:2+scope();}
    private int poolAccent(){
        switch(scope()){
            case 1:return 0xffffbba7;
            case 2:return 0xffa8cbff;
            case 3:return 0xffc3b3ff;
            case 4:return 0xffffdf86;
            default:return pool==1?BLUE:pool==2?LILAC:MINT;
        }
    }
    private String progressLabel(){
        if(scope()!=0)return "已收集 "+collection().owned()+" / "+collection().cards.size()+"    ·    "+BookPages.progress(state.books.get(scope()));
        Learning.Overview o=state.learning;
        String task=o.achieved?"今日已打卡":o.reviewing()?"考前复习中":o.required==0?"新词已学完":"今日新词 "+o.fresh+" / "+o.required;
        return "已收集 "+state.owned+" / "+state.cards.length+"    ·    "+task;
    }
    private void sealed(int selected){
        if(collection().active!=null && selected>0){resumeCard();return;}
        tab=0;
        boolean home=selected==0;
        boolean pending=collection().active!=null;
        boolean wide=u.wide();
        int count=pending?collection().active.count:home?1:selected;
        LinearLayout body=u.col();
        if(home) {
            boolean narrow=u.narrowSide();
            int inset=narrow?12:22;
            LinearLayout head=u.row();u.pad(head,inset,0);
            TextView wordmark=u.txt("拆词记",narrow?22:28,INK,true);
            u.add(head,wordmark,WRAP,MATCH);u.gap(head,narrow?6:9);
            LinearLayout selector=dropdown(bookName(),this::chooseCollection,AQUA);
            selector.setContentDescription("切换抽卡词书，当前"+bookName());
            u.add(head,selector,94,41);u.grow(head);
            u.add(head,u.tool(HISTORY,"抽卡记录",screens::history),42,42);
            u.add(body,head,MATCH,narrow?60:70);
            LinearLayout filter=u.row();u.pad(filter,inset,0);
            if(scope()==0){
                u.add(filter,u.segment(POOLS,pool,i->{
                    pool=i;prefs.edit().putInt("pool",i).apply();paper.accent(poolAccent(),!reduced());
                    if(!pending && currentSeal!=null)currentSeal.changePool(i);
                }),0,44,1);
                u.gap(filter,narrow?8:13);
                TextView label=u.fit(MODES[mode],10,14,INK,true);
                LinearLayout picker=dropdown(label,()->chooseMode(()->Motion.text(u,label,MODES[mode])),WHITE);
                u.add(filter,picker,WRAP,44);
            }else{
                u.add(filter,u.fitStart(bookName()+"词书  ·  独立收藏",10,16,INK,true),0,44,1);
                u.add(filter,u.button("去学习",WHITE,TEAL,()->openTab(1)),86,41);
            }
            u.add(body,filter,MATCH,50);
            LinearLayout preference=u.row();u.pad(preference,inset,0);
            screens.drawPreference(preference);
            u.add(body,preference,MATCH,48);
        } else {
            u.add(body,bar(count==1?"单抽":"五连抽",true,u.chip(scope()==0?POOLS[pool]+" · "+MODES[mode]:bookName()+" · 词卡",AQUA,TEAL)),MATCH,66);
        }
        TextView tip=u.fit("",8,14,SUB,true);
        FrameLayout frame=new FrameLayout(this);
        PackStage hero=new PackStage(this,pending && scope()==0?collection().active.pool:wrapper(),count,reduced(),new PackStage.Listener(){
            @Override public void notch(){
                if(!busy && currentSeal==frame.getChildAt(0))u.haptics.fire(Cue.TICK);
            }
            @Override public void torn(){
                if(busy)return;
                if(collection().active!=null){resumeCard();u.pageFeedback(Cue.SELECT);return;}
                if(!reduced())u.haptics.fire(Cue.CONFIRM);
                int selectedPool=pool, selectedMode=mode,volume=scope();
                update(db->{if(volume==0)db.open(selectedPool,count,selectedMode);else Album.open(db,volume,count);},session->{
                    PackStage old=(PackStage)frame.getChildAt(0);
                    frame.removeView(old);card(old,true,true,null,session);
                });
            }
            @Override public void hint(boolean partial){
                Motion.text(u,tip,partial?"撕痕已保留，接着划到右端":"从卡包左侧的黄色箭头开始");
                if(!partial && !busy && currentSeal==frame.getChildAt(0))u.haptics.fire(Cue.HINT);
            }
            @Override public void active(boolean pressed){sealFrameRate(pressed);}
        });
        hero.launchFrom(currentSeal);
        frame.addView(hero,new FrameLayout.LayoutParams(MATCH,MATCH));
        if(wide)u.gap(body,home?16:22);
        else u.add(body,frame,MATCH,0,1);
        if(home){
            tip.setText(pending?"上次拆卡尚未完成":progressLabel());
            if(!pending)u.click(tip,12,()->openTab(1));
            u.add(body,tip,MATCH,31);u.gap(body,12);
            LinearLayout controls=u.row();u.pad(controls,u.narrowSide()?12:22,0);
            if(pending)u.add(controls,drawButton("继续拆卡  "+collection().active.shown+" / "+collection().active.count,STACK,MINT,this::resumeCard),MATCH,62);
            else {
                u.add(controls,drawButton("单抽",CARD,MINT,()->sealed(1)),0,62,1);
                u.gap(controls,u.narrowSide()?9:14);
                u.add(controls,drawButton("五连抽",STACK,SUN,()->sealed(5)),0,62,1.11f);
            }
            u.add(body,controls,MATCH,64);u.gap(body,wide?12:19);
            if(lastTab<0 && !reduced()){
                Motion.enter(u,tip,0,4,228,50);
                Motion.enter(u,controls,0,10,265,72);
            }
        }else{
            u.add(body,u.mid("沿虚线向右撕开",23,INK,true),MATCH,42);
            tip.setText(count==5?"一包五张，逐张揭晓":"松手后可以继续撕");
            u.add(body,tip,MATCH,34);
            u.gap(body,38);
        }
        View layout=wide?u.split(frame,body,home?365:315,false):body;
        if(currentSeal!=null && !reduced() && visible){
            currentSeal.setAlpha(0);
            for(int i=0;i<body.getChildCount();i++){
                View child=body.getChildAt(i);
                if(child!=frame && !(child instanceof Space))
                    Motion.enter(u,child,0,i==0?-6:7,Motion.SWAP,65);
            }
        }
        layout.setTag("pack");
        page(layout,home?null:()->selectTab(0),home);
        if(home && !pending)homeTip=tip;
        selectedPack=selected;currentSeal=hero;
        sealFrameRate(false);
    }
    void resumeCard(){tab=0;prefs.edit().putInt("drawBook",scope()).apply();card(null,false,false,null,-1);}
    private void card(PackStage prior,boolean animate,boolean first,Bundle restored,int session){
        tab=0;
        Pack pack=collection().active;
        if(pack==null){selectTab(0);return;}
        int volume=scope();
        Card word=collectedWord(pack.ids[pack.shown-1]);
        boolean wide=u.wide();
        LinearLayout body=u.col();
        LinearLayout header=bar(pack.count==1?"单抽":("五连抽   "+pack.shown+" / 5"),true,
                volume==0?dropdown(MODES[mode],()->{if(!animating&&!busy)chooseMode(this::resumeCard);},WHITE):u.chip(bookName(),AQUA,TEAL));
        u.add(body,header,MATCH,u.compact()?54:68);
        PackStage glow=prior==null?new PackStage(this,volume==0?pack.pool:wrapper(),0,reduced(),null):prior;
        FrameLayout shell=new FrameLayout(this);shell.setCameraDistance(8200*u.density);
        Motion.FoilSweep sweep=new Motion.FoilSweep(u,word.tier);
        Motion.Deck deck=new Motion.Deck(u,pack.count-pack.shown);
        CardTurn turn=new CardTurn(first,word.tier);
        boolean play=animate && visible && !reduced();
        turn.sample(play?0:1);
        FrameLayout scene=new FrameLayout(this){
            @Override public boolean onInterceptTouchEvent(MotionEvent e) {
                return animating || super.onInterceptTouchEvent(e);
            }
            @Override protected void dispatchDraw(Canvas canvas){
                int save=0;
                if(first && !wide && !body.getClipChildren()){
                    save=canvas.save();
                    canvas.clipRect(0,0,getWidth(),body.getHeight()-getTop());
                }
                super.dispatchDraw(canvas);
                sweep.draw(canvas,shell);
                if(first)glow.foreground(canvas);
                if(save!=0)canvas.restoreToCount(save);
            }
            @Override protected boolean drawChild(Canvas canvas,View child,long drawingTime){
                if(child!=shell)return super.drawChild(canvas,child,drawingTime);
                deck.edges(canvas,shell,turn.deck);
                int save=first?glow.placeBack(canvas,shell,turn):0;
                boolean drawn=super.drawChild(canvas,child,drawingTime);
                if(save!=0)canvas.restoreToCount(save);
                return drawn;
            }
        };
        scene.setClipChildren(false);
        scene.addView(glow,new FrameLayout.LayoutParams(MATCH,MATCH));
        shell.setClipChildren(false);shell.setClipToPadding(false);
        FrameLayout.LayoutParams box=new FrameLayout.LayoutParams(MATCH,MATCH,CENTER);
        int side=u.dp(u.compact()?16:26), ends=u.dp(u.compact()?9:32);
        box.setMargins(side,ends,side,ends);
        shell.addView(WordSheet.back(u),new FrameLayout.LayoutParams(MATCH,MATCH));
        boolean same=restored!=null && restored.getInt("revealed")==word.id;
        boolean reuse=animate && !first && prepared!=null && prepared.w.id==word.id && prepared.mode==mode
                && prepared.display==WordSheet.drawDisplay(u);
        WordSheet cached=reuse?prepared:null;
        scene.addView(shell,box);
        if(wide)u.gap(body,16);else u.add(body,scene,MATCH,0,1);
        boolean repeated=collection().copies(word.id)>1;
        String note=volume!=0?bookName()+" · "+(state.books.get(volume).learned.containsKey(word.id)?"已学习":"优先待学"):!word.active?"已下架 · 暂停学习":
                state.modes.get(mode).containsKey(word.id)?"已加入"+MODES[mode]+"学习":"此模式尚未加入";
        String countLabel=(repeated?"累计获得 "+collection().copies(word.id)+" 次":"首次收集")+"  ·  ";
        TextView collected=u.fit(countLabel+note,10,14,TEAL,true);
        u.add(body,collected,MATCH,wide?48:u.compact()?27:34);
        LinearLayout actions=u.row();u.pad(actions,22,0);
        boolean last=pack.shown==pack.count;
        if(volume==0 && word.active && !state.modes.get(mode).containsKey(word.id)){
            u.add(actions,u.button("加入"+MODES[mode],AQUA,INK,()->{
                if(animating||busy || currentGlow!=glow)return;
                int m=mode;
                update(db->db.add(word.id,m),action->{
                    // Keep the open answer, hint and reading position on the current card.
                    actions.removeViews(0,2);
                    Motion.text(u,collected,getString(R.string.collected_mode,countLabel,MODES[m]));
                    if(currentGlow==glow && state.modes.get(m).containsKey(word.id) && u.haptics.current(action))
                        u.haptics.fire(Cue.SUCCESS);
                });
            }),0,54,1);
            u.gap(actions,10);
        }
        String advance=WordSheet.drawDisplay(u)==WordSheet.Display.PAIR?"下一个词":"下一张";
        u.add(actions,u.button(last?(pack.count==5?"本包一览":"收下卡片"):advance,INK,WHITE,()->{
            if(animating||busy || currentGlow!=glow)return;
            readAlong.close();u.speech.stop();
            int m=mode;
            if(!last && !reduced())highFps(true);
            update(db->{if(volume==0)db.advance(pack.id,pack.shown,m);else Album.advance(db,volume,pack.id,pack.shown);},action->{
                if(!last){
                    Pack next=collection().active;
                    boolean advanced=next!=null && next.id==pack.id && next.shown==pack.shown+1;
                    card(null,true,false,null,advanced?action:-1);
                }
                else if(pack.count==5)screens.summary(pack);
                else selectTab(0);
                if(last && collection().active==null && u.haptics.current(action))u.pageFeedback(Cue.CONFIRM);
            });
        }),0,54,1.5f);
        u.add(body,actions,MATCH,64);u.gap(body,u.compact()?8:18);
        View layout=wide?u.split(scene,body,315,false):body;
        if(animate && visible)layout.setTag("flip");
        if(play){
            Motion.enter(u,header,0,3,Motion.QUICK,70);
        }
        page(layout,()->selectTab(0),false);
        currentGlow=glow;
        Runnable attachFace=()->{
            if(currentGlow!=glow || revealed!=null)return;
            revealed=cached!=null?cached:WordSheet.draw(u,word,mode,volume!=0 || same && restored.getBoolean("openAnswer"));
            if(same && restored.getBoolean("openHint"))revealed.showHint();
            if(play)revealed.setVisibility(View.INVISIBLE);
            shell.addView(revealed,new FrameLayout.LayoutParams(MATCH,MATCH));
        };
        if(!play || !first)attachFace.run();
        if(!play){
            glow.reveal(word.tier,null);
            shell.getChildAt(0).setVisibility(View.GONE);
            if(animate && u.haptics.current(session))u.haptics.reveal(scope(),pack.id,pack.shown,word.tier);
            revealed.present(animate && !same);
            prepareNext(revealed,pack);
            return;
        }
        animating=true;
        // Let the pouch fall through the still-empty footer, up to the page boundary.
        if(first && !wide)body.setClipChildren(false);
        scene.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        actions.setVisibility(View.INVISIBLE);collected.setVisibility(View.INVISIBLE);
        View reverse=shell.getChildAt(0);
        shell.setVisibility(View.INVISIBLE);
        shell.setLayerType(View.LAYER_TYPE_HARDWARE,null);
        pendingFlip=()->{
            pendingFlip=null;
            if(!body.isAttachedToWindow() || currentGlow!=glow){animating=false;return;}
            attachFace.run();
            WordSheet paper=revealed;
            glow.reveal(word.tier,turn);
            main.postDelayed(settleDisplay,PackStage.REVEAL_MS+100);
            motion=ValueAnimator.ofFloat(0,1);
            motion.setDuration(turn.duration);
            motion.setInterpolator(new LinearInterpolator());
            motion.addUpdateListener(a->{
                float t=a.getAnimatedFraction();
                boolean alreadyFacing=turn.front;
                boolean inside=first && turn.extraction<1;
                turn.sample(t);
                if(first && glow.updateExit())scene.invalidate();
                shell.setVisibility(View.VISIBLE);
                if(!first)shell.setTranslationX(u.dp(4)*(1-turn.alpha));
                shell.setTranslationY(scene.getHeight()*turn.y);
                shell.setScaleX(turn.scale);shell.setScaleY(turn.scale);
                shell.setAlpha(turn.alpha);
                shell.setRotation(turn.rotation);
                if(turn.front && !alreadyFacing){
                    reverse.setVisibility(View.INVISIBLE);
                    paper.setVisibility(View.VISIBLE);
                    glow.turn();
                    if(u.haptics.current(session))u.haptics.reveal(scope(),pack.id,pack.shown,word.tier);
                }else if(inside && turn.extraction>=1 && u.haptics.current(session) && !reduced()){
                    u.haptics.fire(Cue.SELECT);
                }
                shell.setRotationY(turn.rotationY);
                sweep.progress(scene,t);
                if(deck.count>0 && turn.deck>0)scene.invalidate();
                if(turn.caption>0){
                    collected.setVisibility(View.VISIBLE);collected.setAlpha(turn.caption);
                    collected.setTranslationY(u.dp(5)*(1-turn.caption));
                }
                if(turn.actions>0){
                    actions.setVisibility(View.VISIBLE);actions.setAlpha(turn.actions);
                    actions.setTranslationY(u.dp(9)*(1-turn.actions));
                }
            });
            motion.addListener(new AnimatorListenerAdapter(){
                @Override public void onAnimationEnd(Animator a){
                    if(first && !wide)body.setClipChildren(true);
                    scene.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_AUTO);
                    shell.setLayerType(View.LAYER_TYPE_NONE,null);
                    actions.setVisibility(View.VISIBLE);collected.setVisibility(View.VISIBLE);
                    actions.setAlpha(1);collected.setAlpha(1);
                    actions.setTranslationY(0);collected.setTranslationY(0);
                    animating=false;motion=null;
                    paper.present(visible && !same);
                    prepareNext(paper,pack);
                }
            });
            if(!first && u.haptics.current(session) && !reduced())u.haptics.fire(Cue.SELECT);
            motion.start();
        };
        if(!first){main.post(pendingFlip);return;}
        // First lay out the wrapper. Record the back under the closed mask on
        // the next frame and prepare the text after that traversal. A pause
        // may have settled the turn synchronously before either callback.
        long earliest=SystemClock.uptimeMillis()+CardTurn.LEAD_MS;
        Runnable ready=pendingFlip;
        OneShotPreDrawListener.add(scene,()->{
            if(pendingFlip!=ready)return;
            main.postAtTime(ready,earliest);
            scene.postOnAnimation(()->{
                if(pendingFlip!=ready)return;
                shell.setVisibility(View.VISIBLE);
                main.post(attachFace);
            });
        });
    }
}
