package com.chaiciji.app;

import android.database.sqlite.SQLiteDatabase;
import java.io.IOException;
import java.util.*;
import static com.chaiciji.app.SyncLog.*;
import static com.chaiciji.app.SyncLog.Kind.*;
import static com.chaiciji.app.Rules.*;

/** Replay the original local dates. Current device time is never used to grant credit. */
final class SyncTimeline {
    private record Slot(int book,int card,int mode) {}
    private record Word(int book,int card) {}
    private record Event(long at,int order,Row row) {}
    private final List<Event> events=new ArrayList<>();
    private final Map<Slot,Progress> progress=new HashMap<>();
    private final Map<Slot,Long> misses=new HashMap<>();
    private final Map<Integer,Learning.Word> words=new HashMap<>();
    private final Map<Word,Long> latest=new HashMap<>();
    private final SyncReplay owner;
    private final SQLiteDatabase db;
    SyncTimeline(SyncReplay owner){this.owner=owner;db=owner.db;}
    void add(Row r)throws IOException{
        switch(r.key().kind()){
            case REVIEW -> {r.size(5);events.add(new Event(r.time(2),0,r));}
            case ANSWER -> {r.size(8);events.add(new Event(r.time(3),1,r));}
            case REMOVE -> {r.size(1);events.add(new Event(r.time(0),2,r));}
            default -> throw invalid();
        }
    }
    boolean gradedSince(int book,int card,long since){
        return latest.getOrDefault(new Word(book,card),-1L)>since;
    }
    void play()throws IOException{
        events.sort(Comparator.comparingLong(Event::at).thenComparingInt(Event::order)
                .thenComparing(e->e.row.key().text()));
        for(Event e:events){
            if(e.at<0 || e.at>Long.MAX_VALUE-61L*86_400_000)throw invalid();
            Row r=e.row;
            if(e.order==2){dismiss(Integer.parseInt(r.key().id()),e.at);continue;}
            Slot s=new Slot(owner.book(r.key()),owner.card(r.key(),r.get(0)),r.number(1));
            if(s.mode<0||s.mode>2||s.book!=0 && s.mode!=1)throw invalid();
            if(e.order==0)rate(s,e.at,r);else answer(s,e.at,r);
        }
    }
    private void rate(Slot s,long at,Row r)throws IOException{
        int b=s.book,c=s.card,m=s.mode,grade=r.number(4);long day=r.time(3);
        Progress old=progress.getOrDefault(s,new Progress(c,0,0,0));
        Long missed=misses.remove(s);
        Progress next=Rules.rate(old,m,grade,at,missed!=null && missed<=day && day-missed<=6);
        progress.put(s,next);latest.put(new Word(b,c),at);
        if(b==0){
            db.execSQL("UPDATE progress SET reviews=?,streak=?,due=? WHERE mode=? AND card=?",
                    new Object[]{next.reviews,next.streak,next.due,m,c});
            db.execSQL("DELETE FROM early_reviews WHERE mode=? AND card=?",new Object[]{m,c});
            db.execSQL("INSERT INTO reviews VALUES(NULL,?,?,?,?,?)",new Object[]{c,m,at,grade,next.due});
            db.execSQL("INSERT INTO sync_refs VALUES('r',last_insert_rowid(),?)",new Object[]{r.key().id()});
            Learning.Word prior=words.get(c);
            db.execSQL("INSERT INTO review_info VALUES((SELECT max(id) FROM reviews),?,?,?)",
                    new Object[]{day,prior==null?1:0,old.reviews==0?1:0});
            Learning.Word value=Learning.rating(prior,m,grade,at);
            save(c,value);
            if(value.remembered==2)Rewards.flash(db,c,day);
        }else{
            db.execSQL("INSERT INTO book_progress VALUES(?,?,?,?,?,NULL,?) ON CONFLICT(book,card) DO UPDATE SET "+
                    "reviews=excluded.reviews,streak=excluded.streak,due=excluded.due,early=NULL,"+
                    "wrong=CASE WHEN excluded.wrong=1 THEN 1 WHEN excluded.streak>=2 THEN 0 ELSE wrong END",
                    new Object[]{b,c,next.reviews,next.streak,next.due,grade==0?1:0});
            db.execSQL("INSERT INTO book_reviews VALUES(NULL,?,?,?,?,?,?,?)",
                    new Object[]{b,c,at,day,old.reviews==0?1:0,grade,next.due});
            db.execSQL("INSERT INTO sync_refs VALUES('s',last_insert_rowid(),?)",new Object[]{r.key().id()});
            if(b>=5)return;
            if(old.reviews==0)db.execSQL("INSERT INTO book_owned VALUES(?,?,1,?,1) ON CONFLICT(book,card) DO UPDATE SET "+
                    "copies=copies+1,first_at=excluded.first_at,learned=1 WHERE first_at>excluded.first_at",new Object[]{b,c,at});
            if(next.streak==2)db.execSQL("INSERT OR IGNORE INTO book_finishes VALUES(?,?,?,"+
                    "(SELECT coalesce(max(id),0) FROM book_answers WHERE book=? AND card=?),0,NULL)",new Object[]{b,c,day,b,c});
        }
    }
    private void save(int card,Learning.Word w){words.put(card,w);Learning.put(db,card,w);}
    private void dismiss(int card,long at){
        Learning.Word w=words.get(card);
        if(w!=null && w.active)save(card,new Learning.Word(w.mode,w.remembered,0,w.errors,w.lastError,false,0));
        if(at>=0)db.execSQL("INSERT OR REPLACE INTO sync_removals VALUES(?,?)",new Object[]{card,at});
    }
    private void answer(Slot s,long at,Row r)throws IOException{
        String id=r.key().id();int dot=id.lastIndexOf('.');
        if(dot!=36)throw invalid();
        String uid=id.substring(0,dot);int slot=Integer.parseInt(id.substring(dot+1));
        int b=s.book,c=s.card,m=s.mode,kind=r.number(2),correct=r.number(5);
        boolean right=correct==1;
        long day=r.time(4);
        if(!progress.containsKey(s))throw invalid();
        // Old archives lack a time zone. New events carry the original device's next midnight.
        Long recorded=r.nullable(7);
        long early=0;
        if(right)misses.remove(s);
        else{
            misses.put(s,day);
            early=recorded==null?Learning.tomorrow(at):recorded;
            if(early<=at||early-at>172_800_000)throw invalid();
            SyncStore.deadline(db,uid,slot,early);
        }
        if(b==0){
            db.execSQL("INSERT INTO answers VALUES(?,?,?,?,?,?,?,?,?)",new Object[]{uid,slot,c,m,kind,at,day,correct,r.get(6)});
            Rewards.answer(db,c,right,day);
            Learning.Word w=words.get(c);
            if(!right){
                if(early<progress.get(s).due)db.execSQL("INSERT INTO early_reviews VALUES(?,?,?,?,?) "+
                        "ON CONFLICT(mode,card) DO UPDATE SET due=excluded.due,quiz=excluded.quiz,slot=excluded.slot "+
                        "WHERE excluded.due<early_reviews.due",new Object[]{m,c,early,uid,slot});
                save(c,new Learning.Word(w.mode,w.remembered,w.forgotten,w.errors+1,at,true,0));
            }else if(w.active){
                if(w.correct==1)dismiss(c,-1);
                else save(c,new Learning.Word(w.mode,w.remembered,w.forgotten,w.errors,w.lastError,true,1));
            }
        }else{
            db.execSQL("INSERT INTO book_answers VALUES(NULL,?,?,?,?,?,?,?,?,?)",new Object[]{b,c,uid,slot,kind,at,day,correct,r.get(6)});
            Album.answer(db,b,c,right,day);
            if(right)db.execSQL("UPDATE book_progress SET wrong=0 WHERE book=? AND card=?",new Object[]{b,c});
            else db.execSQL("UPDATE book_progress SET wrong=1,early=CASE WHEN coalesce(early,due)>? THEN ? ELSE early END "+
                    "WHERE book=? AND card=?",new Object[]{early,early,b,c});
        }
    }
}
