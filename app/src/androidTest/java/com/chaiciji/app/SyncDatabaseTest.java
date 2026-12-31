package com.chaiciji.app;

import android.content.Context;
import android.database.sqlite.SQLiteDatabase;
import androidx.test.platform.app.InstrumentationRegistry;
import java.io.*;
import java.util.*;
import org.junit.*;
import static android.database.DatabaseUtils.longForQuery;
import static org.junit.Assert.*;
import static com.chaiciji.app.SyncLog.*;

public class SyncDatabaseTest {
    private final Context context=InstrumentationRegistry.getInstrumentation().getTargetContext();
    private final String group=uuid(),left="left-"+uuid()+".db",right="right-"+uuid()+".db";
    private Store.Local a,b;
    private long now;
    @Before public void start() throws Exception {
        Store.Catalog catalog=Store.readLibrary(context);
        a=new Store.Local(context,catalog,left);
        b=new Store.Local(context,catalog,right);
        now=System.currentTimeMillis()-600_000;
    }
    @After public void close(){
        for(Store.Local db:new Store.Local[]{a,b})if(db!=null){
            ProtectedFile.discard(Backup.previous(db));db.close();
        }
        context.deleteDatabase(left);context.deleteDatabase(right);
    }
    private List<Batch> send(Store.Local local,boolean custom,List<Batch> incoming)throws Exception{
        SyncStore.Preview proposal=SyncStore.preview(local,group,custom,incoming);
        List<Batch> result=SyncStore.exchange(local,group,custom,incoming,proposal.epoch(),true);
        for(Batch batch:result)SyncStore.published(local,batch);
        return result;
    }
    private static long count(Store.Local local,String sql){
        return longForQuery(local.getReadableDatabase(),sql,null);
    }
    @Test public void newDevicePreviewAndDuplicateDeliveryDoNotApplyTwice()throws Exception{
        assertTrue(Books.grade(a,1,6,0,2,now));
        List<Batch> first=send(a,false,List.of());
        assertFalse(first.isEmpty());
        SyncStore.Preview p=SyncStore.preview(b,group,false,first);
        assertTrue(p.needsConfirmation());
        assertTrue(b.state().books.get(1).learned.isEmpty());
        assertThrows(IOException.class,()->SyncStore.exchange(b,group,false,first,p.epoch(),false));
        List<Batch> fromB=send(b,false,first);
        assertEquals(1,b.state().books.get(1).learned.get(6).reviews);
        send(a,false,fromB);
        assertTrue(send(b,false,first).isEmpty());
        assertEquals(1,count(b,"SELECT count(*) FROM book_reviews"));
        assertEquals(1,count(b,"SELECT copies FROM book_owned WHERE book=1 AND card=6"));
        assertNotNull(Backup.previous(b));
    }
    @Test public void mixedBooksShareAGoalDayButKeepIndependentRatings()throws Exception{
        Books.goal(a,1,1,null,now);Books.goal(b,2,1,null,now);
        Books.grade(a,1,6,0,2,now+1);Books.grade(b,2,6,0,2,now+2);
        List<Batch> one=send(a,false,List.of()),two=send(b,false,List.of());
        send(a,false,two);send(b,false,one);
        for(Store.Local db:new Store.Local[]{a,b}){
            assertEquals(1,count(db,"SELECT count(*) FROM checkins"));
            assertEquals(2,count(db,"SELECT count(*) FROM book_goal_days"));
            assertEquals(2,count(db,"SELECT count(*) FROM book_progress"));
        }
    }
    @Test public void conflictingCustomDefinitionsMakeOneStableCopyAndPrivateBooksAreNotSent()throws Exception{
        int book=Notebooks.create(a,"私人词书");
        Notebooks.add(a,book,List.of(new BookImport.Entry("display","展示",0)));
        List<Batch> publicOnly=send(a,false,List.of());
        for(Batch batch:publicOnly)for(Edit e:batch.changes()){
            assertFalse(batch.custom());assertFalse(e.row().key().custom());
            assertFalse(e.row().values().contains("私人词书"));
        }
        send(b,false,publicOnly);
        assertEquals(0,count(b,"SELECT count(*) FROM book_terms"));
        List<Batch> shared=send(a,true,List.of());
        send(b,true,shared);
        int termA=a.state().books.get(book).words.get(0).id;
        int peer=(int)count(b,"SELECT id FROM books WHERE name='私人词书'");
        int termB=b.state().books.get(peer).words.get(0).id;
        Notebooks.edit(a,book,termA,"显示");Notebooks.edit(b,peer,termB,"展示品");
        List<Batch> one=send(a,true,List.of()),two=send(b,true,List.of());
        assertTrue(SyncStore.preview(a,group,true,two).needsConfirmation());
        send(a,true,two);send(b,true,one);send(a,true,two);
        for(Store.Local db:new Store.Local[]{a,b})
            assertEquals(2,count(db,"SELECT count(DISTINCT meaning) FROM book_terms WHERE word='display'"));
    }
    @Test public void reviewReplayPreservesEarlyReviewAndDoesNotSendLocalPace()throws Exception{
        Books.grade(a,1,6,0,2,now,21000);
        Books.grade(a,1,6,1,2,now+1,4500);
        Books.answer(a,1,6,uuid(),0,0,"",now+2);
        send(b,false,send(a,false,List.of()));
        assertEquals(a.state().books.get(1).learned.get(6).due,b.state().books.get(1).learned.get(6).due);
        assertTrue(b.state().books.get(1).mistakes.contains(6));
        assertEquals(1,b.state().album(1).rewards.tier(6));
        assertEquals(0,count(b,"SELECT count(*) FROM study_samples"));
        assertEquals(2,count(a,"SELECT count(*) FROM study_samples"));
    }
    @Test public void twoIncompletePacksResumeInOrderAndUndoPausesTheLink()throws Exception{
        a.open(0,5,1);b.open(0,5,2);
        send(b,false,send(a,false,List.of()));
        assertEquals(2,count(b,"SELECT count(*) FROM packs WHERE closed=0"));
        Store.Pack first=b.state().active;
        for(int i=first.shown;i<=5;i++)b.advance(first.id,i,1);
        assertNotNull(b.state().active);assertNotEquals(first.id,b.state().active.id);
        File undo=Backup.previous(b);
        Backup.replace(b,undo,Backup.inspect(b,undo).digest);
        assertTrue(SyncStore.view(b).paused());
        assertEquals(1,count(b,"SELECT count(*) FROM packs"));
    }
    @Test public void rejectedChangeIsAtomicAndConcurrentStudyInvalidatesPreview()throws Exception{
        List<Batch> source=send(a,false,List.of());
        SyncStore.Preview p=SyncStore.preview(b,group,false,source);
        Books.grade(b,1,6,0,1,now);
        assertThrows(IOException.class,()->SyncStore.exchange(b,group,false,source,p.epoch(),true));
        Edit bad=new Edit(uuid(),"",50,uuid(),new Row(new Key(Kind.REVIEW,"1",uuid()),List.of("6","1","7","0","77")));
        Batch input=new Batch(group,uuid(),a.catalog.digest,false,now,List.of(bad));
        assertThrows(IOException.class,()->SyncStore.preview(b,group,false,List.of(input)));
        assertEquals(1,count(b,"SELECT count(*) FROM book_reviews"));
        assertTrue(SyncStore.view(b).seen().isEmpty());
    }
    @Test public void interruptedPublicationReusesTheSameBatchUntilReadBack()throws Exception{
        long epoch=SyncStore.view(a).epoch();
        List<Batch> first=SyncStore.exchange(a,group,false,List.of(),epoch,true);
        assertFalse(first.isEmpty());
        assertTrue(SyncStore.unconfirmed(a).contains(first.get(0).id()));
        List<Batch> retry=SyncStore.exchange(a,group,false,List.of(),SyncStore.view(a).epoch(),false);
        assertEquals(first,retry);
        assertTrue(SyncStore.exchange(a,group,false,first,SyncStore.view(a).epoch(),false).isEmpty());
        assertTrue(SyncStore.unconfirmed(a).isEmpty());
    }
}
