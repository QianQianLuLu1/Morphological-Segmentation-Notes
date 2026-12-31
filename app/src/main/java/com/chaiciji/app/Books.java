package com.chaiciji.app;

import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import java.util.*;
import static android.database.DatabaseUtils.longForQuery;
import static com.chaiciji.app.Rules.*;

/** Each book has one schedule per entry. Positive IDs refer to the dictionary,
 * negative IDs to user entries. Neither kind enrolls a card in a CET mode. */
final class Books {
    static final int FIRST_CUSTOM=5, TEXT=2;
    private Books(){}
    static void install(SQLiteDatabase db){
        db.execSQL("CREATE TABLE books(id INTEGER PRIMARY KEY AUTOINCREMENT CHECK(id BETWEEN 1 AND 2147483646),"+
                "name TEXT NOT NULL UNIQUE COLLATE NOCASE CHECK(length(name) BETWEEN 1 AND 32),"+
                "target INTEGER NOT NULL DEFAULT 10 CHECK(target BETWEEN 1 AND 999),"+
                "exam INTEGER CHECK(exam BETWEEN -1000000 AND 1000000),"+
                "reserve INTEGER NOT NULL DEFAULT 0 CHECK(reserve BETWEEN 0 AND 1000000))");
        seed(db);
        db.execSQL("CREATE TABLE book_terms(id INTEGER PRIMARY KEY AUTOINCREMENT CHECK(id BETWEEN 1 AND 2147483646),"+
                "book INTEGER NOT NULL REFERENCES books(id) ON DELETE CASCADE CHECK(book>=5),"+
                "word TEXT NOT NULL CHECK(length(word) BETWEEN 1 AND 80),norm TEXT NOT NULL,"+
                "meaning TEXT NOT NULL CHECK(length(meaning)<=500),ref INTEGER NOT NULL,UNIQUE(book,norm))");
        db.execSQL("CREATE TABLE book_progress(book INTEGER NOT NULL REFERENCES books(id) ON DELETE CASCADE,"+
                "card INTEGER NOT NULL CHECK(card BETWEEN -2147483646 AND 2147483646),"+
                "reviews INTEGER NOT NULL CHECK(reviews>0),streak INTEGER NOT NULL CHECK(streak BETWEEN 0 AND reviews),"+
                "due INTEGER NOT NULL CHECK(due>=0),early INTEGER CHECK(early>=0 AND early<due),"+
                "wrong INTEGER NOT NULL CHECK(wrong IN (0,1)),PRIMARY KEY(book,card))");
        db.execSQL("CREATE TRIGGER forget_term AFTER DELETE ON book_terms BEGIN "+
                "DELETE FROM book_progress WHERE book=old.book AND card=-old.id; END");
        db.execSQL("CREATE TABLE book_reviews(id INTEGER PRIMARY KEY CHECK(id>0),book INTEGER NOT NULL,card INTEGER NOT NULL,"+
                "at INTEGER NOT NULL CHECK(at>=0),day INTEGER NOT NULL CHECK(day BETWEEN -1000000 AND 1000000),"+
                "first INTEGER NOT NULL CHECK(first IN(0,1)),grade INTEGER NOT NULL CHECK(grade BETWEEN 0 AND 2),"+
                "next_at INTEGER NOT NULL CHECK(next_at>at),"+
                "FOREIGN KEY(book,card) REFERENCES book_progress(book,card) ON DELETE CASCADE)");
        db.execSQL("CREATE INDEX book_dates ON book_reviews(day,book,first)");
        db.execSQL("CREATE INDEX book_history ON book_reviews(book,card,id)");
        answerTable(db);
        installCalendar(db);
    }
    // Expand the question type constraint without renumbering any existing attempt.
    static void upgradeAnswers(SQLiteDatabase db){
        db.execSQL("ALTER TABLE book_answers RENAME TO book_answers_previous");
        db.execSQL("DROP INDEX book_attempts");
        answerTable(db);
        db.execSQL("INSERT INTO book_answers SELECT * FROM book_answers_previous");
        db.execSQL("DROP TABLE book_answers_previous");
    }
    private static void answerTable(SQLiteDatabase db){
        db.execSQL("CREATE TABLE book_answers(id INTEGER PRIMARY KEY CHECK(id>0),book INTEGER NOT NULL,card INTEGER NOT NULL,"+
                "quiz TEXT NOT NULL CHECK(length(quiz)=36),slot INTEGER NOT NULL CHECK(slot BETWEEN 0 AND 19),"+
                "kind INTEGER NOT NULL CHECK(kind BETWEEN 0 AND 5),at INTEGER NOT NULL CHECK(at>=0),"+
                "day INTEGER NOT NULL CHECK(day BETWEEN -1000000 AND 1000000),correct INTEGER NOT NULL CHECK(correct IN(0,1)),"+
                "response TEXT NOT NULL CHECK(length(response)<=80),UNIQUE(quiz,slot),"+
                "FOREIGN KEY(book,card) REFERENCES book_progress(book,card) ON DELETE CASCADE)");
        db.execSQL("CREATE INDEX book_attempts ON book_answers(book,card,id)");
    }
    private static void installCalendar(SQLiteDatabase db){
        // A completed day is permanent, even if a custom word or book is removed later.
        db.execSQL("CREATE TABLE book_days(day INTEGER PRIMARY KEY CHECK(day BETWEEN -1000000 AND 1000000),"+
                "book INTEGER NOT NULL CHECK(book BETWEEN 1 AND 2147483646),target INTEGER NOT NULL CHECK(target BETWEEN 0 AND 5000000),"+
                "at INTEGER NOT NULL CHECK(at>=0))");
        db.execSQL("CREATE VIEW checkins AS SELECT day FROM achievements UNION SELECT day FROM book_days");
        db.execSQL("CREATE VIEW study_days AS SELECT day FROM review_info UNION SELECT day FROM book_reviews UNION SELECT day FROM book_days");
    }
    static void seed(SQLiteDatabase db){
        for(int i=1;i<FIRST_CUSTOM;i++)db.execSQL("INSERT INTO books(id,name) VALUES(?,?)",new Object[]{i,WordIndex.NAMES[i]});
    }

