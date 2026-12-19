package com.chaiciji.app;

import android.app.Application;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.*;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;
import static com.chaiciji.app.Rules.*;

/** The worker serializes changes and publishes read-only snapshots to the UI. */
public final class Store extends Application {
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private final Handler ui=new Handler(Looper.getMainLooper());
    private Local db;
    private Card[] cards;

    interface Action { void run(Local data); }
    void update(Action action, Consumer<State> result, Consumer<Exception> failed) {
        worker.execute(()->{
            try {
                if(cards==null) cards=readLibrary(this);
                if(db==null) db=new Local(this,cards);
                if(action!=null) action.run(db);
                State s=db.state();
                ui.post(()->result.accept(s));
            } catch(Exception e) {
                Log.e("Chaiciji","Database operation failed",e);
                ui.post(()->failed.accept(e));
            }
        });
    }

    static final class Pack {
        final long id,created;
        final int pool,count,shown;
        final int[] ids;
        Pack(long id,long created,int pool,int count,int shown,int[] ids) {
            this.id=id; this.created=created; this.pool=pool; this.count=count; this.shown=shown; this.ids=ids;
        }
    }
    static final class State {
        final Card[] cards;
        final int[] copies;
        final List<Map<Integer,Progress>> modes=Arrays.asList(new LinkedHashMap<>(),new LinkedHashMap<>(),new LinkedHashMap<>());
        final List<Pack> history=new ArrayList<>();
        final int[] tiers = new int[4], totals = new int[4];
        int owned,draws,packCount;
        Pack active;
        State(Card[] cards) {
            this.cards=cards; copies=new int[cards.length+1];
            for (Card c:cards) totals[c.tier]++;
        }
        Card card(int id) { return cards[id-1]; }
        int[] counts(int mode,long now) {
            int[] result=new int[3];
            for(Progress p:modes.get(mode).values()){
                if (p.reviews==0) result[0]++;
                else if (p.due<=now) result[1]++;
                else result[2]++;
            }
            return result;
        }
        Progress next(int mode,boolean pending,long now) {
            for(Progress p:modes.get(mode).values())
                if(pending ? p.reviews==0 : p.reviews>0 && p.due<=now) return p;
            return null;
        }
    }
    static Card[] readLibrary(Context context) throws Exception {
        String expected;
        try(InputStream in=context.getAssets().open("cet.sha256")){
            expected=new BufferedReader(new InputStreamReader(in,StandardCharsets.US_ASCII)).readLine();
        }
        File dir=context.getNoBackupFilesDir();
        File file=new File(dir,"cet-"+expected+".sqlite");
        if (!file.exists() || !expected.equals(checksum(file))) {
            File tmp=File.createTempFile("words",".tmp",dir);
            try {
                try(InputStream in=context.getAssets().open("cet.sqlite");FileOutputStream out=new FileOutputStream(tmp)){
                    byte[] buf=new byte[32768]; int n;
                    while((n=in.read(buf))!=-1) out.write(buf,0,n);
                    out.getFD().sync();
                }
                if(!expected.equals(checksum(tmp)) || !tmp.renameTo(file)) throw new IOException("Cannot install vocabulary");
            } finally { if(tmp.exists() && !tmp.delete()) Log.w("Chaiciji","Retained temp file"); }
        }
        ArrayList<Card> out=new ArrayList<>();
        try(SQLiteDatabase dict=SQLiteDatabase.openDatabase(file.getPath(),null,SQLiteDatabase.OPEN_READONLY|SQLiteDatabase.NO_LOCALIZED_COLLATORS);
            Cursor c=dict.rawQuery("SELECT id,word,spell,ipa,meaning,example,level,rarity,aliases,family,sentence_id,author,license FROM words ORDER BY id",null)) {
            while(c.moveToNext()){
                if (c.getInt(0)!=out.size()+1) throw new IOException("Invalid id");
                out.add(new Card(c.getInt(0),c.getString(1),c.getString(2),c.getString(3),c.getString(4),c.getString(5),c.getInt(6),c.getInt(7),c.getString(8),c.getString(9),c.getString(10),c.getString(11),c.getString(12)));
            }
        }
        if(out.size()!=5377) throw new IOException("Incomplete library");
        return out.toArray(new Card[0]);
    }
    private static String checksum(File f) throws Exception {
        MessageDigest md=MessageDigest.getInstance("SHA-256");
        try(InputStream in=new FileInputStream(f)){
            byte[] buf=new byte[32768]; int n;
            while((n=in.read(buf))!=-1) md.update(buf,0,n);
        }
        StringBuilder sb=new StringBuilder();
        for(byte b:md.digest()) sb.append(String.format(Locale.ROOT,"%02x",b&255));
        return sb.toString();
    }

