package com.chaiciji.app;

import android.content.*;
import android.media.*;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.util.LruCache;
import androidx.core.content.ContextCompat;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import static com.chaiciji.app.Rules.*;

/** One foreground card at a time. Only the worker loads the model, synthesizes and fills tracks. */
final class SpeechPlayer {
    enum Status { PREPARING, PLAYING, IDLE, FAILED }
    private static final String TAG="ChaicijiSpeech";
    private static final AudioAttributes ATTRS=new AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build();
    private final Context app;
    private final AudioManager audio;
    private final Handler main=new Handler(Looper.getMainLooper());
    private final ExecutorService worker=Executors.newSingleThreadExecutor(task->new Thread(task,"Chaiciji speech"));
    // No PCM is written to storage. Keys include the permanent sense, reading, accent and speed.
    private final LruCache<String,short[]> recent=new LruCache<String,short[]>(2*1024*1024){
        @Override protected int sizeOf(String key,short[] pcm){return pcm.length*2;}
    };
    private volatile Kokoro model;
    private volatile Job current;
    private boolean active,closed;
    private int generation;
    private final Runnable unload=()->worker.execute(this::releaseModel);

    SpeechPlayer(Context context){
        app=context.getApplicationContext();
        audio=app.getSystemService(AudioManager.class);
    }
    void resume(){if(!closed)active=true;}
    int session(){return active?generation:-1;}
    boolean current(int token){return active && token==generation;}
    void pause(){
        if(closed)return;
        active=false;
        stop();
        main.removeCallbacks(unload);
        main.postDelayed(unload,5000);
    }
    void close(){
        if(closed)return;
        pause();
        closed=true;
        main.removeCallbacks(unload);
        worker.execute(()->{releaseModel();recent.evictAll();});
        worker.shutdown();
    }
    private void releaseModel(){
        Kokoro old=model;
        model=null;
        if(old!=null)try{old.close();}catch(Exception e){Log.w(TAG,"Cannot close model",e);}
    }
    private Kokoro engine() throws Exception {
        if(model==null)model=new Kokoro(app.getAssets());
        return model;
    }
    private void idle(){
        main.removeCallbacks(unload);
        if(active)main.postDelayed(unload,60000);
    }
    void play(Card card,Reading reading,boolean us,float speed,Consumer<Status> listener){
        String key=card.id+"/"+reading.index+"/"+us+"/"+speed;
        if(card.id<0)key+="/"+java.util.Arrays.toString(us?reading.usTokens:reading.ukTokens);
        play(key,reading,us,speed,null,SpeechAudio.RATE,listener);
    }
    void scene(Scenes.Line line,boolean us,float speed,Consumer<Status> listener){
        play("scene/"+line.id()+"/"+us+"/"+speed,line.reading(),us,speed,null,SpeechAudio.RATE,listener);
    }
    void replay(short[] recording,int rate,Consumer<Status> listener){
        if(recording==null || recording.length<2)throw new IllegalArgumentException();
        play(null,null,false,1,recording,rate,listener);
    }
    private void play(String key,Reading reading,boolean us,float speed,short[] recording,int rate,Consumer<Status> listener){
        if(!active)return;
        stop();
        main.removeCallbacks(unload);
        Job job=new Job(listener);
        current=job;
        listener.accept(Status.PREPARING);
        // Watch the route during cold model initialization as well as playback. Keep the
        // focus request until PCM is ready so the user can still hear any other media.
        try{
            ContextCompat.registerReceiver(app,job.noisy,new IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY),
                    ContextCompat.RECEIVER_NOT_EXPORTED);
            job.registered=true;
        }catch(RuntimeException e){
            Log.w(TAG,"Cannot monitor audio route",e);
            job.finish(Status.FAILED);
            return;
        }
        worker.execute(()->{
            if(current!=job)return;
            AudioTrack track=null;
            try{
                short[] pcm=recording;
                // Private microphone samples never enter the pronunciation cache.
                if(recording==null){
                    pcm=recent.get(key);
                    if(pcm==null){
                        pcm=engine().synthesize(reading,us,speed,()->current!=job);
                        if(pcm==null || current!=job)return;
                        recent.put(key,pcm);
                    }
                }
                if(current!=job)return;
                track=new AudioTrack.Builder().setAudioAttributes(ATTRS)
                        .setAudioFormat(new AudioFormat.Builder().setSampleRate(rate)
                                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                                .setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
                        .setTransferMode(AudioTrack.MODE_STATIC).setBufferSizeInBytes(pcm.length*2).build();
                if(track.write(pcm,0,pcm.length)!=pcm.length)throw new IllegalStateException("Incomplete audio buffer");
                AudioTrack ready=track;
                int frames=pcm.length;
                main.post(()->job.start(ready,frames,rate));
            }catch(Exception | LinkageError | OutOfMemoryError e){
                if(track!=null)track.release();
                if(current!=job)return;
                Log.w(TAG,"Cannot render pronunciation",e);
                releaseModel();
                main.post(()->job.finish(Status.FAILED));
            }
        });
    }
    void stop(){
        generation++;
        Job job=current;
        if(job!=null){
            job.finish(Status.IDLE);
            Kokoro engine=model;
            if(engine!=null)engine.cancel();
        }
    }

    private final class Job {
        final Consumer<Status> listener;
        AudioTrack track;
        AudioFocusRequest focus;
        boolean registered;
        final Runnable done=()->finish(Status.IDLE);
        final BroadcastReceiver noisy=new BroadcastReceiver(){
            @Override public void onReceive(Context context,Intent intent){
                if(current==Job.this)stop();
            }
        };
        Job(Consumer<Status> listener){this.listener=listener;}
        void start(AudioTrack ready,int frames,int rate){
            if(current!=this){ready.release();return;}
            track=ready;
            try{
                focus=new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                        .setAudioAttributes(ATTRS).setWillPauseWhenDucked(true)
                        .setOnAudioFocusChangeListener(change->{if(change<0)done.run();},main).build();
                if(audio.requestAudioFocus(focus)!=AudioManager.AUDIOFOCUS_REQUEST_GRANTED){
                    finish(Status.FAILED);return;
                }
                track.setPlaybackPositionUpdateListener(new AudioTrack.OnPlaybackPositionUpdateListener(){
                    @Override public void onMarkerReached(AudioTrack t){done.run();}
                    @Override public void onPeriodicNotification(AudioTrack t){}
                },main);
                track.setNotificationMarkerPosition(frames-1);
                track.play();
                // Some vendor drivers never report the final marker on a static buffer.
                main.postDelayed(done,frames*1000L/rate+300);
                listener.accept(Status.PLAYING);
            }catch(RuntimeException e){
                Log.w(TAG,"Audio output unavailable",e);
                finish(Status.FAILED);
            }
        }
        void finish(Status status){
            if(current!=this)return;
            current=null;
            main.removeCallbacks(done);
            if(registered)app.unregisterReceiver(noisy);
            if(track!=null){
                try{track.pause();}
                catch(IllegalStateException ignored){/* Device or route already gone. */}
                track.release();
            }
            if(focus!=null)audio.abandonAudioFocusRequest(focus);
            idle();
            listener.accept(status);
        }
    }
}
