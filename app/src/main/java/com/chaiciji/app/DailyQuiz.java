package com.chaiciji.app;

import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import java.util.*;
import static com.chaiciji.app.Quiz.*;
import static com.chaiciji.app.Rules.Card;

/** One optional mixed quiz per local day. Questions survive a cold start; scoring is
 * owned by the normal quiz ledger, so retrying a submission cannot award it twice. */
final class DailyQuiz {
    final Round round;
    final List<String> responses=new ArrayList<>();
    boolean skipped;
    private DailyQuiz(Round round){this.round=round;}
    boolean done(){return skipped || responses.size()==round.questions.size();}
    static void install(SQLiteDatabase db){
        db.execSQL("CREATE TABLE daily_rounds(day INTEGER PRIMARY KEY,uid TEXT UNIQUE NOT NULL,"+
                "started INTEGER NOT NULL,skipped INTEGER NOT NULL CHECK(skipped IN (0,1)))");
        db.execSQL("CREATE TABLE daily_questions(day INTEGER NOT NULL REFERENCES daily_rounds(day),"+
                "slot INTEGER NOT NULL CHECK(slot BETWEEN 0 AND 4),card INTEGER NOT NULL REFERENCES word_stats(card),"+
                "kind INTEGER NOT NULL CHECK(kind IN (0,1)),hint INTEGER NOT NULL CHECK(hint IN (0,1)),choices TEXT NOT NULL,"+
                "PRIMARY KEY(day,slot),UNIQUE(day,card))");
    }
    static void skip(SQLiteDatabase db,String uid){
        db.execSQL("UPDATE daily_rounds SET skipped=1 WHERE uid=?",new Object[]{uid});
    }
    static DailyQuiz open(Store.Local store,long now){
        SQLiteDatabase db=store.getWritableDatabase();
        long day=Learning.day(now);
        DailyQuiz saved=load(db,store.catalog,day);
        if(saved!=null)return saved;
        List<Card> pool=new ArrayList<>(),learned=new ArrayList<>();
        try(Cursor c=db.rawQuery("SELECT DISTINCT r.card FROM review_info i JOIN reviews r ON i.review=r.id "+
                "JOIN catalog c ON r.card=c.card WHERE i.day=? AND c.active=1",new String[]{""+day})){
            while(c.moveToNext())pool.add(store.catalog.byId[c.getInt(0)]);
        }
        if(pool.isEmpty())return null;
        try(Cursor c=db.rawQuery("SELECT w.card FROM word_stats w JOIN catalog c USING(card) WHERE c.active=1",null)){
            while(c.moveToNext())learned.add(store.catalog.byId[c.getInt(0)]);
        }
        List<Question> questions=draw(pool,learned,Arrays.asList(store.catalog.cards),MIX,5,new Random());
        if(questions.isEmpty())return null;
        Round round=new Round(UUID.randomUUID().toString(),now,MIX,-1,false,questions);
        db.beginTransaction();
        try{
            db.execSQL("INSERT INTO daily_rounds VALUES(?,?,?,0)",new Object[]{day,round.id,now});
            int i=0;
            for(Question q:questions){
                List<String> choices=new ArrayList<>();
                for(Card option:q.options)choices.add(""+option.id);
                db.execSQL("INSERT INTO daily_questions VALUES(?,?,?,?,?,?)",new Object[]{day,i++,q.word.id,q.kind,
                        q.hint?1:0,String.join(",",choices)});
            }
            db.setTransactionSuccessful();
        }finally{db.endTransaction();}
        return new DailyQuiz(round);
    }
    static DailyQuiz load(SQLiteDatabase db,Store.Catalog catalog,long day){
        String[] date={""+day};
        List<Question> questions=new ArrayList<>();
        DailyQuiz quiz;
        try(Cursor c=db.rawQuery("SELECT uid,started,skipped FROM daily_rounds WHERE day=?",date)){
            if(!c.moveToFirst())return null;
            quiz=new DailyQuiz(new Round(c.getString(0),c.getLong(1),MIX,-1,false,questions));
            quiz.skipped=c.getInt(2)!=0;
        }
        try(Cursor c=db.rawQuery("SELECT card,kind,hint,choices FROM daily_questions WHERE day=? ORDER BY slot",date)){
            while(c.moveToNext()){
                List<Card> choices=new ArrayList<>();
                if(!c.getString(3).isEmpty())for(String id:c.getString(3).split(","))
                    choices.add(catalog.byId[Integer.parseInt(id)]);
                Card target=catalog.byId[c.getInt(0)];
                if(!target.active || choices.stream().anyMatch(w->!w.active))quiz.skipped=true;
                questions.add(new Question(target,c.getInt(1),choices,c.getInt(2)!=0));
            }
        }
        try(Cursor c=db.rawQuery("SELECT response FROM answers WHERE quiz=? ORDER BY slot",new String[]{quiz.round.id})){
            while(c.moveToNext())quiz.responses.add(c.getString(0));
        }
        return quiz;
    }
}
