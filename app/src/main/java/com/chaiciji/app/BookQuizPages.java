package com.chaiciji.app;

import android.database.Cursor;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.widget.*;
import java.util.*;
import static com.chaiciji.app.Ui.*;
import static com.chaiciji.app.Rules.*;

/** Each round belongs to one book. Unvoiced user words can still be tested by definition. */
final class BookQuizPages {
    private static final String[] KINDS={"混合测试","听音拼写","中文选词","看义拼写","例句填空"};
    private final BookPages pages;
    private final Screens s;
    private final MainActivity a;
    private final Ui u;
    private boolean mistakes,sampling,fromReport;
    private Long quickDay; // Only the optional post-study quiz expires at the local day boundary.
    private int kind,size,index;
    private String uid;
    private final List<Quiz.Question> questions=new ArrayList<>();
    private final ArrayList<String> submitted=new ArrayList<>();
    private EditText field;
    private String pending,restoringDraft;

    BookQuizPages(BookPages pages){this.pages=pages;s=pages.s;a=s.a;u=s.u;}
    void save(Bundle b){
        if(s.route==null || !s.route.startsWith("bookQuiz"))return;
        b.putBoolean("quizErrors",mistakes);b.putInt("volumeQuizKind",kind);b.putInt("volumeQuizSize",size);
        b.putBoolean("volumeSample",sampling);b.putBoolean("volumeReport",fromReport);
        if(quickDay!=null)b.putLong("volumeQuickDay",quickDay);
        if(s.route.equals("bookQuizSetup"))return;
        b.putString("volumeQuizId",uid);b.putInt("volumeSlot",index);
        b.putStringArrayList("volumeAnswers",new ArrayList<>(submitted));
        b.putString("volumePending",pending);
        if(field!=null)b.putString("volumeDraft",field.getText().toString());
        else if(restoringDraft!=null)b.putString("volumeDraft",restoringDraft);
        b.putInt("volumeQuestions",questions.size());
        for(int i=0;i<questions.size();i++){
            Quiz.Question q=questions.get(i);
            int[] item=new int[3+q.options.size()];
            item[0]=q.word.id;item[1]=q.kind;item[2]=q.hint?1:0;
            for(int n=0;n<q.options.size();n++)item[n+3]=q.options.get(n).id;
            b.putIntArray("volumeQuestion"+i,item);
        }
    }
    boolean restore(Bundle b,String route){
        if(!route.startsWith("bookQuiz"))return false;
        mistakes=b.getBoolean("quizErrors");kind=b.getInt("volumeQuizKind");size=b.getInt("volumeQuizSize");
        sampling=b.getBoolean("volumeSample");fromReport=b.getBoolean("volumeReport");
        quickDay=b.containsKey("volumeQuickDay")?b.getLong("volumeQuickDay"):null;
        if(quickDay!=null && (pages.book().custom() || quickDay!=pages.book().date)){
            finishQuickQuiz();return true;
        }
        if(fromReport)s.reports.restoreFilters(b);
        if(route.equals("bookQuizSetup")){setup(mistakes);return true;}
        uid=b.getString("volumeQuizId");index=b.getInt("volumeSlot");
        submitted.clear();submitted.addAll(b.getStringArrayList("volumeAnswers"));
        questions.clear();
        for(int i=0;i<b.getInt("volumeQuestions");i++){
            int[] item=b.getIntArray("volumeQuestion"+i);
            Card word=pages.card(item[0]);
            if(word==null){finishRound();return true;}
            List<Card> options=new ArrayList<>();
            for(int n=3;n<item.length;n++){
                Card option=pages.card(item[n]);
                if(option==null){finishRound();return true;}
                options.add(option);
            }
            questions.add(new Quiz.Question(word,item[1],options,item[2]!=0));
        }
        if(sampling || quickDay!=null)restoreScoredRound(b,route);
        else if(route.equals("bookQuizResult"))result();
        else if(b.getString("volumePending")!=null)submit(b.getString("volumePending"));
        else render(b.getString("volumeDraft",""));
        return true;
    }
    private void restoreScoredRound(Bundle b,String route){
        // A first submission can finish after Android saved the draft.
        s.route=route;pending=b.getString("volumePending");restoringDraft=b.getString("volumeDraft","");
        int book=pages.book().id;
        List<String> saved=new ArrayList<>();
        a.update(db->{
            saved.clear();
            try(Cursor c=db.getReadableDatabase().rawQuery(
                    "SELECT response FROM book_answers WHERE quiz=? AND book=? ORDER BY slot",new String[]{uid,""+book})){
                while(c.moveToNext())saved.add(c.getString(0));
            }
        },token->{
            submitted.clear();submitted.addAll(saved);
            if(quickDay!=null && quickDay!=pages.book().date){finishQuickQuiz();return;}
            if("bookQuizResult".equals(route) && (quickDay!=null || submitted.size()==questions.size()))result();
            else if(submitted.size()==index+1)render("");
            else if(submitted.size()!=index || index>=questions.size())finishRound();
            else if(pending!=null)commit(pending);
            else render(restoringDraft);
        },false);
    }
    void setup(boolean wrongOnly){
        quickDay=null;sampling=fromReport=false;mistakes=wrongOnly;
        Books.Volume v=pages.book();
        LinearLayout body=u.col(),form=s.panel(WHITE);
        int count=mistakes?v.mistakes.size():v.learned.size();
        u.add(form,u.txt(v.name+" · "+(mistakes?"错词":"已学")+" "+count+" 词",17,INK,true),MATCH,WRAP);
        u.gap(form,14);
        for(int i=0;i<KINDS.length;i+=2){
            LinearLayout row=u.row();
            for(int j=i;j<Math.min(KINDS.length,i+2);j++){
                int option=j;
                if(j>i)u.gap(row,8);
                TextView button=u.button(KINDS[j],kind==j?INK:WASH,kind==j?WHITE:INK,()->{
                    if(!a.busy){kind=option;setup(mistakes);}
                });
                button.setSelected(kind==j);u.add(row,button,0,48,1);
            }
            u.add(form,row,MATCH,WRAP);u.gap(form,8);
        }
        u.gap(form,8);u.add(form,u.txt("每轮题数",15,INK,true),MATCH,WRAP);u.gap(form,9);
        u.add(form,u.segment(new String[]{"5 题","10 题","20 题"},size,i->size=i),MATCH,48);
        u.gap(form,12);
        String note=kind==1?"只抽取有离线发音的词。":kind==2?"需要至少两个释义可区分的已学词。":
                kind==3?"看释义写英文，适合自填词。":kind==4?"仅从有例句的已学词中抽题。":"自动搭配题型。没有发音的词可看义拼写。";
        u.add(form,u.txt(note+"题量不足时按可用数量出题，同一拼写每轮只出现一次。",14,SUB,false),MATCH,WRAP);
        u.add(body,form,MATCH,WRAP);u.gap(body,14);
        u.add(body,u.button("开始测试",MINT,INK,this::start),MATCH,51);
        u.gap(body,10);
        u.add(body,u.txt("答错会记入本书错词，复习最晚提前到明天。测试不改变自评次数，内置词书答对可累计升金进度。",14,SUB,false),MATCH,WRAP);
        s.subpage("bookQuizSetup",mistakes?"错词练习":"词书测试",body,null,()->{
            if(mistakes)pages.list(4);else pages.dashboard();
        });
    }
    private void start(){
        if(a.busy)return;
        Books.Volume v=pages.book();
        if(mistakes?v.mistakes.isEmpty():v.learned.isEmpty()){
            a.toast(mistakes?"本书暂时没有错词":"请先学习本书的单词");return;
        }
        int format=kind,amount=size;
        boolean wrongOnly=mistakes;
        List<Quiz.Question> built=new ArrayList<>();
        a.update(db->{
            built.clear();
            built.addAll(draw(v,db.catalog.dictionary,wrongOnly,format,Quiz.SIZES[amount]));
        },session->{
            if(built.isEmpty()){
                a.toast(format==4?"当前范围内没有带例句的已学词":format==3 || format==0?"请为单词补充能提示词义的释义":"当前题型没有合适的词，试试看义拼写");return;
            }
            kind=format;size=amount;mistakes=wrongOnly;
            begin(built);
        });
    }
    void sample(List<Quiz.Question> built,boolean report){
        quickDay=null;sampling=true;fromReport=report;mistakes=false;
        begin(built);
    }
    boolean inQuickQuiz(){
        return quickDay!=null && ("bookQuizQuestion".equals(s.route) || "bookQuizResult".equals(s.route));
    }
    void finishQuickQuiz(){
        u.dismissKeyboard(field);u.speech.stop();
        quickDay=null;
        pages.dashboard();
    }
    void quickQuiz(){
        Books.Volume v=pages.book();
        if(a.busy || v.custom())return;
        List<Quiz.Question> built=new ArrayList<>();
        a.update(db->{
            built.clear();
            built.addAll(Books.quickQuiz(db.getReadableDatabase(),v,new Random()));
        },ignored->{
            if(v.date!=pages.book().date){finishQuickQuiz();return;}
            if(built.isEmpty()){a.toast("今天还没有可测的词");return;}
            mistakes=sampling=fromReport=false;
            quickDay=v.date;
            begin(built);
        });
    }
    private void begin(List<Quiz.Question> built){
        questions.clear();questions.addAll(built);submitted.clear();pending=null;
        uid=UUID.randomUUID().toString();index=0;render("");
    }
    private static List<Quiz.Question> draw(Books.Volume v,WordIndex dictionary,boolean mistakes,int kind,int limit){
        List<Quiz.Question> questions=new ArrayList<>();
        List<Card> pool=new ArrayList<>(),known=new ArrayList<>();
        for(int id:v.learned.keySet()){
            Card word=v.card(dictionary,id);
            if(word==null)continue;
            known.add(word);
            if(!mistakes || v.mistakes.contains(id))pool.add(word);
        }
        Random random=new Random();
        if(kind==4)return Quiz.draw(pool,known,v.words,Quiz.CLOZE,limit,random);
        if(kind!=3){
            int type=kind==1?Quiz.SPELL:kind==2?Quiz.CHOICE:Quiz.MIX;
            questions.addAll(Quiz.draw(pool,known,v.words,type,limit,random));
        }
        if(kind==0 || kind==3)Quiz.fillText(questions,pool,limit,random);
        return questions;
    }
    private boolean correct(int i){
        return questions.get(i).right(submitted.get(i));
    }
    private void render(String draft){
        Quiz.Question q=questions.get(index);
        boolean done=index<submitted.size();
        field=null;pending=restoringDraft=null;
        LinearLayout root=u.col(),body=u.col();
        String heading=q.kind==Books.TEXT?"看义拼写":Quiz.KINDS[q.kind];
        if(sampling)heading=pages.book().name+" · 掌握抽测";
        if(quickDay!=null)heading=pages.book().name+" · 随堂小测";
        if(done)heading=correct(index)?"回答正确":"回答错误";
        u.pad(body,18,8);
        if(done){
            if(!correct(index)){
                String given=submitted.get(index);
                String message=given.isEmpty()?"已查看答案":"你的答案  "+given;
                if(sampling || quickDay!=null)message+="  ·  已加入本书错词";
                u.add(body,u.fitStart(message,9,15,SUB,true),MATCH,34);
            }
            WordSheet face=new WordSheet(u,q.word,0,true,null,false,pages.book().id);
            if(q.kind==Quiz.CLOZE)face.showTranslation();
            u.add(body,face,MATCH,0,1);u.gap(body,11);
            boolean last=index+1==questions.size();
            LinearLayout actions=u.row();
            if(quickDay!=null && !last){
                u.add(actions,u.button("提前结束",WASH,TEAL,this::exitQuestion),0,49,1);
                u.gap(actions,9);
            }
            u.add(actions,u.button(last?"查看成绩":"下一题",MINT,INK,()->{
                if(a.busy || !u.onPage(face))return;
                if(last)result();else{index++;render("");}
            }),0,49,1.5f);
            u.add(body,actions,MATCH,WRAP);
            u.add(root,body,MATCH,0,1);
            s.quizStep("bookQuizQuestion",heading,index,questions.size(),true,root,this::exitQuestion);
            face.present(false);
            return;
        }
        LinearLayout form=s.panel(WHITE);
        if(q.kind==Quiz.CLOZE){
            u.add(form,u.txt(Quiz.mask(q.word),21,INK,true),MATCH,WRAP);u.gap(form,10);
            u.add(form,u.txt(Quiz.definition(q.word),15,TEAL,true),MATCH,WRAP);
        }else if(q.kind==Quiz.SPELL){
            u.add(form,u.txt("听发音，写出单词",18,INK,true),MATCH,WRAP);u.gap(form,10);
            LinearLayout pair=u.row();
            for(boolean us:new boolean[]{false,true}){
                if(us)u.gap(pair,8);
                String label=us?"播放美音":"播放英音";
                TextView play=u.button(label,AQUA,TEAL,()->{});
                u.click(play,()->{
                    if(a.busy)return;
                    u.speech.play(q.word,q.word.primaryReading(),us,PronunciationPanel.speed(u),status->{
                        if(!u.onPage(play))return;
                        Motion.text(u,play,status==SpeechPlayer.Status.PLAYING?"正在播放":status==SpeechPlayer.Status.PREPARING?"准备中":label);
                        if(status==SpeechPlayer.Status.FAILED)a.toast("无法朗读，请重试或切换到看义拼写");
                    });
                });
                u.add(pair,play,0,50,1);
            }
            u.add(form,pair,MATCH,WRAP);
            if(q.hint){u.gap(form,10);u.add(form,u.txt("同音提示  "+Quiz.definition(q.word),15,SUB,false),MATCH,WRAP);}
        }else{
            u.add(form,u.txt(q.kind==Quiz.CHOICE?"选出对应的单词":"写出对应的单词",15,TEAL,true),MATCH,WRAP);
            u.gap(form,10);u.add(form,u.txt(Quiz.definition(q.word),20,INK,true),MATCH,WRAP);
        }
        u.add(body,form,MATCH,WRAP);u.gap(body,15);
        if(q.kind==Quiz.CHOICE){
            for(Card option:q.options){
                TextView item=u.button(option.word,AQUA,INK,()->{if(u.onPage(root))submit(option.word);});
                item.setMaxLines(2);u.add(body,item,MATCH,53);u.gap(body,9);
            }
        }else{
            field=u.field("输入英文",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS,80);
            field.setContentDescription("拼写答案");field.setText(draft);field.setSelection(draft.length());
            field.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
            field.setOnEditorActionListener((view,action,event)->{
                if(view==field && u.onPage(root))submit(view.getText().toString());
                return true;
            });
            u.add(body,field,MATCH,WRAP);u.gap(body,12);
        }
        if(sampling || quickDay!=null){
            u.gap(body,10);
            u.add(body,u.button("不会，查看答案",WASH,SUB,()->{if(u.onPage(root))commit("");}),MATCH,48);
            u.add(body,u.fit("查看答案会计为本题答错",9,12,SUB,false),MATCH,25);
        }
        if(quickDay!=null){
            u.gap(body,6);
            u.add(body,u.button("提前结束",WHITE,TEAL,this::exitQuestion),MATCH,48);
            u.add(body,u.fit("只保留已答题目的成绩",10,13,SUB,false),MATCH,25);
        }
        u.add(root,u.scroll(body),MATCH,0,1);
        if(q.kind!=Quiz.CHOICE){
            LinearLayout foot=u.col();u.pad(foot,18,9);
            foot.setId(R.id.motion_anchor);
            u.add(foot,u.button("提交答案",MINT,INK,()->{if(u.onPage(root))submit(field.getText().toString());}),MATCH,49);
            u.add(root,foot,MATCH,WRAP);
        }
        s.quizStep("bookQuizQuestion",heading,index,questions.size(),false,root,this::exitQuestion);
    }
    private void exitQuestion(){
        if(a.busy || !"bookQuizQuestion".equals(s.route))return;
        u.dismissKeyboard(field);
        if(quickDay!=null)result();
        else if(sampling)finishRound();else setup(mistakes);
    }
    private void finishRound(){
        u.speech.stop();
        if(quickDay!=null){finishQuickQuiz();return;}
        if(fromReport)s.reports.resume();
        else if(sampling)pages.stats(pages.book().id);
        else pages.dashboard();
    }
    private void submit(String text){
        String value=text.trim();
        if(value.isEmpty()){a.toast("请先填写答案");return;}
        commit(value);
    }
    private void commit(String value){
        if(a.busy || submitted.size()!=index)return;
        int slot=index,id=pages.book().id;
        Long day=quickDay;
        Quiz.Question q=questions.get(slot);
        if(field!=null)u.dismissKeyboard(field);
        u.speech.stop();pending=value;
        String round=uid;
        String[] answer=new String[1];
        a.update(db->answer[0]=Books.submitQuizAnswer(db,id,q,round,slot,value,day,System.currentTimeMillis()),token->{
            pending=null;
            if(answer[0]==null || day!=null && pages.book().date!=day){finishQuickQuiz();return;}
            submitted.add(answer[0]);render("");
        });
    }
    private void result(){
        u.speech.stop();field=null;
        LinearLayout body=u.col(),hero=s.panel(INK),errors=s.panel(WHITE);
        int right=0;
        for(int i=0;i<submitted.size();i++){
            if(correct(i)){right++;continue;}
            Card card=questions.get(i).word;
            u.add(errors,u.txt(card.word,18,INK,true),MATCH,WRAP);
            u.add(errors,u.txt(card.meaning,14,SUB,false),MATCH,WRAP);u.gap(errors,10);
        }
        if(submitted.isEmpty())u.add(hero,u.txt("本轮未答题",24,WHITE,true),MATCH,WRAP);
        else{
            u.add(hero,u.txt("答对 "+right+" / "+submitted.size()+" 题",24,WHITE,true),MATCH,WRAP);u.gap(hero,12);
            u.add(hero,u.track(right,submitted.size(),MINT,0x44ffffff),MATCH,7);
        }
        if(quickDay!=null && submitted.size()<questions.size()){
            u.gap(hero,10);
            u.add(hero,u.txt("未答 "+(questions.size()-submitted.size())+" 题，不计分",14,MINT,false),MATCH,WRAP);
        }
        if(quickDay!=null)s.dashboard.weekly(hero);
        u.add(body,hero,MATCH,WRAP);u.gap(body,16);
        if(right<submitted.size()){
            s.label(body,"本轮错词");u.add(body,errors,MATCH,WRAP);u.gap(body,12);
            if(!sampling && quickDay==null){u.add(body,u.button("错词练习",AQUA,TEAL,()->setup(true)),MATCH,49);u.gap(body,10);}
        }
        if(quickDay!=null){
            s.dashboard.earnings(body,pages.book().id);
            u.add(body,u.button("再测一次",AQUA,TEAL,this::quickQuiz),MATCH,49);u.gap(body,10);
        }
        u.add(body,u.button(sampling?"返回统计":"返回词书",MINT,INK,this::finishRound),MATCH,50);
        s.subpage("bookQuizResult","测试完成",body,null,this::finishRound);
    }
}
