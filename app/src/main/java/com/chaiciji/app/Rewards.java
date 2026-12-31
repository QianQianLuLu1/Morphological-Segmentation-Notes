package com.chaiciji.app;

import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.*;

/** Permanent finishes are separate from the current recall streak and the mistake book. */
final class Rewards {
    static final String[] SERIES={"收集达人","坚持学习","记忆大师","金卡收藏家"};
    static final int[][] STEPS={{10,100,500},{3,7,30},{1,50,200},{1,10,100}};
    static final String[] FINISH={"原卡","闪卡","金卡"};
    private final BitSet foils=new BitSet(),golds=new BitSet(),oneRight=new BitSet();
    int flash,gold,todayFlash,todayGold,owned,longest;
    private int priorOwned,ownedThroughToday,priorFlash,priorGold;
    private int beforeToday,todayRun,run;
    private long lastStudyDay=Long.MIN_VALUE;
    int tier(int id){return golds.get(id)?2:foils.get(id)?1:0;}
    boolean halfway(int id){return oneRight.get(id);}
    int count(int series){
        switch(series){
            case 0:return owned;
            case 1:return longest;
            case 2:return flash;
            default:return gold;
        }
    }
    int badges(){
        int n=0;
        for(int i=0;i<STEPS.length;i++)for(int step:STEPS[i])if(count(i)>=step)n++;
        return n;
    }
    String earnedToday(){
        // Imported history may include dates later than the local date. Only
        // crossings on this date count, even though all unlocks are permanent.
        int[] before={priorOwned,beforeToday,priorFlash,priorGold};
        int[] after={ownedThroughToday,todayRun,priorFlash+todayFlash,priorGold+todayGold};
        List<String> names=new ArrayList<>();
        for(int i=0;i<STEPS.length;i++)for(int step:STEPS[i])
            if(before[i]<step && after[i]>=step)names.add(SERIES[i]+" · "+step+(i==1?" 天":" 张"));
        return String.join("\n",names);
    }
    static long midnight(long day){
        return LocalDate.ofEpochDay(day).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli();
    }
    void collect(long firstAt,long start,long end){
        owned++;
        if(firstAt<start)priorOwned++;
        if(firstAt<end)ownedThroughToday++;
    }
    // Called once per distinct study day in chronological order, per book.
    void studyDay(long day,long today){
        run=day==lastStudyDay+1?run+1:1;
        lastStudyDay=day;
        longest=Math.max(longest,run);
        if(day<today)beforeToday=longest;
        if(day==today)todayRun=run;
    }
    static void install(SQLiteDatabase db){
        db.execSQL("CREATE TABLE finishes(card INTEGER PRIMARY KEY REFERENCES word_stats(card),"+
                "flash_day INTEGER NOT NULL,hits INTEGER NOT NULL CHECK(hits BETWEEN 0 AND 2),gold_day INTEGER,"+
                "CHECK((hits=2)=(gold_day IS NOT NULL)))");
        backfill(db);
    }
    static void flash(SQLiteDatabase db,int card,long day){
        db.execSQL("INSERT OR IGNORE INTO finishes(card,flash_day,hits) VALUES(?,?,0)",new Object[]{card,day});
    }
    static void answer(SQLiteDatabase db,int card,boolean right,long day){
        if(right)db.execSQL("UPDATE finishes SET hits=hits+1,gold_day=CASE WHEN hits=1 THEN ? END WHERE card=? AND hits<2",
                new Object[]{day,card});
        else db.execSQL("UPDATE finishes SET hits=0 WHERE card=? AND hits=1",new Object[]{card});
    }
    /** v3 has independent append-only rating and answer histories. Recover the first
     * qualifying pair in review order, even if the learner has forgotten the word since. */
    static void backfill(SQLiteDatabase db){
        Set<Integer> previous=new HashSet<>();
        Map<Integer,Long> unlockedAt=new HashMap<>();
        try(Cursor c=db.rawQuery("SELECT r.card,r.grade,r.at,i.day FROM reviews r JOIN review_info i ON i.review=r.id ORDER BY r.id",null)){
            while(c.moveToNext()){
                int id=c.getInt(0);
                if(unlockedAt.containsKey(id))continue;
                if(c.getInt(1)!=2)previous.remove(id);
                else if(!previous.add(id)){
                    flash(db,id,c.getLong(3));
                    unlockedAt.put(id,c.getLong(2));
                }
            }
        }
        if(unlockedAt.isEmpty())return;
        try(Cursor c=db.rawQuery("SELECT card,correct,at,day FROM answers ORDER BY rowid",null)){
            while(c.moveToNext()){
                int id=c.getInt(0);
                if(c.getLong(2)>unlockedAt.getOrDefault(id,Long.MAX_VALUE))
                    answer(db,id,c.getInt(1)==1,c.getLong(3));
            }
        }
    }
    void observe(int card,long flashDay,int hits,long goldDay,long today){
        foils.set(card);flash++;
        if(flashDay<today)priorFlash++;
        else if(flashDay==today)todayFlash++;
        if(hits==1)oneRight.set(card);
        if(hits==2){
            golds.set(card);gold++;
            if(goldDay<today)priorGold++;
            else if(goldDay==today)todayGold++;
        }
    }
    static Rewards read(SQLiteDatabase db,long today){
        Rewards r=new Rewards();
        try(Cursor c=db.rawQuery("SELECT COUNT(*),SUM(first_at<?),SUM(first_at<?) FROM collection",
                new String[]{""+midnight(today),""+midnight(today+1)})){
            if(c.moveToFirst()){r.owned=c.getInt(0);r.priorOwned=c.getInt(1);r.ownedThroughToday=c.getInt(2);}
        }
        try(Cursor c=db.rawQuery("SELECT DISTINCT day FROM review_info ORDER BY day",null)){
            while(c.moveToNext())r.studyDay(c.getLong(0),today);
        }
        try(Cursor c=db.rawQuery("SELECT card,flash_day,hits,gold_day FROM finishes",null)){
            while(c.moveToNext())r.observe(c.getInt(0),c.getLong(1),c.getInt(2),c.getLong(3),today);
        }
        return r;
    }
}