    static final class Volume {
        final int id,target;
        Album album;
        final String name;
        final List<Card> words;
        final Map<Integer,Progress> learned=new LinkedHashMap<>();
        final Map<Integer,Long> lastMistake=new LinkedHashMap<>();
        final Set<Integer> mistakes=lastMistake.keySet();
        final Map<Integer,Card> user=new HashMap<>();
        final Map<Integer,String> overrides=new HashMap<>();
        final Map<Integer,Long> customPriority=new LinkedHashMap<>();
        final ExamPlan plan;
        final long date;
        int required,fresh,repeated,answered,right,mastered,days;
        Volume(Cursor c,long date,WordIndex index){
            id=c.getInt(0);name=c.getString(1);target=c.getInt(2);
            this.date=date;
            plan=c.isNull(3) || c.getLong(3)<date?null:new ExamPlan(0,c.getLong(3),c.getInt(4));
            words=custom()?new ArrayList<>():index.books.get(id);
        }
        boolean custom(){return id>=FIRST_CUSTOM;}
        int remaining(){return words.size()-learned.size();}
        boolean reviewing(){return plan!=null && plan.days(date)==0;}
        int needed(){return Math.max(0,required-fresh);}
        int due(long now){
            int due=0;
            for(Progress p:learned.values())if(p.due<=now)due++;
            return due;
        }
        boolean done(long now){return fresh+repeated>0 && needed()==0 && due(now)==0;}
        Card card(WordIndex index,int card){
            if(custom())return user.get(card);
            return index.contains(id,card)?index.card(card):null;
        }
        boolean reserved(int id){
            return album!=null && Priority.reserved(album.active,id);
        }
        Card next(WordIndex index,boolean review,long now){
            return next(index,review,now,null);
        }
        Card next(WordIndex index,boolean review,long now,Mastery history){
            if(review){
                Progress best=null;
                for(Progress p:learned.values())if(p.dueBefore(best,now))best=p;
                if(best!=null)return card(index,best.id);
            }else{
                for(int id:customPriority.keySet())if(!learned.containsKey(id))return user.get(id);
                if(album!=null)for(int id:album.queued.keySet())if(!learned.containsKey(id) && !reserved(id))return card(index,id);
                // Collected cards remain a separate tier, even if all are familiar.
                Card deferred=null;
                if(album!=null)for(int cardId:album.counts.keySet())if(!learned.containsKey(cardId)){
                    if(history==null || !history.confirmedElsewhere(id,cardId))return card(index,cardId);
                    if(deferred==null)deferred=card(index,cardId);
                }
                if(deferred!=null)return deferred;
                for(Card w:words)if(!learned.containsKey(w.id) && !reserved(w.id)){
                    if(history==null || !history.confirmedElsewhere(id,w.id))return w;
                    if(deferred==null)deferred=w;
                }
                return deferred;
            }
            return null;
        }
    }

