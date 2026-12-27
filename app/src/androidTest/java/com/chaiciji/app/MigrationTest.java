package com.chaiciji.app;

import android.content.Context;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteException;
import android.database.DatabaseUtils;
import androidx.test.platform.app.InstrumentationRegistry;
import java.util.Arrays;
import java.util.Collections;
import java.util.UUID;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import static com.chaiciji.app.Store.*;
import static com.chaiciji.app.Rules.*;
import static org.junit.Assert.*;

/** A real v1 file, including two different senses of "lead" and a reserved pack. */
public class MigrationTest {
    private final Context context=InstrumentationRegistry.getInstrumentation().getTargetContext();
    private final String file="upgrade-"+UUID.randomUUID()+".db";
    private static final int[] PACK={2779,2,3,4,5};

    @Before public void oldInstallation(){
        try(SQLiteDatabase db=context.openOrCreateDatabase(file,0,null)){
            db.execSQL("CREATE TABLE packs(id INTEGER PRIMARY KEY,created INTEGER NOT NULL,pool INTEGER NOT NULL,count INTEGER CHECK(count IN (1,5)),shown INTEGER NOT NULL DEFAULT 0,closed INTEGER NOT NULL DEFAULT 0)");
            db.execSQL("CREATE UNIQUE INDEX one_open ON packs(closed) WHERE closed=0");
            db.execSQL("CREATE TABLE draws(pack INTEGER REFERENCES packs(id),slot INTEGER,card INTEGER NOT NULL,mode INTEGER,shown_at INTEGER,PRIMARY KEY(pack,slot),UNIQUE(pack,card))");
            db.execSQL("CREATE TABLE collection(card INTEGER PRIMARY KEY,copies INTEGER NOT NULL,first_at INTEGER NOT NULL)");
            db.execSQL("CREATE TABLE progress(mode INTEGER,card INTEGER REFERENCES collection(card),reviews INTEGER DEFAULT 0,streak INTEGER DEFAULT 0,due INTEGER NOT NULL,PRIMARY KEY(mode,card))");
            db.execSQL("CREATE INDEX due_index ON progress(mode,due)");
            db.execSQL("CREATE TABLE reviews(id INTEGER PRIMARY KEY,card INTEGER,mode INTEGER,at INTEGER,grade INTEGER,next_at INTEGER)");
            db.execSQL("INSERT INTO packs VALUES(1,100,0,1,1,1),(2,200,0,5,1,0)");
            db.execSQL("INSERT INTO draws VALUES(1,0,2778,0,101),(2,0,2779,2,201),"+
                    "(2,1,2,NULL,NULL),(2,2,3,NULL,NULL),(2,3,4,NULL,NULL),(2,4,5,NULL,NULL)");
            db.execSQL("INSERT INTO collection VALUES(2778,1,101),(2779,1,201)");
            db.execSQL("INSERT INTO progress VALUES(0,2778,0,0,101),(2,2779,1,1,9000),(1,2779,0,0,305)");
            db.execSQL("INSERT INTO reviews VALUES(1,2779,2,300,2,9000)");
            db.setVersion(1);
        }
    }
    @After public void closeFixture(){context.deleteDatabase(file);}

    private Catalog withdrawn(Catalog original){
        Card[] cards=original.cards.clone();
        for(int i=0;i<cards.length;i++){
            Card c=cards[i];
            if(c.id==2779 || c.id==2)
                cards[i]=new Card(c.id,c.word,c.spell,c.ipa,c.meaning,c.example,c.level,c.tier,
                        c.aliases,c.family,c.source,c.author,c.license,false,c.clue);
        }
        return new Catalog(Arrays.asList(cards),"withdrawn");
    }

    @Test public void withdrawnCardsKeepHistoryAndReservationsButOnlyActiveOnesAreStudied() throws Exception {
        Catalog original=readLibrary(context);
        Catalog reduced=withdrawn(original);
        try(Local store=new Local(context,reduced,file)){
            State state=store.state();
            assertEquals(5375,state.cards.length);
            assertEquals(1,state.owned);
            assertEquals(2,state.draws);
            assertEquals(1,state.copies[2779]);
            assertEquals("n. 铅",state.card(2779).meaning);
            assertNull(state.next(2,false,Long.MAX_VALUE));
            assertNull(state.next(1,true,0));
            assertEquals(2778,state.next(0,true,0).id);
            assertArrayEquals(PACK,store.history().get(0).ids);
            store.advance(2,1,0);
            store.advance(2,1,0);
            assertEquals(2,store.state().active.shown);
            assertEquals(1,store.state().copies[2]);
            assertEquals(3,store.state().draws);
            assertEquals(1,store.state().owned);
            assertFalse(store.state().modes.get(0).containsKey(2));
            for(Card card:state.cards)assertTrue(card.id!=2 && card.id!=2779);
        }
        try(Local store=new Local(context,reduced,file)){
            assertArrayEquals(PACK,store.state().active.ids);
            assertEquals(2,store.state().active.shown);
            for(int i=2;i<=5;i++)store.advance(2,i,0);
            assertNull(store.state().active);
        }
        try(Local store=new Local(context,original,file)){
            State state=store.state();
            assertEquals(6,state.owned);
            assertEquals(6,state.draws);
            assertEquals(2779,state.next(1,true,0).id);
            assertFalse(state.modes.get(0).containsKey(2));
            Progress p=state.next(2,false,9000);
            assertEquals(2779,p.id);assertEquals(1,p.streak);assertEquals(1,p.reviews);assertEquals(9000,p.due);
            assertEquals(201,DatabaseUtils.longForQuery(store.getReadableDatabase(),
                    "SELECT first_at FROM collection WHERE card=2779",null));
            assertEquals(1,DatabaseUtils.longForQuery(store.getReadableDatabase(),
                    "SELECT COUNT(*) FROM reviews WHERE card=2779 AND mode=2 AND at=300 AND grade=2 AND next_at=9000",null));
        }
    }

