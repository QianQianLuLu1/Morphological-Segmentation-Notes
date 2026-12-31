package com.chaiciji.app;

import android.os.Bundle;
import android.view.View;
import android.widget.*;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import static com.chaiciji.app.Statistics.ALL_BOOKS;
import static com.chaiciji.app.Statistics.CET;
import static com.chaiciji.app.Ui.*;
import static com.chaiciji.app.HapticPolicy.Cue;

/** The summary, chart, calendar and history share the same filtered report. */
final class ReportPages {
    private static final DateTimeFormatter DATE=DateTimeFormatter.ofPattern("M月d日",Locale.CHINA);
    private static final DateTimeFormatter STAMP=DateTimeFormatter.ofPattern("yyyy.MM.dd  HH:mm",Locale.CHINA);
    private final Screens s;
    private final MainActivity a;
    private final Ui u;
    private int book=ALL_BOOKS,scope=-1,span=7;
    private YearMonth month=YearMonth.now();
    private Statistics report;
    ReportPages(Screens screens){s=screens;a=s.a;u=s.u;}
    void save(Bundle b){
        b.putInt("statsBook",book);
        b.putInt("statsScope",scope);b.putInt("statsSpan",span);b.putString("statsMonth",month.toString());
    }
    boolean restore(Bundle b,String route){
        if(!"report".equals(route) && !"scores".equals(route))return false;
        restoreFilters(b);
        load("scores".equals(route));return true;
    }
    void restoreFilters(Bundle b){
        book=b.getInt("statsBook",ALL_BOOKS);
        if(book>CET && a.state.books.get(book)==null)book=ALL_BOOKS;
        scope=book==CET?b.getInt("statsScope",-1):-1;span=b.getInt("statsSpan",7);
        month=YearMonth.parse(b.getString("statsMonth",YearMonth.now().toString()));
    }
    void resume(){load(false);}
    void open(){open(ALL_BOOKS);}
    void open(int volume){book=volume;scope=-1;span=7;month=YearMonth.now();load(false);}
    void reload(){month=YearMonth.now();load(false);}
    private void load(boolean history){
        if(a.busy)return;
        int filter=scope,volume=book;
        a.update(db->report=Statistics.read(db.getReadableDatabase(),filter,LocalDate.now().toEpochDay(),volume),session->{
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
    void delayedScore(LinearLayout box,Statistics.FollowUp sample){
        LinearLayout row=u.row();
        u.add(row,u.fitStart("学满 7 天后实测",10,16,INK,true),0,MATCH,1);
        u.add(row,u.fit(percent(sample.right,sample.tested()),10,17,TEAL,true),64,MATCH);
        u.add(box,row,MATCH,32);
        String detail=sample.tested()==0?"近 30 天暂无符合条件的答题。":
                "近 30 天答对 "+sample.right+" / "+sample.tested()+" 词。";
        u.add(box,u.txt(detail+"从首次自评满 7 天起，每词只算这段时间内的第一次正式答题。",14,SUB,false),MATCH,WRAP);
    }
    private String title(int id){
        if(id==ALL_BOOKS)return "全部词书";
        if(id==CET)return WordIndex.NAMES[0];
        String name=a.state.books.get(id).name;
        return "全部词书".equals(name)?"自定义 · "+name:name;
    }
    private void chooseBook(){
        List<Integer> ids=new ArrayList<>(Arrays.asList(ALL_BOOKS,CET));
        ids.addAll(a.state.books.all.keySet());
        String[] names=new String[ids.size()];
        for(int i=0;i<names.length;i++)names[i]=title(ids.get(i));
        new Popups(u,"选择统计词书").choices(names,ids.indexOf(book),i->{
            if(a.busy || ids.get(i)==book)return;
            book=ids.get(i);scope=-1;load(false);
        });
    }
    private void show(){
        Statistics r=report;
        Statistics.Day today=r.days.getOrDefault(r.today,new Statistics.Day());
        LinearLayout body=u.col();
        TextView name=u.fit(title(book),11,16,INK,true);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        u.add(body,a.dropdown(name,this::chooseBook,WHITE),MATCH,47);u.gap(body,12);
        if(book==CET){
            u.add(body,u.segment(Quiz.SCOPES,scope+1,i->{if(!a.busy){scope=i-1;load(false);}}),MATCH,46);u.gap(body,14);
        }
        LinearLayout hero=s.panel(INK),head=u.row();
        u.add(head,u.icon(SPARK,SUN),21,21);u.gap(head,6);
        u.add(head,u.fitStart("今日学习",9,17,WHITE,true),0,MATCH,1);
        u.add(head,u.chip("连续 "+r.current+" 天",MINT,INK),103,27);
        u.add(hero,head,MATCH,29);u.gap(hero,13);
        LinearLayout counts=u.row();
        metric(counts,""+today.newWords(),"新词",true);metric(counts,""+today.reviews(),"复习次数",true);
        metric(counts,today.correct()+" / "+today.questions(),"测试答对",true);
        u.add(hero,counts,MATCH,56);
        u.add(body,hero,MATCH,WRAP);
        u.gap(body,14);
        LinearLayout summary=s.panel(WHITE),totals=u.row();
        metric(totals,""+r.learned,"累计已学",false);metric(totals,""+r.repeats,"累计复习",false);
        android.content.res.Configuration bounds=a.getResources().getConfiguration();
        if(bounds.screenWidthDp<450 && bounds.fontScale>1.3f){
            u.add(summary,totals,MATCH,56);u.gap(summary,11);totals=u.row();
        }
        metric(totals,""+r.studyDays,"学习天数",false);metric(totals,""+r.longest,"最长连续",false);
        u.add(summary,totals,MATCH,56);u.gap(summary,10);
        String pending=book==ALL_BOOKS?"":"  ·  待学习 "+(book==CET?r.pending:a.state.books.get(book).remaining())+" 词";
        u.add(summary,u.txt("学习中 "+(r.learned-r.mastered)+" 词"+pending,14,SUB,false),MATCH,WRAP);
        u.add(body,summary,MATCH,WRAP);
        s.drills.panel(body,book,scope,r.learned,r.mastered);
        u.gap(body,13);
        LinearLayout followUp=s.panel(WHITE);
        delayedScore(followUp,r.followUp);
        u.gap(followUp,10);s.line(followUp);s.weak.link(followUp,book,scope);
        u.add(body,followUp,MATCH,WRAP);
        s.label(body,"学习趋势");
        LinearLayout trend=s.panel(WHITE);
        Motion.Slot display=new Motion.Slot(u);
        u.add(trend,u.segment(new String[]{"近 7 天","近 30 天"},span==7?0:1,n->{
            Motion.followBelow(u,trend);
            span=n==0?7:30;bars(display);
        }),MATCH,43);
        u.add(trend,display,MATCH,WRAP);bars(display);
        u.add(body,trend,MATCH,WRAP);
        s.label(body,book==ALL_BOOKS?"打卡日历":"学习日历");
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
                "「全部词书」按词书累计词量、复习和测试。同一个词在两本书里学过，两本各算一次。学习天数按日期合并，任意一本完成任务即可打卡，每天只记一次。\n\n选「四六级」还可按模式查看。全部模式按卡号合并新词，单个模式按该模式首次自评计算。四六级待学习只计已加入列表的在架词。其他词书统计本书所有未学词。\n\n复习只计后续自评。连续两次记住视为掌握。测试按提交记录统计，四六级按该卡最近自评的模式归属。删除自定义单词会移除其学习和答题记录，打卡保留。")),()->a.selectTab(a.tab));
    }
    private String caption(long date){
        Statistics.Day d=report.days.getOrDefault(date,new Statistics.Day());
        return DATE.format(LocalDate.ofEpochDay(date))+"   新词 "+d.newWords()+"   复习 "+d.reviews()+"   测试 "+d.correct()+"/"+d.questions();
    }
    private void bars(Motion.Slot display){
        LinearLayout box=u.col();
        LinearLayout legend=u.row();u.gap(box,14);
        u.add(legend,u.chip("新词",AQUA,TEAL),WRAP,26);u.gap(legend,8);
        u.add(legend,u.chip("复习",SUN,INK),WRAP,26);u.grow(legend);
        long start=report.today-span+1;
        int max=1,volume=0;
        for(long date=start;date<=report.today;date++){
            Statistics.Day d=report.days.get(date);
            if(d!=null){max=Math.max(max,d.newWords()+d.reviews());volume+=d.newWords()+d.reviews();}
        }
        u.add(legend,u.fit(volume==0?"暂无记录":"最高 "+max,8,12,SUB,false),85,25);
        u.add(box,legend,MATCH,27);u.gap(box,12);
        LinearLayout bars=u.row();TextView selected=u.txt(caption(report.today),13,TEAL,true);
        List<View> stacks=new ArrayList<>();
        for(int i=0;i<span;i++){
            long date=start+i;
            Statistics.Day d=report.days.getOrDefault(date,new Statistics.Day());
            LinearLayout col=u.col();col.setGravity(android.view.Gravity.BOTTOM|android.view.Gravity.CENTER_HORIZONTAL);
            int width=span==7?16:5;
            int fresh=d.newWords()==0?0:Math.max(3,Math.round(84f*d.newWords()/max));
            int repeats=d.reviews()==0?0:Math.max(3,Math.round(84f*d.reviews()/max));
            if(span==7)u.add(col,u.fit(""+(d.newWords()+d.reviews()),7,11,SUB,true),MATCH,21);
            if(repeats+fresh>0){
                LinearLayout stack=u.col();
                if(repeats>0)bar(stack,SUN,width,repeats);
                if(fresh>0)bar(stack,TEAL,width,fresh);
                u.add(col,stack,width,repeats+fresh);
                stack.setPivotY(u.dp(repeats+fresh));
                stacks.add(stack);
            }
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
        display.show(box,WRAP,span==7?-12:12,0);
        if(display.isLaidOut() && !stacks.isEmpty()){
            Motion.tween(u,bars,330,36,Motion.TRAVEL,t->{
                for(int i=0;i<stacks.size();i++)stacks.get(i).setScaleY(.48f+.52f*t);
            });
        }
    }
    private void bar(LinearLayout parent,int color,int width,int height){
        int tint=color==SUN?u.colors.action(color):u.colors.foreground(color);
        View v=new View(a);v.setBackground(u.shape(tint,3));u.add(parent,v,width,height);
    }
    private void calendar(LinearLayout box){
        LinearLayout line=u.row();
        Motion.Slot dates=new Motion.Slot(u);
        TextView label=u.fit("",9,16,INK,true);
        View next=u.tool(RIGHT,"下个月",()->{});
        java.util.function.IntConsumer change=direction->{
            Motion.followBelow(u,box);
            month=month.plusMonths(direction);
            Motion.text(u,label,month.getYear()+" 年 "+month.getMonthValue()+" 月");
            Motion.enabled(u,next,month.isBefore(YearMonth.now()),.32f);
            dates.show(days(),WRAP,direction*18,0);
        };
        u.add(line,u.tool(LEFT,"上个月",()->change.accept(-1)),42,42);
        u.add(line,label,0,42,1);
        next.setOnClickListener(v->{if(next.isEnabled() && u.onPage(next))change.accept(1);});
        u.add(line,next,42,42);u.add(box,line,MATCH,43);u.gap(box,8);
        LinearLayout week=u.row();
        for(String d:"一 二 三 四 五 六 日".split(" "))u.add(week,u.fit(d,8,12,SUB,false),0,28,1);
        u.add(box,week,MATCH,28);
        u.add(box,dates,MATCH,WRAP);
        change.accept(0);
    }
    private View days(){
        LinearLayout box=u.col();
        int first=month.atDay(1).getDayOfWeek().getValue()-1,learned=0,done=0;
        TextView detail=u.txt("",13,TEAL,true);
        View[] selection={null};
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
                if(day<=report.today)u.click(cell,11,()->{
                    if(selection[0]==cell)return;
                    if(selection[0]!=null)Motion.outline(u,selection[0],false,TEAL);
                    selection[0]=cell;
                    Motion.outline(u,cell,true,d.achieved?MINT:TEAL);
                    Motion.text(u,detail,caption(day));
                });
                LinearLayout.LayoutParams p=u.lp(0,33,1);p.setMargins(u.dp(1),u.dp(2),u.dp(1),u.dp(2));row.addView(cell,p);
            }
            u.add(box,row,MATCH,37);
        }
        u.gap(box,12);
        LinearLayout legend=u.row();
        u.add(legend,u.chip("学习 "+learned+" 天",AQUA,TEAL),106,28);
        if(book==ALL_BOOKS){u.gap(legend,8);u.add(legend,u.chip("达标 "+done+" 天",TEAL,WHITE),106,28);}
        u.add(box,legend,MATCH,28);u.gap(box,9);
        detail.setText("点选日期，查看当天记录");detail.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        detail.setMinHeight(u.dp(23));u.add(box,detail,MATCH,WRAP);
        return box;
    }
    private void history(){
        Statistics r=report;
        LinearLayout view=u.col();
        TextView tag=u.chip(scope<0?title(book):Quiz.SCOPES[scope+1],AQUA,TEAL);
        tag.setMaxWidth(u.dp(128));
        u.add(view,a.bar("历史成绩",true,tag),MATCH,66);
        if(r.rounds.isEmpty())u.add(view,u.placeholder(QUIZ,"还没有测试成绩"),MATCH,0,1);
        else u.add(view,s.list("scores/"+book+"/"+scope,r.rounds.size(),i->{
            Statistics.Result item=r.rounds.get(i);
            LinearLayout block=s.panel(WHITE),line=u.row();
            String name=(item.book==CET?(item.wrongOnly?"错词 · ":""):title(item.book)+" · ")+item.practice();
            TextView round=u.fitStart(name,9,16,INK,true);
            round.setEllipsize(android.text.TextUtils.TruncateAt.END);
            u.add(line,round,0,29,1);
            u.add(line,u.chip(item.right+" / "+item.answered+" 正确",AQUA,TEAL),111,28);
            u.add(block,line,MATCH,29);u.gap(block,6);
            String stamp=STAMP.format(Instant.ofEpochMilli(item.started).atZone(ZoneId.systemDefault()));
            String count=item.answered+" 题计入"+(item.book==CET?" / 全卷 "+item.total+" 题":"");
            u.add(block,u.txt(stamp+"    ·    "+count,13,SUB,false),MATCH,WRAP);
            return block;
        }),MATCH,0,1);
        a.page(view,this::show,false);s.route="scores";
    }
}
