package com.chaiciji.app;

import java.time.LocalDate;
import org.junit.Test;
import static org.junit.Assert.*;

public class WeeklyGoalTest {
    @Test public void weeksStartOnMondayEvenAcrossYears(){
        long monday=LocalDate.of(2026,12,28).toEpochDay();
        assertEquals(monday-7,WeeklyGoal.monday(monday-1));
        for(int offset=0;offset<7;offset++)assertEquals(monday,WeeklyGoal.monday(monday+offset));
        assertEquals(monday+7,WeeklyGoal.monday(monday+7));
    }

    @Test public void changingTheTargetKeepsTheActualNumberOfDays(){
        assertEquals("本周已打卡 3 天 · 目标 5 天",WeeklyGoal.label(3,WeeklyGoal.DEFAULT));
        assertEquals("本周目标已达成 · 已打卡 3 天",WeeklyGoal.label(3,3));
        assertEquals("本周目标已达成 · 已打卡 3 天",WeeklyGoal.label(3,1));
        assertEquals("",WeeklyGoal.label(3,0));
        assertEquals("本周已打卡 3 天 · 目标 7 天",WeeklyGoal.label(3,7));
    }

    @Test public void onlyFirstCheckInAtTheTargetCombinesBothRewards(){
        Learning.Overview before=new Learning.Overview(),after=new Learning.Overview();
        before.date=after.date=100;
        before.weeklyCount=4;after.weeklyCount=5;after.achieved=true;
        String unlocks="解锁闪卡  ·  获得 1 枚勋章";
        assertEquals("打卡成功！本周目标已达成\n"+unlocks,WeeklyGoal.feedback(before,after,5,unlocks));
        for(int target:new int[]{0,4,6})
            assertEquals("今日目标已达成，打卡成功！",WeeklyGoal.feedback(before,after,target,""));
        assertEquals(unlocks,WeeklyGoal.feedback(after,after,5,unlocks));
        assertEquals("",WeeklyGoal.feedback(before,before,5,""));
        before.date--;
        assertEquals("",WeeklyGoal.feedback(before,after,5,""));
    }
}
