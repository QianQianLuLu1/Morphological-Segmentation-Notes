package com.chaiciji.app;

import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import java.util.*;
import static android.database.DatabaseUtils.longForQuery;

/** Aggregated on the database worker, and only when a report is opened. */
final class Statistics {
    static final int ALL_BOOKS=-1,CET=0;
    static final class Day {
        int fresh,repeats,answered,right;
        int bookNew,bookReview,bookQuestions,bookRight;
        boolean studied,achieved;
        int newWords(){return fresh+bookNew;}
        int reviews(){return repeats+bookReview;}
        int questions(){return answered+bookQuestions;}
        int correct(){return right+bookRight;}
    }
    static final class Result {
        final long started;
        final int kind,answered,right,total,book;
        final boolean wrongOnly;
        private final int activity,number;
        String practice(){
            if(activity==1)return "每日挑战";
            if(activity==0)return "拼写闯关 · 第 "+number+" 关";
            if(kind==Quiz.CLOZE)return "例句填空";
            return book==CET?Quiz.KINDS[kind]:"词书测试";
        }
        Result(Cursor c,int book){
            this.book=book;
            started=c.getLong(0);kind=c.getInt(1);answered=c.getInt(2);right=c.getInt(3);
            total=c.getInt(4);wrongOnly=c.getInt(5)!=0;
            activity=c.isNull(7)?-1:c.getInt(7);number=c.getInt(8);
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
        return read(db,scope,today,scope<0?ALL_BOOKS:CET);
    }
    static Statistics read(SQLiteDatabase db,int scope,long today,int book){
        if(scope< -1 || scope>2 || book<ALL_BOOKS || book!=CET && scope>=0)throw new IllegalArgumentException();
        Statistics s=new Statistics(scope,today);
        if(book<=CET)s.readCet(db);
        if(book!=CET)s.readBooks(db,book);
        if(book==ALL_BOOKS){
            // A check-in stays on the calendar even after deleting its book.
            try(Cursor c=db.rawQuery("SELECT day FROM checkins",null)){
                while(c.moveToNext()){
                    Day d=s.day(c.getLong(0));
                    d.studied=true;d.achieved=true;
                }
            }
            s.rounds.sort(Comparator.comparingLong((Result r)->r.started).reversed());
        }
        long prior=Long.MIN_VALUE;
        int run=0;
        for(Map.Entry<Long,Day> e:s.days.entrySet()){
            Day d=e.getValue();
            s.repeats+=d.reviews();s.answered+=d.questions();s.right+=d.correct();
            if(!d.studied)continue;
            long at=e.getKey();
            s.studyDays++;run=at==prior+1?run+1:1;
            s.longest=Math.max(s.longest,run);prior=at;
            if(at==today || at==today-1)s.current=run;
        }
        return s;
    }
    private void readCet(SQLiteDatabase db){
        boolean all=scope==-1;
        String filter=all?"":" WHERE r.mode="+scope;
        String marker=all?"first_global":"first_mode";
        try(Cursor c=db.rawQuery("SELECT i.day,SUM(i."+marker+"),SUM(1-i.first_mode) FROM review_info i "+
                "JOIN reviews r ON r.id=i.review"+filter+" GROUP BY i.day",null)){
            while(c.moveToNext()){
                Day d=day(c.getLong(0));d.studied=true;d.fresh=c.getInt(1);d.repeats=c.getInt(2);
            }
        }
        try(Cursor c=db.rawQuery("SELECT day,COUNT(*),SUM(correct) FROM answers r"+filter+" GROUP BY day",null)){
            while(c.moveToNext()){
                Day d=day(c.getLong(0));d.answered=c.getInt(1);d.right=c.getInt(2);
            }
        }
        String stats=all?"SELECT COUNT(*),SUM(remembered>=2) FROM word_stats w JOIN catalog c USING(card) WHERE c.active=1"
                :"SELECT COUNT(*),SUM(streak>=2) FROM progress p JOIN catalog c USING(card) WHERE c.active=1 AND reviews>0 AND mode="+scope;
        try(Cursor c=db.rawQuery(stats,null)){
            if(c.moveToFirst()){learned=c.getInt(0);mastered=c.getInt(1);}
        }
        pending=(int)longForQuery(db,"SELECT COUNT(DISTINCT card) FROM progress JOIN catalog USING(card) WHERE active=1 AND reviews=0 "+
                (all?"AND card NOT IN (SELECT card FROM word_stats)":"AND mode="+scope),null);
        try(Cursor c=db.rawQuery("SELECT q.started,q.kind,COUNT(*),SUM(r.correct),q.total,q.wrong_only,0,g.daily,g.number FROM quizzes q "+
                "JOIN answers r ON q.id=r.quiz LEFT JOIN play_rounds g ON g.uid=q.id"+filter+" GROUP BY q.id ORDER BY q.started DESC,q.rowid DESC",null)){
            while(c.moveToNext())rounds.add(new Result(c,CET));
        }
    }
    private void readBooks(SQLiteDatabase db,int book){
        String filter=book==ALL_BOOKS?"":" WHERE book="+book;
        try(Cursor c=db.rawQuery("SELECT day,SUM(first),SUM(1-first) FROM book_reviews"+filter+" GROUP BY day",null)){
            while(c.moveToNext()){
                Day d=day(c.getLong(0));d.studied=true;d.bookNew=c.getInt(1);d.bookReview=c.getInt(2);
            }
        }
        try(Cursor c=db.rawQuery("SELECT day,COUNT(*),SUM(correct) FROM book_answers"+filter+" GROUP BY day",null)){
            while(c.moveToNext()){
                Day d=day(c.getLong(0));d.bookQuestions=c.getInt(1);d.bookRight=c.getInt(2);
            }
        }
        try(Cursor c=db.rawQuery("SELECT COUNT(*),SUM(streak>=2) FROM book_progress"+filter,null)){
            if(c.moveToFirst()){learned+=c.getInt(0);mastered+=c.getInt(1);}
        }
        // A volume persists submitted answers only. Do not invent a planned round size.
        try(Cursor c=db.rawQuery("SELECT min(at),CASE WHEN min(kind)=3 AND max(kind)=3 THEN 3 ELSE -1 END,"+
                "COUNT(*),SUM(correct),0,0,b.book,g.daily,g.number FROM book_answers b LEFT JOIN play_rounds g ON g.uid=b.quiz"+
                (book==ALL_BOOKS?"":" WHERE b.book="+book)+" GROUP BY b.book,quiz ORDER BY min(at) DESC,min(id) DESC",null)){
            while(c.moveToNext())rounds.add(new Result(c,c.getInt(6)));
        }
    }
}
