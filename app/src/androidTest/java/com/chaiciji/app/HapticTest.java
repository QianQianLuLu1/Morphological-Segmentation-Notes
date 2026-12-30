package com.chaiciji.app;

import android.content.SharedPreferences;
import android.os.Looper;
import android.os.SystemClock;
import android.view.View;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import androidx.core.view.OneShotPreDrawListener;
import androidx.test.core.app.ActivityScenario;
import androidx.test.platform.app.InstrumentationRegistry;
import java.util.Map;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import static com.chaiciji.app.HapticPolicy.Cue;
import static com.chaiciji.app.InteractionTest.*;
import static org.junit.Assert.*;

/** Observe the output boundary even on emulators where physical touch cannot be felt. */
public final class HapticTest {
    @org.junit.Rule public final TestHome home=new TestHome(-2);
    private SharedPreferences prefs;
    private Map<String,?> original;
    @Before public void setUpPreferences(){
        prefs=InstrumentationRegistry.getInstrumentation().getTargetContext().getSharedPreferences("preferences",0);
        original=prefs.getAll();
        prefs.edit().putBoolean("vibrate",true).putBoolean("reduced",false)
                .putInt("mode",0).putInt("materialLevel",1).apply();
    }
    @After public void restorePreferences(){
        SharedPreferences.Editor edit=prefs.edit();
        for(String key:new String[]{"vibrate","reduced","mode","materialLevel","albumPool","albumStatus","albumTier"}){
            Object prior=original.get(key);
            if(prior==null)edit.remove(key);
            else if(prior instanceof Integer)edit.putInt(key,(Integer)prior);
            else edit.putBoolean(key,(Boolean)prior);
        }
        edit.apply();
    }

    private static class Recorder implements Haptics.Device {
        final BlockingQueue<String> events=new LinkedBlockingQueue<>();
        volatile boolean motor=true,adjustable=true,permitted=true;
        final AtomicInteger cancellations=new AtomicInteger();
        @Override public boolean available(){return motor;}
        @Override public boolean adjustable(){
            if(Looper.myLooper()==Looper.getMainLooper())events.add("motor capability on UI thread");
            return adjustable;
        }
        @Override public boolean allowed(){
            if(Looper.myLooper()==Looper.getMainLooper())events.add("policy on UI thread");
            return permitted;
        }
        @Override public void feedback(View view,Cue cue){
            events.add(Looper.myLooper()==Looper.getMainLooper()?cue.name():"view off UI thread");
        }
        @Override public void reveal(int tier){
            events.add(Looper.myLooper()==Looper.getMainLooper()?"motor on UI thread":"REVEAL "+tier);
        }
        @Override public void cancel(){cancellations.incrementAndGet();}
        void expect(String effect) throws InterruptedException {
            assertEquals(effect,events.poll(4000,TimeUnit.MILLISECONDS));
        }
        void quiet() throws InterruptedException {assertNull(events.poll(140,TimeUnit.MILLISECONDS));}
        void stoppedAfter(int count){
            long limit=SystemClock.uptimeMillis()+1000;
            while(cancellations.get()==count && SystemClock.uptimeMillis()<limit)SystemClock.sleep(5);
            assertTrue("Ongoing waveform should stop",cancellations.get()>count);
        }
        void warning() throws InterruptedException {
            expect("WARNING");
            // Wait through the system double-click before starting an independent action.
            assertNull(events.poll(200,TimeUnit.MILLISECONDS));
        }
    }

