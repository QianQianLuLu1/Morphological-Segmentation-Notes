package com.chaiciji.app;

import android.content.Context;
import android.database.DatabaseUtils;
import android.database.sqlite.SQLiteDatabase;
import androidx.test.platform.app.InstrumentationRegistry;
import java.io.*;
import java.util.*;
import org.junit.*;
import static com.chaiciji.app.Store.*;
import static org.junit.Assert.*;

public class BackupTest {
    private final Context ctx=InstrumentationRegistry.getInstrumentation().getTargetContext();
    private final String name="transfer-"+UUID.randomUUID()+".db";
    private File file;
    private Local store;
    private long pack;
    private int card;
    private long next;
    @Before public void setup() throws Exception {
        store=new Local(ctx,readLibrary(ctx),name);
        file=File.createTempFile("backup-",".ccj",ctx.getCacheDir());
        store.open(0,5,1);
        pack=store.state().active.id;card=store.state().active.ids[0];
        store.advance(pack,1,0);
        SQLiteDatabase db=store.getWritableDatabase();
        long now=System.currentTimeMillis();
        Learning.target(db,1,now);
        store.grade(1,store.state().modes.get(1).get(card),1,now);
        next=Math.min(Learning.tomorrow(now),store.state().modes.get(1).get(card).due);
        Quiz.Question q=new Quiz.Question(store.state().card(card),Quiz.SPELL,List.of(),false);
        Learning.answer(db,new Quiz.Round(0,-1,false,List.of(q)),0,"wrong!",now);
        Backup.write(store,file);
        store.advance(pack,2,2);
        Learning.target(db,26,now);
        Learning.remove(db,card);
    }
    @After public void clean(){
        if(store!=null){
            File undo=Backup.previous(store);
            if(undo!=null)undo.delete();
            store.close();
        }
        ctx.deleteDatabase(name);if(file!=null)file.delete();
    }
    @Test public void previewNeverMutatesThenRestoreAndUndoRoundTrip() throws Exception {
        Backup.Report preview=Backup.inspect(store,file);
        assertEquals(2,preview.owned);assertEquals(1,preview.answers);assertEquals(1,preview.mistakes);
        assertEquals(3,store.state().owned);assertNull(Backup.previous(store));
        Backup.replace(store,file,preview.digest);
        State after=store.state();
        assertEquals(2,after.owned);assertEquals(2,after.active.shown);assertEquals(pack,after.active.id);
        assertEquals(1,after.learning.target);assertTrue(after.learning.achieved);assertTrue(after.learning.wrong(card));
        assertEquals(next,after.modes.get(1).get(card).due);
        assertEquals(1,after.weak.list(0,1).size());
        assertEquals(card,after.weak.list(0,1).get(0).card);
        assertEquals(WeakWords.INCORRECT,after.weak.list(0,1).get(0).reason);
        assertEquals(1,DatabaseUtils.queryNumEntries(store.getReadableDatabase(),"answers"));
        File undo=Backup.previous(store);
        assertTrue(undo.isFile());
        store.close();store=new Local(ctx,readLibrary(ctx),name);
        assertEquals(undo,Backup.previous(store));
        Backup.replace(store,undo,Backup.inspect(store,undo).digest);
        assertEquals(3,store.state().owned);assertEquals(3,store.state().active.shown);
        assertEquals(26,store.state().learning.target);assertFalse(store.state().learning.wrong(card));
    }
    @Test public void badFileAndChangedPreviewDoNotReplaceLocalRecords() throws Exception {
        Backup.Report preview=Backup.inspect(store,file);
        try(RandomAccessFile f=new RandomAccessFile(file,"rw")){
            f.seek(20);int old=f.read();f.seek(20);f.write(old^1);
        }
        assertThrows(IOException.class,()->Backup.inspect(store,file));
        assertThrows(IOException.class,()->Backup.replace(store,file,preview.digest));
        assertEquals(3,store.state().owned);assertNull(Backup.previous(store));
        Backup.write(store,file);
        assertThrows(IOException.class,()->Backup.replace(store,file,preview.digest));
        assertEquals(26,store.state().learning.target);
        try(RandomAccessFile f=new RandomAccessFile(file,"rw")){f.setLength(15);}
        assertThrows(IOException.class,()->Backup.inspect(store,file));
    }
    @Test public void interruptionDuringInsertionRollsBackAndKeepsPreviousUndo() throws Exception {
        Backup.Report report=Backup.inspect(store,file);
        Backup.replace(store,file,report.digest);
        store.advance(pack,2,0);
        File undo=Backup.previous(store);
        store.getWritableDatabase().execSQL("CREATE TEMP TRIGGER stop_import BEFORE INSERT ON answers BEGIN SELECT RAISE(ABORT,'test interruption'); END");
        assertThrows(Exception.class,()->Backup.replace(store,file,report.digest));
        assertEquals(3,store.state().owned);assertEquals(3,store.state().active.shown);
        assertEquals(undo,Backup.previous(store));assertTrue(undo.isFile());
        assertEquals(1,DatabaseUtils.queryNumEntries(store.getReadableDatabase(),"answers"));
    }
    @Test public void validDigestDoesNotOverrideLogicalInconsistencies() throws Exception {
        store.getWritableDatabase().execSQL("UPDATE collection SET copies=99");
        Backup.write(store,file);
        assertThrows(IOException.class,()->Backup.inspect(store,file));
    }
    @Test public void aValidDigestCannotCreateFlashOrGoldWithoutTheCorrespondingHistory() throws Exception {
        SQLiteDatabase db=store.getWritableDatabase();
        long now=System.currentTimeMillis(),day=Learning.day(now);
        Rewards.flash(db,card,day);
        Backup.write(store,file);
        assertThrows(IOException.class,()->Backup.inspect(store,file));
        for(int i=0;i<2;i++)store.grade(1,store.state().modes.get(1).get(card),2,now+i);
        Rewards.answer(db,card,true,day);Rewards.answer(db,card,true,day);
        Backup.write(store,file);
        assertThrows(IOException.class,()->Backup.inspect(store,file));
        assertNull(Backup.previous(store));
    }
    @Test public void lastStudyModeMustReferToAnActualRatingEvenWithValidDigest() throws Exception {
        store.getWritableDatabase().execSQL("UPDATE word_stats SET last_mode=2");
        Backup.write(store,file);
        assertThrows(IOException.class,()->Backup.inspect(store,file));
        assertNull(Backup.previous(store));
        assertEquals(3,store.state().owned);
    }
    @Test public void equalCountsStillShowLostAndAddedCardsBeforeReplacing() throws Exception {
        Backup.Report saved=Backup.inspect(store,file);
        String other="other-"+UUID.randomUUID()+".db";
        try(Local clean=new Local(ctx,store.catalog,other)){
            SQLiteDatabase db=clean.getWritableDatabase();
            int id=store.state().active.ids[2],second=store.state().active.ids[3];
            for(int c:new int[]{id,second}){
                db.execSQL("INSERT INTO packs VALUES(?,100,0,1,1,1)",new Object[]{c});
                db.execSQL("INSERT INTO draws VALUES(?,0,?,0,100)",new Object[]{c,c});
                db.execSQL("INSERT INTO collection VALUES(?,1,100)",new Object[]{c});
                clean.add(c,0);
            }
            clean.grade(0,clean.state().modes.get(0).get(id),2,System.currentTimeMillis());
            Backup.Report phone=new Backup.Report(db,System.currentTimeMillis(),"");
            assertEquals(saved.owned,phone.owned);
            assertEquals(saved.reviews,phone.reviews);
            assertEquals(2,saved.extraCards(phone));
            assertEquals(2,phone.extraCards(saved));
            assertEquals(1,phone.extraLearned(saved));
            assertEquals(0,saved.extraLearned(saved));
        }finally{ctx.deleteDatabase(other);}
    }
}
