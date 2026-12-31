package com.chaiciji.app;

import android.content.Context;
import android.database.sqlite.SQLiteDatabase;
import androidx.test.platform.app.InstrumentationRegistry;
import java.time.*;
import java.util.*;
import org.junit.*;
import static org.junit.Assert.*;
import static com.chaiciji.app.Store.*;
import static com.chaiciji.app.Rules.*;

public class WeakWordsTest {
    private final Context context=InstrumentationRegistry.getInstrumentation().getTargetContext();
    private final String name="weak-"+UUID.randomUUID()+".db";
    private Local store;
    private SQLiteDatabase db;
    private long noon(int daysAgo){
        return LocalDate.now().minusDays(daysAgo).atTime(12,0).atZone(ZoneId.systemDefault())
                .toInstant().toEpochMilli();
    }
    @Before public void start() throws Exception {
        store=new Local(context,readLibrary(context),name);db=store.getWritableDatabase();
    }
    @After public void finish(){
        if(store!=null)store.close();
        context.deleteDatabase(name);
    }
    private void rate(int id,int mode,int grade,long at){
        Priority.set(store,0,id,mode,true,at);
        store.grade(mode,store.state().modes.get(mode).get(id),grade,at);
    }
    private Quiz.Round answer(int id,int mode,String response,long at){
        Quiz.Question q=new Quiz.Question(store.state().card(id),Quiz.SPELL,List.of(),false);
        Quiz.Round round=new Quiz.Round(0,mode,false,List.of(q));
        Learning.answer(db,round,0,response,at);return round;
    }

    @Test public void repeatedFailuresCountOnlyThisWeeksFirstSubmissionsAndDoNotChangeDueDates(){
        long now=noon(0);
        rate(1,0,0,noon(7)); // Outside the seven local dates.
        rate(1,0,0,noon(6));
        rate(2,0,0,noon(6)+1000);
        long original=store.state().modes.get(0).get(2).due;
        Quiz.Round round=answer(2,0,"?",noon(1));
        Learning.answer(db,round,0,"?",noon(1)+1);
        State state=store.state();
        assertEquals(ReviewOrder.MISSED,state.modes.get(0).get(1).order);
        assertEquals(ReviewOrder.REPEATED,state.modes.get(0).get(2).order);
        assertEquals(original,state.modes.get(0).get(2).due);
        assertEquals(2,Today.next(state,0,now).word.id);
        WeakWords.Entry first=state.weak.list(0,0).get(0);
        assertEquals(2,first.card);assertEquals(1,first.errors);assertEquals(1,first.forgotten);
        assertEquals(PriorityDrill.Reason.REPEATED,PriorityDrill.select(state,0).get(0).reason());
        Priority.set(store,0,1,0,true,now);
        assertEquals(1,Today.next(store.state(),0,now).word.id);
        Priority.set(store,0,1,0,false,now);
        answer(2,0,state.card(2).word,now);
        state=store.state();
        assertEquals(ReviewOrder.NORMAL,state.modes.get(0).get(2).order);
        assertEquals(original,state.modes.get(0).get(2).due);
        assertEquals(1,Today.next(state,0,now).word.id);
    }

    @Test public void theSameCardHasIndependentCountsInEachModeAndBook(){
        int id=store.state().books.get(1).words.stream().filter(c->c.level>0).findFirst().get().id;
        rate(id,0,0,noon(4));
        store.add(id,2);
        store.grade(2,store.state().modes.get(2).get(id),0,noon(3));
        Books.grade(store,1,id,0,0,noon(2));
        State state=store.state();
        WeakWords.Entry combined=state.weak.list(0,-1).get(0);
        assertEquals(2,combined.forgotten);
        assertEquals(ReviewOrder.MISSED,combined.order());
        assertEquals(PriorityDrill.Reason.MISSED,PriorityDrill.select(state,0).get(0).reason());
        assertEquals(ReviewOrder.MISSED,state.books.get(1).learned.get(id).order);
        Books.answer(store,1,id,UUID.randomUUID().toString(),0,Quiz.SPELL,"?",noon(1));
        state=store.state();
        assertEquals(ReviewOrder.REPEATED,state.books.get(1).learned.get(id).order);
        assertEquals(ReviewOrder.MISSED,state.weak.list(0,-1).get(0).order());
        Books.grade(store,1,id,1,1,noon(0));
        assertEquals(ReviewOrder.FUZZY,store.state().books.get(1).learned.get(id).order);
        Books.grade(store,1,id,2,2,noon(0)+1);
        assertEquals(ReviewOrder.NORMAL,store.state().books.get(1).learned.get(id).order);
    }

