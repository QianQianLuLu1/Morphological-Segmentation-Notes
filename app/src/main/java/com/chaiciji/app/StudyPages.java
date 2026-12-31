package com.chaiciji.app;

import android.os.Bundle;
import android.text.InputType;
import android.view.View;
import android.widget.*;
import java.text.SimpleDateFormat;
import java.util.*;
import static com.chaiciji.app.HapticPolicy.Cue;
import static com.chaiciji.app.Rules.*;
import static com.chaiciji.app.Ui.*;

/** Shared tasks, independent review queues, and the cross-mode mistake book. */
final class StudyPages {
    private final Screens s;
    private final MainActivity a;
    private final Ui u;
    private final TextView[] dueByMode=new TextView[3];
    private EditText goal;
    private GoalSuggestion timing;
    private String restoredMinutes;
    private boolean byCount;
    StudyPages(Screens screens){s=screens;a=s.a;u=s.u;}
    void save(Bundle b){
        b.putBoolean("byErrorCount",byCount);
        if("goals".equals(s.route))b.putString("draftGoal",draft());
        if(timing!=null && ("goals".equals(s.route) || "exam".equals(s.route)))b.putString("draftMinutes",timing.draft());
    }
    String draft(){return goal==null?null:goal.getText().toString();}
    void restore(Bundle b){byCount=b.getBoolean("byErrorCount");restoredMinutes=b.getString("draftMinutes");}
    private void home(){a.selectTab(a.tab);}

