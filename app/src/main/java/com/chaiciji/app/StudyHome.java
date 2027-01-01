package com.chaiciji.app;

import android.os.Bundle;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import androidx.core.view.OneShotPreDrawListener;
import java.util.HashSet;
import java.util.Set;
import static com.chaiciji.app.Ui.*;
import static com.chaiciji.app.Rules.*;

/** Shared presentation of the current book's tasks. The scheduler owns all counts. */
final class StudyHome {
    private final Screens s;
    private final MainActivity a;
    private final Ui u;
    private final Bundle expanded=new Bundle();
    private TextView instruction,estimate,primary,pack;
    private TextView feedbackCounts,feedbackStatus;
    private Books.Volume feedbackBook;
    private int reserved;

    StudyHome(Screens screens){s=screens;a=s.a;u=s.u;}
    void save(Bundle out){out.putBundle("studySections",new Bundle(expanded));}
    void restore(Bundle in){
        Bundle sections=in.getBundle("studySections");
        if(sections!=null)expanded.putAll(sections);
    }
    void leaving(){
        if(primary!=null && primary.isAttachedToWindow()){
            instruction=estimate=primary=pack=null;
            feedbackCounts=feedbackStatus=null;feedbackBook=null;
        }
    }

    void weekly(LinearLayout hero){
        String label=WeeklyGoal.label(a);
        if(label.isEmpty())return;
        u.gap(hero,4);
        u.add(hero,u.txt(label,13,0xffc8e6dd,false),MATCH,WRAP);
    }

    void earnings(LinearLayout body,int book){
        Album album=a.state.album(book);
        Rewards rewards=album.rewards;
        LinearLayout earned=s.panel(u.colors.night?SOFT[3]:0xffffefc6),head=u.row();
        u.add(head,u.fitStart("今日收获",12,17,INK,true),0,MATCH,1);
        String status=book==0?"":album.goalToday?" · 本书达标":a.state.learning.achieved?" · 其他词书已打卡":"";
        TextView name=u.fit(WordIndex.NAMES[book]+status,10,14,DARK[3],false);
        name.setGravity(android.view.Gravity.END|android.view.Gravity.CENTER_VERTICAL);
        u.add(head,name,0,MATCH,1.7f);u.add(earned,head,MATCH,28);u.gap(earned,8);
        u.add(earned,u.txt("新闪卡 "+rewards.todayFlash+" 张     新金卡 "+rewards.todayGold+" 张",15,INK,true),MATCH,WRAP);
        String names=rewards.earnedToday();
        u.gap(earned,7);u.add(earned,u.txt(names.isEmpty()?"累计解锁 "+rewards.badges()+" 枚勋章":names,14,DARK[3],false),MATCH,WRAP);
        u.gap(earned,7);
        u.add(earned,u.txt("下次复习  "+Today.nextReview(a.state,book,System.currentTimeMillis()),14,INK,false),MATCH,WRAP);
        u.add(body,earned,MATCH,WRAP);u.gap(body,18);
        if(("today".equals(s.route) || "quizFeedback".equals(s.route)) &&
                (!names.isEmpty() || rewards.todayGold+rewards.todayFlash>0))
            Motion.enter(u,earned,0,9,Motion.PAGE,104);
    }

