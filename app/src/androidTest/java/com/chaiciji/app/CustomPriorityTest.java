package com.chaiciji.app;

import android.content.Context;
import android.database.DatabaseUtils;
import android.database.sqlite.SQLiteDatabase;
import androidx.test.platform.app.InstrumentationRegistry;
import java.io.*;
import java.time.*;
import java.util.*;
import org.junit.*;
import static com.chaiciji.app.Store.*;
import static org.junit.Assert.*;

public class CustomPriorityTest {
    private static final Context context=InstrumentationRegistry.getInstrumentation().getTargetContext();
    private static Catalog catalog;
    private Local store;
    private SQLiteDatabase db;
    private int book,other,first,second,copy;
    private long now;

    @BeforeClass public static void load() throws Exception {catalog=readLibrary(context);}
    @Before public void open(){
        store=new Local(context,catalog,null);
        db=store.getWritableDatabase();
        now=LocalDate.now().atTime(12,0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
        book=Notebooks.create(store,"课堂词表");
        other=Notebooks.create(store,"周末练习");
        BookImport.Entry word=BookImport.Entry.reference(catalog.byId[2492]);
        Notebooks.add(store,book,List.of(new BookImport.Entry("stagehand","舞台工作人员",0),word));
        Notebooks.add(store,other,List.of(word));
        State state=store.state();
        first=state.books.get(book).words.get(0).id;
        second=state.books.get(book).words.get(1).id;
        copy=state.books.get(other).words.get(0).id;
    }
    @After public void close(){
        File undo=Backup.previous(store);
        if(undo!=null)undo.delete();
        store.close();
    }

    @Test public void newWordsWaitForTheirOwnSubmittedGradeAndNeverJoinAnAlbum(){
        assertTrue(first<0 && second<0 && copy<0);
        assertNotEquals(second,copy);
        Priority.set(store,book,second,1,true,now);
        Priority.set(store,book,second,2,true,now+1);
        Notebooks.edit(store,book,second,"不可能的");
        State before=store.state();
        Books.Volume volume=before.books.get(book);
        assertEquals(Map.of(second,now),volume.customPriority);
        assertTrue(before.books.get(other).customPriority.isEmpty());
        assertEquals(second,volume.next(before.dictionary,false,now).id);
        assertNull(volume.next(before.dictionary,true,now));
        assertEquals(0,volume.fresh);assertEquals(0,volume.answered);
        assertTrue(volume.learned.isEmpty());assertTrue(volume.mistakes.isEmpty());
        assertFalse(before.learning.achieved);
        assertFalse(Books.grade(store,book,second,1,2,now+2));
        assertTrue(store.state().books.get(book).customPriority.containsKey(second));
        assertTrue(Books.grade(store,book,second,0,2,now+3));
        State after=store.state();
        assertTrue(after.books.get(book).customPriority.isEmpty());
        assertEquals(first,after.books.get(book).next(after.dictionary,false,now+4).id);
        assertEquals(1,after.books.get(book).fresh);
        assertEquals(0,after.owned);assertTrue(after.album(0).queued.isEmpty());
    }
    @Test public void manualRequestWinsButCancelRestoresQuizPenaltyAndOriginalInterval(){
        Books.grade(store,book,first,0,0,now-3_600_000);
        Books.grade(store,book,second,0,2,now-3);
        Books.answer(store,book,second,UUID.randomUUID().toString(),0,Books.TEXT,"?",now-2);
        Books.Volume initial=store.state().books.get(book);
        long penalty=initial.learned.get(second).due;
        assertTrue(penalty>now);
        Priority.set(store,book,second,1,true,now);
        Books.Volume ready=store.state().books.get(book);
        assertEquals(2,ready.due(now));
        assertEquals(second,ready.next(catalog.dictionary,true,now).id);
        assertEquals(Rules.ReviewOrder.MANUAL,ready.learned.get(second).order);
        Priority.set(store,book,second,1,false,now+1);
        Books.Volume canceled=store.state().books.get(book);
        assertEquals(penalty,canceled.learned.get(second).due);
        assertEquals(first,canceled.next(catalog.dictionary,true,now+1).id);
        assertEquals(1,canceled.learned.get(second).reviews);
        assertEquals(initial.mistakes,canceled.mistakes);
        assertEquals(1,canceled.answered);
    }
    @Test public void mixedBookBatchIsAtomicAndUndoOnlyRemovesItsOwnEntries(){
        ReviewBatch.Word cet=new ReviewBatch.Word(0,2492),custom=new ReviewBatch.Word(book,second);
        List<ReviewBatch.Word> changes=List.of(cet,custom,new ReviewBatch.Word(other,copy));
        assertThrows(IllegalArgumentException.class,()->Priority.batch(store,
                List.of(cet,custom,new ReviewBatch.Word(other,second)),1,now,true));
        assertTrue(store.state().album(0).queued.isEmpty());
        assertTrue(store.state().books.get(book).customPriority.isEmpty());
        assertThrows(IllegalArgumentException.class,()->Priority.set(store,book,2492,1,true,now));
        Priority.set(store,other,copy,1,true,now-1);
        Priority.batch(store,changes,1,now,true);
        Priority.set(store,book,second,1,false,now+1);
        Priority.set(store,book,second,1,true,now+2);
        Priority.batch(store,changes,1,now,false);
        State state=store.state();
        assertTrue(state.album(0).queued.isEmpty());
        assertEquals(Map.of(second,now+2),state.books.get(book).customPriority);
        assertEquals(Map.of(copy,now-1),state.books.get(other).customPriority);
    }
    @Test public void v5RoundTripKeepsOrderAndRemovingTermsOrBooksCascades() throws Exception {
        Priority.batch(store,List.of(new ReviewBatch.Word(book,second),new ReviewBatch.Word(book,first),
                new ReviewBatch.Word(other,copy),new ReviewBatch.Word(0,2492)),2,now,true);
        File file=File.createTempFile("custom-priority-",".ccj",context.getCacheDir());
        try{
            Backup.write(store,file);
            Notebooks.remove(store,book,second);
            Notebooks.delete(store,other);
            assertEquals(1,DatabaseUtils.queryNumEntries(db,"custom_priority"));
            Backup.Report report=Backup.inspect(store,file);
            assertEquals(4,report.queued);
            assertEquals(0,report.bookLearned);assertEquals(0,report.bookAnswers);
            Backup.replace(store,file,report.digest);
            State restored=store.state();
            assertEquals(List.of(second,first),new ArrayList<>(restored.books.get(book).customPriority.keySet()));
            assertEquals(second,restored.books.get(book).next(catalog.dictionary,false,now).id);
            assertEquals(Map.of(copy,now),restored.books.get(other).customPriority);
            assertTrue(restored.album(0).queued.containsKey(2492));
            File undo=Backup.previous(store);
            Backup.replace(store,undo,Backup.inspect(store,undo).digest);
            assertEquals(Map.of(first,now),store.state().books.get(book).customPriority);
            assertNull(store.state().books.get(other));
        }finally{file.delete();}
    }
    @Test public void orphanedRequestFailsPreviewEvenWithValidDigest() throws Exception {
        File file=File.createTempFile("orphan-priority-",".ccj",context.getCacheDir());
        try{
            db.setForeignKeyConstraintsEnabled(false);
            try{
                db.execSQL("INSERT INTO custom_priority VALUES(123456,1)");
                Backup.write(store,file);
            }finally{
                db.delete("custom_priority",null,null);
                db.setForeignKeyConstraintsEnabled(true);
            }
            assertThrows(IOException.class,()->Backup.inspect(store,file));
            assertNull(Backup.previous(store));
        }finally{file.delete();}
    }
}