    int order(){return a.prefs.getInt("learnOrder",0);}
    static String unfamiliarKey(int book){return "unfamiliarFirst."+book;}
    Mastery familiarity(int book){
        return book>=0 && book<Books.FIRST_CUSTOM && a.prefs.getBoolean(unfamiliarKey(book),false)?a.state.mastery:null;
    }
    void unfamiliarPreference(LinearLayout panel,int book){
        if(book<0 || book>=Books.FIRST_CUSTOM)return;
        s.line(panel);
        s.toggle(panel,"优先学陌生词",unfamiliarKey(book),false);
        int count=Today.familiarCount(a.state,book);
        String detail="本书有 "+count+" 个新词在其他词书已连续两次记住，且近 7 天最后一次实测答对。"+
                "开启后，在同等优先级下稍后学习这些词，本书进度仍单独计算。";
        u.add(panel,u.txt(detail,13,TEAL,false),MATCH,WRAP);
    }
    void goals(String draft){
        Learning.Overview o=a.state.learning;
        LinearLayout body=u.col(),box=s.panel(WHITE),row=u.row();
        LinearLayout plan=s.panel(AQUA);
        u.pad(plan,16,9);
        s.entry(plan,TARGET,"备考计划",o.plan==null?"设置考试日期":ExamPlan.POOLS[o.pool()]+" · "+
                (o.plan.exam==o.date?"今天考试":(o.plan.exam-o.date)+" 天"),
                ()->{u.dismissKeyboard(goal);s.exam.open(null);});
        u.add(plan,u.txt(o.plan==null?"按剩余词量自动安排进度，考前留出复习时间。":
                o.goalLabel()+"，考试日期 "+java.time.LocalDate.ofEpochDay(o.plan.exam)+"。",14,TEAL,false),MATCH,WRAP);
        s.line(plan);
        s.entry(plan,GRAPH,"新词顺序",Frequency.ORDER[order()],()->{
            u.dismissKeyboard(goal);
            a.pick("今日学习的新词顺序",Frequency.ORDER,order(),i->{
                a.prefs.edit().putInt("learnOrder",i).apply();
                goals(draft());
            });
        });
        if(order()!=0)u.add(plan,u.txt((order()==1?
                "四级阅读样本（1995–2019）中同一拼写出现至少 12 次。":
                "六级真题样本（2020–2025）中同一词条至少出现 4 次，跨两个年份。")+
                "先复习，再从已收集的新词中优先学习高频词，自动补包也按此顺序。",13,TEAL,false),MATCH,WRAP);
        unfamiliarPreference(plan,0);
        u.gap(plan,6);u.add(body,plan,MATCH,WRAP);u.gap(body,14);
        u.add(box,u.txt(o.plan==null?"每天学几个新词？":"手动目标",18,INK,true),MATCH,WRAP);
        u.gap(box,6);u.add(box,u.txt("三种模式共享目标，同一张词卡首次学习只计一次。",14,SUB,false),MATCH,WRAP);
        u.gap(box,16);
        goal=u.field("1 至 999",InputType.TYPE_CLASS_NUMBER,3);
        goal.setContentDescription("每日新词目标");goal.setSelectAllOnFocus(true);
        goal.setText(draft==null?String.valueOf(o.target):draft);
        goal.setOnEditorActionListener((v,action,event)->{saveGoal();return true;});
        u.add(row,u.button("−",WASH,INK,()->adjust(-1)),55,52);u.gap(row,10);
        u.add(row,goal,0,WRAP,1);u.gap(row,10);
        u.add(row,u.button("+",WASH,INK,()->adjust(1)),55,52);
        u.add(box,row,MATCH,WRAP);u.gap(box,12);
        LinearLayout choices=u.row();
        for(int v:new int[]{5,10,20,30}){
            if(choices.getChildCount()>0)u.gap(choices,6);
            TextView preset=u.button(v+" 词",AQUA,TEAL,()->{
                goal.setText(String.valueOf(v));u.dismissKeyboard(goal);u.haptics.fire(Cue.SELECT);
            });
            u.pad(preset,4,3);
            u.add(choices,preset,0,46,1);
        }
        u.add(box,choices,MATCH,WRAP);
        String minutes=draft==null?null:timing==null?restoredMinutes:timing.draft();
        timing=new GoalSuggestion(s,box,0,goal,minutes);
        restoredMinutes=null;
        u.gap(box,14);
        u.add(box,u.button(o.plan==null?"保存目标":"结束备考并保存手动目标",INK,WHITE,this::saveGoal),MATCH,51);
        u.add(body,box,MATCH,WRAP);
        s.label(body,"今天的复习");
        LinearLayout queue=s.panel(WHITE);u.pad(queue,15,5);
        for(int m=0;m<3;m++){
            int mode=m;
            if(m>0)s.line(queue);
            dueByMode[m]=s.entry(queue,CLOCK,MODES[m],"查看",()->{
                u.dismissKeyboard(goal);s.openDue(mode);
            });
        }
        u.add(body,queue,MATCH,WRAP);refreshGoals();
        u.gap(body,13);
        u.add(body,u.txt("这里设置四六级学习目标。学满新词并清空当前到期任务后自动打卡。其他词书单独安排任务，任意一本达标即可打卡，每天只记一次。",14,SUB,false),MATCH,WRAP);
        BitSet available=new BitSet();
        for(Card c:a.state.cards)if(a.state.copies[c.id]>0 && !o.words.containsKey(c.id) &&
                matches(c,o.pool(),0,0,a.state.copies[c.id]))available.set(c.id);
        if(o.fresh+available.cardinality()<o.required){
            u.gap(body,14);
            u.add(body,u.txt("开始今日学习时会自动补齐新词。也可以自己拆包，或从图鉴添加尚未学习的卡片。",14,INK,true),MATCH,WRAP);
            u.gap(body,10);
            LinearLayout links=u.row();
            u.add(links,u.button("去抽卡",SUN,INK,()->{u.dismissKeyboard(goal);s.dashboard.manualPack();}),0,48,1);
            u.gap(links,10);
            u.add(links,u.button("去图鉴",AQUA,TEAL,()->{u.dismissKeyboard(goal);a.openTab(2);}),0,48,1);
            u.add(body,links,MATCH,WRAP);
        }else if(o.plan==null && o.required<o.target){
            u.gap(body,10);u.add(body,u.txt("已接近词库末尾。学完剩余新词后，只需完成到期复习。",14,SUB,false),MATCH,WRAP);
        }
        s.subpage("goals","每日目标",body,null,()->{u.dismissKeyboard(goal);home();});
        if(draft==null)u.pageFeedback(Cue.SELECT);
    }
    private int value(){
        try{return Integer.parseInt(draft());}catch(NumberFormatException e){return 0;}
    }
    private void adjust(int delta){
        int next=Math.min(Learning.MAX,Math.max(1,value()+delta));
        if(next!=value()){goal.setText(String.valueOf(next));u.haptics.fire(Cue.SELECT);}
        u.dismissKeyboard(goal);
    }
    void refreshGoals(){
        if(timing!=null)timing.refresh();
        long now=System.currentTimeMillis();
        for(int m=0;m<3;m++){
            int n=a.state.counts(m,now)[1];
            Motion.text(u,dueByMode[m],n==0?"暂无到期":n+" 词待复习");
        }
    }
    private void saveGoal(){
        if(a.busy)return;
        int n=value();
        if(n<1 || n>Learning.MAX){goal.setError("请输入 1 到 999 之间的整数");return;}
        u.dismissKeyboard(goal);
        a.updateLearning(db->Learning.target(db.getWritableDatabase(),n,System.currentTimeMillis()),session->{
            home();
            a.toast("每日目标已保存");
            if(u.haptics.current(session))u.pageFeedback(Cue.SUCCESS);
        });
    }

