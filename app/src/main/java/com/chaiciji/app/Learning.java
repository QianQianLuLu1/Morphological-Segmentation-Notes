package com.chaiciji.app;

import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteStatement;
import java.time.*;
import java.util.*;
import static android.database.DatabaseUtils.longForQuery;
import static com.chaiciji.app.Rules.*;

/** Local dates are captured on write. An import or time-zone change never moves a study day. */
final class Learning {
    private Learning(){}
    static final int DEFAULT=10, MAX=999;
    static final class HistoryException extends android.database.sqlite.SQLiteException {
        HistoryException(){super("Invalid previous study history");}
    }
    static long day(long now){return Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()).toLocalDate().toEpochDay();}
    static final class Word {
        final int mode,remembered,forgotten,errors,correct;
        final long lastError;
        final boolean active;
        Word(int mode,int remembered,int forgotten,int errors,long lastError,boolean active,int correct){
            this.mode=mode;this.remembered=remembered;this.forgotten=forgotten;this.errors=errors;
            this.lastError=lastError;this.active=active;this.correct=correct;
        }
    }
    static final class Overview {
        long date=LocalDate.now().toEpochDay();
        int target=DEFAULT,required=DEFAULT,fresh,repeated,streak,mistakes;
        boolean achieved;
        final Map<Integer,Word> words=new HashMap<>();
        boolean wrong(int card){Word word=words.get(card);return word!=null && word.active;}
    }
    static void install(SQLiteDatabase db){
        // The two earlier schemas allowed nulls and unconstrained modes. Reject invalid
        // rows before assigning local days or summarising the old ratings.
        if(longForQuery(db,"SELECT EXISTS(SELECT 1 FROM reviews WHERE card IS NULL OR mode IS NULL OR "+
                "mode NOT BETWEEN 0 AND 2 OR grade IS NULL OR grade NOT BETWEEN 0 AND 2 OR at IS NULL OR at<0 OR "+
                "next_at IS NULL OR next_at<at)",null)!=0 ||
                longForQuery(db,"SELECT EXISTS(SELECT 1 FROM progress WHERE card IS NULL OR mode IS NULL OR "+
                "mode NOT BETWEEN 0 AND 2 OR due<0 OR reviews IS NULL OR reviews<0 OR streak IS NULL OR "+
                "streak NOT BETWEEN 0 AND reviews)",null)!=0)throw new HistoryException();
        db.execSQL("CREATE TABLE goals(id INTEGER PRIMARY KEY CHECK(id=1), target INTEGER NOT NULL CHECK(target BETWEEN 1 AND 999))");
        db.execSQL("INSERT INTO goals VALUES(1,10)");
        db.execSQL("CREATE TABLE achievements(day INTEGER PRIMARY KEY,target INTEGER NOT NULL,at INTEGER NOT NULL)");
        db.execSQL("CREATE TABLE review_info(review INTEGER PRIMARY KEY REFERENCES reviews(id),"+
                "day INTEGER NOT NULL,first_global INTEGER NOT NULL,first_mode INTEGER NOT NULL)");
        db.execSQL("CREATE INDEX review_days ON review_info(day,first_global,first_mode)");
        db.execSQL("CREATE INDEX review_card ON reviews(card,mode,id)");
        db.execSQL("CREATE TABLE word_stats(card INTEGER PRIMARY KEY REFERENCES collection(card),"+
                "last_mode INTEGER NOT NULL,remembered INTEGER NOT NULL,forgotten INTEGER NOT NULL,"+
                "errors INTEGER NOT NULL,last_error INTEGER NOT NULL,active INTEGER NOT NULL,correct INTEGER NOT NULL)");
        db.execSQL("CREATE TABLE quizzes(id TEXT PRIMARY KEY NOT NULL,started INTEGER NOT NULL,kind INTEGER NOT NULL,"+
                "scope INTEGER NOT NULL,total INTEGER NOT NULL,wrong_only INTEGER NOT NULL)");
        db.execSQL("CREATE TABLE answers(quiz TEXT NOT NULL REFERENCES quizzes(id),slot INTEGER NOT NULL,"+
                "card INTEGER NOT NULL REFERENCES word_stats(card),mode INTEGER NOT NULL,kind INTEGER NOT NULL,"+
                "at INTEGER NOT NULL,day INTEGER NOT NULL,correct INTEGER NOT NULL,response TEXT NOT NULL,"+
                "PRIMARY KEY(quiz,slot),UNIQUE(quiz,card))");
        db.execSQL("CREATE INDEX answer_days ON answers(day,mode)");
        // Old reviews did not record a zone. Use the device zone once and never invent past goals.
        Map<Integer,Word> states=new HashMap<>();
        Set<Long> modes=new HashSet<>();
        try(Cursor c=db.rawQuery("SELECT id,card,mode,at,grade FROM reviews ORDER BY id",null);
            SQLiteStatement add=db.compileStatement("INSERT INTO review_info VALUES(?,?,?,?)")){
            while(c.moveToNext()){
                int card=c.getInt(1),mode=c.getInt(2);
                Word old=states.get(card);
                add.bindLong(1,c.getLong(0));add.bindLong(2,day(c.getLong(3)));
                add.bindLong(3,old==null?1:0);add.bindLong(4,modes.add(card*3L+mode)?1:0);add.executeInsert();
                states.put(card,rating(old,mode,c.getInt(4),c.getLong(3)));
            }
        }
        // Historical self-assessments have no manual removals. Only unresolved runs are actionable.
        states.forEach((card,w)->put(db,card,new Word(w.mode,w.remembered,w.forgotten,w.errors,
                w.lastError,w.forgotten>=2,0)));
    }
    private static Word rating(Word old,int mode,int grade,long at){
        if(old==null)old=new Word(mode,0,0,0,0,false,0);
        boolean fail=grade==0;
        int forgotten=fail?old.forgotten+1:0;
        return new Word(mode,grade==2?old.remembered+1:0,forgotten,old.errors+(fail?1:0),
                fail?at:old.lastError,old.active||forgotten>=2,forgotten>=2?0:old.correct);
    }
    private static Word load(Cursor c){
        return new Word(c.getInt(1),c.getInt(2),c.getInt(3),c.getInt(4),c.getLong(5),c.getInt(6)==1,c.getInt(7));
    }
    private static Word word(SQLiteDatabase db,int card){
        try(Cursor c=db.rawQuery("SELECT * FROM word_stats WHERE card=?",new String[]{""+card})){
            return c.moveToFirst()?load(c):null;
        }
    }
    private static void put(SQLiteDatabase db,int card,Word w){
        // Do not REPLACE the parent of existing quiz answers.
        db.execSQL("INSERT INTO word_stats VALUES(?,?,?,?,?,?,?,?) ON CONFLICT(card) DO UPDATE SET "+
                "last_mode=excluded.last_mode,remembered=excluded.remembered,forgotten=excluded.forgotten,"+
                "errors=excluded.errors,last_error=excluded.last_error,active=excluded.active,correct=excluded.correct",
                new Object[]{card,w.mode,w.remembered,w.forgotten,w.errors,w.lastError,w.active?1:0,w.correct});
    }
    static void record(SQLiteDatabase db,long review,int card,int mode,long now,int grade,boolean firstMode){
        Word old=word(db,card);
        db.execSQL("INSERT INTO review_info VALUES(?,?,?,?)",new Object[]{review,day(now),old==null?1:0,firstMode?1:0});
        put(db,card,rating(old,mode,grade,now));
    }
    static void remove(SQLiteDatabase db,int card){
        db.execSQL("UPDATE word_stats SET active=0,correct=0,forgotten=0 WHERE card=? AND active=1",new Object[]{card});
    }
    // Retried taps and Activity recreation may deliver the same slot twice. The first answer wins.
    static String answer(SQLiteDatabase db,Quiz.Round round,int slot,String response,long now){
        Quiz.Question q=round.questions.get(slot);
        int card=q.word.id;
        db.beginTransaction();
        try{
            try(Cursor c=db.rawQuery("SELECT response FROM answers WHERE quiz=? AND slot=?",new String[]{round.id,""+slot})){
                if(c.moveToFirst()){db.setTransactionSuccessful();return c.getString(0);}
            }
            Word w=word(db,card);
            if(w==null || !q.word.active)throw new IllegalArgumentException("词卡尚未学习");
            int mode=round.scope<0?w.mode:round.scope;
            boolean right=q.right(response);
            db.execSQL("INSERT OR IGNORE INTO quizzes VALUES(?,?,?,?,?,?)",new Object[]{round.id,round.started,
                    round.kind,round.scope,round.questions.size(),round.wrongOnly?1:0});
            db.execSQL("INSERT INTO answers VALUES(?,?,?,?,?,?,?,?,?)",new Object[]{round.id,slot,card,mode,
                    q.kind,now,day(now),right?1:0,response});
            if(!right){
                put(db,card,new Word(w.mode,w.remembered,w.forgotten,w.errors+1,now,true,0));
            }else if(w.active){
                if(w.correct==1)remove(db,card);
                else put(db,card,new Word(w.mode,w.remembered,w.forgotten,w.errors,w.lastError,true,1));
            }
            db.setTransactionSuccessful();
            return response;
        }finally{db.endTransaction();}
    }
    static void target(SQLiteDatabase db,int count,long now){
        if(count<1||count>MAX)throw new IllegalArgumentException("目标超出范围");
        db.beginTransaction();
        try{
            db.execSQL("UPDATE goals SET target=? WHERE id=1",new Object[]{count});
            checkGoal(db,now);
            db.setTransactionSuccessful();
        }finally{db.endTransaction();}
    }
    private static int target(SQLiteDatabase db){return (int)longForQuery(db,"SELECT target FROM goals WHERE id=1",null);}
    static void checkGoal(SQLiteDatabase db,long now){
        long date=day(now);
        String[] today={""+date};
        if(longForQuery(db,"SELECT EXISTS(SELECT 1 FROM achievements WHERE day=?)",today)!=0)return;
        int n=(int)longForQuery(db,"SELECT COALESCE(SUM(first_global),0) FROM review_info WHERE day=?",today);
        int goal=target(db);
        if(n<goal && (longForQuery(db,"SELECT EXISTS(SELECT 1 FROM catalog c WHERE c.active=1 AND "+
                "NOT EXISTS(SELECT 1 FROM word_stats w WHERE w.card=c.card))",null)!=0 ||
                longForQuery(db,"SELECT EXISTS(SELECT 1 FROM review_info WHERE day=?)",today)==0))return;
        if(longForQuery(db,"SELECT EXISTS(SELECT 1 FROM progress p JOIN catalog c USING(card) "+
                "WHERE c.active=1 AND p.reviews>0 AND p.due<=?)",new String[]{""+now})!=0)return;
        db.execSQL("INSERT OR IGNORE INTO achievements VALUES(?,?,?)",new Object[]{date,Math.min(n,goal),now});
    }
    static Overview overview(SQLiteDatabase db,long now){
        Overview o=new Overview();
        o.date=day(now);o.target=target(db);
        String[] today={""+o.date};
        try(Cursor c=db.rawQuery("SELECT SUM(first_global),SUM(1-first_mode) FROM review_info WHERE day=?",today)){
            if(c.moveToFirst()){o.fresh=c.getInt(0);o.repeated=c.getInt(1);}
        }
        o.achieved=longForQuery(db,"SELECT EXISTS(SELECT 1 FROM achievements WHERE day=?)",today)!=0;
        try(Cursor c=db.rawQuery("SELECT DISTINCT day FROM review_info WHERE day<=? ORDER BY day DESC",today)){
            long expected=o.date;
            while(c.moveToNext()){
                long d=c.getLong(0);
                if(o.streak==0 && d==expected-1)expected=d;
                if(d!=expected)break;
                o.streak++;expected--;
            }
        }
        try(Cursor c=db.rawQuery("SELECT w.* FROM word_stats w JOIN catalog c USING(card) WHERE c.active=1",null)){
            while(c.moveToNext()){
                Word word=load(c);
                o.words.put(c.getInt(0),word);
                if(word.active)o.mistakes++;
            }
        }
        int total=(int)longForQuery(db,"SELECT COUNT(*) FROM catalog WHERE active=1",null);
        o.required=Math.min(o.target,o.fresh+total-o.words.size());
        return o;
    }
}
