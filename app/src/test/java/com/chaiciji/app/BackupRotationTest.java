package com.chaiciji.app;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;
import static com.chaiciji.app.BackupRotation.*;

public class BackupRotationTest {
    private static final class Folder implements Archive {
        final Map<String,String> files=new HashMap<>();
        final List<String> deleted=new ArrayList<>();
        String failing;
        Copy add(String id){
            files.put(id,"content-"+id);
            return new Copy(id,files.get(id));
        }
        public String fingerprint(String id) throws IOException {
            if(id.equals(failing))throw new IOException("storage unavailable");
            if(!files.containsKey(id))throw new FileNotFoundException();
            return files.get(id);
        }
        public void remove(String id){deleted.add(id);files.remove(id);}
    }
    @Test public void localDayIsTheLimitEvenIfTimeMovesBack(){
        assertTrue(due(Long.MIN_VALUE,1234));
        assertFalse(due(1234,1234));
        assertFalse(due(1234,1233));
        assertTrue(due(1234,1235));
    }
    @Test public void onlyVerifiedOwnedCopiesBeyondThreeAreRemoved() throws IOException {
        Folder folder=new Folder();
        Copy a=folder.add("a"),b=folder.add("b"),c=folder.add("c"),d=folder.add("d");
        folder.add("manual");folder.add("another-installation");
        assertEquals(List.of(a,b,c),trim(List.of(a,b,c,c,d),folder));
        assertEquals(List.of("d"),folder.deleted);
        assertTrue(folder.files.keySet().containsAll(List.of("a","b","c","manual","another-installation")));
    }
    @Test public void replacedAndMissingFilesNeitherCountNorBecomeDeletionTargets() throws IOException {
        Folder folder=new Folder();
        Copy a=folder.add("a"),b=folder.add("b"),c=folder.add("c"),d=folder.add("d"),e=folder.add("e");
        folder.files.put("b","someone else's file");
        folder.files.remove("c");
        assertEquals(List.of(a,d,e),trim(List.of(a,b,c,d,e),folder));
        assertTrue(folder.deleted.isEmpty());
        assertEquals("someone else's file",folder.files.get("b"));
    }
    @Test public void verificationFailureKeepsPriorCopies() throws IOException {
        Folder folder=new Folder();
        List<Copy> history=List.of(folder.add("new"),folder.add("a"),folder.add("b"),folder.add("c"));
        folder.failing="b";
        assertThrows(IOException.class,()->trim(history,folder));
        assertTrue(folder.deleted.isEmpty());
        folder.failing=null;
        folder.files.put("new","broken");
        assertThrows(IOException.class,()->verify(history.get(0),folder));
        assertTrue(folder.deleted.isEmpty());
    }
    @Test public void conflictingReceiptsStopRotationBeforeAnyDeletion(){
        Folder folder=new Folder();
        List<Copy> invalid=List.of(folder.add("a"),folder.add("b"),folder.add("c"),folder.add("d"),
                new Copy("d","replacement"));
        assertThrows(IOException.class,()->trim(invalid,folder));
        assertTrue(folder.deleted.isEmpty());
    }
    @Test public void fingerprintCoversEveryByteAndRequiresReadableInput() throws IOException {
        byte[] data="拆词记".getBytes(StandardCharsets.UTF_8);
        String hash=digest(new ByteArrayInputStream(data));
        assertEquals(hash,digest(new ByteArrayInputStream(data)));
        data[1]^=1;
        assertNotEquals(hash,digest(new ByteArrayInputStream(data)));
        assertThrows(IOException.class,()->digest(null));
    }
}
