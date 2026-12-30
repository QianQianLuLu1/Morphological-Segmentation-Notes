package com.chaiciji.app;

import org.junit.Test;
import static org.junit.Assert.*;
import java.util.*;
import static com.chaiciji.app.Rules.*;

public class RulesTest {
    @Test public void reviewRankNeverChangesEligibilityOrTheNextInterval(){
        Progress old=new Progress(1,1,1,100);
        Progress pinned=old.ordered(ReviewOrder.MANUAL);
        assertFalse(pinned.dueBefore(null,99));
        assertFalse(new Progress(2,0,0,0).ordered(ReviewOrder.MANUAL).dueBefore(null,100));
        assertTrue(pinned.dueBefore(old,100));
        assertFalse(old.dueBefore(old,100));
        assertFalse(new Progress(2,1,1,101).dueBefore(old,101));
        for(ReviewOrder order:ReviewOrder.values()){
            for(int grade=0;grade<3;grade++){
                Progress expected=rate(old,1,grade,200),actual=rate(old.ordered(order),1,grade,200);
                assertEquals(expected.due,actual.due);
                assertEquals(expected.streak,actual.streak);
                assertEquals(expected.reviews,actual.reviews);
                assertEquals(ReviewOrder.NORMAL,actual.order);
            }
        }
    }
    private Card fake(int id,String spell,int level) {
        return new Card(id,spell,spell,"","","",level,id%4,"","","","","");
    }
    @Test public void fivePacksPreferUncollectedAndNeverRepeatSpelling() {
        Card[] fake=new Card[150];
        for(int i=0;i<fake.length;i++)fake[i]=fake(i+1,"word"+i/2, i%3==0?6:4);
        Random rng=new Random(7);
        for(int iter=0;iter<15000;iter++){
            int pool=iter%3;
            int[] copies=new int[fake.length+1];
            int unfound=iter%40;
            Set<String> available=new HashSet<>();
            for(Card c:fake) {
                copies[c.id]=c.id<=unfound?0:2;
                if(copies[c.id]==0 && matches(c,pool,0,0,0)) available.add(c.spell);
            }
            Set<String> used=new HashSet<>();
            int fresh=0;
            for(int id:draw(fake,copies,pool,5,rng)){
                Card c=fake[id-1];
                assertTrue(matches(c,pool,0,0,copies[id]));
                assertTrue(used.add(c.spell));
                if(copies[id]==0) fresh++;
            }
            assertEquals(Math.min(5,available.size()),fresh);
            assertEquals(5,used.size());
        }
    }
    @Test public void displayChoiceHandlesVeryFastPhones(){
        float[][] sets={{60},{60,144},{165,144,60},{90,60,144},{144,90,120},{60,119.88f,144},{60,89.91f}};
        float[] expected={0,144,144,90,120,119.88f,89.91f};
        for(int i=0;i<sets.length;i++){
            float chosen=0;
            for(float rate:sets[i])if(betterRate(chosen,rate))chosen=rate;
            assertEquals(expected[i],chosen,.001);
        }
    }
    @Test public void filtersIntersect(){
        Card c=fake(3,"wind",6);
        assertTrue(matches(c,2,4,1,1));
        assertTrue(matches(c,0,0,2,0));
        assertFalse(matches(c,1,0,0,1));
        assertFalse(matches(c,2,3,1,1));
        assertFalse(matches(c,2,4,2,1));
    }
    @Test public void dueTimesStreakResetAndCap(){
        int[][] minutes={{5,120,1440},{15,360,4320},{30,720,10080}};
        for(int m=0;m<3;m++){
            Progress p=new Progress(5,0,0,0);
            for(int g=0;g<3;g++) assertEquals(37+minutes[m][g]*60000L,rate(p,m,g,37).due);
            Progress q=rate(p,m,2,0);
            assertEquals(2*q.due,rate(q,m,2,0).due);
            for(int i=0;i<150;i++)q=rate(q,m,2,0);
            assertEquals(60*DAY,q.due);
            assertEquals(0,rate(q,m,0,0).streak);
            assertEquals(0,rate(q,m,1,0).streak);
        }
    }
}
