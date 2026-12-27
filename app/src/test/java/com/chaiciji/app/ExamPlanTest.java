package com.chaiciji.app;

import org.junit.Test;
import static org.junit.Assert.*;

public class ExamPlanTest {
    @Test public void onlyStudyDaysBeforeRevisionCountAndTheTargetStaysStableToday(){
        ExamPlan plan=ExamPlan.start(1,120,7,100);
        assertEquals(8,plan.target(100,100,0));
        assertEquals(8,plan.target(100,95,5));
        assertEquals(9,plan.target(101,99,0));
        assertEquals(20,plan.target(112,20,0));
        assertEquals(0,plan.target(113,20,0));
        assertEquals(0,plan.target(120,20,0));
        assertTrue(plan.active(120));
        assertFalse(plan.active(121));
    }
    @Test public void shortSchedulesKeepOneLearningDayAndAllowNoBuffer(){
        ExamPlan tomorrow=ExamPlan.start(2,201,7,200);
        assertEquals(0,tomorrow.reserve);
        assertEquals(1263,tomorrow.target(200,1263,0));
        assertEquals(0,tomorrow.target(201,1263,0));
        ExamPlan noBreak=ExamPlan.start(0,204,0,200);
        assertEquals(4,noBreak.target(200,13,0));
        assertEquals(2,noBreak.target(203,1,1));
        assertEquals(0,noBreak.target(202,0,0));
        assertThrows(IllegalArgumentException.class,()->ExamPlan.start(1,200,0,200));
        assertThrows(IllegalArgumentException.class,()->ExamPlan.start(1,205,-1,200));
        assertThrows(IllegalArgumentException.class,()->ExamPlan.start(3,205,0,200));
    }
}
