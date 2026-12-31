package com.chaiciji.app;

import java.io.*;
import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;
import static com.chaiciji.app.SyncFiles.*;
import static com.chaiciji.app.SyncLog.*;

public class SyncFilesTest {
    private final String group=uuid();
    private final Name key=Name.anchor(group);
    private static void publish(Index<String> index,Name n)throws IOException{
        // The marker can arrive before the payload on a different device.
        index.add(n.commit(),n.commit());
        index.add(n.data(),n.data());
    }
    private Name item(String scope){
        return new Name(group,scope,uuid(),uuid());
    }
    @Test public void onlyCompleteStrictNamesCanEnrollAnExistingFolder()throws Exception{
        Index<String> index=new Index<>();
        index.add("notes.txt","other");
        index.add(key.data(),"incomplete");
        index.add(key.commit()+" (1)","duplicate");
        index.add("nested/"+key.commit(),"nested");
        assertTrue(index.empty());
        assertThrows(IOException.class,index::anchor);
        index.add(key.commit(),"commit");
        assertEquals(key,index.anchor());
        assertEquals("incomplete",index.payload(key));
        assertNull(Name.parse(key.data().replace(".key.",".books.")));
        assertNull(Name.parse(key.commit().replace(".key.",".unknown.")));
        assertNull(Name.parse(key.data()+"\n"));
        assertThrows(IOException.class,()->index.add(key.data(),"same name"));
    }
    @Test public void unconfirmedPrivateAndUnfinishedPayloadsAreNotRead()throws Exception{
        Name published=item(BUILTIN),sent=item(BUILTIN),privateItem=item(CUSTOM),partial=item(BUILTIN);
        Index<String> index=new Index<>();
        publish(index,key);publish(index,published);publish(index,sent);publish(index,privateItem);
        index.add(partial.data(),partial.data());
        assertEquals(Set.of(published.batch()),index.pending(group,false,Set.of(sent.batch())).keySet());
        assertEquals(Set.of(privateItem.batch(),published.batch()),index.pending(group,true,Set.of(sent.batch())).keySet());
        assertThrows(IOException.class,()->index.payload(partial));
        assertThrows(IOException.class,()->index.pending(uuid(),true,Collections.emptySet()));
    }
    @Test public void attemptsHaveIndependentAuthenticationAndOneBatchIdentity()throws Exception{
        Name a=item(BUILTIN),b=new Name(group,BUILTIN,a.batch(),uuid());
        Index<String> index=new Index<>();
        publish(index,key);index.add(a.commit(),a.commit());publish(index,b);
        assertThrows(IOException.class,()->index.payload(a));
        assertEquals(b.data(),index.payload(b));
        assertEquals(List.of(a,b),index.pending(group,false,Collections.emptySet()).get(a.batch()));
        assertTrue(index.pending(group,false,Set.of(b.batch())).isEmpty());
        assertNotEquals(a.purpose(),b.purpose());
        assertNotEquals(a.purpose(),new Name(group,CUSTOM,a.batch(),a.attempt()).purpose());
        assertNotEquals(a.purpose(),new Name(uuid(),BUILTIN,a.batch(),a.attempt()).purpose());
        Batch batch=new Batch(group,b.batch(),"catalog",false,0,Collections.emptyList());
        assertTrue(a.matches(batch));assertTrue(b.matches(batch));assertFalse(key.matches(batch));
        assertFalse(b.matches(new Batch(group,b.batch(),"catalog",true,0,Collections.emptyList())));
    }
    @Test public void ambiguousFoldersAndCrossScopeCollisionsStopBeforeMerge()throws Exception{
        Index<String> mixed=new Index<>();
        publish(mixed,key);publish(mixed,Name.anchor(uuid()));
        assertThrows(IOException.class,mixed::anchor);
        Index<String> collision=new Index<>();
        Name a=item(BUILTIN),b=new Name(group,CUSTOM,a.batch(),uuid());
        publish(collision,key);publish(collision,a);publish(collision,b);
        assertThrows(IOException.class,()->collision.pending(group,true,Collections.emptySet()));
    }
    @Test public void onlyThePendingAuthorCanRecoverAnIncompletePublication()throws Exception{
        Name first=item(BUILTIN),retry=new Name(group,BUILTIN,first.batch(),uuid());
        SyncFiles.Reader missing=n->{throw new IOException("incomplete");};
        assertNull(received(List.of(first),Set.of(first.batch()),missing));
        assertThrows(IOException.class,()->received(List.of(first),Set.of(uuid()),missing));
        assertThrows(IOException.class,()->received(List.of(first),Collections.emptySet(),missing));
        Batch saved=new Batch(group,first.batch(),"catalog",false,1,List.of());
        assertSame(saved,received(List.of(first,retry),Set.of(first.batch()),n->{
            if(n.equals(first))throw new IOException("partial");
            return saved;
        }));
    }
    @Test public void readableEncryptedBatchIsBoundToOneGroupScopeAndAttempt()throws Exception{
        Name n=item(BUILTIN);
        Edit e=new Edit(uuid(),"",1,uuid(),new Row(new Key(Kind.PLAN,"0","plan"),List.of("30","0","","0")));
        Batch batch=new Batch(group,n.batch(),"catalog",false,1,List.of(e));
        File plain=File.createTempFile("ccj-sync-",".clear"),sealed=File.createTempFile("ccj-sync-",".wire");
        try(ProtectedFile.Credentials key=ProtectedFile.fromDevice(new byte[48])){
            SyncLog.write(batch,plain);
            ProtectedFile.seal(plain,sealed,key,n.purpose());
            File checked=ProtectedFile.open(sealed,plain.getParentFile(),key,n.purpose());
            try{assertEquals(batch,SyncLog.read(checked));}finally{ProtectedFile.discard(checked);}
            Name moved=new Name(group,CUSTOM,n.batch(),n.attempt());
            assertThrows(IOException.class,()->ProtectedFile.open(sealed,plain.getParentFile(),key,moved.purpose()));
            assertThrows(IOException.class,()->ProtectedFile.open(sealed,plain.getParentFile(),key,ProtectedFile.BACKUP));
        }finally{ProtectedFile.discard(plain);ProtectedFile.discard(sealed);}
    }
}
