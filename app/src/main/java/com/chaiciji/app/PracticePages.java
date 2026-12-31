package com.chaiciji.app;

import android.database.Cursor;
import android.os.Bundle;
import android.text.InputType;
import android.view.View;
import android.widget.*;
import androidx.core.view.OneShotPreDrawListener;
import java.util.*;
import static android.view.Gravity.CENTER;
import static com.chaiciji.app.Ui.*;
import static com.chaiciji.app.Quiz.*;
import static com.chaiciji.app.Rules.Card;
import static com.chaiciji.app.HapticPolicy.Cue;

/** Independent practice. The answer view is created only after the committed response is known. */
final class PracticePages {
    private final Screens s;
    private final MainActivity a;
    private final Ui u;
    private boolean wrongOnly,daily,sampling;
    private int kind=MIX,size=1,scope=-1,index;
    private EditText input;
    private String restoringDraft;
    private Round round;
    private final ArrayList<String> responses=new ArrayList<>();
    PracticePages(Screens screens){s=screens;a=s.a;u=s.u;}

    private List<Card> learned(Store.State state,int mode,boolean errors){
        List<Card> pool=new ArrayList<>();
        for(Card w:state.cards){
            if(!state.learning.words.containsKey(w.id) || errors && !state.learning.wrong(w.id))continue;
            if(mode>=0 && (!state.modes.get(mode).containsKey(w.id) || state.modes.get(mode).get(w.id).reviews==0))continue;
            pool.add(w);
        }
        return pool;
    }
    void setup(boolean mistakes){
        sampling=daily=false;wrongOnly=mistakes;scope=-1;size=1;kind=MIX;setup();
    }
    void sample(int mode,List<Question> questions){
        sampling=true;daily=wrongOnly=false;kind=MIX;scope=mode;size=0;
        round=new Round(kind,scope,false,questions);
        index=0;responses.clear();question(null,true);
    }
    private void setup(){
        round=null;responses.clear();input=null;
        LinearLayout body=u.col(),hero=s.panel(INK);
        LinearLayout head=u.row();u.add(head,u.icon(wrongOnly?MISTAKES:QUIZ,MINT),24,24);u.gap(head,8);
        u.add(head,u.fitStart(wrongOnly?"集中练习错词":"从学过的词中出题",9,17,WHITE,true),0,28,1);
        u.add(hero,head,MATCH,29);u.gap(hero,10);
        TextView count=u.fitStart("",12,32,WHITE,true);u.add(hero,count,MATCH,47);
        u.add(hero,u.txt("独立计分。答错的词会加入错词本，最晚次日复习。",14,0xffc8e6dd,false),MATCH,WRAP);
        u.add(body,hero,MATCH,WRAP);
        Runnable update=()->Motion.text(u,count,learned(a.state,scope,wrongOnly).size()+" 词可练习");
        if(!wrongOnly){
            s.label(body,"测试范围");
            u.add(body,u.segment(SCOPES,scope+1,i->{scope=i-1;update.run();}),MATCH,49);
        }
        update.run();
        s.label(body,"选择题型");
        final String[] descriptions={"听离线发音写单词，可随时重听。","根据中文释义选择正确的英文单词。","交替练习听音拼写和看中文选英文。","根据例句和中文释义填入单词。仅选用有例句的已学词。"};
        TextView hint=u.txt(descriptions[kind],14,SUB,false);
        u.add(body,u.segment(KINDS,kind,n->{kind=n;Motion.text(u,hint,descriptions[n]);}),MATCH,49);
        u.gap(body,9);u.add(body,hint,MATCH,WRAP);
        s.label(body,"每轮题量");
        u.add(body,u.segment(new String[]{"5 题","10 题","20 题"},size,i->size=i),MATCH,49);
        u.gap(body,13);u.add(body,u.txt("可用词不足时按实际数量出题。同一轮不会重复相同拼写。",13,SUB,false),MATCH,WRAP);
        u.gap(body,19);u.add(body,u.button("开始测试",SUN,INK,()->start(null)),MATCH,55);
        s.subpage("quizSetup",wrongOnly?"错词专项练习":"单词测试",body,null,this::exit);
    }
    private void exit(){if(wrongOnly)s.studyPages.mistakes();else s.study();}
    boolean inDailyQuiz(){return daily && ("quiz".equals(s.route) || "quizFeedback".equals(s.route));}
    void leave(){
        u.dismissKeyboard(input);
        if(sampling){u.speech.stop();s.reports.resume();}
        else if(daily)s.study();
        else setup();
    }
    void today(){
        if(a.busy)return;
        DailyQuiz[] opened={null};
        a.update(db->opened[0]=DailyQuiz.open(db,System.currentTimeMillis()),token->{
            DailyQuiz quiz=opened[0];
            if(quiz==null || quiz.done()){summary(quiz);return;}
            sampling=false;daily=true;wrongOnly=false;kind=MIX;scope=-1;size=0;
            round=quiz.round;responses.clear();responses.addAll(quiz.responses);
            index=responses.size();question(null,true);
        });
    }
    private void skipToday(){
        if(a.busy || !daily || !"quiz".equals(s.route))return;
        u.dismissKeyboard(input);u.speech.stop();
        String uid=round.id;
        a.update(db->DailyQuiz.skip(db.getWritableDatabase(),uid),token->today());
    }
    private void summary(DailyQuiz quiz){
        Learning.Overview o=a.state.learning;
        LinearLayout body=u.col(),hero=s.panel(INK);
        int due=a.state.dueAll(System.currentTimeMillis());
        String heading=a.state.album(0).goalToday?"今日已达标":o.achieved?"已在其他词书打卡":due>0?"还有复习任务":"今日学习记录";
        u.add(hero,u.fitStart(heading,11,24,WHITE,true),MATCH,43);
        u.add(hero,u.txt("新词 "+o.todayNew[0]+" 个    ·    复习 "+o.repeated+" 次    ·    连续 "+o.streak+" 天",15,MINT,true),MATCH,WRAP);
        s.dashboard.weekly(hero);
        if(o.plan!=null){
            u.gap(hero,10);
            u.add(hero,u.txt(ExamPlan.POOLS[o.pool()]+"备考  ·  "+o.goalLabel(),14,WHITE,false),MATCH,WRAP);
        }
        u.add(body,hero,MATCH,WRAP);u.gap(body,13);
        LinearLayout result=s.panel(WHITE);
        u.add(result,u.txt("随堂小测",17,INK,true),MATCH,WRAP);u.gap(result,8);
        if(quiz!=null){
            int right=0;
            for(int i=0;i<quiz.responses.size();i++)
                if(quiz.round.questions.get(i).right(quiz.responses.get(i)))right++;
            String note=quiz.skipped?(quiz.responses.isEmpty()?"已跳过小测":"已跳过剩余题目  ·  "):"";
            if(!quiz.responses.isEmpty())note+="答对 "+right+" / "+quiz.responses.size()+" 题";
            u.add(result,u.txt(note,16,TEAL,true),MATCH,WRAP);
        }else u.add(result,u.txt("今天还没有可测的词。完成一次学习或复习后再来吧。",14,SUB,false),MATCH,WRAP);
        u.gap(result,9);u.add(result,u.txt("小测不影响已打卡的记录。错词最晚次日复习。",13,SUB,false),MATCH,WRAP);
        u.add(body,result,MATCH,WRAP);u.gap(body,13);
        s.dashboard.earnings(body,0);
        if(due>0 || o.needed()>0){
            u.add(body,u.button("继续今日学习",SUN,INK,s::startToday),MATCH,52);u.gap(body,10);
        }
        u.add(body,u.button("返回学习",INK,WHITE,s::study),MATCH,52);
        s.subpage("todaySummary","今日总结",body,null,s::study);
    }
    private void start(Set<Integer> retry){
        if(a.busy)return;
        Store.State snapshot=a.state;
        int filter=scope,format=kind,limit=SIZES[size];
        boolean mistakes=wrongOnly;
        List<Question> built=new ArrayList<>();
        a.update(db->{
            built.clear();
            List<Card> all=learned(snapshot,filter,false);
            List<Card> pool=new ArrayList<>(all);
            pool.removeIf(c->mistakes && !snapshot.learning.wrong(c.id) || retry!=null && !retry.contains(c.id));
            built.addAll(Quiz.draw(pool,all,Arrays.asList(snapshot.cards),format,limit,new Random()));
        },session->{
            if(built.isEmpty()){
                if(format==CLOZE)new Popups(u,"暂无可用例句").message("当前范围内没有带例句的已学词，可以换个范围再试。","知道了");
                else if(format==CHOICE && !learned(a.state,filter,mistakes).isEmpty())
                    new Popups(u,"选项不足").message("当前范围内没有足够的不同词义可组成选项。","改用听写",
                            ()->{kind=SPELL;start(retry);},"返回",null,true);
                else new Popups(u,"暂无可测单词",Cue.WARNING).message(mistakes?"当前没有待巩固的错词。":"完成新词自评后就能参加测试。可以切换范围或先去学习。",
                        "去学习",s::study,"返回",null,true);
                return;
            }
            kind=format;scope=filter;wrongOnly=mistakes;
            round=new Round(kind,scope,wrongOnly||retry!=null,built);
            index=0;responses.clear();question(null,true);
            if(u.haptics.current(session))u.pageFeedback(Cue.SELECT);
        });
    }
    private String heading(Question q){
        if(sampling)return "四六级"+(scope<0?"":SCOPES[scope+1])+" · 掌握抽测";
        return daily?"随堂小测":q.kind==CHOICE?"看中文选英文":KINDS[q.kind];
    }
    private void question(String draft,boolean fresh){
        input=null;restoringDraft=null;
        Question q=round.questions.get(index);
        LinearLayout view=u.col(),body=u.col(),prompt=u.wide()?u.col():body;
        u.pad(body,u.wide()?12:20,u.wide()?6:14);
        Runnable play;
        if(q.kind!=CHOICE)play=spelling(prompt,body,q,draft);
        else{choices(prompt,body,q);play=null;}
        LinearLayout skip=q.kind==CHOICE?prompt:body;
        u.gap(skip,14);
        u.add(skip,u.button("不会，查看答案",WASH,SUB,()->submit(q,"")),MATCH,50);
        u.gap(skip,6);u.add(skip,u.fit("查看答案会计为本题答错",9,12,SUB,false),MATCH,25);
        if(daily){
            u.gap(skip,6);u.add(skip,u.button("跳过小测",WHITE,TEAL,this::skipToday),MATCH,46);
            u.add(skip,u.fit("已答题目会保留成绩，跳过不影响打卡",8,12,SUB,false),MATCH,25);
        }
        if(u.wide()){
            u.pad(prompt,12,6);
            LinearLayout pair=u.row();u.pad(pair,8,0);
            for(LinearLayout side:new LinearLayout[]{prompt,body}){
                side.setGravity(android.view.Gravity.CENTER_VERTICAL);
                ScrollView scroll=u.scroll(side);scroll.setFillViewport(true);u.add(pair,scroll,0,MATCH,1);
            }
            u.add(view,pair,MATCH,0,1);
        }else u.add(view,u.scroll(body),MATCH,0,1);
        s.quizStep("quiz",heading(q),index,round.questions.size(),false,view,this::leave);
        if(fresh && play!=null)OneShotPreDrawListener.add(view,()->view.post(()->{
            if(u.onPage(view) && view.isShown() && u.speech.session()>=0)play.run();
        }));
    }
    private Runnable spelling(LinearLayout prompt,LinearLayout body,Question q,String draft){
        if(q.kind==CLOZE){
            LinearLayout box=s.panel(WHITE);
            u.add(box,u.txt(Quiz.mask(q.word),21,INK,true),MATCH,WRAP);u.gap(box,12);
            u.add(box,u.txt(Quiz.definition(q.word),15,TEAL,false),MATCH,WRAP);
            u.add(prompt,box,MATCH,WRAP);if(!u.wide())u.gap(body,17);
            spellingInput(body,q,draft);return null;
        }
        LinearLayout panel=s.panel(WHITE),control=u.row();
        panel.setGravity(CENTER);
        boolean us=a.prefs.getBoolean(PronunciationPanel.US,true);
        int speed=a.prefs.getInt(PronunciationPanel.SPEED,1);
        float rate=PronunciationPanel.RATES[speed<0||speed>=3?1:speed];
        u.add(panel,u.chip((us?"美式":"英式")+"  ·  "+rate+"×",AQUA,TEAL),WRAP,29);
        u.gap(panel,18);control.setGravity(CENTER);u.glass.control(control,32,MINT);
        u.add(control,u.icon(AUDIO,INK),30,30);u.gap(control,7);
        TextView replay=u.fit("再听一次",10,16,INK,true);u.add(control,replay,90,31);
        Runnable play=()->{
            if(a.busy || !u.onPage(control) || !"quiz".equals(s.route))return;
            u.speech.play(q.word,q.word.primaryReading(),us,rate,state->{
                if(!u.onPage(control))return;
                Motion.text(u,replay,state==SpeechPlayer.Status.PREPARING?"准备中…":state==SpeechPlayer.Status.PLAYING?"正在播放":
                        state==SpeechPlayer.Status.FAILED?"点按重试":"再听一次");
                if(state==SpeechPlayer.Status.FAILED)a.toast("未能播放，请重试或返回选择中文选词");
            });
        };
        u.click(control,32,play);u.add(panel,control,u.narrowSide()?153:178,66);u.gap(panel,15);
        u.add(panel,u.mid(q.hint?"同音词提示 · "+Quiz.clue(q.word):"听发音，写出这个单词",15,SUB,false),MATCH,WRAP);
        u.add(prompt,panel,MATCH,WRAP);if(!u.wide())u.gap(body,17);
        spellingInput(body,q,draft);
        return play;
    }
    private void spellingInput(LinearLayout body,Question q,String draft){
        EditText edit=u.field("输入英文单词",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS|
                InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,80);input=edit;
        edit.setContentDescription("拼写答案");
        if(draft!=null){edit.setText(draft);edit.setSelection(edit.length());}
        u.add(body,edit,MATCH,WRAP);u.gap(body,15);
        Runnable check=()->{
            String text=edit.getText().toString().trim();
            if(text.isEmpty())edit.setError("请先填写单词");else submit(q,text);
        };
        edit.setOnEditorActionListener((v,action,event)->{check.run();return true;});
        u.add(body,u.button("提交答案",INK,WHITE,check),MATCH,54);
    }
    private void choices(LinearLayout question,LinearLayout body,Question q){
        LinearLayout prompt=s.panel(INK);u.gap(prompt,12);
        u.add(prompt,u.mid("选择对应的英文单词",14,MINT,true),MATCH,WRAP);u.gap(prompt,12);
        u.add(prompt,u.mid(Quiz.clue(q.word),23,WHITE,true),MATCH,WRAP);u.gap(prompt,13);
        u.add(question,prompt,MATCH,WRAP);if(!u.wide())u.gap(body,8);
        int n=0;
        for(Card option:q.options){
            LinearLayout line=u.row();u.pad(line,16,u.wide()?5:10);
            line.setBackground(u.shape(WHITE,18,LINE,1));
            u.add(line,u.chip(Character.toString((char)('A'+n++)),AQUA,TEAL),34,32);
            u.gap(line,13);u.add(line,u.fitStart(option.word,9,19,INK,true),0,40,1);
            u.click(line,18,()->submit(q,option.word));
            u.gap(body,u.wide()?6:10);u.add(body,line,MATCH,WRAP);
        }
    }
    private void submit(Question q,String text){
        if(a.busy || !"quiz".equals(s.route) || round==null || round.questions.get(index)!=q || responses.size()!=index)return;
        u.dismissKeyboard(input);u.speech.stop();
        int slot=index;Round session=round;
        String[] answer={text};
        a.update(db->answer[0]=Learning.answer(db.getWritableDatabase(),session,slot,text,System.currentTimeMillis()),token->{
            responses.add(answer[0]);feedback();
            if(u.haptics.current(token))u.pageFeedback(q.right(answer[0])?Cue.SUCCESS:Cue.WARNING);
        });
    }
    private void feedback(){
        input=null;restoringDraft=null;
        Question q=round.questions.get(index);
        String given=responses.get(index);
        boolean right=q.right(given);
        LinearLayout bar=u.col(),body=u.col(),actions=u.col(),status=u.col();
        u.pad(body,20,12);
        status.setBackground(u.shape(right?AQUA:BLUSH,16));u.pad(status,14,9);
        TextView verdict=u.fitStart(right?"回答正确":"回答错误",10,17,right?TEAL:0xff943909,true);
        verdict.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        u.add(status,verdict,MATCH,25);
        String message=right?"已计入本轮成绩":given.isEmpty()?"已查看答案":"你的答案  "+given;
        if(!right)message+="  ·  已加入错词本";
        else if(a.state.learning.wrong(q.word.id))message="再答对一次即可移出错词本";
        else if(round.wrongOnly)message="已移出错词本";
        u.add(status,u.fitStart(message,7,13,INK,false),MATCH,23);
        WordSheet sheet=new WordSheet(u,q.word,0,true,null,false,Statistics.CET);
        if(q.kind==CLOZE)sheet.showTranslation();
        u.add(body,sheet,MATCH,0,1);
        boolean last=index+1==round.questions.size();
        View next=u.button(last?(daily?"查看今日总结":"查看成绩"):"下一题",INK,WHITE,()->{
            if(!"quizFeedback".equals(s.route) || round.questions.get(index)!=q)return;
            if(last){if(daily)today();else results();}else{index++;question(null,true);}
        });
        View content;
        if(u.wide()){
            u.pad(actions,15,10);
            u.add(actions,status,MATCH,WRAP);u.gap(actions,13);
            u.add(actions,next,MATCH,52);u.add(bar,actions,MATCH,WRAP);
            content=u.split(body,bar,277,false);
        }else{
            LinearLayout wrap=u.col();u.pad(wrap,20,3);
            u.add(wrap,status,MATCH,WRAP);u.add(bar,wrap,MATCH,WRAP);
            u.gap(body,13);u.add(body,next,MATCH,53);
            u.add(bar,body,MATCH,0,1);
            content=bar;
        }
        s.quizStep("quizFeedback",heading(q),index,round.questions.size(),true,content,this::leave);
        sheet.present(false);
    }
    private void results(){
        Set<Integer> incorrect=new LinkedHashSet<>();
        LinearLayout body=u.col(),hero=s.panel(INK);
        int total=responses.size();
        for(int i=0;i<total;i++){
            Question q=round.questions.get(i);
            if(!q.right(responses.get(i)))incorrect.add(q.word.id);
        }
        int correct=total-incorrect.size();
        u.add(hero,u.fit("本轮正确率",10,15,MINT,true),MATCH,26);
        u.add(hero,u.fit(Math.round(100.0*correct/total)+"%",20,48,WHITE,true),MATCH,74);
        u.add(hero,u.fit("答对 "+correct+" 题     ·     答错 "+incorrect.size()+" 题",9,15,WHITE,false),MATCH,32);
        u.add(body,hero,MATCH,WRAP);u.gap(body,15);
        if(sampling){
            u.add(body,u.button("返回统计",INK,WHITE,this::leave),MATCH,51);
        }else{
            if(!incorrect.isEmpty()){
                u.add(body,u.button("重练本轮错词",SUN,INK,()->start(incorrect)),MATCH,52);u.gap(body,11);
            }
            LinearLayout actions=u.row();
            u.add(actions,u.button("再练一轮",AQUA,TEAL,()->start(null)),0,51,1);u.gap(actions,10);
            u.add(actions,u.button("完成",INK,WHITE,this::exit),0,51,1);u.add(body,actions,MATCH,WRAP);
        }
        if(!incorrect.isEmpty()){
            s.label(body,"本轮错题");
            for(int id:incorrect){
                Card w=a.state.card(id);LinearLayout row=s.panel(WHITE);
                u.add(row,u.txt(w.word,19,INK,true),MATCH,WRAP);u.gap(row,6);
                u.add(row,u.txt(w.meaning,14,SUB,false),MATCH,WRAP);
                u.add(body,row,MATCH,WRAP);u.gap(body,9);
            }
        }
        s.subpage("quizResult","测试成绩",body,null,sampling?this::leave:this::setup);
    }
    void save(Bundle b){
        if(s.route==null || !s.route.startsWith("quiz"))return;
        b.putBoolean("dailyPractice",daily);b.putBoolean("testSample",sampling);
        b.putInt("testKind",kind);b.putInt("testSize",size);b.putInt("testScope",scope);
        b.putBoolean("testWrong",wrongOnly);
        if(round==null)return;
        b.putString("roundId",round.id);b.putLong("started",round.started);
        b.putBoolean("targeted",round.wrongOnly);
        if(input!=null)b.putString("spellingDraft",input.getText().toString());
        else if(restoringDraft!=null)b.putString("spellingDraft",restoringDraft);
        b.putInt("testIndex",index);b.putInt("testCount",round.questions.size());
        for(int n=0;n<round.questions.size();n++){
            Question q=round.questions.get(n);
            int[] row=new int[3+q.options.size()];
            row[0]=q.word.id;row[1]=q.kind;row[2]=q.hint?1:0;
            for(int i=0;i<q.options.size();i++)row[i+3]=q.options.get(i).id;
            b.putIntArray("question"+n,row);
        }
    }
    boolean restore(Bundle b,String route){
        if(!route.startsWith("quiz"))return false;
        daily=b.getBoolean("dailyPractice");sampling=b.getBoolean("testSample");
        if(sampling)s.reports.restoreFilters(b);
        kind=b.getInt("testKind",MIX);size=b.getInt("testSize",1);scope=b.getInt("testScope",-1);
        wrongOnly=b.getBoolean("testWrong");
        if(!b.containsKey("roundId")){setup();return true;}
        index=b.getInt("testIndex");
        if(daily){
            // A skip or submission can finish while the Activity is being recreated.
            // Use the committed round, including its options, in preference to the old view.
            DailyQuiz[] result={null};
            long day=a.state.learning.date;
            a.update(db->result[0]=DailyQuiz.load(db.getReadableDatabase(),db.catalog,day),session->{
                DailyQuiz quiz=result[0];
                if(quiz==null || !quiz.round.id.equals(b.getString("roundId"))){leave();return;}
                if(quiz.skipped){summary(quiz);return;}
                round=quiz.round;responses.clear();responses.addAll(quiz.responses);
                resume(b,route);
            },false);
            return true;
        }
        List<Question> questions=new ArrayList<>();
        for(int n=0;n<b.getInt("testCount");n++){
            int[] row=b.getIntArray("question"+n);
            if(row==null || !a.state.learning.words.containsKey(row[0])){leave();return true;}
            ArrayList<Card> options=new ArrayList<>();
            for(int k=3;k<row.length;k++){
                if(!a.state.learning.words.containsKey(row[k])){leave();return true;}
                options.add(a.state.card(row[k]));
            }
            questions.add(new Question(a.state.card(row[0]),row[1],options,row[2]!=0));
        }
        round=new Round(b.getString("roundId"),b.getLong("started"),kind,scope,b.getBoolean("targeted"),questions);
        // A tap may have committed between saving the Bundle and tearing down the old Activity.
        if(sampling){s.route=route;restoringDraft=b.getString("spellingDraft");}
        a.update(db->{
            responses.clear();
            try(Cursor c=db.getReadableDatabase().rawQuery("SELECT response FROM answers WHERE quiz=? ORDER BY slot",new String[]{round.id})){
                while(c.moveToNext())responses.add(c.getString(0));
            }
        },session->resume(b,route),false);
        return true;
    }
    private void resume(Bundle b,String route){
        if(responses.size()==round.questions.size() && "quizResult".equals(route))results();
        else if(responses.size()==index+1)feedback();
        else if(responses.size()==index && index<round.questions.size())question(b.getString("spellingDraft"),false);
        else leave();
    }
}
