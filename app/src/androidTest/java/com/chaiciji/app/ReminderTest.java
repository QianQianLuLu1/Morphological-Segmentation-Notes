package com.chaiciji.app;

import android.app.NotificationManager;
import android.content.*;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.core.app.ActivityScenario;
import org.junit.*;
import static org.junit.Assert.*;
import static com.chaiciji.app.InteractionTest.*;

public class ReminderTest {
    @org.junit.Rule public final TestHome home=new TestHome(0);
    private final Context context=InstrumentationRegistry.getInstrumentation().getTargetContext();
    @Test public void notificationDestinationShowsStudyAndSettingsSurviveRotation(){
        Intent intent=new Intent(context,MainActivity.class).setAction(Reminders.OPEN).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try(ActivityScenario<MainActivity> scene=ActivityScenario.launch(intent)){
            await(scene,"我的词书");
            scene.onActivity(a->control(a,"我的").performClick());
            await(scene,"学习提醒");scene.onActivity(a->control(a,"学习提醒").performClick());
            await(scene,"提醒时间");scene.recreate();await(scene,"提醒时间");
        }
    }
    @Test public void disabledRemindersStayOffAfterBootAndNeverRequireExactAlarms(){
        int minutes=Reminders.time(context);
        boolean enabled=Reminders.enabled(context);
        try{
            Reminders.set(context,false,11*60+45);
            assertFalse(Reminders.enabled(context));assertEquals(705,Reminders.time(context));
            new ReminderReceiver().onReceive(context,new Intent(Intent.ACTION_BOOT_COMPLETED));
            assertFalse(Reminders.scheduled(context));
            assertEquals(0,context.getSystemService(NotificationManager.class).getActiveNotifications().length);
        }finally{Reminders.set(context,enabled,minutes);}
    }
    @Test public void localDeliveryIsOncePerDayAndCanBeCancelled(){
        Reminders.channel(context);
        Assume.assumeTrue(Reminders.allowed(context));
        SharedPreferences prefs=Reminders.prefs(context);
        boolean enabled=Reminders.enabled(context);
        int time=Reminders.time(context);
        long last=prefs.getLong(Reminders.LAST,-1);
        long today=Learning.day(System.currentTimeMillis());
        try{
            prefs.edit().remove(Reminders.LAST).commit();
            Reminders.set(context,true,1200);
            assertTrue(Reminders.scheduled(context));
            assertFalse(Reminders.deliver(context,true,today));
            assertFalse(Reminders.deliver(context,false,today-1));
            assertTrue(Reminders.deliver(context,false,today));
            assertFalse(Reminders.deliver(context,false,today));
            assertEquals(today,prefs.getLong(Reminders.LAST,-1));
            new ReminderReceiver().onReceive(context,new Intent(Intent.ACTION_TIMEZONE_CHANGED));
            assertTrue(Reminders.scheduled(context));
            Reminders.set(context,false,time);
            assertFalse(Reminders.scheduled(context));
            assertFalse(Reminders.deliver(context,false,today));
        }finally{
            prefs.edit().putLong(Reminders.LAST,last).commit();
            Reminders.set(context,enabled,time);
        }
    }
}
