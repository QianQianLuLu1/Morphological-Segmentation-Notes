package com.chaiciji.app;

import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import static com.chaiciji.app.Store.*;
import static com.chaiciji.app.Rules.*;

/** A removable request overlays the current interval. Removing it never erases a quiz penalty. */
final class Priority {
    private Priority(){}
    static void install(SQLiteDatabase db){
        db.execSQL("CREATE TABLE priority(book INTEGER NOT NULL CHECK(book BETWEEN 0 AND 4),"+
            "card INTEGER NOT NULL CHECK(card BETWEEN 1 AND 2147483646),mode INTEGER NOT NULL CHECK(mode BETWEEN 0 AND 2),"+
            "at INTEGER NOT NULL CHECK(at>=0),PRIMARY KEY(book,card))");
        db.execSQL("DROP VIEW schedule");
        db.execSQL("CREATE VIEW schedule AS SELECT p.mode,p.card,p.reviews,p.streak,"+
            "CAST(min(coalesce(e.due,p.due),coalesce(q.at,p.due)) AS INTEGER) AS due FROM progress p "+
            "LEFT JOIN early_reviews e USING(mode,card) LEFT JOIN priority q ON q.book=0 AND p.card=q.card AND p.mode=q.mode");
    }
    static void set(Local local,int book,int id,int mode,boolean on,long now){
        WordIndex index=local.catalog.dictionary;
        if(book==0?(id<=0 || id>=local.catalog.byId.length || !local.catalog.byId[id].active):!index.contains(book,id))
            throw new IllegalArgumentException("当前词书缺少这个词");
        SQLiteDatabase db=local.getWritableDatabase();
        if(!on){clear(db,book,id);return;}
        db.execSQL("INSERT OR IGNORE INTO priority VALUES(?,?,CASE WHEN ?=0 THEN "+
            "coalesce((SELECT last_mode FROM word_stats WHERE card=?),?) ELSE 1 END,?)",new Object[]{book,id,book,id,mode,now});
    }
    static void clear(SQLiteDatabase db,int book,int card){
        db.delete("priority","book=? AND card=?",new String[]{""+book,""+card});
    }
    static void read(State s,SQLiteDatabase db){
        try(Cursor c=db.rawQuery("SELECT book,card,mode,at FROM priority ORDER BY at,rowid",null)){
            while(c.moveToNext()){
                int b=c.getInt(0),id=c.getInt(1),m=c.getInt(2);
                Album album=s.album(b);
                if(b==0 && !s.card(id).active)continue;
                album.queued.put(id,m);
                java.util.Map<Integer,Progress> schedule=b==0?s.modes.get(m):s.books.get(b).learned;
                Progress learned=schedule.get(id);
                if(learned!=null && learned.reviews>0)schedule.put(id,learned.ordered(ReviewOrder.MANUAL));
                if(b==0 && !s.learning.words.containsKey(id) && !reserved(s.active,id))
                    s.modes.get(m).putIfAbsent(id,new Progress(id,0,0,c.getLong(3)));
            }
        }
    }
    static boolean reserved(Pack p,int id){
        if(p!=null)for(int i=p.shown;i<p.count;i++)if(p.ids[i]==id)return true;
        return false;
    }
    static Progress first(State s,int mode,int pool){
        Album a=s.album(0);
        if(a==null)return null;
        for(java.util.Map.Entry<Integer,Integer> e:a.queued.entrySet()){
            int id=e.getKey();
            if(mode!=e.getValue() || s.learning.words.containsKey(id) || reserved(s.active,id))continue;
            if(pool==0 || s.card(id).level==LEVELS[pool])return s.modes.get(mode).get(id);
        }
        return null;
    }
}
