package com.chaiciji.app;

import android.content.Context;
import android.database.sqlite.SQLiteDatabase;
import androidx.test.platform.app.InstrumentationRegistry;
import java.util.*;
import java.io.*;
import org.junit.*;
import static android.database.DatabaseUtils.longForQuery;
import static org.junit.Assert.*;
import static com.chaiciji.app.Rules.*;
import static com.chaiciji.app.Store.*;

public class BooksTest {
    private static final Context context=InstrumentationRegistry.getInstrumentation().getTargetContext();
    private static Catalog catalog;
    private Local store;
    private SQLiteDatabase db;
    private long now,day;
    @BeforeClass public static void load() throws Exception {catalog=readLibrary(context);}
    @Before public void begin(){
        store=new Local(context,catalog,null);
        db=store.getWritableDatabase();
        now=System.currentTimeMillis();day=Learning.day(now);
    }
    @After public void close(){store.close();}

    @Test public void independentRatingsEvenForTheSameCardAndOnlyOneCalendarDay(){
        for(int book=1;book<=2;book++){
            Books.goal(store,book,1,null,now);
            assertTrue(Books.grade(store,book,2778,0,2,now));
            assertFalse(Books.grade(store,book,2778,0,2,now));
            assertTrue(store.state().learning.achieved);
            assertEquals(1,store.state().books.get(book).fresh);
            assertEquals(0,store.state().books.get(book+1).learned.size());
        }
        assertEquals(1,longForQuery(db,"SELECT count(*) FROM checkins",null));
        State s=store.state();
        assertEquals(0,s.owned);assertEquals(0,s.draws);assertTrue(s.learning.words.isEmpty());
        assertEquals(0,s.rewards.tier(2778));
        assertTrue(Statistics.read(db,-1,day).days.get(day).achieved);
        assertThrows(IllegalArgumentException.class,()->Books.grade(store,3,2778,0,2,now));
        assertEquals(0,longForQuery(db,"SELECT count(*) FROM progress",null));
    }

    @Test public void wrongAnswersAdvanceOnlyThisBookAndDoNotChangeRatings(){
        Books.grade(store,1,100012,0,2,now);
        Books.grade(store,2,100012,0,2,now);
        String id=UUID.randomUUID().toString();
        assertTrue(Books.answer(store,1,100012,id,0,Quiz.SPELL,"a",now));
        assertFalse(Books.answer(store,1,100012,id,0,Quiz.SPELL,"ability",now));
        Books.Volume high=store.state().books.get(1);
        assertEquals(1,high.answered);assertEquals(1,high.mistakes.size());
        assertEquals(Learning.tomorrow(now),high.learned.get(100012).due);
        assertEquals(now+3*DAY,store.state().books.get(2).learned.get(100012).due);
        assertEquals(now+3*DAY,longForQuery(db,"SELECT next_at FROM book_reviews WHERE book=1",null));
        Books.grade(store,1,100012,1,0,now);
        Books.answer(store,1,100012,id,1,Quiz.SPELL,"a",now);
        assertEquals(now+15*60_000,store.state().books.get(1).learned.get(100012).due);
        Books.answer(store,1,100012,id,2,Quiz.SPELL,"Ability",now);
        assertEquals(1,store.state().books.get(1).right);
        assertTrue(store.state().books.get(1).mistakes.isEmpty());
        assertEquals(0,longForQuery(db,"SELECT count(*) FROM answers",null));
    }

    @Test public void plansAndReviewOnlyDaysDoNotChangeTheManualGoal(){
        Books.goal(store,4,12,ExamPlan.start(0,day+11,1,day),now);
        Books.Volume volume=store.state().books.get(4);
        assertEquals(703,volume.required);
        assertEquals(12,volume.target);
        assertNull(store.state().learning.plan);
        assertEquals(10,store.state().learning.target);
        Books.grade(store,4,100012,0,0,now);
        assertEquals(703,store.state().books.get(4).required);
        assertEquals(1,store.state().books.get(4).due(now+16*60_000));
        assertEquals(0,Books.read(db,catalog.dictionary,now+10*DAY).get(4).required);
        assertEquals(12,Books.read(db,catalog.dictionary,now+12*DAY).get(4).required);
        assertFalse(store.state().learning.achieved);
    }

    @Test public void backupRestoresIndependentBooksTestsAndUndo() throws Exception {
        Books.goal(store,1,1,ExamPlan.start(0,day+31,4,day),now);
        Books.grade(store,1,100012,0,2,now);
        Books.answer(store,1,100012,UUID.randomUUID().toString(),0,Quiz.SPELL,"x",now);
        File file=File.createTempFile("book",".ccj",context.getCacheDir());
        try{
            Backup.write(store,file);
            Books.grade(store,2,100012,0,1,now);
            Backup.Report preview=Backup.inspect(store,file);
            assertEquals(1,preview.bookLearned);assertEquals(1,preview.bookAnswers);
            assertEquals(1,store.state().books.get(2).learned.size());
            Backup.replace(store,file,preview.digest);
            Books.Volume high=store.state().books.get(1);
            assertEquals(day+31,high.plan.exam);assertEquals(1,high.mistakes.size());
            assertEquals(0,store.state().books.get(2).learned.size());
            File undo=Backup.previous(store);
            Backup.replace(store,undo,Backup.inspect(store,undo).digest);
            assertEquals(1,store.state().books.get(2).learned.size());
        }finally{
            file.delete();
            File undo=Backup.previous(store);
            if(undo!=null)undo.delete();
        }
    }
}
