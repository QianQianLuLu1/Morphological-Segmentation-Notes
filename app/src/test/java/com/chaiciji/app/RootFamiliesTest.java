package com.chaiciji.app;

import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;
import static com.chaiciji.app.Rules.*;

public class RootFamiliesTest {
    private Card card(int id,String word,String parts,String types,String glosses){
        return new Card(id,word,word,"","测试义项","",4,0,"","","","","",true,"",List.of(),
                new Morphology(parts,types,glosses,"测试提示"));
    }
    private final Card first=card(1,"attract","at-|tract","前缀|词根","向|拉");
    private final Card second=card(2,"contract","con-|tract","前缀|词根","共同|拉、牵引");
    private final Card otherSense=card(3,"contract","con-|tract","前缀|词根","共同|拉");
    private final Card third=card(4,"extract","ex-|tract","前缀|词根","外|拉");
    private final Card fourth=card(5,"distract","dis-|tract","前缀|词根","分开|拉");
    private final List<Card> cards=List.of(first,second,otherSense,third,fourth);
    private RootFamilies.Group family(Rewards rewards){
        return RootFamilies.groups(cards,rewards,"词根","",true).get(0);
    }
    @Test public void fewerThanThreeSpellingsStayInTopicsButDoNotQualifyAsFamilies(){
        List<Card> small=cards.subList(0,3);
        Rewards rewards=new Rewards();
        assertTrue(RootFamilies.groups(small,rewards,"词根","",true).isEmpty());
        RootFamilies.Group normal=RootFamilies.groups(small,rewards,"词根","  TRACT  ",false).get(0);
        assertFalse(normal.family());
        assertEquals(small,normal.cards);
        assertEquals("拉、牵引",normal.title());
        assertEquals("attract   ·   contract",normal.examples());
        assertEquals(1,RootFamilies.groups(cards,rewards,"词根","牵引",true).size());
        assertEquals(1,RootFamilies.groups(cards,rewards,"词根","extract",true).size());
        assertTrue(RootFamilies.groups(cards,rewards,"词根","missing",true).isEmpty());
    }
    @Test public void goldBelongsToOneBookAndSpellingAndOnlyThreeSlotsCanLight(){
        Rewards book=new Rewards();
        book.observe(1,1,1,0,2);
        book.observe(2,1,2,2,2);
        book.observe(3,1,2,2,2);
        RootFamilies.Group group=family(book);
        assertEquals(1,group.slots());
        assertFalse(group.lit());
        assertEquals(List.of(first,third,fourth),group.pending());
        assertEquals(cards,group.cards);
        book.observe(4,1,2,2,2);
        assertEquals(2,family(book).slots());
        book.observe(5,1,2,2,2);
        assertTrue(family(book).lit());
        assertEquals(0,family(new Rewards()).slots());
        Rewards all=new Rewards();
        for(Card c:cards)all.observe(c.id,1,2,2,2);
        assertEquals(3,family(all).slots());
        assertTrue(family(all).pending().isEmpty());
    }
    @Test public void repeatedRootsCountOnceAndOnlyTheRootTypeFormsFamilies(){
        Card repeated=card(6,"tracttract","tract|tract","词根|词根","拉|牵引");
        List<Card> source=List.of(repeated,first,second,otherSense);
        Rewards book=new Rewards();
        book.observe(otherSense.id,1,2,2,2);
        RootFamilies.Group group=RootFamilies.groups(source,book,"词根","",true).get(0);
        assertEquals(source,group.cards);
        assertTrue(group.counted(second));
        assertEquals(List.of(repeated,first),group.pending());
        List<Card> prefixes=List.of(second,card(7,"connect","con-|nect","前缀|词根","共同|连接"),
                card(8,"conform","con-|form","前缀|词根","共同|形状"));
        assertTrue(RootFamilies.groups(prefixes,book,"前缀","",true).isEmpty());
        assertEquals(3,RootFamilies.groups(prefixes,book,"前缀","",false).get(0).cards.size());
    }
}
