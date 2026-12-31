package com.chaiciji.app;

import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.widget.*;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.lifecycle.Lifecycle;
import androidx.lifecycle.LifecycleEventObserver;
import java.io.*;
import java.lang.ref.WeakReference;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.concurrent.*;
import java.util.function.Consumer;
import static com.chaiciji.app.Ui.*;
import static com.chaiciji.app.HapticPolicy.Cue;

/** Manual transfers use a single document. Automatic snapshots require a separate folder grant. */
final class BackupPages {
    private final Screens s;
    private final MainActivity a;
    private final Ui u;
    private final Transfer transfer;
    private final ActivityResultLauncher<String> create;
    private final ActivityResultLauncher<String> locked;
    private final ActivityResultLauncher<String[]> select;
    private final ActivityResultLauncher<Intent> folder;
    private static final DateTimeFormatter DATE=DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm",Locale.CHINA);
    private static final ExecutorService documents=Executors.newSingleThreadExecutor();
    static final class Transfer {
        // A replacement Activity can attach to an in-flight transfer. Never retain its window.
        WeakReference<BackupPages> owner=new WeakReference<>(null);
        File source;
        Uri exportDestination;
        ProtectedFile.Credentials credential;
        boolean undo,needsPassword;
        Backup.Report incoming,current;
        String message,error,working;
        void clear(){
            if(credential!=null)credential.close();
            if(!undo)ProtectedFile.discard(source);
            source=null;exportDestination=null;credential=null;incoming=current=null;undo=needsPassword=false;message=error=null;
        }
    }
    private boolean expired;
    BackupPages(Screens screens){
        s=screens;a=s.a;u=s.u;transfer=a.app.transfer;
        create=a.registerForActivityResult(new ActivityResultContracts.CreateDocument("application/octet-stream"),uri->picked(uri,true,false));
        locked=a.registerForActivityResult(new ActivityResultContracts.CreateDocument("application/octet-stream"),uri->picked(uri,true,true));
        select=a.registerForActivityResult(new ActivityResultContracts.OpenDocument(),uri->picked(uri,false,false));
        folder=a.registerForActivityResult(new ActivityResultContracts.StartActivityForResult(),result->{
            if(result.getResultCode()==android.app.Activity.RESULT_OK && result.getData()!=null)
                pickedFolder(result.getData().getData());
        });
        a.getLifecycle().addObserver((LifecycleEventObserver)(owner,event)->{
            if(transfer.owner.get()!=this || !"backup".equals(s.route))return;
            if(event==Lifecycle.Event.ON_STOP && !a.isChangingConfigurations() && transfer.working==null){
                expire();
            }else if(event==Lifecycle.Event.ON_RESUME && expired){
                expired=false;render();
            }
        });
    }
    private void expire(){
        if(transfer.source==null)return;
        transfer.clear();
        transfer.message="已关闭备份预览，请重新选择并核对内容。";
        expired=true;
        if(u.modal!=null)u.modal.dismiss();
    }
    void save(Bundle b){
        if("backup".equals(s.route))b.putBoolean("hadPreview",transfer.incoming!=null || transfer.needsPassword);
    }
    boolean restore(Bundle b,String route){
        if(!"backup".equals(route))return false;
        if(transfer.source==null && b.getBoolean("hadPreview") && transfer.message==null && transfer.working==null)
            transfer.message="请重新选择备份文件并核对内容";
        render();return true;
    }
    void open(){if(transfer.working==null)transfer.clear();render();}
    private void render(){
        transfer.owner=new WeakReference<>(this);
        if(transfer.working!=null){a.busy=true;s.waiting("backup",transfer.working);return;}
        if(transfer.incoming!=null){preview();return;}
        LinearLayout body=u.col(),intro=s.panel(INK),head=u.row();
        u.add(head,u.icon(ARCHIVE,MINT),24,24);u.gap(head,9);
        u.add(head,u.fitStart("学习数据",10,18,WHITE,true),0,31,1);u.add(intro,head,MATCH,31);u.gap(intro,10);
        u.add(intro,u.fitStart(a.bookName()+"已收集 "+a.collection().owned()+" 张   ·   累计 "+a.collection().stars+" 颗星",9,18,WHITE,true),MATCH,33);
        u.gap(intro,6);
        u.add(intro,u.txt("保留卡包、收藏、词书、自填释义、学习进度、打卡、备考计划、成就、卡面、优先复习、挑战和闯关进度，以及测试和错词记录。跟读录音不会写入备份。",14,0xffc9e9df,false),MATCH,WRAP);
        u.add(body,intro,MATCH,WRAP);u.gap(body,16);
        LinearLayout send=s.panel(WHITE);
        u.add(send,u.txt("导出到文件",17,INK,true),MATCH,WRAP);u.gap(send,8);
        u.add(send,u.txt("换机或卸载前，请把 .ccj 文件另存到可信设备。推荐选择加密备份，普通导出为未加密文件。",14,SUB,false),MATCH,WRAP);
        u.gap(send,14);u.add(send,u.button("导出加密备份",MINT,INK,()->launch(true,true)),MATCH,51);
        u.gap(send,8);u.add(send,u.button("导出备份",WASH,INK,()->launch(true,false)),MATCH,51);u.add(body,send,MATCH,WRAP);
        u.gap(body,14);
        LinearLayout read=s.panel(WHITE);
        u.add(read,u.txt("从文件恢复",17,INK,true),MATCH,WRAP);u.gap(read,8);
        u.add(read,u.txt("先预览再整体替换。恢复和撤销会暂停文件夹同步、重置本机学习计时样本。发音、震动和显示偏好保持不变。",14,SUB,false),MATCH,WRAP);
        u.gap(read,14);u.add(read,u.button("选择备份文件",INK,WHITE,()->launch(false,false)),MATCH,51);
        if(a.state.hasUndo){u.gap(read,12);u.add(read,u.button("撤销上次恢复或合并",BLUSH,INK,()->inspect(null)),MATCH,50);}
        u.add(body,read,MATCH,WRAP);u.gap(body,14);
        automatic(body);
        s.sync.entry(body);
        u.add(body,u.txt("本机副本随卸载或清除数据一同删除。词库和语音模型由安装包提供，无需备份。",13,SUB,false),MATCH,WRAP);
        s.subpage("backup","数据备份与恢复",body,null,()->{transfer.clear();s.profile();});
        if(transfer.exportDestination!=null)askExportPassword();
        else if(transfer.needsPassword){
            String error=transfer.error;transfer.error=null;
            PasswordDialog.ask(u,"解锁备份",false,this::unlock,()->{
                if(!a.isChangingConfigurations() && transfer.owner.get()==this && transfer.needsPassword)transfer.clear();
            },error);
        }else if(transfer.error!=null){
            String error=transfer.error;transfer.error=null;
            new Popups(u,"操作未完成",Cue.WARNING).message(error+"\n\n已有的学习记录已保留。","知道了");
        }
        if(transfer.message!=null){a.toast(transfer.message);transfer.message=null;}
    }
    private void automatic(LinearLayout body){
        LinearLayout panel=s.panel(WHITE);
        class Watch implements View.OnAttachStateChangeListener,SharedPreferences.OnSharedPreferenceChangeListener {
            AutoBackup.Status shown;
            private void refresh(){
                AutoBackup.Status status=AutoBackup.status(a);
                if(!status.equals(shown)){shown=status;showAutomatic(panel,status);}
            }
            public void onViewAttachedToWindow(View v){
                AutoBackup.prefs(a).registerOnSharedPreferenceChangeListener(this);
                refresh();
            }
            public void onViewDetachedFromWindow(View v){
                AutoBackup.prefs(a).unregisterOnSharedPreferenceChangeListener(this);
            }
            public void onSharedPreferenceChanged(SharedPreferences p,String key){
                if(panel.isAttachedToWindow())refresh();
            }
        }
        Watch watch=new Watch();watch.refresh();
        panel.addOnAttachStateChangeListener(watch);
        u.add(body,panel,MATCH,WRAP);u.gap(body,14);
    }
    private void showAutomatic(LinearLayout panel,AutoBackup.Status status){
        panel.removeAllViews();
        boolean enabled=status.tree()!=null;
        u.add(panel,u.txt("本机自动备份",17,INK,true),MATCH,WRAP);u.gap(panel,8);
        String info=enabled?"保存位置  "+BackupFolder.label(status.tree())+"\n上次成功  "+
                (status.last()==0?"暂无":DATE.format(Instant.ofEpochMilli(status.last()).atZone(ZoneId.systemDefault())))
                :"未开启。选择本机文件夹后立即备份。";
        u.add(panel,u.txt(info,15,enabled?TEAL:SUB,true),MATCH,WRAP);u.gap(panel,7);
        u.add(panel,u.txt("每天自动备份一次，保留最近 3 份。系统省电时可能延后。"+
                (status.encrypted()?"已开启密码加密。":"自动备份未加密。")+"更改设置不会给旧文件加密。",14,SUB,false),MATCH,WRAP);
        u.gap(panel,10);
        u.add(panel,u.button(status.encrypted()?"更改自动备份密码":"设置自动备份密码",WASH,INK,
                ()->PasswordDialog.ask(u,"自动备份密码",true,pass->change("正在保护自动备份…",
                        done->AutoBackup.encryption(a.app,pass,done)),null)),MATCH,48);
        if(status.encrypted()){
            u.gap(panel,8);
            u.add(panel,u.button("关闭自动备份加密",WASH,INK,()->new Popups(u,"关闭加密？",Cue.WARNING)
                    .message("今后写出的自动备份将能被直接读取。已有加密文件仍需原密码。","关闭加密",
                            ()->change("正在保存设置…",done->AutoBackup.encryption(a.app,null,done)),
                            "取消",null,true)),MATCH,48);
        }
        if(enabled && status.error()!=null){
            u.gap(panel,10);u.add(panel,u.txt(status.error(),14,0xff943909,true),MATCH,WRAP);u.gap(panel,10);
            u.add(panel,u.button("立即重试",MINT,INK,()->change("正在重试自动备份…",
                    done->AutoBackup.run(a.app,()->false,done))),MATCH,50);
        }
        u.gap(panel,12);
        u.add(panel,u.button(enabled?"重新选择文件夹":"开启自动备份",enabled?WASH:MINT,INK,this::confirmFolder),MATCH,50);
        if(enabled){
            u.gap(panel,9);
            u.add(panel,u.button("关闭自动备份",WASH,INK,()->change("正在关闭自动备份…",
                    done->AutoBackup.disable(a.app,done))),MATCH,50);
        }
    }
    private void confirmFolder(){
        new Popups(u,"将备份保存到本机？",Cue.WARNING).message(
                (AutoBackup.status(a).encrypted()?"备份已设置密码，":"备份未加密，")+
                "包含学习记录、自建词书和自填释义，不含跟读录音。请选一个私密的本机文件夹。\n\n授权后立即备份。以后每天自动备份一次，仅轮换本次安装写入且校验通过的自动备份，保留最近 3 份。关闭后不再访问文件夹。",
                "选择文件夹",()->{
                    try{folder.launch(AutoBackup.picker());}
                    catch(android.content.ActivityNotFoundException e){s.notice("无法打开文件选择器","请启用系统文件管理器后重试。");}
                },"取消",null,true);
    }
    private void pickedFolder(Uri tree){
        if(tree==null || a.isDestroyed() || a.isFinishing())return;
        if(a.busy || a.state==null){a.root.postDelayed(()->pickedFolder(tree),120);return;}
        if(!BackupFolder.local(tree)){
            s.notice("请选择本机文件夹","仅支持系统文件管理器中的本机存储子文件夹。原有设置未变。");
            return;
        }
        change("正在保存本机备份…",done->AutoBackup.choose(a.app,tree,done));
    }
    private void change(String label,Consumer<Consumer<String>> operation){
        if(a.busy)return;
        transfer.working=label;render();
        operation.accept(message->{
            transfer.message=message;
            complete(null,null,false);
        });
    }
    private void launch(boolean export,boolean encrypt){
        if(a.busy)return;
        try{
            if(export)(encrypt?locked:create).launch((encrypt?"拆词记-加密-":"拆词记-")+
                    DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss",Locale.CHINA).format(LocalDateTime.now())+".ccj");
            else select.launch(new String[]{"*/*"});
        }catch(android.content.ActivityNotFoundException e){s.notice("无法打开文件选择器","请启用系统文件管理器后重试。");}
    }
    private void picked(Uri uri,boolean export,boolean encrypt){
        if(uri==null || a.isDestroyed() || a.isFinishing())return;
        if(a.busy || a.state==null){a.root.postDelayed(()->picked(uri,export,encrypt),120);return;}
        if(!"content".equals(uri.getScheme())){s.notice("无法读取","请从系统文件选择器中选择文件。");return;}
        if(!export){inspect(uri);return;}
        if(encrypt){transfer.exportDestination=uri;askExportPassword();}
        else write(uri,null);
    }
    private void askExportPassword(){
        Uri uri=transfer.exportDestination;
        PasswordDialog.ask(u,"设置备份密码",true,pass->{
            transfer.exportDestination=null;
            write(uri,pass);
        },()->{
            if(!a.isChangingConfigurations() && transfer.owner.get()==this){
                transfer.exportDestination=null;
                a.toast("已取消导出，所选位置可能留有空文件。");
            }
        });
    }
    private void write(Uri uri,char[] password){
        if(a.busy){if(password!=null)java.util.Arrays.fill(password,'\0');return;}
        run("正在导出备份…",app->{
            File file=null,sealed=null;
            try{
                file=File.createTempFile("ccj-out-",".ccj",app.getCacheDir());
                Store.Catalog catalog=app.backupSnapshot(file).get();
                Backup.inspect(app,catalog,file);
                if(password!=null){
                    sealed=File.createTempFile("ccj-sealed-",".ccj",app.getCacheDir());
                    try(ProtectedFile.Credentials key=ProtectedFile.create(password)){
                        ProtectedFile.sealBackup(file,sealed,key);
                    }
                }
                File output=sealed==null?file:sealed;
                String hash=BackupRotation.digest(new FileInputStream(output));
                try(InputStream in=new BufferedInputStream(new FileInputStream(output));
                    OutputStream out=app.getContentResolver().openOutputStream(uri,"wt")){
                    if(out==null)throw new IOException();
                    ProtectedFile.transfer(in,out);out.flush();
                }
                try{
                    if(!hash.equals(BackupRotation.digest(app.getContentResolver().openInputStream(uri))))
                        throw new IOException();
                }catch(IOException|SecurityException unavailable){
                    throw new IOException("备份已写入，但无法确认文件完整。换机前请重新导出到可读写的位置。",unavailable);
                }
                transfer.message=password==null?"备份已导出":"加密备份已导出";
            }finally{
                if(password!=null)java.util.Arrays.fill(password,'\0');
                ProtectedFile.discard(file);ProtectedFile.discard(sealed);
            }
        });
    }
    private void unlock(char[] password){
        if(a.busy || transfer.source==null){java.util.Arrays.fill(password,'\0');return;}
        transfer.needsPassword=false;
        run("正在解密并检查备份…",app->{
            transfer.credential=ProtectedFile.unlock(transfer.source,password);
            File plain=ProtectedFile.open(transfer.source,app.getCacheDir(),transfer.credential,ProtectedFile.BACKUP);
            try{inspectLocal(app,plain);}
            finally{ProtectedFile.discard(plain);}
        });
    }
    private void inspectLocal(Store app,File source)throws Exception{
        Store.Catalog catalog=app.serialized(db->{
            transfer.current=new Backup.Report(db.getReadableDatabase(),System.currentTimeMillis(),"");
            return db.catalog;
        }).get();
        transfer.incoming=Backup.inspect(app,catalog,source);
    }
    private void inspect(Uri uri){
        transfer.clear();
        run("正在检查备份…",app->{
            transfer.undo=uri==null;
            if(uri==null){
                transfer.source=app.serialized(Backup::previous).get();
                if(transfer.source==null)throw new IOException("找不到上次恢复或合并前的副本");
            }else{
                transfer.source=File.createTempFile("ccj-in-",".ccj",app.getCacheDir());
                try(InputStream in=app.getContentResolver().openInputStream(uri);
                    OutputStream out=new BufferedOutputStream(new FileOutputStream(transfer.source))){
                    if(in==null)throw new IOException();
                    ProtectedFile.transfer(in,out);
                }
                if(ProtectedFile.encrypted(transfer.source)){transfer.needsPassword=true;return;}
            }
            inspectLocal(app,transfer.source);
        });
    }
    private interface Work {void run(Store app)throws Exception;}
    private void run(String label,Work action){run(label,action,false);}
    private void run(String label,Work action,boolean replacing){
        if(a.busy)return;
        transfer.working=label;render();
        Store app=a.app;
        documents.execute(()->{
            try{
                action.run(app);
                if(replacing)app.update(null,state->complete(state,null,true),error->{
                    transfer.message="已恢复备份，重新打开应用以刷新学习数据。";
                    complete(null,null,true);
                });
                else app.getMainExecutor().execute(()->complete(null,null,false));
            }catch(Exception e){
                Throwable cause=e instanceof ExecutionException && e.getCause()!=null?e.getCause():e;
                app.getMainExecutor().execute(()->complete(null,cause,false));
            }
        });
    }
    private void complete(Store.State state,Throwable error,boolean replacing){
        transfer.working=null;
        if(error!=null){
            if(error instanceof ProtectedFile.UnlockFailure && transfer.source!=null){
                if(transfer.credential!=null)transfer.credential.close();
                transfer.credential=null;transfer.incoming=transfer.current=null;
                transfer.needsPassword=true;
            }else transfer.clear();
            transfer.error=error instanceof IOException && error.getMessage()!=null &&
                    error.getMessage().matches("^[一-龥].*")?error.getMessage():
                    "请检查文件是否完整、存储空间是否充足，以及所选位置是否可用。";
        }
        BackupPages page=transfer.owner.get();
        if(page==null || page.a.isFinishing() || page.a.isDestroyed() || !"backup".equals(page.s.route)){
            if(page==null || !page.a.isChangingConfigurations())transfer.clear();
            return;
        }
        MainActivity owner=page.a;
        if(replacing)owner.u.haptics.resetReveals();
        if(state!=null){owner.state=state;owner.ensureBook();}
        owner.busy=false;
        if(!owner.getLifecycle().getCurrentState().isAtLeast(Lifecycle.State.STARTED) && !owner.isChangingConfigurations()){
            page.expire();page.expired=true;
            return;
        }
        page.render();
        if(error==null && owner==a && !transfer.needsPassword)
            owner.u.pageFeedback(transfer.incoming==null?Cue.SUCCESS:Cue.SELECT);
    }
    private void compare(LinearLayout block,String label,String local,String incoming){
        LinearLayout row=u.row();
        u.add(row,u.fitStart(label,8,14,SUB,false),0,MATCH,1.35f);
        u.add(row,u.fit(local,8,14,INK,true),0,MATCH,1);
        u.add(row,u.icon(RIGHT,SUB),16,16);
        u.add(row,u.fit(incoming,8,14,TEAL,true),0,MATCH,1);
        u.add(block,row,MATCH,40);
    }
    private void preview(){
        Backup.Report l=transfer.current,r=transfer.incoming;
        LinearLayout body=u.col(),block=s.panel(WHITE);
        String date=DATE.format(Instant.ofEpochMilli(r.created).atZone(ZoneId.systemDefault()));
        u.add(body,u.txt((transfer.undo?"本机副本":"备份时间")+"  "+date,15,TEAL,true),MATCH,WRAP);
        u.gap(body,12);compare(block,"数据","本机","恢复后");s.line(block);
        compare(block,"四六级卡包",""+l.packs,""+r.packs);compare(block,"四六级收藏",""+l.owned,""+r.owned);
        compare(block,"已学词卡",""+l.learned(),""+r.learned());
        compare(block,"自评次数",""+l.reviews,""+r.reviews);compare(block,"测试答题",""+l.answers,""+r.answers);
        compare(block,"错词",""+l.mistakes,""+r.mistakes);compare(block,"达标天数",""+l.achievements,""+r.achievements);
        compare(block,"手动目标",""+l.target,""+r.target);
        compare(block,"备考计划",l.plan,r.plan);
        compare(block,"闪卡 / 金卡",l.flash+" / "+l.gold,r.flash+" / "+r.gold);
        s.line(block);
        for(int i=1;i<=4;i++)compare(block,WordIndex.NAMES[i]+"收藏",""+l.ownedByBook[i],""+r.ownedByBook[i]);
        compare(block,"备考词书卡包",""+l.bookPacks,""+r.bookPacks);
        compare(block,"备考闪卡 / 金卡",l.bookFlash+" / "+l.bookGold,r.bookFlash+" / "+r.bookGold);
        compare(block,"优先复习",""+l.queued,""+r.queued);
        compare(block,"累计星星",""+l.stars,""+r.stars);
        s.line(block);
        compare(block,"自定义词书",""+l.customBooks,""+r.customBooks);
        compare(block,"自定义词条",""+l.terms,""+r.terms);
        compare(block,"词书已学",""+l.bookLearned,""+r.bookLearned);
        compare(block,"词书自评",""+l.bookReviews,""+r.bookReviews);
        compare(block,"词书答题",""+l.bookAnswers,""+r.bookAnswers);
        u.add(body,block,MATCH,WRAP);u.gap(body,14);
        int add=r.extraCards(l),drop=l.extraCards(r),lost=l.extraLearned(r);
        if(add+drop+lost>0){
            String change=add+drop>0?"四六级收藏将新增 "+add+" 张，移除 "+drop+" 张。":"";
            if(lost>0)change+="备份中没有本机 "+lost+" 张已学词卡的学习记录。";
            u.add(body,u.txt(change,14,drop+lost>0?0xff943909:TEAL,true),MATCH,WRAP);u.gap(body,10);
        }
        u.add(body,u.txt("确认后整体替换本机学习数据，并保留一份操作前的本机副本。文件夹同步将暂停，本机学习计时样本会重置。",15,INK,true),MATCH,WRAP);
        u.gap(body,16);
        u.add(body,u.button(transfer.undo?"确认撤销":"确认恢复",SUN,INK,()->new Popups(u,"确认替换本机数据？",Cue.WARNING)
                .message("恢复后的学习进度将以所选备份为准，未完成的卡包也会一起替换。","整体替换",this::replace,"取消",null,true)),MATCH,52);
        u.gap(body,10);u.add(body,u.button("取消",WHITE,INK,this::open),MATCH,50);
        s.subpage("backup",transfer.undo?"撤销上次恢复或合并":"恢复预览",body,null,this::open);
    }
    private void replace(){
        run("正在保存本机副本并恢复…",app->{
            boolean encrypted=transfer.credential!=null;
            File source=encrypted?ProtectedFile.open(transfer.source,app.getCacheDir(),transfer.credential,
                    ProtectedFile.BACKUP):transfer.source;
            try{
                app.serialized(db->{Backup.replace(db,source,transfer.incoming.digest);return null;}).get();
            }finally{if(encrypted)ProtectedFile.discard(source);}
            transfer.clear();transfer.message="已恢复学习数据";
        },true);
    }
}
