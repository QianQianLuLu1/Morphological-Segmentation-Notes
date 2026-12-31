package com.chaiciji.app;

import android.content.*;
import android.database.Cursor;
import android.net.Uri;
import android.os.*;
import android.provider.DocumentsContract;
import java.io.*;
import java.util.*;
import java.util.concurrent.CancellationException;
import java.util.function.BooleanSupplier;
import static android.provider.DocumentsContract.Document.*;
import static com.chaiciji.app.SyncFiles.*;
import static com.chaiciji.app.SyncLog.Batch;

/** Only the direct children of a user-selected SAF tree. Each object is written once.
 * An interrupted write never gets a completion marker. No foreign files are deleted. */
final class SyncDirectory {
    private final ContentResolver resolver;
    private final File cache;
    private final Uri tree,parent;
    private final BooleanSupplier stopped;
    private final CancellationSignal signal;
    private final Set<String> existingIds=new HashSet<>();
    private Index<Uri> index;
    private long bytes;
    SyncDirectory(Context app,Uri tree,BooleanSupplier stop,CancellationSignal signal)throws IOException{
        if(!valid(tree))throw new IOException("请在系统文件选择器中选择同步文件夹。");
        this.tree=tree;this.stopped=stop;this.signal=signal;
        cache=new File(app.getCacheDir(),"ccj-sync-temporary");
        if(!cache.isDirectory() && !cache.mkdir())throw new IOException("无法准备同步文件，请检查手机存储空间。");
        // This directory is private to the serialized sync worker. Remove any
        // temporary plaintext left by a process death, never provider documents.
        File[] stale=cache.listFiles(f->f.isFile() && f.getName().matches("ccj-(sync|open)-[a-zA-Z0-9_-]+[.]tmp"));
        if(stale!=null)for(File file:stale)ProtectedFile.discard(file);
        resolver=app.getContentResolver();
        parent=DocumentsContract.buildDocumentUriUsingTree(tree,DocumentsContract.getTreeDocumentId(tree));
        list();
    }
    static boolean valid(Uri tree){
        if(tree==null || !"content".equals(tree.getScheme()) || tree.getAuthority()==null ||
                !DocumentsContract.isTreeUri(tree))return false;
        String id=DocumentsContract.getTreeDocumentId(tree);
        return !id.isEmpty() && tree.equals(DocumentsContract.buildTreeDocumentUri(tree.getAuthority(),id));
    }
    private void check(){
        if(stopped.getAsBoolean() || signal.isCanceled())throw new CancellationException();
    }
    private void list()throws IOException{
        check();index=new Index<>();existingIds.clear();
        Uri children=DocumentsContract.buildChildDocumentsUriUsingTree(tree,DocumentsContract.getTreeDocumentId(tree));
        String[] fields={COLUMN_DOCUMENT_ID,COLUMN_DISPLAY_NAME,COLUMN_MIME_TYPE};
        try(Cursor c=resolver.query(children,fields,null,null,null,signal)){
            if(c==null || c.getExtras().getBoolean(DocumentsContract.EXTRA_LOADING) ||
                    c.getExtras().getString(DocumentsContract.EXTRA_ERROR)!=null)
                throw new IOException("文件夹目录尚未读取完整，请稍后重试。");
            while(c.moveToNext()){
                check();
                String id=c.getString(0);
                if(id==null || id.isEmpty() || !existingIds.add(id))throw incomplete();
                if(MIME_TYPE_DIR.equals(c.getString(2)))continue;
                index.add(c.getString(1),DocumentsContract.buildDocumentUriUsingTree(tree,id));
            }
        }
    }
    String label(){
        try(Cursor c=resolver.query(parent,new String[]{COLUMN_DISPLAY_NAME},null,null,null,signal)){
            if(c!=null && c.moveToFirst() && c.getString(0)!=null){
                String value=c.getString(0).replaceAll("[\\p{Cntrl}\\p{Cf}]","").trim();
                if(!value.isEmpty())return value.substring(0,Math.min(80,value.length()));
            }
        }catch(RuntimeException ignored){/* A display label is optional. */}
        return "已授权文件夹";
    }
    void requireNew()throws IOException{
        if(!index.empty())throw new IOException("这个文件夹已有同步记录。请使用「加入同步组」，或选择新的文件夹。");
    }
    private File temp()throws IOException{return File.createTempFile("ccj-sync-",".tmp",cache);}
    private void copy(InputStream input,OutputStream output,long limit)throws IOException{
        byte[] buffer=new byte[32768];long size=0;
        for(int count;(count=input.read(buffer))!=-1;){
            check();
            if((size+=count)>limit)throw new IOException("同步文件超过大小上限。");
            output.write(buffer,0,count);
        }
        check();
    }
    private File download(Uri uri,boolean anchor)throws IOException{
        check();File file=temp();
        try{
            ParcelFileDescriptor fd=resolver.openFileDescriptor(uri,"r",signal);
            if(fd==null)throw incomplete();
            try(InputStream in=new ParcelFileDescriptor.AutoCloseInputStream(fd);
                OutputStream out=new BufferedOutputStream(new FileOutputStream(file))){
                copy(in,out,anchor?4096:ProtectedFile.MAX_WIRE);
            }
            return file;
        }catch(IOException|RuntimeException e){ProtectedFile.discard(file);throw e;}
    }
    private static void checkManifest(File plain,String group)throws IOException{
        try(DataInputStream in=new DataInputStream(new FileInputStream(plain))){
            if(!"CHAICIJI-FOLDER-1".equals(in.readUTF()) || !group.equals(in.readUTF()) || in.read()!=-1)throw incomplete();
        }
    }
    String group()throws IOException{return index.anchor().group();}
    ProtectedFile.Credentials unlock(char[] password)throws Exception{
        Name name=index.anchor();
        File encrypted=download(index.payload(name),true);
        try{
            ProtectedFile.Credentials key=ProtectedFile.unlock(encrypted,password);
            try{verify(encrypted,name,key,null);return key;}
            catch(Exception e){key.close();throw e;}
        }finally{ProtectedFile.discard(encrypted);}
    }
    void authenticate(String group,ProtectedFile.Credentials key)throws IOException{
        Name anchor=index.anchor();
        if(!anchor.group().equals(group))throw new IOException("同步组已更换，请重新选择文件夹。");
        File encrypted=download(index.payload(anchor),true);
        try{verify(encrypted,anchor,key,null);}
        finally{ProtectedFile.discard(encrypted);}
    }
    private Batch verify(File encrypted,Name name,ProtectedFile.Credentials key,Batch expected)throws IOException{
        File plain=ProtectedFile.open(encrypted,cache,key,name.purpose());
        try{
            if(name.anchor()){checkManifest(plain,name.group());return null;}
            Batch actual=SyncLog.read(plain);
            if(!name.matches(actual) || expected!=null && !actual.equals(expected))throw incomplete();
            return actual;
        }finally{ProtectedFile.discard(plain);}
    }
    List<Batch> incoming(String group,boolean custom,Set<String> seen,Set<String> unconfirmed,
                         ProtectedFile.Credentials key)throws IOException{
        List<Batch> result=new ArrayList<>();
        long count=0;
        for(List<Name> attempts:index.pending(group,custom,seen).values()){
            check();
            Batch batch=received(attempts,unconfirmed,n->{
                File encrypted=download(index.payload(n),false);
                try{
                    Batch decoded=verify(encrypted,n,key,null);
                    bytes+=encrypted.length();
                    return decoded;
                }finally{ProtectedFile.discard(encrypted);}
            });
            check();
            if(batch==null)continue;
            if((count+=batch.changes().size())>SyncLog.LIMIT || bytes>ProtectedFile.MAX_WIRE)
                throw new IOException("待合并记录超过当前容量，请先保留独立备份。");
            result.add(batch);
        }
        return Collections.unmodifiableList(result);
    }
    private Uri create(String name)throws IOException{
        check();
        Uri uri=DocumentsContract.createDocument(resolver,parent,"application/octet-stream",name);
        if(uri==null)throw new IOException("无法在所选文件夹创建同步文件。");
        String id=DocumentsContract.getDocumentId(uri);
        if(id==null || id.equals(DocumentsContract.getTreeDocumentId(tree)) ||
                !uri.equals(DocumentsContract.buildDocumentUriUsingTree(tree,id)) || !existingIds.add(id))throw incomplete();
        // A provider can silently suffix or replace a display name. Only write into
        // a newly allocated document with exactly the requested immutable name.
        try(Cursor c=resolver.query(uri,new String[]{COLUMN_DOCUMENT_ID,COLUMN_DISPLAY_NAME},null,null,null,signal)){
            if(c==null || !c.moveToFirst() || !id.equals(c.getString(0)) || !name.equals(c.getString(1)))
                throw new IOException("文件夹未保留同步文件名，请换用支持原文件名的文件夹。");
        }
        return uri;
    }
    private void write(Uri uri,InputStream source)throws IOException{
        check();
        ParcelFileDescriptor fd=resolver.openFileDescriptor(uri,"w",signal);
        if(fd==null)throw new IOException("没有写入文件夹的权限。");
        try(OutputStream out=new ParcelFileDescriptor.AutoCloseOutputStream(fd)){
            copy(source,out,ProtectedFile.MAX_WIRE);out.flush();
        }
    }
    void initialize(String group,ProtectedFile.Credentials key)throws Exception{
        requireNew();
        publish(Name.anchor(group),key,null);
        list();
        authenticate(group,key);
    }
    void publish(Batch batch,ProtectedFile.Credentials key)throws Exception{
        if(!batch.group().equals(group()))throw incomplete();
        publish(Name.batch(batch),key,batch);
    }
    private void publish(Name n,ProtectedFile.Credentials key,Batch batch)throws Exception{
        File plain=temp(),wire=null,roundTrip=null;
        try{
            if(n.anchor()){
                try(DataOutputStream out=new DataOutputStream(new FileOutputStream(plain))){
                    out.writeUTF("CHAICIJI-FOLDER-1");out.writeUTF(n.group());
                }
            }else SyncLog.write(batch,plain);
            check();wire=temp();
            ProtectedFile.seal(plain,wire,key,n.purpose());
            Uri data=create(n.data());
            try(InputStream in=new FileInputStream(wire)){write(data,in);}
            roundTrip=download(data,n.anchor());
            verify(roundTrip,n,key,batch);
            // Only a successfully authenticated and compared payload can acquire a
            // marker. Its name is sufficient, even on providers that reorder writes.
            Uri marker=create(n.commit());
            write(marker,new ByteArrayInputStream(new byte[]{1}));
            File receipt=download(marker,true);
            try(DataInputStream in=new DataInputStream(new FileInputStream(receipt))){
                if(in.read()!=1 || in.read()!=-1)throw incomplete();
            }finally{ProtectedFile.discard(receipt);}
            check();
        }finally{
            ProtectedFile.discard(plain);ProtectedFile.discard(wire);ProtectedFile.discard(roundTrip);
        }
    }
}
