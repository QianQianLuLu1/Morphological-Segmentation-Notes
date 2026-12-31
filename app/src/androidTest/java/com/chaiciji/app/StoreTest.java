package com.chaiciji.app;

import org.junit.Test;
import static org.junit.Assert.*;
import androidx.test.platform.app.InstrumentationRegistry;
import android.content.Context;
import java.util.*;
import static com.chaiciji.app.Rules.*;
import static com.chaiciji.app.Store.*;

public class StoreTest {
    @Test public void sharedSentencesCanBeHiddenAndReadAloudInEveryBook() throws Exception {
        WordIndex index=readLibrary(InstrumentationRegistry.getInstrumentation().getTargetContext()).dictionary;
        for(int i=1;i<=4;i++){
            List<Card> members=index.books.get(i);
            assertEquals(new int[]{0,3627,4801,4585,5281}[i],members.stream().filter(c->c.bilingual!=null).count());
            assertEquals(new int[]{0,3490,4428,4367,5335}[i],members.stream()
                    .filter(c->c.morphology!=null || !index.related(c.id).isEmpty()).count());
        }
        int shared=0;
        for(Card c:index.all)if(c.id>100000 && c.bilingual!=null){
            shared++;
            String question=Quiz.mask(c);
            assertTrue(c.word,question.contains("____"));
            assertFalse(c.word,question.toLowerCase(Locale.ROOT).contains(c.word.toLowerCase(Locale.ROOT)));
            assertFalse(c.bilingual.translation.isEmpty());
            assertTrue(c.bilingual.audio.ukTokens.length>0 && c.bilingual.audio.usTokens.length>0);
            assertEquals(0,c.bilingual.audio.index);
        }
        assertEquals(3433,shared);
        assertEquals(8272,index.all.stream().filter(c->c.morphology!=null || !index.related(c.id).isEmpty()).count());
        assertTrue(index.card(100031).example.contains("absorption"));
        assertTrue(index.card(100012).example.contains("ability"));
    }

    @Test public void referenceBooksShareDictionaryButStayOutsideTheCETDrawPool() throws Exception {
        Catalog catalog=readLibrary(InstrumentationRegistry.getInstrumentation().getTargetContext());
        assertEquals(5377,catalog.cards.length);
        assertEquals(11222,catalog.dictionary.all.size());
        for(int i=1;i<=4;i++){
            List<Card> members=catalog.dictionary.books.get(i);
            assertEquals(new int[]{0,3741,4844,5094,7027}[i],members.size());
            assertTrue(members.contains(catalog.dictionary.card(100012)));
            for(Card member:members)assertNotNull(member.word,member.primaryReading());
        }
        assertSame(catalog.byId[2779],catalog.dictionary.card(2779));
        assertEquals("ability",catalog.dictionary.card(100012).word);
        assertEquals(0,catalog.dictionary.card(100012).level);
        assertEquals("affordable",Lookup.find(catalog.dictionary.all,"affordable").get(0).word);
        assertEquals("hometown",catalog.dictionary.exact("Hometown").word);
        assertNull(catalog.dictionary.exact("totallymadeupword"));
    }

    @Test public void speechIsLoadedByPermanentCardAndReading() throws Exception {
        Catalog catalog=readLibrary(InstrumentationRegistry.getInstrumentation().getTargetContext());
        int count=0;
        for(Card card:catalog.cards){
            assertEquals(1,card.readings.stream().filter(r->r.primary).count());
            for(Reading r:card.readings){
                assertTrue(r.ukTokens.length>0 && r.usTokens.length>0);
                count++;
            }
        }
        assertEquals(5515,count);
        assertEquals("eɪ",catalog.byId[1].primaryReading().ukIpa);
        assertEquals("liːd",catalog.byId[2778].primaryReading().ukIpa);
        assertEquals("lɛd",catalog.byId[2779].primaryReading().usIpa);
        assertEquals("动词",catalog.byId[3914].readings.get(1).label);
        assertEquals("waɪnd",catalog.byId[5298].primaryReading().ukIpa);
    }

    @Test public void actualPoolDrawsAndRestoresAfterClosingDatabase() throws Exception {
        Context c=InstrumentationRegistry.getInstrumentation().getTargetContext();
        Catalog catalog=readLibrary(c);
        Card[] cards=catalog.cards;
        assertEquals(5377,cards.length);
        Random rand=new Random(9);
        int[] owned=new int[cards.length+1];
        for(int i=0;i<10000;i++) {
            int scope=i%3;
            Set<String> spell=new HashSet<>();
            for(int id:draw(cards,owned,scope,5,rand)){
                Card card=catalog.byId[id];
                assertTrue(spell.add(card.spell));
                assertTrue(scope==0 || card.level==LEVELS[scope]);
                owned[id]++;
            }
        }
        String file="qa-"+UUID.randomUUID()+".db";
        try {
            int[] ids;
            long pack;
            try(Local db=new Local(c,catalog,file)){
                db.open(2,5,0);
                State first=db.state();
                assertEquals(1,first.owned);
                assertEquals(1,first.active.shown);
                ids=first.active.ids;
                pack=first.active.id;
                db.open(0,1,1);
                db.advance(pack,1,2);
                db.advance(pack,1,2);
                assertEquals(2,db.state().draws);
                db.add(ids[0],1);
                Progress p=db.state().modes.get(1).get(ids[0]);
                db.grade(1,p,2,100);
                db.grade(1,p,2,200);
                db.add(ids[0],1);
            }
            try(Local db=new Local(c,catalog,file)){
                State s=db.state();
                assertEquals(1,s.packCount);
                assertArrayEquals(ids,s.active.ids);
                assertEquals(2,s.active.shown);
                assertEquals(2,s.owned);
                assertEquals(0,s.modes.get(0).get(ids[0]).reviews);
                assertEquals(1,s.modes.get(1).get(ids[0]).reviews);
                assertEquals(3*DAY+100,s.modes.get(1).get(ids[0]).due);
                assertNull(s.next(1,false,3*DAY+99));
                assertNotNull(s.next(1,false,3*DAY+100));
                assertNotNull(s.next(2,true,0));
                assertFalse(s.modes.get(2).containsKey(ids[0]));
                for(int i=2;i<=5;i++) db.advance(pack,i,0);
                assertNull(db.state().active);
                assertEquals(5,db.state().owned);
                db.open(1,1,2);
                assertEquals(4,db.state().card(db.state().active.ids[0]).level);
                assertEquals(2,db.history().size());
                assertEquals(6,db.state().draws);
            }
        } finally {c.deleteDatabase(file);}
    }

