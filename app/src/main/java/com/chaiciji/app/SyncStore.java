package com.chaiciji.app;

import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteException;
import android.database.sqlite.SQLiteStatement;
import java.io.*;
import java.util.*;
import static android.database.DatabaseUtils.*;
import static com.chaiciji.app.SyncLog.*;
import static com.chaiciji.app.SyncLog.Kind.*;

/** Local-only sync journal. The dirty marker is written by SQLite in the same transaction
 * as a user action. Batches are immutable and remain pending until a provider read-back. */
final class SyncStore {
    private SyncStore(){}
    record View(String group,boolean custom,boolean paused,long epoch,Set<String> seen) {}
    record Preview(long epoch,String summary,boolean needsConfirmation) {}
    private record Result(Preview preview,List<Batch> outgoing) {}

    static void install(SQLiteDatabase db){
        // Multiple devices can each have one incomplete pack. Existing app code still opens one at a time.
        db.execSQL("DROP INDEX IF EXISTS one_open");
        db.execSQL("DROP INDEX IF EXISTS unfinished_book_pack");
        db.execSQL("CREATE INDEX pending_pack ON packs(closed,id)");
        db.execSQL("CREATE INDEX pending_book_pack ON book_packs(book,closed,id)");
        db.execSQL("CREATE TABLE sync_meta(id INTEGER PRIMARY KEY CHECK(id=1),folder TEXT NOT NULL,device TEXT NOT NULL,"+
                "custom INTEGER NOT NULL,paused INTEGER NOT NULL,epoch INTEGER NOT NULL,clock INTEGER NOT NULL,"+
                "capture INTEGER NOT NULL,dirty INTEGER NOT NULL)");
        db.execSQL("INSERT INTO sync_meta VALUES(1,'',?,0,0,0,0,1,1)",new Object[]{uuid()});
        db.execSQL("CREATE TABLE sync_refs(kind TEXT NOT NULL,local INTEGER NOT NULL,gid TEXT NOT NULL,"+
                "PRIMARY KEY(kind,local),UNIQUE(kind,gid))");
        db.execSQL("CREATE TABLE sync_removals(card INTEGER PRIMARY KEY,at INTEGER NOT NULL)");
        db.execSQL("CREATE TABLE sync_deadlines(quiz TEXT NOT NULL,slot INTEGER NOT NULL,due INTEGER NOT NULL,PRIMARY KEY(quiz,slot))");
        db.execSQL("INSERT OR IGNORE INTO sync_deadlines SELECT quiz,slot,due FROM early_reviews");
        db.execSQL("CREATE TABLE sync_batches(id TEXT PRIMARY KEY,custom INTEGER NOT NULL,created INTEGER NOT NULL,"+
                "catalog TEXT NOT NULL,published INTEGER NOT NULL)");
        db.execSQL("CREATE TABLE sync_changes(rev TEXT PRIMARY KEY,parents TEXT NOT NULL,clock INTEGER NOT NULL,"+
                "device TEXT NOT NULL,entity TEXT NOT NULL,body BLOB NOT NULL,batch TEXT NOT NULL REFERENCES sync_batches(id))");
        db.execSQL("CREATE INDEX sync_batch_rows ON sync_changes(batch)");
        db.execSQL("CREATE TABLE sync_shadow(entity TEXT PRIMARY KEY,custom INTEGER NOT NULL,fingerprint TEXT NOT NULL)");
        // book_reviews uses INTEGER PRIMARY KEY. A later review may reuse the highest
        // rowid after a notebook deletion and must never inherit the earlier event ID.
        db.execSQL("CREATE TRIGGER sync_forget_review AFTER DELETE ON book_reviews BEGIN "+
                "DELETE FROM sync_refs WHERE kind='s' AND local=old.id; END");
        for(String table:new String[]{"answers","book_answers"})
            db.execSQL("CREATE TRIGGER sync_forget_"+table+" AFTER DELETE ON "+table+" BEGIN "+
                    "DELETE FROM sync_deadlines WHERE quiz=old.quiz AND slot=old.slot; END");
        for(String table:new String[]{"packs","draws","progress","reviews","goals","achievements","answers","exam_plan",
                "daily_rounds","daily_questions","books","book_terms","book_reviews","book_answers","book_days","book_packs",
                "book_draws","priority","book_goal_days","play_rounds","play_questions","book_themes","custom_priority","sync_removals"}){
            for(String action:new String[]{"INSERT","UPDATE","DELETE"}){
                db.execSQL("CREATE TRIGGER sync_"+table+"_"+action+" AFTER "+action+" ON "+table+
                        " WHEN (SELECT capture FROM sync_meta WHERE id=1)=1 BEGIN "+
                        "UPDATE sync_meta SET epoch=epoch+1,dirty=1 WHERE id=1; END");
            }
        }
    }
    static void deadline(SQLiteDatabase db,String quiz,int slot,long due){
        db.execSQL("INSERT OR REPLACE INTO sync_deadlines VALUES(?,?,?)",new Object[]{quiz,slot,due});
    }
    private static void clearJournal(SQLiteDatabase db){
        for(String t:new String[]{"sync_shadow","sync_changes","sync_batches"})db.delete(t,null,null);
        db.execSQL("UPDATE sync_meta SET clock=0,dirty=1,epoch=epoch+1");
    }
    static void restored(SQLiteDatabase db){
        clearJournal(db);
        db.delete("sync_refs",null,null);db.delete("sync_removals",null,null);db.delete("sync_deadlines",null,null);
        db.execSQL("INSERT INTO sync_deadlines SELECT quiz,slot,due FROM early_reviews");
        db.execSQL("UPDATE sync_meta SET paused=(folder<>'')");
    }
    static void disconnect(Store.Local local){
        SQLiteDatabase db=local.getWritableDatabase();
        db.beginTransaction();
        try{
            clearJournal(db);
            db.execSQL("UPDATE sync_meta SET folder='',custom=0,paused=0,device=?",new Object[]{uuid()});
            db.setTransactionSuccessful();
        }finally{db.endTransaction();}
    }
    static View view(Store.Local local){
        SQLiteDatabase db=local.getReadableDatabase();
        Set<String> seen=new HashSet<>();
        try(Cursor c=db.rawQuery("SELECT id FROM sync_batches WHERE published=1",null)){
            while(c.moveToNext())seen.add(c.getString(0));
        }
        try(Cursor c=db.rawQuery("SELECT folder,custom,paused,epoch FROM sync_meta WHERE id=1",null)){
            c.moveToFirst();
            return new View(c.getString(0),c.getInt(1)!=0,c.getInt(2)!=0,c.getLong(3),Collections.unmodifiableSet(seen));
        }
    }
    static Set<String> unconfirmed(Store.Local local){
        Set<String> ids=new HashSet<>();
        try(Cursor c=local.getReadableDatabase().rawQuery("SELECT id FROM sync_batches WHERE published=0",null)){
            while(c.moveToNext())ids.add(c.getString(0));
        }
        return Collections.unmodifiableSet(ids);
    }
    static Preview preview(Store.Local local,String group,boolean custom,List<Batch> incoming)throws IOException{
        return perform(local,group,custom,incoming,-1,false,false).preview;
    }
    static List<Batch> exchange(Store.Local local,String group,boolean custom,List<Batch> incoming,
                                long expectedEpoch,boolean confirmed)throws IOException{
        return perform(local,group,custom,incoming,expectedEpoch,confirmed,true).outgoing;
    }
    static void published(Store.Local local,Batch batch){
        SQLiteDatabase db=local.getWritableDatabase();
        db.execSQL("UPDATE sync_batches SET published=1 WHERE id=? AND custom=? "+
                "AND (SELECT folder FROM sync_meta WHERE id=1)=?",new Object[]{batch.id(),batch.custom()?1:0,batch.group()});
    }
    private static Edit edit(Cursor c)throws IOException{
        return new Edit(c.getString(0),c.getString(1),c.getLong(2),c.getString(3),
                decode(Key.parse(c.getString(4)),c.getBlob(5)));
    }
    private static SyncMerge read(SQLiteDatabase db,boolean custom)throws IOException{
        SyncMerge merge=new SyncMerge();
        try(Cursor c=db.rawQuery("SELECT rev,parents,clock,device,entity,body FROM sync_changes c JOIN sync_batches b "+
                "ON b.id=c.batch"+(custom?"":" WHERE b.custom=0"),null)){
            while(c.moveToNext())merge.add(edit(c));
        }
        return merge;
    }
    private static List<Batch> pending(SQLiteDatabase db,String group,boolean custom)throws IOException{
        List<Batch> result=new ArrayList<>();
        try(Cursor b=db.rawQuery("SELECT id,catalog,custom,created FROM sync_batches WHERE published=0"+
                (custom?"":" AND custom=0")+" ORDER BY rowid",null)){
            while(b.moveToNext()){
                List<Edit> edits=new ArrayList<>();
                try(Cursor c=db.rawQuery("SELECT rev,parents,clock,device,entity,body FROM sync_changes "+
                        "WHERE batch=? ORDER BY rowid",new String[]{b.getString(0)})){
                    while(c.moveToNext())edits.add(edit(c));
                }
                if(!edits.isEmpty())result.add(new Batch(group,b.getString(0),b.getString(1),b.getInt(2)!=0,
                        b.getLong(3),Collections.unmodifiableList(edits)));
            }
        }
        return result;
    }
    private static int append(SQLiteDatabase db,Batch b,boolean published,SyncMerge merge)throws IOException{
        if(!valid(b.id())||b.changes().isEmpty()||b.changes().size()>LIMIT)throw invalid();
        db.execSQL("INSERT OR IGNORE INTO sync_batches VALUES(?,?,?,?,?)",new Object[]{
                b.id(),b.custom()?1:0,b.created(),b.catalog(),published?1:0});
        int added=0;
        try(SQLiteStatement add=db.compileStatement("INSERT OR IGNORE INTO sync_changes VALUES(?,?,?,?,?,?,?)")){
            for(Edit e:b.changes()){
                if(e.row().key().custom()!=b.custom())throw invalid();
                merge.add(e);
                add.bindString(1,e.revision());add.bindString(2,e.parents());
                add.bindLong(3,e.clock());add.bindString(4,e.device());add.bindString(5,e.row().key().text());
                add.bindBlob(6,encode(e.row()));add.bindString(7,b.id());
                added+=add.executeUpdateDelete();
            }
        }
        if(published)db.execSQL("UPDATE sync_batches SET published=1 WHERE id=?",new Object[]{b.id()});
        return added;
    }
    private static void shadow(SQLiteDatabase db,boolean custom,Map<Key,Row> rows){
        db.delete("sync_shadow",custom?null:"custom=0",null);
        try(SQLiteStatement stmt=db.compileStatement("INSERT INTO sync_shadow VALUES(?,?,?)")){
            for(Row r:rows.values()){
                stmt.bindString(1,r.key().text());stmt.bindLong(2,r.key().custom()?1:0);
                stmt.bindString(3,r.fingerprint());stmt.executeInsert();
            }
        }
    }
    private static List<Row> changed(SQLiteDatabase db,boolean custom,Map<Key,Row> current){
        Map<Key,String> previous=new HashMap<>();
        try(Cursor c=db.rawQuery("SELECT entity,fingerprint FROM sync_shadow"+(custom?"":" WHERE custom=0"),null)){
            while(c.moveToNext())previous.put(Key.parse(c.getString(0)),c.getString(1));
        }
        List<Row> updates=new ArrayList<>();
        for(Row r:current.values())if(!r.fingerprint().equals(previous.remove(r.key())))updates.add(r);
        for(Key removed:previous.keySet())updates.add(new Row(removed,Collections.emptyList()));
        updates.sort(Comparator.comparing(r->r.key().text()));
        return updates;
    }
    private static long collect(Store.Local store,String group,SyncMerge merge,long clock,List<Row> updates)throws IOException{
        SQLiteDatabase db=store.getWritableDatabase();
        String device=stringForQuery(db,"SELECT device FROM sync_meta WHERE id=1",null);
        for(boolean custom:new boolean[]{false,true}){
            List<Edit> changes=new ArrayList<>();
            for(Row row:updates)if(row.key().custom()==custom){
                String parents=merge.parents(row.key());
                String revision=stable(device+"/"+parents+"/"+row.fingerprint()+"/"+(++clock));
                changes.add(new Edit(revision,parents,clock,device,row));
            }
            if(!changes.isEmpty())append(db,new Batch(group,uuid(),store.catalog.digest,custom,System.currentTimeMillis(),changes),false,merge);
        }
        return clock;
    }

