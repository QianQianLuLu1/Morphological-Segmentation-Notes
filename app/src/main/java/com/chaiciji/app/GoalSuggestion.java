package com.chaiciji.app;

import android.text.*;
import android.view.View;
import android.widget.*;
import java.util.Locale;
import static com.chaiciji.app.Ui.*;

/** Shared minute budget editor. Its only write is to the visible manual-goal draft. */
final class GoalSuggestion {
    private final MainActivity a;
    private final Ui u;
    private final int book;
    private final EditText minutes,manual;
    private final TextView result,fill;
    private int proposed;

    GoalSuggestion(Screens screens,LinearLayout parent,int book,EditText manual,String draft){
        a=screens.a;u=screens.u;this.book=book;this.manual=manual;
        StudyTime.Pace pace=a.state.timing.pace(book);
        u.gap(parent,12);screens.line(parent);u.gap(parent,10);
        LinearLayout row=u.row();
        u.add(row,u.txt("今天还能学几分钟？",16,INK,true),0,WRAP,1);
        minutes=u.field("如 15",InputType.TYPE_CLASS_NUMBER,4);
        minutes.setContentDescription("今日可用分钟数");
        minutes.setSelectAllOnFocus(true);
        if(draft!=null)minutes.setText(draft);
        u.add(row,minutes,100,WRAP);u.add(parent,row,MATCH,WRAP);
        u.gap(parent,7);
        u.add(parent,u.txt("近 7 天本机用时 · 每类满 5 次取中位数\n"+
                sample("新词",pace.newMs(),pace.newCount())+"，"+sample("复习",pace.reviewMs(),pace.reviewCount()),
                13,SUB,false),MATCH,WRAP);
        u.gap(parent,8);
        result=u.txt("",14,TEAL,true);
        result.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        u.add(parent,result,MATCH,WRAP);
        fill=u.button("填入建议目标",AQUA,TEAL,this::use);
        u.add(parent,fill,MATCH,48);
        ((LinearLayout.LayoutParams)fill.getLayoutParams()).topMargin=u.dp(10);
        minutes.addTextChangedListener(new TextWatcher(){
            @Override public void beforeTextChanged(CharSequence text,int start,int count,int after){}
            @Override public void onTextChanged(CharSequence text,int start,int before,int count){}
            @Override public void afterTextChanged(Editable text){refresh();}
        });
        minutes.setOnEditorActionListener((v,action,event)->{u.dismissKeyboard(minutes);refresh();return true;});
        refresh();
    }
    private static String sample(String label,int ms,int count){
        String seconds=ms%1000==0?Integer.toString(ms/1000):String.format(Locale.CHINA,"%.1f",ms/1000.0);
        return label+" "+count+" 次 · "+(count<StudyTime.MIN_SAMPLES?"默认 ":"约 ")+seconds+" 秒";
    }
    String draft(){return minutes.getText().toString();}
    private void use(){
        if(a.busy)return;
        int shown=proposed;
        refresh();
        if(shown!=proposed){a.toast("到期任务已变化，请核对更新后的建议");return;}
        if(proposed<=0)return;
        manual.setText(String.format(java.util.Locale.ROOT,"%d",proposed));
        u.dismissKeyboard(minutes);
        a.toast("已填入 "+proposed+" 词，点「保存目标」后生效");
    }
    void refresh(){
        proposed=0;
        String detail=message();
        if(!detail.contentEquals(result.getText()))result.setText(detail);
        fill.setVisibility(proposed>0?View.VISIBLE:View.GONE);
    }
    private String message(){
        Store.State state=a.state;
        Books.Volume v=book==0?null:state.books.get(book);
        if(book!=0 && v==null)return "词书已变化，请重新打开。";
        boolean exam=(v==null?state.learning.plan:v.plan)!=null;
        int remaining=v==null?state.learning.remaining:v.remaining();
        int fresh=v==null?state.learning.fresh:v.fresh;
        if(remaining<=0)return "本书没有剩余新词，按到期时间复习即可。";
        if(fresh>=Learning.MAX)return "今天已达到手动目标上限，建议先复习。";
        String text=draft();
        if(text.isEmpty())return exam?"备考中，可估算学习量，原计划保持不变。":"填入分钟数即可估算，保存目标后才生效。";
        int available;
        try{available=Integer.parseInt(text);}catch(NumberFormatException e){available=0;}
        if(available<1 || available>StudyTime.MAX_MINUTES)return "请填写 1 至 1440 分钟。";
        long now=System.currentTimeMillis();
        if(Learning.day(now)!=state.learning.date)return "日期已变化，正在刷新今日进度。";
        long midnight=Learning.tomorrow(now);
        int budget=Math.min(available,(int)((midnight-now)/60_000));
        if(budget<1)return "今天所剩时间不足 1 分钟，明天再安排。";
        long end=Math.min(midnight-1,now+budget*60_000L);
        int reviews=v==null?state.dueAll(end):v.due(end);
        int weak=state.weak.list(book,-1).size(),recent=state.weak.recentCount(book);
        StudyTime.Pace pace=state.timing.pace(book);
        StudyTime.Suggestion suggestion=StudyTime.suggest(pace,budget,reviews,fresh,remaining,weak,recent);
        String detail=(budget<available?"今天还剩 "+budget+" 分钟。":"")+
                "时段内到期 "+reviews+" 项，复习约 "+pace.minutes(0,reviews)+" 分钟。";
        if(weak>0)detail+="近 7 天有 "+weak+" / "+recent+" 个词待巩固，预留余下时间的 "+suggestion.reservePercent()+"%。";
        if(suggestion.extra()==0)detail+="\n时间紧，建议先巩固已学词。";
        else{
            detail+="\n今天已学 "+fresh+" 个新词，还可学 "+suggestion.extra()+" 个。";
            if(!exam){
                proposed=suggestion.target();
                detail+="建议每日目标 "+proposed+" 词。";
            }
        }
        if(exam)detail+="\n备考中，估算仅供参考，原计划保持不变。";
        return detail;
    }
}
