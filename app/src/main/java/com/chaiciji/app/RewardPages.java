package com.chaiciji.app;

import android.view.Gravity;
import android.widget.*;
import static com.chaiciji.app.Ui.*;

final class RewardPages {
    private RewardPages(){}
    static void open(Screens s){
        Ui u=s.u;Rewards r=s.a.collection().rewards;
        LinearLayout body=u.col(),hero=s.panel(INK),title=u.row();
        u.add(title,u.icon(SPARK,SUN),24,24);u.gap(title,9);
        u.add(title,u.fitStart("已解锁 "+r.badges()+" / 12 枚勋章",11,21,WHITE,true),0,38,1);
        u.add(hero,u.txt(s.a.bookName()+"词书",14,MINT,true),MATCH,WRAP);
        u.add(hero,title,MATCH,42);u.gap(hero,8);
        u.add(hero,u.track("medals/"+s.a.scope(),r.badges(),12,SUN,0x3effffff),MATCH,7);u.gap(hero,14);
        u.add(hero,u.fitStart("累计闪卡 "+r.flash+" 张    ·    已升金卡 "+r.gold+" 张",10,15,MINT,true),MATCH,27);
        u.add(body,hero,MATCH,WRAP);u.gap(body,15);
        families(s,body);
        customize(s,body);
        String[] captions={"累计收集不同词卡","最长连续学习","累计解锁闪卡","累计升级金卡"};
        for(int i=0;i<4;i++){
            LinearLayout box=s.panel(WHITE),row=u.row(),medals=u.row();u.pad(box,14,12);
            String unit=i==1?" 天":" 张";
            u.add(row,u.fitStart(Rewards.SERIES[i],10,16,INK,true),0,26,1);
            u.add(row,u.fit(captions[i]+" "+r.count(i)+unit,8,12,TEAL,true),0,26,1.55f);
            u.add(box,row,MATCH,29);u.gap(box,9);
            for(int j=0;j<3;j++){
                int required=Rewards.STEPS[i][j],value=r.count(i);
                boolean unlocked=value>=required;
                LinearLayout medal=u.col();medal.setGravity(Gravity.CENTER);
                int tint=u.colors.night?(unlocked?new int[]{BLUSH,SOFT[1],SOFT[3]}[j]:WASH):
                        unlocked?new int[]{0xffffecda,0xffe5f3ff,0xfffff1be}[j]:0xfff1f5f2;
                medal.setBackground(u.shape(tint,15));
                u.pad(medal,6,9);
                RewardArt.Medal art=u.add(medal,new RewardArt.Medal(u,i,j,unlocked),56,56);
                int index=s.a.scope()*12+i*3+j;
                if(unlocked && !s.shownMedals.get(index)){
                    s.shownMedals.set(index);
                    if(u.currentPage!=null)Motion.mark(u,art,96+MotionSpec.stagger(i+j));
                }
                u.gap(medal,4);
                u.add(medal,u.fit(required+unit,9,14,INK,true),MATCH,22);
                u.add(medal,u.fit(unlocked?"已解锁":value+" / "+required,8,12,unlocked?TEAL:SUB,false),MATCH,20);
                medal.setContentDescription(Rewards.SERIES[i]+"，"+required+unit+(unlocked?"，已解锁":"，当前 "+value+unit));
                medal.setImportantForAccessibility(android.view.View.IMPORTANT_FOR_ACCESSIBILITY_YES);
                if(j!=0)u.gap(medals,8);
                u.add(medals,medal,0,WRAP,1);
            }
            u.add(box,medals,MATCH,WRAP);u.add(body,box,MATCH,WRAP);u.gap(body,12);
        }
        u.add(body,u.txt("收集按不同卡号累计。每天至少完成一次新词或复习自评，才计入连续学习。",14,SUB,false),MATCH,WRAP);
        s.subpage("medals","成就中心",body,u.tool(INFO,"卡面升级规则",()->s.notice("卡面升级规则",
                "在本书中，同一张卡连续两次自评「记住了」，即可解锁闪卡。此后再连续两次测对这张卡，升级为金卡。\n\n答错会重置升金进度。已解锁的卡面和勋章会保留，稀有度不变。累计闪卡包含已升为金卡的词卡。")),s::profile);
    }
    private static void families(Screens s,LinearLayout body){
        Ui u=s.u;Album book=s.a.collection();
        java.util.List<RootFamilies.Group> groups=RootFamilies.groups(book.cards,book.rewards,RootFamilies.ROOT,"",true);
        if(groups.isEmpty())return;
        long lit=groups.stream().filter(RootFamilies.Group::lit).count();
        LinearLayout box=s.panel(WHITE);
        u.pad(box,14,8);
        s.entry(box,BOOK,"词根家族","已点亮 "+lit+" / "+groups.size(),s.topics::families);
        u.add(box,u.txt("同一词根下，集齐 3 个不同拼写的金卡词，即可点亮家族。",13,SUB,false),MATCH,WRAP);
        u.gap(box,6);u.add(body,box,MATCH,WRAP);u.gap(body,14);
    }
    private static void customize(Screens s,LinearLayout body){
        Ui u=s.u;Album a=s.a.collection();
        LinearLayout box=s.panel(WHITE);
        u.pad(box,14,13);
        TextView title=u.add(box,u.fitStart("主题卡面  ·  "+Games.THEMES[a.theme],12,18,INK,true),MATCH,32);
        u.add(box,u.txt("已获 "+a.stars+" 颗星，连续达标 "+a.goalRun+" 天，最长 "+a.bestGoal+" 天。",14,SUB,false),MATCH,WRAP);
        u.gap(box,10);
        LinearLayout classic=u.col();
        java.util.List<Runnable> refresh=new java.util.ArrayList<>();
        java.util.function.IntConsumer choose=theme->{
            if(s.a.busy || theme==s.a.collection().theme)return;
            s.a.update(db->Games.select(db,a.book,theme),session->{
                if(!u.onPage(box))return;
                Motion.text(u,title,"主题卡面  ·  "+Games.THEMES[theme]);
                for(Runnable update:refresh)update.run();
                Motion.followBelow(u,box);
                Reflow.visible(u,classic,theme!=0);
                s.a.toast("已换上"+Games.THEMES[theme]+"卡面");
            });
        };
        for(int start:new int[]{1,4}){
            LinearLayout row=u.row();
            for(int k=start;k<start+3;k++){
                int theme=k;
                int need=Games.THRESHOLDS[theme];
                boolean earned=(theme<4?a.stars:a.bestGoal)>=need;
                String requirement=theme<4?need+" 颗星":"连续达标 "+need+" 天";
                LinearLayout panel=u.col();u.pad(panel,5,6);
                panel.setBackground(u.shape(WASH,16,LINE,1));
                u.add(panel,ThemeArt.sample(u,theme),MATCH,54);u.gap(panel,5);
                u.add(panel,u.fit(Games.THEMES[k],10,15,INK,true),MATCH,25);
                TextView status=u.add(panel,u.fit("",8,12,earned?TEAL:SUB,false),MATCH,21);
                u.click(panel,16,()->{
                    if(!earned){s.a.toast("本书"+(theme<4?"累计获得 ":"")+requirement+" 后解锁");return;}
                    choose.accept(theme);
                });
                refresh.add(()->{
                    boolean active=s.a.collection().theme==theme;
                    String label=active?"使用中":earned?"点击使用":requirement;
                    Motion.text(u,status,label);
                    Motion.outline(u,panel,active,TEAL);
                    panel.setContentDescription(Games.THEMES[theme]+"，"+label);
                });
                if(k>start)u.gap(row,7);
                u.add(row,panel,0,WRAP,1);
            }
            u.add(box,row,MATCH,WRAP);u.gap(box,9);
        }
        for(Runnable update:refresh)update.run();
        u.add(classic,u.button("换回经典卡面",AQUA,TEAL,()->choose.accept(0)),MATCH,44);u.gap(classic,9);
        u.add(box,classic,MATCH,WRAP);Reflow.visible(u,classic,a.theme!=0);
        u.add(box,u.txt("挑战和闯关可得星星。本书达标天数独立计算。解锁后可随时切换，闪卡和金卡保留光效。",13,SUB,false),MATCH,WRAP);
        u.add(body,box,MATCH,WRAP);u.gap(body,14);
    }
}
