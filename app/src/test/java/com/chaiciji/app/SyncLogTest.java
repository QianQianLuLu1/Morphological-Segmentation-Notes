package com.chaiciji.app;

import java.io.*;
import java.nio.file.Files;
import java.util.*;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;
import static com.chaiciji.app.SyncLog.*;
import static com.chaiciji.app.SyncLog.Kind.*;

public class SyncLogTest {
    @org.junit.Rule public final TemporaryFolder dir=new TemporaryFolder();
    private final String a=uuid(),b=uuid(),book=uuid(),term=uuid();
    private Edit update(String device,long clock,Edit previous,Key k,String... fields){
        return new Edit(uuid(),previous==null?"":previous.revision(),clock,device,new Row(k,Arrays.asList(fields)));
    }
    private static SyncMerge merge(Edit... edits)throws IOException{
        SyncMerge m=new SyncMerge();
        for(Edit e:edits)m.add(e);
        m.resolve();
        return m;
    }
    @Test public void batchIsPortableBoundedAndCannotCrossBookConsent() throws Exception {
        Edit lesson=update(a,1,null,new Key(REVIEW,"0",uuid()),"14","2","100","0","2");
        Batch batch=new Batch(uuid(),uuid(),"catalog",false,123,List.of(lesson));
        File f=dir.newFile();
        write(batch,f);
        assertEquals(batch,read(f));
        Files.write(f.toPath(),Arrays.copyOf(Files.readAllBytes(f.toPath()),11));
        assertThrows(IOException.class,()->read(f));
        write(new Batch(uuid(),uuid(),"catalog",false,123,List.of(
                update(a,2,null,new Key(TERM,book,term),"album","相册","0"))),f);
        assertThrows(IOException.class,()->read(f));
        assertThrows(IllegalArgumentException.class,()->Key.parse("PLAN/0/../../other"));
    }
    @Test public void replayRejectsMissingParentsAndChangedRevisionContent()throws Exception{
        Key key=new Key(QUEUE,"2","7");
        Edit one=update(a,1,null,key,"1","4234"),two=update(a,2,one,key);
        assertThrows(IOException.class,()->merge(two));
        assertTrue(merge(two,one,one).rows.isEmpty());
        Edit collision=new Edit(one.revision(),"",1,b,one.row());
        assertThrows(IOException.class,()->merge(collision,one));
        assertThrows(IOException.class,()->merge(one,update(a,1,one,key)));
    }
    @Test public void conflictCopyIsStableAndCanBeDeletedWithoutResurrection()throws Exception{
        Key name=new Key(BOOK,book,"name"),word=new Key(TERM,book,term);
        Edit volume=update(a,1,null,name,"随身词书");
        Edit base=update(a,2,null,word,"bank","银行","0");
        Edit x=update(a,3,base,word,"bank","河岸","0");
        Edit y=update(b,3,base,word,"bank","堤岸","0");
        SyncMerge left=merge(volume,base,x,y),right=merge(y,volume,x,base,x);
        assertEquals(left.rows,right.rows);
        assertEquals(1,left.conflicts);
        assertEquals(4,left.rows.size());
        Key copy=left.rows.keySet().stream().filter(k->k.kind()==TERM && !k.equals(word)).findFirst().get();
        assertNotEquals(left.rows.get(word).get(1),left.rows.get(copy).get(1));
        assertFalse(merge(volume,base,x,y,update(a,4,null,copy)).rows.containsKey(copy));
        assertEquals(2,merge(volume,base,x,update(b,4,base,word)).rows.size());
    }
    @Test public void partialPacksAndChallengeProgressAreMonotoneAcrossBranches()throws Exception{
        Key p=new Key(PACK,"0",uuid()),game=new Key(GAME,"1","0.1");
        Edit start=update(a,1,null,p,"1","1","1","0");
        Edit further=update(a,2,start,p,"1","1","4","0");
        Edit behind=update(b,100,start,p,"1","1","2","0");
        Edit won=update(a,6,null,game,uuid(),"0","1","0","1","4");
        Edit retry=update(b,7,null,game,uuid(),"0","2","1","0","1");
        SyncMerge merged=merge(start,retry,further,won,behind);
        assertEquals(further.row(),merged.rows.get(p));assertEquals(won.row(),merged.rows.get(game));
    }
    @Test public void anExplicitGoalWinsOverAnUnrelatedBrandNewInstall()throws Exception{
        Key k=new Key(PLAN,"0","plan");
        Edit chosen=update(a,1,null,k,"20","0","","0"),fresh=update(b,9,null,k,"10","0","","0");
        assertEquals(chosen.row(),merge(fresh,chosen).rows.get(k));
        Edit reset=update(a,2,chosen,k,"10","0","","0");
        assertEquals(10,merge(chosen,reset,fresh).rows.get(k).number(0));
    }
    @Test public void deletionRacingANewRatingKeepsTheReferencedWord()throws Exception{
        Key volume=new Key(BOOK,book,"name"),word=new Key(TERM,book,term);
        Edit title=update(a,1,null,volume,"本地");
        Edit old=update(a,2,null,word,"open","开","0");
        Edit remove=update(a,3,old,word);
        Edit grade=update(b,3,null,new Key(REVIEW,book,uuid()),term,"1","15000","0","2");
        SyncMerge result=merge(remove,old,title,grade);
        assertEquals(old.row(),result.rows.get(word));
        assertEquals(1,result.conflicts);
    }
}
