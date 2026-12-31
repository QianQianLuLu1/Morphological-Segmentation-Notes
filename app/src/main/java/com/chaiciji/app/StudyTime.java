package com.chaiciji.app;

import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import java.util.*;

/** Device-local timings. Only a committed rating may contribute a sample. */
final class StudyTime {
    private StudyTime(){}
    static final int MIN_SAMPLES=5,MAX_MINUTES=1440;
    private static final int PER_KIND=256,TOTAL=4096;
    private static final Pace DEFAULT=new Pace(30_000,10_000,0,0);

    static boolean valid(long elapsed){return elapsed>=2_000 && elapsed<=120_000;}

    /** A paused or restored word cannot resume the old sample. */
    static final class Stopwatch {
        private long start=-1;
        void begin(long now){start=now;}
        void cancel(){start=-1;}
        long finish(long now){
            long elapsed=start<0?0:now-start;
            cancel();
            return valid(elapsed)?elapsed:0;
        }
    }

    record Pace(int newMs,int reviewMs,int newCount,int reviewCount) {
        int minutes(int fresh,int due){
            long ms=(long)newMs*Math.max(0,fresh)+(long)reviewMs*Math.max(0,due);
            return (int)Math.min(Integer.MAX_VALUE,(ms+59_999)/60_000);
        }
    }
    static int minutes(int newWords,int dueReviews){return DEFAULT.minutes(newWords,dueReviews);}
    private static int median(List<Integer> samples,int fallback){
        if(samples.size()<MIN_SAMPLES)return fallback;
        Collections.sort(samples);
        int n=samples.size();
        return (samples.get((n-1)/2)+samples.get(n/2))/2;
    }
    static final class History {
        private static final class Samples {
            final List<Integer> learn=new ArrayList<>(),review=new ArrayList<>();
            Pace pace;
        }
        private final Map<Integer,Samples> books=new HashMap<>();
        void add(int book,boolean fresh,long ms){
            if(!valid(ms))return;
            Samples set=books.computeIfAbsent(book,k->new Samples());
            (fresh?set.learn:set.review).add((int)ms);
            set.pace=null;
        }
        Pace pace(int book){
            Samples set=books.get(book);
            if(set==null)return DEFAULT;
            if(set.pace==null)set.pace=new Pace(median(set.learn,DEFAULT.newMs),median(set.review,DEFAULT.reviewMs),
                    set.learn.size(),set.review.size());
            return set.pace;
        }
    }
    record Suggestion(int extra,int target,int reservePercent) {}

    /** Reserve a share of the time left after reviews, then round down to complete words. */
    static Suggestion suggest(Pace pace,int minutes,int reviews,int fresh,int remaining,int weak,int recent){
        if(minutes<1 || minutes>MAX_MINUTES)throw new IllegalArgumentException("可用分钟数超出范围");
        long free=Math.max(0,minutes*60_000L-(long)Math.max(0,reviews)*pace.reviewMs);
        int percent=recent<=0?0:(int)Math.min(25,Math.round(Math.max(0,weak)*100.0/recent));
        int capacity=(int)(free*(100-percent)/(100L*pace.newMs));
        int already=Math.max(0,fresh);
        int extra=Math.max(0,Math.min(capacity,Math.min(remaining,Learning.MAX-already)));
        return new Suggestion(extra,Math.min(Learning.MAX,already+extra),percent);
    }

    static void install(SQLiteDatabase db){
        db.execSQL("CREATE TABLE study_samples(seq INTEGER PRIMARY KEY,book INTEGER NOT NULL CHECK(book>=0),"+
                "fresh INTEGER NOT NULL CHECK(fresh IN (0,1)),day INTEGER NOT NULL,"+
                "ms INTEGER NOT NULL CHECK(ms BETWEEN 2000 AND 120000))");
        db.execSQL("CREATE INDEX sample_book ON study_samples(book,fresh,seq)");
    }
    static void record(SQLiteDatabase db,int book,boolean fresh,long day,long elapsed){
        if(!valid(elapsed))return;
        int type=fresh?1:0;
        db.execSQL("INSERT INTO study_samples(book,fresh,day,ms) VALUES(?,?,?,?)",new Object[]{book,type,day,elapsed});
        db.execSQL("DELETE FROM study_samples WHERE day<? OR seq<=(SELECT seq FROM study_samples "+
                "ORDER BY seq DESC LIMIT 1 OFFSET "+TOTAL+")",new Object[]{day-6});
        db.execSQL("DELETE FROM study_samples WHERE book=? AND fresh=? AND seq<=(SELECT seq FROM study_samples "+
                "WHERE book=? AND fresh=? ORDER BY seq DESC LIMIT 1 OFFSET "+PER_KIND+")",new Object[]{book,type,book,type});
    }
    static History read(SQLiteDatabase db,long day){
        History history=new History();
        try(Cursor c=db.rawQuery("SELECT book,fresh,ms FROM study_samples WHERE day BETWEEN ? AND ?",
                new String[]{""+(day-6),""+day})){
            while(c.moveToNext())history.add(c.getInt(0),c.getInt(1)==1,c.getLong(2));
        }
        return history;
    }
    static void cleanup(SQLiteDatabase db){
        db.execSQL("DELETE FROM study_samples WHERE book>=5 AND NOT EXISTS (SELECT 1 FROM books WHERE id=study_samples.book)");
    }
    static void clear(SQLiteDatabase db){db.delete("study_samples",null,null);}
}
