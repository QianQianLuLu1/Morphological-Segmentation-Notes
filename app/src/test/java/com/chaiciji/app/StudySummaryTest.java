package com.chaiciji.app;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import org.junit.Test;
import static com.chaiciji.app.Rules.*;
import static org.junit.Assert.*;

public class StudySummaryTest {
    @Test public void aNewThresholdIsReportedOnlyOnTheDayItWasCrossed(){
        Rewards r=new Rewards();
        for(int i=0;i<9;i++)r.collect(99,100,200);
        r.collect(100,100,200);
        for(int day=8;day<=10;day++)r.studyDay(day,10);
        r.observe(5,10,2,10,10);
        String names="收集达人 · 10 张\n坚持学习 · 3 天\n记忆大师 · 1 张\n金卡收藏家 · 1 张";
        assertEquals(names,r.earnedToday());
        assertEquals(names,r.earnedToday());
        assertEquals(4,r.badges());
        assertEquals(1,r.todayFlash);
        assertEquals(1,r.todayGold);

        Rewards later=new Rewards();
        for(int i=0;i<10;i++)later.collect(100,200,300);
        for(int day=8;day<=11;day++)later.studyDay(day,11);
        later.observe(5,10,2,10,11);
        assertEquals(4,later.badges());
        assertEquals("",later.earnedToday());
        assertEquals(0,later.todayFlash+later.todayGold);
    }

    @Test public void aGapOrFutureDateDoesNotGrantEarlyCredit(){
        Rewards r=new Rewards();
        for(int i=0;i<9;i++)r.collect(199,100,200);
        r.collect(200,100,200);
        for(int day:new int[]{6,7,9,10,11})r.studyDay(day,10);
        r.observe(8,11,2,11,10);
        assertEquals(3,r.longest);
        assertEquals(0,r.todayFlash+r.todayGold);
        assertEquals("",r.earnedToday());
    }

    @Test public void aPreviouslyEarnedStreakIsNotAnnouncedAgain(){
        Rewards r=new Rewards();
        for(int day:new int[]{1,2,3,8,9,10})r.studyDay(day,10);
        r.observe(2,9,2,10,10);
        assertEquals("金卡收藏家 · 1 张",r.earnedToday());
    }

    @Test public void nextReviewUsesAllModesAndIgnoresUngradedCards(){
        Store.State s=new Store.State(new Store.Catalog(List.of(),"demo"),new int[1],null);
        long due=LocalDate.of(2026,12,31).atTime(16,25).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
        s.modes.get(0).put(1,new Progress(1,0,0,0));
        assertEquals("暂无",Today.nextReview(s,0,due));
        s.modes.get(1).put(2,new Progress(2,1,0,due+60000).ordered(ReviewOrder.MANUAL));
        s.modes.get(2).put(3,new Progress(3,2,1,due));
        assertEquals("12-31 16:25",Today.nextReview(s,0,due-1));
        assertEquals("现在",Today.nextReview(s,0,due));
    }
}
