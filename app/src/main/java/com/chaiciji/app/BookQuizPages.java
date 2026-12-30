package com.chaiciji.app;

import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.widget.*;
import java.util.*;
import static com.chaiciji.app.Ui.*;
import static com.chaiciji.app.Rules.*;

/** Tests draw from the active book only. Unvoiced user words can still be tested by definition. */
final class BookQuizPages {
    private static final String[] KINDS={"混合测试","听音拼写","中文选词","看义拼写","例句填空"};
    private final BookPages pages;
    private final Screens s;
    private final MainActivity a;
    private final Ui u;
    private boolean mistakes;
    private int kind,size,index;
    private String uid;
    private final List<Quiz.Question> questions=new ArrayList<>();
    private final ArrayList<String> submitted=new ArrayList<>();
    private EditText field;
    private String pending;

    BookQuizPages(BookPages pages){this.pages=pages;s=pages.s;a=s.a;u=s.u;}
    void save(Bundle b){
        if(s.route==null || !s.route.startsWith("bookQuiz"))return;
        b.putBoolean("quizErrors",mistakes);b.putInt("volumeQuizKind",kind);b.putInt("volumeQuizSize",size);
        if(s.route.equals("bookQuizSetup"))return;
        b.putString("volumeQuizId",uid);b.putInt("volumeSlot",index);
        b.putStringArrayList("volumeAnswers",new ArrayList<>(submitted));
        b.putString("volumePending",pending);
        if(field!=null)b.putString("volumeDraft",field.getText().toString());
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
        if(route.equals("bookQuizSetup")){setup(mistakes);return true;}
        uid=b.getString("volumeQuizId");index=b.getInt("volumeSlot");
        submitted.clear();submitted.addAll(b.getStringArrayList("volumeAnswers"));
        questions.clear();
        for(int i=0;i<b.getInt("volumeQuestions");i++){
            int[] item=b.getIntArray("volumeQuestion"+i);
            Card word=pages.card(item[0]);
            if(word==null){pages.dashboard();return true;}
            List<Card> options=new ArrayList<>();
            for(int n=3;n<item.length;n++){
                Card option=pages.card(item[n]);
                if(option==null){pages.dashboard();return true;}
                options.add(option);
            }
            questions.add(new Quiz.Question(word,item[1],options,item[2]!=0));
        }
        if(route.equals("bookQuizResult"))result();
        else if(b.getString("volumePending")!=null)submit(b.getString("volumePending"));
        else render(b.getString("volumeDraft",""));
        return true;
    }
    void setup(boolean wrongOnly){
        mistakes=wrongOnly;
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
            questions.clear();questions.addAll(built);submitted.clear();pending=null;
            uid=UUID.randomUUID().toString();index=0;render("");
        });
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
        if(kind==0 || kind==3){
            Set<String> used=new HashSet<>();
            for(Quiz.Question q:questions)used.add(q.word.spell);
            Collections.shuffle(pool,random);
            for(Card word:pool){
                if(questions.size()>=limit)break;
                if(!used.contains(word.spell) && !Quiz.definition(word).isEmpty()){
                    used.add(word.spell);questions.add(new Quiz.Question(word,Books.TEXT,Collections.emptyList(),false));
                }
            }
        }
        return questions;
    }
    private boolean correct(int i){
        return questions.get(i).right(submitted.get(i));
    }
    private void render(String draft){
        Quiz.Question q=questions.get(index);
        boolean done=index<submitted.size();
        field=null;pending=null;
        LinearLayout root=u.col(),body=u.col();
        String heading=q.kind==Books.TEXT?"看义拼写":Quiz.KINDS[q.kind];
        if(done)heading=correct(index)?"回答正确":"回答错误";
        u.pad(body,18,8);
        if(done){
            if(!correct(index))u.add(body,u.fitStart("你的答案  "+submitted.get(index),9,15,SUB,true),MATCH,34);
            WordSheet face=new WordSheet(u,q.word,0,true,null);
            if(q.kind==Quiz.CLOZE)face.showTranslation();
            u.add(body,face,MATCH,0,1);u.gap(body,11);
            boolean last=index+1==questions.size();
            u.add(body,u.button(last?"查看成绩":"下一题",MINT,INK,()->{
                if(a.busy || !u.onPage(face))return;
                if(last)result();else{index++;render("");}
            }),MATCH,49);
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
        u.dismissKeyboard(field);
        setup(mistakes);
    }
    private void submit(String text){
        if(a.busy || submitted.size()>index)return;
        String value=text.trim();
        if(value.isEmpty()){a.toast("请先填写答案");return;}
        int slot=index,id=pages.book().id;
        Quiz.Question q=questions.get(slot);
        if(field!=null)u.dismissKeyboard(field);
        u.speech.stop();pending=value;
        a.update(db->Books.answer(db,id,q.word.id,uid,slot,q.kind,value,System.currentTimeMillis()),token->{
            pending=null;submitted.add(value);render("");
        });
    }
    private void result(){
        LinearLayout body=u.col(),hero=s.panel(INK),errors=s.panel(WHITE);
        int right=0;
        for(int i=0;i<submitted.size();i++){
            if(correct(i)){right++;continue;}
            Card card=questions.get(i).word;
            u.add(errors,u.txt(card.word,18,INK,true),MATCH,WRAP);
            u.add(errors,u.txt(card.meaning,14,SUB,false),MATCH,WRAP);u.gap(errors,10);
        }
        u.add(hero,u.txt("答对 "+right+" / "+submitted.size()+" 题",24,WHITE,true),MATCH,WRAP);u.gap(hero,12);
        u.add(hero,u.track(right,submitted.size(),MINT,0x44ffffff),MATCH,7);
        u.add(body,hero,MATCH,WRAP);u.gap(body,16);
        if(right<submitted.size()){
            s.label(body,"本轮错词");u.add(body,errors,MATCH,WRAP);u.gap(body,12);
            u.add(body,u.button("错词练习",AQUA,TEAL,()->setup(true)),MATCH,49);u.gap(body,10);
        }
        u.add(body,u.button("返回词书",MINT,INK,pages::dashboard),MATCH,50);
        s.subpage("bookQuizResult","测试完成",body,null,pages::dashboard);
    }
}