    @Test public void dueOrderRespectsManualThenFailedThenFuzzyWithoutPullingFutureCardsForward(){
        long t=noon(0);
        rate(1,0,2,noon(5)); // oldest due
        rate(2,0,1,noon(3));
        rate(3,0,0,noon(2));
        rate(4,1,0,noon(1));
        rate(5,0,0,t);
        rate(6,0,2,noon(1));
        State s=store.state();
        assertEquals(3,s.next(0,false,t).id);
        assertEquals(3,Today.next(s,1,t).word.id);
        assertEquals(4,s.next(1,false,t).id);
        assertEquals(5,s.dueAll(t));
        long scheduled=s.modes.get(0).get(6).due;
        Priority.set(store,0,6,0,true,t-1);
        s=store.state();
        assertEquals(6,s.next(0,false,t).id);
        assertEquals(6,Today.next(s,1,t).word.id);
        Priority.set(store,0,6,0,false,t);
        s=store.state();
        assertEquals(scheduled,s.modes.get(0).get(6).due);
        store.grade(0,s.modes.get(0).get(3),2,t);
        s=store.state();
        assertEquals(2,s.next(0,false,t).id);
        assertEquals(4,Today.next(s,0,t).word.id);
        store.grade(0,s.modes.get(0).get(2),2,t);
        assertEquals(1,store.state().next(0,false,t).id);
        assertEquals(5,store.state().next(0,false,t+300000).id);
        Priority.set(store,0,7,0,true,t);
        assertEquals(7,store.state().next(0,true,t).id);
        assertEquals(4,Today.next(store.state(),0,t).word.id);
    }

    @Test public void masteryUsesOnlySubmittedFirstAnswersOnTheLastSevenLocalDates(){
        for(int id:new int[]{1,2,3}){
            rate(id,0,2,noon(10));
            rate(id,0,2,noon(9));
        }
        answer(1,0,"?",noon(7));
        Quiz.Round first=answer(2,0,"?",noon(6));
        String correct=store.state().card(2).word;
        Learning.answer(db,first,0,correct,noon(5));
        rate(2,0,2,noon(1));
        answer(3,0,store.state().card(3).word,noon(0));
        State state=store.state();
        assertTrue(state.weak.list(0,-1).isEmpty());
        int mastered=Statistics.read(db,0,state.learning.date,0).mastered;
        assertEquals(3,mastered);
        Mastery.Summary result=state.mastery.summary(0,0,mastered);
        assertEquals(1,result.untested);assertEquals(1,result.right);
        assertEquals(1,result.missed.size());assertEquals(2,result.missed.get(0).card);
        answer(2,0,correct,noon(0));
        assertTrue(store.state().mastery.missed(0,-1).isEmpty());
    }

    @Test public void lastAnswerChangesOnlyOneIntervalAndDoesNotOverrideManualPriority(){
        int id=store.state().books.get(1).words.stream().filter(c->c.level>0).findFirst().get().id;
        rate(id,2,2,noon(12));
        rate(id,2,2,noon(9));
        answer(id,2,"?",noon(1));
        Priority.set(store,0,id,2,true,noon(0)-1);
        State s=store.state();
        assertTrue(s.weak.afterMiss(0,2,id));
        Progress p=s.modes.get(2).get(id);
        assertEquals(ReviewOrder.MANUAL,p.order);
        assertEquals("3 天后",nextInterval(p,2,2,true));
        store.grade(2,p,2,noon(0));
        s=store.state();
        assertEquals(noon(0)+3*DAY,s.modes.get(2).get(id).due);
        assertFalse(s.weak.afterMiss(0,2,id));
        rate(id,2,2,noon(0)+1);
        assertEquals(noon(0)+1+56*DAY,store.state().modes.get(2).get(id).due);
        Books.grade(store,1,id,0,2,noon(14));
        Books.grade(store,1,id,1,2,noon(10));
        Books.answer(store,1,id,UUID.randomUUID().toString(),0,Quiz.SPELL,"?",noon(1));
        Books.grade(store,1,id,2,2,noon(0));
        assertEquals(noon(0)+3*DAY,store.state().books.get(1).learned.get(id).due);
    }

