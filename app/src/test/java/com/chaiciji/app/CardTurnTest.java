package com.chaiciji.app;

import org.junit.Test;
import static org.junit.Assert.*;

public final class CardTurnTest {
    @Test public void deckCaptionAndActionsAppearInOrderEvenWithSkippedFrames(){
        for(boolean first:new boolean[]{true,false})for(int tier=0;tier<=3;tier++){
            CardTurn turn=new CardTurn(first,tier);
            turn.sample(0);
            if(!first){
                assertTrue(turn.scale>.9f);
                assertEquals(0,turn.alpha,0);
            }
            turn.sample(.5f);
            assertEquals(0,turn.deck+turn.caption+turn.actions,0);
            turn.sample(.74f);
            assertTrue(turn.front && turn.deck>0);
            assertEquals(0,turn.caption+turn.actions,0);
            turn.sample(.78f);
            assertTrue(turn.caption>0 && turn.actions==0);
            turn.sample(.89f);
            assertTrue(turn.actions>0 && turn.caption<1);
            turn.sample(1);
            assertEquals(1,turn.deck,0);
            assertEquals(1,turn.caption,0);
            assertEquals(1,turn.actions,0);
        }
    }

    @Test public void theFirstBackIsSolidAndKeepsItsSizeUntilItClearsTheMouth(){
        for(int tier=0;tier<4;tier++){
            CardTurn turn=new CardTurn(true,tier);
            turn.sample(0);
            float inside=turn.scale;
            for(int i=0;i<=25;i++){
                turn.sample(i/100f);
                assertEquals("The torn edge reveals the back, never a fade",1,turn.alpha,0);
                assertEquals("No growth through the sides",inside,turn.scale,.0001f);
                assertEquals(0,turn.rotationY,0);
                assertFalse(turn.front);
            }
            assertEquals(1,turn.extraction,0);
            assertEquals(0,turn.release,0);
            assertTrue("The card clears the seam before the foil fades",turn.foilMs<310);
            turn.sample(.49f);
            assertEquals("Back on the original flight path",1,turn.release,.0001f);
            turn.sample(.55f);
            assertFalse(turn.front);
            turn.sample(.57f);
            assertTrue(turn.front);
        }
    }

    @Test public void eachRevealTurnsOnceAndSettlesOnAFlatReadableFace(){
        for(boolean first:new boolean[]{true,false})for(int tier=0;tier<4;tier++){
            CardTurn turn=new CardTurn(first,tier);
            assertEquals(first?896+28*tier:716+26*tier,turn.duration);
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
