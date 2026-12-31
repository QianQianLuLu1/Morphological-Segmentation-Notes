package com.chaiciji.app;

import android.app.job.*;
import android.content.*;
import android.net.Uri;
import android.os.*;
import java.io.*;
import java.lang.ref.WeakReference;
import java.security.GeneralSecurityException;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.*;
import static com.chaiciji.app.SyncLog.Batch;

/** Serialized folder transfers. Database work runs on Store's own queue and never waits
 * for a document provider. Preview state is memory-only and expires on cancellation. */
final class FolderSync {
    private FolderSync(){}
    private static final String TREE="tree",GROUP="group",LABEL="label",CUSTOM="custom",PAUSE="pause",
            ALIAS="alias",WRAPPED="wrapped",SUCCESS="success",REPORT="report",ERROR="error";
    private static final String ACCESS="无法访问同步文件夹。请确认文件服务可用，或重新授权并输入同步密码。";
    private static final int GRANTS=Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_WRITE_URI_PERMISSION;
    private static final int JOB=1403;
    private static final ScheduledExecutorService writer=Executors.newSingleThreadScheduledExecutor();
    private static final AtomicLong generation=new AtomicLong(),revision=new AtomicLong();
    private static volatile Uri held;
    private static volatile CancellationSignal active;
    private static volatile Operation scheduledRun;
    private static volatile Plan pending;
    private static volatile String working,notice;
    private static WeakReference<Runnable> observer=new WeakReference<>(null);