    @Test public void delayedAnswersUseFirstRatingOfSelectedScopeAndFirstQualifyingAttempt(){
        int id=store.state().books.get(1).words.stream().filter(c->c.level>0).findFirst().get().id;
        String word=store.state().card(id).word;
        rate(id,0,2,noon(40));
        answer(id,0,word,noon(30));
        answer(id,0,"?",noon(29));
        answer(id,0,word,noon(28));
        store.add(id,2);
        store.grade(2,store.state().modes.get(2).get(id),2,noon(6));
        answer(id,2,word,noon(0));
        Books.grade(store,1,id,0,2,noon(7));
        Books.answer(store,1,id,UUID.randomUUID().toString(),0,Quiz.SPELL,word,noon(0));
        long today=Learning.day(noon(0));
        Statistics.FollowUp all=Statistics.read(db,-1,today,-1).followUp;
        assertEquals(2,all.tested());assertEquals(1,all.right);
        assertEquals(0,Statistics.read(db,-1,today,0).followUp.right);
        assertEquals(0,Statistics.read(db,2,today,0).followUp.tested());
        assertEquals(1,Statistics.read(db,-1,today,1).followUp.right);
    }

    @Test public void otherBooksPreferWeakDueCardsIndependently(){
        int book=1;
        List<Card> words=store.state().books.get(book).words;
        int old=words.get(0).id,fuzzy=words.get(1).id,forgot=words.get(2).id;
        Books.grade(store,book,old,0,2,noon(6));
        Books.grade(store,book,fuzzy,0,1,noon(2));
        Books.grade(store,book,forgot,0,0,noon(1));
        State s=store.state();
        assertEquals(forgot,s.books.get(book).next(s.dictionary,true,noon(0)).id);
        Priority.set(store,book,old,1,true,noon(0));
        s=store.state();
        assertEquals(old,s.books.get(book).next(s.dictionary,true,noon(0)).id);
        Priority.set(store,book,old,1,false,noon(0));
        Books.grade(store,book,forgot,1,2,noon(0));
        s=store.state();
        assertEquals(fuzzy,s.books.get(book).next(s.dictionary,true,noon(0)).id);
        Books.answer(store,book,old,UUID.randomUUID().toString(),0,Quiz.SPELL,"?",noon(0));
        s=store.state();
        assertEquals(old,s.books.get(book).next(s.dictionary,true,noon(0)).id);
    }

    @Test public void localCalendarBoundariesAndLatestCommittedOutcomeAreIndependentOfMistakeRemoval(){
        rate(1,0,0,noon(7));
        rate(2,0,0,noon(6));
        rate(3,0,1,noon(-1));
        rate(4,0,0,noon(0));
        db.execSQL("UPDATE catalog SET active=0 WHERE card=4");
        List<WeakWords.Entry> list=store.state().weak.list(0,-1);
        assertEquals(1,list.size());
        assertEquals(2,list.get(0).card);
        assertEquals(WeakWords.FORGOT,list.get(0).reason);
        long t=noon(1);
        Quiz.Round round=answer(2,0,"?",t);
        String correct=store.state().card(2).word;
        Learning.answer(db,round,0,correct,t+1);
        WeakWords.Entry item=store.state().weak.list(0,0).get(0);
        assertEquals(WeakWords.INCORRECT,item.reason);
        assertEquals(1,item.forgotten);assertEquals(1,item.errors);
        answer(2,0,correct,t+2);
        assertTrue(store.state().weak.list(0,0).isEmpty());
        assertTrue(store.state().learning.wrong(2));
        answer(2,0,"?",t+3);
        Learning.remove(db,2);
        State snapshot=store.state();
        assertFalse(snapshot.learning.wrong(2));
        assertEquals(2,snapshot.weak.list(0,0).get(0).errors);
        store.grade(0,snapshot.modes.get(0).get(2),1,t+4);
        assertEquals(WeakWords.FUZZY,store.state().weak.list(0,-1).get(0).reason);
        store.grade(0,store.state().modes.get(0).get(2),2,t+5);
        assertTrue(store.state().weak.list(-1,-1).isEmpty());
    }

