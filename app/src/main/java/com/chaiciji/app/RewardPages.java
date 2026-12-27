package com.chaiciji.app;

import android.view.Gravity;
import android.widget.*;
import static com.chaiciji.app.Ui.*;

final class RewardPages {
    private RewardPages(){}
    static void open(Screens s){
        Ui u=s.u;Rewards r=s.a.state.rewards;
        LinearLayout body=u.col(),hero=s.panel(INK),title=u.row();
        u.add(title,u.icon(SPARK,SUN),24,24);u.gap(title,9);
        u.add(title,u.fitStart("已解锁 "+r.badges()+" / 12 枚勋章",11,21,WHITE,true),0,38,1);
        u.add(hero,title,MATCH,42);u.gap(hero,8);
        u.add(hero,u.track(r.badges(),12,SUN,0x3effffff),MATCH,7);u.gap(hero,14);
        u.add(hero,u.fitStart("累计闪卡 "+r.flash+" 张    ·    已升金卡 "+r.gold+" 张",10,15,MINT,true),MATCH,27);
        u.add(body,hero,MATCH,WRAP);u.gap(body,15);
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
                u.add(medal,new RewardArt.Medal(u,i,j,unlocked),56,56);u.gap(medal,4);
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
                "同一张卡在三个模式中连续两次自评「记住了」，即可解锁闪卡。此后再连续两次测对这张卡，升级为金卡。\n\n答错会重置升金进度。已解锁的卡面和勋章会保留，稀有度不变。累计闪卡包含已升为金卡的词卡。")),s::profile);
    }
}
