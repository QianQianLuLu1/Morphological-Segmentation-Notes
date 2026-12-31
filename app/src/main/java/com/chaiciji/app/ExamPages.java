package com.chaiciji.app;

import android.app.DatePickerDialog;
import android.os.Bundle;
import android.text.*;
import android.widget.*;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import static com.chaiciji.app.Ui.*;
import static com.chaiciji.app.HapticPolicy.Cue;

final class ExamPages {
    private static final DateTimeFormatter DATE=DateTimeFormatter.ofPattern("yyyy 年 M 月 d 日",Locale.CHINA);
    private final Screens s;
    private final MainActivity a;
    private final Ui u;
    private int pool;
    private long exam;
    private String manual;
    private TextView date,count,summary,save;
    private EditText reserve;
    private final int[] totals=new int[3],remaining=new int[3];
    private DatePickerDialog picker;

    ExamPages(Screens screens){s=screens;a=s.a;u=s.u;}
    void save(Bundle b){
        if(!"exam".equals(s.route))return;
        b.putInt("examPool",pool);b.putLong("examDay",exam);b.putString("examBuffer",reserve.getText().toString());
        b.putString("manualDraft",manual);
        if(picker!=null && picker.isShowing()){
            DatePicker dp=picker.getDatePicker();
            b.putLong("calendar",LocalDate.of(dp.getYear(),dp.getMonth()+1,dp.getDayOfMonth()).toEpochDay());
        }
    }
    void open(Bundle draft){
        Learning.Overview o=a.state.learning;
        ExamPlan p=o.plan;
        pool=draft!=null?draft.getInt("examPool"):p==null?a.pool:p.pool;
        exam=draft!=null?draft.getLong("examDay"):p==null?o.date+90:p.exam;
        manual=draft!=null?draft.getString("manualDraft"):s.studyPages.draft();
        java.util.Arrays.fill(totals,0);java.util.Arrays.fill(remaining,0);
        for(Rules.Card c:a.state.cards){
            int i=c.level==4?1:2;
            totals[0]++;totals[i]++;
            if(!o.words.containsKey(c.id)){remaining[0]++;remaining[i]++;}
        }
        LinearLayout body=u.col(),hero=s.panel(INK),form=s.panel(WHITE);
        count=u.fitStart("",12,27,WHITE,true);
        u.add(hero,count,MATCH,44);u.gap(hero,5);
        summary=u.txt("",14,0xffd3f1e7,false);u.add(hero,summary,MATCH,WRAP);
        u.add(body,hero,MATCH,WRAP);u.gap(body,15);
        u.add(form,u.txt("备考范围",16,INK,true),MATCH,WRAP);u.gap(form,9);
        u.add(form,u.segment(ExamPlan.POOLS,pool,n->{pool=n;preview();}),MATCH,48);
        u.gap(form,10);u.add(form,u.txt("「全部」包括四级和六级新增词。只限制新词，三个模式的到期复习都保留。",13,SUB,false),MATCH,WRAP);
        u.gap(form,17);s.line(form);u.gap(form,15);
        u.add(form,u.txt("考试日期",16,INK,true),MATCH,WRAP);u.gap(form,9);
        date=u.button("",AQUA,TEAL,()->chooseDate(exam));
        u.add(form,date,MATCH,48);u.gap(form,15);
        LinearLayout field=u.row();
        u.add(field,u.txt("预留复习天数",16,INK,true),0,WRAP,1);
        reserve=u.field("天数",InputType.TYPE_CLASS_NUMBER,5);
        reserve.setContentDescription("预留复习天数");reserve.setSelectAllOnFocus(true);
        reserve.setText(draft!=null?draft.getString("examBuffer"):String.valueOf(p==null?7:p.reserve));
        u.add(field,reserve,108,WRAP);u.add(form,field,MATCH,WRAP);u.gap(form,10);
        u.add(form,u.txt("填 0 可学到考前一天。复习期暂停自动补新词，仍可手动学。考后恢复原手动目标。",13,SUB,false),MATCH,WRAP);
        u.add(body,form,MATCH,WRAP);u.gap(body,15);
        save=u.button("保存计划",SUN,INK,this::apply);
        u.add(body,save,MATCH,54);
        if(p!=null){
            u.gap(body,10);
            u.add(body,u.button("结束计划，恢复每天 "+o.target+" 词",WHITE,TEAL,()->{
                u.dismissKeyboard(reserve);
                a.updateLearning(db->Learning.target(db.getWritableDatabase(),o.target,System.currentTimeMillis()),token->{
                    a.selectTab(a.tab);a.toast("已恢复手动目标");u.pageFeedback(Cue.CONFIRM);
                });
            }),MATCH,49);
        }
        reserve.addTextChangedListener(new TextWatcher(){
            @Override public void beforeTextChanged(CharSequence cs,int start,int count,int after){}
            @Override public void onTextChanged(CharSequence cs,int start,int before,int count){preview();}
            @Override public void afterTextChanged(Editable e){}
        });
        reserve.setOnEditorActionListener((v,action,event)->{u.dismissKeyboard(reserve);return true;});
        preview();
        s.subpage("exam","备考计划",body,null,()->{u.dismissKeyboard(reserve);s.studyPages.goals(manual);});
        if(draft==null)u.pageFeedback(Cue.SELECT);
        if(draft!=null && draft.containsKey("calendar"))chooseDate(draft.getLong("calendar"));
    }
    private void chooseDate(long epoch){
        u.dismissKeyboard(reserve);
        LocalDate day=LocalDate.ofEpochDay(epoch);
        picker=new DatePickerDialog(a,(view,y,m,d)->{
            exam=LocalDate.of(y,m+1,d).toEpochDay();preview();u.haptics.fire(Cue.SELECT);
        },day.getYear(),day.getMonthValue()-1,day.getDayOfMonth());
        picker.getDatePicker().setMinDate(LocalDate.now().plusDays(1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli());
        Motion.picker(u,picker);
    }
    private int days(){
        try{return Integer.parseInt(reserve.getText().toString());}catch(NumberFormatException e){return -1;}
    }
    private void preview(){
        Motion.text(u,date,a.getString(R.string.exam_picker,DATE.format(LocalDate.ofEpochDay(exam))));
        long today=LocalDate.now().toEpochDay();
        boolean valid=exam>today && days()>=0;
        Motion.enabled(u,save,valid,.55f);
        if(exam==today && a.state.learning.plan!=null && a.state.learning.plan.exam==today){
            Motion.text(u,count,"今天考试");
            Motion.text(u,summary,a.getString(R.string.exam_today,a.state.learning.target));
            return;
        }
        if(!valid){
            Motion.text(u,count,"计划待调整");
            Motion.text(u,summary,exam<=today?"请重新选择未来的考试日期。":"请填写预留的复习天数。");return;
        }
        ExamPlan p=ExamPlan.revise(a.state.learning.plan,pool,exam,days(),today);
        int quota=p.target(today,remaining[pool],a.state.learning.todayNew[pool]);
        Motion.text(u,count,a.getString(R.string.exam_countdown,exam-today));
        if(p.days(today)==0){
            Motion.text(u,summary,a.getString(R.string.exam_revision,ExamPlan.POOLS[pool],remaining[pool],p.reserve));
            return;
        }
        Motion.text(u,summary,a.getString(R.string.exam_preview,ExamPlan.POOLS[pool],totals[pool],remaining[pool],
                p.days(today),p.reserve,quota,a.state.learning.todayNew[pool],
                days()!=p.reserve?"\n已缩短复习期，保留至少一天学习新词。":""));
    }
    private void apply(){
        preview();if(!save.isEnabled() || a.busy)return;
        long now=System.currentTimeMillis();
        ExamPlan p=ExamPlan.revise(a.state.learning.plan,pool,exam,days(),Learning.day(now));
        u.dismissKeyboard(reserve);
        a.updateLearning(db->Learning.plan(db.getWritableDatabase(),p,now),token->{
            a.selectTab(a.tab);a.toast("已启用"+ExamPlan.POOLS[p.pool]+"备考计划");
            if(u.haptics.current(token))u.pageFeedback(Cue.SUCCESS);
        });
    }
}
