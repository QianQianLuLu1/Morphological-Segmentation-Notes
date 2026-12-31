package com.chaiciji.app;

import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import java.io.IOException;
import java.util.*;
import static com.chaiciji.app.SyncLog.*;
import static com.chaiciji.app.SyncLog.Kind.*;

/** Projects the 33 business tables into independently mergeable records. A pack or a
 * challenge and its slots are one unit. Derived counts and local rowids never travel. */
final class SyncRows {
    private final SQLiteDatabase db;
    private final boolean custom;
    private final String device;
    private final Map<Key,Row> rows=new LinkedHashMap<>();
    private final Map<String,String> references=new HashMap<>();
    private final Map<String,Integer> occurrences=new HashMap<>();
    private SyncRows(SQLiteDatabase db,boolean custom){
        this.db=db;this.custom=custom;
        device=android.database.DatabaseUtils.stringForQuery(db,"SELECT device FROM sync_meta",null);
    }
    static Map<Key,Row> capture(SQLiteDatabase db,boolean custom)throws IOException{
        SyncRows s=new SyncRows(db,custom);
        try(Cursor c=db.rawQuery("SELECT kind,local,gid FROM sync_refs",null)){
            while(c.moveToNext())s.references.put(c.getString(0)+c.getLong(1),c.getString(2));
        }
        s.books();s.packs(true);s.packs(false);s.history();s.games();
        return s.rows;
    }
    private String ref(String kind,long id,String signature){
        String k=kind+id;
        String gid=references.get(k);
        if(signature!=null)signature+="/"+occurrences.merge(signature,1,Integer::sum);
        if(gid==null){
            // Pre-link histories copied through a .ccj must still deduplicate on first contact.
            // Never conflate unrelated notebooks just because they happen to have the same name.
            gid=signature==null?stable(device+"/"+kind+"/"+id):stable(kind+"/"+signature);
            db.execSQL("INSERT INTO sync_refs VALUES(?,?,?)",new Object[]{kind,id,gid});
            references.put(k,gid);
        }
        return gid;
    }
    private String book(int book){return book<5?""+book:ref("b",book,null);}
    private String word(int card){return card>0?""+card:ref("t",-(long)card,null);}
    private void put(Kind kind,String book,String id,List<String> values)throws IOException{
        Key k=new Key(kind,book,id);
        if((k.custom() && !custom)||rows.size()>=LIMIT || rows.put(k,new Row(k,values))!=null)throw invalid();
    }
    private static ArrayList<String> fields(Cursor c,int start,int end){
        ArrayList<String> values=new ArrayList<>();
        for(int i=start;i<end;i++)values.add(c.isNull(i)?"":c.getString(i));
        return values;
    }
    private void books()throws IOException{
        try(Cursor c=db.rawQuery("SELECT target,coalesce(pool,0),exam,coalesce(reserve,0) FROM goals LEFT JOIN exam_plan USING(id)",null)){
            if(!c.moveToFirst())throw invalid();
            put(PLAN,"0","plan",fields(c,0,4));
        }
        try(Cursor c=db.rawQuery("SELECT id,name,target,0,exam,reserve FROM books "+(custom?"":"WHERE id<5 ")+"ORDER BY id",null)){
            while(c.moveToNext()){
                String b=book(c.getInt(0));
                if(c.getInt(0)>=5)put(BOOK,b,"name",fields(c,1,2));
                put(PLAN,b,"plan",fields(c,2,6));
            }
        }
        if(custom){
            try(Cursor c=db.rawQuery("SELECT t.book,t.id,t.word,t.meaning,t.ref,q.at FROM book_terms t "+
                    "LEFT JOIN custom_priority q ON q.term=t.id ORDER BY t.id",null)){
                while(c.moveToNext()){
                    String b=book(c.getInt(0)),id=word(-c.getInt(1));
                    put(TERM,b,id,fields(c,2,5));
                    if(!c.isNull(5))put(QUEUE,b,id,Arrays.asList("1",c.getString(5)));
                }
            }
        }
        try(Cursor c=db.rawQuery("SELECT book,card,mode,at FROM priority ORDER BY at,rowid",null)){
            while(c.moveToNext())put(QUEUE,c.getString(0),c.getString(1),fields(c,2,4));
        }
        try(Cursor c=db.rawQuery("SELECT book,theme FROM book_themes",null)){
            while(c.moveToNext())put(THEME,c.getString(0),"theme",fields(c,1,2));
        }
        try(Cursor c=db.rawQuery("SELECT card,at FROM sync_removals",null)){
            while(c.moveToNext())put(REMOVE,"0",c.getString(0),fields(c,1,2));
        }
        try(Cursor c=db.rawQuery("SELECT 0,day,target,at FROM achievements UNION ALL SELECT book,day,target,at FROM book_days"+
                (custom?"":" WHERE book<5"),null)){
            while(c.moveToNext())put(CHECKIN,book(c.getInt(0)),c.getString(1),fields(c,2,4));
        }
        // Another book may own the global check-in, including a private book left out of the export.
        try(Cursor c=db.rawQuery("SELECT book,day FROM book_goal_days",null)){
            while(c.moveToNext())put(GOAL,c.getString(0),c.getString(1),Collections.singletonList("1"));
        }
    }
    private void packs(boolean cet)throws IOException{
        String query=cet?"SELECT p.id,0,created,pool,shown,closed,a.pack IS NOT NULL,d.card,d.mode,d.shown_at FROM packs p "+
                "JOIN draws d ON p.id=d.pack LEFT JOIN auto_packs a ON a.pack=p.id":
                "SELECT p.id,book,created,0,shown,closed,0,d.card,NULL,d.shown_at FROM book_packs p JOIN book_draws d ON p.id=d.pack";
        try(Cursor c=db.rawQuery(query+" ORDER BY p.id,d.slot",null)){
            while(c.moveToNext()){
                long id=c.getLong(0);
                String b=c.getString(1);
                List<String> values=fields(c,2,7);
                StringBuilder signature=new StringBuilder(b+"/"+c.getString(2)+"/"+c.getString(3));
                do{
                    signature.append('/').append(c.getString(7));
                    values.addAll(fields(c,7,10));
                }while(c.moveToNext() && c.getLong(0)==id);
                put(PACK,b,ref(cet?"p":"x",id,signature.toString()),values);
                if(c.isAfterLast())break;
                c.moveToPrevious();
            }
        }
    }
    private void history()throws IOException{
        // A mode can be enrolled from the album without an associated review.
        try(Cursor c=db.rawQuery("SELECT card,mode,CASE WHEN reviews=0 THEN due ELSE 0 END FROM progress",null)){
            while(c.moveToNext())put(ENROLL,"0",c.getString(0)+"."+c.getString(1),fields(c,0,3));
        }
        String books=custom?"":" WHERE book<5";
        try(Cursor c=db.rawQuery("SELECT r.id,0 AS book,card,mode,at,day,grade FROM reviews r JOIN review_info i ON r.id=i.review "+
                "UNION ALL SELECT id,book,card,1,at,day,grade FROM book_reviews"+books+" ORDER BY 2,1",null)){
            while(c.moveToNext()){
                String b=book(c.getInt(1)),card=word(c.getInt(2));
                ArrayList<String> v=fields(c,3,7);v.add(0,card);
                String key=ref(c.getInt(1)==0?"r":"s",c.getLong(0),b+"/"+String.join("/",v));
                put(REVIEW,b,key,v);
            }
        }
        try(Cursor c=db.rawQuery("SELECT id,started,kind,scope,total,wrong_only FROM quizzes "+
                "WHERE NOT EXISTS(SELECT 1 FROM play_rounds WHERE uid=quizzes.id)",null)){
            while(c.moveToNext())put(QUIZ,"0",c.getString(0),fields(c,1,6));
        }
        try(Cursor c=db.rawQuery("SELECT a.*,d.due FROM (SELECT 0,quiz,slot,card,mode,kind,at,day,correct,response FROM answers "+
                "WHERE NOT EXISTS(SELECT 1 FROM play_rounds WHERE uid=quiz) UNION ALL "+
                "SELECT book,quiz,slot,card,1,kind,at,day,correct,response FROM book_answers "+
                "WHERE NOT EXISTS(SELECT 1 FROM play_rounds WHERE uid=quiz)"+(custom?"":" AND book<5")+
                ") a LEFT JOIN sync_deadlines d USING(quiz,slot)",null)){
            while(c.moveToNext()){
                List<String> v=fields(c,4,11);v.add(0,word(c.getInt(3)));
                put(ANSWER,book(c.getInt(0)),c.getString(1)+"."+c.getString(2),v);
            }
        }
    }
    private void games()throws IOException{
        try(Cursor c=db.rawQuery("SELECT day,uid,started,skipped FROM daily_rounds",null)){
            while(c.moveToNext()){
                List<String> v=fields(c,1,4);
                try(Cursor q=db.rawQuery("SELECT card,kind,hint,choices FROM daily_questions WHERE day=? ORDER BY slot",
                        new String[]{c.getString(0)})){
                    while(q.moveToNext())v.addAll(fields(q,0,4));
                }
                put(DAILY,"0",c.getString(0),v);
            }
        }
        try(Cursor c=db.rawQuery("SELECT book,uid,daily,started,attempt,won,number FROM play_rounds",null)){
            while(c.moveToNext()){
                List<String> v=fields(c,1,6);
                v.add("0");v.add(c.getString(6));
                int submitted=0;
                boolean cet=c.getInt(0)==0;
                String query="SELECT q.card,q.kind,q.hint,q.choices,q.submitted,q.response,"+(cet?"a.mode":"1")+
                        ",a.at,a.day,a.correct,a.response,d.due FROM play_questions q LEFT JOIN "+
                        (cet?"answers":"book_answers")+" a ON q.uid=a.quiz AND q.slot=a.slot "+
                        "LEFT JOIN sync_deadlines d ON d.quiz=q.uid AND d.slot=q.slot WHERE q.uid=? ORDER BY q.slot";
                try(Cursor q=db.rawQuery(query,new String[]{c.getString(1)})){
                    while(q.moveToNext()){
                        submitted+=q.getInt(4);v.addAll(fields(q,0,12));
                    }
                }
                v.set(5,""+submitted);
                put(GAME,c.getString(0),c.getString(2)+"."+c.getString(6),v);
            }
        }
    }
}