    static final class Local extends SQLiteOpenHelper {
        final Card[] words;
        private final Random random=new Random();
        Local(Context context, Card[] words) { this(context,words,"learning.db"); }
        Local(Context context, Card[] words,String file) {
            super(context,file,null,1);
            this.words=words;
            setWriteAheadLoggingEnabled(true);
        }
        @Override public void onConfigure(SQLiteDatabase db) { db.setForeignKeyConstraintsEnabled(true); }
        @Override public void onCreate(SQLiteDatabase db) {
            db.execSQL("CREATE TABLE packs(id INTEGER PRIMARY KEY,created INTEGER NOT NULL,pool INTEGER NOT NULL,count INTEGER CHECK(count IN (1,5)),shown INTEGER NOT NULL DEFAULT 0,closed INTEGER NOT NULL DEFAULT 0)");
            db.execSQL("CREATE UNIQUE INDEX one_open ON packs(closed) WHERE closed=0");
            db.execSQL("CREATE TABLE draws(pack INTEGER REFERENCES packs(id),slot INTEGER,card INTEGER NOT NULL,mode INTEGER,shown_at INTEGER,PRIMARY KEY(pack,slot),UNIQUE(pack,card))");
            db.execSQL("CREATE TABLE collection(card INTEGER PRIMARY KEY,copies INTEGER NOT NULL,first_at INTEGER NOT NULL)");
            db.execSQL("CREATE TABLE progress(mode INTEGER,card INTEGER REFERENCES collection(card),reviews INTEGER DEFAULT 0,streak INTEGER DEFAULT 0,due INTEGER NOT NULL,PRIMARY KEY(mode,card))");
            db.execSQL("CREATE INDEX due_index ON progress(mode,due)");
            db.execSQL("CREATE TABLE reviews(id INTEGER PRIMARY KEY,card INTEGER,mode INTEGER,at INTEGER,grade INTEGER,next_at INTEGER)");
        }
        @Override public void onUpgrade(SQLiteDatabase db,int oldV,int newV) {
            throw new IllegalStateException("Missing non-destructive migration "+oldV+" to "+newV);
        }
        private int[] copies(SQLiteDatabase db) {
            int[] out=new int[words.length+1];
            try(Cursor c=db.rawQuery("SELECT card,copies FROM collection",null)){
                while(c.moveToNext()) out[c.getInt(0)]=c.getInt(1);
            }
            return out;
        }

