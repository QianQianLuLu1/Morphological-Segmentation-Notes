package com.chaiciji.app;

import android.content.*;
import android.net.Uri;
import android.os.Bundle;
import android.widget.*;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import static com.chaiciji.app.Ui.*;
import static com.chaiciji.app.HapticPolicy.Cue;

/** One explicit opt-in per device. A draft selection cannot grant access or publish records. */
final class SyncPages {
    private static final String ROUTE="folderSync";
    private static final DateTimeFormatter DATE=DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm",Locale.CHINA);
    private final MainActivity a;
    private final Screens s;
    private final Ui u;
    private final ActivityResultLauncher<Intent> create,join;
    private final Runnable observer=this::changed;
    private boolean custom;
    SyncPages(Screens screens){
        s=screens;a=s.a;u=s.u;
        create=picker(true);join=picker(false);
    }
    private ActivityResultLauncher<Intent> picker(boolean creating){
        return a.registerForActivityResult(new ActivityResultContracts.StartActivityForResult(),result->{
            if(result.getResultCode()==android.app.Activity.RESULT_OK && result.getData()!=null)
                picked(result.getData().getData(),creating);
        });
    }
    void save(Bundle out){
        if(ROUTE.equals(s.route))out.putBoolean("syncScopeDraft",custom);
    }
    boolean restore(Bundle saved,String route){
        if(!ROUTE.equals(route))return false;
        custom=saved.getBoolean("syncScopeDraft",FolderSync.status(a).custom());
        render();return true;
    }
    void entry(LinearLayout parent){
        FolderSync.Status status=FolderSync.status(a);
        LinearLayout panel=s.panel(WHITE);
        String state=!status.linked()?"未开启":status.paused()?"已暂停":status.error()!=null?"需处理":"已开启";
        s.entry(panel,ARCHIVE,"加密文件夹同步",state,()->{
            custom=FolderSync.status(a).custom();render();
        });
        text(panel,"在两台设备上选择同一同步文件夹，合并离线学习记录。无需注册账号。",SUB);
        u.add(parent,panel,MATCH,WRAP);u.gap(parent,14);
    }
    private boolean gone(){return a.isDestroyed() || a.isFinishing();}
    private void changed(){
        if(gone() || !ROUTE.equals(s.route))return;
        if(a.busy){a.root.postDelayed(observer,100);return;}
        if(FolderSync.working()!=null || FolderSync.proposal()!=null){render();return;}
        // Refresh the published snapshot even if the merge committed just before
        // an interrupted write. The next page must never reuse obsolete book IDs.
        a.update(null,ignored->{
            if(!gone() && ROUTE.equals(s.route)){
                FolderSync.Status status=FolderSync.status(a);
                custom=status.linked() && status.custom();
                render();
            }
        });
    }
    private void text(LinearLayout parent,String value,int color){
        u.add(parent,u.txt(value,14,color,false),MATCH,WRAP);
    }
    private void button(LinearLayout parent,String label,int bg,Runnable action){
        u.gap(parent,10);
        u.add(parent,u.button(label,bg,bg==INK?WHITE:INK,()->{if(!a.busy && !gone())action.run();}),MATCH,50);
    }
    private LinearLayout panel(LinearLayout parent,String label){
        LinearLayout panel=s.panel(WHITE);
        u.add(panel,u.txt(label,17,INK,true),MATCH,WRAP);u.gap(panel,9);
        u.add(parent,panel,MATCH,WRAP);u.gap(parent,14);
        return panel;
    }
    private void render(){
        FolderSync.watch(observer);
        LinearLayout body=u.col();
        FolderSync.Status status=FolderSync.status(a);
        FolderSync.Proposal plan=FolderSync.proposal();
        String work=FolderSync.working();
        if(work!=null){
            LinearLayout waiting=panel(body,work);
            text(waiting,"文件服务可能需要一些时间。停止后，已合并的记录和已写入的文件会保留。",SUB);
            if(!"正在停止…".equals(work))button(waiting,"停止操作",WASH,()->FolderSync.cancel(a.app));
        }else if(plan!=null)preview(body,plan);
        else{
            String message=FolderSync.notice();
            if(message!=null && !message.equals(status.error()) && !message.equals(status.report())){
                text(body,message,TEAL);u.gap(body,12);
            }
            if(!status.linked())setup(body);else manage(body,status);
            LinearLayout privacy=panel(body,"数据与授权");
            text(privacy,"内置词书同步学习进度、计划、测试和错词、优先复习、收藏、卡包、打卡与挑战。录音、发音缓存、个人设置、用时样本和原始导入文件留在本机。",SUB);
            u.gap(privacy,9);
            text(privacy,"文件写入前先加密。请保管好同步密码，遗失后无法找回。此设备用系统密钥保护同步凭据，不保存密码原文。同步组成员持有密码时可解密组内文件。",SUB);
            u.gap(privacy,9);
            text(privacy,"系统文件服务负责在设备之间传输。写入成功仅表示本机文件夹已通过回读校验。请等另一台设备看到完整文件，再进行同步。",SUB);
        }
        s.subpage(ROUTE,"加密文件夹同步",body,null,()->{
            if(FolderSync.working()!=null){
                if(!"正在停止…".equals(FolderSync.working()))FolderSync.cancel(a.app);
                return;
            }
            if(FolderSync.proposal()!=null)FolderSync.cancel(a.app);
            s.backup.open();
        });
    }
    private void setup(LinearLayout body){
        LinearLayout group=panel(body,"连接两台设备");
        text(group,"第一台设备选一个新的专用文件夹并设置同步密码。其他设备在系统文件选择器中找到同一文件夹，输入密码，预览后确认合并。",SUB);
        u.gap(group,9);
        text(group,"请选择支持跨设备同步的文件服务目录。本机普通文件夹需要自行复制全部文件。",SUB);
        s.line(group);
        Switch sw=s.preferenceSwitch(group,"同时同步自建词书",custom);
        sw.setOnCheckedChangeListener((view,value)->{custom=value;u.pageFeedback(Cue.SELECT);});
        text(group,"开启后会共享自建词书名称、词条、自填释义及学习记录。关闭时保留本机自建词书。",SUB);
        button(group,"新建同步组",MINT,()->launch(true));
        button(group,"加入同步组",WASH,()->launch(false));
    }
    private void manage(LinearLayout body,FolderSync.Status status){
        LinearLayout panel=panel(body,status.paused()?"同步已暂停":"已连接同步组");
        text(panel,status.label()+"  ·  组号 "+shortId(status.group()),TEAL);u.gap(panel,8);
        text(panel,status.custom()?"范围为内置和自建词书。":"仅同步 5 本内置词书。",SUB);
        if(status.last()>0){
            u.gap(panel,9);
            text(panel,"上次完成  "+DATE.format(Instant.ofEpochMilli(status.last()).atZone(ZoneId.systemDefault()))+
                    (status.report()==null?"":"\n"+status.report()),SUB);
        }
        u.gap(panel,9);
        text(panel,"开启后，系统约每 6 小时在后台尝试同步一次，可能因省电、文件服务状态或正在学习而延后。",SUB);
        if(status.error()!=null){
            u.gap(panel,10);text(panel,status.error(),0xff943909);
        }
        button(panel,status.paused()?"预览并恢复同步":status.error()==null?"立即同步":"重试同步",MINT,
                ()->FolderSync.sync(a.app,status.custom()));
        if(!status.paused())button(panel,"暂停同步",WASH,()->FolderSync.pause(a.app));
        LinearLayout options=panel(body,"同步设置");
        text(options,status.custom()?"关闭自建词书同步后，已保存到文件夹中的副本仍会保留。":
                "自建词书默认留在本机。开启后将同步词书名称、词条、自填释义及学习记录。",SUB);
        button(options,status.custom()?"仅同步内置词书":"同时同步自建词书",WASH,()->FolderSync.sync(a.app,!status.custom()));
        button(options,"重新授权文件夹",WASH,()->launch(false));
        button(options,"断开同步组",BLUSH,()->new Popups(u,"断开这台设备？",Cue.WARNING).message(
                "这台设备将停止同步，并移除本机文件夹授权、同步凭据和待传队列。学习记录和文件夹中的加密历史仍会保留。其他设备不受影响。",
                "断开",()->FolderSync.disconnect(a.app),"取消",null,true));
        u.gap(options,12);
        text(options,"如需移除共享历史，请先逐台断开，再通过文件服务管理同步文件及其历史版本。",SUB);
    }
    private static String shortId(String group){return group.substring(0,Math.min(8,group.length()));}
    private void preview(LinearLayout body,FolderSync.Proposal plan){
        LinearLayout block=panel(body,plan.creating()?"新建同步组前核对":"合并前核对");
        text(block,plan.label()+"  ·  组号 "+shortId(plan.group()),TEAL);
        u.gap(block,12);text(block,plan.summary(),INK);u.gap(block,12);
        text(block,plan.custom()?"本次将读取和写入自建词书、词条、自填释义及对应学习记录。":
                "本次只同步内置词书。已共享的自建数据不会从文件夹中删除。",SUB);
        u.gap(block,10);
        text(block,"确认后启用后台同步。预览 5 分钟内有效。",SUB);
        button(block,plan.creating()?"确认创建并同步":"确认合并并同步",INK,()->FolderSync.confirm(a.app,plan.token()));
        button(block,"取消",WASH,()->FolderSync.cancel(a.app));
    }
    private void launch(boolean creating){
        try{(creating?create:join).launch(FolderSync.picker());}
        catch(ActivityNotFoundException e){s.notice("无法打开文件选择器","请启用系统文件管理器后重试。");}
    }
    private void picked(Uri tree,boolean creating){
        if(tree==null || gone())return;
        if(a.busy || a.state==null){a.root.postDelayed(()->picked(tree,creating),120);return;}
        if(!ROUTE.equals(s.route))return;
        if(!SyncDirectory.valid(tree) || tree.equals(AutoBackup.status(a).tree())){
            s.notice("请选择独立文件夹","请通过系统文件选择器选择一个可读写的文件夹，并与本机自动备份分开。");
            return;
        }
        PasswordDialog.ask(u,creating?"设置同步密码":"输入同步密码",creating,
                pass->FolderSync.connect(a.app,tree,pass,custom,creating),null);
    }
}
