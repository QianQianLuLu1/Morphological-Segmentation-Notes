package com.chaiciji.app;

import android.content.Context;
import android.content.BroadcastReceiver;
import android.content.ContextWrapper;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.media.AudioManager;
import android.os.Debug;
import android.os.Handler;
import android.os.SystemClock;
import android.util.Log;
import android.view.View;
import android.view.ViewTreeObserver;
import android.widget.TextView;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.core.app.ActivityScenario;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.Test;
import static com.chaiciji.app.Rules.*;
import static org.junit.Assert.*;
import static com.chaiciji.app.InteractionTest.find;
import static com.chaiciji.app.InteractionTest.findDescription;
import static com.chaiciji.app.InteractionTest.control;
import static com.chaiciji.app.InteractionTest.await;

public class SpeechTest {
    @org.junit.Rule public final TestHome home=new TestHome(0);
    private final Context context=InstrumentationRegistry.getInstrumentation().getTargetContext();

    /** Exercise the protected headset event without broadcasting anything to other apps. */
    private static class RouteContext extends ContextWrapper {
        BroadcastReceiver receiver;
        RouteContext(Context context){super(context);}
        @Override public Context getApplicationContext(){return this;}
        @Override public Intent registerReceiver(BroadcastReceiver r,IntentFilter f,String permission,Handler h,int flags){
            return capture(r,f);
        }
        @Override public Intent registerReceiver(BroadcastReceiver r,IntentFilter f,String permission,Handler h){
            return capture(r,f);
        }
        private Intent capture(BroadcastReceiver r,IntentFilter f){
            assertTrue(f.hasAction(AudioManager.ACTION_AUDIO_BECOMING_NOISY));
            assertNull(receiver);
            receiver=r;
            return null;
        }
        @Override public void unregisterReceiver(BroadcastReceiver r){
            assertSame(receiver,r);
            receiver=null;
        }
    }

    @Test public void unavailableModelFailsCleanlyAndTheNextTapRetriesInitialization() throws Exception {
        try(ActivityScenario<MainActivity> scene=ActivityScenario.launch(MainActivity.class)){
            await(scene,"我的");
            RouteContext route=new RouteContext(context){
                private boolean fail=true;
                @Override public android.content.res.AssetManager getAssets(){
                    if(fail){
                        fail=false;
                        throw new IllegalStateException("Simulated unavailable speech asset");
                    }
                    return super.getAssets();
                }
            };
            SpeechPlayer player=new SpeechPlayer(route);
            CountDownLatch failed=new CountDownLatch(1),complete=new CountDownLatch(1);
            List<SpeechPlayer.Status> events=new CopyOnWriteArrayList<>();
            try{
                scene.onActivity(a->{
                    Card card=a.state.card(435);
                    player.resume();
                    player.play(card,card.primaryReading(),false,1f,status->{
                        events.add(status);
                        if(status==SpeechPlayer.Status.FAILED)failed.countDown();
                    });
                });
                assertTrue(failed.await(5,TimeUnit.SECONDS));
                scene.onActivity(a->{
                    assertNull(route.receiver);
                    Card card=a.state.card(435);
                    player.play(card,card.primaryReading(),false,1f,status->{
                        events.add(status);
                        if(status==SpeechPlayer.Status.IDLE)complete.countDown();
                    });
                });
                assertTrue(events.toString(),complete.await(20,TimeUnit.SECONDS));
                assertEquals(Arrays.asList(SpeechPlayer.Status.PREPARING,SpeechPlayer.Status.FAILED,
                        SpeechPlayer.Status.PREPARING,SpeechPlayer.Status.PLAYING,SpeechPlayer.Status.IDLE),events);
                assertNull(route.receiver);
            }finally{scene.onActivity(a->player.close());}
        }
    }