        // Reserving an entire pack and revealing its first card form a single durable change.
        void open(int pool,int count,int mode) {
            SQLiteDatabase db=getWritableDatabase();
            db.beginTransaction();
            try {
                if(active(db)==null){
                    int[] ids=draw(words,copies(db),pool,count,random);
                    ContentValues v=new ContentValues();
                    v.put("pool",pool); v.put("count",count); v.put("created",System.currentTimeMillis());
                    long id=db.insertOrThrow("packs",null,v);
                    for(int i=0;i<count;i++) db.execSQL("INSERT INTO draws(pack,slot,card) VALUES(?,?,?)",new Object[]{id,i,ids[i]});
                    reveal(db,id,0,ids[0],mode);
                }
                db.setTransactionSuccessful();
            } finally {db.endTransaction();}
        }
        void advance(long id,int shown,int mode) {
            SQLiteDatabase db=getWritableDatabase();
            db.beginTransaction();
            try {
                Pack p=active(db);
                if(p!=null && p.id==id && p.shown==shown){
                    if (shown==p.count) db.execSQL("UPDATE packs SET closed=1 WHERE id=?",new Object[]{id});
                    else reveal(db,id,shown,p.ids[shown],mode);
                }
                db.setTransactionSuccessful();
            } finally {db.endTransaction();}
        }
        private void reveal(SQLiteDatabase db,long id,int slot,int card,int mode) {
            long now=System.currentTimeMillis();
            db.execSQL("UPDATE draws SET mode=?,shown_at=? WHERE pack=? AND slot=?",new Object[]{mode,now,id,slot});
            db.execSQL("UPDATE packs SET shown=shown+1 WHERE id=?",new Object[]{id});
            db.execSQL("INSERT INTO collection(card,copies,first_at) VALUES(?,1,?) ON CONFLICT(card) DO UPDATE SET copies=copies+1",new Object[]{card,now});
            enroll(db,card,mode,now);
        }
        void add(int card,int mode) {enroll(getWritableDatabase(),card,mode,System.currentTimeMillis());}
        private void enroll(SQLiteDatabase db,int card,int mode,long now) {
            db.execSQL("INSERT OR IGNORE INTO progress(mode,card,due) VALUES(?,?,?)",new Object[]{mode,card,now});
        }
        void grade(int mode, Progress old,int grade,long now){
            SQLiteDatabase db=getWritableDatabase();
            db.beginTransaction();
            try {
                Progress change=rate(old,mode,grade,now);
                ContentValues v=new ContentValues();v.put("reviews",change.reviews);v.put("streak",change.streak);v.put("due",change.due);
                int updated=db.update("progress",v,"mode=? AND card=? AND reviews=?",new String[]{""+mode,""+old.id,""+old.reviews});
                if(updated==1) db.execSQL("INSERT INTO reviews(card,mode,at,grade,next_at) VALUES(?,?,?,?,?)",new Object[]{old.id,mode,now,grade,change.due});
                db.setTransactionSuccessful();
            } finally {db.endTransaction();}
        }
        private List<Pack> packs(SQLiteDatabase db, String where) {
            ArrayList<Pack> out=new ArrayList<>();
            try(Cursor c=db.rawQuery("SELECT p.id,p.created,p.pool,p.count,p.shown,d.slot,d.card FROM packs p JOIN draws d ON p.id=d.pack "+where+" ORDER BY p.id DESC,d.slot",null)) {
                Pack last=null;
                while(c.moveToNext()){
                    if(last==null || last.id!=c.getLong(0)){
                        last=new Pack(c.getLong(0),c.getLong(1),c.getInt(2),c.getInt(3),c.getInt(4),new int[c.getInt(3)]);
                        out.add(last);
                    }
                    last.ids[c.getInt(5)]=c.getInt(6);
                }
            }
            return out;
        }
        private Pack active(SQLiteDatabase db) {
            List<Pack> a=packs(db,"WHERE p.closed=0");
            return a.isEmpty()?null:a.get(0);
        }
        State state() {
            SQLiteDatabase db=getReadableDatabase();
            State s=new State(words);
            int[] owned=copies(db);
            for(Card c:words) {
                int count=owned[c.id];
                if(count>0) {s.owned++;s.tiers[c.tier]++;s.draws+=count;s.copies[c.id]=count;}
            }
            try(Cursor c=db.rawQuery("SELECT mode,card,reviews,streak,due FROM progress ORDER BY mode,due,card",null)) {
                while(c.moveToNext()) s.modes.get(c.getInt(0)).put(c.getInt(1),
                    new Progress(c.getInt(1),c.getInt(2),c.getInt(3),c.getLong(4)));
            }
            s.active=active(db);
            s.packCount=(int)android.database.DatabaseUtils.longForQuery(db,"SELECT COUNT(*) FROM packs",null);
            return s;
        }
        List<Pack> history(){return packs(getReadableDatabase(),"");}
    }
}
