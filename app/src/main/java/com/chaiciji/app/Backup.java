package com.chaiciji.app;

import android.database.Cursor;
import android.database.sqlite.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;
import java.util.zip.*;
import static android.database.DatabaseUtils.longForQuery;
import static com.chaiciji.app.Store.*;

/** Logical, versioned archive. A document provides values only, never SQL, paths or a database. */
final class Backup {
    private static final int FORMAT=3, V2_TABLES=16;
    private static final int LEGACY_TABLES=11;
    static final long MAX_BYTES=128L*1024*1024;
    private static final long MAX_ROWS=5_000_000;
    private static final String MAGIC="CHAICIJI-STUDY";
    private static final class Table {
        final String name,fields;
        Table(String name,String fields){this.name=name;this.fields=fields;}
        String insert(){
            return "INSERT INTO "+name+" VALUES("+String.join(",",Collections.nCopies(fields.length(),"?"))+")";
        }
    }
    // i = integer, n = nullable integer, s = short UTF text, l = word note or normalized key.
    // Each older format is a fixed prefix of this ordered list.
    private static final Table[] TABLES={
        new Table("packs","iiiiii"),new Table("draws","iiinn"),new Table("collection","iii"),
        new Table("progress","iiiii"),new Table("reviews","iiiiii"),new Table("goals","ii"),
        new Table("achievements","iii"),new Table("review_info","iiii"),new Table("word_stats","iiiiiiii"),
        new Table("quizzes","siiiii"),new Table("answers","siiiiiiis"),
        new Table("exam_plan","iiii"),new Table("auto_packs","i"),new Table("finishes","iiin"),
        new Table("daily_rounds","isii"),new Table("daily_questions","iiiiis"),
        new Table("early_reviews","iiisi"),new Table("books","isini"),new Table("book_terms","iislli"),
        new Table("book_progress","iiiiini"),new Table("book_reviews","iiiiiiii"),
        new Table("book_answers","iiisiiiiis"),new Table("book_days","iiii")
    };
    static final class Report {
        final String digest;
        final long created,owned,reviews,answers,mistakes,packs,target,achievements;
        final long flash,gold;
        final long customBooks,terms,bookLearned,bookReviews,bookAnswers;
        final String plan;
        private final BitSet cards=new BitSet(),learned=new BitSet();
        Report(SQLiteDatabase db,long created,String digest){
            this.created=created;this.digest=digest;
            try(Cursor c=db.rawQuery("SELECT c.card,w.card FROM collection c LEFT JOIN word_stats w ON w.card=c.card",null)){
                while(c.moveToNext()){
                    cards.set(c.getInt(0));
                    if(!c.isNull(1))learned.set(c.getInt(0));
                }
            }
            owned=cards.cardinality();
            reviews=longForQuery(db,"SELECT COUNT(*) FROM reviews",null);
            answers=longForQuery(db,"SELECT COUNT(*) FROM answers",null);
            mistakes=longForQuery(db,"SELECT COUNT(*) FROM word_stats WHERE active=1",null);
            packs=longForQuery(db,"SELECT COUNT(*) FROM packs",null);
            target=longForQuery(db,"SELECT target FROM goals WHERE id=1",null);
            achievements=longForQuery(db,"SELECT COUNT(*) FROM checkins",null);
            customBooks=longForQuery(db,"SELECT COUNT(*) FROM books WHERE id>=5",null);
            terms=longForQuery(db,"SELECT COUNT(*) FROM book_terms",null);
            bookLearned=longForQuery(db,"SELECT COUNT(*) FROM book_progress",null);
            bookReviews=longForQuery(db,"SELECT COUNT(*) FROM book_reviews",null);
            bookAnswers=longForQuery(db,"SELECT COUNT(*) FROM book_answers",null);
            flash=longForQuery(db,"SELECT COUNT(*) FROM finishes",null);
            gold=longForQuery(db,"SELECT COUNT(*) FROM finishes WHERE hits=2",null);
            ExamPlan p=Learning.savedPlan(db,Learning.day(System.currentTimeMillis()));
            plan=p==null?"未启用":ExamPlan.POOLS[p.pool]+" "+java.time.LocalDate.ofEpochDay(p.exam);
        }
        int learned(){return learned.cardinality();}
        int extraCards(Report other){return difference(cards,other.cards);}
        int extraLearned(Report other){return difference(learned,other.learned);}
        private static int difference(BitSet left,BitSet right){
            BitSet unique=(BitSet)left.clone();unique.andNot(right);return unique.cardinality();
        }
    }
    private static MessageDigest sha256(){
        try{return MessageDigest.getInstance("SHA-256");}
        catch(NoSuchAlgorithmException e){throw new AssertionError(e);}
    }
    private static byte[] identity(Catalog catalog,int count) throws IOException {
        if(count<1 || count>=catalog.byId.length)throw new IOException("备份需要更高版本的词库");
        MessageDigest md=sha256();
        for(int i=1;i<=count;i++)md.update((i+"\t"+catalog.byId[i].word+"\n").getBytes(StandardCharsets.UTF_8));
        return md.digest();
    }
    static void copy(InputStream in,OutputStream out) throws IOException {
        byte[] bytes=new byte[32768];int n;long total=0;
        while((n=in.read(bytes))!=-1){
            if((total+=n)>MAX_BYTES)throw new IOException("备份文件超过 128 MB");
            out.write(bytes,0,n);
        }
    }
    private static IOException invalid(){return new IOException("备份格式或数据不完整，请选择有效的拆词记备份");}
    private static String verify(File file) throws IOException {
        long remaining=file.length()-32;
        if(remaining<16 || file.length()>MAX_BYTES)throw invalid();
        MessageDigest md=sha256();
        try(DataInputStream in=new DataInputStream(new BufferedInputStream(new FileInputStream(file)))){
            byte[] chunk=new byte[32768];
            while(remaining>0){
                int n=(int)Math.min(remaining,chunk.length);in.readFully(chunk,0,n);
                md.update(chunk,0,n);remaining-=n;
            }
            byte[] expected=new byte[32];in.readFully(expected);
            if(in.read()!=-1 || !MessageDigest.isEqual(expected,md.digest()))throw invalid();
            return Base64.getEncoder().encodeToString(expected);
        }
    }
    // All operations run on Store's serial worker. Export reads the live WAL-backed tables.
    static void write(Local store,File file) throws IOException {
        SQLiteDatabase db=store.getReadableDatabase();
        MessageDigest md=sha256();
        long budget=MAX_ROWS;
        try(FileOutputStream raw=new FileOutputStream(file);
            DigestOutputStream hash=new DigestOutputStream(new BufferedOutputStream(raw),md);
            GZIPOutputStream zip=new GZIPOutputStream(hash);
            DataOutputStream out=new DataOutputStream(new BufferedOutputStream(zip))){
            out.writeUTF(MAGIC);out.writeInt(FORMAT);out.writeLong(System.currentTimeMillis());
            int size=store.catalog.byId.length-1;
            out.writeInt(size);out.write(identity(store.catalog,size));
            for(Table table:TABLES){
                long count=longForQuery(db,"SELECT COUNT(*) FROM "+table.name,null);
                if((budget-=count)<0)throw new IOException("记录过多，超出当前备份格式容量");
                out.writeUTF(table.name);out.writeLong(count);
                try(Cursor c=db.rawQuery("SELECT * FROM "+table.name+" ORDER BY rowid",null)){
                    if(c.getColumnCount()!=table.fields.length())throw invalid();
                    while(c.moveToNext()){
                        for(int col=0;col<table.fields.length();col++){
                            char kind=table.fields.charAt(col);
                            if(kind=='n'){
                                out.writeBoolean(!c.isNull(col));
                                if(c.isNull(col))continue;
                            }
                            if(c.isNull(col))throw invalid();
                            if(kind=='s' || kind=='l')out.writeUTF(c.getString(col));else out.writeLong(c.getLong(col));
                        }
                    }
                }
            }
            out.flush();zip.finish();hash.on(false);hash.write(md.digest());hash.flush();raw.getFD().sync();
        }
        verify(file);
    }
    private static long read(SQLiteDatabase db,Catalog catalog,File file) throws IOException {
        long budget=MAX_ROWS,characters=0;
        try(DataInputStream in=new DataInputStream(new BufferedInputStream(
                new GZIPInputStream(new BufferedInputStream(new FileInputStream(file)))))){
            if(!MAGIC.equals(in.readUTF()))throw invalid();
            int format=in.readInt();
            if(format<1 || format>FORMAT)throw new IOException("不支持此备份版本，请使用兼容版本恢复");
            long created=in.readLong();
            int cards=in.readInt();byte[] expected=new byte[32];in.readFully(expected);
            if(!MessageDigest.isEqual(identity(catalog,cards),expected))throw new IOException("备份中的词卡编号与当前词库不一致");
            for(int i=TABLES.length-1;i>=0;i--)db.delete(TABLES[i].name,null,null);
            for(int i=0;i<(format==1?LEGACY_TABLES:format==2?V2_TABLES:TABLES.length);i++){
                Table table=TABLES[i];
                if(!table.name.equals(in.readUTF()))throw invalid();
                long count=in.readLong();
                if(count<0 || (budget-=count)<0)throw invalid();
                try(SQLiteStatement insert=db.compileStatement(table.insert())){
                    for(long n=0;n<count;n++){
                        for(int col=1;col<=table.fields.length();col++){
                            char type=table.fields.charAt(col-1);
                            if(type=='s' || type=='l'){
                                String str=in.readUTF();
                                if(str.length()>(type=='s'?100:500) || (characters+=str.length())>50_000_000)throw invalid();
                                insert.bindString(col,str);
                            }else if(type=='n' && !in.readBoolean())insert.bindNull(col);
                            else insert.bindLong(col,in.readLong());
                        }
                        insert.executeInsert();
                    }
                }
            }
            if(in.read()!=-1 || created<0)throw invalid();
            if(format<3)Books.seed(db);
            validate(db,cards);
            validateBooks(db,catalog.dictionary);
            if(format==1)Rewards.backfill(db);
            else validateFinishes(db);
            return created;
        }
    }
    private static void reject(SQLiteDatabase db,String select) throws IOException {
        try(Cursor c=db.rawQuery(select,null)){if(c.moveToFirst())throw invalid();}
    }
    private static void validate(SQLiteDatabase db,int cards) throws IOException {
        if(longForQuery(db,"SELECT COUNT(*) FROM goals",null)!=1)throw invalid();
        reject(db,"PRAGMA foreign_key_check");
        for(String table:new String[]{"draws","reviews","collection"})
            reject(db,"SELECT 1 FROM "+table+" WHERE card NOT BETWEEN 1 AND "+cards+" LIMIT 1");
        reject(db,"SELECT 1 FROM packs p WHERE id<1 OR pool NOT BETWEEN 0 AND 2 OR shown NOT BETWEEN 1 AND count "+
                "OR closed NOT IN (0,1) OR (closed=1 AND shown<>count) OR created<0 OR "+
                "count<>(SELECT COUNT(*) FROM draws d WHERE d.pack=p.id) LIMIT 1");
        reject(db,"SELECT 1 FROM draws d JOIN packs p ON d.pack=p.id WHERE slot<0 OR slot>=count OR "+
                "(slot<shown AND (mode IS NULL OR mode NOT BETWEEN 0 AND 2 OR shown_at IS NULL OR shown_at<0)) OR "+
                "(slot>=shown AND (mode IS NOT NULL OR shown_at IS NOT NULL)) LIMIT 1");
        reject(db,"SELECT card,copies FROM collection EXCEPT SELECT card,COUNT(*) FROM draws WHERE shown_at IS NOT NULL GROUP BY card");
        reject(db,"SELECT card FROM draws WHERE shown_at IS NOT NULL EXCEPT SELECT card FROM collection");
        reject(db,"SELECT 1 FROM progress WHERE mode NOT BETWEEN 0 AND 2 OR due<0 OR reviews<0 OR streak NOT BETWEEN 0 AND reviews LIMIT 1");
        reject(db,"SELECT 1 FROM reviews WHERE id<1 OR mode NOT BETWEEN 0 AND 2 OR grade NOT BETWEEN 0 AND 2 OR at<0 OR next_at<at LIMIT 1");
        reject(db,"SELECT card,mode,COUNT(*) FROM reviews GROUP BY card,mode EXCEPT SELECT card,mode,reviews FROM progress");
        reject(db,"SELECT card,mode,reviews FROM progress WHERE reviews>0 EXCEPT SELECT card,mode,COUNT(*) FROM reviews GROUP BY card,mode");
        reject(db,"SELECT 1 FROM progress p JOIN reviews r ON r.id=(SELECT MAX(id) FROM reviews "+
                "WHERE card=p.card AND mode=p.mode) WHERE r.next_at<>p.due LIMIT 1");
        reject(db,"SELECT id FROM reviews EXCEPT SELECT review FROM review_info");
        reject(db,"SELECT 1 FROM review_info WHERE day NOT BETWEEN -1000000 AND 1000000 OR "+
                "first_mode NOT IN (0,1) OR first_global NOT IN (0,1) LIMIT 1");
        for(String field:new String[]{"first_global","first_mode"}){
            String grouped="SELECT MIN(id) FROM reviews GROUP BY card"+(field.equals("first_global")?"":",mode");
            String marked="SELECT review FROM review_info WHERE "+field+"=1";
            reject(db,marked+" EXCEPT "+grouped);
            reject(db,grouped+" EXCEPT "+marked);
        }
        reject(db,"SELECT card FROM reviews EXCEPT SELECT card FROM word_stats");
        reject(db,"SELECT card FROM word_stats EXCEPT SELECT card FROM reviews");
        reject(db,"SELECT 1 FROM word_stats w JOIN reviews r ON r.id=(SELECT MAX(id) FROM reviews "+
                "WHERE card=w.card) WHERE w.last_mode<>r.mode LIMIT 1");
        reject(db,"SELECT 1 FROM word_stats WHERE last_mode NOT BETWEEN 0 AND 2 OR remembered NOT BETWEEN 0 AND 5000000 "+
                "OR forgotten NOT BETWEEN 0 AND 5000000 OR errors NOT BETWEEN 0 AND 5000000 OR last_error<0 "+
                "OR active NOT IN (0,1) OR correct NOT BETWEEN 0 AND active LIMIT 1");
        reject(db,"SELECT 1 FROM achievements WHERE target NOT BETWEEN 0 AND "+Math.max(999,cards)+" OR day NOT IN (SELECT day FROM review_info) LIMIT 1");
        reject(db,"SELECT 1 FROM quizzes WHERE length(id)<>36 OR started<0 OR kind NOT BETWEEN 0 AND 2 OR "+
                "scope NOT BETWEEN -1 AND 2 OR total NOT BETWEEN 1 AND 20 OR wrong_only NOT IN (0,1) LIMIT 1");
        reject(db,"SELECT 1 FROM quizzes q LEFT JOIN answers a ON a.quiz=q.id GROUP BY q.id "+
                "HAVING COUNT(a.slot)=0 OR MIN(a.slot)<>0 OR MAX(a.slot)<>COUNT(a.slot)-1 OR COUNT(a.slot)>q.total LIMIT 1");
        reject(db,"SELECT 1 FROM answers a JOIN quizzes q ON q.id=a.quiz WHERE a.mode NOT BETWEEN 0 AND 2 "+
                "OR (q.scope<>-1 AND a.mode<>q.scope) OR a.kind NOT IN (0,1) OR (q.kind<>2 AND a.kind<>q.kind) "+
                "OR a.at<0 OR a.day NOT BETWEEN -1000000 AND 1000000 OR a.correct NOT IN (0,1) OR "+
                "length(a.response)>80 OR NOT EXISTS (SELECT 1 FROM progress p WHERE p.card=a.card AND p.mode=a.mode AND p.reviews>0) LIMIT 1");
        reject(db,"SELECT 1 FROM early_reviews e JOIN answers a USING(quiz,slot) JOIN progress p "+
                "ON e.mode=p.mode AND e.card=p.card WHERE a.correct!=0 OR a.card!=e.card OR a.mode!=e.mode "+
                "OR e.due<=a.at OR e.due-a.at>172800000 OR e.due>=p.due OR p.reviews=0 LIMIT 1");
        reject(db,"SELECT 1 FROM exam_plan WHERE exam NOT BETWEEN -1000000 AND 1000000 OR reserve>1000000 LIMIT 1");
        reject(db,"SELECT 1 FROM auto_packs a JOIN packs p ON a.pack=p.id WHERE closed<>1 LIMIT 1");
        reject(db,"SELECT 1 FROM daily_rounds s LEFT JOIN daily_questions d ON d.day=s.day LEFT JOIN quizzes q ON q.id=s.uid "+
                "GROUP BY s.day HAVING length(s.uid)<>36 OR s.started<0 OR s.day NOT BETWEEN -1000000 AND 1000000 OR "+
                "COUNT(d.slot)=0 OR MAX(d.slot)+1<>COUNT(d.slot) OR (q.id IS NOT NULL AND "+
                "(q.kind<>2 OR q.scope<>-1 OR q.wrong_only<>0 OR q.total<>COUNT(d.slot) OR q.started<>s.started)) LIMIT 1");
        reject(db,"SELECT day,card FROM daily_questions EXCEPT "+
                "SELECT i.day,r.card FROM review_info i JOIN reviews r ON r.id=i.review");
        reject(db,"SELECT 1 FROM daily_questions d JOIN daily_rounds s USING(day) JOIN answers a ON a.quiz=s.uid AND a.slot=d.slot "+
                "WHERE a.card<>d.card OR a.kind<>d.kind LIMIT 1");
        BitSet studied=new BitSet();
        try(Cursor c=db.rawQuery("SELECT card FROM word_stats",null)){while(c.moveToNext())studied.set(c.getInt(0));}
        try(Cursor c=db.rawQuery("SELECT card,kind,choices FROM daily_questions",null)){
            while(c.moveToNext()){
                String choices=c.getString(2);
                if(c.getInt(1)==Quiz.SPELL){
                    if(!choices.isEmpty())throw invalid();
                    continue;
                }
                if(!choices.matches("[1-9][0-9]{0,7}(,[1-9][0-9]{0,7}){1,3}"))throw invalid();
                Set<Integer> seen=new HashSet<>();
                for(String token:choices.split(",")){
                    int choice=Integer.parseInt(token);
                    if(!studied.get(choice) || !seen.add(choice))throw invalid();
                }
                if(!seen.contains(c.getInt(0)))throw invalid();
            }
        }
    }
    private static void validateBooks(SQLiteDatabase db,WordIndex index) throws IOException {
        for(int i=1;i<Books.FIRST_CUSTOM;i++){
            if(longForQuery(db,"SELECT COUNT(*) FROM books WHERE id=? AND name=? COLLATE BINARY",
                    new String[]{""+i,WordIndex.NAMES[i]})!=1)throw invalid();
        }
        reject(db,"SELECT 1 FROM books WHERE trim(name)='' OR (exam IS NULL AND reserve<>0) LIMIT 1");
        try(Cursor c=db.rawQuery("SELECT name FROM books WHERE id>=5",null)){
            while(c.moveToNext()){
                try{if(!Notebooks.name(c.getString(0)).equals(c.getString(0)))throw invalid();}
                catch(IllegalArgumentException e){throw invalid();}
            }
        }
        reject(db,"SELECT 1 FROM book_days JOIN achievements USING(day) LIMIT 1");
        reject(db,"SELECT 1 FROM book_terms WHERE ref<0 OR ref>2147483646 OR (ref=0 AND trim(meaning)='') LIMIT 1");
        try(Cursor c=db.rawQuery("SELECT word,norm,meaning,ref FROM book_terms",null)){
            while(c.moveToNext()){
                String word=c.getString(0),key=c.getString(1);
                try{
                    BookImport.Entry term=new BookImport.Entry(word,c.getString(2),c.getInt(3));
                    if(!key.equals(term.norm) || !word.trim().equals(word))throw invalid();
                }catch(IllegalArgumentException e){throw invalid();}
                if(c.getInt(3)!=0){
                    Rules.Card card=index.card(c.getInt(3));
                    if(card==null || !card.word.equals(word))throw invalid();
                }
            }
        }
        reject(db,"SELECT 1 FROM book_progress p LEFT JOIN book_terms t ON t.book=p.book AND t.id=-p.card "+
                "WHERE p.book>=5 AND t.id IS NULL LIMIT 1");
        try(Cursor c=db.rawQuery("SELECT book,card FROM book_progress WHERE book<5",null)){
            while(c.moveToNext())if(!index.contains(c.getInt(0),c.getInt(1)))throw invalid();
        }
        reject(db,"SELECT book,card,reviews FROM book_progress EXCEPT SELECT book,card,COUNT(*) FROM book_reviews GROUP BY book,card");
        reject(db,"SELECT 1 FROM book_reviews r WHERE first<>(id=(SELECT min(id) FROM book_reviews "+
                "WHERE book=r.book AND card=r.card)) LIMIT 1");
        reject(db,"SELECT 1 FROM book_progress p JOIN book_reviews r ON r.id=(SELECT max(id) FROM book_reviews "+
                "WHERE book=p.book AND card=p.card) WHERE r.next_at<>p.due OR (p.early IS NOT NULL AND NOT EXISTS "+
                "(SELECT 1 FROM book_answers a WHERE a.book=p.book AND a.card=p.card AND a.correct=0)) LIMIT 1");
    }
    private static void validateFinishes(SQLiteDatabase db) throws IOException {
        // The first qualifying consecutive pair is permanent, even if the learner
        // later forgot the word. Use ledger order rather than the device clock.
        reject(db,"WITH ratings AS (SELECT id,card,grade,LAG(grade) OVER (PARTITION BY card ORDER BY id) AS prior FROM reviews), "+
                "unlocks AS (SELECT card,MIN(id) AS review FROM ratings WHERE grade=2 AND prior=2 GROUP BY card), "+
                "earned AS (SELECT card,day FROM unlocks JOIN review_info USING(review)) "+
                "SELECT 1 FROM earned e LEFT JOIN finishes f USING(card) WHERE f.card IS NULL OR e.day<>f.flash_day "+
                "UNION ALL SELECT 1 FROM finishes f LEFT JOIN earned e USING(card) WHERE e.card IS NULL LIMIT 1");
        reject(db,"SELECT card FROM finishes WHERE hits=1 EXCEPT SELECT card FROM answers WHERE correct=1");
        reject(db,"WITH attempts AS (SELECT card,day,correct,LAG(correct) OVER (PARTITION BY card ORDER BY rowid) AS prior FROM answers) "+
                "SELECT card,gold_day FROM finishes WHERE hits=2 EXCEPT SELECT card,day FROM attempts WHERE correct=1 AND prior=1");
    }
    static Report inspect(Local store,File file) throws IOException {
        String digest=verify(file);
        File stage=File.createTempFile("ccj-check-",".db",store.context.getCacheDir());
        try(Local local=new Local(store.context,store.catalog,stage.getAbsolutePath())){
            SQLiteDatabase db=local.getWritableDatabase();
            db.beginTransaction();
            try{
                long created=read(db,store.catalog,file);
                return new Report(db,created,digest);
            }finally{db.endTransaction();} // Preview is disposable. Never commit to the live database.
        }catch(SQLiteConstraintException e){throw invalid();}
        finally{SQLiteDatabase.deleteDatabase(stage);}
    }
    static File previous(Local store){
        try(Cursor c=store.getReadableDatabase().rawQuery("SELECT name FROM restore_undo WHERE id=1",null)){
            if(!c.moveToFirst())return null;
            String name=c.getString(0);
            if(!name.matches("ccj-undo-[a-zA-Z0-9_-]+[.]ccj"))return null;
            File file=new File(store.context.getNoBackupFilesDir(),name);
            return file.isFile()?file:null;
        }
    }
    static void replace(Local store,File file,String digest) throws IOException {
        if(!verify(file).equals(digest))throw new IOException("预览后文件发生了变化，请重新选择");
        File old=previous(store);
        File undo=File.createTempFile("ccj-undo-",".ccj",store.context.getNoBackupFilesDir());
        boolean committed=false;
        try{
            write(store,undo);
            // Ensure the recovery file can actually be imported before touching live records.
            inspect(store,undo);
            SQLiteDatabase db=store.getWritableDatabase();
            db.beginTransaction();
            try{
                read(db,store.catalog,file);
                db.execSQL("INSERT OR REPLACE INTO restore_undo VALUES(1,?)",new Object[]{undo.getName()});
                db.setTransactionSuccessful();
            }finally{db.endTransaction();}
            committed=true;
        }finally{
            // Only retire the old generation after the replacement and its undo pointer commit together.
            File discard=committed?old:undo;
            if(discard!=null && !discard.delete())android.util.Log.w("Chaiciji","Temporary snapshot retained");
        }
    }
}