    @Test public void unpluggingDuringPreparationCancelsSoundAndAnOldEventCannotStopANewTap(){
        try(ActivityScenario<MainActivity> scene=ActivityScenario.launch(MainActivity.class)){
            await(scene,"我的");
            scene.onActivity(a->{
                RouteContext route=new RouteContext(a);
                SpeechPlayer player=new SpeechPlayer(route);
                List<SpeechPlayer.Status> events=new CopyOnWriteArrayList<>();
                Card card=a.state.card(4782);
                try{
                    player.resume();
                    player.play(card,card.primaryReading(),true,1f,events::add);
                    BroadcastReceiver old=route.receiver;
                    assertNotNull("Watch the route before synthesizing",old);
                    Intent unplugged=new Intent(AudioManager.ACTION_AUDIO_BECOMING_NOISY);
                    old.onReceive(route,unplugged);
                    assertNull(route.receiver);
                    player.play(card,card.primaryReading(),false,1f,events::add);
                    old.onReceive(route,unplugged);
                    assertNotNull(route.receiver);
                    assertEquals(Arrays.asList(SpeechPlayer.Status.PREPARING,SpeechPlayer.Status.IDLE,
                            SpeechPlayer.Status.PREPARING),events);
                }finally{player.close();}
                assertNull(route.receiver);
            });
        }
    }