    @Test public void hardwareAndSettingsGateEveryOutputAndPauseInvalidatesTheQueue() throws Exception {
        // Exercise the actual platform factories, even when the AVD reports
        // amplitude control and would never enter the on/off motor path.
        for(boolean adjustable:new boolean[]{false,true}){
            android.os.CombinedVibration[] effects=Haptics.AndroidDevice.prepareEffects(adjustable);
            assertEquals(4,effects.length);
            for(android.os.CombinedVibration effect:effects)assertNotNull(effect);
        }
        CountDownLatch checking=new CountDownLatch(1),release=new CountDownLatch(1);
        Recorder output=new Recorder(){
            @Override public boolean adjustable(){
                checking.countDown();
                try{
                    if(!release.await(3,TimeUnit.SECONDS))events.add("device wait timed out");
                }catch(InterruptedException e){Thread.currentThread().interrupt();}
                return super.adjustable();
            }
        };
        try(ActivityScenario<MainActivity> scene=ActivityScenario.launch(MainActivity.class)){
            scene.onActivity(a->{
                SharedPreferences prefs=a.getSharedPreferences("test-haptics",0);
                prefs.edit().clear().apply();
                a.u.haptics.close();
                a.u.haptics=new Haptics(a.root,prefs,output);
                a.u.haptics.resume();
                a.u.haptics.fire(Cue.SELECT);
            });
            output.expect("SELECT");
            output.motor=false;
            scene.onActivity(a->a.u.haptics.reveal(0,99,1,2));
            output.quiet();
            output.motor=true;output.permitted=false;
            scene.onActivity(a->a.u.haptics.fire(Cue.WARNING));
            output.quiet();
            output.permitted=true;
            scene.onActivity(a->{
                a.getSharedPreferences("test-haptics",0).edit().putBoolean("vibrate",false).apply();
                a.u.haptics.fire(Cue.CONFIRM);
                a.u.haptics.reveal(0,99,2,3);
            });
            output.quiet();
            int cancellations=output.cancellations.get();
            try{
                scene.onActivity(a->{
                    a.getSharedPreferences("test-haptics",0).edit().clear().apply();
                    a.u.haptics.reveal(0,99,3,0);
                });
                // Pause with an in-flight capability check. Only the device
                // worker waits on the latch, so lifecycle delivery stays live.
                assertTrue(checking.await(2,TimeUnit.SECONDS));
                scene.onActivity(a->{a.u.haptics.pause();a.u.haptics.resume();});
            }finally{release.countDown();}
            output.stoppedAfter(cancellations);
            output.quiet();
            scene.onActivity(a->{
                a.root.setHapticFeedbackEnabled(false);
                try{a.u.haptics.reveal(0,99,4,1);}finally{a.root.setHapticFeedbackEnabled(true);}
            });
            output.quiet();
            output.adjustable=false;
            for(int tier=0;tier<4;tier++){
                int rarity=tier;
                scene.onActivity(a->a.u.haptics.reveal(0,100,rarity+1,rarity));
                output.expect("REVEAL "+tier);
                scene.onActivity(a->a.u.haptics.reveal(0,100,rarity+1,rarity));
                output.quiet();
                if(tier==2)Thread.sleep(60);
            }
            int prior=output.cancellations.get();
            scene.moveToState(androidx.lifecycle.Lifecycle.State.CREATED);
            output.stoppedAfter(prior);
            scene.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED);
            output.quiet();
        }
    }

    private static Recorder observe(ActivityScenario<MainActivity> scene){
        return observe(scene,new Recorder());
    }
    private static Recorder observe(ActivityScenario<MainActivity> scene,Recorder output){
        scene.onActivity(a->{
            a.u.haptics.close();
            a.u.haptics=new Haptics(a.root,a.prefs,output);
            a.u.haptics.resume();
        });
        return output;
    }
    private static void click(ActivityScenario<MainActivity> scene,String label){
        scene.onActivity(a->control(a,label).performClick());
    }
    private static void ready(ActivityScenario<MainActivity> scene,String label){
        await(scene,label);
        long until=SystemClock.uptimeMillis()+6000;
        boolean[] idle={false};
        while(SystemClock.uptimeMillis()<until){
            scene.onActivity(a->idle[0]=!a.busy && !a.animating);
            if(idle[0])return;
            SystemClock.sleep(20);
        }
        fail("Still busy at "+label);
    }
    private static void open(ActivityScenario<MainActivity> scene){
        scene.onActivity(a->assertTrue(findDescription(a.root,"按住卡包顶部")
                .performAccessibilityAction(AccessibilityNodeInfo.ACTION_CLICK,null)));
    }

    @Test public void oneTearOneExitAndOneFacePerSlotForBothPackSizes() throws Exception {
        requireTestProfile();
        try(ActivityScenario<MainActivity> scene=ActivityScenario.launch(MainActivity.class)){
            ready(scene,"单抽");
            Recorder output=observe(scene);
            for(int count:new int[]{1,5}){
                click(scene,count==1?"单抽":"五连抽");
                output.expect("SELECT");
                ready(scene,"沿虚线向右撕开");
                output.quiet();
                open(scene);
                output.expect("CONFIRM");
                for(int slot=1;slot<=count;slot++){
                    if(slot>1)click(scene,"下一张");
                    output.expect("SELECT");
                    String button=slot<count?"下一张":count==1?"收下卡片":"本包一览";
                    ready(scene,button);
                    int index=slot;
                    int[] tier={-1};
                    scene.onActivity(a->{
                        assertEquals(index,a.state.active.shown);
                        tier[0]=a.state.card(a.state.active.ids[index-1]).tier;
                    });
                    output.expect("REVEAL "+tier[0]);
                    output.quiet();
                    if(slot==count){
                        click(scene,button);
                        output.expect("CONFIRM");
                    }
                }
                if(count==5){
                    ready(scene,"返回抽卡");
                    output.quiet();
                    click(scene,"返回抽卡");output.expect("SELECT");
                }
                ready(scene,"单抽");output.quiet();
            }
        }
    }

    @Test public void tapsAndSwitchesOnlyRespondToAcceptedChanges() throws Exception {
        try(ActivityScenario<MainActivity> scene=ActivityScenario.launch(MainActivity.class)){
            ready(scene,"单抽");
            Recorder output=observe(scene);
            click(scene,"抽卡");output.quiet();
            click(scene,"我的");output.expect("SELECT");
            scene.onActivity(a->assertTrue(findDescription(a.root,"我的").performClick()));output.quiet();
            click(scene,"震动反馈");output.quiet();
            click(scene,"减少动态效果");output.quiet();
            click(scene,"震动反馈");output.expect("ON");output.quiet();
            click(scene,"减少动态效果");output.expect("OFF");output.quiet();
            click(scene,"柔和");output.expect("SELECT");output.quiet();
            click(scene,"柔和");output.quiet();
            click(scene,"自然");output.expect("SELECT");output.quiet();
            click(scene,"图鉴");output.expect("SELECT");output.quiet();
            boolean[] filtered={false};
            scene.onActivity(a->filtered[0]=a.prefs.getInt("albumPool",0)+a.prefs.getInt("albumTier",0)+a.prefs.getInt("albumStatus",0)>0);
            click(scene,"清除筛选");
            if(filtered[0])output.expect("CONFIRM");
            output.quiet();
            click(scene,"六级");output.expect("SELECT");output.quiet();
            click(scene,"六级");output.quiet();
            click(scene,"清除筛选");output.expect("CONFIRM");output.quiet();
            click(scene,"清除筛选");output.quiet();
            click(scene,"传说");output.expect("SELECT");output.quiet();
            click(scene,"清除筛选");output.expect("CONFIRM");output.quiet();
            scene.onActivity(a->{
                a.busy=true;
                try{control(a,"抽卡").performClick();}finally{a.busy=false;}
                assertTrue(control(a,"图鉴").isSelected());
            });
            output.quiet();
        }
    }

    private static void inDialog(ActivityScenario<MainActivity> scene,String label){
        scene.onActivity(a->chooseOption(a,label));
    }
    private static void chooseOption(MainActivity a,String label){
        View hit=find(a.u.modal.getWindow().getDecorView(),label);
        assertNotNull(label,hit);
        while(!hit.isClickable() && hit.getParent() instanceof View)hit=(View)hit.getParent();
        assertTrue(label,hit.performClick());
    }
    @Test public void aDialogRespondsToTheUserChoiceOrCancelButNeverToDisposal() throws Exception {
        try(ActivityScenario<MainActivity> scene=ActivityScenario.launch(MainActivity.class)){
            ready(scene,"单抽");
            Recorder output=observe(scene);
            String current=Rules.MODES[0],other=Rules.MODES[1];
            // A dialog discarded before its first frame must not signal.
            scene.onActivity(a->{control(a,current).performClick();a.u.modal.dismiss();});
            output.quiet();
            scene.onActivity(a->{
                control(a,current).performClick();
                a.u.haptics.pause();a.u.haptics.resume();
            });
            output.quiet();
            scene.onActivity(a->a.u.modal.dismiss());
            output.permitted=false;
            click(scene,current);output.quiet();
            inDialog(scene,"取消");output.quiet();
            output.permitted=true;
            click(scene,current);output.expect("SELECT");output.quiet();
            inDialog(scene,current);output.quiet();
            click(scene,current);output.expect("SELECT");output.quiet();
            inDialog(scene,other);output.expect("SELECT");output.quiet();
            click(scene,other);output.expect("SELECT");output.quiet();
            inDialog(scene,"取消");output.expect("SELECT");output.quiet();
            click(scene,other);output.expect("SELECT");output.quiet();
            scene.onActivity(a->a.u.modal.dismiss());output.quiet();
            click(scene,"我的");output.expect("SELECT");output.quiet();
            click(scene,"关于拆词记");output.expect("SELECT");output.quiet();
            inDialog(scene,"知道了");output.expect("SELECT");output.quiet();
            scene.onActivity(a->a.update(db->{throw new IllegalStateException("simulated error");},s->fail()));
            output.warning();
            inDialog(scene,"返回");output.expect("SELECT");output.quiet();
        }
    }

    @Test public void reducedMotionKeepsOnlyTheFaceThenHintsAnswersAndGradesOnce() throws Exception {
        requireTestProfile();
        try(ActivityScenario<MainActivity> scene=ActivityScenario.launch(MainActivity.class)){
            ready(scene,"五连抽");
            scene.onActivity(a->{
                a.mode=2;
                a.prefs.edit().putBoolean("reduced",true).apply();
                a.motionPreferenceChanged();a.selectTab(0);
            });
            Recorder output=observe(scene);
            click(scene,"五连抽");output.expect("SELECT");output.quiet();
            open(scene);
            for(int i=0;i<5;i++){
                if(i>0)click(scene,"下一张");
                ready(scene,i==4?"本包一览":"下一张");
                int slot=i;
                int[] tier={0};
                scene.onActivity(a->tier[0]=a.state.card(a.state.active.ids[slot]).tier);
                output.expect("REVEAL "+tier[0]);
                assertNull(output.events.poll(360,TimeUnit.MILLISECONDS));
            }
            click(scene,"本包一览");output.expect("CONFIRM");output.quiet();
            ready(scene,"去学习");
            click(scene,"去学习");output.expect("SELECT");output.quiet();
            click(scene,"分模式学习");output.expect("SELECT");output.quiet();
            click(scene,"学习新词");output.expect("SELECT");output.quiet();
            int[] pending={0};
            scene.onActivity(a->pending[0]=a.state.counts(2,System.currentTimeMillis())[0]);
            assertTrue(pending[0]>=3);
            String[] grades={"忘了","模糊","记住了"};
            for(int i=0;i<Math.min(6,pending[0]);i++){
                ready(scene,"查看答案");
                if(i==0){
                    click(scene,"给我提示");output.expect("SELECT");output.quiet();
                }
                scene.onActivity(a->{
                    View answer=control(a,"查看答案");
                    answer.performClick();answer.performClick();
                });
                output.expect("CONFIRM");output.quiet();
                String grade=grades[i%3];
                boolean[] reachesGoal={false};
                scene.onActivity(a->{
                    long now=System.currentTimeMillis();
                    Learning.Overview day=a.state.learning;
                    Rules.Progress next=a.state.next(2,true,now);
                    assertNotNull(next);
                    int increase=day.words.containsKey(next.id)?0:1;
                    reachesGoal[0]=!day.achieved && day.fresh+increase>=day.required && a.state.dueAll(now)==0;
                    View option=control(a,grade);
                    option.performClick();option.performClick();
                });
                // The first daily check-in and the final card share a single success cue.
                output.expect(reachesGoal[0] || i+1==pending[0]?"SUCCESS":"CONFIRM");
                output.quiet();
                if(reachesGoal[0])scene.onActivity(a->assertTrue(a.state.learning.achieved));
            }
            if(pending[0]<=6){
                ready(scene,"学习新词");
                click(scene,"学习新词");
                scene.onActivity(a->assertTrue(a.u.modal!=null && a.u.modal.isShowing()));
                output.warning();
                inDialog(scene,"返回");output.expect("SELECT");
            }
        }
    }

    @Test public void aSlowFirstFrameKeepsAFreshCheckOnlyUntilCommit() throws Exception {
        AtomicLong lastCheck=new AtomicLong(-1),ageAtDraw=new AtomicLong(-1);
        Recorder output=new Recorder(){
            @Override public boolean allowed(){
                lastCheck.set(SystemClock.uptimeMillis());
                return super.allowed();
            }
        };
        try(ActivityScenario<MainActivity> scene=ActivityScenario.launch(MainActivity.class)){
            ready(scene,"图鉴");
            scene.onActivity(a->{
                a.u.haptics.close();
                a.u.haptics=new Haptics(a.root,a.prefs,output);
                a.u.haptics.resume();
                a.u.haptics.onFirstFrame(a.root,Cue.SELECT,()->true);
                OneShotPreDrawListener.add(a.root,()->{
                    // A slow renderer can delay commit well beyond three 40 ms checks.
                    SystemClock.sleep(180);
                    ageAtDraw.set(SystemClock.uptimeMillis()-lastCheck.get());
                });
                a.root.invalidate();
            });
            output.expect("SELECT");
            long finalCheck=lastCheck.get();
            output.quiet();
            assertTrue("Stale check before commit: "+ageAtDraw.get(),
                    ageAtDraw.get()>=0 && ageAtDraw.get()<=HapticPolicy.MAX_LATENESS);
            assertEquals("Checks must stop after commit",finalCheck,lastCheck.get());
        }
    }

    @Test public void changedFilterSignalsWhenTheNewResultsArePresented() throws Exception {
        prefs.edit().putInt("albumStatus",0).apply();
        try(ActivityScenario<MainActivity> scene=ActivityScenario.launch(MainActivity.class)){
            ready(scene,"图鉴");
            Recorder output=observe(scene);
            click(scene,"图鉴");output.expect("SELECT");output.quiet();
            ready(scene,"全部状态");
            click(scene,"全部状态");output.expect("SELECT");output.quiet();
            scene.onActivity(a->{
                chooseOption(a,"未获得");
                // Keep this frame pending longer than a stale event may live.
                SystemClock.sleep(HapticPolicy.MAX_LATENESS+40);
            });
            ready(scene,"未获得");
            output.expect("SELECT");output.quiet();
        }
    }

    @Test public void ownedAndLockedCardsHaveDistinctFeedbackAndSystemBackIsSilent() throws Exception {
        requireTestProfile();
        // Clearing a filter now keeps the current card, which may be locked on a reused device.
        prefs.edit().putInt("albumStatus",0).putInt("albumPool",0).putInt("albumTier",0).apply();
        try(ActivityScenario<MainActivity> scene=ActivityScenario.launch(MainActivity.class)){
            collect(scene);
            click(scene,"图鉴");click(scene,"清除筛选");ready(scene,"共 5377 张");
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();
            Recorder output=observe(scene);
            scene.onActivity(a->control(a,textStartingWith(a.root,"#").getText().toString()).performClick());
            output.expect("SELECT");output.quiet();
            ready(scene,"单词详情");
            String[] choice={null};
            scene.onActivity(a->{
                for(String mode:Rules.MODES)if(find(a.root,mode+" +")!=null){choice[0]=mode;break;}
            });
            if(choice[0]!=null){
                click(scene,choice[0]+" +");output.expect("SUCCESS");output.quiet();
                scene.onActivity(a->assertFalse(control(a,choice[0]+" ✓").isEnabled()));
            }
            scene.onActivity(a->findDescription(a.root,"返回").performClick());
            output.expect("SELECT");output.quiet();
            click(scene,"全部状态");output.expect("SELECT");output.quiet();
            inDialog(scene,"未获得");output.expect("SELECT");output.quiet();
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();
            scene.onActivity(a->{
                View tile=control(a,textStartingWith(a.root,"#").getText().toString());
                tile.performClick();tile.performClick();
            });
            output.warning();
            click(scene,"清除筛选");output.expect("CONFIRM");output.quiet();
            click(scene,"我的");output.expect("SELECT");output.quiet();
            click(scene,"抽卡记录");output.expect("SELECT");output.quiet();
            scene.onActivity(a->a.getOnBackPressedDispatcher().onBackPressed());output.quiet();
            click(scene,"我的学习列表");output.expect("SELECT");output.quiet();
            scene.onActivity(a->a.getOnBackPressedDispatcher().onBackPressed());output.quiet();
        }
    }

    @Test public void selectionHapticsRespectTheSameSwitchWithoutDisablingSelection() throws Exception {
        try(ActivityScenario<MainActivity> scene=ActivityScenario.launch(MainActivity.class)){
            ready(scene,"我的");
            Recorder output=observe(scene);
            click(scene,"我的");output.expect("SELECT");output.quiet();
            click(scene,"词库来源与开源许可");output.expect("SELECT");output.quiet();
            scene.onActivity(a->{
                android.widget.TextView text=textStartingWith(a.root,"拆词记 "+a.getString(R.string.app_version));
                assertTrue(text.isTextSelectable());
                text.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
            });
            output.expect("HOLD");output.quiet();
            scene.onActivity(a->textStartingWith(a.root,"拆词记 "+a.getString(R.string.app_version))
                    .performHapticFeedback(android.view.HapticFeedbackConstants.TEXT_HANDLE_MOVE));
            output.expect("HANDLE");output.quiet();
            scene.onActivity(a->{
                a.prefs.edit().putBoolean("vibrate",false).apply();
                android.widget.TextView text=textStartingWith(a.root,"拆词记 "+a.getString(R.string.app_version));
                assertTrue(text.isTextSelectable());
                assertFalse(text.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS));
                assertFalse(text.performHapticFeedback(android.view.HapticFeedbackConstants.TEXT_HANDLE_MOVE));
            });
            output.quiet();
        }
    }

    @Test public void mutingDuringAWaveCancelsItAndAServiceFailureDoesNotForceFeedback() throws Exception {
        try(ActivityScenario<MainActivity> scene=ActivityScenario.launch(MainActivity.class)){
            ready(scene,"我的");
            Recorder output=observe(scene);
            scene.onActivity(a->a.u.haptics.reveal(0,1,1,3));
            output.expect("REVEAL 3");
            int prior=output.cancellations.get();
            output.permitted=false;
            output.stoppedAfter(prior);
            output.permitted=true;
            SystemClock.sleep(360);
            output.quiet();
            scene.onActivity(a->a.u.haptics.reveal(0,2,1,3));
            output.expect("REVEAL 3");
            int beforeOff=output.cancellations.get();
            try{
                scene.onActivity(a->a.prefs.edit().putBoolean("vibrate",false).apply());
                output.stoppedAfter(beforeOff);
            }finally{scene.onActivity(a->a.prefs.edit().putBoolean("vibrate",true).apply());}
            output.quiet();
            Recorder broken=new Recorder(){
                @Override public boolean allowed(){throw new SecurityException("policy service unavailable");}
            };
            scene.onActivity(a->{
                a.u.haptics.close();
                a.u.haptics=new Haptics(a.root,a.prefs,broken);
                a.u.haptics.resume();
                a.u.haptics.fire(Cue.SUCCESS);
            });
            broken.quiet();
        }
    }

    @Test public void pausingDuringExtractionAndContinuingAPackNeverReplaysItsFace() throws Exception {
        requireTestProfile();
        try(ActivityScenario<MainActivity> scene=ActivityScenario.launch(MainActivity.class)){
            ready(scene,"单抽");
            // A request to move to CREATED can take longer than the time from
            // extraction to reveal. Hold the reverse on the extraction cue,
            // then let the real onPause settle the turn and invalidate haptics.
            MainActivity[] screen=new MainActivity[1];
            scene.onActivity(a->screen[0]=a);
            Recorder output=observe(scene,new Recorder(){
                @Override public void feedback(View view,Cue cue){
                    MainActivity a=screen[0];
                    if(cue==Cue.SELECT && a.motion!=null)a.motion.pause();
                    super.feedback(view,cue);
                }
            });
            click(scene,"单抽");output.expect("SELECT");ready(scene,"沿虚线向右撕开");output.quiet();
            open(scene);output.expect("CONFIRM");output.expect("SELECT");
            scene.onActivity(a->{
                assertNotNull(a.motion);
                assertTrue(a.motion.isPaused());
                CardTurn turn=new CardTurn(true,a.state.card(a.state.active.ids[0]).tier);
                turn.sample(a.motion.getAnimatedFraction());
                assertEquals(1f,turn.extraction,0f);
                assertFalse(turn.front);
            });
            scene.moveToState(androidx.lifecycle.Lifecycle.State.CREATED);
            scene.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED);
            ready(scene,"收下卡片");output.quiet();
            long[] id={0};
            scene.onActivity(a->{id[0]=a.state.active.id;a.back();});
            output.quiet();
            scene.onActivity(a->{
                String resume=textStartingWith(a.root,"继续拆卡").getText().toString();
                control(a,resume).performClick();
            });
            output.expect("SELECT");output.quiet();
            ready(scene,"收下卡片");
            scene.onActivity(a->assertEquals(id[0],a.state.active.id));
            click(scene,"入门");output.expect("SELECT");output.quiet();
            inDialog(scene,"挑战");output.expect("SELECT");output.quiet();
            click(scene,"给我提示");output.expect("SELECT");output.quiet();
            click(scene,"查看答案");output.expect("CONFIRM");output.quiet();
            click(scene,"加入挑战");output.expect("SUCCESS");output.quiet();
            scene.onActivity(a->{
                assertNull(find(a.root,"查看答案"));
                assertTrue(a.state.modes.get(2).containsKey(a.state.active.ids[0]));
            });
            click(scene,"收下卡片");output.expect("CONFIRM");output.quiet();
        }
    }

    @Test public void aPressOrCancelIsQuietAndOnlyRealProgressTicks() throws Exception {
        try(ActivityScenario<MainActivity> scene=ActivityScenario.launch(MainActivity.class)){
            ready(scene,"五连抽");
            Recorder output=observe(scene);
            // Leaving before the entry page has drawn invalidates its pending cue.
            scene.onActivity(a->{control(a,"单抽").performClick();a.back();});
            ready(scene,"五连抽");
            scene.onActivity(a->{control(a,"我的").performClick();a.back();});
            ready(scene,"五连抽");
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();
            output.quiet();
            scene.onActivity(a->{
                View stage=findDescription(a.root,"按住卡包顶部");
                long now=SystemClock.uptimeMillis();
                for(int action:new int[]{MotionEvent.ACTION_DOWN,MotionEvent.ACTION_CANCEL}){
                    MotionEvent e=MotionEvent.obtain(now,now,action,stage.getWidth()/2f,stage.getHeight()/2f,0);
                    try{assertTrue(stage.onTouchEvent(e));}finally{e.recycle();}
                }
            });
            output.quiet();
            scene.onActivity(a->{
                View stage=findDescription(a.root,"按住卡包顶部");
                stage.performClick();stage.performClick();
            });
            output.expect("HINT");output.quiet();
            scene.onActivity(a->{
                View stage=findDescription(a.root,"按住卡包顶部");
                for(int i=0;i<3;i++)assertTrue(stage.onKeyDown(KeyEvent.KEYCODE_DPAD_RIGHT,
                        new KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_DPAD_RIGHT)));
                assertEquals(.75f,((PackStage)stage).tearProgress(),.001f);
            });
            output.expect("TICK");output.quiet();
            scene.onActivity(a->findDescription(a.root,"按住卡包顶部").performClick());
            output.quiet();
        }
    }

    @Test public void slowDatabaseRepliesCannotSignalInANewForegroundSession() throws Exception {
        try(ActivityScenario<MainActivity> scene=ActivityScenario.launch(MainActivity.class)){
            ready(scene,"五连抽");
            Recorder output=observe(scene);
            CountDownLatch read=new CountDownLatch(1),resume=new CountDownLatch(1);
            try{
                // Hold up the serial store worker ahead of a real history request.
                scene.onActivity(a->a.app.update(db->{
                    read.countDown();
                    try{
                        if(!resume.await(5,TimeUnit.SECONDS))throw new IllegalStateException("test did not resume");
                    }catch(InterruptedException e){
                        Thread.currentThread().interrupt();throw new IllegalStateException(e);
                    }
                },state->{},error->fail(error.toString())));
                assertTrue(read.await(2,TimeUnit.SECONDS));
                scene.onActivity(a->{
                    assertTrue(findDescription(a.root,"抽卡记录").performClick());
                    assertTrue(a.busy);
                });
                scene.moveToState(androidx.lifecycle.Lifecycle.State.CREATED);
                scene.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED);
            }finally{resume.countDown();}
            ready(scene,"抽卡记录");
            output.quiet();
            scene.onActivity(a->findDescription(a.root,"返回").performClick());
            output.expect("SELECT");output.quiet();
        }
    }
}
