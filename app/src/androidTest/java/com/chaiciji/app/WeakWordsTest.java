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
        State s=store.state();
        long early=Learning.tomorrow(t);
        assertEquals(early,s.modes.get(2).get(2).due);
        assertNull(s.next(2,false,early-1));
        assertEquals(2,s.next(2,false,early).id);
        assertEquals(1,s.dueAll(early));
        assertEquals(1,s.modes.get(2).get(2).reviews);
        assertEquals(1,s.modes.get(2).get(2).streak);
        assertEquals(original,android.database.DatabaseUtils.longForQuery(db,
                "SELECT due FROM progress WHERE card=2 AND mode=2",null));
        answer(2,2,s.card(2).word,t+1);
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
