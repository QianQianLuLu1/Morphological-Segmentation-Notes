package com.chaiciji.app;

import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import java.util.*;
import static com.chaiciji.app.Rules.*;
import static com.chaiciji.app.Store.*;

/** A card number identifies a dictionary sense. Its owner and rewards always belong to a book. */
final class Album {
    final int book;
    final List<Card> cards;
    final Rewards rewards;
    final Map<Integer,Integer> counts=new LinkedHashMap<>();
    final Map<Integer,Integer> queued=new LinkedHashMap<>();
    private final int[] cet;
    Pack active;
    int packs,draws,stars,bestGoal,goalRun,theme,stage=1;
    boolean dailyDone,goalToday;
    final int[] tiers=new int[4],totals=new int[4];
    Album(State state,int book){
        this.book=book;
        if(book==0){
            cards=Arrays.asList(state.cards);rewards=state.rewards;cet=state.copies;
            active=state.active;packs=state.packCount;draws=state.draws;
            System.arraycopy(state.tiers,0,tiers,0,4);
            System.arraycopy(state.totals,0,totals,0,4);
        }else{
            cards=state.dictionary.books.get(book);rewards=new Rewards();cet=null;
            for(Card c:cards)totals[c.tier]++;
        }
    }
    int copies(int card){
        if(cet!=null)return card>=0 && card<cet.length?cet[card]:0;
        return counts.getOrDefault(card,0);
    }
    int owned(){return cet==null?counts.size():Arrays.stream(tiers).sum();}

