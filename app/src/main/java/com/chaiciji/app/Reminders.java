package com.chaiciji.app;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.os.Build;
import android.util.Log;
import java.time.ZoneId;
import java.util.Locale;

/** One inexact local alarm. Settings stay on this device and never enter a learning backup. */
final class Reminders {
    static final String OPEN="com.chaiciji.app.OPEN_STUDY", ALARM="com.chaiciji.app.REMIND";
    static final String CHANNEL="daily_study", LAST="deliveredDay";
    private static final String AT="triggerAt", ENABLED="enabled", TIME="minutes";
    private static final int ID=1401;
    private Reminders(){}

    static SharedPreferences prefs(Context c){return c.getSharedPreferences("reminders",Context.MODE_PRIVATE);}
    static boolean enabled(Context c){return prefs(c).getBoolean(ENABLED,false);}
    static int time(Context c){return prefs(c).getInt(TIME,20*60);}
    static String displayTime(Context c){
        int minutes=time(c);
        return String.format(Locale.ROOT,"%02d:%02d",minutes/60,minutes%60);
    }
    static String status(Context c){
        return !enabled(c)?"已关闭":!allowed(c)?"通知受限":"每天 "+displayTime(c);
    }
    static void channel(Context c){
        NotificationChannel channel=new NotificationChannel(CHANNEL,"学习提醒",NotificationManager.IMPORTANCE_DEFAULT);
        channel.setDescription("当天还没有打卡时，提醒你学习或复习。");
        channel.setShowBadge(false);
        c.getSystemService(NotificationManager.class).createNotificationChannel(channel);
    }
    static boolean allowed(Context c){
        if(Build.VERSION.SDK_INT>=33 && c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                !=PackageManager.PERMISSION_GRANTED)return false;
        NotificationManager manager=c.getSystemService(NotificationManager.class);
        NotificationChannel channel=manager.getNotificationChannel(CHANNEL);
        return manager.areNotificationsEnabled() && (channel==null || channel.getImportance()!=NotificationManager.IMPORTANCE_NONE);
    }
    static synchronized void set(Context c,boolean active,int minutes){
        if(minutes<0 || minutes>=1440)throw new IllegalArgumentException("时间超出范围");
        prefs(c).edit().putBoolean(ENABLED,active).putInt(TIME,minutes).apply();
        schedule(c);
    }
    private static PendingIntent alarm(Context c,long at,int flags){
        Intent intent=new Intent(c,ReminderReceiver.class).setAction(ALARM).putExtra(AT,at);
        return PendingIntent.getBroadcast(c,ID,intent,flags|PendingIntent.FLAG_IMMUTABLE);
    }
    static boolean scheduled(Context c){return alarm(c,0,PendingIntent.FLAG_NO_CREATE)!=null;}
    static synchronized void schedule(Context c){
        AlarmManager alarms=c.getSystemService(AlarmManager.class);
        if(!enabled(c) || !allowed(c)){
            PendingIntent old=alarm(c,0,PendingIntent.FLAG_NO_CREATE);
            if(old!=null){alarms.cancel(old);old.cancel();}
            prefs(c).edit().remove(AT).apply();
            dismiss(c);
            return;
        }
        long at=ReminderTime.next(System.currentTimeMillis(),ZoneId.systemDefault(),time(c));
        PendingIntent intent=alarm(c,at,PendingIntent.FLAG_UPDATE_CURRENT);
        try{
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,at,intent);
            prefs(c).edit().putLong(AT,at).apply();
        }catch(SecurityException | IllegalStateException e){
            intent.cancel();
            prefs(c).edit().remove(AT).putBoolean(ENABLED,false).apply();
            Log.w("Chaiciji","Cannot schedule reminder",e);
        }
    }
    /** Drop cancelled, replaced or stale intents before accessing the learning file. */
    static synchronized long receive(Context c,Intent intent){
        long at=intent.getLongExtra(AT,-1);
        if(at<=0 || at!=prefs(c).getLong(AT,0) || at>System.currentTimeMillis())return -1;
        schedule(c);
        return at;
    }
    static void dismiss(Context c){c.getSystemService(NotificationManager.class).cancel(ID);}
    static synchronized boolean deliver(Context c,boolean checked,long intended){
        long today=Learning.day(System.currentTimeMillis());
        if(!ReminderTime.due(enabled(c),allowed(c),checked,intended,today,prefs(c).getLong(LAST,-1)))return false;
        Intent open=new Intent(c,MainActivity.class).setAction(OPEN)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent tap=PendingIntent.getActivity(c,ID,open,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
        Notification notification=new Notification.Builder(c,CHANNEL)
                .setContentTitle("今天的单词还在等你")
                .setContentText("打开拆词记，继续学习或复习。")
                .setCategory(Notification.CATEGORY_REMINDER)
                .setSmallIcon(R.drawable.ic_reminder).setColor(0xff08735f)
                .setContentIntent(tap).setOnlyAlertOnce(true).setAutoCancel(true)
                .setTimeoutAfter(Math.max(1,Learning.tomorrow(System.currentTimeMillis())-System.currentTimeMillis())).build();
        try{
            c.getSystemService(NotificationManager.class).notify(ID,notification);
            prefs(c).edit().putLong(LAST,today).apply();
            return true;
        }catch(SecurityException denied){
            return false;
        }
    }
}
