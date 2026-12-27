package com.chaiciji.app;

import org.junit.Test;
import static org.junit.Assert.*;

public final class HapticPolicyTest {
    @Test public void revealPreservesFourDistinctRhythmsEvenWithoutAmplitudeControl(){
        long[][] normal={{0,18},{0,20,43,24},{0,24,38,35,34,42},{0,30,38,40,42,55,48,80}};
        int[][] amplitudes={{0,72},{0,84,0,121},{0,92,0,138,0,184},{0,115,0,158,0,209,0,245}};
        long[][] shortPulses={{0,12},{0,12,43,15},{0,12,38,15,34,18},{0,12,38,15,42,18,48,21}};
        for(int tier=0;tier<4;tier++){
            HapticPolicy.Rhythm full=HapticPolicy.rhythm(tier,true);
            HapticPolicy.Rhythm simple=HapticPolicy.rhythm(tier,false);
            assertArrayEquals(normal[tier],full.times);
            assertArrayEquals(amplitudes[tier],full.amplitudes);
            assertArrayEquals(shortPulses[tier],simple.times);
            assertNull(simple.amplitudes);
            assertEquals(new int[]{18,87,173,333}[tier],full.duration);
            assertEquals(new int[]{12,70,117,194}[tier],simple.duration);
        }
    }

    @Test public void aTearReplacesAPendingTickButNeverStacksWithOneThatAlreadyPlayed(){
        HapticPolicy policy=new HapticPolicy();
        HapticPolicy.Request tick=policy.offer(HapticPolicy.Cue.TICK,0,0);
        HapticPolicy.Request torn=policy.offer(HapticPolicy.Cue.CONFIRM,0,3);
        assertNotNull(torn);
        assertNull(policy.offer(HapticPolicy.Cue.TICK,0,4));
        assertFalse(policy.start(tick,5,true));
        assertTrue(policy.start(torn,5,true));
        assertFalse(policy.start(torn,6,true));
        assertNull(policy.offer(HapticPolicy.Cue.TICK,0,40));
        HapticPolicy.Request step=policy.offer(HapticPolicy.Cue.TICK,0,115);
        assertTrue(policy.start(step,115,true));
        assertNull(policy.offer(HapticPolicy.Cue.TICK,0,194));
        HapticPolicy.Request finish=policy.offer(HapticPolicy.Cue.CONFIRM,0,225);
        assertTrue(policy.start(finish,225,true));
        HapticPolicy.Request reward=policy.offer(HapticPolicy.Cue.REVEAL,2,227);
        assertEquals(265,reward.readyAt);
        assertTrue(policy.start(reward,265,true));
        assertNull(policy.offer(HapticPolicy.Cue.SELECT,0,437));
        assertNotNull(policy.offer(HapticPolicy.Cue.SELECT,0,438));
    }

    @Test public void disabledBackgroundAndLateRequestsNeverReplayOnTheNextScreen(){
        HapticPolicy p=new HapticPolicy();
        HapticPolicy.Request deferred=p.offer(HapticPolicy.Cue.REVEAL,3,100);
        p.clear();
        assertFalse(p.start(deferred,110,true));
        HapticPolicy.Request old=p.offer(HapticPolicy.Cue.SELECT,0,120);
        assertFalse(p.start(old,300,true));
        HapticPolicy.Request denied=p.offer(HapticPolicy.Cue.WARNING,0,310);
        p.discard(denied);
        assertTrue(p.start(p.offer(HapticPolicy.Cue.WARNING,0,315),315,true));
        assertNull(p.offer(HapticPolicy.Cue.WARNING,0,714));
        assertNotNull(p.offer(HapticPolicy.Cue.WARNING,0,715));
        p.clear();
        assertTrue(p.start(p.offer(HapticPolicy.Cue.OFF,0,720),720,true));
        assertNull(p.offer(HapticPolicy.Cue.ON,0,799));
        assertNotNull(p.offer(HapticPolicy.Cue.ON,0,830));
    }

