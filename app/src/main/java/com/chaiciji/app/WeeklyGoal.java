package com.chaiciji.app;

import java.time.LocalDate;

/** One device preference, with progress derived from the global check-in calendar. */
final class WeeklyGoal {
    private WeeklyGoal(){}
    static final String KEY="weeklyGoal";
    static final int DEFAULT=5;

    static long monday(long date){
        return date-LocalDate.ofEpochDay(date).getDayOfWeek().getValue()+1;
    }
    static int target(MainActivity a){
        int days=a.prefs.getInt(KEY,DEFAULT);
        return days>=0 && days<=7?days:DEFAULT;
    }
    static String label(MainActivity a){
        return label(a.state.learning.weeklyCount,target(a));
    }
    static String label(int count,int target){
        if(target==0)return "";
        return count>=target?"本周目标已达成 · 已打卡 "+count+" 天":
                "本周已打卡 "+count+" 天 · 目标 "+target+" 天";
    }
    static String feedback(Learning.Overview before,Learning.Overview after,int target,String unlocks){
        if(before.date!=after.date || before.achieved || !after.achieved)return unlocks;
        boolean reached=target>0 && before.weeklyCount<target && after.weeklyCount==target;
        String message=reached?"打卡成功！本周目标已达成":"今日目标已达成，打卡成功！";
        return unlocks.isEmpty()?message:message+"\n"+unlocks;
    }
}
