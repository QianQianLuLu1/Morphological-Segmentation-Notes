package com.chaiciji.app;

import java.io.*;
import java.nio.file.Files;
import java.util.*;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;

public class ProtectedFileTest {
    @org.junit.Rule public final TemporaryFolder folder=new TemporaryFolder();
    @Test public void reservedHeadersCannotBeInterpretedAsLegacyBackups()throws Exception{
        File file=folder.newFile();
        Files.write(file.toPath(),new byte[]{0x1f,(byte)0x8b,0x08});
        assertFalse(ProtectedFile.encrypted(file));
        Files.write(file.toPath(),new byte[]{'C','C','J','S','E','A','L'});
        assertThrows(IOException.class,()->ProtectedFile.encrypted(file));
        byte[] next=Arrays.copyOf(Files.readAllBytes(file.toPath()),80);
        next[7]=2;
        Files.write(file.toPath(),next);
        assertThrows(IOException.class,()->ProtectedFile.encrypted(file));
        char[] password="password".toCharArray();
        assertThrows(IOException.class,()->ProtectedFile.unlock(file,password));
        assertArrayEquals(new char[8],password);
    }
    @Test public void weakCreationPasswordIsRejectedAndCleared(){
        char[] password="123".toCharArray();
        assertThrows(java.security.GeneralSecurityException.class,()->ProtectedFile.create(password));
        assertArrayEquals(new char[3],password);
    }
    @Test public void portableAcrossDevicesAndBoundToPurpose() throws Exception {
        File source=folder.newFile(),sealed=folder.newFile(),again=folder.newFile();
        byte[] payload=new byte[160_123];new Random(1).nextBytes(payload);
        Files.write(source.toPath(),payload);
        assertFalse(ProtectedFile.encrypted(source));
        char[] password="山川日月-2026".toCharArray();
        try(ProtectedFile.Credentials key=ProtectedFile.create(password)){
            assertEquals(0,password[0]);
            ProtectedFile.sealBackup(source,sealed,key);
            try(ProtectedFile.Credentials restored=ProtectedFile.fromDevice(key.encoded())){
                ProtectedFile.seal(source,again,restored,"backup");
            }
        }
        assertTrue(ProtectedFile.encrypted(sealed));
        assertFalse(Arrays.equals(Files.readAllBytes(again.toPath()),Files.readAllBytes(sealed.toPath())));
        try(ProtectedFile.Credentials key=ProtectedFile.unlock(sealed,"山川日月-2026".toCharArray())){
            File result=ProtectedFile.open(sealed,folder.getRoot(),key,"backup");
            assertArrayEquals(payload,Files.readAllBytes(result.toPath()));
            ProtectedFile.discard(result);
            assertThrows(IOException.class,()->ProtectedFile.open(sealed,folder.getRoot(),key,"sync"));
            byte[] raw=Files.readAllBytes(sealed.toPath());
            raw[raw.length-1]^=1;
            Files.write(sealed.toPath(),raw);
            assertThrows(IOException.class,()->ProtectedFile.open(sealed,folder.getRoot(),key,"backup"));
            Files.write(sealed.toPath(),Arrays.copyOf(raw,raw.length-25));
            assertThrows(IOException.class,()->ProtectedFile.open(sealed,folder.getRoot(),key,"backup"));
        }
        try(ProtectedFile.Credentials wrong=ProtectedFile.unlock(again,"另一个不匹配的密码".toCharArray())){
            assertThrows(ProtectedFile.UnlockFailure.class,()->ProtectedFile.open(again,folder.getRoot(),wrong,"backup"));
        }
        assertEquals(3,Objects.requireNonNull(folder.getRoot().list()).length);
    }
}
