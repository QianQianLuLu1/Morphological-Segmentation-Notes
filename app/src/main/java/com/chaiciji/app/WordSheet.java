package com.chaiciji.app;

import android.graphics.*;
import android.os.Bundle;
import android.text.*;
import android.text.style.*;
import android.view.*;
import android.widget.*;
import java.util.Locale;
import java.util.regex.*;
import static android.view.Gravity.*;
import static com.chaiciji.app.Ui.*;
import static com.chaiciji.app.Rules.*;

/** Full reading sheets and the two draw layouts share the same reveal and audio rules. */
@android.annotation.SuppressLint("ViewConstructor") // Requires a local card and learning mode.
final class WordSheet extends LinearLayout {
    enum Display { FULL, SIMPLE, PAIR }
    static final String DRAW_MEMORY="drawMemory";
    static Display drawDisplay(Ui u){
        return u.glass.prefs.getBoolean(DRAW_MEMORY,false)?Display.PAIR:Display.SIMPLE;
    }
    static WordSheet draw(Ui u,Card word,int mode,boolean answered){
        return new WordSheet(u,word,mode,answered,null,false,-1,drawDisplay(u),null,true);
    }
    static WordSheet study(Ui u,Card word,int mode,boolean answered,Runnable onAnswer){
        return new WordSheet(u,word,mode,answered,onAnswer,true,-1,Display.FULL,null,true);
    }
    final Display display;
    private final DrawFaces faces;
    private final boolean detail;
    private final WordSheet original;
    private WordSheet expanded;
    private final boolean offerPuzzle;
    private QuickDrill quick;
    private Bundle pendingPuzzle;
    final Ui u;
    final Card w;
    final int mode;
    final Runnable onAnswer;
    private final LinearLayout paper,body;
    private final ScrollView scroller;
    private final Motion.Slot phonetics,definition;
    private final LinearLayout memory,tryWord,example,practice,notes,attribution;
    private boolean soundShown,presented;
    private PronunciationPanel sounds;
    private LinearLayout foot,exampleBox;
    private Runnable toggleTranslation;
    private boolean translated;
    private final boolean restored;
    private final RewardArt foil;
    private final int sourceBook;
    boolean answered,hint;
    WordSheet(Ui u,Card w,int mode,boolean answered,Runnable onAnswer){
        this(u,w,mode,answered,onAnswer,false);
    }
    WordSheet(Ui u,Card w,int mode,boolean answered,Runnable onAnswer,boolean externalAnswer){
        this(u,w,mode,answered,onAnswer,externalAnswer,-1);
    }
    WordSheet(Ui u,Card w,int mode,boolean answered,Runnable onAnswer,boolean externalAnswer,int volume){
        this(u,w,mode,answered,onAnswer,externalAnswer,volume,Display.FULL,null,false);
    }
    private WordSheet(Ui u,Card w,int mode,boolean answered,Runnable onAnswer,boolean externalAnswer,int volume,
                      Display display,WordSheet original,boolean allowPuzzle){
        super(u.ctx);
        this.display=display;this.original=original;detail=original!=null;
        offerPuzzle=allowPuzzle && w.active && w.morphology!=null && !Quiz.definition(w).isEmpty();
        this.u=u;this.w=w;this.mode=mode;this.answered=answered||mode==0;this.onAnswer=onAnswer;
        setOrientation(VERTICAL);setId(R.id.reading_card);
        MainActivity owner=u.ctx instanceof MainActivity?(MainActivity)u.ctx:null;
        // A report can show a card belonging to a different book from the
        // current tab. Keep its badges and related words in the source book.
        if(volume<0 && owner!=null)volume=owner.tab==1?owner.book:owner.scope();
        boolean member=owner!=null && owner.state!=null && volume>=0 && volume<Books.FIRST_CUSTOM
                && (volume==0?w.level>0:owner.state.dictionary.contains(volume,w.id));
        sourceBook=member?volume:-1;
        int finish=member?owner.state.album(sourceBook).rewards.tier(w.id):0;
        foil=finish==0?null:new RewardArt(u,finish);
        int theme=member?owner.state.album(sourceBook).theme:0;
        setBackground(finish>0?RewardArt.rim(u,finish,26):theme==0?u.shape(SOFT[w.tier],26,INK,2):ThemeArt.rim(u,theme,26));
        u.pad(this,7,7);
        setElevation(u.dp(5));
        paper=u.col();
        paper.setBackground(u.shape(WHITE,20,0x271b4a3c,1));
        u.add(this,paper,MATCH,MATCH);
        LinearLayout head=u.row();
        u.pad(head,14,0);
        if(theme>0)head.setBackground(ThemeArt.panel(u,theme,false));
        boolean compact=u.compact();u.add(paper,head,MATCH,compact?42:51);
        if(w.level==0 && !member){
            u.add(head,u.chip(w.id<0?"自定义":"扩展词",AQUA,TEAL),WRAP,29);u.gap(head,10);
            String books=owner==null || owner.state==null?"":owner.state.dictionary.label(w);
            u.add(head,u.fitStart(books,9,13,SUB,true),0,31,1);
        }else cardHeader(head,finish,sourceBook>0?WordIndex.NAMES[sourceBook]:"CET-"+w.level);
        body=u.col();
        u.pad(body,compact?14:19,0);
        TextView title=u.fit(w.word,10,39,INK,true);title.setTypeface(HEAVY);
        if(w.word.length()>=16)title.setMaxLines(w.word.length()>35?4:2);
        title.setLetterSpacing(-.025f);
        phonetics=new Motion.Slot(u);definition=new Motion.Slot(u);
        memory=u.col();tryWord=u.col();example=u.col();practice=u.col();notes=u.col();attribution=u.col();
        if(display!=Display.FULL && !detail){
            scroller=null;
            faces=new DrawFaces(u,display==Display.PAIR,title,new Seal(u,w.tier),this::fullText);
            faces.block(DrawFaces.FRONT,3,phonetics);
            definition.setPadding(0,u.dp(8),0,0);
            faces.block(DrawFaces.FRONT,5,definition);
            faces.block(DrawFaces.FRONT,4,memory);
            faces.block(DrawFaces.FRONT,4,tryWord);
            faces.block(DrawFaces.USAGE,display==Display.PAIR?5:2,example);
            faces.block(DrawFaces.USAGE,1,practice);
            faces.block(DrawFaces.USAGE,0,notes);
            faces.block(DrawFaces.USAGE,0,attribution);
            u.add(paper,faces,MATCH,0,1);
        }else{
            faces=null;
            if(detail){
                scroller=null;u.pad(body,0,0);hint=original.hint;
            }else{
                scroller=u.scroll(body);scroller.setFillViewport(true);scroller.setVerticalScrollBarEnabled(true);
                u.add(paper,scroller,MATCH,0,1);
            }
            u.gap(body,compact?0:6);
            u.add(body,title,MATCH,w.word.length()>35?100:compact?44:58);
            u.add(body,phonetics,MATCH,WRAP);
            u.gap(body,compact?9:13);divider();u.gap(body,compact?8:15);
            for(View section:new View[]{definition,memory,tryWord,example,practice,notes,attribution})
                u.add(body,section,MATCH,WRAP);
            u.gap(body,10);
            if(!detail)u.add(body,new Seal(u,w.tier),MATCH,0,1);
        }
        if(!this.answered && !externalAnswer) {
            boolean shortDraw=faces!=null && compact;
            foot=u.row();u.pad(foot,14,shortDraw?5:10);u.add(paper,foot,MATCH,shortDraw?58:71);
            u.add(foot,u.button("查看答案",INK,WHITE,this::showAnswer),MATCH,MATCH);
        }
        Bundle saved=owner==null || detail?null:owner.takeReading();
        restored=saved!=null && saved.getInt("card")==w.id && saved.getInt("mode")==mode &&
                saved.getInt("book")==sourceBook && saved.getBoolean("answered")==this.answered &&
                display.name().equals(saved.getString("display","FULL"));
        if(restored && !this.answered && mode==2)hint=saved.getBoolean("hint");
        render();
        if(detail && original.translated && toggleTranslation!=null)toggleTranslation.run();
        if(restored){
            if(saved.getBoolean("translated") && toggleTranslation!=null)toggleTranslation.run();
            if(offerPuzzle && this.answered && saved.containsKey("puzzle")){
                pendingPuzzle=saved.getBundle("puzzle");
                // The first frame after rotation must not flash the spelling.
                paper.setVisibility(INVISIBLE);
                androidx.core.view.OneShotPreDrawListener.add(this,()->post(()->{
                    if(u.modal==null && u.onPage(this))startPuzzle(pendingPuzzle);
                    pendingPuzzle=null;
                    if(quick==null)paper.setVisibility(VISIBLE);
                }));
            }
            if(faces!=null){
                faces.reveal(this.answered,saved.getInt("face"));
                if(pendingPuzzle==null && saved.getBoolean("expanded"))androidx.core.view.OneShotPreDrawListener.add(this,()->post(()->{
                    if(u.modal==null && u.onPage(this))fullText();
                }));
                return;
            }
            int section=saved.getInt("section",-1);
            if(section>=0 && section<body.getChildCount()){
                View anchor=body.getChildAt(section);
                androidx.core.view.OneShotPreDrawListener.add(this,()->{
                    int y=anchor.getTop()+Math.round(saved.getFloat("offset")*anchor.getHeight());
                    scroller.scrollTo(0,y);
                });
            }
        }
    }
    @Override protected void onDetachedFromWindow(){
        // A date change can replace the study page while the dialog is open.
        if(quick!=null)quick.close();
        super.onDetachedFromWindow();
    }
    private void fullText(){
        if(!u.onPage(this) || u.ctx instanceof MainActivity a && (a.busy || a.animating))return;
        u.speech.stop();
        // Render only the sections permitted by this mode. Never borrow a live
        // view, reveal a hidden answer or consume the Activity's reading state.
        WordSheet copy=new WordSheet(u,w,mode,answered,null,true,sourceBook,display,this,offerPuzzle);
        Popups popup=new Popups(u,answered?"完整内容":"回想提示");
        TextView close=u.button("返回卡片",INK,WHITE,()->{});
        u.add(copy.body,close,MATCH,48);
        expanded=copy;
        android.app.Dialog dialog=popup.content(copy.body,()->{
            if(expanded==copy)expanded=null;
            u.speech.stop();
        });
        close.setOnClickListener(v->dialog.dismiss());
        if(copy.translated || faces.page()==1){
            View focus=copy.exampleBox!=null?copy.exampleBox:copy.practice;
            androidx.core.view.OneShotPreDrawListener.add(focus,()->focus.requestRectangleOnScreen(
                    new Rect(0,0,focus.getWidth(),focus.getHeight()),true));
        }
    }
    private void startPuzzle(Bundle saved){
        if(detail){
            if(original.expanded!=this || !body.isShown())return;
            if(translated!=original.translated && original.toggleTranslation!=null)original.toggleTranslation.run();
            original.startPuzzle(saved);
            return;
        }
        if(!answered || !offerPuzzle || quick!=null || !u.onPage(this) ||
                !(u.ctx instanceof MainActivity a) || a.busy || a.animating)return;
        // Keep the original layout, scroll position and grading controls intact.
        // Blur alone would leave the spelling legible on some devices.
        paper.setVisibility(INVISIBLE);
        quick=new QuickDrill(a,w,sourceBook,display!=Display.FULL);
        quick.open(saved,()->{quick=null;paper.setVisibility(VISIBLE);});
    }
    // Preserve the section being read even if larger type or landscape rewraps the text.
    // The caller still determines the actual word, mode and whether the answer is visible.
    Bundle saveReading(){
        Bundle saved=new Bundle();
        saved.putInt("card",w.id);saved.putInt("mode",mode);saved.putInt("book",sourceBook);
        saved.putBoolean("answered",answered);saved.putBoolean("hint",hint);
        if(quick!=null)saved.putBundle("puzzle",quick.save());
        else if(pendingPuzzle!=null)saved.putBundle("puzzle",pendingPuzzle);
        boolean showing=expanded!=null && expanded.body.isShown();
        saved.putBoolean("expanded",showing);
        saved.putBoolean("translated",showing?expanded.translated:translated);
        saved.putString("display",display.name());
        if(faces!=null){saved.putInt("face",faces.page());return saved;}
        if(scroller==null)return saved;
        int y=scroller.getScrollY();
        for(int i=0;y>0 && i<body.getChildCount();i++){
            View section=body.getChildAt(i);
            if(y<section.getTop() || y>=section.getBottom())continue;
            saved.putInt("section",i);
            saved.putFloat("offset",(y-section.getTop())/(float)section.getHeight());
            break;
        }
        return saved;
    }
    private void cardHeader(LinearLayout head,int finish,String label){
        TextView rarity=u.chip(TIERS[w.tier],SOFT[w.tier],DARK[w.tier]);
        u.pad(rarity,8,2);rarity.setMinHeight(u.dp(28));
        u.add(head,rarity,WRAP,WRAP);
        u.gap(head,8);
        u.add(head,u.fitStart(label,9,13,SUB,true),0,MATCH,1);
        u.gap(head,6);
        if(finish>0){
            TextView badge=u.chip(Rewards.FINISH[finish],finish==2?SUN:AQUA,finish==2?DARK[3]:TEAL);
            u.pad(badge,6,2);u.add(head,badge,46,26);u.gap(head,5);
        }
        TextView sn=u.fit("NO. "+w.number(),8,12,SUB,true);
        sn.setTypeface(MONO);sn.setGravity(END|CENTER_VERTICAL);
        u.add(head,sn,0,MATCH,finish==0?1.55f:1.32f);
    }
    private void divider(){
        View cut=new View(getContext()){
            final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
            @Override protected void onDraw(Canvas c){
                p.setStrokeWidth(u.dp(1));p.setColor(u.colors.night?u.colors.surface(LINE):0xffc3d4ca);
                for(int i=0;i<getWidth();i+=u.dp(9))c.drawLine(i,getHeight()/2f,i+u.dp(5),getHeight()/2f,p);
            }
        };
        u.add(body,cut,MATCH,2);
    }
    @Override protected void dispatchDraw(Canvas canvas){
        super.dispatchDraw(canvas);
        if(foil!=null && presented)foil.draw(canvas,this);
    }
    void present(boolean fresh){
        if(presented)return;
        presented=true;
        if(foil!=null)invalidate();
        if(sounds!=null)sounds.ready(fresh && !restored);
    }
    boolean showHint(){
        if(mode!=2 || answered || hint)return false;
        hint=true;render();return true;
    }
    void showAnswer(){
        if(answered)return;
        answered=true;
        if(foot!=null){paper.removeView(foot);foot=null;}
        render();
        if(onAnswer!=null)onAnswer.run();
        u.haptics.fire(this,HapticPolicy.Cue.CONFIRM);
    }
    void showPriorStudy(Mastery history,int book){
        if(!answered || history==null)return;
        int source=history.confirmingBook(book,w.id);
        if(source>=0)field(notes,"跨书学习",WordIndex.NAMES[source]+"中已连续两次记住，近 7 天最后一次实测答对。本书进度单独计算。");
    }
    private void render() {
        boolean compact=u.compact();
        // Never construct an answer, even offscreen, until it has been requested.
        if(!soundShown){
            soundShown=mode!=2 || answered || hint;
            if(!soundShown)phonetics.show(u.mid("回想它的读音和含义",14,SUB,false),WRAP,0,4);
            else if(w.readings.isEmpty())phonetics.show(u.mid(w.ipa.isEmpty()?"暂无离线发音":"/"+w.ipa+"/",17,TEAL,false),WRAP,0,4);
            else{
                sounds=new PronunciationPanel(u,w,answered);
                phonetics.show(sounds,WRAP,0,4);
                if(presented)sounds.ready(true);
            }
        }else if(answered && sounds!=null)sounds.describe(true);
        if(faces==null){Motion.follow(u,example);Motion.follow(u,attribution);}
        if(answered) {
            TextView def=u.txt(w.meaning.replace('　','\n'),17,INK,true);def.setLineSpacing(u.dp(4),1.06f);
            definition.show(def,WRAP,0,6);
        } else if(mode==1 && !w.clue.isEmpty()){
            LinearLayout hintBox=u.col(),label=u.row();
            TextView tag=u.chip("语境提示",AQUA,TEAL);
            u.pad(tag,8,3);tag.setMinHeight(u.dp(26));
            u.add(label,tag,WRAP,WRAP);u.gap(label,8);
            // The example can use a later sense. Only expose grammatical labels.
            java.util.Set<String> tags=new java.util.LinkedHashSet<>();
            Matcher parts=PARTS.matcher(w.meaning);
            while(parts.find())tags.add(parts.group(1));
            TextView grammar=u.txt(String.join(" / ",tags),13,SUB,true);
            boolean large=getResources().getConfiguration().fontScale>1.4f;
            if(large)u.grow(label);
            else{u.add(label,grammar,0,WRAP,1);u.gap(label,6);}
            TextView mask=u.txt("▰ ▰ ▰",12,SUB,true);
            mask.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            u.add(label,mask,WRAP,WRAP);
            u.add(hintBox,label,MATCH,WRAP);u.gap(hintBox,8);
            TextView clue=u.txt(w.intermediateHint(),17,INK,true);
            clue.setBreakStrategy(android.graphics.text.LineBreaker.BREAK_STRATEGY_BALANCED);
            u.add(hintBox,clue,MATCH,WRAP);
            if(large){u.gap(hintBox,6);u.add(hintBox,grammar,MATCH,WRAP);}
            definition.show(hintBox,WRAP,0,5);
        } else if(mode==1) {
            String clue=w.partOfSpeech()+"  "+w.intermediateHint()+"  ▰ ▰ ▰";
            definition.show(u.txt(clue,17,INK,true),WRAP,0,5);
        } else {
            LinearLayout clue=u.col();u.gap(clue,9);
            u.add(clue,u.mid(hint?"词性提示   "+w.partOfSpeech():"先试着用中文解释这个词",16,INK,true),MATCH,WRAP);
            if(!hint && (!w.partOfSpeech().isEmpty() || !w.readings.isEmpty())){
                u.gap(clue,14);
                u.add(clue,u.button("给我提示",SOFT[w.tier],INK,()->{
                    if(detail)original.showHint();
                    if(showHint())u.haptics.fire(detail?original:this,HapticPolicy.Cue.SELECT);
                }),MATCH,46);
            }
            definition.show(clue,WRAP,0,4);
        }
        if(!w.example.isEmpty() && (answered || mode==1) && example.getChildCount()==0){
            u.gap(example,compact?12:18);
            LinearLayout ex=exampleBox=u.col();u.pad(ex,compact?10:14,compact?8:13);
            ex.setBackground(u.shape(u.colors.night?WASH:0xfff4f6f1,14));
            u.add(ex,u.txt("例句",12,TEAL,true),MATCH,WRAP);u.gap(ex,5);
            TextView line=u.txt(highlight(),16,INK,false);line.setLineSpacing(u.dp(3),1.08f);
            u.add(ex,line,MATCH,WRAP);u.add(example,ex,MATCH,WRAP);
            if(isAttachedToWindow())Motion.enter(u,example,0,7,Motion.SWAP,34);
        }
        if(answered){
            if(w.bilingual!=null && exampleBox!=null)exampleTools();
            if(display==Display.PAIR && !detail && w.example.isEmpty() && !w.readings.isEmpty()){
                u.gap(example,10);
                u.add(example,u.txt("听辨英美发音，再录下自己的读音作对比。",15,SUB,false),MATCH,WRAP);
                u.add(example,new PronunciationPanel(u,w,true),MATCH,WRAP);
            }
            if(!w.readings.isEmpty() && u.ctx instanceof MainActivity){
                MainActivity a=(MainActivity)u.ctx;
                LinearLayout actions=u.row();
                u.gap(practice,10);
                u.add(actions,u.button("单词跟读",AQUA,TEAL,()->a.readAlong.open(w,false)),0,45,1);
                if(w.bilingual!=null){
                    u.gap(actions,7);
                    u.add(actions,u.button("例句跟读",AQUA,TEAL,()->a.readAlong.open(w,true)),0,45,1);
                }
                u.add(practice,actions,MATCH,WRAP);
            }
            if(display!=Display.SIMPLE)extensions(compact);
            if(offerPuzzle){
                u.gap(tryWord,9);
                u.add(tryWord,u.button(QuickDrill.TITLE,MINT,INK,()->startPuzzle(null)),MATCH,48);
            }
            if(faces!=null){
                String first=w.meaning.split("[　；]",2)[0];
                faces.preview(definition,(first.length()>18?first.substring(0,17)+"…":first)+"  ›");
                if(w.morphology!=null && display==Display.PAIR)
                    faces.preview(memory,String.join(" + ",w.morphology.parts)+"  ›");
                if(w.readings.size()>1)faces.preview(phonetics,"英美发音 · "+w.readings.size()+" 组读音  ›");
                else if(w.readings.size()==1){
                    Reading r=w.readings.get(0);
                    faces.preview(phonetics,"英 /"+r.ukIpa+"/   美 /"+r.usIpa+"/");
                }
                if(!w.example.isEmpty())faces.preview(example,w.example);
            }
        }
        if(faces!=null)faces.reveal(answered,faces.page());
        if((answered || mode==1) && !w.source.isEmpty() && attribution.getChildCount()==0)source();
    }
    private void extensions(boolean compact){
        if(w.morphology!=null)showParts(w.morphology,compact);
        associations();
        if(memory.getChildCount()>0 && isAttachedToWindow())Motion.enter(u,memory,0,6,Motion.SWAP,18);
        if(!w.aliases.isEmpty()){
            boolean nonstandard=w.word.equals("Celsius")||w.word.equals("sober");
            String note=nonstandard?"（建议使用卡面拼写）":
                    w.word.equals("homosexual")?"（带冒犯意味，避免使用）":"";
            field(notes,"大纲并列词形",w.aliases+note);
        }
        if(!w.family.isEmpty())field(notes,"相关词",w.family);
        if(!w.frequency.label().isEmpty())field(notes,"高频词 · 样本统计",w.frequency.label());
        if(w.level>0 && u.ctx instanceof MainActivity){
            Store.State state=((MainActivity)u.ctx).state;
            if(state!=null && !state.dictionary.label(w).isEmpty())field(notes,"收录词书",state.dictionary.label(w));
        }
        if(notes.getChildCount()>0 && isAttachedToWindow())Motion.enter(u,notes,0,6,Motion.SWAP,56);
    }
    private void source(){
        u.gap(attribution,16);
        TextView src=u.txt("Tatoeba  #"+w.source+"  ·  "+w.author+"  ·  "+w.license,11,SUB,false);
        u.click(src,()->new Popups(u,"例句来源").message(
                "Tatoeba  ·  "+w.author+"\nhttps://tatoeba.org/en/sentences/show/"+w.source+"\n\n中文由拆词记据英文翻译，朗读由设备离线合成。\n\n"+w.license+"\n"+
                ("CC0".equals(w.license)?"https://creativecommons.org/publicdomain/zero/1.0/":"https://creativecommons.org/licenses/by/2.0/fr/"),
                "关闭"));
        src.setMinHeight(u.dp(44));
        u.add(attribution,src,MATCH,WRAP);
        if(isAttachedToWindow())Motion.enter(u,attribution,0,5,Motion.SWAP,68);
    }
    void showTranslation(){if(!restored && !translated && toggleTranslation!=null)toggleTranslation.run();}
    static void exampleAnswer(Ui u,LinearLayout box,Card card){
        if(card.example.isEmpty())return;
        u.gap(box,12);u.add(box,u.txt(card.example,17,INK,true),MATCH,WRAP);
        if(card.bilingual==null)return;
        u.gap(box,6);u.add(box,u.txt(card.bilingual.translation,15,SUB,false),MATCH,WRAP);u.gap(box,9);
        LinearLayout audio=u.row();
        for(boolean us:new boolean[]{false,true}){
            if(us)u.gap(audio,8);
            u.add(audio,u.button(us?"美音朗读":"英音朗读",AQUA,TEAL,()->
                u.speech.play(card,card.bilingual.audio,us,PronunciationPanel.speed(u),status->{
                    if(status==SpeechPlayer.Status.FAILED && u.ctx instanceof MainActivity)((MainActivity)u.ctx).toast("朗读未完成，请重试");
                })),0,46,1);
        }
        u.add(box,audio,MATCH,WRAP);
        if(!card.source.isEmpty())u.add(box,u.txt("Tatoeba  #"+card.source+"  ·  "+card.author+"  ·  "+card.license,11,SUB,false),MATCH,WRAP);
    }
    private void exampleTools(){
        LinearLayout tools=u.row();
        u.gap(exampleBox,6);
        TextView zh=u.txt(w.bilingual.translation,15,INK,false);
        zh.setLineSpacing(u.dp(3),1.05f);
        TextView toggle=u.fit("查看译文",10,14,TEAL,true);
        toggle.setBackground(u.shape(AQUA,12));
        toggle.setStateDescription("已收起");
        toggleTranslation=()->{
            boolean open=translated;
            translated=!open;
            Runnable change=()->{
                if(open)exampleBox.removeView(zh);
                else u.add(exampleBox,zh,MATCH,WRAP);
            };
            if(faces!=null)change.run();else Reflow.change(u,example,open,change);
            Motion.text(u,toggle,open?"查看译文":"收起译文");
            toggle.setStateDescription(open?"已收起":"已展开");
            View host=detail?body:this;
            if(!open && host.isLaidOut())androidx.core.view.OneShotPreDrawListener.add(host,()->{
                if(!translated)return;
                if(faces!=null){
                    if(quick==null && pendingPuzzle==null && !example.isShown() && u.onPage(faces) &&
                            (display==Display.SIMPLE || faces.page()==1)){
                        fullText();toggleTranslation.run();
                    }
                }else if(zh.isShown())zh.requestRectangleOnScreen(new Rect(0,0,zh.getWidth(),zh.getHeight()+u.dp(8)),u.glass.reduced());
            });
        };
        u.click(toggle,toggleTranslation);
        u.add(tools,toggle,0,48,1);
        for(boolean us:new boolean[]{false,true}){
            u.gap(tools,4);
            String label=us?"美音朗读":"英音朗读";
            TextView play=u.fit(label,10,14,TEAL,true);
            play.setContentDescription("播放例句，"+(us?"美音":"英音")+"，"+w.word);
            play.setBackground(u.shape(WHITE,12));
            u.click(play,()->{
                if(!isShown() || !isAttachedToWindow() || u.ctx instanceof MainActivity && ((MainActivity)u.ctx).busy)return;
                if(play.isSelected()){u.speech.stop();return;}
                u.speech.play(w,w.bilingual.audio,us,PronunciationPanel.speed(u),status->{
                    if(!u.onPage(play) && !(detail && play.isShown()))return;
                    boolean loading=status==SpeechPlayer.Status.PREPARING,playing=status==SpeechPlayer.Status.PLAYING;
                    play.setSelected(playing||loading);
                    Motion.text(u,play,loading?"准备中":playing?"停止朗读":label);
                    play.setContentDescription((playing || loading?"停止":"播放")+"例句，"+(us?"美音":"英音")+"，"+w.word);
                    play.setBackground(u.shape(playing||loading?AQUA:WHITE,12));
                    if(status==SpeechPlayer.Status.FAILED && u.ctx instanceof MainActivity)
                        ((MainActivity)u.ctx).toast("暂时无法朗读，请再次点按重试");
                });
            });
            u.add(tools,play,0,48,1);
        }
        u.add(exampleBox,tools,MATCH,WRAP);
    }
    private static final Pattern PARTS=Pattern.compile("(?:^|　)((?:[a-z]+\\.)+|情态动词)");
    private void showParts(Morphology m,boolean compact){
        u.gap(memory,compact?10:14);
        LinearLayout title=u.row();u.add(title,u.icon(STACK,TEAL),17,17);u.gap(title,5);
        u.add(title,u.txt("拆词记忆",14,TEAL,true),0,WRAP,1);u.add(memory,title,MATCH,WRAP);
        u.gap(memory,8);
        boolean vertical=getResources().getConfiguration().fontScale>=1.45f ||
                (m.parts.length>2 && (u.narrowSide() || u.wide()));
        LinearLayout parts=vertical?u.col():u.row();
        int[] colors=u.colors.night?new int[]{TEAL,DARK[2],DARK[3],DARK[1]}:new int[]{TEAL,0xff7046a5,0xff88530e,0xff265c95};
        int[] fills={AQUA,SOFT[2],SOFT[3],SOFT[1]};
        for(int i=0;i<m.parts.length;i++){
            int color="前缀".equals(m.types[i])?1:"后缀".equals(m.types[i])?2:i>0 && !"前缀".equals(m.types[0])?3:0;
            LinearLayout tile=vertical?u.row():u.col();
            tile.setGravity(CENTER);u.pad(tile,6,7);tile.setBackground(u.shape(fills[color],13));
            if(i>0){
                if(vertical)u.gap(parts,5);
                else u.add(parts,u.fit("+",9,15,SUB,true),16,32);
            }
            if(("词根".equals(m.types[i]) || "前缀".equals(m.types[i]) || "后缀".equals(m.types[i])) &&
                    u.ctx instanceof MainActivity){
                int slot=i;
                tile.setContentDescription(m.types[i]+" "+m.parts[i]+"，"+m.glosses[i]+"，查看关联词");
                u.click(tile,13,()->related(m.types[slot],m.parts[slot]));
            }
            TextView part=u.fit(m.parts[i],9,19,colors[color],true);
            TextView type=u.fit(m.types[i],8,11,colors[color],false);
            TextView gloss=u.fit(m.glosses[i],8,13,INK,true);
            if(vertical){
                u.add(tile,part,0,36,1.25f);u.add(tile,type,0,36,.88f);
                u.add(tile,gloss,0,36,1.5f);u.add(parts,tile,MATCH,WRAP);
            }else{
                u.add(tile,type,MATCH,17);u.add(tile,part,MATCH,28);
                u.add(tile,gloss,MATCH,22);u.add(parts,tile,0,WRAP,1);
            }
            if(isAttachedToWindow())Motion.enter(u,tile,vertical?0:4,vertical?5:2,Motion.QUICK,32+MotionSpec.stagger(i));
        }
        u.add(memory,parts,MATCH,WRAP);u.gap(memory,8);
        TextView hint=u.txt(m.hint,14,INK,false);hint.setLineSpacing(u.dp(3),1.07f);
        u.add(memory,hint,MATCH,WRAP);
    }
    private void associations(){
        if(!(u.ctx instanceof MainActivity))return;
        Store.State state=((MainActivity)u.ctx).state;
        if(state==null)return;
        java.util.List<WordIndex.Association> links=state.dictionary.related(w.id);
        if(links.isEmpty())return;
        // A phrase belongs to this exact sense. Show one cue before the example
        // when there is no breakdown, keeping all other links after read-along.
        WordIndex.Association first=null;
        if(w.morphology==null){
            first=links.get(0);
            for(WordIndex.Association link:links)if(link.other==0){first=link;break;}
        }
        boolean more=false;
        for(WordIndex.Association link:links){
            boolean lead=link==first;
            LinearLayout section=lead?memory:notes;
            if(lead || !more){
                u.gap(section,lead?12:17);
                String title=lead || first==null?"联想记忆":"更多联想";
                u.add(section,u.txt(title,14,TEAL,true),MATCH,WRAP);
                if(!lead)more=true;
            }
            Card target=link.other==0?null:state.word(link.other);
            LinearLayout box=u.col(),line=u.row();
            u.pad(box,11,10);box.setBackground(u.shape(lead?AQUA:WASH,14));
            int chip=lead?WHITE:AQUA;
            u.add(line,u.chip(link.kind,chip,TEAL),WRAP,28);u.gap(line,7);
            String label=target==null?link.example:target.word;
            if(lead && faces!=null)faces.preview(memory,label+"  ›");
            if(target!=null && target.word.equals(w.word))
                label+=" · "+target.meaning.split("[，　]",2)[0];
            u.add(line,u.txt(label,16,INK,true),0,WRAP,1);
            if(target!=null){
                u.add(line,u.icon(Ui.RIGHT,TEAL),17,17);
                u.click(box,14,()->new Popups(u,target.word).word(target,null));
            }
            u.add(box,line,MATCH,WRAP);u.gap(box,6);
            u.add(box,u.txt(link.note,14,lead?INK:SUB,false),MATCH,WRAP);
            u.gap(section,8);u.add(section,box,MATCH,WRAP);
        }
    }
    private void related(String type,String part){
        MainActivity a=(MainActivity)u.ctx;
        if(a.state==null || a.busy)return;
        java.util.List<Card> words=new java.util.ArrayList<>();
        boolean local=sourceBook>=0;
        for(Card card:local?a.state.album(sourceBook).cards:a.state.dictionary.all){
            Morphology m=card.morphology;
            if(m==null || card.id==w.id)continue;
            for(int j=0;j<m.parts.length;j++)if(type.equals(m.types[j]) && part.equals(m.parts[j])){words.add(card);break;}
        }
        String title=(local?WordIndex.NAMES[sourceBook]+"  ·  ":"")+type+" "+part;
        if(words.isEmpty()){new Popups(u,title).message("暂无其他关联词。","关闭");return;}
        String[] options=new String[words.size()];
        for(int i=0;i<options.length;i++){
            Card card=words.get(i);String text=card.meaning.split("　",2)[0];
            options[i]=card.word+"　"+(text.length()>35?text.substring(0,35)+"…":text);
        }
        new Popups(u,title).choices(options,-1,i->{
            Card selected=words.get(i);
            new Popups(u,selected.word).word(selected,()->related(type,part));
        });
    }
    private void field(LinearLayout content,String name,String value){
        u.gap(content,12); u.add(content,u.txt(name+"   "+value,14,SUB,false),MATCH,WRAP);
    }
    private CharSequence highlight(){
        SpannableString s=new SpannableString(w.example);
        Matcher m=Pattern.compile("(?iu)(?<![\\p{L}])"+Pattern.quote(w.word)+"(?![\\p{L}])").matcher(s);
        while(m.find()){
            s.setSpan(new ForegroundColorSpan(u.colors.foreground(TEAL)),m.start(),m.end(),Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            s.setSpan(new StyleSpan(Typeface.BOLD),m.start(),m.end(),Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        return s;
    }

    private static final class Seal extends View {
        private static Bitmap logo;
        final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
        final Path star=new Path();
        final RectF area=new RectF();
        final Ui u;
        final int tier;
        Seal(Ui u,int tier){
            super(u.ctx);this.u=u;this.tier=tier;
            if(logo!=null)return;
            logo=Bitmap.createBitmap(240,236,Bitmap.Config.ARGB_8888);
            Canvas art=new Canvas(logo);
            art.translate(118,100);art.scale(1.25f,1.25f);
            new FoilArt(art).character();
            FoilArt.face(art,p,star,0,1,2);
        }
        @Override protected void onDraw(Canvas c){
            int h=getHeight(),w=getWidth();
            if(h<u.dp(46))return;
            float size=Math.min(u.dp(95),h*.83f);
            float y=h*.48f;
            area.set((w-size)*.5f,y-size*.49f,(w+size)*.5f,y+size*.49f);
            p.setAlpha(95);c.drawBitmap(logo,null,area,p);
            for(int j=-1;j<=1;j+=2){
                p.setColor(GLOW[tier]);p.setAlpha(141);
                c.drawPath(FoilArt.star(w*.5f+size*.68f*j,y+j*size*.1f,size*.092f,star),p);
                c.drawCircle(w*.5f+size*.56f*j,y-j*size*.18f,size*.024f,p);
            }
        }
    }
    static View back(Ui u) {
        return new View(u.ctx){
            final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
            final Path q=new Path();
            @Override protected void onDraw(Canvas c){
                float w=getWidth(),h=getHeight();
                p.setStyle(Paint.Style.FILL);p.setColor(INK);
                c.drawRoundRect(0,0,w,h,u.dp(26),u.dp(26),p);
                p.setColor(MINT);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(u.dp(2));
                c.drawRoundRect(u.dp(10),u.dp(10),w-u.dp(10),h-u.dp(10),u.dp(18),u.dp(18),p);
                c.translate(w/2,h/2);float s=Math.min(w/260,h/320);c.scale(s,s);
                for(int i=0;i<12;i++){
                    c.rotate(30);
                    c.drawLine(0,75,0,90,p);
                }
                p.setColor(SUN);p.setStyle(Paint.Style.FILL);c.drawPath(FoilArt.star(0,0,68,q),p);
                p.setColor(WHITE);p.setTextAlign(Paint.Align.CENTER);p.setTypeface(HEAVY);p.setTextSize(13);
                c.drawText("C H A I   C I   J I",0,132,p);
            }
        };
    }
}
