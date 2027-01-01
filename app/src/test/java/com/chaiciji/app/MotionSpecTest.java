package com.chaiciji.app;

import org.junit.Test;
import static org.junit.Assert.*;

public final class MotionSpecTest {
    @Test public void contactRespectsTheSizeOfAnIconAndOfAWideRow(){
        float icon=MotionSpec.compression(32,32);
        float row=MotionSpec.compression(320,48);
        assertTrue(icon>row && icon<.05f);
        assertEquals(4,320*row,.001f);
        assertEquals(4,600*MotionSpec.compression(50,600),.001f);
        assertTrue(Float.isFinite(MotionSpec.compression(0,0)));
    }

    @Test public void aReversingSelectorStaysInsideTheRailAndStopsStretchingAtRest(){
        assertEquals(0,MotionSpec.reach(2,2,2),0);
        assertEquals(0,MotionSpec.reach(2.1f,2,0),0);
        assertEquals(1,MotionSpec.reach(1,2,0),0);
        assertEquals(.5f,MotionSpec.reach(.25f,0,.5f),0);
        assertEquals(0,MotionSpec.reach(-.2f,2,0),0);
    }
    @Test public void legacySpringsAdaptFrequencyWithoutChangingDamping(){
        assertEquals(6000,MotionSpec.stiffness(1500,.5f),0);
        assertEquals(1500,MotionSpec.stiffness(1500,1),0);
        assertEquals(375,MotionSpec.stiffness(1500,2),0);
        assertTrue(Float.isFinite(MotionSpec.stiffness(1500,0)));
    }

    @Test public void backFollowsTheFingerWithBoundedTravelAndIncreasingResistance(){
        assertEquals(0,MotionSpec.backTravel(360,-.1f),0);
        assertEquals(72,MotionSpec.backTravel(1280,1.1f),.001f);
        for(float width:new float[]{240,480,960}){
            float middle=MotionSpec.backTravel(width,.5f),end=MotionSpec.backTravel(width,1);
            assertTrue(middle>end*.5f && middle<end);
            assertTrue(end<=width*.18f);
        }
    }

    @Test public void aSwipeHasTheSameReleaseSpeedAtDifferentSamplingRates(){
        float fast=0,slow=0;
        for(int n=0;n<12;n++)fast=MotionSpec.foilSpeed(fast,6,8);
        for(int n=0;n<6;n++)slow=MotionSpec.foilSpeed(slow,12,16);
        assertEquals(slow,fast,.0001f);
        assertTrue(fast>.70f && fast<.75f);
        assertEquals(fast,MotionSpec.foilSpeed(fast,200,0),0);
        assertTrue(MotionSpec.foilSpeed(fast,-500,70)<0);
        assertTrue(MotionSpec.foilSpeed(fast,0,120)<.01f);
    }

    @Test public void countersAndDelaysStayBoundedForEmptyAndVeryLargeLists(){
        assertEquals(1,MotionSpec.fraction(0,0),0);
        assertEquals(0,MotionSpec.fraction(-1,10),0);
        assertEquals(.75f,MotionSpec.fraction(3,4),0);
        assertEquals(1,MotionSpec.fraction(27,10),0);
        assertEquals(0,MotionSpec.stagger(0));
        assertTrue(MotionSpec.stagger(1)>0);
        assertEquals(64,MotionSpec.stagger(11222));
    }

    @Test public void semanticTokensAndManualClocksShareOnePolicy(){
        assertEquals(MotionSpec.FEEDBACK_MS,156);
        assertEquals(MotionSpec.CONTENT_MS,210);
        assertEquals(MotionSpec.PAGE_MS,280);
        assertEquals(0,MotionSpec.duration(280,0));
        assertEquals(140,MotionSpec.duration(280,.5f));
        assertEquals(2800,MotionSpec.duration(280,12));
        assertEquals(MotionSpec.stagger(3),MotionSpec.delay(3));
    }
}
