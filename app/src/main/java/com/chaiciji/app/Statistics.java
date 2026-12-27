package com.chaiciji.app;

import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import java.util.*;
import static android.database.DatabaseUtils.longForQuery;

/** Aggregated on the database worker, and only when a report is opened. */
final class Statistics {
    static final class Day {
        int fresh,repeats,answered,right;
        int bookNew,bookReview,bookQuestions,bookRight;
        boolean studied,achieved;
    }
    static final class Result {
        final long started;
        final int kind,answered,right,total;
        final boolean wrongOnly;
        Result(Cursor c){
            started=c.getLong(0);kind=c.getInt(1);answered=c.getInt(2);right=c.getInt(3);
            total=c.getInt(4);wrongOnly=c.getInt(5)!=0;
        }
    }
    final NavigableMap<Long,Day> days=new TreeMap<>();
    final List<Result> rounds=new ArrayList<>();
    final int scope;
    final long today;
    int learned,mastered,pending,repeats,answered,right,studyDays,longest,current;
    private Statistics(int scope,long today){this.scope=scope;this.today=today;}
    private Day day(long date){return days.computeIfAbsent(date,key->new Day());}
    static Statistics read(SQLiteDatabase db,int scope,long today){
        if(scope< -1 || scope>2)throw new IllegalArgumentException();
        boolean all=scope==-1;
        String filter=all?"":" WHERE r.mode="+scope;
        Statistics s=new Statistics(scope,today);
        String marker=all?"first_global":"first_mode";
        try(Cursor c=db.rawQuery("SELECT i.day,SUM(i."+marker+"),SUM(1-i.first_mode) FROM review_info i "+
                "JOIN reviews r ON r.id=i.review"+filter+" GROUP BY i.day",null)){
            while(c.moveToNext()){
                Day d=s.day(c.getLong(0));d.studied=true;d.fresh=c.getInt(1);d.repeats=c.getInt(2);
                s.repeats+=d.repeats;
            }
        }
        try(Cursor c=db.rawQuery("SELECT day,COUNT(*),SUM(correct) FROM answers r"+filter+" GROUP BY day",null)){
            while(c.moveToNext()){
                Day d=s.day(c.getLong(0));d.answered=c.getInt(1);d.right=c.getInt(2);
                s.answered+=d.answered;s.right+=d.right;
            }
        }
        if(all)try(Cursor c=db.rawQuery("SELECT s.day,c.day IS NOT NULL FROM study_days s LEFT JOIN checkins c USING(day)",null)){
            while(c.moveToNext()){
                Day d=s.day(c.getLong(0));
                d.studied=true;d.achieved=c.getInt(1)!=0;
            }
        }
        if(all){
            try(Cursor c=db.rawQuery("SELECT day,SUM(first),SUM(1-first) FROM book_reviews GROUP BY day",null)){
                while(c.moveToNext()){
                    Day d=s.day(c.getLong(0));d.bookNew=c.getInt(1);d.bookReview=c.getInt(2);
                }
            }
            try(Cursor c=db.rawQuery("SELECT day,COUNT(*),SUM(correct) FROM book_answers GROUP BY day",null)){
                while(c.moveToNext()){
                    Day d=s.day(c.getLong(0));d.bookQuestions=c.getInt(1);d.bookRight=c.getInt(2);
                }
            }
        }
        long prior=Long.MIN_VALUE;
        int run=0;
        for(Map.Entry<Long,Day> e:s.days.entrySet()){
            if(!e.getValue().studied)continue;
            long at=e.getKey();
            s.studyDays++;run=at==prior+1?run+1:1;
            s.longest=Math.max(s.longest,run);prior=at;
            if(at==today || at==today-1)s.current=run;
        }
        String stats=all?"SELECT COUNT(*),SUM(remembered>=2) FROM word_stats w JOIN catalog c USING(card) WHERE c.active=1"
                :"SELECT COUNT(*),SUM(streak>=2) FROM progress p JOIN catalog c USING(card) WHERE c.active=1 AND reviews>0 AND mode="+scope;
        try(Cursor c=db.rawQuery(stats,null)){
            if(c.moveToFirst()){s.learned=c.getInt(0);s.mastered=c.getInt(1);}
        }
        s.pending=(int)longForQuery(db,"SELECT COUNT(DISTINCT card) FROM progress JOIN catalog USING(card) WHERE active=1 AND reviews=0 "+
                (all?"AND card NOT IN (SELECT card FROM word_stats)":"AND mode="+scope),null);
        try(Cursor c=db.rawQuery("SELECT q.started,q.kind,COUNT(*),SUM(r.correct),q.total,q.wrong_only FROM quizzes q "+
                "JOIN answers r ON q.id=r.quiz"+filter+" GROUP BY q.id ORDER BY q.started DESC,q.rowid DESC",null)){
            while(c.moveToNext())s.rounds.add(new Result(c));
        }
        return s;
    }
}
