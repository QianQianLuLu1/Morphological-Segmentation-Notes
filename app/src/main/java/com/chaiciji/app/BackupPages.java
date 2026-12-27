package com.chaiciji.app;

import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.widget.*;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import java.io.*;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import static com.chaiciji.app.Ui.*;
import static com.chaiciji.app.HapticPolicy.Cue;

/** Android's document picker grants access to exactly one document. */
final class BackupPages {
    private final Screens s;
    private final MainActivity a;
    private final Ui u;
    private final Transfer transfer;
    private final ActivityResultLauncher<String> create;
    private final ActivityResultLauncher<String[]> select;
    private static final DateTimeFormatter DATE=DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm",Locale.CHINA);
    static final class Transfer {
        // Only values survive a configuration change. Never hold a window or a URI permission here.
        File source;
        boolean undo;
        Backup.Report incoming,current;
        String message;
        void clear(){
            if(!undo && source!=null && source.exists() && !source.delete())
                android.util.Log.w("Chaiciji","Temporary import retained");
            source=null;incoming=current=null;undo=false;message=null;
        }
    }
    BackupPages(Screens screens){
        s=screens;a=s.a;u=s.u;transfer=a.app.transfer;
        create=a.registerForActivityResult(new ActivityResultContracts.CreateDocument("application/octet-stream"),uri->picked(uri,true));
        select=a.registerForActivityResult(new ActivityResultContracts.OpenDocument(),uri->picked(uri,false));
    }
    void save(Bundle b){
        if("backup".equals(s.route))b.putBoolean("hadPreview",transfer.incoming!=null);
    }
    boolean restore(Bundle b,String route){
        if(!"backup".equals(route))return false;
        if(transfer.incoming==null && b.getBoolean("hadPreview") && transfer.message==null)
            transfer.message="请重新选择备份文件并核对内容";
        render();return true;
    }
    void open(){transfer.clear();render();}
    private void render(){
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
        u.add(send,u.txt("换机或卸载前，请把 .ccj 文件保存在应用外。文件未加密，请妥善保管。",14,SUB,false),MATCH,WRAP);
        u.gap(send,14);u.add(send,u.button("导出备份",MINT,INK,()->launch(true)),MATCH,51);u.add(body,send,MATCH,WRAP);
        u.gap(body,14);
        LinearLayout read=s.panel(WHITE);
        u.add(read,u.txt("从文件恢复",17,INK,true),MATCH,WRAP);u.gap(read,8);
        u.add(read,u.txt("先预览再整体替换。自动保留恢复前的最近一份本机副本，不改动这台设备的发音、震动和显示偏好。",14,SUB,false),MATCH,WRAP);
        u.gap(read,14);u.add(read,u.button("选择备份文件",INK,WHITE,()->launch(false)),MATCH,51);
        if(a.state.hasUndo){u.gap(read,12);u.add(read,u.button("撤销上次恢复",BLUSH,INK,()->inspect(null)),MATCH,50);}
        u.add(body,read,MATCH,WRAP);u.gap(body,14);
        u.add(body,u.txt("本机副本随卸载或清除数据一同删除。词库和语音模型由安装包提供，无需备份。",13,SUB,false),MATCH,WRAP);
        s.subpage("backup","数据备份与恢复",body,null,()->{transfer.clear();s.profile();});
        if(transfer.message!=null){a.toast(transfer.message);transfer.message=null;}
    }
    private void launch(boolean export){
        if(a.busy)return;
        try{
            if(export)create.launch("拆词记-"+DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss",Locale.CHINA).format(LocalDateTime.now())+".ccj");
            else select.launch(new String[]{"*/*"});
        }catch(android.content.ActivityNotFoundException e){s.notice("无法打开文件选择器","请启用系统文件管理器后重试。");}
    }
    private void picked(Uri uri,boolean export){
        if(uri==null || a.isDestroyed() || a.isFinishing())return;
        if(a.busy || a.state==null){a.root.postDelayed(()->picked(uri,export),120);return;}
        if(!"content".equals(uri.getScheme())){s.notice("无法读取","请从系统文件选择器中选择文件。");return;}
        if(!export){inspect(uri);return;}
        run("正在导出备份…",db->{
            File file=File.createTempFile("ccj-out-",".ccj",a.getCacheDir());
            try{
                Backup.write(db,file);
                try(InputStream in=new BufferedInputStream(new FileInputStream(file));
                    OutputStream out=a.getContentResolver().openOutputStream(uri,"wt")){
                    if(out==null)throw new IOException();
                    Backup.copy(in,out);out.flush();
                }
                transfer.message="备份已导出";
            }finally{if(!file.delete())android.util.Log.w("Chaiciji","Temporary export retained");}
        });
    }
    private void inspect(Uri uri){
        transfer.clear();
        run("正在检查备份…",db->{
            transfer.undo=uri==null;
            if(uri==null){
                transfer.source=Backup.previous(db);
                if(transfer.source==null)throw new IOException("找不到上次恢复前的副本");
            }else{
                transfer.source=File.createTempFile("ccj-in-",".ccj",a.getCacheDir());
                try(InputStream in=a.getContentResolver().openInputStream(uri);
                    OutputStream out=new BufferedOutputStream(new FileOutputStream(transfer.source))){
                    if(in==null)throw new IOException();
                    Backup.copy(in,out);
                }
            }
            transfer.current=new Backup.Report(db.getReadableDatabase(),System.currentTimeMillis(),"");
            transfer.incoming=Backup.inspect(db,transfer.source);
        });
    }
    private void run(String label,Store.Action action){run(label,action,false);}
    private void run(String label,Store.Action action,boolean replacing){
        if(a.busy)return;
        a.busy=true;
        a.page(u.placeholder(ARCHIVE,label),()->{},false);s.route="backup";
        int session=u.haptics.session();
        a.app.update(action,state->{
            if(a.isFinishing()||a.isDestroyed())return;
            if(replacing)u.haptics.resetReveals();
            a.state=state;a.busy=false;a.ensureBook();render();
            if(u.haptics.current(session))u.pageFeedback(transfer.incoming==null?Cue.SUCCESS:Cue.SELECT);
        },error->{
            if(a.isFinishing()||a.isDestroyed())return;
            a.busy=false;transfer.clear();render();
            String hint="请检查文件是否完整、存储空间是否充足，以及所选位置是否可用。";
            if(error instanceof IOException && error.getMessage()!=null && error.getMessage().matches("^[一-龥].*"))hint=error.getMessage();
            new Popups(u,"操作未完成",Cue.WARNING).message(hint+"\n\n已有的学习记录已保留。","知道了");
        });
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
        u.add(body,u.txt("确认后整体替换本机学习数据。恢复前会自动保存一份本机副本，替代上一次的副本。",15,INK,true),MATCH,WRAP);
        u.gap(body,16);
        u.add(body,u.button(transfer.undo?"确认撤销":"确认恢复",SUN,INK,()->new Popups(u,"确认替换本机数据？",Cue.WARNING)
                .message("恢复后的学习进度将以所选备份为准，未完成的卡包也会一起替换。","整体替换",this::replace,"取消",null,true)),MATCH,52);
        u.gap(body,10);u.add(body,u.button("取消",WHITE,INK,this::open),MATCH,50);
        s.subpage("backup",transfer.undo?"撤销上次恢复":"恢复预览",body,null,this::open);
    }
    private void replace(){
        run("正在保存本机副本并恢复…",db->{
            Backup.replace(db,transfer.source,transfer.incoming.digest);
            transfer.clear();transfer.message="已恢复学习数据";
        },true);
    }
}