    record Status(Uri tree,String group,String label,boolean custom,boolean paused,long last,String report,String error){
        boolean linked(){return tree!=null;}
    }
    record Proposal(long token,String label,String group,boolean custom,boolean creating,String summary){}
    private record Journal(SyncStore.View view,Set<String> pending){}
    private record Plan(Proposal preview,Uri tree,boolean rekey,long epoch,List<Batch> incoming,
                        ProtectedFile.Credentials key) implements AutoCloseable {
        @Override public void close(){key.close();}
    }
    static long revision(){return revision.get();}
    static String working(){return working;}
    static String notice(){return notice;}
    static Proposal proposal(){Plan p=pending;return p==null?null:p.preview();}
    static void watch(Runnable action){observer=new WeakReference<>(action);}
    private static void refresh(Store app){
        app.getMainExecutor().execute(()->{Runnable observerNow=observer.get();if(observerNow!=null)observerNow.run();});
    }
    private static SharedPreferences prefs(Context c){return c.getSharedPreferences("folderSync",Context.MODE_PRIVATE);}
    static Status status(Context c){
        SharedPreferences p=prefs(c);String uri=p.getString(TREE,null);
        return new Status(uri==null?null:Uri.parse(uri),p.getString(GROUP,""),p.getString(LABEL,""),
                p.getBoolean(CUSTOM,false),p.getBoolean(PAUSE,true),p.getLong(SUCCESS,0),
                p.getString(REPORT,null),p.getString(ERROR,null));
    }
    static Intent picker(){
        return new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)
                .addFlags(GRANTS|Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION|Intent.FLAG_GRANT_PREFIX_URI_PERMISSION);
    }
    static boolean reserved(Context c,Uri uri){
        return uri!=null && (uri.equals(held)||uri.equals(status(c).tree()));
    }
    private static void requireTree(Context c,Uri tree)throws IOException{
        if(!SyncDirectory.valid(tree))throw new IOException("请从系统文件选择器选择可读写的文件夹。");
        if(tree.equals(AutoBackup.status(c).tree()))throw new IOException("请为文件夹同步和本机自动备份选择不同的文件夹。");
    }
    private static void release(Context c,Uri uri){
        if(uri==null || uri.equals(AutoBackup.status(c).tree()))return;
        try{c.getContentResolver().releasePersistableUriPermission(uri,GRANTS);}
        catch(SecurityException ignored){/* Already revoked. */}
    }
    static JobInfo job(Context c){
        return new JobInfo.Builder(JOB,new ComponentName(c,SyncJob.class))
                .setPersisted(true).setPeriodic(TimeUnit.HOURS.toMillis(6)).build();
    }
    private static boolean schedule(Context c){
        try{
            JobScheduler scheduler=c.getSystemService(JobScheduler.class);
            return scheduler.getPendingJob(JOB)!=null || scheduler.schedule(job(c))==JobScheduler.RESULT_SUCCESS;
        }catch(RuntimeException ignored){return false;}
    }
    private static void unschedule(Context c){
        try{c.getSystemService(JobScheduler.class).cancel(JOB);}
        catch(RuntimeException ignored){/* The prefs and DB gates also prevent a stopped job from running. */}
    }
    private static void clearPlan(){
        Plan old=pending;pending=null;held=null;
        if(old!=null)old.close();
    }
    private static void invalidate(){
        generation.incrementAndGet();
        CancellationSignal operation=active;
        if(operation!=null)operation.cancel();
    }
    static void restored(Context app){
        invalidate();
        working=notice=null;
        if(status(app).linked()){
            prefs(app).edit().putBoolean(PAUSE,true).putString(ERROR,"恢复与撤销后已暂停。请核对两边记录再继续合并。").apply();
            unschedule(app);
        }
        writer.execute(()->{clearPlan();if(app instanceof Store store)refresh(store);});
    }
    private static String reason(Exception e){
        Throwable error=e;
        if(error instanceof ExecutionException && error.getCause()!=null)error=error.getCause();
        if(error instanceof SecurityException || error instanceof FileNotFoundException)return ACCESS;
        if(error instanceof GeneralSecurityException)return "无法保存设备密钥，请解锁设备后重新授权并输入密码。";
        if(error instanceof IOException && error.getMessage()!=null && error.getMessage().matches("[一-龥].{1,140}"))
            return error.getMessage();
        return "文件夹同步未完成，请检查文件服务、授权和手机剩余空间后重试。";
    }
    private static final class Operation {
        final Store app;
        final long token;
        final BooleanSupplier external;
        final boolean background;
        final CancellationSignal signal=new CancellationSignal();
        boolean committed;
        Operation(Store app,long token,BooleanSupplier external){
            this.app=app;this.token=token;this.external=external;this.background=external!=null;
        }
        boolean stopped(){
            return token!=generation.get() || signal.isCanceled() ||
                    (background && (external.getAsBoolean() || app.foreground || status(app).paused()));
        }
        void check(){if(stopped())throw new CancellationException();}
        <T> T db(Store.LocalCall<T> task)throws Exception{
            check();
            return app.serialized(local->{check();return task.run(local);}).get();
        }
        SyncDirectory directory(Uri tree)throws IOException{
            requireTree(app,tree);
            return new SyncDirectory(app,tree,this::stopped,signal);
        }
        String prepare(Uri picked,char[] password,boolean custom,boolean creating)throws Exception{
            Status previous=status(app);
            boolean setup=picked!=null;
            Uri tree=setup?picked:previous.tree();
            if(creating && previous.linked())throw new IOException("请先断开之前的同步组。");
            held=tree;
            Journal journal=db(local->new Journal(SyncStore.view(local),SyncStore.unconfirmed(local)));
            SyncStore.View view=journal.view();
            if(background && (view.paused() || !view.group().equals(previous.group()) || custom!=view.custom()))
                throw new IOException("本机记录或同步范围已变更，请先手动核对。");
            SyncDirectory dir=directory(tree);
            if(creating)dir.requireNew();
            String group=creating?SyncLog.uuid():dir.group();
            if(previous.linked() && !group.equals(previous.group()))
                throw new IOException("所选文件夹属于其他同步组。若要切换，请先断开当前组。");
            check();
            ProtectedFile.Credentials key;
            if(setup)key=creating?ProtectedFile.create(password):dir.unlock(password);
            else{
                SharedPreferences prefs=prefs(app);
                try{key=DeviceKey.open(prefs.getString(ALIAS,""),prefs.getString(WRAPPED,""));}
                catch(IOException e){throw new IOException("设备密钥不可用，请重新授权并输入同步密码。",e);}
            }
            boolean retained=false;
            try{
                if(!setup)dir.authenticate(group,key);
                boolean sameGroup=view.group().equals(group);
                List<Batch> incoming=creating?Collections.emptyList():dir.incoming(group,custom,
                        sameGroup?view.seen():Collections.emptySet(),sameGroup?journal.pending():Collections.emptySet(),key);
                SyncStore.Preview preview=db(local->{
                    if(SyncStore.view(local).epoch()!=view.epoch())throw new IOException("读取时学习记录已变化，请刷新预览。");
                    return SyncStore.preview(local,group,custom,incoming);
                });
                boolean confirm=setup || previous.paused() || preview.needsConfirmation() || custom!=previous.custom();
                if(background && confirm)throw new IOException("有需要核对的变动，请打开文件夹同步并确认合并。");
                String summary=preview.summary();
                if(!creating && !sameGroup && incoming.stream().noneMatch(batch->!batch.custom()))
                    summary+="\n文件夹中暂未看到内置词书记录。若另一台设备已学习，请等文件到齐后重新预览。";
                Proposal detail=new Proposal(token,setup?dir.label():previous.label(),group,custom,creating,summary);
                Plan plan=new Plan(detail,tree,setup,preview.epoch(),incoming,key);
                check();
                if(confirm){
                    pending=plan;retained=true;
                    // Do not keep decrypted remote data or an unlocked credential indefinitely.
                    writer.schedule(()->{
                        Plan planNow=pending;
                        if(planNow!=null && planNow.preview().token()==token){
                            clearPlan();notice="预览已过期，请重新核对。";refresh(app);
                        }
                    },5,TimeUnit.MINUTES);
                    return null;
                }
                return apply(plan,dir,false);
            }finally{if(!retained)key.close();}
        }
        String confirm(long ticket)throws Exception{
            Plan plan=pending;
            if(plan==null || plan.preview().token()!=ticket)throw new IOException("预览已失效，请重新核对。");
            pending=null;
            try(plan){
                if(db(SyncStore::view).epoch()!=plan.epoch())throw new IOException("预览后学习记录已变化，请重新核对。");
                SyncDirectory dir=directory(plan.tree());
                if(!plan.preview().creating())dir.authenticate(plan.preview().group(),plan.key());
                return apply(plan,dir,true);
            }
        }
        private void enroll(Plan p,SyncDirectory directory)throws Exception{
            Status previous=status(app);
            String oldAlias=prefs(app).getString(ALIAS,null),alias="sync-"+SyncLog.uuid();
            boolean saved=false,granted=false;
            check();
            try{
                requireTree(app,p.tree());
                app.getContentResolver().takePersistableUriPermission(p.tree(),GRANTS);granted=true;
                String secret=DeviceKey.wrap(alias,p.key());
                try(ProtectedFile.Credentials ignored=DeviceKey.open(alias,secret)){check();}
                if(p.preview().creating())directory.initialize(p.preview().group(),p.key());
                check();
                // If the process stops between saving the grant and committing the merge,
                // recovery is a fresh explicit preview. No unattended write is permitted.
                saved=prefs(app).edit().putString(TREE,p.tree().toString()).putString(ALIAS,alias).putString(WRAPPED,secret)
                        .putString(LABEL,p.preview().label()).putString(GROUP,p.preview().group())
                        .putBoolean(CUSTOM,p.preview().custom()).putBoolean(PAUSE,true).remove(ERROR).commit();
                if(!saved)throw new IOException("同步设置保存失败，请检查手机存储空间。");
                if(oldAlias!=null)DeviceKey.forget(oldAlias);
                if(!p.tree().equals(previous.tree()))release(app,previous.tree());
            }finally{
                if(!saved){
                    DeviceKey.forget(alias);
                    if(granted && !p.tree().equals(previous.tree()))release(app,p.tree());
                }
            }
        }
        private String apply(Plan plan,SyncDirectory dir,boolean confirmed)throws Exception{
            Proposal preview=plan.preview();
            if(plan.rekey())enroll(plan,dir);
            List<Batch> outgoing=db(local->{
                List<Batch> batches=SyncStore.exchange(local,preview.group(),preview.custom(),plan.incoming(),
                        plan.epoch(),confirmed);
                committed=true;
                if(background && !plan.incoming().isEmpty())revision.incrementAndGet();
                return batches;
            });
            check();
            if(confirmed && !prefs(app).edit().putBoolean(PAUSE,false).putBoolean(CUSTOM,preview.custom()).commit())
                throw new IOException("合并后的同步设置未能保存，请重新授权。");
            check();
            // Never replace the periodic job from inside its own callback.
            boolean scheduled=background || schedule(app);
            for(Batch b:outgoing){
                check();
                if(b.custom()&&!preview.custom())throw SyncLog.invalid();
                dir.publish(b,plan.key());
                db(local->{SyncStore.published(local,b);return null;});
            }
            check();
            String message="已读取 "+plan.incoming().size()+" 批，写入并核验 "+outgoing.size()+" 批。";
            String warning=scheduled?null:"后台任务暂未启用，请手动同步。";
            if(!prefs(app).edit().putLong(SUCCESS,System.currentTimeMillis()).putString(REPORT,message)
                    .putString(ERROR,warning).commit())throw new IOException("已完成写入，但未能保存本机同步状态。");
            return message;
        }
    }

    private interface Task { String run(Operation operation)throws Exception; }
    private static void start(Store app,String label,Task task){
        invalidate();
        Operation operation=new Operation(app,generation.get(),null);
        working=label;notice=null;refresh(app);
        writer.execute(()->{
            active=operation.signal;
            try{
                String message=task.run(operation);
                if(!operation.stopped())notice=message;
            }catch(Exception e){
                if(!operation.stopped()){
                    String message=(operation.committed?"本机已合并。尚未确认的写入会在下次继续。\n":"")+reason(e);
                    if(status(app).linked())prefs(app).edit().putString(ERROR,message).apply();
                    notice=message;
                }
            }finally{
                active=null;
                if(pending==null)held=null;
                if(operation.token==generation.get()){working=null;refresh(app);}
            }
        });
    }
    static void connect(Store app,Uri tree,char[] password,boolean custom,boolean create){
        start(app,"正在解锁并预览…",op->{
            try{clearPlan();op.check();return op.prepare(tree,password,custom,create);}
            finally{Arrays.fill(password,'\0');}
        });
    }
    static void sync(Store app,boolean custom){
        start(app,"正在核对文件夹…",op->{clearPlan();return op.prepare(null,null,custom,false);});
    }
    static void confirm(Store app,long token){start(app,"正在合并并核验写入…",op->op.confirm(token));}
    static void cancel(Store app){
        start(app,"正在停止…",op->{clearPlan();return "已停止。已确认的本机变动和已写入的文件会保留。";});
    }
    static void pause(Store app){
        start(app,"正在暂停…",op->{
            clearPlan();op.check();unschedule(app);
            if(!prefs(app).edit().putBoolean(PAUSE,true).commit())throw new IOException("未能保存暂停设置。");
            return "同步已暂停，本机仍可离线学习。";
        });
    }
    static void disconnect(Store app){
        start(app,"正在解除本机授权…",op->{
            clearPlan();op.check();unschedule(app);
            Status status=status(app);
            String alias=prefs(app).getString(ALIAS,null);
            prefs(app).edit().putBoolean(PAUSE,true).apply();
            op.db(local->{SyncStore.disconnect(local);return null;});
            if(!prefs(app).edit().clear().commit())throw new IOException("未能清除同步设置，请再次尝试。");
            release(app,status.tree());
            if(alias!=null)DeviceKey.forget(alias);
            return "已断开。本机学习记录和文件夹中的加密文件均已保留。";
        });
    }
    static void stopped(BooleanSupplier token){
        Operation job=scheduledRun;
        if(job!=null && job.external==token)job.signal.cancel();
    }
    static void scheduled(Store app,BooleanSupplier stopped,Consumer<Boolean> done){
        Operation operation=new Operation(app,generation.get(),stopped);
        writer.execute(()->{
            boolean retry=false;
            try{
                Status s=status(app);
                if(!s.linked() || s.paused() || stopped.getAsBoolean() || pending!=null || working!=null)return;
                if(app.foreground){retry=true;return;}
                scheduledRun=operation;active=operation.signal;operation.check();
                operation.prepare(null,null,s.custom(),false);
            }catch(Exception e){
                if(!operation.stopped()){
                    String message=(operation.committed?"本机已合并。待写入的记录已保留。\n":"")+reason(e);
                    prefs(app).edit().putString(ERROR,message).apply();
                }
                retry=app.foreground;
            }finally{
                scheduledRun=null;active=null;if(pending==null)held=null;
                boolean again=retry;
                app.getMainExecutor().execute(()->done.accept(again));
            }
        });
    }
}
