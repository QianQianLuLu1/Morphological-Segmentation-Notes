package com.chaiciji.app;

import android.app.NotificationManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.media.AudioManager;
import android.os.*;
import android.provider.Settings;
import android.view.View;
import androidx.core.view.HapticFeedbackConstantsCompat;
import androidx.core.view.OneShotPreDrawListener;
import androidx.core.view.ViewCompat;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import static com.chaiciji.app.HapticPolicy.*;

/** One dispatcher per foreground activity, shared by the page and its dialogs. */
final class Haptics {
    private static final long RECHECK_MS=40;
    // A cold dialog can spend about 200 ms waiting for its first buffer.
    private static final int FIRST_FRAME_CHECKS=6;
    interface Device {
        boolean available();
        boolean adjustable();
        boolean allowed();
        void feedback(View view,Cue cue);
        void reveal(int tier);
        void cancel();
    }

    private final HapticPolicy policy=new HapticPolicy();
    private final View root;
    private final SharedPreferences prefs;
    private final Device device;
    // A traversal barrier must not hold the response behind the next frame.
    private final Handler main=Handler.createAsync(Looper.getMainLooper());
    private final ScheduledThreadPoolExecutor worker=new ScheduledThreadPoolExecutor(1,
            task->new Thread(task,"Chaiciji haptics"));
    private boolean active;
    private volatile int generation;
    private final SharedPreferences.OnSharedPreferenceChangeListener preference=(p,key)->{
        if(active && "vibrate".equals(key) && !p.getBoolean(key,true))stop();
    };

    Haptics(View root,SharedPreferences prefs,Device device){
        this.root=root;this.prefs=prefs;this.device=device;
        worker.setExecuteExistingDelayedTasksAfterShutdownPolicy(false);
    }
    void resume(){
        active=true;
        prefs.registerOnSharedPreferenceChangeListener(preference);
        // Warm up the enabled device off the UI thread. Turning feedback on
        // later performs the same lazy preparation as the first gesture.
        if(enabled())worker.execute(this::permitted);
    }
    void pause(){
        if(!active)return;
        active=false;
        prefs.unregisterOnSharedPreferenceChangeListener(preference);
        stop();
    }
    void close(){
        pause();
        worker.shutdown();
    }
    private void stop(){
        generation++;
        policy.clear();
        main.removeCallbacksAndMessages(null);
        worker.execute(this::cancelWave);
    }
    private void cancelWave(){
        try{device.cancel();}catch(RuntimeException ignored){/* Device service unavailable. */}
    }
    int session(){return enabled()?generation:-1;}
    boolean current(int session){return session==generation && enabled();}
    void fire(Cue cue){fire(root,cue);}
    boolean fire(View target,Cue cue){return request(target,cue,0);}
    void resetReveals(){policy.resetReveals();}
    void reveal(int book,long pack,int slot,int tier){
        if(tier>=0 && tier<4 && policy.firstReveal(book,pack,slot))request(root,Cue.REVEAL,tier);
    }
    private boolean enabled(){
        return active && prefs.getBoolean("vibrate",true);
    }
    private boolean permitted(){
        try{return device.available() && device.allowed();}
        catch(RuntimeException ignored){return false;}
    }
    // Prepare only for this window or page while its first frame is drawn.
    // Stop at commit or at the read limit, even if the window disappears.
    void onFirstFrame(View target,Cue cue,BooleanSupplier showing){
        int session=session();
        if(cue==null || session<0)return;
        OneShotPreDrawListener.add(target,()->{
            if(!current(session))return;
            class Check implements Runnable {
                volatile boolean done;
                volatile long allowedAt=-1;
                int remaining=FIRST_FRAME_CHECKS;
                @Override public void run(){
                    if(done || session!=generation)return;
                    long start=SystemClock.uptimeMillis();
                    allowedAt=permitted()?start:-1;
                    if(!done && session==generation && allowedAt>=0 && --remaining>0)
                        worker.schedule(this,RECHECK_MS,TimeUnit.MILLISECONDS);
                }
            }
            Check check=new Check();
            worker.execute(check);
            Runnable shown=()->{
                check.done=true;
                if(current(session) && showing.getAsBoolean())request(target,cue,0,check.allowedAt);
            };
            if(target.isHardwareAccelerated())target.getViewTreeObserver().registerFrameCommitCallback(shown);
            else target.post(shown);
        });
    }
    private static boolean visible(View target){
        return target.isAttachedToWindow() && target.isShown() && target.isHapticFeedbackEnabled();
    }
    // A superseded or paused request loses its identity while system settings
    // are being read. Only the UI thread inspects a View.
    private boolean request(View target,Cue cue,int tier){return request(target,cue,tier,-1);}
    private boolean request(View target,Cue cue,int tier,long checkedAt){
        if(target==null || !enabled() || (cue==Cue.REVEAL && !visible(target)))return false;
        long now=SystemClock.uptimeMillis();
        Request request=policy.offer(cue,tier,now);
        if(request==null)return false;
        // Only a fresh check for this exact presentation can take the fast path.
        if(checkedAt>=0 && now-checkedAt<=MAX_LATENESS && request.readyAt==now && cue!=Cue.REVEAL){
            dispatch(target,request);
            return true;
        }
        int session=generation;
        worker.schedule(()->{
            if(!policy.current(request))return;
            if(!permitted()){
                policy.discard(request);
                return;
            }
            if(cue==Cue.REVEAL)playWave(request,session);
            else main.post(()->dispatch(target,request));
        },request.readyAt-now,TimeUnit.MILLISECONDS);
        return true;
    }
    private void dispatch(View target,Request request){
        if(!policy.current(request))return;
        if(!enabled() || !visible(target)){
            policy.discard(request);return;
        }
        if(!policy.start(request,SystemClock.uptimeMillis(),false))return;
        try{device.feedback(target,request.cue);}catch(RuntimeException ignored){/* No forced fallback. */}
    }
    // The animation callback already checked visibility. Submit directly after
    // the system check so drawing that same frame cannot delay the waveform.
    private void playWave(Request request,int session){
        if(session!=generation)return;
        try{
            boolean adjustable=device.adjustable();
            long now=SystemClock.uptimeMillis();
            if(!policy.start(request,now,adjustable) || session!=generation)return;
            device.reveal(request.tier);
            watch(session,now+rhythm(request.tier,adjustable).duration);
        }catch(RuntimeException ignored){policy.discard(request);cancelWave();}
    }
    // Android 10+ restricts the interruption-filter broadcast. Recheck only
    // during a live multi-pulse effect, with no policy-access permission.
    private void watch(int session,long until){
        if(session!=generation || SystemClock.uptimeMillis()+RECHECK_MS>=until)return;
        worker.schedule(()->{
            if(session!=generation || SystemClock.uptimeMillis()>=until)return;
            if(!permitted())cancelWave();
            else watch(session,until);
        },RECHECK_MS,TimeUnit.MILLISECONDS);
    }

