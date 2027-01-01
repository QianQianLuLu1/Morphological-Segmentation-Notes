package com.chaiciji.app;

import android.content.*;
import android.graphics.*;
import android.text.TextUtils;
import android.view.*;
import android.widget.*;
import androidx.annotation.NonNull;
import androidx.core.view.OneShotPreDrawListener;
import androidx.recyclerview.widget.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.*;
import static android.view.Gravity.CENTER;
import static android.view.Gravity.CENTER_VERTICAL;
import static android.view.Gravity.END;
import static com.chaiciji.app.Ui.*;
import static com.chaiciji.app.Store.*;
import static com.chaiciji.app.Rules.*;
import static com.chaiciji.app.HapticPolicy.Cue;

final class Screens {
    final MainActivity a;
    final Ui u;
    private TextView dueCount,studyCount,reviewText,upcoming;
    private float lastCollection;
    final BitSet shownMedals=new BitSet();
    private RecyclerView album;
    private int albumAnchor,albumOffset;
    private RecyclerView list;
    private ScrollView reading;
    private android.os.Bundle listPositions=new android.os.Bundle();
    private int course,rarity,status,frequency;
    private boolean hasParts;
    String route;
    final StudyPages studyPages;
    final StudyHome dashboard;
    final ExamPages exam;
    final ReportPages reports;
    final PracticePages practice;
    final BackupPages backup;
    final SyncPages sync;
    final LookupPages lookup;
    final Topics topics;
    final BookPages books;
    final ReminderPage reminder;
    final GamePages games;
    final WeakPages weak;
    final DrillPages drills;
    final ScenePages scenes;
    private WordSheet currentSheet;
    private Pack lastPack;
    private int detailsId;
    private String detailsOrigin;
    private android.os.Bundle detailLocation;
    private SessionPage session;
    void pageChanged(){
        a.studyClock.cancel();
        session=null;
        dashboard.leaving();
        saveReading();
        reading=null;
        if(list!=null && list.isAttachedToWindow()){
            saveListPosition();list=null;
        }
        if(album!=null && album.isAttachedToWindow()){
            saveAlbumPosition();
            album=null;
        }
        if(dueCount!=null && dueCount.isAttachedToWindow()){
            dueCount=studyCount=reviewText=upcoming=null;
        }
        route=null;currentSheet=null;lastPack=null;detailsId=0;detailsOrigin=null;detailLocation=null;
    }
    void save(android.os.Bundle out){
        dashboard.save(out);reminder.save(out);games.save(out);weak.save(out);drills.save(out);scenes.save(out);sync.save(out);
        books.save(out);topics.save(out);lookup.save(out);practice.save(out);reports.save(out);studyPages.save(out);backup.save(out);exam.save(out);
        if(dailySession())out.putLong("sessionDay",a.state.learning.date);
        saveReading();
        saveListPosition();out.putBundle("listPositions",listPositions);
        if(route!=null)out.putString("route",route);
        if(currentSheet!=null){
            out.putInt("wordOnSheet",currentSheet.w.id);
            out.putInt("sheetMode",currentSheet.mode);
            out.putBoolean("answered",currentSheet.answered);
            out.putBoolean("hint",currentSheet.hint);
        }
        if(lastPack!=null)out.putIntArray("lastPack",lastPack.ids);
        if(detailsId!=0){
            out.putInt("details",detailsId);out.putString("detailsFrom",detailsOrigin);
        }
        if(detailLocation!=null)out.putBundle("detailLocation",detailLocation);
        saveAlbumPosition();
        out.putInt("albumAnchor",albumAnchor);
        out.putInt("albumOffset",albumOffset);
    }
    boolean restore(android.os.Bundle bundle,int tab){
        a.tab=tab;
        if(bundle.getBundle("listPositions")!=null)listPositions=bundle.getBundle("listPositions");
        albumAnchor=bundle.getInt("albumAnchor");
        albumOffset=bundle.getInt("albumOffset");
        int[] ids=bundle.getIntArray("lastPack");
        Pack pack=ids==null?null:new Pack(0,0,0,ids.length,ids.length,ids);
        String route=bundle.getString("route","");
        studyPages.restore(bundle);dashboard.restore(bundle);
        // A restored Activity is not a request to open new packs for a different day.
        if(bundle.containsKey("sessionDay") && bundle.getLong("sessionDay")!=a.state.learning.date)return false;
        if(sync.restore(bundle,route) || scenes.restore(bundle,route) || weak.restore(bundle,route) || drills.restore(bundle,route))return true;
        if(games.restore(bundle,route) || books.restore(bundle,route) || topics.restore(bundle,route) || lookup.restore(bundle,route) || practice.restore(bundle,route) || reports.restore(bundle,route) || backup.restore(bundle,route)){
            if("lookupDetail".equals(this.route) || "bookDetail".equals(this.route))
                detailLocation=bundle.getBundle("detailLocation");
            return true;
        }
        switch(route){
            case "reminder":reminder.open(bundle.getBundle("reminderPicker"));break;
            case "medals":RewardPages.open(this);break;
            case "today":new ReviewSession(false,true).advance(false,bundle);break;
            case "todaySummary":practice.today();break;
            case "exam":exam.open(bundle);break;
            case "goals":studyPages.goals(bundle.getString("draftGoal"));break;
            case "mistakes":studyPages.mistakes();break;
            case "study":case "due":
                review("study".equals(route),false,bundle);break;
            case "enrolled":enrolled();break;
            case "history":history(false);break;
            case "credits":credits();break;
            case "speechCredits":speechCredits();break;
            case "summary":if(pack==null)return false;summary(pack);break;
            case "detail":
                int id=bundle.getInt("details");
                if(id<=0||a.collection().copies(id)==0)return false;
                String from=bundle.getString("detailsFrom","album");
                Runnable back=this::album;
                if("summary".equals(from)&&pack!=null)back=()->summary(pack);
                if("enrolled".equals(from))back=this::enrolled;
                if("history".equals(from))back=()->history(false);
                if("mistakes".equals(from))back=studyPages::mistakes;
                detail(a.collectedWord(id),back,from,pack);
                detailLocation=bundle.getBundle("detailLocation");break;
            default:return false;
        }
        return true;
    }
    private final String[] kinds={"全部状态","已获得","未获得","已解锁闪卡","已升金卡"};
    private final String[] tierNames={"全部稀有度","普通","稀有","史诗","传说"};
    private final SimpleDateFormat stamp=new SimpleDateFormat("yyyy.MM.dd  HH:mm",Locale.CHINA);
    private final SimpleDateFormat dueDate=new SimpleDateFormat("MM月dd日 HH:mm",Locale.CHINA);
    Screens(MainActivity owner) {
        a=owner;u=a.u;course=a.prefs.getInt("albumPool",0);
        rarity=a.prefs.getInt("albumTier",0);status=a.prefs.getInt("albumStatus",0);
        hasParts=a.prefs.getBoolean("albumParts",false);
        frequency=a.prefs.getInt("albumFrequency",0);
        lookup=new LookupPages(this);topics=new Topics(this);
        dashboard=new StudyHome(this);studyPages=new StudyPages(this);reports=new ReportPages(this);
        exam=new ExamPages(this);
        practice=new PracticePages(this);backup=new BackupPages(this);sync=new SyncPages(this);
        books=new BookPages(this);
        reminder=new ReminderPage(this);games=new GamePages(this);weak=new WeakPages(this);
        drills=new DrillPages(this);scenes=new ScenePages(this);
    }
    private boolean dailySession(){
        return "today".equals(route) || "todaySummary".equals(route) || practice.inDailyQuiz();
    }
    boolean dated(){return games.active() || books.dated() || weak.active() || drills.dated() || "goals".equals(route) || "report".equals(route) || "exam".equals(route) || dailySession();}
    void tick(){books.tick();if("goals".equals(route))studyPages.refreshGoals();}
    void newDay(){
        if(games.active())games.newDay();
        else if(weak.active())weak.list();
        else if(drills.dated())drills.newDay();
        else if(books.dated())books.newDay();
        else if(dailySession()){
            if(practice.inDailyQuiz())practice.leave();else study();
        }
        else if("report".equals(route))reports.reload();
        else if("exam".equals(route)){
            android.os.Bundle draft=new android.os.Bundle();exam.save(draft);
            if(u.modal!=null && u.modal.isShowing())u.modal.dismiss();
            exam.open(draft);
        }
        else if("goals".equals(route))studyPages.goals(studyPages.draft());
        else if(a.tab==1)a.selectTab(1);
        else if(a.tab==3)profile();
    }
    void line(LinearLayout box){
        View l=new View(a);l.setBackgroundColor(u.colors.surface(LINE));u.add(box,l,MATCH,1);
    }
    LinearLayout panel(int color){
        LinearLayout block=u.col();u.pad(block,17,16);
        if(color==WHITE)block.setBackground(u.shape(Glass.alpha(u.colors.surface(WHITE),232),21,
                u.colors.night?0x9a39564f:0xbcd8e4dc,1));
        else u.glass.control(block,21,color);
        return block;
    }
    void label(LinearLayout body,String title){u.add(body,u.txt(title,18,INK,true),MATCH,46);}
    private LinearLayout group(LinearLayout body,String title){
        if(body.getChildCount()>0)u.gap(body,13);
        label(body,title);
        LinearLayout box=panel(WHITE);u.pad(box,16,4);u.add(body,box,MATCH,WRAP);
        return box;
    }
    void waiting(String key,String label){
        LinearLayout page=u.placeholder(ARCHIVE,label);
        page.setTag("wait");
        a.page(page,()->{},false);route=key;
    }
    void subpage(String key,String title,LinearLayout body,View tool,Runnable back){
        LinearLayout view=u.col();
        if(key.equals(route))view.setTag("replace");
        boolean completing=session!=null || "today".equals(route);
        u.add(view,a.bar(title,true,tool),MATCH,65);
        body.setPadding(u.dp(19),u.dp(5),u.dp(19),u.dp(26));
        ScrollView scroll=u.scroll(body);
        u.add(view,scroll,MATCH,0,1);
        a.page(view,back,false);route=key;
        if(completing && (key.endsWith("Result") || key.endsWith("Summary") || key.equals("weakEnd"))){
            Motion.enter(u,body.getChildAt(0),0,10,Motion.PAGE,48);
        }
        resumeReading(scroll,key+"Scroll");
    }
    void notice(String title,String msg){
        new Popups(u,title).message(msg,"知道了");
    }
    TextView entry(LinearLayout parent,int icon,String text,String tail,Runnable tap){
        LinearLayout row=u.row();
        u.add(row,u.icon(icon,TEAL),21,21);u.gap(row,11);
        u.add(row,u.txt(text,16,INK,true),0,WRAP,1);
        TextView value=null;
        if(!tail.isEmpty()){
            value=u.add(row,u.txt(tail,13,SUB,false),WRAP,WRAP);
            value.setMaxWidth(u.dp(132));value.setMaxLines(2);value.setEllipsize(TextUtils.TruncateAt.END);u.gap(row,9);
        }
        row.setMinimumHeight(u.dp(55));
        u.add(row,u.icon(RIGHT,SUB),16,16);u.click(row,tap);u.add(parent,row,MATCH,WRAP);
        return value;
    }