    // Seed only the test database. Exercise the last three unowned cards and
    // subsequent repeats through the same transactions as a user's next pack.
    @Test public void fullAlbumPreservesScheduledReviewsAndHistoryAcrossRestart() throws Exception {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        Catalog catalog=readLibrary(context);
        Card[] cards = catalog.cards;
        int collected = cards.length - 3;
        String file = "qa-full-" + UUID.randomUUID() + ".db";
        long now = 1_000_000_000L;
        int[] pack;
        long packId;
        try {
            try (Local store = new Local(context, catalog, file)) {
                android.database.sqlite.SQLiteDatabase sql = store.getWritableDatabase();
                sql.beginTransaction();
                try {
                    sql.execSQL("WITH RECURSIVE n(id) AS (VALUES(1) UNION ALL SELECT id+1 FROM n WHERE id<?) " +
                            "INSERT INTO packs(id,created,pool,count,shown,closed) SELECT id,id,0,1,1,1 FROM n",
                            new Object[] {collected});
                    sql.execSQL("INSERT INTO draws(pack,slot,card,mode,shown_at) SELECT id,0,id,0,created FROM packs");
                    sql.execSQL("INSERT INTO collection SELECT id,1,created FROM packs");
                    for (int m = 0; m < 3; m++) {
                        sql.execSQL("INSERT INTO progress(mode,card,reviews,streak,due) " +
                                "SELECT ?,card,4,2,? FROM collection", new Object[]{m, now+(m+1)*DAY});
                    }
                    sql.setTransactionSuccessful();
                } finally {
                    sql.endTransaction();
                }
                assertEquals(collected, store.state().owned);
                store.open(0, 5, 1);
                Pack current = store.state().active;
                pack = current.ids;
                packId = current.id;
                Set<String> spellings = new HashSet<>();
                for (int i = 0; i < 5; i++) {
                    assertTrue(spellings.add(catalog.byId[pack[i]].spell));
                    assertEquals(i < 3, pack[i] > collected);
                }
                for (int shown = 1; shown <= 3; shown++) store.advance(packId, shown, 1);
                assertEquals(cards.length, store.state().owned);
            }
            try (Local store = new Local(context, catalog, file)) {
                State before = store.state();
                assertEquals(4, before.active.shown);
                assertEquals(packId, before.active.id);
                assertArrayEquals(pack, before.active.ids);
                assertEquals(2, before.copies[pack[3]]);
                assertEquals(1, before.copies[pack[4]]);
                store.advance(packId, 4, 1);
                store.advance(packId, 5, 1);
                // Every card has been collected. Force the entire next pack to be repeats.
                store.open(0, 5, 1);
                Pack repeats = store.state().active;
                for (int shown = 1; shown <= 5; shown++) store.advance(repeats.id, shown, 1);
            }
            try (Local store = new Local(context, catalog, file)) {
                State finalState = store.state();
                assertNull(finalState.active);
                assertEquals(cards.length, finalState.owned);
                assertEquals(collected + 10, finalState.draws);
                assertEquals(collected + 2, finalState.packCount);
                assertArrayEquals(finalState.totals, finalState.tiers);
                List<Pack> all = store.history();
                assertEquals(finalState.packCount, all.size());
                assertEquals(5, all.get(0).shown);
                assertArrayEquals(pack, all.get(1).ids);
                assertEquals(1, all.get(all.size()-1).ids[0]);
                for (int mode = 0; mode < 3; mode++) {
                    int pending = mode == 1 ? 3 : 0;
                    long due = now + (mode+1)*DAY;
                    assertArrayEquals(new int[]{pending,0,collected}, finalState.counts(mode,due-1));
                    assertArrayEquals(new int[]{pending,collected,0}, finalState.counts(mode,due));
                    Map<Integer, Progress> progress = finalState.modes.get(mode);
                    for (int id = 1; id <= collected; id++) {
                        assertEquals(due, progress.get(id).due);
                        assertEquals(2, progress.get(id).streak);
                        assertEquals(4, progress.get(id).reviews);
                    }
                }
            }
        } finally {
            context.deleteDatabase(file);
        }
    }
}
