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

    @Test public void expiredQuizCannotScoreAfterMidnightAndRestoreKeepsTheFirstAnswer(){
        Books.goal(store,1,1,null,now);
        Books.grade(store,1,100012,0,2,now);
        Quiz.Question q=Books.quickQuiz(db,store.state().books.get(1),new Random(0)).get(0);
        String uid=UUID.randomUUID().toString();
        assertNull(Books.submitQuizAnswer(store,1,q,uid,0,"ability",day,Learning.tomorrow(now)));
        assertEquals(0,store.state().books.get(1).answered);
        assertEquals("",Books.submitQuizAnswer(store,1,q,uid,0,"",day,now));
        assertEquals("",Books.submitQuizAnswer(store,1,q,uid,0,"ability",day,now));
        State state=store.state();
        Books.Volume v=state.books.get(1);
        assertEquals(1,v.answered);assertEquals(0,v.right);
        assertTrue(v.mistakes.contains(100012));
        assertTrue(state.learning.achieved);
        assertEquals(1,v.learned.get(100012).reviews);
        assertTrue(v.learned.get(100012).due<=Learning.tomorrow(now));
    }

    @Test public void quickRoundsUseTodaysNewAndReviewedWordsOfOneBookOnly(){
        for(int book=1;book<Books.FIRST_CUSTOM;book++){
            Books.Volume v=store.state().books.get(book);
            assertTrue(Books.quickQuiz(db,v,new Random(0)).isEmpty());
            List<Card> unique=new ArrayList<>();
            Set<String> spells=new HashSet<>();
            for(Card c:v.words)if(spells.add(c.spell)){
                unique.add(c);if(unique.size()==3)break;
            }
            int old=unique.get(0).id,review=unique.get(1).id,fresh=unique.get(2).id;
            long earlier=now-2*DAY;
            Books.grade(store,book,old,0,2,earlier);
            Books.grade(store,book,review,0,2,earlier);
            Books.grade(store,book,review,1,2,now);
            Books.grade(store,book,fresh,0,2,now);
            Books.grade(store,book,fresh,1,2,now);
            Books.answer(store,book,old,UUID.randomUUID().toString(),0,Quiz.SPELL,"?",now);
            v=store.state().books.get(book);
            List<Quiz.Question> questions=Books.quickQuiz(db,v,new Random(1));
            assertEquals(2,questions.size());
            assertEquals(Set.of(fresh,review),Set.of(questions.get(0).word.id,questions.get(1).word.id));
            Books.Volume tomorrow=Books.read(db,catalog.dictionary,Learning.tomorrow(now)).get(book);
            assertTrue(Books.quickQuiz(db,tomorrow,new Random(1)).isEmpty());
        }
        int custom=Notebooks.create(store,"自定义范围");
        Notebooks.add(store,custom,List.of(BookImport.Entry.reference(catalog.byId[2778])));
        Books.grade(store,custom,store.state().books.get(custom).words.get(0).id,0,2,now);
        assertTrue(Books.quickQuiz(db,store.state().books.get(custom),new Random(0)).isEmpty());
    }

    @Test public void customBookCRUDKeepsItsTermsSeparateAndDeletesOnlyTheChosenHistory() throws Exception {
        int a=Notebooks.create(store,"  技术英语 "),b=Notebooks.create(store,"生活");
        assertEquals("技术英语",store.state().books.get(a).name);
        assertThrows(IllegalArgumentException.class,()->Notebooks.create(store,"技术英语"));
        assertThrows(IllegalArgumentException.class,()->Notebooks.delete(store,1));
        Notebooks.rename(store,b,"日常用语");
        assertEquals("日常用语",store.state().books.get(b).name);
        BookImport.Entry known=BookImport.Entry.reference(catalog.byId[2779]);
        BookImport.Entry other=new BookImport.Entry("stagehand","舞台工作人员",0);
        assertEquals(2,Notebooks.add(store,a,Arrays.asList(known,other,known)));
        assertEquals(1,Notebooks.add(store,b,Collections.singletonList(other)));
        Books.Volume volume=store.state().books.get(a);
        assertEquals(2,volume.words.size());
        Card lead=volume.words.get(0),manual=volume.words.get(1);
        assertTrue(lead.id<0);assertEquals("lɛd",lead.primaryReading().usIpa);
        assertNull(manual.primaryReading());
        Books.goal(store,a,1,null,now);Books.grade(store,a,manual.id,0,2,now);
        Books.answer(store,a,manual.id,UUID.randomUUID().toString(),0,Books.TEXT,"stagehand",now);
        assertTrue(store.state().learning.achieved);
        Notebooks.edit(store,a,manual.id,"后台工作人员");
        assertEquals("后台工作人员",store.state().books.terms.get(manual.id).meaning);
        assertEquals(1,store.state().books.get(a).learned.size());
        File file=File.createTempFile("custom",".ccj",context.getCacheDir());
        try{
            Backup.write(store,file);
            Notebooks.remove(store,a,manual.id);
            assertEquals(0,store.state().books.get(a).learned.size());
            assertEquals(0,store.state().books.get(a).answered);
            Notebooks.delete(store,a);
            assertNull(store.state().books.get(a));
            assertTrue(store.state().learning.achieved);
            assertEquals(1,store.state().books.get(b).words.size());
            Backup.Report report=Backup.inspect(store,file);
            assertEquals(2,report.customBooks);assertEquals(3,report.terms);
            Backup.replace(store,file,report.digest);
            assertEquals(1,store.state().books.get(a).right);
            assertEquals("后台工作人员",store.state().books.terms.get(manual.id).meaning);
            assertEquals(0,store.state().owned);
        }finally{
            file.delete();
            File undo=Backup.previous(store);
            if(undo!=null)undo.delete();
        }
    }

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
        Statistics.Day result=Statistics.read(db,-1,day).days.get(day);
        assertTrue(result.achieved);assertEquals(2,result.bookNew);assertEquals(0,result.fresh);
        assertThrows(IllegalArgumentException.class,()->Books.grade(store,3,2778,0,2,now));
        assertEquals(0,longForQuery(db,"SELECT count(*) FROM progress",null));
    }
    @Test public void copyingACustomDefinitionKeepsItsSpecificDictionaryPronunciation(){
        int a=Notebooks.create(store,"A"),b=Notebooks.create(store,"B");
        Notebooks.add(store,a,Collections.singletonList(new BookImport.Entry("lead","铅这种金属",2779)));
        Card custom=store.state().books.get(a).words.get(0);
        assertEquals("lɛd",custom.primaryReading().usIpa);
        Notebooks.add(store,b,Collections.singletonList(Notebooks.entry(store,custom)));
        Notebooks.delete(store,a);
        Card copy=store.state().books.get(b).words.get(0);
        assertEquals("铅这种金属",copy.meaning);
        assertEquals("lɛd",copy.primaryReading().usIpa);
        assertNotEquals(copy.id,custom.id);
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

    @Test public void reportTotalsTrendsAndTestHistoryRespectTheSelectedBook(){
        Books.goal(store,1,1,null,now);
        Books.grade(store,1,100012,0,2,now);
        Books.grade(store,2,100012,0,1,now);
        Books.grade(store,2,100012,1,0,now);
        Books.answer(store,1,100012,UUID.randomUUID().toString(),0,Quiz.SPELL,"ability",now);
        Books.answer(store,2,100012,UUID.randomUUID().toString(),0,Books.TEXT,"other",now);
        Statistics all=Statistics.read(db,-1,day);
        assertEquals(2,all.learned);assertEquals(1,all.repeats);
        assertEquals(2,all.answered);assertEquals(1,all.right);assertEquals(2,all.rounds.size());
        assertEquals(1,all.studyDays);assertTrue(all.days.get(day).achieved);
        assertEquals(2,all.days.get(day).newWords());assertEquals(1,all.days.get(day).reviews());
        Statistics high=Statistics.read(db,-1,day,1);
        assertEquals(1,high.learned);assertEquals(0,high.repeats);
        assertEquals(1,high.right);assertEquals(1,high.rounds.get(0).book);
        assertEquals(1,high.days.get(day).newWords());assertEquals(0,high.days.get(day).reviews());
        Statistics grad=Statistics.read(db,-1,day,2);
        assertEquals(1,grad.answered);assertEquals(0,grad.right);
        assertEquals(1,grad.days.get(day).reviews());assertEquals(2,grad.rounds.get(0).book);
        assertEquals(0,Statistics.read(db,-1,day,0).learned);
        assertEquals(0,Statistics.read(db,0,day).studyDays);
        assertEquals(0,Statistics.read(db,-1,day,4).answered);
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