    static boolean offerQuickQuiz(Books.Volume book,long now){
        return !book.custom() && book.date==Learning.day(now) && book.done(now);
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
        weekly(hero);
        if(plan!=null){
            String exam=plan.exam==o.date?"今天考试":"距考试 "+(plan.exam-o.date)+" 天";
            String status=reviewing?"复习期":cet?"剩余 "+o.remaining+" 词":"留 "+plan.reserve+" 天复习";
            u.add(hero,u.fitStart((cet?ExamPlan.POOLS[o.pool()]+" · ":"")+exam+" · "+status,10,14,SUN,true),MATCH,26);
        }
        u.gap(hero,compact?7:10);
        // Keep a large-font task description within two lines on short screens.
        if(compact && a.getResources().getConfiguration().fontScale>=1.35f){
            instruction=u.add(hero,u.fitStart("",12,18,WHITE,true),MATCH,56);
            instruction.setMaxLines(2);
        }else instruction=u.add(hero,u.txt("",18,WHITE,true),MATCH,WRAP);
        instruction.setBreakStrategy(android.graphics.text.LineBreaker.BREAK_STRATEGY_BALANCED);
        u.gap(hero,compact?8:11);
        if(required>0)u.add(hero,u.track("daily/"+(cet?0:book.id)+"/"+o.date,fresh,required,MINT,0x44ffffff),MATCH,7);
        String label=empty?"还没有单词":reviewing?"暂停自动学新词":required==0?"新词已学完":"新词 "+fresh+" / "+required;
        LinearLayout numbers=u.col();
        numbers.setGravity(android.view.Gravity.CENTER_VERTICAL);
        u.add(numbers,u.fitStart(label,10,14,WHITE,false),MATCH,22);
        estimate=u.add(numbers,u.fitStart("",10,13,0xffc8e6dd,false),MATCH,21);
        u.add(progress,numbers,0,MATCH,1);
        u.add(progress,u.fit(cet?"每日目标":"词书计划",10,14,MINT,true),76,MATCH);
        u.add(progress,u.icon(RIGHT,MINT),15,15);
        u.click(progress,10,()->{if(cet)s.studyPages.goals(null);else s.books.showPlan();});
        u.add(hero,progress,MATCH,compact?50:54);
        primary=u.button("",MINT,INK,()->{
            if(a.busy)return;
            if(onlyPackLeft(book,System.currentTimeMillis()))a.resumeCard();
            else start.run();
        });
        u.add(buttons,primary,0,compact?50:54,2);
        pack=null;
        if(cet || !book.custom()){
            pack=u.button(open==null?"自己拆包":"继续拆卡",0xff3a5a52,WHITE,this::manualPack);
            u.add(buttons,pack,0,48,1);
            ((LinearLayout.LayoutParams)pack.getLayoutParams()).setMarginStart(u.dp(10));
        }
        u.add(hero,buttons,MATCH,WRAP);
        u.add(body,hero,MATCH,WRAP);u.gap(body,compact?11:15);
        refresh(book,System.currentTimeMillis());
    }

    /** A compact, plain-language summary that keeps the daily task as the main action. */
    void feedback(LinearLayout body,Books.Volume book,boolean compact,Runnable report){
        feedbackBook=book;
        LinearLayout card=s.panel(WHITE),head=u.row();
        u.add(head,u.icon(GRAPH,TEAL),21,21);u.gap(head,9);
        u.add(head,u.fitStart("学习反馈",12,16,INK,true),0,MATCH,1);
        TextView hint=u.fit("掌握、测试和复习",10,13,SUB,false);
        hint.setGravity(android.view.Gravity.END|android.view.Gravity.CENTER_VERTICAL);
        u.add(head,hint,0,MATCH,1.15f);u.add(card,head,MATCH,30);u.gap(card,9);
        LinearLayout metrics=u.row();
        feedbackCounts=u.add(metrics,u.fitStart("",10,16,INK,true),MATCH,26);
        u.add(card,metrics,MATCH,26);u.gap(card,4);
        feedbackStatus=u.add(card,u.txt("",13,SUB,false),MATCH,WRAP);
        u.gap(card,10);
        u.add(card,u.button("查看学习统计",AQUA,TEAL,report),MATCH,44);
        u.add(body,card,MATCH,WRAP);u.gap(body,11);
        refreshFeedback(System.currentTimeMillis());
    }

    private int masteredCount(int book){
        if(book!=0)return feedbackBook==null?0:feedbackBook.mastered;
        Set<Integer> cards=new HashSet<>();
        for(java.util.Map<Integer,Progress> queue:a.state.modes)
            for(Progress p:queue.values())if(p.streak>=2)cards.add(p.id);
        return cards.size();
    }