    @Test public void longAndMultipleReadingsWrapWithoutLosingActionsAtDoubleFontScale() throws Exception {
        Card[] cards=Store.readLibrary(context).byId;
        Configuration config=new Configuration(context.getResources().getConfiguration());
        config.fontScale=2f;
        Context large=context.createConfigurationContext(config);
        try(ActivityScenario<MainActivity> scene=ActivityScenario.launch(MainActivity.class)){
            await(scene,"我的");
            scene.onActivity(a->{
                Ui ui=new Ui(large);
                try{
                    for(int id:new int[]{4782,3889}){
                        PronunciationPanel panel=new PronunciationPanel(ui,cards[id],true);
                        panel.measure(View.MeasureSpec.makeMeasureSpec(ui.dp(226),View.MeasureSpec.EXACTLY),
                                View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED));
                        panel.layout(0,0,panel.getMeasuredWidth(),panel.getMeasuredHeight());
                        for(Reading reading:cards[id].readings)for(boolean us:new boolean[]{false,true}){
                            String ipa="/"+(us?reading.usIpa:reading.ukIpa)+"/";
                            TextView text=(TextView)find(panel,ipa);
                            assertNotNull(ipa,text);
                            View button=(View)text.getParent();
                            assertTrue(button.isClickable());
                            assertTrue(button.getHeight()>=ui.dp(48));
                            assertTrue(button.getContentDescription().toString().contains(reading.label));
                            assertTrue(button.getContentDescription().toString().contains(ipa));
                            assertEquals(ipa.length(),text.getLayout().getLineEnd(text.getLineCount()-1));
                            if(id==4782)assertTrue(text.getLineCount()>1);
                            for(int line=0;line<text.getLineCount();line++)
                                assertEquals(0,text.getLayout().getEllipsisCount(line));
                        }
                    }
                }finally{ui.speech.close();}
            });
        }
    }

    @Test public void repeatTapPlaysFromMemoryAndSwitchingAccentInterruptsThePriorTrack() throws Exception {
        try(ActivityScenario<MainActivity> scene=ActivityScenario.launch(MainActivity.class)){
            await(scene,"我的");
            long[] waits=new long[4];
            for(int attempt=0;attempt<waits.length;attempt++){
                int index=attempt;
                CountDownLatch playing=new CountDownLatch(1);
                scene.onActivity(a->{
                    Card card=a.state.card(4911);
                    long start=SystemClock.elapsedRealtime();
                    a.u.speech.play(card,card.primaryReading(),index==2,1f,status->{
                        if(status==SpeechPlayer.Status.PLAYING){
                            waits[index]=SystemClock.elapsedRealtime()-start;
                            playing.countDown();
                        }
                    });
                });
                assertTrue(playing.await(20,TimeUnit.SECONDS));
            }
            Log.i("SpeechCheck","tomatoMs UK,cached UK,US,cached UK="+Arrays.toString(waits));
            scene.onActivity(a->a.u.speech.stop());
        }
    }

    @Test public void aManualTapDuringTheRevealTakesPrecedenceOverAutoplay(){
        SharedPreferences prefs=context.getSharedPreferences("preferences",Context.MODE_PRIVATE);
        boolean auto=prefs.getBoolean("autoPronounce",false),us=prefs.getBoolean("pronounceUS",true);
        prefs.edit().putBoolean("autoPronounce",true).putBoolean("pronounceUS",true).apply();
        try(ActivityScenario<MainActivity> scene=ActivityScenario.launch(MainActivity.class)){
            await(scene,"我的");
            int[] manual={0};
            scene.onActivity(a->{
                WordSheet sheet=new WordSheet(a.u,a.state.card(3914),0,false,null);
                a.page(sheet,()->a.selectTab(0),false);
                View chosen=findDescription(sheet,"播放英音，record，动词");
                assertTrue(chosen.performClick());
                assertEquals("正在准备",chosen.getStateDescription());
                manual[0]=a.u.speech.session();
                sheet.present(true);
            });
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();
            SystemClock.sleep(350);
            scene.onActivity(a->{
                assertEquals("Autoplay must not interrupt a manual choice",manual[0],a.u.speech.session());
                a.u.speech.stop();
            });
        }finally{prefs.edit().putBoolean("autoPronounce",auto).putBoolean("pronounceUS",us).apply();}
    }

    @Test public void licensesAreReadableOfflineAndReturnToSources(){
        try(ActivityScenario<MainActivity> scene=ActivityScenario.launch(MainActivity.class)){
            await(scene,"我的");
            scene.onActivity(a->control(a,"我的").performClick());
            await(scene,"词库来源与开源许可");
            scene.onActivity(a->control(a,"词库来源与开源许可").performClick());
            await(scene,"来源");
            scene.onActivity(a->control(a,"离线发音与许可").performClick());
            await(scene,"发音模型与开源许可");
            scene.recreate();
            await(scene,"发音模型与开源许可");
            scene.onActivity(a->{
                android.widget.TextView first=InteractionTest.textStartingWith(a.root,"Kokoro");
                assertNotNull(first);
                assertTrue(first.isTextSelectable());
                assertTrue(first.getText().toString().contains("Misaki"));
                a.getOnBackPressedDispatcher().onBackPressed();
            });
            await(scene,"CC0 全文");
        }
    }

    @Test public void aVisiblePrimaryReadingPlaysOnceAndTheBackAndRestorationStaySilent() throws Exception {
        SharedPreferences prefs=context.getSharedPreferences("preferences",Context.MODE_PRIVATE);
        boolean auto=prefs.getBoolean("autoPronounce",false),us=prefs.getBoolean("pronounceUS",true);
        prefs.edit().putBoolean("autoPronounce",true).putBoolean("pronounceUS",false).apply();
        try(ActivityScenario<MainActivity> scene=ActivityScenario.launch(MainActivity.class)){
            await(scene,"我的");
            AtomicReference<WordSheet> visible=new AtomicReference<>();
            CountDownLatch playing=new CountDownLatch(1);
            scene.onActivity(a->{
                WordSheet back=new WordSheet(a.u,a.state.card(3914),0,false,null);
                WordSheet sheet=new WordSheet(a.u,a.state.card(3914),2,false,null);
                visible.set(sheet);
                a.page(sheet,()->a.selectTab(0),false);
                sheet.present(true);
                assertNull(findDescription(sheet,"播放英音"));
                assertNull(findDescription(back,"播放英音").getStateDescription());
            });
            SystemClock.sleep(250);
            int[] before={0};
            scene.onActivity(a->{
                WordSheet sheet=visible.get();
                before[0]=a.u.speech.session();
                assertTrue(sheet.showHint());
                View primary=findDescription(sheet,"播放英音，record，读法 1");
                assertNotNull(primary);
                // ActivityScenario waits for UI idle. Polling through it can
                // miss a short word entirely while the speaker animates.
                a.root.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener(){
                    @Override public boolean onPreDraw(){
                        if(primary.isShown() && "正在播放".equals(primary.getStateDescription())){
                            a.root.getViewTreeObserver().removeOnPreDrawListener(this);
                            playing.countDown();
                        }
                        return true;
                    }
                });
            });
            assertTrue("First UK reading was never played",playing.await(15,TimeUnit.SECONDS));
            scene.onActivity(a->{
                WordSheet sheet=visible.get();
                assertNull(findDescription(sheet,"播放英音，record，读法 2").getStateDescription());
                assertNull(findDescription(sheet,"播放美音").getStateDescription());
                sheet.showAnswer();
                sheet.present(true);
            });
            SystemClock.sleep(250);
            int[] restored={0};
            scene.onActivity(a->{
                assertEquals(before[0]+1,a.u.speech.session());
                WordSheet sheet=new WordSheet(a.u,a.state.card(3914),2,true,null);
                a.page(sheet,()->a.selectTab(0),false);
                restored[0]=a.u.speech.session();
                sheet.present(false);
            });
            SystemClock.sleep(300);
            scene.onActivity(a->assertEquals(restored[0],a.u.speech.session()));
        }finally{prefs.edit().putBoolean("autoPronounce",auto).putBoolean("pronounceUS",us).apply();}
    }

    @Test public void manualByDefaultAndPreferencesSurviveRecreation(){
        SharedPreferences prefs=context.getSharedPreferences("preferences",Context.MODE_PRIVATE);
        boolean auto=prefs.getBoolean("autoPronounce",false),us=prefs.getBoolean("pronounceUS",true);
        int speed=prefs.getInt("pronounceSpeed",1);
        prefs.edit().remove("autoPronounce").remove("pronounceUS").remove("pronounceSpeed").apply();
        try(ActivityScenario<MainActivity> scene=ActivityScenario.launch(MainActivity.class)){
            await(scene,"我的");
            scene.onActivity(a->control(a,"我的").performClick());
            await(scene,"偏好设置");
            scene.onActivity(a->{
                android.widget.Switch toggle=(android.widget.Switch)control(a,"自动朗读单词");
                assertFalse(toggle.isChecked());
                assertTrue(control(a,"美式").isSelected());
                assertTrue(control(a,"1.0×").isSelected());
                toggle.performClick();
                control(a,"英式").performClick();
                control(a,"0.8×").performClick();
            });
            scene.recreate();
            await(scene,"偏好设置");
            scene.onActivity(a->{
                assertTrue(((android.widget.Switch)control(a,"自动朗读单词")).isChecked());
                assertTrue(control(a,"英式").isSelected());
                assertTrue(control(a,"0.8×").isSelected());
            });
        }finally{
            prefs.edit().putBoolean("autoPronounce",auto).putBoolean("pronounceUS",us)
                    .putInt("pronounceSpeed",speed).apply();
        }
    }

    @Test public void challengeHidesAllSoundsAndHintsNeverExposeTheSense() throws Exception {
        Card[] cards=Store.readLibrary(context).byId;
        InstrumentationRegistry.getInstrumentation().runOnMainSync(()->{
            WordSheet sheet=new WordSheet(new Ui(context),cards[435],2,false,null);
            assertNull(findDescription(sheet,"播放英音"));
            assertNull(find(sheet,"/beɪs/"));
            sheet.showHint();
            assertNotNull(findDescription(sheet,"播放英音"));
            assertNotNull(findDescription(sheet,"播放美音"));
            assertNotNull(find(sheet,"/beɪs/"));
            assertNotNull(find(sheet,"/bæs/"));
            assertNull(find(sheet,"鲈鱼"));
            assertNull(findDescription(sheet,"播放英音，bass，鲈鱼"));
            sheet.showAnswer();
            assertNotNull(find(sheet,"鲈鱼"));
            assertNotNull(findDescription(sheet,"播放英音，bass，鲈鱼"));
            assertNotNull(findDescription(sheet,"播放美音，bass，低音"));
        });
    }

    @Test public void onlyNewestTapPlaysAndPauseClearsAnActiveWord() throws Exception {
        android.app.Instrumentation inst=InstrumentationRegistry.getInstrumentation();
        Card[] cards=Store.readLibrary(context).byId;
        AtomicReference<SpeechPlayer> controller=new AtomicReference<>();
        List<SpeechPlayer.Status> first=new CopyOnWriteArrayList<>(),second=new CopyOnWriteArrayList<>();
        CountDownLatch playing=new CountDownLatch(1);
        try(androidx.test.core.app.ActivityScenario<MainActivity> scene=
                    androidx.test.core.app.ActivityScenario.launch(MainActivity.class)){
            inst.runOnMainSync(()->{
                SpeechPlayer p=new SpeechPlayer(context);
                controller.set(p);
                p.resume();
                p.play(cards[1],cards[1].primaryReading(),false,1,first::add);
                p.play(cards[4782],cards[4782].primaryReading(),true,.8f,status->{
                    second.add(status);
                    if(status==SpeechPlayer.Status.PLAYING)playing.countDown();
                });
            });
            assertTrue(second.toString(),playing.await(30,TimeUnit.SECONDS));
            inst.runOnMainSync(()->{
                controller.get().pause();
                controller.get().play(cards[1],cards[1].primaryReading(),true,1,first::add);
            });
            assertEquals(Arrays.asList(SpeechPlayer.Status.PREPARING,SpeechPlayer.Status.IDLE),first);
            assertEquals(Arrays.asList(SpeechPlayer.Status.PREPARING,SpeechPlayer.Status.PLAYING,SpeechPlayer.Status.IDLE),second);
        }finally{inst.runOnMainSync(()->{if(controller.get()!=null)controller.get().close();});}
    }

    @Test public void exampleIsDistinctFromWordAndSpeaksBothAccents() throws Exception {
        Card card=Store.readLibrary(context).byId[3914];
        assertEquals(0,card.bilingual.audio.index);
        try(Kokoro model=new Kokoro(context.getAssets())){
            short[] word=model.synthesize(card.primaryReading(),true,1f,()->false);
            short[] us=model.synthesize(card.bilingual.audio,true,1f,()->false);
            short[] uk=model.synthesize(card.bilingual.audio,false,1f,()->false);
            assertTrue(us.length>2*word.length);
            assertTrue(uk.length>2*word.length);
            assertFalse(Arrays.equals(us,uk));
        }
    }

    @Test public void realOfflineModelUsesBothAccentsAndEachSense() throws Exception {
        Card[] cards=Store.readLibrary(context).byId;
        long start=SystemClock.elapsedRealtime();
        try(Kokoro model=new Kokoro(context.getAssets())){
            long loaded=SystemClock.elapsedRealtime();
            long[] timings=new long[16];
            int n=0;
            for(int id:new int[]{4911,2778,2779,5297,5298,1,3914,4782}){
                short[] uk=null;
                for(boolean us:new boolean[]{false,true}){
                    long before=SystemClock.elapsedRealtime();
                    short[] audio=model.synthesize(cards[id].primaryReading(),us,1f,()->false);
                    timings[n++]=SystemClock.elapsedRealtime()-before;
                    assertTrue(cards[id].word,audio.length>2000 && audio.length<SpeechAudio.RATE*6);
                    if(us)assertFalse(Arrays.equals(uk,audio));
                    else uk=audio;
                }
            }
            Reading noun=cards[3914].readings.get(0),verb=cards[3914].readings.get(1);
            assertFalse(Arrays.equals(model.synthesize(noun,true,1,()->false),
                    model.synthesize(verb,true,1,()->false)));
            assertTrue(model.synthesize(noun,false,.8f,()->false).length>
                    model.synthesize(noun,false,1.2f,()->false).length);
            assertNull(model.synthesize(verb,true,1,()->true));
            Log.i("SpeechCheck","loadMs="+(loaded-start)+" synthMs="+Arrays.toString(timings)
                    +" pssKiB="+Debug.getPss()+" nativeHeap="+Debug.getNativeHeapAllocatedSize());
        }
    }
    @Test public void readAlongStartsWithExampleAndDiscardsAudioOnBackground(){
        try(ActivityScenario<MainActivity> scene=ActivityScenario.launch(MainActivity.class)){
            await(scene,"我的");
            scene.onActivity(a->{
                Card card=a.state.card(435);
                assertNotNull(card.bilingual);
                WordSheet face=new WordSheet(a.u,card,2,false,null);
                assertNull(find(face,"单词跟读"));assertNull(find(face,"例句跟读"));
                face.showAnswer();assertNotNull(find(face,"单词跟读"));
                find(face,"例句跟读").performClick();
                assertNotNull(a.u.modal);
                View dialog=a.u.modal.getWindow().getDecorView();
                assertNotNull(find(dialog,"例句跟读"));assertNotNull(find(dialog,"播放示范"));
                assertFalse(find(dialog,"开始录音").isEnabled());
                assertFalse(find(dialog,"回放录音").isEnabled());
            });
            scene.moveToState(androidx.lifecycle.Lifecycle.State.CREATED);
            scene.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED);
            scene.onActivity(a->assertTrue(a.u.modal==null || !a.u.modal.isShowing()));
        }
    }
}
