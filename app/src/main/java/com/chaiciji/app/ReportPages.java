package com.chaiciji.app;

import android.os.Bundle;
import android.view.View;
import android.widget.*;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import static com.chaiciji.app.Ui.*;
import static com.chaiciji.app.HapticPolicy.Cue;

/** The summary, chart, calendar and history share the same filtered report. */
final class ReportPages {
    private static final DateTimeFormatter DATE=DateTimeFormatter.ofPattern("M月d日",Locale.CHINA);
    private static final DateTimeFormatter STAMP=DateTimeFormatter.ofPattern("yyyy.MM.dd  HH:mm",Locale.CHINA);
    private final Screens s;
    private final MainActivity a;
    private final Ui u;
    private int scope=-1,span=7;
    private YearMonth month=YearMonth.now();
    private Statistics report;
    ReportPages(Screens screens){s=screens;a=s.a;u=s.u;}
    void save(Bundle b){
        b.putInt("statsScope",scope);b.putInt("statsSpan",span);b.putString("statsMonth",month.toString());
    }
    boolean restore(Bundle b,String route){
        if(!"report".equals(route) && !"scores".equals(route))return false;
        scope=b.getInt("statsScope",-1);span=b.getInt("statsSpan",7);
        month=YearMonth.parse(b.getString("statsMonth",YearMonth.now().toString()));
        load("scores".equals(route));return true;
    }
    void open(){scope=-1;span=7;month=YearMonth.now();load(false);}
    void reload(){month=YearMonth.now();load(false);}
    private void load(boolean history){
        if(a.busy)return;
        int filter=scope;
        a.update(db->report=Statistics.read(db.getReadableDatabase(),filter,LocalDate.now().toEpochDay()),session->{
            if(history)history();else show();
        },false);
    }
    private void metric(LinearLayout row,String value,String title,boolean dark){
        LinearLayout col=u.col();
        u.add(col,u.fit(value,10,23,dark?WHITE:INK,true),MATCH,33);
        u.add(col,u.fit(title,8,12,dark?MINT:SUB,false),MATCH,23);u.add(row,col,0,56,1);
    }
    private String percent(int n,int total){
        return total==0?"—":Math.round(100.0*n/total)+"%";
    }
    private void show(){
        Statistics r=report;
        Statistics.Day today=r.days.getOrDefault(r.today,new Statistics.Day());
        LinearLayout body=u.col();
        u.add(body,u.segment(Quiz.SCOPES,scope+1,i->{if(!a.busy){scope=i-1;load(false);}}),MATCH,46);u.gap(body,14);
        LinearLayout hero=s.panel(INK),head=u.row();
        u.add(head,u.icon(SPARK,SUN),21,21);u.gap(head,6);
        u.add(head,u.fitStart("今日四六级",9,17,WHITE,true),0,MATCH,1);
        u.add(head,u.chip("连续 "+r.current+" 天",MINT,INK),103,27);
        u.add(hero,head,MATCH,29);u.gap(hero,13);
        LinearLayout counts=u.row();
        metric(counts,""+today.fresh,"新词",true);metric(counts,""+today.repeats,"复习次数",true);
        metric(counts,today.right+" / "+today.answered,"测试答对",true);
        u.add(hero,counts,MATCH,56);
        if(scope<0 && today.bookNew+today.bookReview+today.bookQuestions>0){
            u.gap(hero,11);u.add(hero,u.txt(otherBooks(today),14,MINT,true),MATCH,WRAP);
        }
        u.add(body,hero,MATCH,WRAP);
        u.gap(body,14);
        LinearLayout summary=s.panel(WHITE),totals=u.row();
        metric(totals,""+r.learned,"累计已学",false);metric(totals,""+r.repeats,"累计复习",false);
        android.content.res.Configuration bounds=a.getResources().getConfiguration();
        if(bounds.screenWidthDp<450 && bounds.fontScale>1.3f){
            u.add(summary,totals,MATCH,56);u.gap(summary,11);totals=u.row();
        }
        metric(totals,""+r.studyDays,"学习天数",false);metric(totals,""+r.longest,"最长连续",false);
        u.add(summary,totals,MATCH,56);u.gap(summary,14);s.line(summary);u.gap(summary,13);
        LinearLayout mastery=u.row();
        u.add(mastery,u.fitStart("掌握程度",9,16,INK,true),0,MATCH,1);
        u.add(mastery,u.fit(percent(r.mastered,r.learned),9,17,TEAL,true),63,MATCH);
        u.add(summary,mastery,MATCH,27);u.gap(summary,8);
        u.add(summary,u.track(r.mastered,Math.max(1,r.learned),TEAL,WASH),MATCH,8);u.gap(summary,8);
        u.add(summary,u.fitStart("已掌握 "+r.mastered+"    学习中 "+(r.learned-r.mastered)+"    待学习 "+r.pending,8,13,SUB,false),MATCH,23);
        u.add(body,summary,MATCH,WRAP);
        s.label(body,"学习趋势");
        LinearLayout trend=s.panel(WHITE),display=u.col();
        u.add(trend,u.segment(new String[]{"近 7 天","近 30 天"},span==7?0:1,n->{
            span=n==0?7:30;bars(display);
        }),MATCH,43);
        u.add(trend,display,MATCH,WRAP);bars(display);
        u.add(body,trend,MATCH,WRAP);
        s.label(body,"打卡日历");
        LinearLayout calendar=s.panel(WHITE);calendar(calendar);
        u.add(body,calendar,MATCH,WRAP);
        s.label(body,"测试表现");
        LinearLayout marks=s.panel(WHITE),scores=u.row();
        metric(scores,percent(r.right,r.answered),"正确率",false);
        metric(scores,""+r.answered,"已答题",false);metric(scores,""+r.right,"答对",false);
        u.add(marks,scores,MATCH,56);u.gap(marks,12);s.line(marks);
        s.entry(marks,HISTORY,"历史成绩",r.rounds.size()+" 轮",this::history);
        u.add(body,marks,MATCH,WRAP);
        s.subpage("report","学习统计",body,u.tool(INFO,"统计规则",()->s.notice("统计规则",
                "「全部」中的学习天数和打卡日历跨词书合并，任意一本完成当日任务即可打卡。四六级词量和测验独立统计。其他词书的累计成绩可到「我的词书」内查看。\n\n全部模式按卡号合并新词，单个模式按该模式首次自评计算。复习只计后续自评。连续两次「记住了」视为已掌握，掌握率按已学词计算。待学习仅含已加入列表的在架词。\n\n测试单独统计，全部范围的答题按该卡最近自评的模式归属。中途离开保留已提交的成绩。")),()->a.selectTab(a.tab));
    }
    private String caption(long date){
        Statistics.Day d=report.days.getOrDefault(date,new Statistics.Day());
        String extra=d.bookNew+d.bookReview+d.bookQuestions>0?"\n"+otherBooks(d):"";
        return DATE.format(LocalDate.ofEpochDay(date))+"   新词 "+d.fresh+"   复习 "+d.repeats+"   测试 "+d.right+"/"+d.answered+extra;
    }
    private String otherBooks(Statistics.Day d){
        return "其他词书 · 新词 "+d.bookNew+"  复习 "+d.bookReview+"  测试 "+d.bookRight+"/"+d.bookQuestions;
    }
    private void bars(LinearLayout box){
        box.removeAllViews();
        LinearLayout legend=u.row();u.gap(box,14);
        u.add(legend,u.chip("新词",AQUA,TEAL),WRAP,26);u.gap(legend,8);
        u.add(legend,u.chip("复习",SUN,INK),WRAP,26);u.grow(legend);
        long start=report.today-span+1;
        int max=1,volume=0;
        for(long date=start;date<=report.today;date++){
            Statistics.Day d=report.days.get(date);
            if(d!=null){max=Math.max(max,d.fresh+d.repeats);volume+=d.fresh+d.repeats;}
        }
        u.add(legend,u.fit(volume==0?"暂无记录":"最高 "+max,8,12,SUB,false),85,25);
        u.add(box,legend,MATCH,27);u.gap(box,12);
        LinearLayout bars=u.row();TextView selected=u.txt(caption(report.today),13,TEAL,true);
        for(int i=0;i<span;i++){
            long date=start+i;
            Statistics.Day d=report.days.getOrDefault(date,new Statistics.Day());
            LinearLayout col=u.col();col.setGravity(android.view.Gravity.BOTTOM|android.view.Gravity.CENTER_HORIZONTAL);
            int width=span==7?16:5;
            int fresh=d.fresh==0?0:Math.max(3,Math.round(84f*d.fresh/max));
            int repeats=d.repeats==0?0:Math.max(3,Math.round(84f*d.repeats/max));
            if(span==7)u.add(col,u.fit(""+(d.fresh+d.repeats),7,11,SUB,true),MATCH,21);
            if(repeats>0)bar(col,SUN,width,repeats);
            if(fresh>0)bar(col,TEAL,width,fresh);
            if(repeats+fresh==0)bar(col,LINE,width,3);
            u.gap(col,6);
            if(span==7)u.add(col,u.fit(""+LocalDate.ofEpochDay(date).getDayOfMonth(),8,12,SUB,false),MATCH,21);
            col.setContentDescription(caption(date));u.click(col,6,()->Motion.text(u,selected,caption(date)));
            u.add(bars,col,0,MATCH,1);
        }
        u.add(box,bars,MATCH,span==7?144:97);
        if(span!=7){
            LinearLayout range=u.row();
            u.add(range,u.txt(DATE.format(LocalDate.ofEpochDay(start)),12,SUB,false),WRAP,WRAP);u.grow(range);
            u.add(range,u.txt("今天",12,SUB,false),WRAP,WRAP);u.add(box,range,MATCH,WRAP);
        }
        u.gap(box,8);s.line(box);u.gap(box,8);
        selected.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        selected.setMinHeight(u.dp(24));u.add(box,selected,MATCH,WRAP);
    }
    private void bar(LinearLayout parent,int color,int width,int height){
        int tint=color==SUN?u.colors.action(color):u.colors.foreground(color);
        View v=new View(a);v.setBackground(u.shape(tint,3));u.add(parent,v,width,height);
    }
    private void calendar(LinearLayout box){
        box.removeAllViews();
        LinearLayout line=u.row();
        u.add(line,u.tool(LEFT,"上个月",()->{month=month.minusMonths(1);calendar(box);}),42,42);
        u.add(line,u.fit(month.getYear()+" 年 "+month.getMonthValue()+" 月",9,16,INK,true),0,42,1);
        View next=u.tool(RIGHT,"下个月",()->{month=month.plusMonths(1);calendar(box);});
        next.setEnabled(month.isBefore(YearMonth.now()));next.setAlpha(next.isEnabled()?1:.32f);
        u.add(line,next,42,42);u.add(box,line,MATCH,43);u.gap(box,8);
        LinearLayout week=u.row();
        for(String d:"一 二 三 四 五 六 日".split(" "))u.add(week,u.fit(d,8,12,SUB,false),0,28,1);
        u.add(box,week,MATCH,28);
        int first=month.atDay(1).getDayOfWeek().getValue()-1,learned=0,done=0;
        TextView detail=u.txt("",13,TEAL,true);
        for(int k=0;k<first+month.lengthOfMonth();k+=7){
            LinearLayout row=u.row();
            for(int i=0;i<7;i++){
                int n=k+i-first+1;
                if(n<1 || n>month.lengthOfMonth()){u.add(row,new Space(a),0,37,1);continue;}
                long day=month.atDay(n).toEpochDay();
                Statistics.Day d=report.days.getOrDefault(day,new Statistics.Day());
                if(d.achieved)done++;if(d.studied)learned++;
                TextView cell=u.fit(""+n,8,14,d.achieved?WHITE:d.studied?TEAL:day>report.today?0xff96a29d:INK,d.studied);
                cell.setBackground(u.shape(d.achieved?TEAL:d.studied?AQUA:0,11,TEAL,day==report.today?1.5f:0));
                cell.setContentDescription(caption(day)+(d.achieved?" 已达标":d.studied?" 已学习":""));
                if(day<=report.today)u.click(cell,11,()->Motion.text(u,detail,caption(day)));
                LinearLayout.LayoutParams p=u.lp(0,33,1);p.setMargins(u.dp(1),u.dp(2),u.dp(1),u.dp(2));row.addView(cell,p);
            }
            u.add(box,row,MATCH,37);
        }
        u.gap(box,12);
        LinearLayout legend=u.row();
        u.add(legend,u.chip("学习 "+learned+" 天",AQUA,TEAL),106,28);
        if(scope<0){u.gap(legend,8);u.add(legend,u.chip("达标 "+done+" 天",TEAL,WHITE),106,28);}
        u.add(box,legend,MATCH,28);u.gap(box,9);
        detail.setText("点选日期，查看当天记录");detail.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        detail.setMinHeight(u.dp(23));u.add(box,detail,MATCH,WRAP);
    }
    private void history(){
        Statistics r=report;
        LinearLayout view=u.col();
        u.add(view,a.bar("历史成绩",true,u.chip(Quiz.SCOPES[scope+1],AQUA,TEAL)),MATCH,66);
        if(r.rounds.isEmpty())u.add(view,u.placeholder(QUIZ,"还没有测试成绩"),MATCH,0,1);
        else u.add(view,s.list("scores"+scope,r.rounds.size(),i->{
            Statistics.Result item=r.rounds.get(i);
            LinearLayout block=s.panel(WHITE),line=u.row();
            u.add(line,u.fitStart((item.wrongOnly?"错词 · ":"")+Quiz.KINDS[item.kind],9,16,INK,true),0,29,1);
            u.add(line,u.chip(item.right+" / "+item.answered+" 正确",AQUA,TEAL),111,28);
            u.add(block,line,MATCH,29);u.gap(block,6);
            String stamp=STAMP.format(Instant.ofEpochMilli(item.started).atZone(ZoneId.systemDefault()));
            u.add(block,u.txt(stamp+"    ·    "+item.answered+" 题计入 / 全卷 "+item.total+" 题",13,SUB,false),MATCH,WRAP);
            return block;
        }),MATCH,0,1);
        a.page(view,this::show,false);s.route="scores";
    }
}
