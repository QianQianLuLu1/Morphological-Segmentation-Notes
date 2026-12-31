package com.chaiciji.app;

import android.content.*;
import android.net.Uri;
import android.provider.DocumentsContract;
import java.io.*;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.CancellationException;
import java.util.function.BooleanSupplier;
import static com.chaiciji.app.BackupRotation.*;

/** Only the system's local storage provider is eligible. No directory scans or pathname access. */
final class BackupFolder implements Archive {
    private static final String AUTHORITY="com.android.externalstorage.documents";
    private static final DateTimeFormatter STAMP=DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss",Locale.ROOT);
    private final ContentResolver resolver;
    private final Uri tree;
    private final BooleanSupplier stopped;
    BackupFolder(ContentResolver resolver,Uri tree,BooleanSupplier stopped){
        if(!local(tree))throw new IllegalArgumentException("请选择本机文件夹");
        this.resolver=resolver;this.tree=tree;this.stopped=stopped;
    }
    static boolean local(Uri tree){
        if(tree==null || !"content".equals(tree.getScheme()) || !AUTHORITY.equals(tree.getAuthority())
                || !DocumentsContract.isTreeUri(tree))return false;
        String id=DocumentsContract.getTreeDocumentId(tree);
        int colon=id.indexOf(':');
        if(colon<=0 || id.substring(0,colon).contains("/") || id.indexOf('\0')>=0 ||
                !tree.equals(DocumentsContract.buildTreeDocumentUri(AUTHORITY,id)))return false;
        for(String part:id.substring(colon+1).split("/",-1))
            if(part.isEmpty() || part.equals(".") || part.equals(".."))return false;
        return true;
    }
    static String label(Uri tree){
        String id=DocumentsContract.getTreeDocumentId(tree);
        return id.startsWith("primary:")?"本机 / "+id.substring(8):id;
    }
    static boolean ownedPath(Uri tree,Uri document,boolean partial){
        if(!local(tree) || document==null || document.getPathSegments().size()!=4)return false;
        String folder=DocumentsContract.getTreeDocumentId(tree);
        String id=document.getLastPathSegment();
        if(id==null || !document.equals(DocumentsContract.buildDocumentUriUsingTree(tree,id))
                || !id.startsWith(folder+"/"))return false;
        String name=id.substring(folder.length()+1);
        return name.matches("拆词记-自动-[0-9]{8}-[0-9]{6}-[a-f0-9]{8}(-[a-f0-9]{4}){3}-[a-f0-9]{12}[.]ccj"+
                (partial?"[.]part":""));
    }
    private void check(){
        if(stopped.getAsBoolean())throw new CancellationException();
    }
    private Uri checked(String value) throws IOException {
        Uri uri=Uri.parse(value);
        if(!ownedPath(tree,uri,false))throw new IOException("无法确认自动备份的保存位置");
        return uri;
    }
    public String fingerprint(String value) throws IOException {
        check();
        return digest(resolver.openInputStream(checked(value)));
    }
    public void remove(String value) throws IOException {
        check();
        if(!DocumentsContract.deleteDocument(resolver,checked(value)))throw new IOException("无法清理旧备份");
    }
    Copy publish(File source) throws IOException {
        String hash=digest(new FileInputStream(source));
        String name="拆词记-自动-"+STAMP.format(LocalDateTime.now())+"-"+UUID.randomUUID()+".ccj";
        Uri parent=DocumentsContract.buildDocumentUriUsingTree(tree,DocumentsContract.getTreeDocumentId(tree));
        check();
        Uri part=DocumentsContract.createDocument(resolver,parent,"application/octet-stream",name+".part");
        String expected=DocumentsContract.getTreeDocumentId(tree)+"/"+name;
        if(!ownedPath(tree,part,true) || !(expected+".part").equals(part.getLastPathSegment()))
            throw new IOException("无法新建自动备份文件");
        try{
            try(InputStream in=new BufferedInputStream(new FileInputStream(source));
                OutputStream out=resolver.openOutputStream(part,"wt")){
                if(out==null)throw new IOException("无法写入自动备份");
                ProtectedFile.transfer(in,out);out.flush();
            }
            check();
            if(!hash.equals(digest(resolver.openInputStream(part))))throw new IOException("自动备份回读校验失败");
            check();
            Uri saved=DocumentsContract.renameDocument(resolver,part,name);
            if(!ownedPath(tree,saved,false) || !expected.equals(saved.getLastPathSegment()))
                throw new IOException("无法保存自动备份");
            part=null;
            return new Copy(saved.toString(),hash);
        }finally{
            // Clean up only this operation's unfinished file. Previously published copies stay intact.
            if(part!=null)try{DocumentsContract.deleteDocument(resolver,part);}catch(Exception ignored){}
        }
    }
}