    void mistakes(){
        List<Integer> entries=new ArrayList<>();
        Map<Integer,Learning.Word> words=a.state.learning.words;
        for(Map.Entry<Integer,Learning.Word> pair:words.entrySet())if(pair.getValue().active)entries.add(pair.getKey());
        entries.sort((left,right)->{
            Learning.Word l=words.get(left),r=words.get(right);
            if(byCount && l.errors!=r.errors)return Integer.compare(r.errors,l.errors);
            return Long.compare(r.lastError,l.lastError);
        });
        LinearLayout root=u.col();
        u.add(root,a.bar("错词本",true,u.tool(INFO,"错词规则",()->s.notice("怎样收录错词",
                "测试答错一次，或同一张卡连续两次自评「忘了」，都会收录。三种模式共用一本。\n\n收录后连续两次测试答对可自动移出，也可手动移出。累计次数包括「忘了」和测试错误，移出后保留历史。答错的词最晚次日复习，原来更早的复习安排会保留。"))),MATCH,66);
        if(entries.isEmpty())u.add(root,u.placeholder(CHECK,"暂无错词\n测试答错或连续两次忘记的词会出现在这里"),MATCH,0,1);
        else{
            LinearLayout header=u.row();u.pad(header,20,5);
            u.add(header,u.fitStart("待巩固 "+entries.size()+" 词",8,15,TEAL,true),0,44,1);
            u.add(header,a.dropdown(byCount?"错误最多":"最近出错",()->a.pick("排序方式",new String[]{"最近出错","错误最多"},
                    byCount?1:0,n->{if(byCount!=(n==1)){byCount=n==1;mistakes();}}),WHITE),120,44);
            u.add(root,header,MATCH,54);
            SimpleDateFormat stamp=new SimpleDateFormat("MM月dd日 HH:mm",Locale.CHINA);
            u.add(root,s.list("mistakes"+byCount,entries.size(),pos->{
                int id=entries.get(pos);Learning.Word w=words.get(id);
                Card c=a.state.card(id);
                LinearLayout box=u.row(),info=u.col();box.setBackground(u.shape(WHITE,17,LINE,1));
                u.pad(box,5,5);u.pad(info,10,8);
                info.setTag("mistake/"+id);
                u.add(info,u.txt(c.word,19,INK,true),MATCH,WRAP);u.gap(info,5);
                u.add(info,u.txt("累计 "+w.errors+" 次  ·  "+stamp.format(new Date(w.lastError)),13,SUB,false),MATCH,WRAP);
                if(w.correct>0){u.gap(info,4);u.add(info,u.txt("已答对 1 次，再答对一次移出",12,TEAL,true),MATCH,WRAP);}
                u.click(info,()->s.detail(c,this::mistakes,"mistakes",null,info));u.add(box,info,0,WRAP,1);
                TextView remove=u.button("移出",BLUSH,INK,()->new Popups(u,"移出错词本？").message(
                        "移出 "+c.word+" 后，学习记录和累计错误次数仍会保留。","移出",()->a.update(
                                db->Learning.remove(db.getWritableDatabase(),id),session->{mistakes();a.toast("已移出错词本");}),
                        "取消",null,true));
                remove.setContentDescription("移出 "+c.word);
                u.add(box,remove,60,46);u.gap(box,7);
                return box;
            }),MATCH,0,1);
            LinearLayout foot=u.col();u.pad(foot,20,12);
            u.add(foot,u.button("错词专项练习",INK,WHITE,()->s.practice.setup(true)),MATCH,51);
            u.add(root,foot,MATCH,WRAP);
        }
        a.page(root,this::home,false);s.route="mistakes";
    }
}
