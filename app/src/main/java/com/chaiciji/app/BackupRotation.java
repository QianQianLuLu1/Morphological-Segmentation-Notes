package com.chaiciji.app;

import java.io.*;
import java.security.*;
import java.util.*;

/** Only the private, newest-first receipt list is eligible for rotation. */
final class BackupRotation {
    private BackupRotation(){}
    static final int KEEP=3;
    record Copy(String uri,String hash) {}
    interface Archive {
        String fingerprint(String uri) throws IOException;
        void remove(String uri) throws IOException;
    }
    static boolean due(long savedDay,long today){return savedDay<today;}
    static String digest(InputStream source) throws IOException {
        if(source==null)throw new IOException("无法回读自动备份");
        try(InputStream in=source){
            MessageDigest hash=MessageDigest.getInstance("SHA-256");
            byte[] block=new byte[32768];
            long count=0;
            int n;
            while((n=in.read(block))!=-1){
                if((count+=n)>ProtectedFile.MAX_WIRE)throw new IOException("文件超过备份大小上限");
                hash.update(block,0,n);
            }
            return Base64.getEncoder().encodeToString(hash.digest());
        }catch(NoSuchAlgorithmException impossible){throw new AssertionError(impossible);}
    }
    static void verify(Copy copy,Archive folder) throws IOException {
        if(!copy.hash().equals(folder.fingerprint(copy.uri())))throw new IOException("自动备份回读校验失败");
    }
    static List<Copy> trim(List<Copy> history,Archive folder) throws IOException {
        if(history.size()<=KEEP)return history;
        Map<String,String> receipts=new HashMap<>();
        for(Copy copy:history){
            String prior=receipts.putIfAbsent(copy.uri(),copy.hash());
            if(prior!=null && !prior.equals(copy.hash()))
                throw new IOException("同一文件存在不一致的备份记录，已保留全部副本。");
        }
        Set<String> seen=new HashSet<>();
        List<Copy> kept=new ArrayList<>();
        for(Copy copy:history){
            if(!seen.add(copy.uri()))continue;
            try{
                // An external edit or a reused path breaks ownership. Never remove it.
                if(!copy.hash().equals(folder.fingerprint(copy.uri())))continue;
                if(kept.size()<KEEP)kept.add(copy);
                else folder.remove(copy.uri());
            }catch(FileNotFoundException gone){/* Already removed by the user. */}
        }
        return kept;
    }
}
