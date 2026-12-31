package com.chaiciji.app;

import android.app.Application;
import android.content.ContentValues;
import android.content.Context;
import android.content.SharedPreferences;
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
    final BackupPages.Transfer transfer=new BackupPages.Transfer();
    volatile BookImport pendingTerms;
    volatile boolean foreground;
    int importBook;
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private final Handler ui=new Handler(Looper.getMainLooper());
    private Local db;
    private long dismissedDay=Long.MIN_VALUE;

    interface Action { void run(Local data) throws Exception; }
    interface LocalCall<T> { T run(Local data) throws Exception; }
    // Provider reads and encryption happen outside this queue. Only the database phase is serialized.
    <T> Future<T> serialized(LocalCall<T> action){
        return worker.submit(()->{
            if(db==null){
                initializePreferences(getSharedPreferences("preferences",MODE_PRIVATE),getDatabasePath("learning.db").exists());
                db=new Local(this,readLibrary(this),"learning.db");
            }
            return action.run(db);
        });
    }
    // Queue the snapshot with grading and restores. Slow document-provider I/O runs elsewhere.
    Future<Catalog> backupSnapshot(File destination){
        return worker.submit(()->{
            if(db!=null){
                Backup.write(db,destination);
                return db.catalog;
            }
            if(!getDatabasePath("learning.db").isFile())throw new IOException("找不到本机学习记录");
            try(Local source=new Local(this,readLibrary(this),"learning.db")){
                Backup.write(source,destination);
                return source.catalog;
            }
        });
    }
    // Serialize the check with grading. A cold broadcast needs only the
    // learning file, never the vocabulary, UI or the speech engine.
    void remind(long day,Runnable finish){
        worker.execute(()->{
            try{
                String sql="SELECT EXISTS(SELECT 1 FROM checkins WHERE day=?)";
                String[] args={Long.toString(day)};
                long checked;
                if(db!=null)checked=android.database.DatabaseUtils.longForQuery(db.getReadableDatabase(),sql,args);
                else try(SQLiteDatabase file=SQLiteDatabase.openDatabase(getDatabasePath("learning.db").getPath(),
                        null,SQLiteDatabase.OPEN_READONLY)){
                    checked=android.database.DatabaseUtils.longForQuery(file,sql,args);
                }
                Reminders.deliver(this,checked!=0,day);
            }catch(SQLiteException e){
                Log.w("Chaiciji","Cannot check today's progress, skipping reminder",e);
            }finally{finish.run();}
        });
    }
    // Write the default only on first install. In 1.8, a missing drawMemory
    // preference meant a single face, even if the user never touched the switch.
    static void initializePreferences(SharedPreferences prefs,boolean hasDatabase) throws IOException {
        if(prefs.contains("welcomePending"))return;
        boolean fresh=!hasDatabase && !prefs.contains("startup");
        SharedPreferences.Editor editor=prefs.edit().putBoolean("welcomePending",fresh);
        if(fresh && !prefs.contains(WordSheet.DRAW_MEMORY))editor.putBoolean(WordSheet.DRAW_MEMORY,true);
        if(!editor.commit())throw new IOException("Cannot save initial preferences");
    }
    void update(Action action, Consumer<State> result, Consumer<Exception> failed) {
        worker.execute(()->{
            try {
                if(db==null){
                    // Decide before the first open creates the file. An interruption on
                    // the welcome screen must not turn a new install into an upgrade.
                    initializePreferences(getSharedPreferences("preferences",MODE_PRIVATE),getDatabasePath("learning.db").exists());
                    db=new Local(this,readLibrary(this),"learning.db");
                }
                if(action!=null) action.run(db);
                State s=db.state();
                if(s.learning.achieved && dismissedDay!=s.learning.date && Reminders.enabled(this)){
                    Reminders.dismiss(this);
                    dismissedDay=s.learning.date;
                }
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
        private BitSet reservations;
        boolean automatic;
        Pack(long id,long created,int pool,int count,int shown,int[] ids) {
            this.id=id; this.created=created; this.pool=pool; this.count=count; this.shown=shown; this.ids=ids;
        }
        BitSet hidden(){
            if(reservations==null){
                reservations=new BitSet();
                for(int i=shown;i<count;i++)reservations.set(ids[i]);
            }
            return reservations;
        }
        static Pack first(List<Pack> queue){
            if(queue.isEmpty())return null;
            Pack head=Collections.min(queue,Comparator.comparingLong((Pack p)->p.created).thenComparingLong(p->p.id));
            for(Pack p:queue)if(p!=head)head.hidden().or(p.hidden());
            return head;
        }
    }
    /** Permanent, dense card numbers include archived rows. Display order never indexes history. */
    static final class Catalog {
        private static final int ORIGINAL_COUNT=5377;
        // SHA-256 of "id\tword\n" in permanent number order in all five v1 packages.
        private static final String ORIGINAL_WORDS="54d548e7ae89b24b62d2bb3efcfca1aa49e9140381bace5ddd75b94736d86665";
        final String digest;
        final Card[] cards,byId;
        final WordIndex dictionary;
        Catalog(List<Card> ordered,String digest){
            this(ordered,digest,null);
        }
        Catalog(List<Card> ordered,String digest,SQLiteDatabase db){
            this.digest=digest;
            byId=new Card[ordered.size()+1];
            ArrayList<Card> live=new ArrayList<>();
            for(Card card:ordered){
                if(card.id<=0 || card.id>=byId.length || byId[card.id]!=null)
                    throw new CatalogException("Missing or duplicate card "+card.id);
                byId[card.id]=card;
                if(card.active)live.add(card);
            }
            cards=live.toArray(new Card[0]);
            dictionary=new WordIndex(live,db);
        }
        void verifyOriginalNumbers(){
            if(byId.length<=ORIGINAL_COUNT)throw new CatalogException("Incomplete v1 catalog");
            try{
                MessageDigest md=MessageDigest.getInstance("SHA-256");
                for(int id=1;id<=ORIGINAL_COUNT;id++)
                    md.update((id+"\t"+byId[id].word+"\n").getBytes(StandardCharsets.UTF_8));
                if(!ORIGINAL_WORDS.equals(hex(md.digest())))throw new CatalogException("Original card IDs changed");
            }catch(java.security.NoSuchAlgorithmException impossible){throw new AssertionError(impossible);}
        }
    }
    static final class CatalogException extends SQLiteException {
        CatalogException(String message){super(message);}
    }
    static final class State {
        final WordIndex dictionary;
        final Books books;
        final Card[] cards;
        private final Card[] byId;
        final int[] copies;
        final List<Map<Integer,Progress>> modes=Arrays.asList(new LinkedHashMap<>(),new LinkedHashMap<>(),new LinkedHashMap<>());
        final List<Pack> history=new ArrayList<>();
        final int[] tiers = new int[4], totals = new int[4];
        int owned,draws,packCount,lastBook;
        final Album[] albums=new Album[5];
        Album album(int book){
            if(albums[book]==null)albums[book]=new Album(this,book);
            return albums[book];
        }
        boolean hasUndo,hasRating;
        Learning.Overview learning=new Learning.Overview();
        StudyTime.History timing=new StudyTime.History();
        final WeakWords weak=new WeakWords();
        final Mastery mastery=new Mastery();
        Rewards rewards=new Rewards();
        Pack active;
        State(Catalog catalog,int[] copies,Books books) {
            dictionary=catalog.dictionary;this.books=books;
            cards=catalog.cards;byId=catalog.byId;this.copies=copies;
            for(int count:copies)draws+=count;
            for (Card c:cards) totals[c.tier]++;
        }
        Card card(int id) { return byId[id]; }
        Card word(int id){return id<0?books.terms.get(id):dictionary.card(id);}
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
            return next(mode,pending,now,null);
        }
        Progress next(int mode,boolean pending,long now,Mastery history) {
            if(pending){
                Progress priority=Priority.first(this,mode,0);
                if(priority!=null)return priority;
            }
            Progress best=null;
            for(Progress p:modes.get(mode).values()){
                if(pending && p.reviews==0){
                    if(history==null || learning.words.containsKey(p.id) || !history.confirmedElsewhere(0,p.id))return p;
                    if(best==null)best=p;
                }
                if(!pending && p.dueBefore(best,now))best=p;
            }
            return best;
        }
        int dueAll(long now){
            int n=0;
            for(int m=0;m<3;m++)n+=counts(m,now)[1];
            return n;
        }
    }
    static Catalog readLibrary(Context context) throws Exception {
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
            Cursor speech=dict.rawQuery("SELECT card,reading,label,is_primary,uk_ipa,us_ipa,uk_tokens,us_tokens "+
                    "FROM pronunciation ORDER BY card,reading",null);
            Cursor c=dict.rawQuery("SELECT id,word,spell,ipa,meaning,example,level,rarity,aliases,family,"+
                    "sentence_id,author,license,active,clue,m.parts,m.types,m.meanings,m.hint,f.reading4,f.occurrences6,f.months6,f.years6,"+
                    "e.translation,e.uk_tokens,e.us_tokens "+
                    "FROM words JOIN examples e ON e.card=words.id JOIN frequency f ON f.card=words.id LEFT JOIN morphology m ON m.card=words.id ORDER BY display_order",null)) {
            Map<Integer,List<Reading>> readings=new HashMap<>();
            while(speech.moveToNext()){
                readings.computeIfAbsent(speech.getInt(0),id->new ArrayList<>(1))
                        .add(new Reading(speech.getInt(1),speech.getString(2),speech.getInt(3)==1,
                                speech.getString(4),speech.getString(5),speech.getBlob(6),speech.getBlob(7)));
            }
            while(c.moveToNext()){
                int id=c.getInt(0);
                List<Reading> sounds=readings.get(id);
                if(sounds==null)throw new CatalogException("Missing pronunciation for card "+id);
                out.add(new Card(c.getInt(0),c.getString(1),c.getString(2),c.getString(3),c.getString(4),
                        c.getString(5),c.getInt(6),c.getInt(7),c.getString(8),c.getString(9),c.getString(10),
                        c.getString(11),c.getString(12),c.getInt(13)==1,c.getString(14),sounds,
                        c.isNull(15)?null:new Morphology(c.getString(15),c.getString(16),c.getString(17),c.getString(18)),
                        new Frequency(c.getInt(19),c.getInt(20),c.getInt(21),c.getInt(22)),
                        new Example(c.getString(23),c.getBlob(24),c.getBlob(25))));
            }
            if(out.size()<Catalog.ORIGINAL_COUNT)throw new CatalogException("Incomplete library");
            return new Catalog(out,expected,dict);
        }
    }
    private static String checksum(File f) throws Exception {
        MessageDigest md=MessageDigest.getInstance("SHA-256");
        try(InputStream in=new FileInputStream(f)){
            byte[] buf=new byte[32768]; int n;
            while((n=in.read(buf))!=-1) md.update(buf,0,n);
        }
        return hex(md.digest());
    }
    private static String hex(byte[] bytes){
        StringBuilder sb=new StringBuilder();
        for(byte b:bytes) sb.append(String.format(Locale.ROOT,"%02x",b&255));
        return sb.toString();
    }

    static final class Local extends SQLiteOpenHelper {
        final Catalog catalog;
        final Context context;
        private final Random random=new Random();
        Local(Context context,Catalog catalog,String file) {
            super(context,file,null,8);
            this.catalog=catalog;
            this.context=context.getApplicationContext();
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
            installCatalog(db);
            Learning.install(db);
            installStudyUpgrade(db);
            installV5(db);
            installV6(db);
            Priority.installCustom(db);
            SyncStore.install(db);
            StudyTime.install(db);
        }
        private void installV6(SQLiteDatabase db){
            Album.install(db);
            Priority.install(db);
            Games.install(db);
        }
        private void installV5(SQLiteDatabase db){
            Books.install(db);
            db.execSQL("CREATE TABLE early_reviews(mode INTEGER NOT NULL,card INTEGER NOT NULL,due INTEGER NOT NULL,"+
                    "quiz TEXT NOT NULL,slot INTEGER NOT NULL,PRIMARY KEY(mode,card),"+
                    "FOREIGN KEY(mode,card) REFERENCES progress(mode,card),FOREIGN KEY(quiz,slot) REFERENCES answers(quiz,slot))");
            db.execSQL("CREATE VIEW schedule AS SELECT p.mode,p.card,p.reviews,p.streak,"+
                    "CAST(coalesce(e.due,p.due) AS INTEGER) AS due FROM progress p LEFT JOIN early_reviews e USING(mode,card)");
        }
        private void installStudyUpgrade(SQLiteDatabase db){
            Rewards.install(db);
            DailyQuiz.install(db);
            db.execSQL("CREATE TABLE auto_packs(pack INTEGER PRIMARY KEY REFERENCES packs(id))");
            db.execSQL("CREATE TABLE exam_plan(id INTEGER PRIMARY KEY CHECK(id=1),pool INTEGER NOT NULL CHECK(pool BETWEEN 0 AND 2),"+
                    "exam INTEGER NOT NULL,reserve INTEGER NOT NULL CHECK(reserve>=0))");
        }
        @Override public void onUpgrade(SQLiteDatabase db,int oldV,int newV) {
            if(oldV<1 || oldV>7 || newV!=8)throw new SQLiteException("Unsupported learning database version "+oldV);
            // Verify card identities before using the new pool metadata for a plan.
            if(oldV==1){
                catalog.verifyOriginalNumbers();
                installCatalog(db);
            }else{
                if(oldV<4)db.execSQL("ALTER TABLE catalog ADD COLUMN level INTEGER NOT NULL DEFAULT 4");
                syncCatalog(db);
            }
            if(oldV<3)Learning.install(db);
            if(oldV<4)installStudyUpgrade(db);
            if(oldV<5)installV5(db);
            if(oldV==5)Books.upgradeAnswers(db);
            if(oldV<6)installV6(db);
            if(oldV<7)Priority.installCustom(db);
            SyncStore.install(db);
            StudyTime.install(db);
        }
        // SQLiteOpenHelper wraps onCreate and onUpgrade in a transaction.
        private void installCatalog(SQLiteDatabase db){
            db.execSQL("CREATE TABLE library(id INTEGER PRIMARY KEY CHECK(id=1),digest TEXT NOT NULL)");
            db.execSQL("CREATE TABLE catalog(card INTEGER PRIMARY KEY,word TEXT NOT NULL,active INTEGER NOT NULL,level INTEGER NOT NULL)");
            syncCatalog(db);
        }
        @Override public void onOpen(SQLiteDatabase db){
            super.onOpen(db);
            // The undo pointer belongs to this device only. Never include it in exported data.
            db.execSQL("CREATE TABLE IF NOT EXISTS restore_undo(id INTEGER PRIMARY KEY CHECK(id=1),name TEXT NOT NULL)");
            if(catalog.digest.equals(android.database.DatabaseUtils.stringForQuery(db,
                    "SELECT digest FROM library WHERE id=1",null)))return;
            // A vocabulary release can change independently of the learning schema.
            db.beginTransaction();
            try {
                syncCatalog(db);
                db.setTransactionSuccessful();
            } finally {db.endTransaction();}
        }
        private void syncCatalog(SQLiteDatabase db){
            try(Cursor old=db.rawQuery("SELECT card,word FROM catalog",null)){
                while(old.moveToNext()){
                    int id=old.getInt(0);
                    if(id<1 || id>=catalog.byId.length || !catalog.byId[id].word.equals(old.getString(1)))
                        throw new CatalogException("Card removed or renumbered: "+id);
                }
            }
            try(SQLiteStatement put=db.compileStatement("INSERT INTO catalog(card,word,active,level) VALUES(?,?,?,?) "+
                    "ON CONFLICT(card) DO UPDATE SET active=excluded.active,level=excluded.level "+
                    "WHERE active!=excluded.active OR level!=excluded.level")){
                for(int i=1;i<catalog.byId.length;i++){
                    Card w=catalog.byId[i];
                    put.bindLong(1,i);put.bindString(2,w.word);put.bindLong(3,w.active?1:0);put.bindLong(4,w.level);put.execute();
                }
            }
            for(String table:new String[]{"draws","collection","progress","reviews"}){
                try(Cursor missing=db.rawQuery("SELECT card FROM "+table+" EXCEPT SELECT card FROM catalog LIMIT 1",null)){
                    if(missing.moveToFirst())throw new CatalogException("Unknown card in "+table+": "+missing.getInt(0));
                }
            }
            db.execSQL("INSERT OR REPLACE INTO library(id,digest) VALUES(1,?)",new Object[]{catalog.digest});
        }
        private int[] copies(SQLiteDatabase db) {
            int[] out=new int[catalog.byId.length];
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
                    int[] ids=draw(catalog.cards,copies(db),pool,count,random);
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
        /** Preserve every pending pack and its hidden slots. All automatic draws are
         * closed packs and share the reveal/collection transaction with manual draws. */
        void fillToday(int mode,long now){fillToday(mode,now,0);}
        void fillToday(int mode,long now,int focus){fillToday(mode,now,focus,null);}
        void fillToday(int mode,long now,int focus,Mastery history){
            SQLiteDatabase db=getWritableDatabase();
            db.beginTransaction();
            try{
                Learning.Overview o=Learning.overview(db,now);
                int need=o.needed();
                int[] owned=copies(db);
                Pack open=active(db);
                BitSet reserved=new BitSet(),enrolled=new BitSet();
                if(open!=null)reserved.or(open.hidden());
                try(Cursor c=db.rawQuery("SELECT DISTINCT card FROM progress",null)){
                    while(c.moveToNext())enrolled.set(c.getInt(0));
                }
                List<Card> available=new ArrayList<>();
                for(Card c:catalog.cards){
                    if(need<=0)break;
                    if(!matches(c,o.pool(),0,0,owned[c.id]) || o.words.containsKey(c.id))continue;
                    if(owned[c.id]>0){
                        if(!enrolled.get(c.id))enroll(db,c.id,mode,now);
                        need--;
                    }else if(!reserved.get(c.id))available.add(c);
                }
                for(int[] ids:Today.packs(available,need,random,focus,history)){
                    ContentValues v=new ContentValues();
                    v.put("pool",o.pool());v.put("count",ids.length);v.put("created",now);v.put("closed",1);
                    long id=db.insertOrThrow("packs",null,v);
                    db.execSQL("INSERT INTO auto_packs VALUES(?)",new Object[]{id});
                    for(int i=0;i<ids.length;i++){
                        db.execSQL("INSERT INTO draws(pack,slot,card) VALUES(?,?,?)",new Object[]{id,i,ids[i]});
                        reveal(db,id,i,ids[i],mode);
                    }
                }
                db.setTransactionSuccessful();
            }finally{db.endTransaction();}
        }
        private void enroll(SQLiteDatabase db,int card,int mode,long now) {
            if(!catalog.byId[card].active)return;
            db.execSQL("INSERT OR IGNORE INTO progress(mode,card,due) VALUES(?,?,?)",new Object[]{mode,card,now});
        }
        void grade(int mode, Progress old,int grade,long now){
            grade(mode,old,grade,now,0);
        }
        void grade(int mode, Progress old,int grade,long now,long elapsed){
            if(!catalog.byId[old.id].active)return;
            SQLiteDatabase db=getWritableDatabase();
            db.beginTransaction();
            try {
                // A queued, uncollected word becomes a real one-card grant on the first committed grade.
                if(old.reviews==0 && android.database.DatabaseUtils.longForQuery(db,
                        "SELECT EXISTS(SELECT 1 FROM priority WHERE book=0 AND card=? AND mode=?)",
                        new String[]{""+old.id,""+mode})==1){
                    if(Priority.reserved(active(db),old.id))return;
                    if(android.database.DatabaseUtils.longForQuery(db,"SELECT COUNT(*) FROM collection WHERE card=?",
                            new String[]{""+old.id})==0){
                        ContentValues values=new ContentValues();values.put("created",now);values.put("count",1);
                        values.put("pool",0);values.put("closed",1);
                        long pack=db.insertOrThrow("packs",null,values);
                        db.execSQL("INSERT INTO auto_packs VALUES(?)",new Object[]{pack});
                        db.execSQL("INSERT INTO draws(pack,slot,card) VALUES(?,0,?)",new Object[]{pack,old.id});
                        reveal(db,pack,0,old.id,mode);
                    }else enroll(db,old.id,mode,now);
                }
                boolean missed=grade==2 && old.reviews>0 && WeakWords.afterMiss(db,0,mode,old.id,now);
                Progress change=rate(old,mode,grade,now,missed);
                ContentValues v=new ContentValues();v.put("reviews",change.reviews);v.put("streak",change.streak);v.put("due",change.due);
                int updated=db.update("progress",v,"mode=? AND card=? AND reviews=?",new String[]{""+mode,""+old.id,""+old.reviews});
                if(updated==1) {
                    db.delete("early_reviews","mode=? AND card=?",new String[]{""+mode,""+old.id});
                    ContentValues review=new ContentValues();
                    review.put("card",old.id);review.put("mode",mode);review.put("at",now);
                    review.put("grade",grade);review.put("next_at",change.due);
                    long id=db.insertOrThrow("reviews",null,review);
                    Learning.record(db,id,old.id,mode,now,grade,old.reviews==0);
                    StudyTime.record(db,0,old.reviews==0,Learning.day(now),elapsed);
                    Priority.clear(db,0,old.id);
                    Learning.checkGoal(db,now);
                }
                db.setTransactionSuccessful();
            } finally {db.endTransaction();}
        }
        private List<Pack> packs(SQLiteDatabase db, String where) {
            ArrayList<Pack> out=new ArrayList<>();
            try(Cursor c=db.rawQuery("SELECT p.id,p.created,p.pool,p.count,p.shown,d.slot,d.card,ap.pack FROM packs p "+
                    "JOIN draws d ON p.id=d.pack LEFT JOIN auto_packs ap ON ap.pack=p.id "+where+" ORDER BY p.id DESC,d.slot",null)) {
                Pack last=null;
                while(c.moveToNext()){
                    if(last==null || last.id!=c.getLong(0)){
                        last=new Pack(c.getLong(0),c.getLong(1),c.getInt(2),c.getInt(3),c.getInt(4),new int[c.getInt(3)]);
                        last.automatic=!c.isNull(7);
                        out.add(last);
                    }
                    last.ids[c.getInt(5)]=c.getInt(6);
                }
            }
            return out;
        }
        private Pack active(SQLiteDatabase db) {
            return Pack.first(packs(db,"WHERE p.closed=0"));
        }
        State state() {
            SQLiteDatabase db=getReadableDatabase();
            long now=System.currentTimeMillis();
            State s=new State(catalog,copies(db),Books.read(db,catalog.dictionary,now));
            for(Card c:catalog.cards) {
                if(s.copies[c.id]>0) {s.owned++;s.tiers[c.tier]++;}
            }
            try(Cursor c=db.rawQuery("SELECT mode,card,reviews,streak,due FROM schedule JOIN catalog USING(card) "+
                    "WHERE active=1 ORDER BY mode,due,card",null)) {
                while(c.moveToNext()) s.modes.get(c.getInt(0)).put(c.getInt(1),
                    new Progress(c.getInt(1),c.getInt(2),c.getInt(3),c.getLong(4)));
            }
            s.active=active(db);
            s.learning=Learning.overview(db,now);
            s.timing=StudyTime.read(db,s.learning.date);
            s.rewards=Rewards.read(db,s.learning.date);
            s.hasUndo=Backup.previous(this)!=null;
            s.packCount=(int)android.database.DatabaseUtils.longForQuery(db,"SELECT COUNT(*) FROM packs",null);
            try(Cursor c=db.rawQuery("SELECT * FROM (SELECT 0 AS book,at FROM reviews ORDER BY id DESC LIMIT 1) "+
                    "UNION ALL SELECT * FROM (SELECT book,at FROM book_reviews ORDER BY id DESC LIMIT 1) ORDER BY at DESC LIMIT 1",null)){
                // Compare only the last committed rating in each ledger.
                if(c.moveToFirst()){s.lastBook=c.getInt(0);s.hasRating=true;}
            }
            Album.read(s,db);
            Priority.read(s,db);
            s.weak.read(s,db);
            Games.read(s,db);
            return s;
        }
        List<Pack> history(){return packs(getReadableDatabase(),"");}
    }
}