    void study(){
        a.book=0;
        LinearLayout view=u.col(),body=u.col();
        WindowMetrics metrics=a.getSystemService(WindowManager.class).getCurrentWindowMetrics();
        Insets insets=metrics.getWindowInsets().getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());
        int room=metrics.getBounds().height()-insets.top-insets.bottom;
        boolean shortPage=!u.wide() && room<u.dp(825);
        boolean compact=!u.wide() && room<u.dp(705);
        boolean shortPhone=!u.wide() && room<u.dp(630);
        LinearLayout toolbar=u.row();
        u.add(toolbar,u.button("我的词书",AQUA,TEAL,books::shelf),94,42);
        u.gap(toolbar,6);
        u.add(toolbar,lookup.button(),42,42);
        u.add(toolbar,u.tool(INFO,"复习规则",this::rules),42,42);
        u.add(view,a.bar("四六级",false,toolbar),MATCH,shortPage?60:68);
        body.setPadding(u.dp(20),u.dp(4),u.dp(20),u.dp(28));
        ScrollView scroll=u.scroll(body);u.behindNavigation(scroll);u.add(view,scroll,MATCH,0,1);
        TextView note=u.fitStart("",7,14,SUB,false),totals=u.txt("",14,SUB,false);
        LinearLayout stats=u.col();
        totals.setMinHeight(u.dp(25));
        u.add(stats,totals,MATCH,WRAP);u.gap(stats,10);line(stats);
        TextView size=entry(stats,STACK,"我的学习列表","0 词",this::openEnrolled);
        line(stats);
        entry(stats,PLUS,"从图鉴添加单词","",()->{status=1;rarity=0;course=0;hasParts=false;frequency=0;saveFilters();a.openTab(2);});
        dashboard.daily(body,null,compact,this::startToday);
        dashboard.feedback(body,null,compact,reports::open);
        dashboard.shortcuts(body,compact,null,()->practice.setup(false),studyPages::mistakes,reports::open);
        dashboard.topics(body);
        LinearLayout modes=dashboard.modes(body);
        u.add(modes,u.segment(MODES,a.mode,i->{
            a.mode=i;a.prefs.edit().putInt("mode",i).apply();
            refreshStudy(note,totals,size);
        }),MATCH,shortPage?45:47);u.gap(modes,shortPage?8:12);
        u.add(modes,note,MATCH,shortPage?22:24);u.gap(modes,shortPage?8:16);
        LinearLayout pair=u.row(),card=panel(WASH),pending=panel(WASH);
        u.pad(card,compact?9:13,compact?8:14);u.pad(pending,compact?9:13,compact?8:14);
        for(LinearLayout side:new LinearLayout[]{card,pending}){
            boolean review=side==card;
            LinearLayout top=u.row();
            if(!shortPhone){u.add(top,u.icon(review?CLOCK:BOOK,TEAL),20,20);u.gap(top,6);}
            u.add(top,u.fitStart(review?"到期复习":"待学新词",9,16,INK,true),0,MATCH,1);
            TextView count;
            if(shortPhone){
                // Leave room for both actions on short screens.
                count=u.fit("",9,18,TEAL,true);
                u.gap(top,3);u.add(top,count,46,MATCH);u.add(side,top,MATCH,30);
            }else{
                u.add(side,top,MATCH,compact?24:30);
                count=u.fitStart("",10,compact?25:32,INK,true);
                u.add(side,count,MATCH,compact?36:54);
            }
            count.setTypeface(HEAVY);u.gap(side,compact?4:7);
            int height=compact?45:49;
            if(review){
                dueCount=count;
                reviewText=u.button("开始复习",AQUA,TEAL,()->review(false,false));
                u.add(side,reviewText,MATCH,height);
            }else{
                studyCount=count;
                u.add(side,u.button("学习新词",SUN,INK,()->review(true,false)),MATCH,height);
            }
            if(!review)u.gap(pair,11);
            u.add(pair,side,0,WRAP,1);
        }
        u.add(modes,pair,MATCH,WRAP);u.gap(modes,5);
        upcoming=u.fitStart("",8,13,SUB,false);u.add(modes,upcoming,MATCH,25);
        u.gap(modes,8);u.add(modes,stats,MATCH,WRAP);
        dashboard.games(dashboard.more(body));
        int recent=a.prefs.getInt("recentBook",0);
        Books.Volume last=a.state.books.get(recent);
        if(last!=null){
            LinearLayout recentBook=panel(WHITE);u.pad(recentBook,14,3);
            entry(recentBook,BOOK,"继续学「"+last.name+"」","",()->books.open(recent));
            u.add(body,recentBook,MATCH,WRAP);
        }
        a.page(view,null,true);
        resumeReading(scroll,"studyScroll");
        refreshStudy(note,totals,size);
    }
    private void refreshStudy(TextView note,TextView totals,TextView size){
        String[] notes={"直接看释义，短间隔复习","先看部分释义或语境提示，适中间隔复习","先回想词义，长间隔复习"};
        Motion.text(u,note,notes[a.mode]);
        Map<Integer,Progress> entries=a.state.modes.get(a.mode);
        int reviews=0,learned=0;
        for(Progress p:entries.values()){reviews+=p.reviews;if(p.reviews>0)learned++;}
        String hint=learned==entries.size() && a.state.learning.needed()>0
                ?"本模式暂无待学新词。今日学习会汇总三个模式，按需自动补包。\n":"";
        Motion.text(u,totals,hint+"已学 "+learned+" 词   ·   累计自评 "+reviews+" 次");
        setCount(size,entries.size());refreshCounts();
    }
    private void setCount(TextView label,int count) {
        Motion.text(u,label,a.getString(R.string.word_count,count));
    }
    void refreshCounts(){
        if(dueCount==null)return;
        long now=System.currentTimeMillis();
        int[] count=a.state.counts(a.mode,now);
        dashboard.refresh(null,now);
        setCount(dueCount,count[1]);setCount(studyCount,count[0]);
        Motion.text(u,reviewText,count[1]>0?"开始复习":"暂无到期单词");
        Motion.enabled(u,reviewText,count[1]>0,.65f);
        long soon=Long.MAX_VALUE;
        for(Progress p:a.state.modes.get(a.mode).values())if(p.reviews>0&&p.due>now)soon=Math.min(soon,p.due);
        Motion.text(u,upcoming,soon<Long.MAX_VALUE?"下次到期  "+dueDate.format(new Date(soon)):count[1]>0?"趁现在，回想一下这些词吧":"学习并自评后，会在这里安排复习");
    }
    void rules(){
        notice("怎样安排复习","按「忘了 / 模糊 / 记住了」顺序，首次间隔为\n\n入门　5 分钟 / 2 小时 / 1 天\n进阶　15 分钟 / 6 小时 / 3 天\n挑战　30 分钟 / 12 小时 / 7 天\n\n连续记住会让间隔翻倍，最长 60 天。忘了或模糊会重新开始计算连续次数。三档独立记录，同一模式重复抽到不改变原定时间。\n\n近 7 天内本模式最近一次是正式答错时，下次自评记住后仅这一次缩短间隔，入门 1 天，进阶或挑战 3 天。\n\n"+WeakPages.ORDER);
    }
    private void review(boolean pending,boolean finishedOne){review(pending,finishedOne,null);}
    void openDue(int mode){
        if(a.busy)return;
        a.tab=1;a.mode=mode;a.prefs.edit().putInt("mode",mode).apply();
        if(a.state.counts(mode,System.currentTimeMillis())[1]>0)review(false,false);
        else study();
    }
    private void review(boolean pending,boolean finishedOne,android.os.Bundle restore){
        new ReviewSession(pending,false).advance(finishedOne,restore);
    }
    void startToday(){
        if(a.busy)return;
        a.update(null,token->new ReviewSession(false,true).advance(false,null));
    }

    /** Keep the real Back button, title, progress and focus while replacing just one exercise. */
    private final class SessionPage {
        final TextView title=u.fitStart("",13,21,INK,true);
        final TextView counter=u.chip("",AQUA,TEAL);
        final Motion.Slot stage=new Motion.Slot(u);
        final ProgressTrack progress;
        SessionPage(int total,int completed,Runnable back){
            LinearLayout page=u.col();
            u.add(page,a.bar(title,true,total>0?counter:null),MATCH,u.compact()?52:56);
            if(completed>=0){
                LinearLayout track=u.col();u.pad(track,19,3);
                progress=u.add(track,u.track(completed,total,TEAL,LINE),MATCH,6);
                u.add(page,track,MATCH,12);
            }else progress=null;
            u.add(page,stage,MATCH,0,1);
            a.page(page,back,false);
        }
    }
    void cardStep(String name,String title,int index,int total,View body,Runnable back){
        step(name,title,index,total,-1,false,body,back);
    }
    void quizStep(String name,String title,int index,int total,boolean result,View body,Runnable back){
        step(name,title,index,total,index+(result?1:0),result,body,back);
    }
    private void step(String name,String title,int index,int total,int completed,boolean result,View body,Runnable back){
        if(session==null)session=new SessionPage(total,completed,back);
        else{a.readAlong.close();u.speech.stop();}
        route=name;
        Motion.text(u,session.title,title);
        if(total>0)Motion.text(u,session.counter,(index+1)+" / "+total);
        if(session.progress!=null)session.progress.update(completed,total);
        session.stage.show(body,MATCH,result?0:20,result?9:0);
    }

    LinearLayout gradeOption(String title,int color,String interval,boolean wide){
        LinearLayout option=u.col();option.setGravity(CENTER);u.glass.control(option,17,color);
        u.add(option,u.fit(title,8,16,INK,true),MATCH,wide?25:28);
        u.add(option,u.fit(interval,7,12,INK,false),MATCH,wide?21:23);
        return option;
    }

    /** The header, reading area and controls keep their bounds throughout a session. */
    private final class ReviewSession {
        final boolean daily,wide=u.wide();
        boolean pending,filled,attached;
        int mode=a.mode;
        final TextView phase=u.chip("",AQUA,TEAL);
        final TextView remaining=u.fit("",9,14,SUB,true);
        final Motion.Slot card=new Motion.Slot(u),controls=new Motion.Slot(u);

        ReviewSession(boolean pending,boolean daily){this.pending=pending;this.daily=daily;}
        void advance(boolean graded,android.os.Bundle saved){
            long now=System.currentTimeMillis();
            Progress current;
            Mastery history=studyPages.familiarity(0);
            if(daily){
                Today.Task task=Today.next(a.state,a.mode,now,studyPages.order(),history);
                if(task==null){
                    if(a.state.learning.needed()>0){
                        if(!filled){
                            filled=true;
                            int preferred=a.mode,order=studyPages.order();
                            a.update(db->db.fillToday(preferred,now,order,history),token->advance(graded,saved));
                        }else{
                            study();
                            new Popups(u,"请继续拆卡").message("剩余新词已在未拆完的卡包中。收下后可以继续今日学习。",
                                    "去拆卡",()->a.selectTab(0),"稍后",null,true);
                        }
                    }else practice.today();
                    return;
                }
                mode=task.mode;current=task.word;pending=task.fresh();
                Motion.text(u,phase,a.getString(R.string.today_phase,MODES[mode],pending?"新词":"复习"));
            }else current=a.state.next(mode,pending,now,history);
            if(current==null) {
                if(saved!=null){study();return;}
                if(graded){study();a.toast(pending?"这批新词学完了":"到期单词复习完了");}
                else if(pending)new Popups(u,"暂无待学新词",Cue.WARNING).message(
                        "抽到新卡会自动加入当前模式，也可以从图鉴添加已获得的卡。",
                        "去抽卡",()->a.selectTab(0),"返回",null,true);
                else refreshCounts();
                return;
            }
            if(!attached){attach();attached=true;}
            Card word=a.state.card(current.id);
            int count=a.state.counts(mode,now)[pending?0:1];
            Motion.text(u,remaining,daily?"待复习 "+a.state.dueAll(now)+" 项   ·   还需学 "+a.state.learning.needed()+" 个新词":
                    a.getString(R.string.remaining,count));
            boolean same=saved!=null && saved.getInt("wordOnSheet")==word.id && saved.getInt("sheetMode",mode)==mode;
            WordSheet sheet=WordSheet.study(u,word,mode,same && saved.getBoolean("answered"),()->grades(current));
            if(same && saved.getBoolean("hint"))sheet.showHint();
            currentSheet=sheet;
            card.show(sheet,MATCH,23,0);
            sheet.present(!same);
            a.startTiming(saved==null);
            if(sheet.answered)grades(current);
            else controls.show(u.button("查看答案",INK,WHITE,()->{
                if(!a.busy && currentSheet==sheet)sheet.showAnswer();
            }),u.dp(54),0,7);
            if(!graded && saved==null)u.pageFeedback(Cue.SELECT);
        }
        private void attach(){
            LinearLayout body=u.col(),inside=u.col();
            u.add(body,a.bar(daily?"今日学习":pending?"学习新词":"到期复习",true,daily?phase:a.dropdown(MODES[mode],
                    ()->{if(!a.busy)a.chooseMode(Screens.this::study);},WHITE)),MATCH,65);
            u.add(body,remaining,MATCH,34);
            u.pad(inside,20,10);inside.setClipToPadding(false);inside.setClipChildren(false);
            u.add(inside,card,MATCH,0,1);
            if(wide){
                u.pad(controls,20,8);u.add(body,controls,MATCH,192);
                a.page(u.split(inside,body,277,false),Screens.this::study,false);
            }else{
                u.gap(inside,16);u.add(inside,controls,MATCH,64);
                u.add(body,inside,MATCH,0,1);u.gap(body,10);
                a.page(body,Screens.this::study,false);
            }
            route=daily?"today":pending?"study":"due";
        }
        private void grades(Progress current){
            WordSheet sheet=currentSheet;
            if(sheet==null || current.id!=sheet.w.id || !sheet.answered)return;
            if(pending && !a.state.learning.words.containsKey(current.id))sheet.showPriorStudy(studyPages.familiarity(0),0);
            LinearLayout options=wide?u.col():u.row();
            String[] labels={"忘了","模糊","记住了"};int[] colors={BLUSH,SUN,MINT};
            boolean missed=a.state.weak.afterMiss(0,mode,current.id);
            for(int g=0;g<3;g++){
                int grade=g;
                LinearLayout option=gradeOption(labels[g],colors[g],nextInterval(current,mode,g,missed),wide);
                u.click(option,()->{
                    if(a.busy || currentSheet!=sheet || !sheet.answered || !option.isAttachedToWindow())return;
                    u.speech.stop();
                    long stamped=System.currentTimeMillis();
                    if(a.state.learning.date!=Learning.day(stamped)){a.update(null,ignored->study());return;}
                    int submittedMode=mode;
                    boolean achieved=a.state.learning.achieved && a.state.learning.date==Learning.day(stamped);
                    long elapsed=a.studyElapsed();
                    a.updateLearning(db->db.grade(submittedMode,current,grade,stamped,elapsed),session->{
                        Progress result=a.state.modes.get(submittedMode).get(current.id);
                        advance(true,null);
                        boolean done=!achieved && a.state.learning.achieved;
                        if(result!=null && result.reviews==current.reviews+1 && u.haptics.current(session)){
                            u.pageFeedback(done || currentSheet==null?Cue.SUCCESS:Cue.CONFIRM);
                        }
                    });
                });
                if(g>0)u.gap(options,wide?7:10);
                if(wide)u.add(options,option,MATCH,54);
                else u.add(options,option,0,64,1);
            }
            controls.show(options,MATCH,wide?8:0,wide?0:8);
        }
    }
    private static class Holder extends RecyclerView.ViewHolder {
        Holder(View v){super(v);}
    }
    void saveListPosition(){
        if(list!=null && list.isAttachedToWindow() && !(list.getParent() instanceof SearchResults results && results.waiting()))
            listPositions.putParcelable((String)list.getTag(),list.getLayoutManager().onSaveInstanceState());
    }
    private void saveReading(){
        if(reading!=null && reading.isLaidOut())
            listPositions.putInt((String)reading.getTag(),reading.getScrollY());
    }
    void resumeReading(ScrollView view,String key){
        reading=view;
        view.setTag(key);
        int y=listPositions.getInt(key,0);
        if(y>0)OneShotPreDrawListener.add(view,()->view.scrollTo(0,y));
    }
    void resetPosition(String key){listPositions.remove(key);}
    RecyclerView words(String key,List<Card> words,java.util.function.Function<Card,View> row){
        if(detailLocation!=null && detailLocation.containsKey("word")){
            int id=detailLocation.getInt("word");
            int position=-1;
            for(int i=0;i<words.size();i++)if(words.get(i).id==id){position=i;break;}
            if(position!=detailLocation.getInt("position",-1)){
                detailLocation.putBoolean("moved",true);
                detailLocation.putInt("position",position);
            }
        }
        return list(key,words.size(),i->row.apply(words.get(i)));
    }
    RecyclerView list(String key,int count,java.util.function.IntFunction<View> factory) {
        RecyclerView view=new RecyclerView(a);
        list=view;view.setTag(key);
        boolean deal=key.equals("summary") && !listPositions.containsKey(key) && !a.reduced();
        BitSet presented=new BitSet();
        view.setPadding(u.dp(19),u.dp(6),u.dp(19),u.dp(18));view.setClipToPadding(false);
        view.setLayoutManager(new LinearLayoutManager(a));
        view.setAdapter(new RecyclerView.Adapter<Holder>(){
            @NonNull @Override public Holder onCreateViewHolder(@NonNull ViewGroup parent,int type) {
                FrameLayout host=new FrameLayout(a);host.setPadding(0,0,0,u.dp(10));
                host.setLayoutParams(new RecyclerView.LayoutParams(MATCH,WRAP));return new Holder(host);
            }
            @Override public void onBindViewHolder(@NonNull Holder h,int p){
                FrameLayout host=(FrameLayout)h.itemView;
                host.removeAllViews();host.addView(factory.apply(p),new FrameLayout.LayoutParams(MATCH,WRAP));
                if(deal && !presented.get(p)){
                    presented.set(p);
                    Motion.enter(u,host.getChildAt(0),0,13,242,MotionSpec.stagger(p));
                }
            }
            @Override public int getItemCount(){return count;}
        });
        if(detailLayoutChanged() && detailLocation.getInt("position",-1)>=0 && detailLocation.getInt("position")<count){
            // In history a single recycler item is a pack, not an individual card.
            ((LinearLayoutManager)view.getLayoutManager()).scrollToPositionWithOffset(
                    detailLocation.getInt("position"),-detailLocation.getInt("inRow"));
        }else if(listPositions.containsKey(key))view.getLayoutManager().onRestoreInstanceState(listPositions.getParcelable(key));
        return view;
    }
    private View row(Card w,String subtitle,java.util.function.Consumer<View> action){
        LinearLayout item=u.row();u.pad(item,14,14);item.setBackground(u.shape(WHITE,17,LINE,1));
        item.setTag("row/"+w.id);
        LinearLayout pair=u.col();
        TextView name=u.txt(w.word,19,INK,true);
        name.setMaxLines(2);name.setEllipsize(TextUtils.TruncateAt.END);
        u.add(pair,name,MATCH,WRAP);u.gap(pair,5);u.add(pair,u.txt(subtitle,13,SUB,false),MATCH,WRAP);
        u.add(item,pair,0,WRAP,1);
        u.add(item,u.chip(TIERS[w.tier],SOFT[w.tier],DARK[w.tier]),WRAP,27);u.gap(item,7);
        u.add(item,u.icon(RIGHT,INK),14,14);u.click(item,()->action.accept(item));return item;
    }
    private void openEnrolled(){enrolled();u.pageFeedback(Cue.SELECT);}
    void enrolled(){
        LinearLayout view=u.col();
        u.add(view,a.bar("我的学习列表",true,a.dropdown(MODES[a.mode],()->a.chooseMode(this::enrolled),WHITE)),MATCH,66);
        List<Progress> data=new ArrayList<>(a.state.modes.get(a.mode).values());
        if(data.isEmpty())u.add(view,u.placeholder(BOOK,"本模式还没有单词，去抽一包吧"),MATCH,0,1);
        else u.add(view,list("enrolled"+a.mode,data.size(),i->{
            Progress p=data.get(i);
            Card w=a.state.card(p.id);
            String label=p.reviews==0?"待学新词":p.due<=System.currentTimeMillis()?"现在可复习":dueDate.format(new Date(p.due))+" 复习";
            return row(w,label,source->detail(w,this::enrolled,"enrolled",null,source));
        }),MATCH,0,1);
        a.page(view,()->a.selectTab(a.tab),false);route="enrolled";
    }
    private String albumKey(String key){return a.scope()==0?key:key+"/"+a.scope();}
    private int filterBook=-1;
    private void loadFilters(){
        if(filterBook!=-1 && filterBook!=a.scope())albumAnchor=albumOffset=0;
        filterBook=a.scope();
        course=a.scope()==0?a.prefs.getInt("albumPool",0):0;
        frequency=a.scope()==0?a.prefs.getInt("albumFrequency",0):0;
        rarity=a.prefs.getInt(albumKey("albumTier"),0);
        status=a.prefs.getInt(albumKey("albumStatus"),0);
        hasParts=a.prefs.getBoolean(albumKey("albumParts"),false);
    }
    private void saveFilters(){
        a.prefs.edit().putInt(albumKey("albumPool"),course).putInt(albumKey("albumTier"),rarity)
                .putInt(albumKey("albumStatus"),status).putBoolean(albumKey("albumParts"),hasParts)
                .putInt(albumKey("albumFrequency"),frequency).apply();
    }
    private void saveAlbumPosition(){
        // An empty result or a second tap before layout must not erase the last real viewport.
        if(album==null || !album.isShown() || album.hasPendingAdapterUpdates())return;
        GridLayoutManager layout=(GridLayoutManager)album.getLayoutManager();
        int pos=layout.findFirstVisibleItemPosition();
        if(pos==RecyclerView.NO_POSITION)return;
        View first=layout.findViewByPosition(pos);
        if(first==null)return;
        albumAnchor=(int)album.getChildItemId(first);
        albumOffset=layout.getDecoratedTop(first)-album.getPaddingTop();
    }
    void album(){loadFilters();new Gallery().show();}

    /** Keep the controls and the recycler attached when just the results change. */
    private final class Gallery {
        final boolean wide=u.wide();
        final LinearLayout controls=u.col(),meters=u.row();
        final TextView total=u.fitStart("",8,13,SUB,true);
        final TextView freq=u.fit("高频",8,12,TEAL,true);
        final TextView parts=u.fit("有拆解",9,13,TEAL,true);
        final View empty=u.placeholder(STACK,"没有符合条件的卡牌");
        final TextView tierLabel=u.fit(tierNames[rarity],10,14,INK,true);
        final TextView statusLabel=u.fit(kinds[status],10,14,INK,true);
        final FrameLayout results=new FrameLayout(a);
        final ChoiceBar courses=u.segment(POOLS,course,this::changeCourse);
        final LinearLayout[] tiers=new LinearLayout[4];
        final TileAdapter cards=new TileAdapter();
        final Map<Integer,Integer> rank=new HashMap<>();
        final Album volume=a.collection();
        final List<Card> ordered=new ArrayList<>();
        final RecyclerView grid=new RecyclerView(a){
            @Override protected void onMeasure(int widthSpec,int heightSpec){
                int usable=MeasureSpec.getSize(widthSpec)-getPaddingLeft()-getPaddingRight();
                GridLayoutManager layout=(GridLayoutManager)getLayoutManager();
                if(layout!=null && usable>0){
                    float font=getResources().getConfiguration().fontScale;
                    int desired=u.dp((wide?99:92)*Math.max(1f,font*.85f));
                    int columns=Math.max(2,Math.min(6,usable/desired));
                    if(layout.getSpanCount()!=columns)layout.setSpanCount(columns);
                }
                super.onMeasure(widthSpec,heightSpec);
            }
        };
        void show(){
            LinearLayout view=u.col();
            LinearLayout toolbar=u.row();toolbar.setGravity(CENTER_VERTICAL);
            u.add(toolbar,a.bookSwitch(),94,42);
            u.gap(toolbar,6);u.add(toolbar,lookup.button(),42,42);
            u.add(view,a.bar("收藏图鉴",false,toolbar),MATCH,68);
            u.pad(controls,u.narrowSide()?12:18,0);
            for(int j=0;j<tiers.length;j++){
                int t=j;
                LinearLayout box=tiers[j]=u.col();box.setGravity(CENTER);
                box.setBackground(u.shape(SOFT[j],14));
                u.add(box,u.mid(TIERS[j],13,DARK[j],true),MATCH,22);
                u.add(box,u.fit(volume.tiers[j]+" / "+volume.totals[j],7,12,DARK[j],true),MATCH,21);
                if(j!=0)u.gap(meters,7);
                u.click(box,14,()->{rarity=rarity==t+1?0:t+1;filter(box);u.pageFeedback(Cue.SELECT);});
                u.add(meters,box,0,60,1);
            }
            u.add(controls,meters,MATCH,62);u.gap(controls,13);
            if(a.scope()==0){u.add(controls,courses,MATCH,44);u.gap(controls,10);}
            else{u.add(controls,u.fitStart("已收集 "+volume.owned()+" / "+volume.cards.size()+" 张",10,15,TEAL,true),MATCH,35);u.gap(controls,5);}
            LinearLayout filter=u.row();
            u.add(filter,a.dropdown(tierLabel,()->a.pick("按稀有度筛选",tierNames,rarity,i->{
                if(rarity!=i){rarity=i;filter((View)tierLabel.getParent());}
            }),WHITE),0,42,1.14f);
            u.gap(filter,8);
            u.add(filter,a.dropdown(statusLabel,()->a.pick("按获得状态筛选",kinds,status,i->{
                if(status!=i){status=i;filter((View)statusLabel.getParent());}
            }),WHITE),0,42,1);
            u.add(controls,filter,MATCH,44);
            LinearLayout line=u.row();u.add(line,total,0,MATCH,1);
            u.click(parts,14,()->{hasParts=!hasParts;filter(parts);u.pageFeedback(Cue.SELECT);});
            u.click(freq,14,()->a.pick("按词频筛选",Frequency.FILTER,frequency,i->{
                if(i!=frequency){frequency=i;filter(freq);}
            }));
            if(a.scope()==0){u.add(line,freq,0,38,.95f);u.gap(line,5);}
            u.add(line,parts,0,38,.73f);u.gap(line,4);
            TextView reset=u.fit("清除筛选",9,13,TEAL,true);
            u.click(reset,()->{
                if(course+rarity+status+frequency==0 && !hasParts)return;
                course=rarity=status=frequency=0;hasParts=false;courses.select(course,true);filter(reset);
                u.pageFeedback(Cue.CONFIRM);
            });
            u.add(line,reset,0,MATCH,.79f);
            u.add(controls,line,MATCH,48);u.add(view,controls,MATCH,WRAP);
            grid.setLayoutManager(new GridLayoutManager(a,3));grid.setItemAnimator(null);
            grid.setAdapter(cards);
            grid.addOnScrollListener(new RecyclerView.OnScrollListener(){
                @Override public void onScrollStateChanged(@NonNull RecyclerView view,int state){
                    if(state!=RecyclerView.SCROLL_STATE_IDLE)cards.finishMoves();
                }
            });
            int edge=u.dp(u.narrowSide()?6:13);
            grid.setPadding(edge,wide?u.dp(12):0,edge,u.dp(16));grid.setClipToPadding(false);
            u.behindNavigation(grid);
            results.addView(grid,new FrameLayout.LayoutParams(MATCH,MATCH));
            FrameLayout.LayoutParams blank=new FrameLayout.LayoutParams(MATCH,MATCH);
            if(!wide)blank.bottomMargin=u.dp(76);
            results.addView(empty,blank);
            if("album".equals(detailsOrigin) && detailLayoutChanged()){
                albumAnchor=detailsId;albumOffset=0;
            }
            album=grid;renderResults();
            if(wide)a.page(u.split(results,view,342,true),null,true);
            else{u.add(view,results,MATCH,0,1);a.page(view,null,true);}
        }
        void changeCourse(int index){
            course=index;
            filter(courses.getChildAt(index));
        }
        void filter(View source){
            grid.stopScroll();
            saveAlbumPosition();
            // When the grid reappears Android may otherwise focus and scroll its first tile.
            if(!source.isInTouchMode())source.requestFocus();
            saveFilters();
            renderResults();
        }
        void renderResults(){
            Motion.text(u,tierLabel,tierNames[rarity]);Motion.text(u,statusLabel,kinds[status]);
            Motion.filter(u,freq,frequency!=0,frequency==0?"高频筛选":frequency==1?"四级高频":"六级高频");
            Motion.filter(u,parts,hasParts,null);
            for(int j=0;j<tiers.length;j++){
                Motion.outline(u,tiers[j],rarity==j+1,DARK[j]);
            }
            // Index the full owned-first order so a removed anchor still has a position.
            ArrayList<Card> shown=new ArrayList<>();
            // Ownership is fixed for the lifetime of this album page.
            if(ordered.isEmpty())for(int owned=1;owned>=0;owned--){
                for(Card w:volume.cards) {
                    if((volume.copies(w.id)>0?1:0)!=owned)continue;
                    rank.put(w.id,ordered.size());ordered.add(w);
                }
            }
            for(Card w:ordered){
                if(hasParts && w.morphology==null)continue;
                if(frequency!=0 && w.frequency.score(frequency)==0)continue;
                if(status>=3 && volume.rewards.tier(w.id)<status-2)continue;
                if(matches(w,course,rarity,status>=3?1:status,volume.copies(w.id)))shown.add(w);
            }
            Motion.text(u,total,a.getString(R.string.card_count,shown.size()));
            boolean placeholder=shown.isEmpty() && empty.getVisibility()!=View.VISIBLE;
            empty.setVisibility(shown.isEmpty()?View.VISIBLE:View.GONE);
            grid.setVisibility(shown.isEmpty()?View.GONE:View.VISIBLE);
            if(placeholder)Motion.enter(u,empty,0,8,Motion.SWAP,0);
            int target=0;
            if(rank.containsKey(albumAnchor) && !shown.isEmpty()){
                int best=Integer.MAX_VALUE;
                for(int i=0;i<shown.size();i++){
                    int distance=Math.abs(rank.get(shown.get(i).id)-rank.get(albumAnchor));
                    if(distance>best)break;
                    best=distance;target=i; // Later neighbor wins a tie.
                }
            }
            cards.replace(shown,target);
            if(!shown.isEmpty())
                ((GridLayoutManager)grid.getLayoutManager()).scrollToPositionWithOffset(target,albumOffset);
        }
        private final class TileAdapter extends RecyclerView.Adapter<Holder>{
            private List<Card> items=Collections.emptyList();
            private int generation;
            TileAdapter(){setHasStableIds(true);}
            @NonNull @Override public Holder onCreateViewHolder(@NonNull ViewGroup parent,int type){
                return new Holder(new Tile());
            }
            @Override public void onBindViewHolder(@NonNull Holder h,int p){((Tile)h.itemView).bind(items.get(p));}
            @Override public void onViewDetachedFromWindow(@NonNull Holder h){Motion.rest(h.itemView);}
            @Override public void onViewRecycled(@NonNull Holder h){Motion.reset(((Tile)h.itemView).getChildAt(0));}
            @Override public int getItemCount(){return items.size();}
            @Override public long getItemId(int p){return items.get(p).id;}

            void finishMoves(){
                generation++;
                for(int i=0;i<grid.getChildCount();i++)Motion.rest(grid.getChildAt(i));
            }
            void replace(List<Card> next,int target){
                boolean animate=grid.isLaidOut() && !a.reduced() && !next.isEmpty();
                android.util.LongSparseArray<PointF> prior=new android.util.LongSparseArray<>();
                if(animate)for(int i=0;i<grid.getChildCount();i++){
                    View tile=grid.getChildAt(i);
                    prior.put(grid.getChildItemId(tile),new PointF(tile.getX(),tile.getY()));
                }
                finishMoves();
                List<Card> old=items;
                // Only diff the old and new viewports plus overscan. Collapse the rest
                // into at most two removals and two insertions even after a deep scroll.
                int window=Math.max(48,grid.getChildCount()+12);
                int first=((GridLayoutManager)grid.getLayoutManager()).findFirstVisibleItemPosition();
                int oldStart=Math.min(old.size(),Math.max(0,first-6));
                int newStart=Math.max(0,target-6);
                int from=Math.min(window,old.size()-oldStart),to=Math.min(window,next.size()-newStart);
                DiffUtil.DiffResult diff=DiffUtil.calculateDiff(new DiffUtil.Callback(){
                    @Override public int getOldListSize(){return from;}
                    @Override public int getNewListSize(){return to;}
                    @Override public boolean areItemsTheSame(int x,int y){return old.get(oldStart+x).id==next.get(newStart+y).id;}
                    @Override public boolean areContentsTheSame(int x,int y){return true;}
                },false);
                items=next;
                if(old.size()>oldStart+from)notifyItemRangeRemoved(oldStart+from,old.size()-oldStart-from);
                if(oldStart>0)notifyItemRangeRemoved(0,oldStart);
                diff.dispatchUpdatesTo(this);
                if(newStart>0)notifyItemRangeInserted(0,newStart);
                if(next.size()>newStart+to)notifyItemRangeInserted(newStart+to,next.size()-newStart-to);
                if(!animate)return;
                int revision=generation;
                OneShotPreDrawListener.add(grid,()->{
                    if(revision!=generation || grid!=album || a.reduced())return;
                    int columns=((GridLayoutManager)grid.getLayoutManager()).getSpanCount();
                    for(int i=0;i<grid.getChildCount();i++){
                        View tile=grid.getChildAt(i);
                        PointF before=prior.get(grid.getChildItemId(tile));
                        if(before==null){
                            tile.setAlpha(.15f);tile.setTranslationY(u.dp(11));
                        }else{
                            float dx=before.x-tile.getLeft(),dy=before.y-tile.getTop();
                            float distance=(float)Math.hypot(dx,dy);
                            if(distance<1)continue;
                            float k=Math.min(1,u.dp(88)/distance);
                            tile.setTranslationX(dx*k);tile.setTranslationY(dy*k);
                            tile.setAlpha(.62f+.38f*k);
                        }
                        float x=tile.getTranslationX(),y=tile.getTranslationY(),alpha=tile.getAlpha();
                        int delay=before==null?MotionSpec.stagger(i/columns):0;
                        Motion.tween(u,tile,Motion.SWAP,delay,Motion.TRAVEL,f->{
                            tile.setTranslationX(x*(1-f));tile.setTranslationY(y*(1-f));
                            tile.setAlpha(alpha+(1-alpha)*f);
                        });
                    }
                });
            }
        }
    }
    private final class Tile extends LinearLayout {
        final TextView word,meta,level,serial;
        final Paint smallest=new Paint(Paint.ANTI_ALIAS_FLAG);
        final Ui.Icon state;
        Card data;
        Tile(){
            super(a);
            setLayoutParams(new RecyclerView.LayoutParams(MATCH,WRAP));
            setOrientation(VERTICAL);u.pad(this,4,5);
            LinearLayout inner=u.col();u.pad(inner,u.narrowSide()?5:8,9);u.add(this,inner,MATCH,135);
            LinearLayout top=u.row();
            serial=u.fit("",7,11,SUB,false);serial.setTypeface(MONO);
            serial.setGravity(android.view.Gravity.START|android.view.Gravity.CENTER_VERTICAL);
            state=u.icon(LOCK,SUB);u.add(top,serial,0,MATCH,1);u.add(top,state,15,15);
            u.add(inner,top,MATCH,20);
            word=u.mid("",18,INK,true);word.setMaxLines(1);word.setBreakStrategy(android.graphics.text.LineBreaker.BREAK_STRATEGY_SIMPLE);
            word.setAutoSizeTextTypeUniformWithConfiguration(8,18,1,android.util.TypedValue.COMPLEX_UNIT_SP);
            smallest.set(word.getPaint());smallest.setTextSize(word.getAutoSizeMinTextSize());
            u.add(inner,word,MATCH,0,1);level=u.fit("",8,11,SUB,false);u.add(inner,level,MATCH,20);
            meta=u.fit("",9,11,SUB,true);u.add(inner,meta,MATCH,20);
            u.click(inner,15,()->{
                if(a.collection().copies(data.id)==0){a.toast("尚未获得 · "+(a.scope()==0?data.detail():a.bookName()+" · "+TIERS[data.tier]));u.haptics.fire(Cue.WARNING);return;}
                detail(data,Screens.this::album,"album",null,inner);
            });
        }
        void bind(Card w){
            data=w;boolean has=a.collection().copies(w.id)>0;
            getChildAt(0).setTag("album/"+w.id);
            int ink=has?DARK[w.tier]:0xff808c88;
            int finish=has?a.collection().rewards.tier(w.id):0;
            int locked=u.colors.night?0xff192a27:0xffeeefeb;
            getChildAt(0).setBackground(finish==0?u.shape(has?SOFT[w.tier]:locked,15,has?ink:u.colors.night?LINE:0xffdee1dc,has?1.5f:1)
                    :RewardArt.rim(u,finish,15));
            ink=finish!=0?INK:u.colors.foreground(ink);
            serial.setText(a.getString(R.string.card_number,w.number()));serial.setTextColor(ink);
            state.type=has?CHECK:LOCK;state.color=ink;state.invalidate();
            word.setText(w.word);word.setTextColor(finish!=0?INK:u.colors.foreground(has?INK:0xff89928d));
            level.setText(a.scope()==0?a.getString(R.string.album_caption,w.level,TIERS[w.tier]):a.bookName()+" · "+TIERS[w.tier]);level.setTextColor(ink);
            String copies=has?a.getString(R.string.owned_count,a.collection().copies(w.id)):a.getString(R.string.locked);
            meta.setText(finish==0?copies:Rewards.FINISH[finish]+" · "+copies);meta.setTextColor(ink);
            getChildAt(0).setContentDescription(w.word+" "+level.getText()+" "+meta.getText());
        }
        @Override protected void onMeasure(int widthSpec,int heightSpec) {
            View inner=getChildAt(0);
            int available=MeasureSpec.getSize(widthSpec)-getPaddingLeft()-getPaddingRight()
                    -inner.getPaddingLeft()-inner.getPaddingRight();
            int lines=data!=null && smallest.measureText(data.word)>available-1?2:1;
            if(word.getMaxLines()!=lines)word.setMaxLines(lines);
            super.onMeasure(widthSpec,heightSpec);
        }
    }
    // A smaller viewport can exclude the old source even when the first row is restored.
    private android.os.Bundle locateDetail(View source){
        if(source==null)return null;
        android.os.Bundle location=new android.os.Bundle();
        android.content.res.Configuration config=a.getResources().getConfiguration();
        location.putInt("width",config.screenWidthDp);location.putInt("height",config.screenHeightDp);
        location.putFloat("font",config.fontScale);
        if(list!=null){
            View row=list.findContainingItemView(source);
            if(row!=null){
                int offset=0;
                for(View v=source;v!=row;v=(View)v.getParent())offset+=v.getTop();
                location.putInt("position",list.getChildAdapterPosition(row));
                location.putInt("inRow",offset);
            }
        }
        return location;
    }
    private boolean detailLayoutChanged(){
        android.content.res.Configuration config=a.getResources().getConfiguration();
        return detailLocation!=null && (detailLocation.getBoolean("moved") ||
                config.fontScale!=detailLocation.getFloat("font",config.fontScale) ||
                config.screenWidthDp!=detailLocation.getInt("width") ||
                config.screenHeightDp!=detailLocation.getInt("height"));
    }
    void wordDetail(String name,View page,Runnable back,View source,WordSheet sheet){
        android.os.Bundle location=locateDetail(source);
        if(location!=null)location.putInt("word",sheet.w.id);
        a.page(page,back,false,source,sheet);
        route=name;detailLocation=location;
    }
    private void detail(Card w,Runnable back,String origin,Pack pack){
        detail(w,back,origin,pack,null);
    }
    void detail(Card w,Runnable back,String origin,Pack pack,View source){
        boolean wide=u.wide();
        LinearLayout view=u.col();
        u.add(view,a.bar("单词详情",true,u.chip(a.collection().copies(w.id)==0?"优先新词":"已获得 ×"+a.collection().copies(w.id),SOFT[w.tier],DARK[w.tier])),MATCH,66);
        LinearLayout block=u.col();u.pad(block,21,12);block.setClipToPadding(false);
        WordSheet sheet=new WordSheet(u,w,0,true,null);
        u.add(block,sheet,MATCH,0,1);
        LinearLayout panel=block;
        if(wide){panel=u.col();u.pad(panel,20,6);u.add(view,panel,MATCH,WRAP);}
        else u.gap(block,18);
        Learning.Word data=a.state.learning.words.get(w.id);
        String progress=data==null?"待学习":data.remembered>=2?a.state.mastery.cardLabel(0,w.id):"学习中";
        if(data!=null && data.active)progress+=" · 错词本";
        if(a.scope()!=0){
            Books.Volume v=a.state.books.get(a.scope());
            Progress p=v.learned.get(w.id);
            progress=v.name+"  ·  "+(p==null?"待学习":p.streak>=2?a.state.mastery.cardLabel(v.id,w.id):"学习中");
            if(v.mistakes.contains(w.id))progress+=" · 错词本";
        }
        if(a.collection().rewards.tier(w.id)==1)progress+=" · 升金 "+(a.collection().rewards.halfway(w.id)?"1":"0")+"/2";
        TextView status=u.fitStart(w.active?progress+(a.scope()==0 && a.collection().copies(w.id)>0?"    /    加入学习":""):"已下架 · 暂停学习，原有进度已保留",9,15,INK,true);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        u.add(panel,status,MATCH,35);u.gap(panel,4);
        LinearLayout modes=wide?u.col():u.row();
        if(a.scope()!=0 || a.collection().copies(w.id)==0)u.add(modes,priorityButton(w),wide?MATCH:0,49,wide?0:1);
        else for(int i=0;i<3;i++){
            int m=i; boolean exists=a.state.modes.get(i).containsKey(w.id);
            if(i!=0)u.gap(modes,8);
            boolean disabled=exists || !w.active;
            TextView button=u.fit(MODES[i]+(!w.active?"":exists?" ✓":" +"),11,16,disabled?SUB:INK,true);
            u.pad(button,8,3);u.glass.control(button,16,disabled?WASH:MINT);
            u.click(button,16,()->{
                if(!button.isEnabled() || a.busy || !button.isAttachedToWindow())return;
                a.update(db->db.add(w.id,m),session->{
                    button.setEnabled(false);button.setTextColor(u.colors.foreground(SUB));
                    Motion.text(u,button,a.getString(R.string.enrolled_mode,MODES[m]));
                    u.glass.control(button,16,WASH);
                    status.setTextColor(u.colors.foreground(TEAL));
                    Motion.text(u,status,"已加入"+MODES[m]+"待学列表");
                    if(button.isAttachedToWindow() && a.state.modes.get(m).containsKey(w.id) && u.haptics.current(session))
                        u.haptics.fire(Cue.SUCCESS);
                });
            });
            button.setEnabled(!disabled);
            if(wide)u.add(modes,button,MATCH,46);
            else u.add(modes,button,0,50,1);
        }
        u.add(panel,modes,MATCH,wide?WRAP:54);u.gap(panel,10);
        if(!wide)u.add(view,block,MATCH,0,1);
        android.os.Bundle location=locateDetail(source);
        a.page(wide?u.split(block,view,278,false):view,back,false,source,sheet);
        sheet.present(source!=null);
        detailLocation=location;
        route="detail";detailsId=w.id;detailsOrigin=origin;lastPack=pack;
        if(source!=null)u.pageFeedback(Cue.SELECT);
    }
    TextView priorityButton(Card word){return priorityButton(word,null);}
    TextView priorityButton(Card word,Runnable changed){
        int volume=a.scope();
        boolean queued=a.collection().queued.containsKey(word.id);
        TextView button=u.button(queued?"取消复习":"加入复习",AQUA,TEAL,()->{});
        button.setOnClickListener(v->{
            if(a.busy || !u.onPage(v) || volume!=a.scope())return;
            boolean on=!a.collection().queued.containsKey(word.id);
            int mode=a.mode;
            a.update(db->Priority.set(db,volume,word.id,mode,on,System.currentTimeMillis()),session->{
                if(changed!=null)changed.run();else Motion.text(u,button,on?"取消复习":"加入复习");
                boolean learned=learned(word.id);
                a.toast(!on?"已取消优先安排":learned?"已提前到本书的到期复习":"已加入本书的优先新词，完成自评后计入进度");
                if(u.haptics.current(session))u.haptics.fire(Cue.CONFIRM);
            });
        });
        return button;
    }
    boolean learned(int id){
        return a.scope()==0?a.state.learning.words.containsKey(id):a.state.books.get(a.scope()).learned.containsKey(id);
    }
    private void weeklyGoal(LinearLayout links){
        String[] options={"关闭","打卡 1 天","打卡 2 天","打卡 3 天","打卡 4 天","打卡 5 天","打卡 6 天","打卡 7 天"};
        TextView[] value=new TextView[1];
        value[0]=entry(links,TARGET,"每周目标",options[WeeklyGoal.target(a)],
                ()->a.pick("每周目标 · 周一至周日",options,WeeklyGoal.target(a),days->{
                    a.prefs.edit().putInt(WeeklyGoal.KEY,days).apply();
                    Motion.text(u,value[0],options[days]);
                    a.toast(days==0?"已关闭每周目标，打卡记录保留":"每周目标已设置为打卡 "+days+" 天");
                }));
    }
    private void startup(LinearLayout links){
        List<Integer> ids=new ArrayList<>(Arrays.asList(-1,-2,0));
        List<String> titles=new ArrayList<>(Arrays.asList("上次学习的词书","抽卡首页","四六级"));
        for(Books.Volume b:a.state.books.all.values()){ids.add(b.id);titles.add(b.name);}
        int current=Math.max(0,ids.indexOf(a.prefs.getInt("startup",-1)));
        TextView[] value=new TextView[1];
        value[0]=entry(links,CARD,"启动首页",titles.get(current),()->a.pick("启动首页",titles.toArray(new String[0]),
                Math.max(0,ids.indexOf(a.prefs.getInt("startup",-1))),i->{
            a.prefs.edit().putInt("startup",ids.get(i)).apply();
            Motion.text(u,value[0],titles.get(i));a.toast("下次启动进入"+titles.get(i));
        }));
    }
    void profile(){
        LinearLayout view=u.col(),body=u.col();
        LinearLayout picker=u.row();u.add(picker,a.bookSwitch(),100,42);
        u.add(view,a.bar("我的",false,picker),MATCH,67);u.pad(body,20,4);
        LinearLayout hero=panel(MINT);
        LinearLayout pair=u.row();
        u.add(pair,u.txt("收集进度",16,INK,true),0,WRAP,1);
        u.add(pair,u.icon(SPARK,INK),25,25);u.add(hero,pair,MATCH,33);
        float progress=a.collection().owned()/(float)a.collection().cards.size();
        u.add(hero,new CollectionMeter(u,lastCollection,progress),MATCH,72);
        lastCollection=progress;
        u.gap(hero,14);
        u.add(hero,u.fitStart("已收集 "+a.collection().owned()+" 张    ·    累计获得 "+a.collection().draws+" 张",9,14,INK,true),MATCH,27);
        u.add(body,hero,MATCH,WRAP);
        LinearLayout learning=group(body,"学习设置");
        entry(learning,STAR,"成就中心",a.collection().rewards.badges()+" / 12",()->{
            RewardPages.open(this);u.pageFeedback(Cue.SELECT);
        });line(learning);
        entry(learning,HISTORY,"抽卡记录",a.collection().packs+" 包",this::history);line(learning);
        if(a.book==0)entry(learning,BOOK,"我的学习列表",MODES[a.mode],this::openEnrolled);
        else entry(learning,BOOK,"我的学习列表",a.state.books.get(a.book).name,books::showList);
        line(learning);
        entry(learning,STACK,"我的词书","备考与自定义",books::shelf);line(learning);
        Learning.Overview o=a.state.learning;
        if(a.book==0){
            entry(learning,GRAPH,"学习统计","连续 "+o.streak+" 天",reports::open);
        }else{
            Books.Volume v=a.state.books.get(a.book);
            entry(learning,GRAPH,"学习统计",v.days+" 天",()->reports.open(v.id));
        }
        LinearLayout goals=group(body,"提醒与目标");
        entry(goals,TARGET,"每日目标",a.book==0?(o.plan==null?o.target+" 词":ExamPlan.POOLS[o.pool()]+"备考"):
                a.state.books.get(a.book).target+" 词",()->{if(a.book==0)studyPages.goals(null);else books.showPlan();});line(goals);
        weeklyGoal(goals);line(goals);startup(goals);line(goals);
        entry(goals,CLOCK,"学习提醒",Reminders.status(a),()->reminder.open(null));line(goals);
        entry(goals,CLOCK,"复习规则","",this::rules);
        LinearLayout data=group(body,"数据与安全");
        entry(data,ARCHIVE,"数据备份与恢复","",backup::open);
        LinearLayout appearance=group(body,"外观与交互");
        u.add(appearance,u.txt("深色模式",16,INK,true),MATCH,42);
        u.add(appearance,u.segment(Appearance.OPTIONS,Appearance.choice(a),i->Appearance.select(a,i)),MATCH,50);
        u.gap(appearance,10);u.add(appearance,u.txt("高级材质",16,INK,true),MATCH,42);
        LinearLayout materials=panel(WHITE);u.pad(materials,10,10);
        FrameLayout preview=new FrameLayout(a);
        preview.setBackground(u.shape(WHITE,16));preview.setClipToOutline(true);
        Glass.Source sample=new Glass.Source(a);
        sample.addView(new Glass.Swatch(a),new FrameLayout.LayoutParams(MATCH,MATCH));
        preview.addView(sample,new FrameLayout.LayoutParams(MATCH,MATCH));
        LinearLayout light=u.col();
        u.glass.panel(light,14,WHITE,sample);
        toggle(light,"点触光感","touchLight",true);
        FrameLayout.LayoutParams inset=new FrameLayout.LayoutParams(MATCH,u.dp(55),CENTER);
        inset.setMargins(u.dp(12),0,u.dp(12),0);
        preview.addView(light,inset);
        u.add(materials,preview,MATCH,87);u.gap(materials,10);
        String[] levels=Arrays.stream(Glass.Level.values()).map(l->l.label).toArray(String[]::new);
        u.add(materials,u.segment(levels,u.glass.level().ordinal(),u.glass::select),MATCH,48);
        u.add(appearance,materials,MATCH,WRAP);
        u.gap(appearance,10);u.add(appearance,u.txt("偏好设置",16,INK,true),MATCH,42);
        LinearLayout options=panel(WHITE);u.pad(options,16,4);
        toggle(options,"震动反馈","vibrate",true);line(options);
        toggle(options,"减少动态效果","reduced",false);line(options);
        toggle(options,"自动朗读单词",PronunciationPanel.AUTO,false);
        u.add(options,u.txt("打开词卡时朗读一次主读音。挑战模式下，查看提示或答案后才朗读。",13,SUB,false),MATCH,WRAP);
        u.gap(options,14);line(options);
        boolean us=a.prefs.getBoolean(PronunciationPanel.US,true);
        int speed=a.prefs.getInt(PronunciationPanel.SPEED,1);
        u.gap(options,14);u.add(options,u.txt("默认发音",16,INK,true),MATCH,WRAP);u.gap(options,8);
        u.add(options,u.segment(new String[]{"英式","美式"},us?1:0,
                i->a.prefs.edit().putBoolean(PronunciationPanel.US,i==1).apply()),MATCH,48);
        u.gap(options,16);u.add(options,u.txt("发音速度",16,INK,true),MATCH,WRAP);u.gap(options,8);
        u.add(options,u.segment(new String[]{"0.8×","1.0×","1.2×"},speed>=0 && speed<3?speed:1,
                i->a.prefs.edit().putInt(PronunciationPanel.SPEED,i).apply()),MATCH,48);
        u.gap(options,12);
        u.add(appearance,options,MATCH,WRAP);
        LinearLayout about=group(body,"关于与许可");
        String version=a.getString(R.string.app_version);
        entry(about,INFO,"关于拆词记","v"+version,()->{
            int basic=0;
            for(Card w:a.state.cards)if(w.level==4)basic++;
            String totals=String.format(Locale.CHINA,"四级 %,d 张，六级新增 %,d 张。",basic,a.state.cards.length-basic);
            notice("拆词记 "+version,"在卡包顶部沿虚线向右滑动即可拆卡，松手后可继续。优先获得未收集的词，五连抽内拼写不重复。\n\n按大纲正文逐行制卡。"+totals+"稀有度取决于词频、级别、拼写和学习价值。\n\n五本内置词书分别收集卡片和解锁成就。自定义词书可用普通学习和测试。跟读录音只在练习期间临时保留。\n\n学习记录保存在本机。卸载、清除数据或换机前，请先到「数据备份与恢复」导出备份。");
        });
        line(about);entry(about,BOOK,"词库来源与开源许可","",()->credits(true));
        u.gap(body,20);
        ScrollView scroll=u.scroll(body);u.behindNavigation(scroll);u.add(view,scroll,MATCH,0,1);
        a.page(view,null,true);
        resumeReading(scroll,"profileScroll");
    }
    Switch preferenceSwitch(LinearLayout parent,String label,boolean checked){
        Switch sw=new Switch(a);sw.setText(label);sw.setTextSize(16);sw.setTypeface(BOLD);sw.setTextColor(u.colors.foreground(INK));
        android.graphics.drawable.GradientDrawable on=u.shape(u.colors.night?0xff23a98a:TEAL,18),
                off=u.shape(u.colors.night?0xff50655f:0xffc9d4cf,18);
        on.setSize(u.dp(48),u.dp(29));off.setSize(u.dp(48),u.dp(29));
        android.graphics.drawable.StateListDrawable track=new android.graphics.drawable.StateListDrawable();
        track.addState(new int[]{android.R.attr.state_checked},on);track.addState(new int[]{},off);
        if(!a.reduced()){track.setEnterFadeDuration(145);track.setExitFadeDuration(110);}
        android.graphics.drawable.GradientDrawable thumb=u.shape(u.colors.night?0xfff2faf7:WHITE,16,0x2914342d,1);
        thumb.setSize(u.dp(24),u.dp(24));
        sw.setTrackTintList(null);sw.setThumbTintList(null);
        sw.setTrackDrawable(track);sw.setThumbDrawable(new android.graphics.drawable.InsetDrawable(thumb,u.dp(2.5f)));
        sw.setSplitTrack(false);sw.setSwitchMinWidth(u.dp(48));sw.setSwitchPadding(u.dp(8));sw.setShowText(false);
        sw.setChecked(checked);
        // Only one output for click, thumb drag and accessibility, even on vendor switches.
        sw.setHapticFeedbackEnabled(false);
        sw.setBackground(null);Motion.bind(u,sw,12,null);
        sw.setMinimumHeight(u.dp(55));
        return u.add(parent,sw,MATCH,WRAP);
    }
    void drawPreference(LinearLayout row){
        TextView label=u.fitStart("拆词记忆",11,16,INK,true);
        TextView style=u.fit("",10,13,TEAL,true);
        u.add(row,label,0,48,1);u.gap(row,4);
        u.add(row,style,0,48,1.35f);u.gap(row,6);
        LinearLayout control=u.col();u.add(row,control,60,48);
        Switch sw=preferenceSwitch(control,"",a.prefs.getBoolean(WordSheet.DRAW_MEMORY,false));
        sw.setMinimumHeight(u.dp(48));sw.setContentDescription("拆词记忆");
        java.util.function.Consumer<Boolean> describe=on->{
            String text=on?"记忆卡 + 用法卡":"精简单卡";
            Motion.text(u,style,text);
            sw.setStateDescription((on?"已开启，":"已关闭，")+text);
        };
        describe.accept(sw.isChecked());
        sw.setOnCheckedChangeListener((v,on)->{
            describe.accept(on);
            preferenceChanged(sw,WordSheet.DRAW_MEMORY,on);
        });
        u.click(row,12,sw::performClick);
        for(View view:new View[]{row,label,style})view.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        row.setFocusable(false);
    }
    void toggle(LinearLayout parent,String label,String key,boolean def) {
        Switch sw=preferenceSwitch(parent,label,a.prefs.getBoolean(key,def));
        if("touchLight".equals(key))u.pad(sw,15,0);
        java.util.function.Consumer<Boolean> describe=on->sw.setStateDescription((on?"已开启，":"已关闭，")+label);
        describe.accept(sw.isChecked());
        sw.setOnCheckedChangeListener((v,b)->{describe.accept(b);preferenceChanged(sw,key,b);});
    }
    private void preferenceChanged(Switch sw,String key,boolean b){
        a.prefs.edit().putBoolean(key,b).apply();
        if("reduced".equals(key))a.motionPreferenceChanged();
        if(a.reduced()){Motion.reset(sw);sw.post(sw::jumpDrawablesToCurrentState);}
        if(sw.isAttachedToWindow())u.haptics.fire(b?Cue.ON:Cue.OFF);
    }
    private void credits(){credits(false);}
    private void credits(boolean fromTap){
        LinearLayout root=u.col(),content=u.col();
        u.add(root,a.bar("词库来源与开源许可",true,null),MATCH,67);u.pad(content,22,16);
        StringBuilder text=new StringBuilder();
        Cue result=Cue.SELECT;
        try(BufferedReader r=new BufferedReader(new InputStreamReader(a.getAssets().open("credits.txt"),StandardCharsets.UTF_8))){
            String s;while((s=r.readLine())!=null)text.append(s).append('\n');
        }catch(IOException e){text.append("无法读取许可文件");result=Cue.WARNING;}
        TextView t=u.selectable(text.toString(),14);
        ScrollView scroll=u.scroll(content);
        int cc0=text.indexOf("CC0 1.0 · 英文许可全文"),fr=text.indexOf("CC BY 2.0 FR · 法文许可全文");
        if(cc0>=0 && fr>=0){
            LinearLayout links=u.row();u.pad(links,16,0);
            boolean large=a.getResources().getConfiguration().fontScale>1.4f;
            String[] titles={"来源","CC0 全文","CC BY 法文全文"};
            int[] offsets={0,cc0,fr};
            float[] weights={1,1.4f,2.1f};
            for(int i=0;i<titles.length;i++){
                int destination=offsets[i];
                TextView link=u.button(titles[i],i==0?WHITE:AQUA,i==0?INK:TEAL,()->jumpTo(scroll,t,destination));
                u.pad(link,4,0);
                if(large){
                    link.setMaxLines(2);
                    link.setBreakStrategy(android.graphics.text.LineBreaker.BREAK_STRATEGY_BALANCED);
                    link.setLineSpacing(0,1);
                }
                if(i!=0)u.gap(links,6);
                u.add(links,link,0,MATCH,weights[i]);
            }
            u.add(root,links,MATCH,large?76:48);u.gap(root,6);
        }
        entry(content,BOOK,"离线发音与许可","",()->{speechCredits();u.pageFeedback(Cue.SELECT);});
        line(content);u.gap(content,12);
        u.add(content,t,MATCH,WRAP);u.add(root,scroll,MATCH,0,1);
        a.page(root,this::profile,false);route="credits";
        resumeReading(scroll,"creditsScroll");
        if(fromTap)u.pageFeedback(result);
    }
    private void speechCredits(){
        LinearLayout root=u.col();
        u.add(root,a.bar("发音模型与开源许可",true,null),MATCH,67);
        // Lay out only visible paragraphs of the runtime's lengthy third-party notices.
        ArrayList<String> parts=new ArrayList<>();
        for(String asset:new String[]{"pronunciation/notices.txt","speech/notices.txt"}){
        try(BufferedReader reader=new BufferedReader(new InputStreamReader(
                a.getAssets().open(asset),StandardCharsets.UTF_8))){
            StringBuilder paragraph=new StringBuilder();
            String s;
            while((s=reader.readLine())!=null){
                if((s.isEmpty() && paragraph.length()>900) || paragraph.length()>2400){
                    parts.add(paragraph.toString());paragraph.setLength(0);
                }
                if(paragraph.length()>0 || !s.isEmpty())paragraph.append(s).append('\n');
            }
            if(paragraph.length()>0)parts.add(paragraph.toString());
        }catch(IOException e){parts.add("无法读取许可文件");}
        }
        // Keep the opening notice in the view tree after recreation. The rest
        // stays in a lazy list so the long third-party notices remain cheap to
        // render. This also gives accessibility and offline checks a stable
        // heading even when the list restores a later scroll position.
        int openingIndex=-1;
        for(int i=0;i<parts.size();i++)if(parts.get(i).startsWith("Kokoro")){
            openingIndex=i;break;
        }
        if(openingIndex<0 && !parts.isEmpty())openingIndex=0;
        if(openingIndex>=0){
            TextView opening=u.selectable(parts.get(openingIndex),14);
            opening.setContentDescription(parts.get(openingIndex));
            u.add(root,opening,MATCH,WRAP);
        }
        final int pinned=openingIndex;
        int remaining=parts.size()-(pinned>=0?1:0);
        if(remaining>0)
            u.add(root,list("speechCredits",remaining,i->{
                int source=pinned>=0 && i>=pinned?i+1:i;
                return u.selectable(parts.get(source),14);
            }),MATCH,0,1);
        a.page(root,this::credits,false);
        route="speechCredits";
    }
    private void jumpTo(ScrollView scroll,TextView body,int offset){
        android.text.Layout layout=body.getLayout();
        if(layout==null)return;
        int y=offset==0?0:body.getTop()+layout.getLineTop(layout.getLineForOffset(offset))-u.dp(8);
        int old=scroll.getScrollY();
        scroll.scrollTo(0,y);
        if(scroll.getScrollY()!=old)u.haptics.fire(Cue.SELECT);
    }
    void history(){history(true);}
    private void history(boolean fromTap){
        ArrayList<Pack> records=new ArrayList<>();
        int previous=a.tab,volume=a.scope();
        a.update(db->records.addAll(volume==0?db.history():Album.history(db.getReadableDatabase(),volume,false)),session->{
            LinearLayout root=u.col();
            u.add(root,a.bar("抽卡记录",true,u.chip(records.size()+" 包",AQUA,TEAL)),MATCH,66);
            if(records.isEmpty())u.add(root,u.placeholder(HISTORY,"还没有记录，去拆第一包吧"),MATCH,0,1);
            else u.add(root,list("history",records.size(),pos->{
                Pack p=records.get(pos);
                LinearLayout group=panel(WHITE);LinearLayout header=u.row();
                u.add(header,u.fitStart((p.automatic?"自动补 "+p.count+" 词":p.count==5?"五连抽":"单抽")+" · "+(volume==0?POOLS[p.pool]:a.bookName()),9,15,INK,true),0,29,1);
                u.add(header,u.txt(stamp.format(new Date(p.created)),12,SUB,false),WRAP,WRAP);
                u.add(group,header,MATCH,29);u.gap(group,6);line(group);
                for(int n=0;n<p.shown;n++){
                    Card w=a.collectedWord(p.ids[n]);
                    LinearLayout line=u.row();
                    line.setTag("history/"+p.id+"/"+w.id);
                    u.add(line,u.chip(TIERS[w.tier],SOFT[w.tier],DARK[w.tier]),WRAP,26);u.gap(line,10);
                    TextView name=u.txt(w.word,16,INK,true);name.setMaxLines(2);name.setEllipsize(TextUtils.TruncateAt.END);
                    u.add(line,name,0,WRAP,1);u.add(line,u.txt(w.active?(volume==0?"CET-"+w.level:a.bookName()):"已下架",12,SUB,false),WRAP,WRAP);
                    u.click(line,()->detail(w,()->history(false),"history",null,line));u.add(group,line,MATCH,44);
                }
                if(p.shown<p.count)u.add(group,u.txt("还有 "+(p.count-p.shown)+" 张待揭晓",13,TEAL,true),MATCH,32);
                return group;
            }),MATCH,0,1);
            a.page(root,()->a.selectTab(previous),false);route="history";
            if(fromTap && u.haptics.current(session))u.pageFeedback(Cue.SELECT);
        },fromTap);
    }
    void summary(Pack p){
        LinearLayout root=u.col();
        u.add(root,a.bar("本包一览",true,u.chip("5 / 5",AQUA,TEAL)),MATCH,67);
        int fresh=0;
        for(int id:p.ids)if(a.collection().copies(id)==1)fresh++;
        u.add(root,u.mid("本次收集 "+fresh+" 张新卡",17,TEAL,true),MATCH,58);
        if(p.id!=0 && lastPack!=p)listPositions.remove("summary");
        View collected=list("summary",p.count,i->{
            Card w=a.collectedWord(p.ids[i]);
            return row(w,(a.scope()==0?"CET-"+w.level:a.bookName())+"  ·  "+(!w.active?"已下架":a.collection().copies(w.id)==1?"新卡":"已获得"),
                    source->detail(w,()->summary(p),"summary",p,source));
        });
        if(!u.wide())u.add(root,collected,MATCH,0,1);
        LinearLayout footer=u.row();u.pad(footer,20,0);
        u.add(footer,u.button("返回抽卡",AQUA,INK,()->a.openTab(0)),0,54,1);u.gap(footer,12);
        u.add(footer,u.button("去学习",INK,WHITE,()->a.openTab(1)),0,54,1);
        u.add(root,footer,MATCH,82);
        a.page(u.wide()?u.split(collected,root,310,false):root,()->a.selectTab(0),false);
        route="summary";lastPack=p;
    }
}
