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
    private static final int FORMAT=5;
    private static final int[] PREVIOUS_TABLE_COUNTS={0,11,16,23,32};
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
        new Table("book_answers","iiisiiiiis"),new Table("book_days","iiii"),
        new Table("book_owned","iiiii"),new Table("book_finishes","iiiiin"),
        new Table("book_packs","iiiiii"),new Table("book_draws","iiin"),new Table("priority","iiii"),
        new Table("book_goal_days","ii"),new Table("play_rounds","siiiiii"),new Table("play_questions","siiiisis"),
        new Table("book_themes","ii"),new Table("custom_priority","ii")
    };
    static final class Report {
        final String digest;
        final long created,owned,reviews,answers,mistakes,packs,target,achievements;
        final long flash,gold;
        final long customBooks,terms,bookLearned,bookReviews,bookAnswers,queued,stars,bookPacks,bookFlash,bookGold;
        final int[] ownedByBook=new int[5];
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
            queued=longForQuery(db,"SELECT (SELECT COUNT(*) FROM priority)+(SELECT COUNT(*) FROM custom_priority)",null);
            stars=longForQuery(db,"SELECT COUNT(*) FROM play_rounds WHERE won=1",null);
            bookPacks=longForQuery(db,"SELECT COUNT(*) FROM book_packs",null);
            bookFlash=longForQuery(db,"SELECT COUNT(*) FROM book_finishes",null);
            bookGold=longForQuery(db,"SELECT COUNT(*) FROM book_finishes WHERE hits=2",null);
            try(Cursor c=db.rawQuery("SELECT book,count(*) FROM book_owned GROUP BY book",null)){
                while(c.moveToNext())ownedByBook[c.getInt(0)]=c.getInt(1);
            }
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
            db.execSQL("UPDATE sync_meta SET capture=0");
            for(int i=TABLES.length-1;i>=0;i--)db.delete(TABLES[i].name,null,null);
            int tables=format==FORMAT?TABLES.length:PREVIOUS_TABLE_COUNTS[format];
            for(int i=0;i<tables;i++){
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
            if(format<4){Album.backfill(db);Games.backfill(db);}
            validateGames(db,catalog.dictionary);
            validateAlbums(db,catalog.dictionary);
            db.execSQL("UPDATE sync_meta SET capture=1");
            return created;
        }
    }
    private static void reject(SQLiteDatabase db,String select) throws IOException {
        try(Cursor c=db.rawQuery(select,null)){if(c.moveToFirst())throw invalid();}
    }
    private static void validateGames(SQLiteDatabase db,WordIndex dictionary) throws IOException {
        reject(db,"SELECT 0,day FROM achievements UNION ALL SELECT book,day FROM book_days WHERE book<5 "+
            "EXCEPT SELECT book,day FROM book_goal_days");
        reject(db,"SELECT day FROM book_goal_days EXCEPT SELECT day FROM checkins");
        reject(db,"SELECT day FROM book_goal_days WHERE book=0 EXCEPT SELECT day FROM review_info");
        reject(db,"SELECT book,day FROM book_goal_days WHERE book>0 EXCEPT SELECT book,day FROM book_reviews");
        reject(db,"SELECT 1 FROM play_rounds r LEFT JOIN play_questions q USING(uid) GROUP BY r.uid "+
            "HAVING count(slot)=0 OR max(slot)+1<>count(slot) OR (daily=1 AND attempt<>0) OR "+
            "coalesce(max(CASE WHEN submitted=1 THEN slot+1 END),0)<>sum(submitted) LIMIT 1");
        reject(db,"SELECT 1 FROM play_rounds WHERE daily=0 GROUP BY book HAVING count(*)<>max(number) "+
            "OR sum(1-won)>1 OR max(CASE WHEN won=0 THEN number END)<>max(number)");
        reject(db,"SELECT 1 FROM play_questions WHERE (submitted=0 AND response<>'') OR (hint=1 AND kind<>0) LIMIT 1");
        reject(db,"SELECT 1 FROM play_rounds r JOIN play_questions q USING(uid) WHERE r.daily=0 "+
            "GROUP BY r.uid HAVING count(DISTINCT q.kind)>1 OR (r.number>1 AND min(q.kind)=4) OR "+
            "(r.number>2 AND min(q.kind)<>0)");
        reject(db,"SELECT 1 FROM play_rounds r JOIN daily_rounds d USING(uid) LIMIT 1");
        reject(db,"SELECT 1 FROM play_rounds r JOIN quizzes q ON r.uid=q.id WHERE r.book<>0 OR q.scope<>-1 "+
            "OR q.kind<>2 OR q.wrong_only<>0 OR q.started<>r.started OR q.total<>"+
            "(SELECT COUNT(*) FROM play_questions WHERE uid=r.uid) LIMIT 1");
        for(String table:new String[]{"answers","book_answers"}){
            boolean cet=table.equals("answers");
            reject(db,"SELECT 1 FROM "+table+" a LEFT JOIN play_rounds r ON r.uid=a.quiz WHERE a.kind IN(4,5) AND r.uid IS NULL LIMIT 1");
            reject(db,"SELECT 1 FROM play_questions q JOIN play_rounds r USING(uid) LEFT JOIN "+table+
                    " a ON a.quiz=r.uid AND a.slot=q.slot WHERE "+(cet?"r.book=0":"r.book>0")+
                    " AND ((a.quiz IS NULL)<>(q.submitted=0 AND r.attempt=0) OR a.card<>q.card OR a.kind<>q.kind "+
                    (cet?"":"OR a.book<>r.book ")+"OR (r.attempt=0 AND q.response<>a.response)) LIMIT 1");
            reject(db,"SELECT 1 FROM "+table+" a JOIN play_rounds r ON r.uid=a.quiz LEFT JOIN play_questions q "+
                    "ON r.uid=q.uid AND q.slot=a.slot WHERE q.slot IS NULL OR "+(cet?"r.book<>0":"r.book<>a.book")+" LIMIT 1");
        }
        Map<Integer,Set<Integer>> known=new HashMap<>();
        try(Cursor c=db.rawQuery("SELECT 0,card FROM word_stats UNION ALL SELECT book,card FROM book_progress WHERE book<5",null)){
            while(c.moveToNext())known.computeIfAbsent(c.getInt(0),k->new HashSet<>()).add(c.getInt(1));
        }
        try(Cursor c=db.rawQuery("SELECT uid FROM play_rounds",null)){
            while(c.moveToNext()){
                Games.Round r=Games.load(db,dictionary,c.getString(0));
                Set<Integer> studied=known.getOrDefault(r.book,Collections.emptySet());
                Set<String> used=new HashSet<>();
                for(Quiz.Question q:r.quiz.questions){
                    if(q.word==null || !studied.contains(q.word.id) || !used.add(q.word.spell))throw invalid();
                    if((r.daily && q.kind>3) || (!r.daily && (q.kind==1 || q.kind==3)) ||
                            q.kind==Quiz.CLOZE && Quiz.mask(q.word).isEmpty() ||
                            q.kind==Quiz.SPELL && q.word.primaryReading()==null ||
                            q.kind==Quiz.ARRANGE && !Games.arrangeable(q.word))throw invalid();
                    if(q.kind==Quiz.CHOICE){
                        if(q.options.size()<2 || q.options.size()>4 || !q.options.contains(q.word))throw invalid();
                        Set<String> labels=new HashSet<>();
                        for(Rules.Card word:q.options)if(word==null || !studied.contains(word.id) || !labels.add(word.spell))throw invalid();
                    }else if(!q.options.isEmpty())throw invalid();
                }
                if(r.won!=r.passed())throw invalid();
            }
        }catch(NumberFormatException e){throw invalid();}
        try(Cursor c=db.rawQuery("SELECT book,theme FROM book_themes",null)){
            while(c.moveToNext())if(!Games.unlocked(db,c.getInt(0),c.getInt(1)))throw invalid();
        }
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
        reject(db,"SELECT 1 FROM quizzes WHERE length(id)<>36 OR started<0 OR kind NOT BETWEEN 0 AND 3 OR "+
                "scope NOT BETWEEN -1 AND 2 OR total NOT BETWEEN 1 AND 20 OR wrong_only NOT IN (0,1) LIMIT 1");
        reject(db,"SELECT 1 FROM quizzes q LEFT JOIN answers a ON a.quiz=q.id GROUP BY q.id "+
                "HAVING COUNT(a.slot)=0 OR MIN(a.slot)<>0 OR MAX(a.slot)<>COUNT(a.slot)-1 OR COUNT(a.slot)>q.total LIMIT 1");
        reject(db,"SELECT 1 FROM answers a JOIN quizzes q ON q.id=a.quiz WHERE a.mode NOT BETWEEN 0 AND 2 "+
                "OR (q.scope<>-1 AND a.mode<>q.scope) OR a.kind NOT IN (0,1,3,4,5) OR (q.kind<>2 AND a.kind<>q.kind) "+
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
    private static void validateAlbums(SQLiteDatabase db,WordIndex index) throws IOException {
        try(Cursor c=db.rawQuery("SELECT book,card FROM priority",null)){
            while(c.moveToNext()){
                int b=c.getInt(0),id=c.getInt(1);
                if(b==0?(index.card(id)==null || index.card(id).level==0):!index.contains(b,id))throw invalid();
            }
        }
        reject(db,"SELECT 1 FROM book_packs p WHERE shown<1 OR (closed=1 AND shown<>count) OR "+
            "count<>(SELECT COUNT(*) FROM book_draws d WHERE d.pack=p.id) LIMIT 1");
        reject(db,"SELECT 1 FROM book_draws d JOIN book_packs p ON p.id=d.pack WHERE slot>=count OR (slot<shown)<>(shown_at IS NOT NULL) LIMIT 1");
        try(Cursor c=db.rawQuery("SELECT p.id,book,card FROM book_draws d JOIN book_packs p ON p.id=d.pack ORDER BY p.id",null)){
            Set<String> seen=new HashSet<>();long last=0;
            while(c.moveToNext()){
                if(c.getLong(0)!=last){last=c.getLong(0);seen.clear();}
                int card=c.getInt(2);
                if(!index.contains(c.getInt(1),card) || !seen.add(index.card(card).spell))throw invalid();
            }
        }
        reject(db,"SELECT book,card FROM book_progress WHERE book<5 EXCEPT SELECT book,card FROM book_owned");
        reject(db,"SELECT book,card FROM book_packs p JOIN book_draws d ON p.id=d.pack WHERE shown_at IS NOT NULL EXCEPT SELECT book,card FROM book_owned");
        reject(db,"WITH seen AS (SELECT book,card,COUNT(*) AS n FROM book_packs p JOIN book_draws d ON p.id=d.pack "+
            "WHERE shown_at IS NOT NULL GROUP BY book,card) SELECT 1 FROM book_owned o LEFT JOIN seen USING(book,card) "+
            "WHERE copies<>learned+coalesce(n,0) OR (learned=1 AND NOT EXISTS (SELECT 1 FROM book_reviews r "+
            "WHERE r.book=o.book AND r.card=o.card AND r.first=1 AND r.at=o.first_at)) LIMIT 1");
        reject(db,"WITH ratings AS (SELECT id,book,card,grade,LAG(grade) OVER (PARTITION BY book,card ORDER BY id) AS prior "+
            "FROM book_reviews WHERE book<5), unlocks AS (SELECT MIN(id) AS id FROM ratings WHERE grade=2 AND prior=2 GROUP BY book,card), "+
            "earned AS (SELECT book,card,day FROM unlocks JOIN book_reviews USING(id)) "+
            "SELECT 1 FROM earned e LEFT JOIN book_finishes f USING(book,card) WHERE f.card IS NULL OR e.day<>f.flash_day "+
            "UNION ALL SELECT 1 FROM book_finishes f LEFT JOIN earned e USING(book,card) WHERE e.card IS NULL LIMIT 1");
        reject(db,"SELECT 1 FROM book_finishes f WHERE after_answer>0 AND NOT EXISTS (SELECT 1 FROM book_answers a WHERE "+
            "a.id=f.after_answer AND a.book=f.book AND a.card=f.card) LIMIT 1");
        try(Cursor c=db.rawQuery("SELECT f.book,f.card,f.hits,f.gold_day,a.correct,a.day FROM book_finishes f LEFT JOIN "+
                "book_answers a ON a.book=f.book AND a.card=f.card AND a.id>f.after_answer ORDER BY f.book,f.card,a.id",null)){
            long last=-1;int hits=0,expected=0;
            while(c.moveToNext()){
                long key=(c.getLong(0)<<32)|c.getLong(1);
                if(last!=key){
                    if(expected!=hits)throw invalid();
                    hits=0;expected=c.getInt(2);last=key;
                }
                if(hits<2){
                    hits=c.getInt(4)==1?hits+1:0;
                    if(hits==2 && c.getLong(3)!=c.getLong(5))throw invalid();
                }
            }
            if(expected!=hits)throw invalid();
        }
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
        return inspect(store.context,store.catalog,file);
    }
    static void validateMerged(SQLiteDatabase db,Catalog catalog)throws IOException{
        validate(db,catalog.byId.length-1);
        validateBooks(db,catalog.dictionary);
        validateFinishes(db);
        validateGames(db,catalog.dictionary);
        validateAlbums(db,catalog.dictionary);
    }
    // Independent of the live database. Scheduled jobs can validate a snapshot
    // on their own worker while grades continue to be committed.
    static Report inspect(android.content.Context context,Catalog catalog,File file) throws IOException {
        String digest=verify(file);
        File stage=File.createTempFile("ccj-check-",".db",context.getCacheDir());
        try(Local local=new Local(context,catalog,stage.getAbsolutePath())){
            SQLiteDatabase db=local.getWritableDatabase();
            db.beginTransaction();
            try{
                long created=read(db,catalog,file);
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
                SyncStore.restored(db);
                StudyTime.clear(db);
                db.execSQL("INSERT OR REPLACE INTO restore_undo VALUES(1,?)",new Object[]{undo.getName()});
                db.setTransactionSuccessful();
            }finally{db.endTransaction();}
            committed=true;
            FolderSync.restored(store.context);
        }finally{
            // Only retire the old generation after the replacement and its undo pointer commit together.
            File discard=committed?old:undo;
            if(discard!=null && !discard.delete())android.util.Log.w("Chaiciji","Temporary snapshot retained");
        }
    }
}
