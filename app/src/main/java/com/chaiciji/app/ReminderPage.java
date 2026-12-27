package com.chaiciji.app;

import android.Manifest;
import android.app.TimePickerDialog;
import android.content.*;
import android.content.pm.PackageManager;
import android.os.*;
import android.provider.Settings;
import android.view.View;
import android.widget.*;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import static com.chaiciji.app.Ui.*;

final class ReminderPage {
    private final Screens s;
    private final MainActivity a;
    private final Ui u;
    private final ActivityResultLauncher<String> request;
    private TimePickerDialog picker;
    private Switch toggle;
    private TextView time,summary,settings;
    private boolean refreshing;
    ReminderPage(Screens screens){
        s=screens;a=s.a;u=s.u;
        request=a.registerForActivityResult(new ActivityResultContracts.RequestPermission(),ok->{
            Reminders.set(a,ok && Reminders.allowed(a),Reminders.time(a));
            refresh();
        });
    }
    void save(Bundle out){
        if("reminder".equals(s.route) && picker!=null && picker.isShowing())
            out.putBundle("reminderPicker",picker.onSaveInstanceState());
    }
    void open(Bundle state){
        LinearLayout body=u.col(),options=s.panel(WHITE);
        u.pad(options,16,5);
        toggle=s.preferenceSwitch(options,"每日学习提醒",Reminders.enabled(a));
        toggle.setOnCheckedChangeListener((v,on)->{
            if(refreshing)return;
            if(on)enable();else Reminders.set(a,false,Reminders.time(a));
            refresh();
            u.haptics.fire(on?HapticPolicy.Cue.ON:HapticPolicy.Cue.OFF);
        });
        s.line(options);
        time=s.entry(options,CLOCK,"提醒时间",Reminders.displayTime(a),()->pick(null));
        u.add(body,options,MATCH,WRAP);u.gap(body,14);
        summary=u.txt("",15,TEAL,true);
        summary.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        u.add(body,summary,MATCH,WRAP);u.gap(body,14);
        settings=u.button("打开通知设置",MINT,INK,this::settings);
        u.add(body,settings,MATCH,50);u.gap(body,14);
        for(String tip:new String[]{"任意一本词书达标后，当天不再提醒。点通知可直接进入学习页。",
                "使用手机本地时间，每天最多一次。省电模式或系统限制可能让通知稍晚送达。",
                "提醒只保存在这台设备上。更换手机后，需要重新开启。"}){
            u.add(body,u.txt(tip,15,SUB,false),MATCH,WRAP);u.gap(body,12);
        }
        s.subpage("reminder","学习提醒",body,null,s::profile);
        refresh();
        if(state!=null)pick(state);
    }
    private void pick(Bundle state){
        int minutes=Reminders.time(a);
        picker=new TimePickerDialog(a,(view,h,m)->{
            Reminders.set(a,Reminders.enabled(a),60*h+m);
            refresh();
        },minutes/60,minutes%60,true);
        u.modal=picker;
        if(state!=null)picker.onRestoreInstanceState(state);
        picker.show();
    }
    private void enable(){
        Reminders.channel(a);
        if(Build.VERSION.SDK_INT>=33 && a.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                !=PackageManager.PERMISSION_GRANTED){
            request.launch(Manifest.permission.POST_NOTIFICATIONS);
        }else if(Reminders.allowed(a))Reminders.set(a,true,Reminders.time(a));
        else settings();
    }
    private void settings(){
        Intent intent=new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE,a.getPackageName());
        if(a.getSystemService(android.app.NotificationManager.class).areNotificationsEnabled())
            intent.setAction(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_CHANNEL_ID,Reminders.CHANNEL);
        try{a.startActivity(intent);}
        catch(ActivityNotFoundException e){a.toast("请在系统设置中打开拆词记的通知权限");}
    }
    void refresh(){
        if(!"reminder".equals(s.route))return;
        boolean on=Reminders.enabled(a),allowed=Reminders.allowed(a);
        refreshing=true;
        toggle.setChecked(on);
        refreshing=false;
        time.setText(Reminders.displayTime(a));
        boolean blocked=!allowed && a.getSystemService(android.app.NotificationManager.class)
                .getNotificationChannel(Reminders.CHANNEL)!=null;
        settings.setVisibility(blocked?View.VISIBLE:View.GONE);
        String status=blocked?(on?"提醒已暂停。允许系统通知后将自动恢复。":"系统通知已关闭。请允许通知后再开启提醒。"):
                !on?"提醒已关闭。开启时才会申请通知权限。":
                a.state.learning.achieved?"今天已打卡，明天再提醒。":"每天 "+Reminders.displayTime(a)+" 左右提醒。";
        summary.setText(status);
    }
}