    private void refreshFeedback(long now){
        if(feedbackCounts==null)return;
        int book=feedbackBook==null?0:feedbackBook.id;
        int fresh=book==0?a.state.learning.fresh:feedbackBook.fresh;
        int reviewed=book==0?a.state.learning.repeated:feedbackBook.repeated;
        int due=book==0?a.state.dueAll(now):feedbackBook.due(now);
        int mastered=masteredCount(book);
        Mastery.Summary measured=a.state.mastery.summary(book,-1,mastered);
        int weak=a.state.weak.list(book,-1).size();
        Motion.text(u,feedbackCounts,"新词 "+fresh+"  ·  复习 "+reviewed+"  ·  待复习 "+due);
        String tested=measured.tested()==0?"暂无实测":"实测确认 "+measured.right+" 词 / "+measured.tested();
        Motion.text(u,feedbackStatus,"已掌握 "+mastered+" 词  ·  "+tested+"  ·  薄弱词 "+weak+
                "\n下次复习  "+Today.nextReview(a.state,book,now));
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
        for(int id=open.hidden().nextSetBit(1);id>=0;id=open.hidden().nextSetBit(id+1)){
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
        boolean empty=book!=null && book.words.isEmpty();
        String text,action="开始今日学习";
        if(empty){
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
            action=book==null?"回顾今日学习":offerQuickQuiz(book,now)?"测测今天学的词":"查看学习进度";
        }
        Motion.text(u,instruction,text);
        int minutes=empty || blocked?0:a.state.timing.pace(book==null?0:book.id).minutes(need,due);
        estimate.setVisibility(minutes==0?View.GONE:View.VISIBLE);
        Motion.text(u,estimate,minutes==0?"":"预计还需 "+minutes+" 分钟");
        Motion.text(u,primary,action);
        if(pack!=null)pack.setVisibility(blocked?View.GONE:View.VISIBLE);
        refreshFeedback(now);
    }

    void shortcuts(LinearLayout body,boolean compact,Books.Volume book,Runnable test,Runnable mistakes,Runnable report){
        int id=book==null?0:book.id;
        var picks=PriorityDrill.select(a.state,id);
        int count=picks.size();
        android.content.res.Configuration bounds=a.getResources().getConfiguration();
        boolean stacked=count>0 && (bounds.screenWidthDp<360 || bounds.screenWidthDp<520 && bounds.fontScale>1.3f);
        LinearLayout card=u.col(),head=stacked?u.col():u.row(),toggle=u.row(),categories=u.col();
        if(count>0){
            LinearLayout start=u.col(),label=u.row();
            u.glass.control(start,16,AQUA);u.pad(start,12,8);
            u.add(label,u.icon(REPLAY,TEAL),19,19);u.gap(label,6);
            u.add(label,u.fitStart("优先练这 "+count+" 个",11,16,INK,true),0,MATCH,1);
            TextView method=u.fit("看义拼写 · 不计分",10,12,TEAL,false);
            if(stacked)u.add(label,method,0,MATCH,1);
            u.add(start,label,MATCH,24);u.gap(start,3);
            TextView reason=u.txt(PriorityDrill.summary(picks),13,TEAL,false);
            reason.setBreakStrategy(android.graphics.text.LineBreaker.BREAK_STRATEGY_BALANCED);
            u.add(start,reason,MATCH,WRAP);
            if(!stacked){
                method.setGravity(android.view.Gravity.START|android.view.Gravity.CENTER_VERTICAL);
                u.add(start,method,MATCH,21);
            }
            u.click(start,16,()->s.drills.priority(id));
            u.add(head,start,stacked?MATCH:0,WRAP,stacked?0:2.25f);u.gap(head,8);
        }
        u.glass.control(toggle,16,WHITE);u.pad(toggle,9,0);
        if(count==0 || stacked){u.add(toggle,u.icon(REPLAY,TEAL),20,20);u.gap(toggle,8);}
        u.add(toggle,u.fit("复习巩固",11,15,INK,true),0,MATCH,1);
        if(count==0 || stacked)u.add(toggle,u.fit("薄弱词、错词与建议巩固",10,13,SUB,false),0,MATCH,2);
        View arrow=u.icon(DOWN,TEAL);
        u.gap(toggle,4);u.add(toggle,arrow,18,18);
        u.add(head,toggle,stacked?MATCH:0,stacked?48:MATCH,stacked?0:1);
        u.add(card,head,MATCH,count>0?WRAP:compact?54:60);
        LinearLayout lists=u.row(),tools=u.row();
        tile(lists,REPLAY,"薄弱词",AQUA,a.state.weak.list(id,-1).size(),()->s.weak.open(id,-1));
        tile(lists,MISTAKES,book==null?"错词本":"本书错词",BLUSH,
                book==null?a.state.learning.mistakes:book.mistakes.size(),mistakes);
        tile(lists,TARGET,"建议巩固",SOFT[3],a.state.mastery.missedCount(id),()->s.drills.openMissed(id));
        u.gap(categories,8);u.add(categories,lists,MATCH,compact?66:76);
        u.add(card,categories,MATCH,WRAP);
        u.add(body,card,MATCH,WRAP);u.gap(body,8);
        fold("categories/"+id,card,toggle,categories,arrow,null);
        tool(tools,QUIZ,book==null?"单词测试":"词书测试",test);
        u.gap(tools,8);
        tool(tools,GRAPH,book==null?"学习统计":"本书统计",report);
        // A book dashboard has fewer sections and its plan/statistics actions
        // are part of the normal study workflow. Keep that pair open by
        // default while the combined CET dashboard stays compact.
        if(book!=null && !expanded.containsKey("reports/"+id))expanded.putBoolean("reports/"+id,true);
        LinearLayout reports=section(body,"reports/"+id,"测试与统计",GRAPH,
                ()->book==null?"单词测试 · 学习统计":"词书测试 · 本书统计");
        u.add(reports,tools,MATCH,compact?48:52);
    }
    private void tool(LinearLayout tools,int type,String text,Runnable tap){
        LinearLayout action=u.row();
        action.setGravity(android.view.Gravity.CENTER);
        u.glass.control(action,16,WHITE);
        u.pad(action,6,0);
        u.add(action,u.icon(type,TEAL),20,20);u.gap(action,7);
        u.add(action,u.fit(text,10,15,INK,true),WRAP,28);
        u.click(action,16,tap);u.add(tools,action,0,MATCH,1);
    }
    private void tile(LinearLayout tools,int type,String text,int bg,int count,Runnable tap){
        if(tools.getChildCount()>0)u.gap(tools,8);
        LinearLayout tile=u.col();tile.setGravity(android.view.Gravity.CENTER);
        u.glass.control(tile,18,bg);
        u.pad(tile,4,0);
        LinearLayout icon=u.row();icon.setGravity(android.view.Gravity.CENTER);
        u.add(icon,u.icon(type,INK),20,20);u.gap(icon,5);
        u.add(icon,u.fit(""+count,10,18,INK,true),WRAP,25);
        u.add(tile,icon,MATCH,25);u.gap(tile,4);
        u.add(tile,u.fit(text,10,15,INK,true),MATCH,25);
        tile.setContentDescription(text+"，"+count+" 词");
        u.click(tile,18,tap);u.add(tools,tile,0,MATCH,1);
    }
    void topics(LinearLayout body){
        LinearLayout parent=section(body,"topics/"+a.book,"专项练习",BOOK,()->"拆词 · 词根 · 阅读");
        parts(parent);
        s.line(parent);
        android.content.res.Configuration c=a.getResources().getConfiguration();
        String detail=c.fontScale>=1.35f && c.screenWidthDp<480?"":"家族收集";
        s.entry(parent,BOOK,"词根词缀专题",detail,s.topics::open);
        s.line(parent);
        s.entry(parent,BOOK,"语境阅读",detail.isEmpty()?"":"对话与短文",s.scenes::open);
    }
    LinearLayout modes(LinearLayout body){
        return section(body,"modes","学习模式",STACK,()->"当前 · "+MODES[a.mode]);
    }
    LinearLayout more(LinearLayout body){
        return section(body,"practice/"+a.book,"挑战与练习",SPARK,()->"每日挑战 · 拼写闯关");
    }
    /** Expansion is local to a book and survives re-creation, but not a fresh launch. */
    private LinearLayout section(LinearLayout body,String key,String title,int icon,java.util.function.Supplier<String> detail){
        LinearLayout card=s.panel(WHITE),header=u.row(),content=u.col();
        u.pad(card,13,2);
        u.add(header,u.icon(icon,TEAL),21,21);u.gap(header,10);
        u.add(header,u.fitStart(title,12,16,INK,true),0,MATCH,1);
        TextView summary=u.fit(detail.get(),10,13,SUB,false);
        summary.setGravity(android.view.Gravity.END|android.view.Gravity.CENTER_VERTICAL);
        u.add(header,summary,0,MATCH,1.1f);u.gap(header,3);
        View arrow=u.icon(DOWN,TEAL);
        u.add(header,arrow,18,18);
        u.add(card,header,MATCH,55);
        content.setPadding(0,u.dp(5),0,u.dp(12));
        u.add(card,content,MATCH,WRAP);
        u.add(body,card,MATCH,WRAP);u.gap(body,11);
        fold(key,card,header,content,arrow,open->Motion.text(u,summary,open?"收起":detail.get()));
        return content;
    }
    private void fold(String key,LinearLayout card,LinearLayout header,LinearLayout content,View arrow,
                      java.util.function.Consumer<Boolean> label){
        Runnable display=()->{
            boolean open=expanded.getBoolean(key);
            content.setVisibility(open?View.VISIBLE:View.GONE);
            header.setStateDescription(open?"已展开":"已收起");
            Motion.rotate(u,arrow,open);
            if(label!=null)label.accept(open);
        };
        display.run();
        u.click(header,14,()->{
            boolean open=!expanded.getBoolean(key);
            expanded.putBoolean(key,open);
            Reflow.change(u,card,!open,display);
            u.haptics.fire(HapticPolicy.Cue.SELECT);
            if(open){
                OneShotPreDrawListener.add(card,()->{
                    if(!content.isShown() || !(card.getParent() instanceof View body)
                            || !(body.getParent() instanceof ScrollView scroll))return;
                    // Measure after expansion. The floating tab bar occupies the
                    // scroll view's bottom padding, even with clipToPadding off.
                    int room=scroll.getHeight()-scroll.getPaddingBottom();
                    int y=Math.min(card.getTop()-u.dp(4),card.getBottom()+u.dp(8)-room);
                    if(y<=scroll.getScrollY())return;
                    if(u.glass.reduced())scroll.scrollTo(0,y);
                    else scroll.smoothScrollTo(0,y);
                });
            }
        });
    }
    void games(LinearLayout content){
        LinearLayout row=u.row();
        u.add(row,u.button("每日挑战",AQUA,TEAL,()->s.games.open(true)),0,48,1);u.gap(row,10);
        u.add(row,u.button("拼写闯关",SOFT[2],INK,()->s.games.open(false)),0,48,1);
        u.add(content,row,MATCH,WRAP);
    }
    void parts(LinearLayout parent){
        android.content.res.Configuration c=a.getResources().getConfiguration();
        String detail=c.fontScale>=1.35f && c.screenWidthDp<480?"":"看释义，拼词块";
        s.entry(parent,STACK,"拆词练习",detail,s.drills::parts);
    }
}