    private static Result perform(Store.Local local,String group,boolean custom,List<Batch> incoming,
                                  long expected,boolean confirmed,boolean commit)throws IOException{
        if(!valid(group))throw invalid();
        SQLiteDatabase db=local.getWritableDatabase();
        View before=view(local);
        if(commit && expected!=before.epoch)throw new IOException("预览后学习记录已变化，请重新预览。");
        boolean link=!group.equals(before.group);
        boolean approval=link||custom!=before.custom||before.paused;
        if(commit && approval && !confirmed)throw new IOException("请先核对同步范围并确认合并。");
        File prior=null,undo=null;
        boolean success=false;
        try{
            if(commit && !incoming.isEmpty()){
                prior=Backup.previous(local);
                undo=File.createTempFile("ccj-undo-",".ccj",local.context.getNoBackupFilesDir());
                Backup.write(local,undo);
                Backup.inspect(local,undo);
            }
            db.beginTransaction();
            Result result;
            try{
                if(link)clearJournal(db);
                db.execSQL("UPDATE sync_meta SET folder=?,custom=?,paused=0,capture=0",new Object[]{group,custom?1:0});
                long clock=longForQuery(db,"SELECT clock FROM sync_meta",null);
                boolean dirty=approval||longForQuery(db,"SELECT dirty FROM sync_meta",null)!=0;
                int added=0;
                boolean future=false;
                SyncMerge merge=null;
                if(dirty||!incoming.isEmpty()){
                    merge=read(db,custom);
                    Map<Key,Row> snapshot=SyncRows.capture(db,custom);
                    if(dirty){
                        List<Row> edits=changed(db,custom,snapshot);
                        clock=collect(local,group,merge,clock,edits);
                    }
                    int volume=0;
                    for(Batch batch:incoming){
                        if(!group.equals(batch.group()) || batch.custom()&&!custom)throw invalid();
                        if(!local.catalog.digest.equals(batch.catalog()))throw new IOException("两台设备的词库版本不同，请先更新至相同版本。");
                        if(!link && before.seen.contains(batch.id()))continue;
                        if((volume+=batch.changes().size())>LIMIT)throw new IOException("本次合并的记录过多，请检查同步文件夹。");
                        if(batch.created()>System.currentTimeMillis()+86_400_000L)future=true;
                        for(Edit e:batch.changes())clock=Math.max(clock,e.clock());
                        added+=append(db,batch,true,merge);
                    }
                    if(added>0){
                        merge.resolve();
                        new SyncReplay(local,custom,merge.rows.values()).apply();
                        snapshot=SyncRows.capture(db,custom);
                        clock=collect(local,group,merge,clock,merge.decisions(snapshot));
                        approval|=merge.conflicts>0 || future;
                    }
                    shadow(db,custom,snapshot);
                }
                if(commit && approval && !confirmed)throw new IOException("检测到需要核对的变动，请在同步页面预览并确认。");
                if(added>0 && undo!=null)db.execSQL("INSERT OR REPLACE INTO restore_undo VALUES(1,?)",new Object[]{undo.getName()});
                db.execSQL("UPDATE sync_meta SET clock=?,capture=1,dirty=0,epoch=epoch+1",new Object[]{clock});
                List<Batch> outgoing=pending(db,group,custom);
                int count=0;
                for(Batch b:outgoing)count+=b.changes().size();
                String totals="内置 5 本"+(custom?"及自建词书":"，不含自建词书")+
                        "\n接收 "+added+" 条变动 · 待写入 "+count+" 条变动"+
                        "\n合并后共学习 "+longForQuery(db,"SELECT (SELECT count(*) FROM word_stats)+"+
                                "(SELECT count(*) FROM book_progress"+(custom?"":" WHERE book<5")+")",null)+" 个词次，"+
                        longForQuery(db,"SELECT count(*) FROM checkins",null)+" 天达标。";
                if(before.paused)totals+="\n已恢复过备份。确认后会与文件夹中保留的历史重新合并。";
                if(future)totals+="\n另一台设备的日期超前一天以上，请先核对设备时间。";
                if(merge!=null && merge.conflicts>0)totals+="\n检测到 "+merge.conflicts+" 处冲突。\n"+String.join("\n",merge.details);
                if(added>0)totals+="\n可在备份页撤销最近一次合并。";
                result=new Result(new Preview(before.epoch,totals,approval),outgoing);
                if(commit)db.setTransactionSuccessful();
                if(added==0)prior=null;
            }finally{db.endTransaction();}
            success=commit && undo!=null && undo.equals(Backup.previous(local));
            return result;
        }catch(SQLiteException|IllegalArgumentException|IndexOutOfBoundsException bad){
            throw new IOException("同步记录无法合并，已保留原数据。请检查文件和版本。",bad);
        }finally{ProtectedFile.discard(success?prior:undo);}
    }
}