    static boolean systemAllows(int touch,int ring,int filter){
        return touch==1 && (ring==AudioManager.RINGER_MODE_NORMAL || ring==AudioManager.RINGER_MODE_VIBRATE)
                && filter==NotificationManager.INTERRUPTION_FILTER_ALL;
    }

    static final class AndroidDevice implements Device {
        private final Context context;
        private VibratorManager manager;
        private AudioManager audio;
        private NotificationManager notifications;
        private boolean adjustable;
        private CombinedVibration[] effects;
        private VibrationAttributes touch;
        AndroidDevice(Context context){this.context=context.getApplicationContext();}

        @Override public boolean available(){
            if(effects!=null)return true;
            manager=context.getSystemService(VibratorManager.class);
            audio=context.getSystemService(AudioManager.class);
            notifications=context.getSystemService(NotificationManager.class);
            if(manager==null || audio==null || notifications==null)return false;
            Vibrator motor=manager.getDefaultVibrator();
            if(motor==null || !motor.hasVibrator())return false;
            adjustable=motor.hasAmplitudeControl();
            touch=new VibrationAttributes.Builder().setUsage(VibrationAttributes.USAGE_TOUCH).build();
            effects=prepareEffects(adjustable);
            return true;
        }
        static CombinedVibration[] prepareEffects(boolean adjustable){
            CombinedVibration[] prepared=new CombinedVibration[4];
            for(int i=0;i<prepared.length;i++){
                Rhythm r=rhythm(i,adjustable);
                VibrationEffect effect=adjustable?VibrationEffect.createWaveform(r.times,r.amplitudes,-1)
                        :VibrationEffect.createWaveform(r.times,-1);
                prepared[i]=CombinedVibration.createParallel(effect);
            }
            return prepared;
        }
        @Override public boolean adjustable(){return adjustable;}
        @Override public boolean allowed(){
            // Android 12 needs the explicit boolean. On newer systems USAGE_TOUCH
            // additionally applies per-user touch intensity and device policy.
            int enabled=Settings.System.getInt(context.getContentResolver(),Settings.System.HAPTIC_FEEDBACK_ENABLED,1);
            return systemAllows(enabled,audio.getRingerMode(),notifications.getCurrentInterruptionFilter());
        }
        @Override public void feedback(View view,Cue cue){
            int kind;
            switch(cue){
                case HINT:case TICK:kind=HapticFeedbackConstantsCompat.SEGMENT_FREQUENT_TICK;break;
                case SELECT:kind=HapticFeedbackConstantsCompat.SEGMENT_TICK;break;
                case ON:kind=HapticFeedbackConstantsCompat.TOGGLE_ON;break;
                case OFF:kind=HapticFeedbackConstantsCompat.TOGGLE_OFF;break;
                case HOLD:kind=HapticFeedbackConstantsCompat.LONG_PRESS;break;
                case HANDLE:kind=HapticFeedbackConstantsCompat.TEXT_HANDLE_MOVE;break;
                case CONFIRM:kind=HapticFeedbackConstantsCompat.GESTURE_END;break;
                case SUCCESS:kind=HapticFeedbackConstantsCompat.CONFIRM;break;
                case WARNING:kind=HapticFeedbackConstantsCompat.REJECT;break;
                default:return;
            }
            ViewCompat.performHapticFeedback(view,kind);
        }
        @Override public void reveal(int tier){manager.vibrate(effects[tier],touch);}
        @Override public void cancel(){if(manager!=null)manager.cancel();}
    }
}
