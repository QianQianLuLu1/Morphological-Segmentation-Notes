package com.chaiciji.app;

import android.content.Context;
import android.database.sqlite.SQLiteDatabase;
import androidx.test.platform.app.InstrumentationRegistry;
import java.io.File;
import java.util.*;
import org.junit.*;
import static com.chaiciji.app.Store.*;
import static org.junit.Assert.*;

/** Disposable local databases only. No microphone, folder grant or real study data required. */
public class AdaptiveGoalTest {
    private final Context context=InstrumentationRegistry.getInstrumentation().getTargetContext();
    private final String name="timings-"+UUID.randomUUID()+".db";
    private Local store;
    private SQLiteDatabase db;
    @Before public void start()throws Exception{
        store=new Local(context,readLibrary(context),name);
        db=store.getWritableDatabase();
    }
    @After public void finish(){
        if(store!=null){
            File undo=Backup.previous(store);
            if(undo!=null)undo.delete();
            store.close();
        }
        context.deleteDatabase(name);
    }

    @Test public void onlyCommittedRatingsContributeAndModesShareTheRecentDenominator(){
        long now=System.currentTimeMillis();
        Priority.set(store,0,1,0,true,now);
        Rules.Progress pending=store.state().modes.get(0).get(1);
        store.grade(0,pending,0,now,8_000);
        store.grade(0,pending,1,now,7_000);
        store.add(1,1);
        store.grade(1,store.state().modes.get(1).get(1),2,now,3_000);
        store.grade(0,store.state().modes.get(0).get(1),1,now,5_000);
        State s=store.state();
        assertEquals(2,s.timing.pace(0).newCount());
        assertEquals(1,s.timing.pace(0).reviewCount());
        assertEquals(1,s.weak.recentCount(0));
        assertEquals(1,s.weak.list(0,-1).size());
        int word=s.books.get(1).words.get(0).id;
        assertTrue(Books.grade(store,1,word,0,2,now,8_000));
        assertFalse(Books.grade(store,1,word,0,2,now,5_000));
        assertTrue(Books.grade(store,1,word,1,2,now,0));
        assertEquals(1,store.state().timing.pace(1).newCount());
        assertEquals(0,store.state().timing.pace(1).reviewCount());
    }
    @Test public void keepsOnlySevenDatesAndBoundsEachBookAndKind(){
        long today=Learning.day(System.currentTimeMillis());
        db.beginTransaction();
        try{
            StudyTime.record(db,1,true,today-7,3_000);
            StudyTime.record(db,1,true,today-6,9_000);
            StudyTime.record(db,1,true,today,10_000);
            for(int i=0;i<300;i++)StudyTime.record(db,0,false,today,3_000+i);
            assertEquals(256,StudyTime.read(db,today).pace(0).reviewCount());
            assertEquals(2,StudyTime.read(db,today).pace(1).newCount());
            assertEquals(1,StudyTime.read(db,today-1).pace(1).newCount());
            assertEquals(1,StudyTime.read(db,today+1).pace(1).newCount());
        }finally{db.endTransaction();}
    }
    @Test public void deletionAndRestoreCannotTransferTimings()throws Exception{
        int book=Notebooks.create(store,"本机用时");
        long day=Learning.day(System.currentTimeMillis());
        StudyTime.record(db,book,true,day,5_000);
        StudyTime.record(db,0,false,day,5_000);
        Notebooks.delete(store,book);
        assertEquals(0,store.state().timing.pace(book).newCount());
        assertEquals(1,store.state().timing.pace(0).reviewCount());
        File backup=File.createTempFile("samples-",".ccj",context.getCacheDir());
        try{
            Backup.write(store,backup);
            Backup.Report preview=Backup.inspect(store,backup);
            assertEquals(1,store.state().timing.pace(0).reviewCount());
            Backup.replace(store,backup,preview.digest);
            assertEquals(0,store.state().timing.pace(0).reviewCount());
        }finally{backup.delete();}
    }
}
