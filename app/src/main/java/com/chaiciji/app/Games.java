package com.chaiciji.app;

import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import java.util.*;
import static android.database.DatabaseUtils.longForQuery;
import static com.chaiciji.app.Rules.*;
import static com.chaiciji.app.Store.*;
import static com.chaiciji.app.Quiz.*;

/** One persisted first attempt per daily challenge or spelling level. Retries reuse the same prompts. */
final class Games {
    private Games(){}
    static void install(SQLiteDatabase db){
        db.execSQL("CREATE TABLE book_goal_days(book INTEGER NOT NULL CHECK(book BETWEEN 0 AND 4),"+
            "day INTEGER NOT NULL CHECK(day BETWEEN -1000000 AND 1000000),PRIMARY KEY(book,day))");
        db.execSQL("CREATE TABLE play_rounds(uid TEXT NOT NULL PRIMARY KEY CHECK(length(uid)=36),"+
            "book INTEGER NOT NULL CHECK(book BETWEEN 0 AND 4),daily INTEGER NOT NULL CHECK(daily IN(0,1)),"+
            "number INTEGER NOT NULL CHECK(number BETWEEN -1000000 AND 5000000 AND (daily=1 OR number>0)),"+
            "started INTEGER NOT NULL CHECK(started>=0),attempt INTEGER NOT NULL CHECK(attempt BETWEEN 0 AND 5000000),"+
            "won INTEGER NOT NULL CHECK(won IN(0,1)),UNIQUE(book,daily,number))");
        db.execSQL("CREATE TABLE play_questions(uid TEXT NOT NULL REFERENCES play_rounds(uid),slot INTEGER NOT NULL CHECK(slot BETWEEN 0 AND 4),"+
            "card INTEGER NOT NULL CHECK(card>0),kind INTEGER NOT NULL CHECK(kind IN(0,1,3,4,5)),hint INTEGER NOT NULL CHECK(hint IN(0,1)),"+
            "choices TEXT NOT NULL CHECK(length(choices)<=60),submitted INTEGER NOT NULL CHECK(submitted IN(0,1)),"+
            "response TEXT NOT NULL CHECK(length(response)<=80),PRIMARY KEY(uid,slot),UNIQUE(uid,card))");
        db.execSQL("CREATE TABLE book_themes(book INTEGER PRIMARY KEY CHECK(book BETWEEN 0 AND 4),theme INTEGER NOT NULL CHECK(theme BETWEEN 0 AND 6))");
        backfill(db);
    }
    static void backfill(SQLiteDatabase db){
        db.execSQL("INSERT OR IGNORE INTO book_goal_days SELECT 0,day FROM achievements");
        db.execSQL("INSERT OR IGNORE INTO book_goal_days SELECT book,day FROM book_days WHERE book<5");
    }
    static boolean achieved(SQLiteDatabase db,int book,long day){
        return longForQuery(db,"SELECT COUNT(*) FROM book_goal_days WHERE book=? AND day=?",new String[]{""+book,""+day})!=0;
    }
    static void achieve(SQLiteDatabase db,int book,long day){
        db.execSQL("INSERT OR IGNORE INTO book_goal_days VALUES(?,?)",new Object[]{book,day});
    }
    static final String[] THEMES={"经典","潮汐","暮霞","星轨","青竹","霜雪","朝阳"};
    static final int[] THRESHOLDS={0,5,15,30,3,7,30};
    static boolean unlocked(SQLiteDatabase db,int book,int theme){
        if(theme==0)return true;
        if(book<0 || book>4 || theme<0 || theme>=THEMES.length)return false;
        String[] args={""+book};
        String query=theme<4?"SELECT count(*) FROM play_rounds WHERE book=? AND won=1":
                "SELECT coalesce(max(n),0) FROM (SELECT count(*) AS n FROM "+
                "(SELECT day-row_number() OVER(ORDER BY day) AS run FROM book_goal_days WHERE book=?) GROUP BY run)";
        return longForQuery(db,query,args)>=THRESHOLDS[theme];
    }
    static void select(Local store,int book,int theme){
        SQLiteDatabase db=store.getWritableDatabase();
        if(!unlocked(db,book,theme))throw new IllegalArgumentException("本书尚未解锁");
        db.execSQL("INSERT OR REPLACE INTO book_themes VALUES(?,?)",new Object[]{book,theme});
    }
    static void read(State state,SQLiteDatabase db){
        try(Cursor c=db.rawQuery("SELECT book,theme FROM book_themes",null)){
            while(c.moveToNext())state.album(c.getInt(0)).theme=c.getInt(1);
        }
        long today=state.learning.date;
        try(Cursor c=db.rawQuery("SELECT book,COUNT(*),SUM(1-daily),max(daily=1 AND number=CAST(? AS INTEGER)) "+
                "FROM play_rounds WHERE won=1 GROUP BY book",new String[]{""+today})){
            while(c.moveToNext()){
                Album a=state.album(c.getInt(0));a.stars=c.getInt(1);a.stage=1+c.getInt(2);a.dailyDone=c.getInt(3)!=0;
            }
        }
        try(Cursor c=db.rawQuery("SELECT book,day FROM book_goal_days ORDER BY book,day",null)){
            int book=-1,run=0;long last=0;
            while(c.moveToNext()){
                int b=c.getInt(0);long day=c.getLong(1);
                run=(book==b && last+1==day)?run+1:1;
                Album a=state.album(b);
                a.bestGoal=Math.max(a.bestGoal,run);
                if(day==today || day==today-1)a.goalRun=run;
                if(day==today)a.goalToday=true;
                last=day;book=b;
            }
        }
    }
    static final class Round {
        final int book,attempt;
        final boolean daily,won;
        final long number;
        final Quiz.Round quiz;
        final List<String> replies;
        Round(int book,boolean daily,long number,int attempt,boolean won,Quiz.Round quiz,List<String> replies){
            this.book=book;this.daily=daily;this.number=number;this.attempt=attempt;
            this.won=won;this.quiz=quiz;this.replies=replies;
        }
        int size(){return quiz.questions.size();}
        boolean done(){return replies.size()==size();}
        int right(){
            int n=0;
            for(int i=0;i<replies.size();i++)if(quiz.questions.get(i).right(replies.get(i)))n++;
            return n;
        }
        boolean passed(){return done() && (daily || right()*5>=size()*4);}
    }
    static boolean arrangeable(Card c){
        return c.word.matches("[a-zA-Z]{2,16}") && c.word.toLowerCase(Locale.ROOT).chars().distinct().count()>=2;
    }
    private static List<Question> questions(List<Card> learned,List<Card> library,boolean daily,long stage,Random rng){
        List<Question> out=new ArrayList<>();
        List<Card> pool=new ArrayList<>(learned);
        Set<String> used=new HashSet<>();
        if(daily){
            // Reserve a cloze when possible. Many of the additional words have no example.
            for(int kind:new int[]{CLOZE,CHOICE,SPELL,CHOICE,SPELL}){
                pool.removeIf(w->used.contains(w.spell));
                if(pool.isEmpty())break;
                List<Question> picks=Quiz.draw(pool,learned,library,kind,1,rng);
                if(!picks.isEmpty()){Question q=picks.get(0);out.add(q);used.add(q.word.spell);}
            }
            pool.removeIf(w->used.contains(w.spell));
            if(out.size()<5 && !pool.isEmpty())out.addAll(Quiz.draw(pool,learned,library,SPELL,5-out.size(),rng));
            Collections.shuffle(out,rng);
        }else{
            Collections.shuffle(pool,rng);
            int kind=stage==1?ARRANGE:stage==2?MEANING:SPELL;
            if(kind==SPELL)return Quiz.draw(pool,learned,library,SPELL,5,rng);
            for(Card c:pool){
                if(kind==ARRANGE && !arrangeable(c))continue;
                if(Quiz.definition(c).isEmpty() || !used.add(c.spell))continue;
                out.add(new Question(c,kind,Collections.emptyList(),false));
                if(out.size()==5)break;
            }
            // A very small pool may consist entirely of phrases. These remain playable by meaning or audio.
            if(out.isEmpty())return questions(learned,library,false,stage+1,rng);
        }
        return out;
    }
    static String choices(Question q){
        StringJoiner join=new StringJoiner(",");
        for(Card c:q.options)join.add(""+c.id);
        return join.toString();
    }
    static Round start(Local store,int book,boolean daily,long now){
        if(book<0 || book>=Books.FIRST_CUSTOM)throw new IllegalArgumentException("仅限内置词书");
        SQLiteDatabase db=store.getWritableDatabase();db.beginTransaction();
        try{
            long number=daily?Learning.day(now):1+longForQuery(db,"SELECT COUNT(*) FROM play_rounds WHERE book=? AND daily=0 AND won=1",
                    new String[]{""+book});
            String uid=null;
            try(Cursor c=db.rawQuery("SELECT uid FROM play_rounds WHERE book=? AND daily=? AND number=?",
                    new String[]{""+book,daily?"1":"0",""+number})){
                if(c.moveToFirst())uid=c.getString(0);
            }
            if(uid==null){
                Set<Integer> ids=new HashSet<>();
                try(Cursor c=db.rawQuery(book==0?"SELECT card FROM word_stats":"SELECT card FROM book_progress WHERE book="+book,null)){
                    while(c.moveToNext())ids.add(c.getInt(0));
                }
                List<Card> library=book==0?Arrays.asList(store.catalog.cards):store.catalog.dictionary.books.get(book);
                List<Card> learned=new ArrayList<>();
                for(Card word:library)if(ids.contains(word.id) && word.active)learned.add(word);
                if(learned.isEmpty()){db.setTransactionSuccessful();return null;}
                List<Question> questions=questions(learned,library,daily,number,new Random());
                if(questions.isEmpty()){db.setTransactionSuccessful();return null;}
                uid=UUID.randomUUID().toString();
                db.execSQL("INSERT INTO play_rounds VALUES(?,?,?,?,?,0,0)",new Object[]{uid,book,daily?1:0,number,now});
                int slot=0;
                for(Question q:questions)db.execSQL("INSERT INTO play_questions VALUES(?,?,?,?,?,?,0,'')",
                        new Object[]{uid,slot++,q.word.id,q.kind,q.hint?1:0,choices(q)});
            }
            Round result=load(db,store.catalog.dictionary,uid);
            db.setTransactionSuccessful();return result;
        }finally{db.endTransaction();}
    }
    static Round load(SQLiteDatabase db,WordIndex words,String uid){
        String[] args={uid};
        int book,attempt;boolean daily,won;long number,started;
        try(Cursor row=db.rawQuery("SELECT book,daily,number,started,attempt,won FROM play_rounds WHERE uid=?",args)){
            if(!row.moveToFirst())return null;
            book=row.getInt(0);daily=row.getInt(1)!=0;number=row.getLong(2);started=row.getLong(3);attempt=row.getInt(4);won=row.getInt(5)!=0;
        }
        List<Question> questions=new ArrayList<>();
        List<String> answers=new ArrayList<>();
        try(Cursor c=db.rawQuery("SELECT card,kind,hint,choices,submitted,response FROM play_questions WHERE uid=? ORDER BY slot",args)){
            while(c.moveToNext()){
                List<Card> options=new ArrayList<>();
                if(!c.getString(3).isEmpty())for(String id:c.getString(3).split(","))options.add(words.card(Integer.parseInt(id)));
                questions.add(new Question(words.card(c.getInt(0)),c.getInt(1),options,c.getInt(2)==1));
                if(c.getInt(4)!=0)answers.add(c.getString(5));
            }
        }
        return new Round(book,daily,number,attempt,won,new Quiz.Round(uid,started,MIX,-1,false,questions),answers);
    }
    static Round submit(Local store,Round opened,int slot,String response,long now){
        SQLiteDatabase db=store.getWritableDatabase();db.beginTransaction();
        try{
            String uid=opened.quiz.id;
            Round current=load(db,store.catalog.dictionary,uid);
            if(current!=null && current.attempt==opened.attempt && !current.done() && slot==current.replies.size() &&
                    (!current.daily || current.number==Learning.day(now))){
                Question q=current.quiz.questions.get(slot);
                if(current.attempt==0){
                    if(current.book==0)Learning.answer(db,current.quiz,slot,response,now);
                    else Books.answer(store,current.book,q.word.id,uid,slot,q.kind,response,now);
                }
                db.execSQL("UPDATE play_questions SET submitted=1,response=? WHERE uid=? AND slot=?",new Object[]{response,uid,slot});
                current.replies.add(response);
                if(current.passed())db.execSQL("UPDATE play_rounds SET won=1 WHERE uid=?",new Object[]{uid});
                current=load(db,store.catalog.dictionary,uid);
            }
            db.setTransactionSuccessful();return current;
        }finally{db.endTransaction();}
    }
    static Round retry(Local store,Round opened){
        SQLiteDatabase db=store.getWritableDatabase();db.beginTransaction();
        try{
            String uid=opened.quiz.id;
            Round r=load(db,store.catalog.dictionary,uid);
            if(r!=null && !r.daily && r.attempt==opened.attempt && r.done() && !r.won){
                db.execSQL("UPDATE play_rounds SET attempt=attempt+1 WHERE uid=?",new Object[]{uid});
                db.execSQL("UPDATE play_questions SET response='',submitted=0 WHERE uid=?",new Object[]{uid});
                r=load(db,store.catalog.dictionary,uid);
            }
            db.setTransactionSuccessful();return r;
        }finally{db.endTransaction();}
    }
}
