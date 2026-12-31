package com.chaiciji.app;

import org.junit.Test;
import static org.junit.Assert.*;

public class FollowUpTest {
    @Test public void onlyFirstEligibleAnswerInThirtyLocalDatesCounts(){
        Statistics.FollowUp results=new Statistics.FollowUp(100);
        results.accept(0,1,30,70,true);   // too old
        results.accept(0,1,30,71,false);  // oldest included date
        results.accept(0,1,30,100,true);  // retry
        results.accept(0,2,93,99,false);  // six days after first learning
        results.accept(0,2,93,100,true);
        results.accept(0,3,94,101,true);  // future
        assertEquals(2,results.tested());
        assertEquals(1,results.right);
    }

    @Test public void scopeUsesBookAndSignedCardRatherThanSpelling(){
        Statistics.FollowUp results=new Statistics.FollowUp(12);
        results.accept(0,4773,1,12,true);
        results.accept(0,4774,1,12,false);
        results.accept(1,4773,1,12,true);
        results.accept(5,-3,1,12,false);
        results.accept(5,-3,1,12,true);
        results.accept(6,-4,1,12,true);
        assertEquals(5,results.tested());
        assertEquals(3,results.right);
    }
}