    @Test public void interruptedUpgradeLeavesOldRecordsAndCanRetry() throws Exception {
        Catalog original=readLibrary(context);
        try(SQLiteDatabase db=context.openOrCreateDatabase(file,0,null)){
            db.execSQL("INSERT INTO reviews VALUES(2,6000,0,0,0,0)");
        }
        try(Local store=new Local(context,original,file)){
            assertThrows(SQLiteException.class,store::state);
        }
        try(SQLiteDatabase db=context.openOrCreateDatabase(file,0,null)){
            assertEquals(1,db.getVersion());
            assertEquals(2,DatabaseUtils.queryNumEntries(db,"reviews"));
            assertEquals(0,DatabaseUtils.longForQuery(db,
                    "SELECT COUNT(*) FROM sqlite_master WHERE name IN ('catalog','library')",null));
            db.execSQL("DELETE FROM reviews WHERE id=2");
        }
        try(Local store=new Local(context,original,file)){
            assertArrayEquals(PACK,store.state().active.ids);
            assertEquals(2,store.state().draws);
        }
    }

    @Test public void v2UpgradeRollsBackInvalidRatingsAndCanRetryWithoutChangingSchedule() throws Exception {
        Catalog original=readLibrary(context);
        try(SQLiteDatabase db=context.openOrCreateDatabase(file,0,null)){
            db.execSQL("CREATE TABLE library(id INTEGER PRIMARY KEY,digest TEXT NOT NULL)");
            db.execSQL("INSERT INTO library VALUES(1,'old')");
            db.execSQL("CREATE TABLE catalog(card INTEGER PRIMARY KEY,word TEXT NOT NULL,active INTEGER NOT NULL)");
            db.execSQL("INSERT INTO catalog VALUES(2779,'lead',1)");
            db.execSQL("UPDATE reviews SET grade=3");
            db.setVersion(2);
        }
        try(Local store=new Local(context,original,file)){
            assertThrows(SQLiteException.class,store::state);
        }
        try(SQLiteDatabase db=context.openOrCreateDatabase(file,0,null)){
            assertEquals(2,db.getVersion());
            assertEquals(1,DatabaseUtils.queryNumEntries(db,"catalog"));
            assertEquals(0,DatabaseUtils.longForQuery(db,
                    "SELECT COUNT(*) FROM sqlite_master WHERE name IN ('goals','word_stats','review_info')",null));
            assertEquals(3,DatabaseUtils.longForQuery(db,"SELECT grade FROM reviews",null));
            db.execSQL("UPDATE reviews SET grade=2");
        }
        try(Local store=new Local(context,original,file)){
            State state=store.state();
            assertEquals(6,store.getReadableDatabase().getVersion());
            assertEquals(9000,state.modes.get(2).get(2779).due);
            assertArrayEquals(PACK,state.active.ids);
            assertEquals(1,state.learning.words.size());
        }
    }

    @Test public void reusedAndMissingNumbersAreRejectedBeforeAndAfterUpgrade() throws Exception {
        Catalog original=readLibrary(context);
        Card[] changed=original.cards.clone();
        Card old=original.byId[2779];
        int index=Arrays.asList(changed).indexOf(old);
        changed[index]=original.byId[2778];
        assertThrows(CatalogException.class,()->new Catalog(Arrays.asList(changed),"duplicate"));
        assertThrows(CatalogException.class,()->new Catalog(Arrays.asList(original.cards).subList(1,original.cards.length),"missing"));
        changed[index]=new Card(old.id,"different",old.spell,old.ipa,old.meaning,old.example,
                old.level,old.tier,old.aliases,old.family,old.source,old.author,old.license);
        for(int version:new int[]{1,6}){
            try(Local invalid=new Local(context,new Catalog(Arrays.asList(changed),"reused"),file)){
                assertThrows(SQLiteException.class,invalid::state);
            }
            try(SQLiteDatabase db=context.openOrCreateDatabase(file,0,null)){
                assertEquals(version,db.getVersion());
            }
            try(Local valid=new Local(context,original,file)){
                State state=valid.state();
                assertEquals("lead",state.card(2779).word);
                assertEquals(9000,state.modes.get(2).get(2779).due);
                assertArrayEquals(PACK,state.active.ids);
            }
        }
    }

    @Test public void upgradeKeepsEachSenseAndItsOriginalPackWhenOrderChanges() throws Exception {
        Card[] cards=readLibrary(context).cards;
        Collections.reverse(Arrays.asList(cards));
        try(Local store=new Local(context,new Catalog(Arrays.asList(cards),"reordered"),file)){
            State state=store.state();
            assertEquals("zoom",state.cards[0].word);
            assertEquals("n. 铅",state.card(2779).meaning);
            assertTrue(state.card(2778).meaning.startsWith("v. 带领"));
            assertArrayEquals(PACK,state.active.ids);
            assertEquals(1,state.active.shown);
            assertEquals(2,state.owned);
            assertEquals(2778,state.next(0,true,0).id);
            assertEquals(2779,state.next(1,true,0).id);
            assertEquals(1,state.next(2,false,9000).streak);
            assertEquals(6,store.getReadableDatabase().getVersion());
            assertEquals(1,state.learning.words.size());
            assertEquals(1,state.learning.words.get(2779).remembered);
            assertEquals(0,DatabaseUtils.queryNumEntries(store.getReadableDatabase(),"achievements"));
        }
    }
}
