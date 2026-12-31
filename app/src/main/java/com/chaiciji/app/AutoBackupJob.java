package com.chaiciji.app;

import android.app.job.*;
import java.util.concurrent.atomic.AtomicBoolean;

/** Persisted by JobScheduler across reboots. The system may defer a run for battery or quota. */
public final class AutoBackupJob extends JobService {
    private AtomicBoolean stopped;
    @Override public boolean onStartJob(JobParameters params){
        AtomicBoolean token=new AtomicBoolean();
        stopped=token;
        AutoBackup.run((Store)getApplication(),token::get,message->{
            if(!token.get() && stopped==token){
                stopped=null;
                jobFinished(params,false);
            }
        });
        return true;
    }
    @Override public boolean onStopJob(JobParameters params){
        if(stopped!=null)stopped.set(true);
        stopped=null;
        return true;
    }
}
