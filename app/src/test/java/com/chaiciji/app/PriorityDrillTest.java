package com.chaiciji.app;

import java.util.*;
import org.junit.Test;
import static com.chaiciji.app.Rules.Card;
import static com.chaiciji.app.PriorityDrill.Reason.*;
import static org.junit.Assert.*;

public class PriorityDrillTest {
    private WeakWords.Entry weak(int book,int id,int reason,long at){
        WeakWords.Entry e=new WeakWords.Entry(book,-1,id);
        e.reason=reason;e.at=at;
        return e;
    }
    private Card word(int id,String spell){
        return WordIndex.entry(id,spell,"可用释义",List.of());
    }

    @Test public void aRepeatedMissRanksBelowMasteryButAboveNewerOneOffErrors(){
        WeakWords.Entry mixed=weak(1,2,WeakWords.INCORRECT,10);
        mixed.forgotten=1;mixed.errors=1;
        WeakWords.Entry twice=weak(1,3,WeakWords.FORGOT,20);
        twice.forgotten=2;
        WeakWords.Entry fuzzy=weak(1,4,WeakWords.FUZZY,40);
        fuzzy.errors=3;
        WeakWords.Entry cleared=weak(1,5,WeakWords.CLEARED,50);
        cleared.errors=2;
        List<PriorityDrill.Pick> picks=PriorityDrill.select(1,
                List.of(new Mastery.Entry(1,-1,1,false,1,2)),
                List.of(mixed,twice,fuzzy,cleared,weak(1,6,WeakWords.INCORRECT,30),
                        weak(1,7,WeakWords.FORGOT,60)),Map.of(2,99L),
                id->word(id,id==7?"term2":"term"+id));
        assertArrayEquals(new int[]{1,3,2,6,4},picks.stream().mapToInt(p->p.word().id).toArray());
        assertArrayEquals(new Object[]{MASTERED,REPEATED,REPEATED,MISSED,FUZZY},
                picks.stream().map(PriorityDrill.Pick::reason).toArray());
        assertEquals("其中 2 个词近 7 天答错或忘记至少 2 次",PriorityDrill.summary(picks.subList(1,5)));
    }

    @Test public void combiningModesAddsDisplayCountsButUsesTheRankOfOneMode(){
        WeakWords.Entry easy=new WeakWords.Entry(0,0,1),medium=new WeakWords.Entry(0,1,1);
        easy.reason=WeakWords.INCORRECT;easy.errors=1;easy.at=100;
        medium.reason=WeakWords.FORGOT;medium.forgotten=1;medium.at=200;
        WeakWords.Entry pair=WeakWords.combine(easy,medium);
        assertEquals(1,pair.errors);
        assertEquals(1,pair.forgotten);
        assertEquals(1,pair.mode);
        assertEquals(Rules.ReviewOrder.MISSED,pair.order());
        WeakWords.Entry hard=new WeakWords.Entry(0,2,1);
        hard.reason=WeakWords.INCORRECT;hard.errors=2;hard.at=50;
        for(WeakWords.Entry all:List.of(WeakWords.combine(pair,hard),
                WeakWords.combine(easy,WeakWords.combine(hard,medium)))){
            assertEquals(2,all.mode);
            assertEquals(50,all.at);
            assertEquals(3,all.errors);
            assertEquals(1,all.forgotten);
            assertEquals(Rules.ReviewOrder.REPEATED,all.order());
        }
    }

    @Test public void ranksBySignalThenTimeThenCardWithoutCountingTheSameSpellingTwice(){
        List<Mastery.Entry> missed=List.of(new Mastery.Entry(1,-1,1,false,1,2),
                new Mastery.Entry(0,1,7,false,900,3),new Mastery.Entry(1,-1,8,true,800,4));
        List<WeakWords.Entry> weak=List.of(
                weak(1,3,WeakWords.FORGOT,3),weak(1,2,WeakWords.INCORRECT,3),
                weak(1,1,WeakWords.FORGOT,4),weak(1,4,WeakWords.FUZZY,6),
                weak(1,5,WeakWords.INCORRECT,5),weak(2,9,WeakWords.FORGOT,700),
                weak(1,10,WeakWords.CLEARED,900));
        Map<Integer,Long> mistakes=Map.of(2,99L,6,80L,11,75L);
        List<PriorityDrill.Pick> selected=PriorityDrill.select(1,missed,weak,mistakes,
                id->word(id,id==5?"term1":"term"+id));
        assertEquals(Drill.SIZE,selected.size());
        assertArrayEquals(new int[]{1,2,3,4,6},selected.stream().mapToInt(p->p.word().id).toArray());
        assertArrayEquals(new Object[]{MASTERED,MISSED,MISSED,FUZZY,MISTAKE},
                selected.stream().map(PriorityDrill.Pick::reason).toArray());
        assertEquals("其中 1 个词自评已掌握，近期实测答错",PriorityDrill.summary(selected));
        assertEquals("其中 2 个词近期答错或忘记",PriorityDrill.summary(selected.subList(1,5)));
        assertEquals("1 个词近期自评模糊",PriorityDrill.summary(selected.subList(3,4)));
        assertEquals("",PriorityDrill.summary(List.of()));
    }

    @Test public void skipsMissingCardsAndUnusableCustomPromptsAndPrioritizesNewerMistakes(){
        Map<Integer,Card> terms=Map.of(-1,WordIndex.entry(-1,"stone","stone!",List.of()),
                -2,word(-2,"sky"),-3,word(-3,"ocean"),-4,word(-4,"tree"));
        List<PriorityDrill.Pick> selected=PriorityDrill.select(5,List.of(),
                List.of(weak(5,-1,WeakWords.INCORRECT,12),weak(5,-5,WeakWords.FORGOT,14)),
                Map.of(-2,2L,-3,1L,-4,2L),terms::get);
        assertArrayEquals(new int[]{-4,-2,-3},selected.stream().mapToInt(p->p.word().id).toArray());
        assertEquals("3 个词来自错词本",PriorityDrill.summary(selected));
        assertTrue(PriorityDrill.select(5,List.of(),List.of(),Map.of(-1,99L),terms::get).isEmpty());
    }
}