    @Test public void sameCardCannotRevealTwiceEvenWhenInterruptedOrRecycled(){
        HapticPolicy p=new HapticPolicy();
        assertTrue(p.firstReveal(0,80,1));
        p.clear();
        assertFalse(p.firstReveal(0,80,1));
        assertTrue(p.firstReveal(0,80,2));
        assertFalse(p.firstReveal(0,80,1));
        assertTrue(p.firstReveal(0,81,1));
        assertFalse(p.firstReveal(0,80,3));
    }

    @Test public void revealHistoryIsIndependentForInterleavedBooks(){
        HapticPolicy p=new HapticPolicy();
        assertTrue(p.firstReveal(0,200,1));
        assertTrue(p.firstReveal(1,1,1));
        assertTrue(p.firstReveal(4,2,1));
        assertTrue(p.firstReveal(1,1,2));
        assertFalse(p.firstReveal(0,200,1));
        assertFalse(p.firstReveal(1,1,1));
        assertTrue(p.firstReveal(0,200,2));
        p.resetReveals();
        assertTrue(p.firstReveal(0,1,1));
        assertTrue(p.firstReveal(1,1,1));
    }

    @Test public void vibrateOnlyIsAllowedButSilentOffUnknownAndEveryDndModeAreQuiet(){
        // Android's RINGER_MODE_NORMAL=2, VIBRATE=1, SILENT=0. Only filter ALL=1 is open.
        assertTrue(Haptics.systemAllows(1,2,1));
        assertTrue(Haptics.systemAllows(1,1,1));
        assertFalse(Haptics.systemAllows(0,2,1));
        assertFalse(Haptics.systemAllows(1,0,1));
        assertFalse(Haptics.systemAllows(1,-1,1));
        for(int filter:new int[]{0,2,3,4})assertFalse(Haptics.systemAllows(1,2,filter));
    }

    @Test public void rapidSelectionDoesNotTruncateANativeTickAndQuickTearOnlyWaitsForItsTail(){
        HapticPolicy policy=new HapticPolicy();
        assertTrue(policy.start(policy.offer(HapticPolicy.Cue.SELECT,0,0),0,true));
        assertNull(policy.offer(HapticPolicy.Cue.SELECT,0,65));
        assertNull(policy.offer(HapticPolicy.Cue.TICK,0,104));
        assertTrue(policy.start(policy.offer(HapticPolicy.Cue.TICK,0,110),110,true));
        HapticPolicy.Request torn=policy.offer(HapticPolicy.Cue.CONFIRM,0,209);
        assertEquals(220,torn.readyAt);
        assertTrue(policy.start(torn,220,true));
        assertNull(policy.offer(HapticPolicy.Cue.SELECT,0,305));
        assertNotNull(policy.offer(HapticPolicy.Cue.SELECT,0,330));
    }

    @Test public void immediatelyReEnablingCannotRestartANativeEffect(){
        HapticPolicy p=new HapticPolicy();
        assertTrue(p.start(p.offer(HapticPolicy.Cue.ON,0,100),100,true));
        p.clear();
        assertNull(p.offer(HapticPolicy.Cue.ON,0,102));
        assertNull(p.offer(HapticPolicy.Cue.SELECT,0,209));
        assertNotNull(p.offer(HapticPolicy.Cue.ON,0,210));
    }

    @Test public void occupiedTimeUsesTheMotorSpecificWaveformAndDoesNotQueueFastTaps(){
        for(boolean adjustable:new boolean[]{true,false}){
            for(int tier=0;tier<4;tier++){
                long end=1000+HapticPolicy.rhythm(tier,adjustable).duration;
                HapticPolicy p=new HapticPolicy();
                assertTrue(p.start(p.offer(HapticPolicy.Cue.REVEAL,tier,1000),1000,adjustable));
                for(long t=1001;t<Math.max(1040,end);t+=6){
                    assertNull(p.offer(HapticPolicy.Cue.SELECT,0,t));
                    assertNull(p.offer(HapticPolicy.Cue.REVEAL,0,t));
                }
                assertNotNull(p.offer(HapticPolicy.Cue.SELECT,0,Math.max(1040,end)));
            }
        }
    }
}
