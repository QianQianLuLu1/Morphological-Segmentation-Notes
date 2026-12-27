package com.chaiciji.app;

import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.widget.*;
import java.util.*;
import static com.chaiciji.app.Ui.*;
import static com.chaiciji.app.Quiz.*;
import static com.chaiciji.app.Rules.*;
import static com.chaiciji.app.HapticPolicy.Cue;

/** A question only shows its answer after the local transaction commits. */
final class GamePages {
    private final Screens s;
    private final MainActivity a;
    private final Ui u;
    private Games.Round round;
    private EditText input;
    private final ArrayList<Integer> tileOrder=new ArrayList<>();
    private boolean daily;
    private int slot;
    GamePages(Screens screens){s=screens;a=s.a;u=s.u;}
    boolean active(){return s.route!=null && s.route.startsWith("game");}
    void save(Bundle b){
        if(!active())return;
        b.putBoolean("gameDaily",daily);
        if(round!=null){
            b.putString("gameId",round.quiz.id);b.putInt("gameSlot",slot);b.putInt("gameAttempt",round.attempt);
            if(input!=null)b.putString("gameDraft",input.getText().toString());
            if(!tileOrder.isEmpty())b.putIntegerArrayList("gameTiles",new ArrayList<>(tileOrder));
        }
    }
    boolean restore(Bundle b,String route){
        if(!route.startsWith("game"))return false;
        daily=b.getBoolean("gameDaily");
        if(!b.containsKey("gameId")){open(daily);return true;}
        Games.Round[] loaded={null};
        a.update(db->loaded[0]=Games.load(db.getReadableDatabase(),db.catalog.dictionary,b.getString("gameId")),session->{
            round=loaded[0];
            if(round==null || round.book!=a.scope() || daily && round.number!=a.state.learning.date){open(daily);return;}
            int requested=b.getInt("gameSlot");
            if(round.attempt!=b.getInt("gameAttempt"))resume();
            else if("gameResult".equals(route) && round.done())result();
            else if(requested<round.replies.size())feedback(requested);
            else question(b.getString("gameDraft",""),b.getIntegerArrayList("gameTiles"));
        },false);
        return true;
    }
    void newDay(){
        if(daily){u.dismissKeyboard(input);open(true);}
    }
    private void home(){u.dismissKeyboard(input);a.selectTab(1);}
    private String title(){return daily?"每日挑战":"拼写闯关";}
    void open(boolean isDaily){
        daily=isDaily;round=null;input=null;tileOrder.clear();
        Album album=a.collection();
        int count=a.scope()==0?a.state.learning.words.size():a.state.books.get(a.scope()).learned.size();
        LinearLayout body=u.col(),hero=s.panel(INK),row=u.row();
        u.add(row,u.icon(daily?TARGET:STAR,SUN),27,27);u.gap(row,9);
        u.add(row,u.fitStart(a.bookName()+"  ·  "+(daily?(album.dailyDone?"今日已完成":"今日一轮"):"第 "+album.stage+" 关"),12,23,WHITE,true),0,45,1);
        u.add(hero,row,MATCH,WRAP);u.gap(hero,12);
        u.add(hero,u.txt(daily?"从本书已学词中抽取最多 5 题，练习听写、选词和例句填空。完成即可获得 1 颗星。":
            "第 1 关排列字母，第 2 关看义拼写，之后听音拼写。每关最多 5 题，正确率达到 80% 就能过关，获得 1 颗星。",16,WHITE,false),MATCH,WRAP);
        u.gap(hero,16);u.add(hero,u.fitStart("本书已学 "+count+" 词    ·    累计 "+album.stars+" 颗星",11,16,MINT,true),MATCH,31);
        u.add(body,hero,MATCH,WRAP);u.gap(body,15);
        u.add(body,u.button(count==0?"先去学习":daily?(album.dailyDone?"查看今日成绩":"开始或继续挑战"):"进入第 "+album.stage+" 关",MINT,INK,
                ()->{if(count==0)home();else start();}),MATCH,54);u.gap(body,18);
        LinearLayout rules=s.panel(WHITE);
        u.add(rules,u.txt("练习规则",17,INK,true),MATCH,WRAP);u.gap(rules,9);
        u.add(rules,u.txt("首答计入测试和升金进度。答错会加入本书错词，最晚明天复习。中途退出会保留已提交的答案。"+
                (daily?"每日在本地零点更新。":"未过关可用原题重试，重试只计算本次闯关成绩。")+
                "练习不影响打卡。",15,SUB,false),MATCH,WRAP);
        u.gap(rules,10);u.add(rules,u.txt("累计 5、15、30 颗星，在「我的 · 成就中心」换上限定卡面。",14,TEAL,true),MATCH,WRAP);
        u.add(body,rules,MATCH,WRAP);
        s.subpage("gameIntro",title(),body,null,this::home);
    }
    private void start(){
        int book=a.scope();boolean challenge=daily;
        Games.Round[] loaded={null};
        a.update(db->loaded[0]=Games.start(db,book,challenge,System.currentTimeMillis()),session->{
            round=loaded[0];
            if(round==null){a.toast("请先学习本书中可练习的单词");return;}
            resume();
        });
    }
    private void resume(){if(round.done())result();else question("",null);}
    private void question(String draft,List<Integer> restored){
        input=null;tileOrder.clear();slot=round.replies.size();
        if(round.done()){result();return;}
        Question q=round.quiz.questions.get(slot);
        String label=q.kind==ARRANGE?"字母排序":q.kind==MEANING?"看义拼写":KINDS[q.kind];
        LinearLayout root=u.col(),body=u.col(),box=s.panel(WHITE);
        u.add(root,a.bar(title(),true,u.chip((slot+1)+" / "+round.size(),AQUA,TEAL)),MATCH,58);
        u.pad(body,19,10);
        u.add(body,u.track(slot,round.size(),TEAL,LINE),MATCH,7);u.gap(body,15);
        u.add(box,u.txt(label+"  ·  "+(round.attempt==0?"首答计分":"重试练习"),14,TEAL,true),MATCH,WRAP);u.gap(box,13);
        if(q.kind==SPELL){
            u.add(box,u.txt(q.hint?"同音提示  "+Quiz.definition(q.word):"听发音，写出英文单词",19,INK,true),MATCH,WRAP);
            u.gap(box,15);LinearLayout voices=u.row();
            for(boolean us:new boolean[]{false,true}){
                if(us)u.gap(voices,9);
                String caption=us?"播放美音":"播放英音";
                TextView play=u.button(caption,AQUA,TEAL,()->{});
                u.click(play,()->u.speech.play(q.word,q.word.primaryReading(),us,PronunciationPanel.speed(u),status->{
                    play.setText(status==SpeechPlayer.Status.PLAYING?"正在播放":status==SpeechPlayer.Status.PREPARING?"准备中…":caption);
                    if(status==SpeechPlayer.Status.FAILED)a.toast("无法朗读，请点按重试");
                }));
                u.add(voices,play,0,50,1);
            }
            u.add(box,voices,MATCH,WRAP);
        }else{
            if(q.kind==CLOZE){u.add(box,u.txt(Quiz.mask(q.word),21,INK,true),MATCH,WRAP);u.gap(box,12);}
            u.add(box,u.txt(Quiz.definition(q.word),q.kind==CLOZE?16:21,INK,true),MATCH,WRAP);
        }
        u.add(body,box,MATCH,WRAP);u.gap(body,15);
        if(q.kind==CHOICE){
            for(Card option:q.options){
                u.add(body,u.button(option.word,AQUA,INK,()->submit(q,option.word)),MATCH,52);u.gap(body,9);
            }
        }else if(q.kind==ARRANGE)arrange(body,q,restored);
        else{
            EditText answer=u.field("输入英文单词",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS|
                    InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,80);
            input=answer;input.setContentDescription("拼写答案");input.setText(draft);input.setSelection(input.length());
            u.add(body,input,MATCH,WRAP);u.gap(body,13);
            Runnable send=()->{
                String response=answer.getText().toString().trim();
                if(response.isEmpty())answer.setError("请先填写单词");else submit(q,response);
            };
            input.setOnEditorActionListener((v,action,event)->{send.run();return true;});
            u.add(body,u.button("提交答案",INK,WHITE,send),MATCH,52);
        }
        u.gap(body,14);u.add(body,u.button("不会，查看答案",WASH,SUB,()->submit(q,"")),MATCH,48);
        u.add(body,u.mid("查看答案会计为本题答错",13,SUB,false),MATCH,33);
        u.add(root,u.scroll(body),MATCH,0,1);
        a.page(root,this::home,false);s.route="gameQuestion";
    }
    private void arrange(LinearLayout body,Question q,List<Integer> restored){
        String word=q.word.word.toLowerCase(Locale.ROOT);
        List<String> tiles=new ArrayList<>();
        for(int i=0;i<word.length();i++)tiles.add(word.substring(i,i+1));
        Collections.shuffle(tiles,new Random(round.quiz.id.hashCode()+slot));
        if(String.join("",tiles).equals(word))Collections.rotate(tiles,1);
        TextView entered=u.fit("",12,27,INK,true);
        entered.setBackground(u.shape(WHITE,15));u.add(body,entered,MATCH,58);u.gap(body,10);
        List<TextView> buttons=new ArrayList<>();
        // Repeated letters are distinct buttons. Restore the precise taps against this round's shuffle.
        if(restored!=null)for(int i:restored)if(i>=0 && i<tiles.size() && !tileOrder.contains(i))tileOrder.add(i);
        StringBuilder spelling=new StringBuilder();
        Runnable render=()->{
            spelling.setLength(0);
            for(int i:tileOrder)spelling.append(tiles.get(i));
            entered.setText(tileOrder.isEmpty()?"依次点选字母":spelling.toString());
            for(int i=0;i<buttons.size();i++){
                TextView key=buttons.get(i);
                boolean available=!tileOrder.contains(i);
                key.setEnabled(available);key.setAlpha(available?1f:.25f);
            }
        };
        for(int i=0;i<tiles.size();i+=5){
            LinearLayout line=u.row();
            for(int j=i;j<Math.min(i+5,tiles.size());j++){
                if(j>i)u.gap(line,6);
                int at=j;
                TextView key=u.button(tiles.get(at),AQUA,TEAL,()->{
                    if(!a.busy && !tileOrder.contains(at)){tileOrder.add(at);render.run();}
                });
                buttons.add(key);u.add(line,key,0,50,1);
            }
            u.add(body,line,MATCH,WRAP);u.gap(body,8);
        }
        render.run();u.gap(body,4);
        LinearLayout actions=u.row();
        u.add(actions,u.button("退一格",WASH,INK,()->{
            if(!a.busy && !tileOrder.isEmpty()){tileOrder.remove(tileOrder.size()-1);render.run();}
        }),0,50,1);u.gap(actions,10);
        u.add(actions,u.button("提交答案",INK,WHITE,()->{
            if(spelling.length()<word.length())a.toast("还有字母没有使用");else submit(q,spelling.toString());
        }),0,50,1.6f);
        u.add(body,actions,MATCH,WRAP);
    }
    private void submit(Question q,String response){
        if(a.busy || !"gameQuestion".equals(s.route) || round.quiz.questions.get(slot)!=q)return;
        u.dismissKeyboard(input);u.speech.stop();
        Games.Round opened=round;int current=slot;
        Games.Round[] result={null};
        a.update(db->result[0]=Games.submit(db,opened,current,response,System.currentTimeMillis()),token->{
            round=result[0];
            if(round==null || daily && round.number!=a.state.learning.date){
                open(daily);a.toast("已进入新的一天，请重新开始挑战");return;
            }
            if(current>=round.replies.size()){resume();return;}
            feedback(current);
            if(u.haptics.current(token))u.pageFeedback(q.right(round.replies.get(current))?Cue.SUCCESS:Cue.WARNING);
        });
    }
    private void feedback(int index){
        slot=index;input=null;tileOrder.clear();
        Question q=round.quiz.questions.get(index);String typed=round.replies.get(slot);
        boolean right=q.right(typed);
        LinearLayout root=u.col(),box=u.col();
        u.add(root,a.bar(right?"回答正确":"回答错误",true,u.chip((index+1)+" / "+round.size(),AQUA,TEAL)),MATCH,54);
        u.pad(box,18,7);
        if(!right){
            String text=(typed.isEmpty()?"已查看答案":"你的答案  "+typed)+(round.attempt==0?"  ·  已加入本书错词":"  ·  仅计闯关成绩");
            u.add(box,u.fitStart(text,9,15,SUB,true),MATCH,34);
        }
        WordSheet face=new WordSheet(u,q.word,0,true,null);
        if(q.kind==CLOZE)face.showTranslation();
        u.add(box,face,MATCH,0,1);u.gap(box,11);
        u.add(box,u.button(round.done()?"查看成绩":"下一题",INK,WHITE,this::resume),MATCH,48);
        u.add(root,box,MATCH,0,1);a.page(root,this::home,false);s.route="gameFeedback";face.present(true);
    }
    private void result(){
        input=null;tileOrder.clear();slot=round.size();
        LinearLayout body=u.col(),hero=s.panel(INK);
        u.add(hero,u.icon(round.won?STAR:TARGET,SUN),36,36);u.gap(hero,10);
        String heading=daily?"今日挑战完成":round.won?"第 "+round.number+" 关通过":"还差一点";
        u.add(hero,u.txt(heading,22,WHITE,true),MATCH,WRAP);u.gap(hero,10);
        u.add(hero,u.txt("答对 "+round.right()+" / "+round.size()+" 题  ·  "+(round.won?"已获得 1 颗星":"达到 80% 即可过关"),16,MINT,true),MATCH,WRAP);
        u.gap(hero,8);u.add(hero,u.txt(a.bookName()+"累计 "+a.collection().stars+" 颗星",14,WHITE,false),MATCH,WRAP);
        u.add(body,hero,MATCH,WRAP);u.gap(body,14);
        if(!daily){
            if(round.won)u.add(body,u.button("进入下一关",MINT,INK,this::start),MATCH,51);
            else{
                u.add(body,u.button("重试本关",MINT,INK,this::retry),MATCH,51);u.gap(body,6);
                u.add(body,u.txt("重试只更新闯关成绩，首答的测试和错词记录会保留。",14,SUB,false),MATCH,WRAP);
            }
            u.gap(body,10);
        }
        u.add(body,u.button("返回学习",AQUA,TEAL,this::home),MATCH,50);
        s.label(body,"本轮回顾");
        LinearLayout rows=s.panel(WHITE);u.pad(rows,14,5);
        for(int i=0;i<round.size();i++){
            if(i>0)s.line(rows);
            Question q=round.quiz.questions.get(i);
            s.entry(rows,q.right(round.replies.get(i))?CHECK:MISTAKES,q.word.word,q.right(round.replies.get(i))?"答对":"答错",
                    ()->new Popups(u,q.word.word).message(q.word.meaning,"关闭"));
        }
        u.add(body,rows,MATCH,WRAP);
        s.subpage("gameResult",title(),body,null,this::home);
    }
    private void retry(){
        Games.Round opened=round;Games.Round[] result={null};
        a.update(db->result[0]=Games.retry(db,opened),session->{round=result[0];if(round!=null)resume();else open(false);});
    }
}
