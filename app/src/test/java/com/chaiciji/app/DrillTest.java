package com.chaiciji.app;

import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;
import static com.chaiciji.app.Rules.*;

public class DrillTest {
    private Card card(int id,String word,String parts,String types){
        Morphology m=parts==null?null:new Morphology(parts,types,"再次|使用","用过一次再用一次。");
        return new Card(id,word,word,"","v. 再次使用","",4,0,"","","","","",true,"",List.of(),m);
    }
    private final Card reuse=card(1,"reuse","re-|use","前缀|基础词");
    private final Card replay=card(2,"replay","re-|play","前缀|基础词");

    @Test public void prefersLearnedBreakdownsThenFillsFiveDifferentSpellingsFromTheBook(){
        Card duplicate=card(3,"reuse","re-|use","前缀|基础词");
        List<Card> pool=new ArrayList<>(List.of(duplicate,card(4,"word",null,null),replay,reuse));
        for(String base:List.of("turn","make","place","fill","start","build"))
            pool.add(card(pool.size()+1,"re"+base,"re-|"+base,"前缀|基础词"));
        for(int seed=0;seed<12;seed++){
            List<Card> selected=Drill.pick(pool,Set.of(1,2,4),new Random(seed));
            assertEquals(5,selected.size());
            assertTrue(selected.subList(0,2).containsAll(List.of(reuse,replay)));
            assertFalse(selected.contains(duplicate));
            Set<String> spells=new HashSet<>();
            for(Card c:selected){assertNotNull(c.morphology);assertTrue(spells.add(c.spell));}
        }
        assertEquals(List.of(reuse),Drill.pick(List.of(reuse),Set.of(),new Random(1)));
        assertTrue(Drill.pick(List.of(pool.get(1)),Set.of(4),new Random(1)).isEmpty());
    }
    @Test public void usesWholePartsWithOneExtraTileAndSupportsUndoResetAndRestoration(){
        for(int seed=0;seed<30;seed++){
            Drill.Puzzle p=new Drill.Puzzle(reuse,List.of(reuse,replay),seed);
            assertEquals(3,p.tiles.size());
            assertTrue(p.tiles.containsAll(List.of("re-","use","play")));
            assertFalse(p.tiles.subList(0,2).equals(List.of("re-","use")));
            assertTrue(p.take(p.tiles.indexOf("re-")));
            assertFalse(p.take(p.tiles.indexOf("re-")));
            assertTrue(p.take(p.tiles.indexOf("play")));
            assertFalse(p.take(p.tiles.indexOf("use")));
            assertEquals("replay",p.spelling());
            p.undo();
            Drill.Puzzle rotated=new Drill.Puzzle(reuse,List.of(reuse,replay),seed);
            assertEquals(p.tiles,rotated.tiles);
            for(int position:p.selection())assertTrue(rotated.take(position));
            assertFalse(rotated.full());
            assertTrue(rotated.take(p.tiles.indexOf("use")));
            assertTrue(rotated.full());
            assertEquals("reuse",rotated.spelling());
            rotated.reset();
            assertEquals("",rotated.spelling());
        }
    }
    @Test public void repeatedPartsRemainSeparateAndADistractorNeverDuplicatesTheLetters(){
        Card c=card(8,"pompom","pom|pom","构词成分|构词成分");
        Drill.Puzzle p=new Drill.Puzzle(c,List.of(c),7);
        assertEquals(3,p.tiles.size());
        assertTrue(p.take(p.tiles.indexOf("pom")));
        assertTrue(p.take(p.tiles.lastIndexOf("pom")));
        assertEquals("pompom",p.spelling());
    }
    @Test public void sameSpellingIsDeferredWithoutLosingAnotherBookOrSense(){
        List<List<String>> groups=Drill.groups(List.of("a1","a2","a3","b","c","d","e","f"),s->s.substring(0,1));
        assertEquals(List.of(List.of("a1","b","c","d","e"),List.of("a2","f"),List.of("a3")),groups);
    }
    @Test public void reviewUsesSourceBookAndOnlyUndoesEntriesCreatedByThisAction(){
        ReviewBatch batch=new ReviewBatch();
        batch.include(0,6);batch.include(1,6);batch.include(0,6);
        batch.include(4,100012);batch.include(5,-1);batch.include(5,-1);
        batch.include(5,1);batch.include(0,-1);batch.include(1,0);batch.include(-1,6);
        ReviewBatch.Word cet=new ReviewBatch.Word(0,6),exam=new ReviewBatch.Word(1,6);
        ReviewBatch.Word other=new ReviewBatch.Word(4,100012),custom=new ReviewBatch.Word(5,-1);
        Map<ReviewBatch.Word,Long> queue=new HashMap<>();
        queue.put(cet,90L);
        assertEquals(List.of(exam,other,custom),batch.available(queue::get));
        batch.plan(queue::get,100L);
        queue.put(exam,100L);queue.put(other,100L);queue.put(custom,100L);
        assertTrue(batch.available(queue::get).isEmpty());
        assertEquals(List.of(exam,other,custom),batch.added(queue::get));
        queue.put(other,101L); // removed and independently added again
        assertEquals(List.of(exam,custom),batch.added(queue::get));
        queue.remove(custom); // consumed by a submitted rating
        assertEquals(List.of(exam),batch.added(queue::get));
        queue.remove(exam);
        assertTrue(batch.added(queue::get).isEmpty());
    }
}
