package com.chaiciji.app;

import android.Manifest;
import android.app.Dialog;
import android.content.*;
import android.content.pm.PackageManager;
import android.media.*;
import android.os.*;
import android.view.View;
import android.widget.*;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.core.content.ContextCompat;
import java.util.Arrays;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import static com.chaiciji.app.Ui.*;
import static com.chaiciji.app.Rules.*;
import static com.chaiciji.app.SpeechPlayer.Status;
import static com.chaiciji.app.PronunciationCoach.*;

/** One foreground-only recording. Only the selected American word reading is graded. */
final class ReadAlong {
    private static final ExecutorService microphone=Executors.newSingleThreadExecutor(
            task->new Thread(task,"Chaiciji microphone"));
    private final MainActivity a;
    private final Ui u;
    private final Handler main=new Handler(Looper.getMainLooper());
    private final ActivityResultLauncher<String> permission;
    private final AudioManager audio;
    private Session session,pending;
    ReadAlong(MainActivity activity){
        a=activity;u=a.u;audio=a.getSystemService(AudioManager.class);
        permission=a.registerForActivityResult(new ActivityResultContracts.RequestPermission(),granted->{
            Session owner=pending;pending=null;
            if(owner==null || owner!=session)return;
            Motion.text(u,owner.status,granted?"已允许麦克风。点「开始录音」后跟读。":"未允许麦克风，仍可听示范。可在系统设置中开启录音权限。");
            owner.controls();
        });
    }
    void open(Card c,boolean example){
        if(a.busy || u.speech.session()<0 || (example?c.bilingual==null:c.primaryReading()==null))return;
        close();u.speech.stop();
        session=new Session(c,example);session.show();
    }
    void pause(){
        // A system permission prompt can pause the Activity. It is never opened while recording.
        if(pending!=null && session==pending){session.discard(true);return;}
        close();
    }
    void close(){
        Session old=session;
        if(old==null)return;
        session=pending=null;
        old.discard(true);
        if(old.dialog!=null && old.dialog.isShowing())old.dialog.dismiss();
    }
    private final class Session {
        final Card card;
        final boolean example;
        final int seconds;
        final PronunciationAssessment assessment=new PronunciationAssessment(a);
        Reading reading;
        boolean us,heard,playing,replaying,registered;
        TextView status,demo,record,replay,guide;
        LinearLayout feedback;
        String summary;
        ProgressTrack elapsed;
        Dialog dialog;
        Capture capture;
        short[] recording;
        AudioFocusRequest focus;
        final BroadcastReceiver noisy=new BroadcastReceiver(){
            @Override public void onReceive(Context context,Intent intent){
                if(session==Session.this)close();
            }
        };
        Session(Card card,boolean example){
            this.card=card;this.example=example;seconds=example?EXAMPLE_SECONDS:WORD_SECONDS;
            reading=example?card.bilingual.audio:card.primaryReading();
            us=a.prefs.getBoolean(PronunciationPanel.US,true);
        }
        void show(){
            LinearLayout body=u.col();
            u.add(body,u.txt(example?card.example:card.word,example?19:26,INK,true),MATCH,WRAP);u.gap(body,12);
            if(!example && card.readings.size()>1){
                String[] names=new String[card.readings.size()];
                for(int i=0;i<names.length;i++)names[i]="读法 "+(i+1);
                u.add(body,u.segment(names,card.readings.indexOf(reading),i->{
                    reading=card.readings.get(i);
                    changed();
                }),MATCH,48);u.gap(body,8);
            }
            u.add(body,u.segment(new String[]{"英式","美式"},us?1:0,i->{
                us=i==1;changed();
            }),MATCH,48);u.gap(body,10);
            guide=u.txt(description(),15,INK,false);
            u.add(body,guide,MATCH,WRAP);u.gap(body,10);
            demo=u.button("播放示范",AQUA,TEAL,()->play(false));u.add(body,demo,MATCH,49);
            status=u.txt("先听示范，再跟读录音。",15,TEAL,true);
            status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
            u.pad(status,1,12);u.add(body,status,MATCH,WRAP);
            elapsed=u.add(body,u.track(0,seconds,TEAL,LINE),MATCH,4);u.gap(body,10);
            LinearLayout row=u.row();
            record=u.button("开始录音",MINT,INK,this::toggle);
            replay=u.button("回放录音",AQUA,TEAL,()->play(true));
            u.add(row,record,0,50,1);u.gap(row,8);u.add(row,replay,0,50,1);u.add(body,row,MATCH,WRAP);
            feedback=u.add(body,u.col(),MATCH,WRAP);
            u.gap(body,14);
            u.add(body,u.txt("最长 "+seconds+" 秒。录音仅保留在本机内存中，重录、切换读音、关闭或切到后台即清除。",14,SUB,false),MATCH,WRAP);
            u.gap(body,16);
            u.add(body,u.button("结束练习",INK,WHITE,()->close()),MATCH,48);
            controls();
            dialog=new Popups(u,example?"例句跟读":"单词跟读").content(body,()->{if(session==this)close();});
        }
        String description(){
            if(example)return "例句可回放对照，不参与评分。";
            String label=card.readings.size()>1?reading.label+"  ":"";
            return label+PronunciationPanel.transcription(reading,us)+"\n"+
                    (us?"美式单词可离线评分，点按音素可回听。":"英式发音可回放对照，切到美式可评分。");
        }
        void changed(){
            discard(true);heard=false;
            Motion.text(u,guide,description());
            Motion.text(u,status,"点「播放示范」听选定读音。");controls();
        }
        private void enable(TextView button,boolean active){
            Motion.enabled(u,button,active,.54f);
        }
        void controls(){
            boolean mic=capture!=null;
            enable(record,heard && !playing && !replaying && pending==null);
            enable(replay,recording!=null && !mic && !playing);
            enable(demo,!mic && !replaying);
            Motion.text(u,record,mic?"停止录音":recording==null?"开始录音":"重新录音");
            Motion.text(u,replay,replaying?"停止回放":"回放录音");
            Motion.text(u,demo,playing?"停止示范":"播放示范");
        }
        void play(boolean own){
            if(session!=this || capture!=null || u.speech.session()<0)return;
            if(playing || replaying){u.speech.stop();return;}
            if(own){
                if(recording!=null)u.speech.replay(recording,RATE,st->sound(true,st));
            }else u.speech.play(card,reading,us,PronunciationPanel.speed(u),st->sound(false,st));
        }
        void listen(Phone phone){
            if(session!=this || capture!=null || recording==null || u.speech.session()<0)return;
            u.speech.stop();
            short[] part=phone.clip(recording);
            if(part==null)return;
            u.speech.replay(part,RATE,st->{
                if(st==Status.IDLE || st==Status.FAILED)Arrays.fill(part,(short)0);
                sound(true,st);
            });
        }
        void sound(boolean own,Status st){
            if(session!=this)return;
            boolean running=st==Status.PREPARING || st==Status.PLAYING;
            playing=!own && running;replaying=own && running;
            if(!own && st==Status.PLAYING)heard=true;
            Motion.text(u,status,st==Status.FAILED?"播放失败，请重试":st==Status.PREPARING?"正在准备声音…":
                    st==Status.PLAYING?(own?"正在回放你的录音":"正在播放示范"):
                    summary!=null?summary:heard?"准备好后，点「开始录音」。":"请先听示范。");
            controls();
        }
        void toggle(){
            if(session!=this || !heard || playing || replaying || pending!=null || u.speech.session()<0)return;
            if(capture!=null){
                capture.stop=true;enable(record,false);Motion.text(u,status,"正在结束录音…");return;
            }
            discard(false);
            if(a.checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){
                pending=this;controls();
                try{permission.launch(Manifest.permission.RECORD_AUDIO);}
                catch(RuntimeException e){pending=null;Motion.text(u,status,"无法请求麦克风权限，仍可听示范。");controls();}
                return;
            }
            try{
                ContextCompat.registerReceiver(a,noisy,new IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY),ContextCompat.RECEIVER_NOT_EXPORTED);
                registered=true;
                focus=new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                    .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                    .setOnAudioFocusChangeListener(change->{if(change<0 && session==this && capture!=null)close();},main).build();
                if(audio.requestAudioFocus(focus)!=AudioManager.AUDIOFOCUS_REQUEST_GRANTED)throw new IllegalStateException();
                capture=new Capture(this);
                Motion.text(u,status,"正在打开麦克风…");controls();
                microphone.execute(capture);
            }catch(RuntimeException e){
                discard(true);Motion.text(u,status,"麦克风暂不可用，仍可听示范。");controls();
            }
        }
        void releaseFocus(){
            if(registered){a.unregisterReceiver(noisy);registered=false;}
            if(focus!=null){audio.abandonAudioFocusRequest(focus);focus=null;}
        }
        void finish(Capture job,short[] pcm){
            if(session!=this || job!=capture){
                if(pcm!=null)Arrays.fill(pcm,(short)0);
                return;
            }
            releaseFocus();capture=null;recording=pcm;controls();
            elapsed.update(pcm==null?0:pcm.length,seconds*RATE);
            if(pcm==null){Motion.text(u,status,"录音未完成，请检查麦克风权限或稍后重试。");return;}
            if(!example && us){score();return;}
            boolean silent=true;
            for(short sample:pcm)if(Math.abs((int)sample)>32){silent=false;break;}
            summary=silent?Quality.QUIET.message:"录音完成，可回放对比或重新录音。";
            Motion.text(u,status,summary);
        }
        void score(){
            if(session!=this || example || !us || recording==null)return;
            feedback.removeAllViews();
            summary="正在本机分析发音…";
            if(!playing && !replaying)Motion.text(u,status,summary);
            assessment.assess(card.word,reading.usIpa,recording,report->{
                if(session!=this || recording==null)return;
                if(report.quality()==Quality.CLEAR){
                    summary="评分完成，可回听或重新录音。";
                    PronunciationPanel.feedback(u,feedback,report,this::listen);
                }else{
                    summary=report.quality().message;
                    if(report.quality()==Quality.UNAVAILABLE){
                        u.gap(feedback,8);u.add(feedback,u.button("重试评分",WASH,INK,this::score),MATCH,48);
                    }
                }
                if(!playing && !replaying)Motion.text(u,status,summary);
            });
        }
        void discard(boolean release){
            if(release)assessment.release();else assessment.cancel();
            u.speech.stop();
            summary=null;
            if(feedback!=null)feedback.removeAllViews();
            if(elapsed!=null)elapsed.update(0,seconds);
            if(capture!=null){capture.cancel=true;capture.stop=true;capture=null;}
            releaseFocus();
            if(recording!=null){Arrays.fill(recording,(short)0);recording=null;}
        }
    }

    /** Nonblocking reads let a route change or background event cancel even a silent input. */
    private final class Capture implements Runnable {
        final Session owner;
        volatile boolean stop,cancel;
        Capture(Session owner){this.owner=owner;}
        @Override public void run(){
            short[] samples=new short[owner.seconds*RATE];
            int used=0;
            AudioRecord source=null;
            boolean success=false;
            try{
                if(!cancel && a.checkSelfPermission(Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED){
                    int min=AudioRecord.getMinBufferSize(RATE,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT);
                    if(min<=0)throw new IllegalStateException();
                    source=new AudioRecord(MediaRecorder.AudioSource.MIC,RATE,AudioFormat.CHANNEL_IN_MONO,
                            AudioFormat.ENCODING_PCM_16BIT,Math.max(min*2,8192));
                    if(!stop && source.getState()==AudioRecord.STATE_INITIALIZED){
                        source.startRecording();
                        if(source.getRecordingState()!=AudioRecord.RECORDSTATE_RECORDING)throw new IllegalStateException();
                        long start=SystemClock.elapsedRealtime();int previous=-1;
                        while(!stop && used<samples.length){
                            int elapsed=(int)((SystemClock.elapsedRealtime()-start)/1000);
                            if(elapsed>=owner.seconds)break;
                            if(elapsed!=previous){
                                previous=elapsed;
                                main.post(()->{
                                    if(owner.capture==this && !stop){
                                        owner.status.setText(a.getString(R.string.record_time,elapsed,owner.seconds));
                                        owner.elapsed.recording(start,owner.seconds,elapsed);
                                    }
                                });
                            }
                            int count=source.read(samples,used,Math.min(2048,samples.length-used),AudioRecord.READ_NON_BLOCKING);
                            if(count<0)throw new IllegalStateException();
                            used+=count;
                            if(count==0)SystemClock.sleep(16);
                        }
                        success=!cancel && used>1;
                    }
                }
            }catch(RuntimeException ignored){success=false;}
            finally{
                if(source!=null){
                    try{source.stop();}catch(IllegalStateException ignored){/* Never started or device disconnected. */}
                    source.release();
                }
                short[] result=success && !cancel?Arrays.copyOf(samples,used):null;
                Arrays.fill(samples,(short)0);
                main.post(()->owner.finish(this,result));
            }
        }
    }
}