    static Books read(SQLiteDatabase db,WordIndex index,long now){
        Books shelf=new Books();
        long date=Learning.day(now);
        try(Cursor c=db.rawQuery("SELECT id,name,target,exam,reserve FROM books ORDER BY id",null)){
            while(c.moveToNext())shelf.all.put(c.getInt(0),new Volume(c,date,index));
        }
        try(Cursor c=db.rawQuery("SELECT id,book,word,meaning,ref FROM book_terms ORDER BY id",null)){
            while(c.moveToNext()){
                Volume v=shelf.get(c.getInt(1));
                Card card=customCard(-c.getInt(0),c.getString(2),c.getString(3),index.card(c.getInt(4)));
                v.words.add(card);v.user.put(card.id,card);shelf.terms.put(card.id,card);
                v.overrides.put(card.id,c.getString(3));
            }
        }
        try(Cursor c=db.rawQuery("SELECT t.book,-t.id,q.at FROM custom_priority q JOIN book_terms t ON t.id=q.term "+
                "ORDER BY q.at,q.rowid",null)){
            while(c.moveToNext())shelf.get(c.getInt(0)).customPriority.put(c.getInt(1),c.getLong(2));
        }
        try(Cursor c=db.rawQuery("SELECT p.book,p.card,reviews,streak,min(coalesce(early,due),coalesce(q.at,due)),wrong,"+
                "CASE WHEN wrong=1 THEN max("+
                "coalesce((SELECT max(r.at) FROM book_reviews r WHERE r.book=p.book AND r.card=p.card AND grade=0),0),"+
                "coalesce((SELECT max(a.at) FROM book_answers a WHERE a.book=p.book AND a.card=p.card AND correct=0),0)) END "+
                "FROM book_progress p LEFT JOIN priority q USING(book,card) ORDER BY 5,p.card",null)){
            while(c.moveToNext()){
                Volume v=shelf.get(c.getInt(0));
                int id=c.getInt(1);
                // A withdrawn membership can retain its ledger. Only available
                // words participate in the current plan and its review lists.
                if(v.card(index,id)==null)continue;
                Long requested=v.customPriority.get(id);
                long due=c.getLong(4);
                Progress progress=new Progress(id,c.getInt(2),c.getInt(3),requested==null?due:Math.min(due,requested));
                v.learned.put(id,requested==null?progress:progress.ordered(ReviewOrder.MANUAL));
                if(c.getInt(3)>=2)v.mastered++;
                if(c.getInt(5)!=0)v.lastMistake.put(id,c.getLong(6));
            }
        }
        try(Cursor c=db.rawQuery("SELECT book,SUM(first),SUM(1-first) FROM book_reviews WHERE day=? GROUP BY book",args(date))){
            while(c.moveToNext()){
                Volume v=shelf.get(c.getInt(0));v.fresh=c.getInt(1);v.repeated=c.getInt(2);
            }
        }
        try(Cursor c=db.rawQuery("SELECT book,COUNT(DISTINCT day) FROM book_reviews GROUP BY book",null)){
            while(c.moveToNext())shelf.get(c.getInt(0)).days=c.getInt(1);
        }
        try(Cursor c=db.rawQuery("SELECT book,COUNT(*),SUM(correct) FROM book_answers GROUP BY book",null)){
            while(c.moveToNext()){
                Volume v=shelf.get(c.getInt(0));v.answered=c.getInt(1);v.right=c.getInt(2);
            }
        }
        for(Volume v:shelf.all.values())v.required=v.plan==null?Math.min(v.target,v.remaining()+v.fresh):
                v.plan.target(date,v.remaining(),v.fresh);
        return shelf;
    }
    final Map<Integer,Volume> all=new LinkedHashMap<>();
    final Map<Integer,Card> terms=new LinkedHashMap<>();
    Volume get(int id){return all.get(id);}
    private static Card customCard(int id,String word,String meaning,Card ref){
        if(ref==null)return WordIndex.entry(id,word,meaning,Collections.emptyList());
        // An explicit definition may describe another sense. Do not mix in a mismatched example.
        if(!meaning.isEmpty())return WordIndex.entry(id,word,meaning,ref.readings);
        return new Card(id,ref.word,ref.spell,ref.ipa,ref.meaning,ref.example,0,0,ref.aliases,ref.family,
                ref.source,ref.author,ref.license,true,ref.clue,ref.readings,ref.morphology,ref.frequency,ref.bilingual);
    }
    private static String[] args(long... values){
        String[] out=new String[values.length];
        for(int i=0;i<values.length;i++)out[i]=Long.toString(values[i]);
        return out;
    }
    /** Both new words and reviews are eligible. Tests alone never add a word to today's pool. */
    static List<Quiz.Question> quickQuiz(SQLiteDatabase db,Volume volume,Random rng){
        if(volume.custom())return List.of();
        Set<Integer> reviewed=new HashSet<>();
        try(Cursor c=db.rawQuery("SELECT card FROM book_reviews WHERE day=? AND book=?",args(volume.date,volume.id))){
            while(c.moveToNext())reviewed.add(c.getInt(0));
        }
        return Quiz.today(volume.words,reviewed,rng);
    }
    private static void checkGoal(Store.Local store,SQLiteDatabase db,int book,long now){
        long day=Learning.day(now);
        if(book<FIRST_CUSTOM && Games.achieved(db,book,day))return;
        Volume v=read(db,store.catalog.dictionary,now).get(book);
        if(v==null || !v.done(now))return;
        if(book<FIRST_CUSTOM)Games.achieve(db,book,day);
        if(longForQuery(db,"SELECT EXISTS(SELECT 1 FROM checkins WHERE day=?)",args(day))==0)
            db.execSQL("INSERT OR IGNORE INTO book_days VALUES(?,?,?,?)",new Object[]{day,book,v.required,now});
    }
    static void goal(Store.Local store,int book,int target,ExamPlan plan,long now){
        if(target<1 || target>Learning.MAX || plan!=null && (plan.exam<Learning.day(now) || plan.reserve<0))
            throw new IllegalArgumentException();
        SQLiteDatabase db=store.getWritableDatabase();
        db.beginTransaction();
        try{
            db.execSQL("UPDATE books SET target=?,exam=?,reserve=? WHERE id=?",
                    new Object[]{target,plan==null?null:plan.exam,plan==null?0:plan.reserve,book});
            checkGoal(store,db,book,now);
            db.setTransactionSuccessful();
        }finally{db.endTransaction();}
    }
    private static Card card(Store.Local store,SQLiteDatabase db,int book,int id){
        WordIndex index=store.catalog.dictionary;
        if(id>0 && index.contains(book,id))return index.card(id);
        if(book>=FIRST_CUSTOM && id<0){
            try(Cursor c=db.rawQuery("SELECT word,meaning,ref FROM book_terms WHERE book=? AND id=?",args(book,-id))){
                if(c.moveToFirst())return customCard(id,c.getString(0),c.getString(1),index.card(c.getInt(2)));
            }
        }
        throw new IllegalArgumentException("单词不在这本词书里");
    }
    static boolean grade(Store.Local store,int book,int id,int expected,int grade,long now){
        return grade(store,book,id,expected,grade,now,0);
    }
    static boolean grade(Store.Local store,int book,int id,int expected,int grade,long now,long elapsed){
        SQLiteDatabase db=store.getWritableDatabase();
        db.beginTransaction();
        try{
            card(store,db,book,id);
            Progress old=new Progress(id,0,0,0);
            try(Cursor c=db.rawQuery("SELECT reviews,streak,due FROM book_progress WHERE book=? AND card=?",args(book,id))){
                if(c.moveToFirst())old=new Progress(id,c.getInt(0),c.getInt(1),c.getLong(2));
            }
            if(old.reviews!=expected)return false;
            boolean missed=grade==2 && expected>0 && WeakWords.afterMiss(db,book,-1,id,now);
            Progress next=rate(old,1,grade,now,missed);
            db.execSQL("INSERT INTO book_progress VALUES(?,?,?,?,?,NULL,?) ON CONFLICT(book,card) DO UPDATE SET "+
                    "reviews=excluded.reviews,streak=excluded.streak,due=excluded.due,early=NULL,"+
                    "wrong=CASE WHEN excluded.wrong=1 THEN 1 WHEN excluded.streak>=2 THEN 0 ELSE wrong END",
                    new Object[]{book,id,next.reviews,next.streak,next.due,grade==0?1:0});
            db.execSQL("INSERT INTO book_reviews VALUES(NULL,?,?,?,?,?,?,?)",new Object[]{
                    book,id,now,Learning.day(now),expected==0?1:0,grade,next.due});
            Album.grade(db,book,next,now);
            StudyTime.record(db,book,expected==0,Learning.day(now),elapsed);
            Priority.clear(db,book,id);
            checkGoal(store,db,book,now);
            db.setTransactionSuccessful();
            return true;
        }finally{db.endTransaction();}
    }
    /** Return the first committed answer, including an empty reveal. A stale daily prompt has no answer. */
    static String submitQuizAnswer(Store.Local store,int book,Quiz.Question question,String quiz,int slot,
                                   String response,Long day,long now){
        if(day!=null && day!=Learning.day(now))return null;
        int id=question.word.id;
        if(answer(store,book,id,quiz,slot,question.kind,response,now))return response;
        return android.database.DatabaseUtils.stringForQuery(store.getReadableDatabase(),
                "SELECT response FROM book_answers WHERE quiz=? AND slot=? AND book=? AND card=?",
                new String[]{quiz,""+slot,""+book,""+id});
    }
    static boolean answer(Store.Local store,int book,int id,String quiz,int slot,int kind,String response,long now){
        SQLiteDatabase db=store.getWritableDatabase();
        db.beginTransaction();
        try{
            Card card=card(store,db,book,id);
            if(longForQuery(db,"SELECT EXISTS(SELECT 1 FROM book_answers WHERE quiz=? AND slot=?)",
                    new String[]{quiz,""+slot})!=0)return false;
            boolean right=kind==Quiz.CHOICE?card.word.equals(response):Quiz.accepts(card,response);
            db.execSQL("INSERT INTO book_answers VALUES(NULL,?,?,?,?,?,?,?,?,?)",new Object[]{
                    book,id,quiz,slot,kind,now,Learning.day(now),right?1:0,response});
            Album.answer(db,book,id,right,Learning.day(now));
            if(right)db.execSQL("UPDATE book_progress SET wrong=0 WHERE book=? AND card=?",new Object[]{book,id});
            else{
                long early=Learning.tomorrow(now);
                SyncStore.deadline(db,quiz,slot,early);
                db.execSQL("UPDATE book_progress SET wrong=1,early=CASE WHEN coalesce(early,due)>? THEN ? ELSE early END "+
                        "WHERE book=? AND card=?",new Object[]{early,early,book,id});
            }
            db.setTransactionSuccessful();
            return true;
        }finally{db.endTransaction();}
    }
}
