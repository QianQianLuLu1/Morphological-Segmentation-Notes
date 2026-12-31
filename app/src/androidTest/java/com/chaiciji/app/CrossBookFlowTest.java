package com.chaiciji.app;

import android.content.Context;
import android.content.SharedPreferences;
import android.widget.Switch;
import androidx.test.core.app.ActivityScenario;
import androidx.test.platform.app.InstrumentationRegistry;
import java.util.*;
import org.junit.*;
import static org.junit.Assert.*;
import static com.chaiciji.app.InteractionTest.*;
import static com.chaiciji.app.Store.*;

public class CrossBookFlowTest {
    @Rule public final TestHome home=new TestHome(0);
    private static final Context context=InstrumentationRegistry.getInstrumentation().getTargetContext();

    @Test public void realAnswerOnlyChangesTheOrderWithinAnExistingTier() throws Exception {
        try(Local store=new Local(context,readLibrary(context),null)){
            long now=System.currentTimeMillis();
            int shared=6;
            assertTrue(Books.grade(store,1,shared,0,2,now-3));
            assertTrue(Books.grade(store,1,shared,1,2,now-2));
            assertTrue(Books.answer(store,1,shared,UUID.randomUUID().toString(),0,Quiz.SPELL,
                    store.catalog.dictionary.card(shared).word,now-1));
            State s=store.state();
            Books.Volume v=s.books.get(2);
            assertEquals(1,Today.familiarCount(s,2));
            assertEquals(0,Today.familiarCount(s,1));
            int other=v.words.stream().filter(c->c.id!=shared).findFirst().get().id;
            v.album.counts.put(shared,1);
            assertEquals(shared,v.next(s.dictionary,false,now,s.mastery).id);
            v.album.counts.put(other,1);
            assertEquals(shared,v.next(s.dictionary,false,now).id);
            assertEquals(other,v.next(s.dictionary,false,now,s.mastery).id);
            v.album.queued.put(shared,new Priority.Request(1,now));
            assertEquals(shared,v.next(s.dictionary,false,now,s.mastery).id);
            assertEquals(0,Today.familiarCount(s,2));
            assertEquals(0,v.fresh);
            assertTrue(v.learned.isEmpty());
            assertFalse(v.done(now));
            assertEquals(0,store.state().album(2).owned());
        }
    }

    @Test public void fillingOnlyTheShortfallPreservesUnrevealedManualSlots() throws Exception {
        try(Local store=new Local(context,readLibrary(context),null)){
            long now=System.currentTimeMillis();
            Learning.target(store.getWritableDatabase(),2,now);
            store.open(0,5,1);
            State before=store.state();
            int target=Arrays.stream(before.cards).filter(c->before.copies[c.id]==0 &&
                    !Priority.reserved(before.active,c.id)).findFirst().get().id;
            for(Rules.Card c:before.cards)if(c.id!=target)before.mastery.record(1,-1,c.id,true,now,c.id,2,0);
            store.fillToday(1,now,0,before.mastery);
            State after=store.state();
            assertEquals(before.active.id,after.active.id);
            assertArrayEquals(before.active.ids,after.active.ids);
            assertEquals(1,after.active.shown);
            for(int i=1;i<5;i++)assertEquals(0,after.copies[after.active.ids[i]]);
            assertEquals(1,after.copies[target]);
            assertEquals(2,after.owned);
            assertEquals(0,after.learning.fresh);
            assertFalse(after.learning.achieved);
        }
    }

    @Test public void optInSurvivesRecreationAndEvidenceOnlyAppearsAfterReveal(){
        SharedPreferences prefs=context.getSharedPreferences("preferences",0);
        String cet=StudyPages.unfamiliarKey(0),exam=StudyPages.unfamiliarKey(1);
        Map<String,?> old=prefs.getAll();
        prefs.edit().remove(cet).remove(exam).apply();
        try(ActivityScenario<MainActivity> scene=ActivityScenario.launch(MainActivity.class)){
            await(scene,"每日目标");
            scene.onActivity(a->{
                a.screens.studyPages.goals(null);
                Switch toggle=(Switch)find(a.u.currentPage,"优先学陌生词");
                assertFalse(toggle.isChecked());
                toggle.performClick();
                assertTrue(prefs.getBoolean(cet,false));
            });
            scene.recreate();await(scene,"优先学陌生词");
            scene.onActivity(a->{
                assertTrue(((Switch)find(a.u.currentPage,"优先学陌生词")).isChecked());
                assertNull(a.screens.studyPages.familiarity(Books.FIRST_CUSTOM));
                WordSheet sheet=WordSheet.study(a.u,a.state.card(6),2,false,null);
                Mastery history=new Mastery();
                history.record(1,-1,6,true,1,1,2,0);
                sheet.showPriorStudy(history,0);
                assertNull(textStartingWith(sheet,"跨书学习"));
                sheet.showAnswer();sheet.showPriorStudy(history,0);
                assertTrue(textStartingWith(sheet,"跨书学习").getText().toString().contains("高考"));
                a.openBook(1);a.screens.books.showPlan();
                assertFalse(((Switch)find(a.u.currentPage,"优先学陌生词")).isChecked());
                assertNull(a.screens.studyPages.familiarity(1));
            });
        }finally{
            SharedPreferences.Editor restore=prefs.edit();
            for(String key:List.of(cet,exam)){
                if(old.containsKey(key))restore.putBoolean(key,(Boolean)old.get(key));
                else restore.remove(key);
            }
            restore.apply();
        }
    }
}
