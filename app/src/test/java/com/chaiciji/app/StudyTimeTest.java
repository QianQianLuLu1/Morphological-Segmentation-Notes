package com.chaiciji.app;

import org.junit.Test;
import static org.junit.Assert.*;

public class StudyTimeTest {
    @Test public void roundOnlyOnceAfterCombiningRemainingTasks(){
        assertEquals(0,StudyTime.minutes(0,0));
        assertEquals(1,StudyTime.minutes(1,0));
        assertEquals(1,StudyTime.minutes(0,1));
        assertEquals(1,StudyTime.minutes(1,3));
        assertEquals(2,StudyTime.minutes(1,4));
        assertEquals(4,StudyTime.minutes(4,7));
    }

    @Test public void dueOnlyAndExamPlansUseTheFullRemainingCount(){
        assertEquals(1,StudyTime.minutes(0,6));
        assertEquals(2,StudyTime.minutes(0,7));
        assertEquals(5,StudyTime.minutes(10,0));
        assertEquals(2689,StudyTime.minutes(5377,0));
    }
    @Test public void interruptedRepeatedAndOutOfRangeTimingsAreIgnored(){
        StudyTime.Stopwatch timer=new StudyTime.Stopwatch();
        assertEquals(0,timer.finish(9_000));
        timer.begin(0);timer.cancel();
        assertEquals(0,timer.finish(9_000));
        timer.begin(2_000);assertEquals(0,timer.finish(3_999));
        timer.begin(2_000);assertEquals(2_000,timer.finish(4_000));
        assertEquals(0,timer.finish(4_500));
        timer.begin(5_000);assertEquals(120_000,timer.finish(125_000));
        timer.begin(5_000);assertEquals(0,timer.finish(125_001));
    }
    @Test public void independentMediansRequireFiveValidSamplesPerTypeAndBook(){
        StudyTime.History history=new StudyTime.History();
        for(int n:new int[]{120_000,1_999,2_000,5_000,6_000,120_001})history.add(7,true,n);
        for(int n:new int[]{4_000,6_000,3_000,2_000,5_000})history.add(7,false,n);
        assertEquals(new StudyTime.Pace(30_000,4_000,4,5),history.pace(7));
        assertEquals(new StudyTime.Pace(30_000,10_000,0,0),history.pace(0));
        history.add(7,true,8_000);
        assertEquals(6_000,history.pace(7).newMs());
        history.add(7,true,7_000);
        assertEquals(6_500,history.pace(7).newMs());
        assertEquals(1,history.pace(7).minutes(8,2));
        assertEquals(2,history.pace(7).minutes(8,3));
    }
    @Test public void budgetDeductsReviewsBeforeReservingUpToOneQuarter(){
        StudyTime.Pace defaults=new StudyTime.History().pace(0);
        assertEquals(new StudyTime.Suggestion(20,24,0),StudyTime.suggest(defaults,10,0,4,60,0,0));
        assertEquals(new StudyTime.Suggestion(12,16,25),StudyTime.suggest(defaults,10,12,4,60,9,10));
        assertEquals(new StudyTime.Suggestion(14,18,10),StudyTime.suggest(defaults,10,12,4,60,1,10));
        assertEquals(new StudyTime.Suggestion(0,4,0),StudyTime.suggest(defaults,1,7,4,60,0,0));
    }
    @Test public void budgetRespectsManualLimitBookEndAndPerBookMeasuredSpeed(){
        StudyTime.Pace measured=new StudyTime.Pace(20_000,15_000,10,8);
        assertEquals(6,StudyTime.suggest(measured,3,4,0,20,0,10).extra());
        assertEquals(2,StudyTime.suggest(measured,3,4,0,2,0,10).extra());
        assertEquals(new StudyTime.Suggestion(1,999,0),StudyTime.suggest(measured,3,4,998,20,0,10));
        assertEquals(0,StudyTime.suggest(measured,3,4,999,20,0,10).extra());
        assertThrows(IllegalArgumentException.class,()->StudyTime.suggest(measured,0,0,0,1,0,0));
        assertThrows(IllegalArgumentException.class,()->StudyTime.suggest(measured,1441,0,0,1,0,0));
    }
}
