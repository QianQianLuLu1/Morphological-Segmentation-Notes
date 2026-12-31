package com.chaiciji.app;

import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import java.util.List;
import java.util.Map;
import static android.database.DatabaseUtils.longForQuery;
import static com.chaiciji.app.Store.*;
import static com.chaiciji.app.Rules.*;

/** A removable request overlays the current interval. Removing it never erases a quiz penalty. */
final class Priority {
    private Priority(){}
    record Request(int mode,long at) {}
    static void install(SQLiteDatabase db){
        db.execSQL("CREATE TABLE priority(book INTEGER NOT NULL CHECK(book BETWEEN 0 AND 4),"+
            "card INTEGER NOT NULL CHECK(card BETWEEN 1 AND 2147483646),mode INTEGER NOT NULL CHECK(mode BETWEEN 0 AND 2),"+
            "at INTEGER NOT NULL CHECK(at>=0),PRIMARY KEY(book,card))");
        db.execSQL("DROP VIEW schedule");
        db.execSQL("CREATE VIEW schedule AS SELECT p.mode,p.card,p.reviews,p.streak,"+
            "CAST(min(coalesce(e.due,p.due),coalesce(q.at,p.due)) AS INTEGER) AS due FROM progress p "+
            "LEFT JOIN early_reviews e USING(mode,card) LEFT JOIN priority q ON q.book=0 AND p.card=q.card AND p.mode=q.mode");
    }
    // book_terms.id is unique across all custom books. Use its positive key
    // on disk and preserve insertion order for requests made in one batch.
    static void installCustom(SQLiteDatabase db){
        db.execSQL("CREATE TABLE custom_priority(term INTEGER NOT NULL UNIQUE REFERENCES book_terms(id) ON DELETE CASCADE,"+
                "at INTEGER NOT NULL CHECK(at>=0))");
    }
    static void set(Local local,int book,int id,int mode,boolean on,long now){
        SQLiteDatabase db=local.getWritableDatabase();
        if(book>=Books.FIRST_CUSTOM){
            if(id>=0 || longForQuery(db,"SELECT COUNT(*) FROM book_terms WHERE book=? AND id=?",
                    new String[]{""+book,Long.toString(-(long)id)})!=1)
                throw new IllegalArgumentException("当前词书缺少这个词");
            if(on)db.execSQL("INSERT INTO custom_priority(term,at) VALUES(?,?) ON CONFLICT(term) DO NOTHING",
                    new Object[]{-id,now});
            else clear(db,book,id);
            return;
        }
        WordIndex index=local.catalog.dictionary;
        if(book==0?(id<=0 || id>=local.catalog.byId.length || !local.catalog.byId[id].active):!index.contains(book,id))
            throw new IllegalArgumentException("当前词书缺少这个词");
        if(!on){clear(db,book,id);return;}
        db.execSQL("INSERT OR IGNORE INTO priority VALUES(?,?,CASE WHEN ?=0 THEN "+
            "coalesce((SELECT last_mode FROM word_stats WHERE card=?),?) ELSE 1 END,?)",new Object[]{book,id,book,id,mode,now});
    }
    static void clear(SQLiteDatabase db,int book,int card){
        clear(db,book,card,null);
    }
    private static void clear(SQLiteDatabase db,int book,int card,Long addedAt){
        boolean custom=book>=Books.FIRST_CUSTOM;
        String where=custom?"term=(SELECT id FROM book_terms WHERE book=? AND id=?)":"book=? AND card=?";
        String key=Long.toString(custom?-(long)card:card);
        if(addedAt!=null)where+=" AND at=?";
        db.delete(custom?"custom_priority":"priority",where,addedAt==null?new String[]{""+book,key}:
                new String[]{""+book,key,addedAt.toString()});
    }
    static void batch(Local local,List<ReviewBatch.Word> words,int mode,long at,boolean add){
        SQLiteDatabase db=local.getWritableDatabase();
        db.beginTransaction();
        try{
            for(ReviewBatch.Word w:words){
                if(add)set(local,w.book(),w.card(),mode,true,at);
                else clear(db,w.book(),w.card(),at);
            }
            db.setTransactionSuccessful();
        }finally{db.endTransaction();}
    }
    static void read(State s,SQLiteDatabase db){
        try(Cursor c=db.rawQuery("SELECT book,card,mode,at FROM priority ORDER BY at,rowid",null)){
            while(c.moveToNext()){
                int b=c.getInt(0),id=c.getInt(1),m=c.getInt(2);
                Album album=s.album(b);
                if(b==0 && !s.card(id).active)continue;
                album.queued.put(id,new Request(m,c.getLong(3)));
                java.util.Map<Integer,Progress> schedule=b==0?s.modes.get(m):s.books.get(b).learned;
                Progress learned=schedule.get(id);
                if(learned!=null && learned.reviews>0)schedule.put(id,learned.ordered(ReviewOrder.MANUAL));
                if(b==0 && !s.learning.words.containsKey(id) && !reserved(s.active,id))
                    s.modes.get(m).putIfAbsent(id,new Progress(id,0,0,c.getLong(3)));
            }
        }
    }
    static boolean reserved(Pack p,int id){
        return p!=null && id>0 && p.hidden().get(id);
    }
    static Progress first(State s,int mode,int pool){
        Album a=s.album(0);
        if(a==null)return null;
        for(Map.Entry<Integer,Request> e:a.queued.entrySet()){
            int id=e.getKey();
            if(mode!=e.getValue().mode() || s.learning.words.containsKey(id) || reserved(s.active,id))continue;
            if(pool==0 || s.card(id).level==LEVELS[pool])return s.modes.get(mode).get(id);
        }
        return null;
    }
}
