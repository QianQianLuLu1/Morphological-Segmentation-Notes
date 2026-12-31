package com.chaiciji.app;

import android.app.DatePickerDialog;
import android.os.Bundle;
import android.text.*;
import android.widget.*;
import java.time.*;
import static com.chaiciji.app.Ui.*;

/** An exam temporarily takes precedence over the manual target within this volume only. */
final class BookPlanPage {
    private final BookPages pages;
    private final MainActivity a;
    private final Screens s;
    private final Ui u;
    private EditText manual,reserve;
    private GoalSuggestion timing;
    private TextView date,preview;
    private long exam;
    private DatePickerDialog picker;
    BookPlanPage(BookPages pages){this.pages=pages;s=pages.s;a=s.a;u=s.u;}
    void save(Bundle b){
        if(!"bookPlan".equals(s.route))return;
        b.putString("volumeManual",manual.getText().toString());
        b.putString("volumeMinutes",timing.draft());
        b.putString("volumeDays",reserve.getText().toString());b.putLong("volumeExam",exam);
        if(picker!=null && picker.isShowing()){
            DatePicker dp=picker.getDatePicker();
            b.putLong("volumePicker",LocalDate.of(dp.getYear(),dp.getMonth()+1,dp.getDayOfMonth()).toEpochDay());
        }
    }
    private EditText input(LinearLayout parent,String label,String value,int length){
        LinearLayout row=u.row();
        u.add(row,u.txt(label,16,INK,true),0,WRAP,1);
        EditText text=u.field(label,InputType.TYPE_CLASS_NUMBER,length);
        text.setContentDescription(label);text.setSelectAllOnFocus(true);text.setText(value);
        u.add(row,text,104,WRAP);u.add(parent,row,MATCH,WRAP);return text;
    }
    void open(Bundle draft){
        Books.Volume v=pages.book();
        LinearLayout body=u.col(),daily=s.panel(WHITE),plan=s.panel(WHITE);
        u.add(daily,u.txt(v.name+" · 手动目标",18,INK,true),MATCH,WRAP);u.gap(daily,12);
        manual=input(daily,"每日新词数",draft!=null?draft.getString("volumeManual"):""+v.target,3);
        u.gap(daily,9);u.add(daily,u.txt("每天 1 至 999 个新词，剩余不足时以实际数量为准。",14,SUB,false),MATCH,WRAP);
        timing=new GoalSuggestion(s,daily,v.id,manual,draft==null?null:draft.getString("volumeMinutes"));
        u.gap(daily,12);u.add(daily,u.button("保存目标",MINT,INK,()->apply(v.plan,true)),MATCH,48);
        s.studyPages.unfamiliarPreference(daily,v.id);
        u.add(body,daily,MATCH,WRAP);
        u.gap(body,15);u.add(plan,u.txt("备考计划",18,INK,true),MATCH,WRAP);u.gap(plan,8);
        u.add(plan,u.txt("按剩余词量和学习天数自动安排。复习期暂停自动学新词，考试后恢复上方手动目标。",14,SUB,false),MATCH,WRAP);
        u.gap(plan,13);
        exam=draft!=null?draft.getLong("volumeExam"):v.plan==null?v.date+90:v.plan.exam;
        date=u.button("",AQUA,TEAL,()->choose(exam));u.add(plan,date,MATCH,49);u.gap(plan,10);
        reserve=input(plan,"预留复习天数",draft!=null?draft.getString("volumeDays"):v.plan==null?"7":""+v.plan.reserve,5);
        preview=u.txt("",15,TEAL,true);u.pad(preview,0,14);u.add(plan,preview,MATCH,WRAP);
        reserve.addTextChangedListener(new TextWatcher(){
            public void beforeTextChanged(CharSequence t,int i,int n,int after){}
            public void onTextChanged(CharSequence t,int i,int before,int n){}
            public void afterTextChanged(Editable value){refresh();}
        });
        u.add(plan,u.button(v.plan==null?"启用备考计划":"更新备考计划",INK,WHITE,()->{
            ExamPlan next=proposed();
            if(next==null){a.toast("请选择未来的考试日期并填写复习天数");return;}
            apply(next,false);
        }),MATCH,48);
        if(v.plan!=null){
            u.gap(plan,10);
            u.add(plan,u.button("结束备考计划",BLUSH,INK,()->apply(null,false)),MATCH,48);
        }
        u.add(body,plan,MATCH,WRAP);
        refresh();
        s.subpage("bookPlan","词书计划",body,null,()->{u.dismissKeyboard(manual);pages.dashboard();});
        if(draft!=null && draft.containsKey("volumePicker"))choose(draft.getLong("volumePicker"));
    }
    private void choose(long value){
        u.dismissKeyboard(reserve);
        LocalDate day=LocalDate.ofEpochDay(value);
        picker=new DatePickerDialog(a,(view,y,m,d)->{exam=LocalDate.of(y,m+1,d).toEpochDay();refresh();},
                day.getYear(),day.getMonthValue()-1,day.getDayOfMonth());
        picker.getDatePicker().setMinDate(LocalDate.now().plusDays(1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli());
        Motion.picker(u,picker);
    }
    private ExamPlan proposed(){
        try{return ExamPlan.revise(pages.book().plan,0,exam,Integer.parseInt(reserve.getText().toString()),LocalDate.now().toEpochDay());}
        catch(IllegalArgumentException e){return null;}
    }
    private void refresh(){
        Motion.text(u,date,a.getString(R.string.book_exam,LocalDate.ofEpochDay(exam).toString()));
        ExamPlan p=proposed();Books.Volume v=pages.book();
        if(p==null)Motion.text(u,preview,"请选择未来的考试日期并填写复习天数");
        else Motion.text(u,preview,a.getString(R.string.book_forecast,v.remaining(),p.reserve,
                p.days(v.date)==0?"已进入复习期":a.getString(R.string.book_new_goal,p.target(v.date,v.remaining(),v.fresh))));
    }
    void refreshTiming(){if(timing!=null)timing.refresh();}
    private void apply(ExamPlan plan,boolean saveManual){
        int target=pages.book().target;
        if(saveManual)try{target=Integer.parseInt(manual.getText().toString());}catch(NumberFormatException e){target=0;}
        if(target<1 || target>Learning.MAX){a.toast("每日新词数请填 1 至 999");return;}
        u.dismissKeyboard(manual);
        int id=pages.book().id,count=target;
        long now=System.currentTimeMillis();
        a.updateLearning(db->Books.goal(db,id,count,plan,now),action->{
            pages.dashboard();a.toast(plan==null?"已使用手动目标":"已保存，当前按备考计划学习");
        });
    }
}
