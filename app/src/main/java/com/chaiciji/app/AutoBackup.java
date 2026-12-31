package com.chaiciji.app;

import android.app.job.*;
import android.content.*;
import android.net.Uri;
import android.util.Log;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.*;
import org.json.*;
import static com.chaiciji.app.BackupRotation.*;

/** Device-only settings and receipts. All folder operations are serial and run off the UI thread. */
final class AutoBackup {
    private static final int JOB=1402;
    private static final String TREE="tree",LAST="savedAt",DAY="savedDay",ERROR="error";
    private static final String LOCK="protectedCredential",ALIAS="keyAlias";
    private static final int GRANTS=Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_WRITE_URI_PERMISSION;
    private static final String RESELECT="无法访问备份文件夹，请重新选择本机文件夹。";
    private static final ExecutorService writer=Executors.newSingleThreadExecutor();
    private static final AtomicLong generation=new AtomicLong();
    private AutoBackup(){}
    record Status(Uri tree,long last,String error,boolean encrypted) {}
    static SharedPreferences prefs(Context c){return c.getSharedPreferences("automaticBackup",Context.MODE_PRIVATE);}
    static Status status(Context c){
        SharedPreferences p=prefs(c);
        String tree=p.getString(TREE,null);
        return new Status(tree==null?null:Uri.parse(tree),p.getLong(LAST,0),p.getString(ERROR,null),p.contains(LOCK));
    }
    static Intent picker(){
        return new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).putExtra(Intent.EXTRA_LOCAL_ONLY,true)
                .addFlags(GRANTS|Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION|Intent.FLAG_GRANT_PREFIX_URI_PERMISSION);
    }
    static JobInfo job(Context c){
        return new JobInfo.Builder(JOB,new ComponentName(c,AutoBackupJob.class))
                .setPersisted(true).setPeriodic(TimeUnit.DAYS.toMillis(1)).build();
    }
    private static boolean schedule(Context c){
        JobScheduler scheduler=c.getSystemService(JobScheduler.class);
        return scheduler.getPendingJob(JOB)!=null || scheduler.schedule(job(c))==JobScheduler.RESULT_SUCCESS;
    }
    private static void release(Context c,Uri tree){
        if(tree!=null && FolderSync.reserved(c,tree))return;
        if(tree!=null)try{c.getContentResolver().releasePersistableUriPermission(tree,GRANTS);}
        catch(SecurityException ignored){/* Grant was already revoked. */}
    }
    // SharedPreferences changes its memory image even if a disk write fails. Restore
    // the last durable configuration before another job can act on the new values.
    private static boolean commit(SharedPreferences p,SharedPreferences.Editor update,String... keys){
        Map<String,?> before=p.getAll();
        if(update.commit())return true;
        SharedPreferences.Editor restore=p.edit();
        for(String key:keys){
            Object value=before.get(key);
            if(value instanceof String)restore.putString(key,(String)value);
            else if(value instanceof Long)restore.putLong(key,(Long)value);
            else restore.remove(key);
        }
        restore.apply();
        return false;
    }
    private static void submit(Store app,Callable<String> action,Consumer<String> finished){
        writer.execute(()->{
            String outcome;
            try{outcome=action.call();}
            catch(CancellationException stopped){outcome=null;}
            catch(SecurityException denied){outcome=RESELECT;}
            catch(Exception error){outcome="无法更改自动备份设置，请稍后重试。";}
            String message=outcome;
            app.getMainExecutor().execute(()->finished.accept(message));
        });
    }
    static void choose(Store app,Uri tree,Consumer<String> finished){
        long token=generation.get();
        submit(app,()->{
            if(!BackupFolder.local(tree))return "请在本机存储中选择一个子文件夹。";
            if(FolderSync.reserved(app,tree))return "同步与自动备份需使用不同的文件夹。";
            if(token!=generation.get())return null;
            Uri previous=status(app).tree();
            boolean changed=!tree.equals(previous),accepted=false;
            app.getContentResolver().takePersistableUriPermission(tree,GRANTS);
            try{
                if(!schedule(app))return "系统暂时无法安排每日备份，请稍后重试。";
                SharedPreferences p=prefs(app);
                SharedPreferences.Editor editor=p.edit().putString(TREE,tree.toString()).remove(DAY).remove(ERROR);
                if(changed)editor.remove(LAST);
                if(!commit(p,editor,TREE,DAY,LAST,ERROR)){
                    if(previous==null)app.getSystemService(JobScheduler.class).cancel(JOB);
                    return "无法保存备份位置，请检查手机存储空间。";
                }
                accepted=true;
                if(changed)release(app,previous);
            }finally{
                if(changed && !accepted)release(app,tree);
            }
            return save(app,()->token!=generation.get());
        },finished);
    }
    static void disable(Store app,Consumer<String> finished){
        generation.incrementAndGet();
        submit(app,()->{
            Uri previous=status(app).tree();
            SharedPreferences p=prefs(app);
            if(!commit(p,p.edit().remove(TREE).remove(DAY).remove(LAST).remove(ERROR),TREE,DAY,LAST,ERROR))
                return "自动备份尚未关闭，请检查手机存储空间后重试。";
            app.getSystemService(JobScheduler.class).cancel(JOB);
            release(app,previous);
            return "已关闭自动备份，原有文件已保留。";
        },finished);
    }
    static void run(Store app,BooleanSupplier stop,Consumer<String> finished){
        long token=generation.get();
        submit(app,()->save(app,()->stop.getAsBoolean() || token!=generation.get()),finished);
    }
    static void encryption(Store app,char[] password,Consumer<String> finished){
        long token=generation.incrementAndGet();
        submit(app,()->{
            SharedPreferences p=prefs(app);
            String old=p.contains(LOCK)?p.getString(ALIAS,"auto"):null;
            String alias=password==null?null:"auto-"+UUID.randomUUID();
            boolean committed=false;
            try{
                if(token!=generation.get())return null;
                SharedPreferences.Editor editor=p.edit().remove(DAY).remove(ERROR);
                if(password==null)editor.remove(LOCK).remove(ALIAS);
                else try(ProtectedFile.Credentials key=ProtectedFile.create(password)){
                    String saved=DeviceKey.wrap(alias,key);
                    try(ProtectedFile.Credentials verified=DeviceKey.open(alias,saved)){
                        editor.putString(LOCK,saved).putString(ALIAS,alias);
                    }
                }
                if(token!=generation.get())return null;
                committed=commit(p,editor,LOCK,ALIAS,DAY,ERROR);
                if(!committed)return "未能保存加密设置，原设置已保留。请检查手机存储空间。";
                if(old!=null)DeviceKey.forget(old);
            }finally{
                if(password!=null)Arrays.fill(password,'\0');
                if(!committed && alias!=null)DeviceKey.forget(alias);
            }
            if(status(app).tree()==null)return password==null?"已关闭自动备份加密":"自动备份密码已设置";
            return save(app,()->generation.get()!=token);
        },finished);
    }
    private static String save(Store app,BooleanSupplier stopped){
        Status current=status(app);
        if(current.tree()==null || stopped.getAsBoolean())return null;
        SharedPreferences p=prefs(app);
        String receipts="receipts:"+current.tree();
        String problem="无法读取备份设置，请重新选择文件夹。";
        try{
            BackupFolder folder=new BackupFolder(app.getContentResolver(),current.tree(),stopped);
            List<Copy> history=read(p.getString(receipts,"[]"));
            boolean due=due(p.getLong(DAY,Long.MIN_VALUE),Learning.day(System.currentTimeMillis()));
            if(due){
                problem="无法生成备份，请检查手机存储空间后重试。";
                File file=File.createTempFile("ccj-auto-",".ccj",app.getCacheDir());
                File sealed=null;
                try{
                    Store.Catalog catalog=app.backupSnapshot(file).get();
                    if(stopped.getAsBoolean())return null;
                    problem="备份试读失败，原有文件已保留。请检查手机空间后重试。";
                    Backup.inspect(app,catalog,file);
                    if(stopped.getAsBoolean())return null;
                    File output=file;
                    if(current.encrypted()){
                        problem="加密失败，已暂停写入。请重新设置自动备份密码。";
                        sealed=File.createTempFile("ccj-sealed-",".ccj",app.getCacheDir());
                        try(ProtectedFile.Credentials key=DeviceKey.open(p.getString(ALIAS,"auto"),p.getString(LOCK,""))){
                            ProtectedFile.sealBackup(file,sealed,key);
                        }
                        output=sealed;
                    }
                    problem="备份写入或回读校验失败，请检查文件夹和剩余空间后重试。";
                    Copy saved=folder.publish(output);
                    verify(saved,folder);
                    history.add(0,saved);
                }finally{
                    ProtectedFile.discard(sealed);
                    if(file.exists() && !file.delete())Log.w("Chaiciji","Temporary backup retained");
                }
                // Journal the verified replacement before considering any deletion.
                long now=System.currentTimeMillis();
                problem="备份已写入，但记录未能保存。旧文件已保留，请检查存储空间。";
                if(!commit(p,p.edit().putLong(LAST,now).putLong(DAY,Learning.day(now))
                        .putString(receipts,encode(history)).remove(ERROR),LAST,DAY,receipts,ERROR))throw new IOException();
            }
            if(stopped.getAsBoolean())return null;
            if(history.size()>KEEP){
                problem="新备份已保存，旧文件未能清理。请检查文件夹后重试。";
                List<Copy> kept=trim(history,folder);
                if(!commit(p,p.edit().putString(receipts,encode(kept)).remove(ERROR),receipts,ERROR))throw new IOException();
            }else if(current.error()!=null)p.edit().remove(ERROR).apply();
            return due?"自动备份已保存":"今天已完成自动备份";
        }catch(CancellationException cancelled){return null;}
        catch(Exception error){
            if(stopped.getAsBoolean())return null;
            if(error instanceof SecurityException && !problem.startsWith("加密失败"))problem=RESELECT;
            p.edit().putString(ERROR,problem).apply();
            return problem;
        }
    }
    private static String encode(List<Copy> history){
        JSONArray entries=new JSONArray();
        for(Copy copy:history)entries.put(new JSONArray().put(copy.uri()).put(copy.hash()));
        return entries.toString();
    }
    private static List<Copy> read(String receipts) throws JSONException {
        JSONArray entries=new JSONArray(receipts);
        List<Copy> history=new ArrayList<>();
        for(int i=0;i<entries.length();i++){
            JSONArray item=entries.getJSONArray(i);
            history.add(new Copy(item.getString(0),item.getString(1)));
        }
        return history;
    }
}