    static void install(SQLiteDatabase db){
        db.execSQL("CREATE TABLE book_owned(book INTEGER NOT NULL REFERENCES books(id) CHECK(book BETWEEN 1 AND 4),"+
            "card INTEGER NOT NULL CHECK(card BETWEEN 1 AND 2147483646),copies INTEGER NOT NULL CHECK(copies>0),"+
            "first_at INTEGER NOT NULL CHECK(first_at>=0),learned INTEGER NOT NULL CHECK(learned IN (0,1)),PRIMARY KEY(book,card))");
        db.execSQL("CREATE TABLE book_finishes(book INTEGER NOT NULL,card INTEGER NOT NULL,flash_day INTEGER NOT NULL,"+
            "after_answer INTEGER NOT NULL CHECK(after_answer>=0),hits INTEGER NOT NULL CHECK(hits BETWEEN 0 AND 2),"+
            "gold_day INTEGER,CHECK((hits=2)=(gold_day IS NOT NULL)),PRIMARY KEY(book,card),"+
            "FOREIGN KEY(book,card) REFERENCES book_progress(book,card) ON DELETE CASCADE)");
        db.execSQL("CREATE TABLE book_packs(id INTEGER PRIMARY KEY CHECK(id>0),book INTEGER NOT NULL REFERENCES books(id) "+
            "CHECK(book BETWEEN 1 AND 4),created INTEGER NOT NULL CHECK(created>=0),count INTEGER NOT NULL CHECK(count IN(1,5)),"+
            "shown INTEGER NOT NULL CHECK(shown BETWEEN 0 AND count),closed INTEGER NOT NULL CHECK(closed IN(0,1)))");
        db.execSQL("CREATE UNIQUE INDEX unfinished_book_pack ON book_packs(book) WHERE closed=0");
        db.execSQL("CREATE TABLE book_draws(pack INTEGER NOT NULL REFERENCES book_packs(id),slot INTEGER NOT NULL CHECK(slot BETWEEN 0 AND 4),"+
            "card INTEGER NOT NULL CHECK(card BETWEEN 1 AND 2147483646),shown_at INTEGER CHECK(shown_at>=0),PRIMARY KEY(pack,slot),UNIQUE(pack,card))");
        backfill(db);
    }
    static void backfill(SQLiteDatabase db){
        db.execSQL("INSERT OR IGNORE INTO book_owned SELECT book,card,1,at,1 FROM book_reviews WHERE first=1 AND book<5");
        // Old ledgers lack a shared sequence. Count only answers strictly after the first qualifying pair.
        db.execSQL("WITH ordered AS (SELECT id,book,card,grade,LAG(grade) OVER(PARTITION BY book,card ORDER BY id) AS last "+
            "FROM book_reviews WHERE book<5), earned AS (SELECT MIN(id) AS id FROM ordered WHERE last=2 AND grade=2 GROUP BY book,card) "+
            "INSERT OR IGNORE INTO book_finishes SELECT r.book,r.card,r.day,coalesce((SELECT max(a.id) FROM book_answers a "+
            "WHERE a.book=r.book AND a.card=r.card AND a.at<=r.at),0),0,NULL FROM earned JOIN book_reviews r USING(id)");
        try(Cursor c=db.rawQuery("SELECT a.book,a.card,a.correct,a.day FROM book_answers a JOIN book_finishes f USING(book,card) "+
                "WHERE a.id>f.after_answer ORDER BY a.id",null)){
            while(c.moveToNext())answer(db,c.getInt(0),c.getInt(1),c.getInt(2)==1,c.getLong(3));
        }
    }
    static void grade(SQLiteDatabase db,int book,Progress next,long now){
        if(book>=Books.FIRST_CUSTOM)return;
        if(next.reviews==1)db.execSQL("INSERT OR IGNORE INTO book_owned VALUES(?,?,1,?,1)",new Object[]{book,next.id,now});
        if(next.streak==2)db.execSQL("INSERT OR IGNORE INTO book_finishes VALUES(?,?,?,"+
            "(SELECT coalesce(max(id),0) FROM book_answers WHERE book=? AND card=?),0,NULL)",
            new Object[]{book,next.id,Learning.day(now),book,next.id});
    }
    static void answer(SQLiteDatabase db,int book,int card,boolean right,long day){
        if(book>=Books.FIRST_CUSTOM)return;
        if(right)db.execSQL("UPDATE book_finishes SET hits=hits+1,gold_day=CASE WHEN hits=1 THEN ? END WHERE book=? AND card=? AND hits<2",
            new Object[]{day,book,card});
        else db.execSQL("UPDATE book_finishes SET hits=0 WHERE book=? AND card=? AND hits=1",new Object[]{book,card});
    }
    private static void requireBook(int book){
        if(book<1 || book>=Books.FIRST_CUSTOM)throw new IllegalArgumentException("请选择内置备考词书");
    }
    static List<Pack> history(SQLiteDatabase db,int book,boolean pending){
        requireBook(book);
        List<Pack> result=new ArrayList<>();
        try(Cursor c=db.rawQuery("SELECT p.id,created,count,shown,slot,card FROM book_packs p JOIN book_draws d ON d.pack=p.id "+
            "WHERE book=? "+(pending?"AND closed=0 ":"")+"ORDER BY p.id DESC,slot",new String[]{""+book})){
            Pack last=null;
            while(c.moveToNext()){
                if(last==null || last.id!=c.getLong(0)){
                    last=new Pack(c.getLong(0),c.getLong(1),0,c.getInt(2),c.getInt(3),new int[c.getInt(2)]);
                    result.add(last);
                }
                last.ids[c.getInt(4)]=c.getInt(5);
            }
        }
        return result;
    }
    static void open(Local store,int book,int count){
        requireBook(book);
        SQLiteDatabase db=store.getWritableDatabase();
        db.beginTransaction();
        try{
            if(history(db,book,true).isEmpty()){
                Set<Integer> owned=new HashSet<>();
                try(Cursor c=db.rawQuery("SELECT card FROM book_owned WHERE book=?",new String[]{""+book})){
                    while(c.moveToNext())owned.add(c.getInt(0));
                }
                int[] ids=draw(store.catalog.dictionary.books.get(book),id->owned.contains(id)?1:0,0,count,new Random());
                android.content.ContentValues values=new android.content.ContentValues();
                values.put("book",book);values.put("created",System.currentTimeMillis());values.put("count",count);
                values.put("shown",0);values.put("closed",0);
                long pack=db.insertOrThrow("book_packs",null,values);
                for(int i=0;i<count;i++)db.execSQL("INSERT INTO book_draws VALUES(?,?,?,NULL)",new Object[]{pack,i,ids[i]});
                reveal(db,book,pack,0,ids[0]);
            }
            db.setTransactionSuccessful();
        }finally{db.endTransaction();}
    }
    private static void reveal(SQLiteDatabase db,int book,long pack,int slot,int card){
        long now=System.currentTimeMillis();
        db.execSQL("UPDATE book_draws SET shown_at=? WHERE pack=? AND slot=?",new Object[]{now,pack,slot});
        db.execSQL("UPDATE book_packs SET shown=shown+1 WHERE id=?",new Object[]{pack});
        db.execSQL("INSERT INTO book_owned VALUES(?,?,1,?,0) ON CONFLICT(book,card) DO UPDATE SET copies=copies+1",new Object[]{book,card,now});
    }
    static void advance(Local store,int book,long id,int shown){
        SQLiteDatabase db=store.getWritableDatabase();
        db.beginTransaction();
        try{
            for(Pack p:history(db,book,true))if(p.id==id && p.shown==shown){
                if(shown==p.count)db.execSQL("UPDATE book_packs SET closed=1 WHERE id=?",new Object[]{id});
                else reveal(db,book,id,shown,p.ids[shown]);
            }
            db.setTransactionSuccessful();
        }finally{db.endTransaction();}
    }
    static void read(State state,SQLiteDatabase db){
        long today=state.learning.date;
        state.album(0);
        try(Cursor c=db.rawQuery("SELECT book,COUNT(*) FROM book_packs GROUP BY book",null)){
            while(c.moveToNext())state.album(c.getInt(0)).packs=c.getInt(1);
        }
        for(int b=1;b<=4;b++){
            Album a=state.album(b);
            for(Pack p:history(db,b,true))a.active=p;
            state.books.get(b).album=a;
        }
        try(Cursor c=db.rawQuery("SELECT book,card,copies FROM book_owned ORDER BY first_at,rowid",null)){
            while(c.moveToNext()){
                Album a=state.album(c.getInt(0));int id=c.getInt(1);
                a.counts.put(id,c.getInt(2));a.tiers[state.word(id).tier]++;a.rewards.owned++;
                a.draws+=c.getInt(2);
            }
        }
        try(Cursor c=db.rawQuery("SELECT book,card,flash_day,hits,gold_day FROM book_finishes",null)){
            while(c.moveToNext())state.album(c.getInt(0)).rewards.observe(c.getInt(1),c.getLong(2),
                    c.getInt(3),c.getLong(4),today);
        }
        try(Cursor c=db.rawQuery("SELECT DISTINCT book,day FROM book_reviews WHERE book<5 ORDER BY book,day",null)){
            int prev=0,run=0;long last=0;
            while(c.moveToNext()){
                int book=c.getInt(0);long date=c.getLong(1);
                run=prev==book && date==last+1?run+1:1;prev=book;last=date;
                Rewards r=state.album(book).rewards;r.longest=Math.max(run,r.longest);
            }
        }
    }
}
