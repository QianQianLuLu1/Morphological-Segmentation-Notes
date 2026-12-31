package com.chaiciji.app;

import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;
import static com.chaiciji.app.Rules.*;
import static com.chaiciji.app.Store.*;

public class CrossBookTest {
    private static Card card(int id,String word,int level,int frequency){
        return new Card(id,word,word,"","测试释义","",level,0,"","","","","",true,"",
                List.of(),null,new Frequency(frequency,0,0,0));
    }
    private static State sample(){
        List<Card> cards=List.of(card(1,"tear",4,16),card(2,"tear",4,12),
                card(3,"learn",6,0),card(4,"far",4,12));
        // The CET queue only needs its catalog and the supplied mastery history.
        State s=new State(new Catalog(cards,"sample"),new int[]{0,1,1,1,1},null);
        for(Card c:cards)s.modes.get(0).put(c.id,new Progress(c.id,0,0,0));
        s.mastery.record(1,-1,1,true,100,1,2,0);
        return s;
    }
    @Test public void sameSpellingIsNotTheSameSenseAndFrequencyStillHasPriority(){
        State s=sample();
        assertEquals(1,s.mastery.confirmingBook(0,1));
        assertEquals(-1,s.mastery.confirmingBook(0,2));
        assertEquals(1,Today.next(s,0,0).word.id);
        assertEquals(1,s.next(0,true,0).id);
        assertEquals(2,Today.next(s,0,0,0,s.mastery).word.id);
        assertEquals(2,s.next(0,true,0,s.mastery).id);
        assertEquals(1,Today.next(s,0,0,1,s.mastery).word.id);
        s.mastery.record(1,-1,1,false,101,2,2,0);
        assertEquals(1,Today.next(s,0,0,0,s.mastery).word.id);
        assertEquals(0,s.learning.fresh);
        assertTrue(s.learning.words.isEmpty());
    }
    @Test public void familiarWordsStayAvailableAndPinsAndReviewsComeFirst(){
        State s=sample();
        for(int id=2;id<=4;id++)s.mastery.record(2,-1,id,true,100,id,2,0);
        assertEquals(1,Today.next(s,0,0,0,s.mastery).word.id);
        assertEquals(1,s.next(0,true,0,s.mastery).id);
        s.album(0).queued.put(4,new Priority.Request(0,10));
        assertEquals(4,Today.next(s,0,0,1,s.mastery).word.id);
        assertEquals(4,s.next(0,true,0,s.mastery).id);
        s.modes.get(2).put(3,new Progress(3,1,0,5));
        assertEquals(3,Today.next(s,0,5,1,s.mastery).word.id);
        assertEquals(3,s.next(2,false,5,s.mastery).id);
    }
    @Test public void countsRespectScopePrioritiesHiddenSlotsAndCurrentBookProgress(){
        State s=sample();
        for(int id=2;id<=4;id++)s.mastery.record(2,-1,id,true,100,id,2,0);
        s.active=new Pack(1,0,0,1,0,new int[]{4});
        s.learning.plan=new ExamPlan(1,s.learning.date+30,7);
        assertEquals(2,Today.familiarCount(s,0));
        s.album(0).queued.put(1,new Priority.Request(0,10));
        assertEquals(1,Today.familiarCount(s,0));
        s.learning.words.put(2,new Learning.Word(0,1,0,0,0,false,0));
        assertEquals(0,Today.familiarCount(s,0));
        assertEquals(0,Today.familiarCount(s,Books.FIRST_CUSTOM));
        s.learning.plan=new ExamPlan(2,s.learning.date+30,7);
        assertEquals(3,Today.next(s,0,0,1,s.mastery).word.id);
    }
    @Test public void automaticPacksOnlyMoveConfirmedWordsBehindTheirFrequencyPeers(){
        State s=sample();
        s.mastery.record(1,-1,2,true,100,2,2,0);
        for(int seed=0;seed<8;seed++){
            List<Card> cards=new ArrayList<>(Arrays.asList(s.cards));
            List<int[]> packs=Today.packs(cards,4,new Random(seed),1,s.mastery);
            assertArrayEquals(new int[]{1,4,2,3},packs.stream().flatMapToInt(Arrays::stream).toArray());
            List<int[]> unknown=Today.packs(cards,2,new Random(seed),0,s.mastery);
            int[] first=unknown.stream().flatMapToInt(Arrays::stream).sorted().toArray();
            assertArrayEquals(new int[]{3,4},first);
        }
    }
}
