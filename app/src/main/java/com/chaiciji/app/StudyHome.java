package com.chaiciji.app;

import android.os.Bundle;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import androidx.core.view.OneShotPreDrawListener;
import static com.chaiciji.app.Ui.*;
import static com.chaiciji.app.Rules.*;

/** Shared presentation of the current book's tasks. The scheduler owns all counts. */
final class StudyHome {
    private final Screens s;
    private final MainActivity a;
    private final Ui u;
    private final Bundle expanded=new Bundle();
    private TextView instruction,primary,pack;
    private int reserved;

    StudyHome(Screens screens){s=screens;a=s.a;u=s.u;}
    void save(Bundle out){out.putBundle("studySections",new Bundle(expanded));}
    void restore(Bundle in){
        Bundle sections=in.getBundle("studySections");
        if(sections!=null)expanded.putAll(sections);
    }
    void leaving(){
        if(primary!=null && primary.isAttachedToWindow())instruction=primary=pack=null;
    }

    void daily(LinearLayout body,Books.Volume book,boolean compact,Runnable start){
        boolean cet=book==null,empty=!cet && book.words.isEmpty();
        Learning.Overview o=a.state.learning;
        ExamPlan plan=cet?o.plan:book.plan;
        int fresh=cet?o.fresh:book.fresh,required=cet?o.required:book.required;
        boolean reviewing=cet?o.reviewing():book.reviewing();
        Album album=cet?a.state.album(0):book.album;
        boolean reached=album==null?book.done(System.currentTimeMillis()):album.goalToday;
        Store.Pack open=cet?a.state.active:album==null?null:album.active;
        reserved=reservedNew(book,open);
        LinearLayout hero=s.panel(INK),head=u.row(),progress=u.row(),buttons=u.row();
        u.pad(hero,compact?13:17,compact?12:16);
        u.add(head,u.icon(reached?CHECK:TARGET,MINT),21,21);u.gap(head,7);
        u.add(head,u.fitStart("今日任务",12,17,WHITE,true),0,MATCH,1);
        String badge=reached?"本书达标  ·  ":o.achieved?"已打卡  ·  ":"";
        TextView streak=u.fit(badge+"连续 "+o.streak+" 天",10,13,MINT,true);
        streak.setGravity(android.view.Gravity.END|android.view.Gravity.CENTER_VERTICAL);
        u.add(head,streak,0,MATCH,1.6f);u.add(hero,head,MATCH,26);
        if(plan!=null){
            String exam=plan.exam==o.date?"今天考试":"距考试 "+(plan.exam-o.date)+" 天";
            String status=reviewing?"复习期":cet?"剩余 "+o.remaining+" 词":"留 "+plan.reserve+" 天复习";
            u.add(hero,u.fitStart((cet?ExamPlan.POOLS[o.pool()]+" · ":"")+exam+" · "+status,10,14,SUN,true),MATCH,26);
        }
        u.gap(hero,compact?7:10);
        instruction=u.add(hero,u.txt("",18,WHITE,true),MATCH,WRAP);
        instruction.setBreakStrategy(android.graphics.text.LineBreaker.BREAK_STRATEGY_BALANCED);
        u.gap(hero,compact?10:13);
        if(required>0)u.add(hero,u.track("daily/"+(cet?0:book.id)+"/"+o.date,fresh,required,MINT,0x44ffffff),MATCH,7);
        String label=empty?"还没有单词":reviewing?"暂停自动学新词":required==0?"新词已学完":"新词 "+fresh+" / "+required;
        u.add(progress,u.fitStart(label,10,14,WHITE,false),0,MATCH,1);
        u.add(progress,u.fit(cet?"每日目标":"词书计划",10,14,MINT,true),76,MATCH);
        u.add(progress,u.icon(RIGHT,MINT),15,15);
        u.click(progress,10,()->{if(cet)s.studyPages.goals(null);else s.books.showPlan();});
        u.add(hero,progress,MATCH,46);
        primary=u.button("",MINT,INK,()->{
            if(a.busy)return;
            if(onlyPackLeft(book,System.currentTimeMillis()))a.resumeCard();
            else start.run();
        });
        u.add(buttons,primary,0,compact?47:51,1.6f);
        pack=null;
        if(cet || !book.custom()){
            pack=u.button(open==null?"自己拆包":"继续拆卡",0xff3a5a52,WHITE,this::manualPack);
            u.add(buttons,pack,0,compact?47:51,1);
            ((LinearLayout.LayoutParams)pack.getLayoutParams()).setMarginStart(u.dp(10));
        }
        u.add(hero,buttons,MATCH,WRAP);
        u.add(body,hero,MATCH,WRAP);u.gap(body,compact?11:15);
        refresh(book,System.currentTimeMillis());
    }
    void manualPack(){
        if(a.collection().active!=null){a.resumeCard();return;}
        if(a.book==0 && a.state.learning.plan!=null){
            a.pool=a.state.learning.pool();a.prefs.edit().putInt("pool",a.pool).apply();
        }
        a.openTab(0);
    }
    // A partly opened pack only blocks today's goal if there are too few other new cards.
    private int reservedNew(Books.Volume book,Store.Pack open){
        if(open==null)return 0;
        int n=0;
        for(int i=open.shown;i<open.count;i++){
            int id=open.ids[i];
            if(book==null){
                Learning.Overview o=a.state.learning;
                if(!o.words.containsKey(id) && a.state.copies[id]==0 &&
                        matches(a.state.card(id),o.pool(),0,0,0))n++;
            }else if(!book.learned.containsKey(id) && !book.album.counts.containsKey(id))n++;
        }
        return n;
    }
    private boolean onlyPackLeft(Books.Volume book,long now){
        if(reserved==0)return false;
        if(book==null)return a.state.learning.needed()>0 && a.state.learning.remaining==reserved && a.state.dueAll(now)==0;
        return book.needed()>0 && book.remaining()==reserved && book.due(now)==0;
    }
    void refresh(Books.Volume book,long now){
        if(instruction==null)return;
        Learning.Overview o=a.state.learning;
        int due=book==null?a.state.dueAll(now):book.due(now);
        int need=book==null?o.needed():book.needed();
        int available=(book==null?o.remaining:book.remaining())-reserved;
        boolean blocked=onlyPackLeft(book,now);
        String text,action="开始今日学习";
        if(book!=null && book.words.isEmpty()){
            text="先添加单词，或导入自己的词表";
            action="添加第一个单词";
        }else if(blocked){
            text="剩余新词在未拆完的卡包里";action="继续拆卡";
        }else if(need>0 && reserved>0 && need>available){
            text=(due>0?"先复习 "+due+" 项，":"")+"还有 "+(need-available)+" 个新词需拆卡";
        }else if(need>0){
            text=(due>0?"先复习 "+due+" 项，再学 ":"今天还需学 ")+need+" 个新词";
        }else if(due>0)text="还有 "+due+" 项到期复习";
        else{
            text=(book==null?o.reviewing():book.reviewing())?"复习期，暂无到期任务":
                    (book==null?o.required:book.required)==0?"本书已学完，暂无到期复习":"今日任务已完成";
            action=book==null?"回顾今日学习":"查看学习进度";
        }
        Motion.text(u,instruction,text);
        Motion.text(u,primary,action);
        if(pack!=null)pack.setVisibility(blocked?View.GONE:View.VISIBLE);
    }

