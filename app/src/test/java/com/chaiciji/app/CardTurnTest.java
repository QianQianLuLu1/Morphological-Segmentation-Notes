package com.chaiciji.app;

import org.junit.Test;
import static org.junit.Assert.*;

public final class CardTurnTest {
    @Test public void eachRevealTurnsOnceAndSettlesOnAFlatReadableFace(){
        for(boolean first:new boolean[]{true,false})for(int tier=0;tier<4;tier++){
            CardTurn turn=new CardTurn(first,tier);
            assertTrue(turn.duration>=700 && turn.duration<=980);
            int fronts=0;
            boolean front=false;
            for(int i=0;i<=240;i++){
                turn.sample(i/240f);
                if(!front && turn.front)fronts++;
                front=turn.front;
                assertTrue("A face never shows its mirrored side",Math.abs(turn.rotationY)<=90);
                assertTrue(turn.scale>0 && turn.scale<=1.025f);
                assertTrue(turn.alpha>=0 && turn.alpha<=1);
                if(!turn.front)assertEquals(0,turn.actions,0);
            }
            assertTrue(front);
            assertEquals(1,fronts);
            assertEquals(1,turn.alpha,0);
            assertEquals(1,turn.actions,0);
            assertEquals(1,turn.scale,0);
            assertEquals(0,turn.rotationY,0);
            assertEquals(0,turn.rotation,0);
            assertEquals(0,turn.y,0);
        }
    }
}
