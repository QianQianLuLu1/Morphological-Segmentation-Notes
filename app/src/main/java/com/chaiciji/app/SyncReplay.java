package com.chaiciji.app;

import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import java.io.IOException;
import java.util.*;
import static android.database.DatabaseUtils.longForQuery;
import static com.chaiciji.app.SyncLog.*;
import static com.chaiciji.app.SyncLog.Kind.*;

/** Rebuild the selected projection in the caller's transaction. The archive validator
 * checks the whole result, including rewards and cross-table constraints, before commit. */
final class SyncReplay {
    private final Store.Local store;
    final SQLiteDatabase db;
    private final boolean custom;
    private final Map<String,Long> byId=new HashMap<>(),max=new HashMap<>();
    private final Map<String,String> termBooks=new HashMap<>();
    private final EnumMap<Kind,List<Row>> data=new EnumMap<>(Kind.class);
    private final SyncTimeline timeline;
    SyncReplay(Store.Local store,boolean custom,Collection<Row> rows)throws IOException{
        this.store=store;this.custom=custom;
        db=store.getWritableDatabase();
        for(Row r:rows){
            Key k=r.key();
            if(k.custom() && (!custom || !EnumSet.of(BOOK,TERM,PLAN,REVIEW,ANSWER,CHECKIN,QUEUE).contains(k.kind())))
                throw invalid();
            data.computeIfAbsent(k.kind(),unused->new ArrayList<>()).add(r);
        }
        timeline=new SyncTimeline(this);
    }
    private List<Row> all(Kind kind){return data.getOrDefault(kind,Collections.emptyList());}
    private void clear(){
        // Preserve unshared custom ledgers and their IDs, even if they overlap a remote device's rowids.
        db.execSQL("DELETE FROM sync_refs WHERE kind='r' OR (kind='s' AND local IN "+
                "(SELECT id FROM book_reviews"+(custom?"":" WHERE book<5")+"))");
        for(String table:new String[]{"early_reviews","answers","quizzes","daily_questions","daily_rounds","finishes",
                "review_info","reviews","word_stats","progress","collection","draws","auto_packs","packs","achievements",
                "exam_plan","book_themes","play_questions","play_rounds","book_goal_days","priority","book_draws",
                "book_packs","book_finishes","book_owned","sync_removals"})db.delete(table,null,null);
        db.delete("book_progress",custom?null:"book<5",null);
        db.delete("book_days",custom?null:"book<5",null);
        if(custom)db.delete("books","id>=5",null);
        try(Cursor c=db.rawQuery("SELECT kind,local,gid FROM sync_refs",null)){
            while(c.moveToNext()){
                String k=c.getString(0);
                byId.put(k+c.getString(2),c.getLong(1));
                max.merge(k,c.getLong(1),Math::max);
            }
        }
        // Deleted AUTOINCREMENT IDs must never identify a different notebook on this device.
        try(Cursor c=db.rawQuery("SELECT name,seq FROM sqlite_sequence WHERE name IN ('books','book_terms')",null)){
            while(c.moveToNext())max.merge("books".equals(c.getString(0))?"b":"t",c.getLong(1),Math::max);
        }
    }
    private long local(String kind,String gid)throws IOException{
        if(!valid(gid))throw invalid();
        Long prior=byId.get(kind+gid);
        if(prior!=null)return prior;
        long id=max.getOrDefault(kind,"b".equals(kind)?4L:0L)+1;
        if(id<1 || id>2147483646L)throw invalid();
        db.execSQL("INSERT INTO sync_refs VALUES(?,?,?)",new Object[]{kind,id,gid});
        byId.put(kind+gid,id);max.put(kind,id);
        return id;
    }
    int book(Key k)throws IOException{return k.custom()?(int)local("b",k.book()):Integer.parseInt(k.book());}
    int card(Key key,String value)throws IOException{
        if(key.custom()){
            if(!key.book().equals(termBooks.get(value)))throw invalid();
            return -(int)local("t",value);
        }
        int card=Integer.parseInt(value);
        if(card<=0)throw invalid();
        return card;
    }
    private void notebooks()throws IOException{
        for(Row r:all(BOOK)){
            r.size(1);
            if(!r.key().custom()||!"name".equals(r.key().id()))throw invalid();
            db.execSQL("INSERT INTO books(id,name) VALUES(?,?)",new Object[]{book(r.key()),Notebooks.name(r.get(0))});
        }
        for(Row r:all(TERM)){
            r.size(3);Key k=r.key();
            if(!k.custom() || termBooks.put(k.id(),k.book())!=null)throw invalid();
            BookImport.Entry item=new BookImport.Entry(r.get(0),r.get(1),r.number(2));
            db.execSQL("INSERT INTO book_terms VALUES(?,?,?,?,?,?)",new Object[]{
                    local("t",k.id()),book(k),item.word,item.norm,item.meaning,item.ref});
        }
        for(Row r:all(PLAN)){
            r.size(4);
            int b=book(r.key());
            if(b==0){
                db.execSQL("UPDATE goals SET target=? WHERE id=1",new Object[]{r.number(0)});
                if(r.nullable(2)!=null)db.execSQL("INSERT INTO exam_plan VALUES(1,?,?,?)",
                        new Object[]{r.number(1),r.time(2),r.number(3)});
            }else db.execSQL("UPDATE books SET target=?,exam=?,reserve=? WHERE id=?",
                    new Object[]{r.number(0),r.nullable(2),r.number(3),b});
        }
    }
    private void packs()throws IOException{
        for(Row r:all(PACK)){
            int count=(r.values().size()-5)/3;
            if(count!=1 && count!=5)throw invalid();
            r.size(5+3*count);
            int b=book(r.key());
            long id=local(b==0?"p":"x",r.key().id());
            if(b==0){
                db.execSQL("INSERT INTO packs VALUES(?,?,?,?,?,?)",new Object[]{id,r.time(0),r.number(1),count,r.number(2),r.number(3)});
                if(r.number(4)==1)db.execSQL("INSERT INTO auto_packs VALUES(?)",new Object[]{id});
            }else db.execSQL("INSERT INTO book_packs VALUES(?,?,?,?,?,?)",
                    new Object[]{id,b,r.time(0),count,r.number(2),r.number(3)});
            for(int i=0;i<count;i++){
                int j=5+i*3;
                int card=r.number(j);Long shown=r.nullable(j+2);
                if(b==0)db.execSQL("INSERT INTO draws VALUES(?,?,?,?,?)",new Object[]{id,i,card,r.nullable(j+1),shown});
                else db.execSQL("INSERT INTO book_draws VALUES(?,?,?,?)",new Object[]{id,i,card,shown});
            }
        }
        db.execSQL("INSERT INTO collection SELECT card,count(*),min(shown_at) FROM draws WHERE shown_at IS NOT NULL GROUP BY card");
        db.execSQL("INSERT INTO book_owned SELECT book,card,count(*),min(shown_at),0 FROM book_draws d "+
                "JOIN book_packs p ON d.pack=p.id WHERE shown_at IS NOT NULL GROUP BY book,card");
        for(Row r:all(ENROLL)){
            r.size(3);
            db.execSQL("INSERT INTO progress(mode,card,due) VALUES(?,?,?)",new Object[]{r.number(1),r.number(0),r.time(2)});
        }
    }
    private void questions()throws IOException{
        for(Row r:all(QUIZ)){
            r.size(5);
            db.execSQL("INSERT INTO quizzes VALUES(?,?,?,?,?,?)",new Object[]{r.key().id(),r.time(0),r.number(1),
                    r.number(2),r.number(3),r.number(4)});
        }
        for(Row r:all(DAILY)){
            int size=(r.values().size()-3)/4;
            if(size<1 || size>5)throw invalid();
            r.size(3+size*4);
            long day=Long.parseLong(r.key().id());
            db.execSQL("INSERT INTO daily_rounds VALUES(?,?,?,?)",new Object[]{day,r.get(0),r.time(1),r.number(2)});
            for(int i=0;i<size;i++){
                int q=3+i*4;
                db.execSQL("INSERT INTO daily_questions VALUES(?,?,?,?,?,?)",new Object[]{
                        day,i,r.number(q),r.number(q+1),r.number(q+2),r.get(q+3)});
            }
        }
        for(Row r:all(GAME)){
            int size=(r.values().size()-7)/12;
            if(size<1 || size>5)throw invalid();
            r.size(7+size*12);
            int b=book(r.key());String uid=r.get(0);
            db.execSQL("INSERT INTO play_rounds VALUES(?,?,?,?,?,?,?)",new Object[]{
                    uid,b,r.number(1),r.time(6),r.time(2),r.number(3),r.number(4)});
            boolean first=true;
            for(int i=0;i<size;i++){
                int j=7+12*i;
                db.execSQL("INSERT INTO play_questions VALUES(?,?,?,?,?,?,?,?)",new Object[]{uid,i,r.number(j),
                        r.number(j+1),r.number(j+2),r.get(j+3),r.number(j+4),r.get(j+5)});
                if(r.get(j+7).isEmpty())continue;
                if(first && b==0)db.execSQL("INSERT INTO quizzes VALUES(?,?,2,-1,?,0)",new Object[]{uid,r.time(2),size});
                first=false;
                timeline.add(new Row(new Key(ANSWER,r.key().book(),uid+"."+i),Arrays.asList(
                        r.get(j),r.get(j+6),r.get(j+1),r.get(j+7),r.get(j+8),r.get(j+9),r.get(j+10),r.get(j+11))));
            }
        }
    }
    private void plans()throws IOException{
        for(Row r:all(QUEUE)){
            r.size(2);int b=book(r.key()),id=card(r.key(),r.key().id());
            if(timeline.gradedSince(b,id,r.time(1)))continue;
            if(b>=5)db.execSQL("INSERT INTO custom_priority VALUES(?,?)",new Object[]{-id,r.time(1)});
            else db.execSQL("INSERT INTO priority VALUES(?,?,?,?)",new Object[]{b,id,r.number(0),r.time(1)});
        }
        for(Row r:all(THEME)){
            r.size(1);
            db.execSQL("INSERT INTO book_themes VALUES(?,?)",new Object[]{book(r.key()),r.number(0)});
        }
        for(Row r:all(GOAL)){
            r.size(1);Games.achieve(db,book(r.key()),Long.parseLong(r.key().id()));
        }
        List<Row> checks=new ArrayList<>(all(CHECKIN));
        checks.sort(Comparator.comparingLong(r->r.time(1)));
        for(Row r:checks){
            r.size(2);long day=Long.parseLong(r.key().id());int b=book(r.key());
            if(longForQuery(db,"SELECT count(*) FROM checkins WHERE day=?",new String[]{""+day})!=0)continue;
            if(b==0)db.execSQL("INSERT INTO achievements VALUES(?,?,?)",new Object[]{day,r.number(0),r.time(1)});
            else db.execSQL("INSERT INTO book_days VALUES(?,?,?,?)",new Object[]{day,b,r.number(0),r.time(1)});
        }
        // A private book may have supplied the shared day's original check-in. Retain only
        // the public book's earned day and its own study timestamp, never the private title.
        db.execSQL("INSERT INTO achievements SELECT g.day,0,max(r.at) FROM book_goal_days g JOIN review_info i USING(day) "+
                "JOIN reviews r ON r.id=i.review WHERE g.book=0 AND g.day NOT IN (SELECT day FROM checkins) GROUP BY g.day");
        db.execSQL("INSERT INTO book_days SELECT day,min(book),0,max(at) FROM book_goal_days JOIN book_reviews USING(book,day) "+
                "WHERE day NOT IN (SELECT day FROM checkins) GROUP BY day");
    }
    void apply()throws IOException{
        clear();notebooks();packs();questions();
        for(Kind kind:new Kind[]{REVIEW,ANSWER,REMOVE})for(Row r:all(kind))timeline.add(r);
        timeline.play();
        plans();
        StudyTime.cleanup(db);
        Backup.validateMerged(db,store.catalog);
    }
}
