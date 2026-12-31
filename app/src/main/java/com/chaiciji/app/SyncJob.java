package com.chaiciji.app;

import android.app.job.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;

/** No direct network access. Only the chosen document provider is contacted. */
public final class SyncJob extends JobService {
    private static final class Token extends AtomicBoolean implements BooleanSupplier {
        @Override public boolean getAsBoolean(){return get();}
    }
    private Token running;
    @Override public boolean onStartJob(JobParameters params){
        Token token=new Token();
        running=token;
        FolderSync.scheduled((Store)getApplication(),token,retry->{
            if(!token.get() && running==token){
                running=null;
                jobFinished(params,retry);
            }
        });
        return true;
    }
    @Override public boolean onStopJob(JobParameters params){
        Token token=running;
        if(token!=null){
            token.set(true);
            FolderSync.stopped(token);
        }
        running=null;
        return true;
    }
}