    @Test public void combinedViewsMergeCetModesAndKeepTheSameWordInDifferentBooksSeparate(){
        int id=store.state().books.get(1).words.stream().filter(c->c.level>0).findFirst().get().id;
        rate(id,0,0,noon(3));
        store.add(id,2);
        store.grade(2,store.state().modes.get(2).get(id),1,noon(2));
        Books.grade(store,1,id,0,0,noon(1));
        int custom=Notebooks.create(store,"七天学习");
        Notebooks.add(store,custom,List.of(BookImport.Entry.reference(store.state().card(id))));
        int term=store.state().books.get(custom).words.get(0).id;
        Books.grade(store,custom,term,0,2,noon(1));
        String quiz=UUID.randomUUID().toString();
        Books.answer(store,custom,term,quiz,0,Quiz.SPELL,"?",noon(1));
        Books.answer(store,custom,term,quiz,0,Quiz.SPELL,"?",noon(1)+1);
        WeakWords weak=store.state().weak;
        assertEquals(3,weak.list(-1,-1).size());
        assertEquals(1,weak.list(0,-1).size());
        assertEquals(0,weak.list(0,-1).get(0).mode);
        assertEquals(WeakWords.FUZZY,weak.list(0,2).get(0).reason);
        assertEquals(WeakWords.FORGOT,weak.list(1,-1).get(0).reason);
        assertEquals(1,weak.list(custom,-1).get(0).errors);
        assertEquals(term,weak.list(custom,-1).get(0).card);
        assertEquals(3,weak.groups(store.state(),-1,-1).size());
        answer(id,0,store.state().card(id).word,noon(0));
        assertTrue(store.state().weak.list(0,0).isEmpty());
        assertEquals(2,store.state().weak.list(0,-1).get(0).mode);
        Notebooks.remove(store,custom,term);
        assertTrue(store.state().weak.list(custom,-1).isEmpty());
        assertEquals(2,store.state().weak.list(-1,-1).size());
    }

    @Test public void separateSensesOfOneSpellingRemainAvailableInLaterGroups(){
        long at=noon(1);
        // The adjective and verb forms of appropriate have separate cards.
        for(int id:new int[]{248,249,1,2,3,4,5,6})rate(id,0,0,at--);
        State state=store.state();
        List<List<WeakWords.Entry>> groups=state.weak.groups(state,0,0);
        assertEquals(2,groups.size());
        assertEquals(5,groups.get(0).size());
        assertEquals(3,groups.get(1).size());
        assertEquals(248,groups.get(0).get(0).card);
        assertEquals(249,groups.get(1).get(0).card);
        Set<Integer> cards=new HashSet<>();
        for(List<WeakWords.Entry> group:groups){
            Set<String> seen=new HashSet<>();
            for(WeakWords.Entry e:group){
                assertTrue(seen.add(state.word(e.card).spell));
                assertTrue(cards.add(e.card));
            }
        }
        assertEquals(8,cards.size());
        assertTrue(state.weak.groups(state,0,1).isEmpty());
    }

    @Test public void anIncorrectAnswerUsesTheExistingEarlyDeadlineAndSuccessPreservesIt(){
        long t=noon(0);
        rate(1,2,2,noon(1));rate(2,2,2,noon(1));
        long original=store.state().modes.get(2).get(2).due;
        answer(2,2,"?",t);
        answer(2,2,"?",t+1);
        State s=store.state();
        long early=Learning.tomorrow(t);
        assertEquals(ReviewOrder.REPEATED,s.modes.get(2).get(2).order);
        assertEquals(early,s.modes.get(2).get(2).due);
        assertNull(s.next(2,false,early-1));
        assertEquals(2,s.next(2,false,early).id);
        assertEquals(1,s.dueAll(early));
        assertEquals(1,s.modes.get(2).get(2).reviews);
        assertEquals(1,s.modes.get(2).get(2).streak);
        assertEquals(original,android.database.DatabaseUtils.longForQuery(db,
                "SELECT due FROM progress WHERE card=2 AND mode=2",null));
        answer(2,2,s.card(2).word,t+2);
        assertTrue(store.state().weak.list(0,-1).isEmpty());
        assertEquals(early,store.state().modes.get(2).get(2).due);
    }

    @Test public void historyForAnUnavailableBookEntryIsPreservedButNeverOffered(){
        int card=store.state().books.get(1).words.get(0).id;
        Books.grade(store,1,card,0,0,noon(1));
        // Simulate an edition in which the extension membership has been withdrawn.
        Catalog edition=new Catalog(Arrays.asList(store.catalog.cards),"without-books");
        State state=new State(edition,new int[edition.byId.length],
                Books.read(db,edition.dictionary,System.currentTimeMillis()));
        state.weak.read(state,db);
        assertTrue(state.weak.list(1,-1).isEmpty());
        assertEquals(1,store.state().weak.list(1,-1).size());
    }
}
