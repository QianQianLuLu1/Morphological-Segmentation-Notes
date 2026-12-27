package com.chaiciji.app;

import android.content.*;

/** System broadcasts reschedule only. The private alarm is the sole delivery path. */
public final class ReminderReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context context,Intent intent){
        Context app=context.getApplicationContext();
        if(!Reminders.enabled(app))return;
        if(Reminders.ALARM.equals(intent.getAction())){
            long at=Reminders.receive(app,intent);
            if(at<=0 || Learning.day(at)!=Learning.day(System.currentTimeMillis()))return;
            PendingResult work=goAsync();
            ((Store)app).remind(Learning.day(at),work::finish);
        }else Reminders.schedule(app);
    }
}