    void shortcuts(LinearLayout body,boolean compact,Books.Volume book,Runnable test,Runnable mistakes,Runnable report){
        int id=book==null?0:book.id;
        LinearLayout tools=u.row();
        tile(tools,REPLAY,"薄弱词",AQUA,a.state.weak.list(id,-1).size(),()->s.weak.open(id,-1));
        tile(tools,QUIZ,book==null?"单词测试":"词书测试",0xffffedb8,0,test);
        tile(tools,MISTAKES,book==null?"错词本":"本书错词",BLUSH,
                book==null?a.state.learning.mistakes:book.mistakes.size(),mistakes);
        tile(tools,GRAPH,book==null?"学习统计":"本书统计",SOFT[1],0,report);
        u.add(body,tools,MATCH,compact?66:76);u.gap(body,compact?11:15);
    }
    private void tile(LinearLayout tools,int type,String text,int bg,int count,Runnable tap){
        if(tools.getChildCount()>0)u.gap(tools,8);
        LinearLayout tile=u.col();tile.setGravity(android.view.Gravity.CENTER);
        u.glass.control(tile,18,bg);
        u.pad(tile,4,0);
        LinearLayout icon=u.row();icon.setGravity(android.view.Gravity.CENTER);
        u.add(icon,u.icon(type,INK),22,22);
        if(count>0){
            u.gap(icon,2);
            u.add(icon,u.fit(""+count,8,12,INK,true),count>=100?29:20,22);
        }
        u.add(tile,icon,MATCH,25);u.gap(tile,4);
        u.add(tile,u.fit(text,10,15,INK,true),MATCH,25);
        u.click(tile,18,tap);u.add(tools,tile,0,MATCH,1);
    }
    void topics(LinearLayout parent){
        android.content.res.Configuration c=a.getResources().getConfiguration();
        String detail=c.fontScale>=1.35f && c.screenWidthDp<480?"":"拆词记忆";
        s.entry(parent,BOOK,"词根词缀专题",detail,s.topics::open);
    }
    /** Expansion is local to a book and survives re-creation, but not a fresh launch. */
    LinearLayout section(LinearLayout body,boolean modes){
        String key=modes?"modes":"practice/"+a.book;
        LinearLayout card=s.panel(WHITE),header=u.row(),content=u.col();
        u.pad(card,13,2);
        u.add(header,u.icon(modes?STACK:SPARK,TEAL),21,21);u.gap(header,10);
        u.add(header,u.fitStart(modes?"分模式学习":"更多练习",12,16,INK,true),0,MATCH,1);
        TextView summary=u.fit(modes?"当前 · "+MODES[a.mode]:"自由练习",10,13,SUB,false);
        u.add(header,summary,89,MATCH);u.gap(header,3);
        View arrow=u.icon(DOWN,TEAL);
        u.add(header,arrow,18,18);
        u.add(card,header,MATCH,55);
        content.setPadding(0,u.dp(5),0,u.dp(12));
        u.add(card,content,MATCH,WRAP);
        u.add(body,card,MATCH,WRAP);u.gap(body,11);
        Runnable display=()->{
            boolean open=expanded.getBoolean(key);
            content.setVisibility(open?View.VISIBLE:View.GONE);
            header.setStateDescription(open?"已展开":"已收起");
            Motion.rotate(u,arrow,open);
            Motion.text(u,summary,open?"收起":modes?"当前 · "+MODES[a.mode]:"自由练习");
        };
        display.run();
        u.click(header,14,()->{
            boolean open=!expanded.getBoolean(key);
            expanded.putBoolean(key,open);
            Reflow.change(u,card,!open,display);
            u.haptics.fire(HapticPolicy.Cue.SELECT);
            if(open){
                OneShotPreDrawListener.add(card,()->{
                    if(!content.isShown() || !(body.getParent() instanceof ScrollView))return;
                    // Measure after expansion. The floating tab bar occupies the
                    // scroll view's bottom padding, even with clipToPadding off.
                    ScrollView scroll=(ScrollView)body.getParent();
                    int room=scroll.getHeight()-scroll.getPaddingBottom();
                    int y=Math.min(card.getTop()-u.dp(4),card.getBottom()+u.dp(8)-room);
                    if(y<=scroll.getScrollY())return;
                    if(u.glass.reduced())scroll.scrollTo(0,y);
                    else scroll.smoothScrollTo(0,y);
                });
            }
        });
        return content;
    }
    void games(LinearLayout content){
        LinearLayout row=u.row();
        u.add(row,u.button("每日挑战",AQUA,TEAL,()->s.games.open(true)),0,48,1);u.gap(row,10);
        u.add(row,u.button("拼写闯关",SOFT[2],INK,()->s.games.open(false)),0,48,1);
        u.add(content,row,MATCH,WRAP);
    }
}
