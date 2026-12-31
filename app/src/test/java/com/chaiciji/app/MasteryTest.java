package com.chaiciji.app;

import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;
import static com.chaiciji.app.Rules.*;
import static com.chaiciji.app.Statistics.*;

public class MasteryTest {
    @Test public void noSampleIsDifferentFromAllMissedAndConfirmationIsRelativeToAllLearnedWords(){
        Mastery m=new Mastery();
        int book=Books.FIRST_CUSTOM;
        assertEquals("暂无实测",m.summary(book,-1,0).confirmedLabel(0));
        assertEquals("暂无实测",m.summary(book,-1,2).confirmedLabel(9));
        assertEquals("自评掌握",m.cardLabel(book,-8));
        m.record(book,-1,-8,false,200,1,2,0);
        Mastery.Summary missed=m.summary(book,-1,2);
        assertEquals(1,missed.tested());assertEquals(1,missed.untested);
        assertEquals("0 / 9",missed.confirmedLabel(9));
        assertEquals("建议巩固",m.cardLabel(book,-8));
        m.record(book,-1,-8,true,300,2,2,0);
        Mastery.Summary confirmed=m.summary(book,-1,2);
        assertEquals("1 / 9",confirmed.confirmedLabel(9));
        assertEquals("实测确认",m.cardLabel(book,-8));
        assertEquals(1,confirmed.tested());assertEquals(1,confirmed.untested);
        assertEquals("暂无实测",m.summary(CET,-1,1).confirmedLabel(4));
    }
    @Test public void lastSubmittedAnswerWinsEvenWhenRowsArriveOutOfOrder(){
        Mastery m=new Mastery();
        m.record(CET,1,32,true,501,8,2,2);
        m.record(CET,1,32,false,501,9,2,2);
        m.record(CET,1,32,true,498,10,2,2);
        m.record(CET,1,76,true,502,11,3,3);
        m.record(CET,1,85,false,510,12,1,1);
        Mastery.Summary result=m.summary(CET,1,3);
        assertEquals(1,result.right);
        assertEquals(1,result.missed.size());
        assertEquals(32,result.missed.get(0).card);
        assertEquals(1,result.untested);
        m.record(CET,1,32,true,505,13,2,2);
        assertTrue(m.missed(CET,1).isEmpty());
        assertEquals(2,m.summary(CET,1,3).right);
    }
    @Test public void modeAndCombinedStreaksQualifyIndependentlyAndBooksKeepTheirOwnAnswer(){
        Mastery m=new Mastery();
        m.record(CET,0,1,false,10,1,3,2);
        m.record(CET,1,1,true,11,2,3,1);
        m.record(CET,2,2,false,12,3,0,3);
        m.record(3,-1,1,false,13,1,2,0);
        m.record(4,-1,1,true,14,2,2,0);
        m.record(6,-1,-18,false,15,3,2,0);
        assertEquals(1,m.missed(CET,0).size());
        assertEquals(0,m.summary(CET,1,0).right);
        assertEquals(2,m.missed(CET,2).get(0).card);
        assertEquals(1,m.summary(CET,-1,1).right);
        assertTrue(m.missed(CET,-1).isEmpty());
        assertEquals(1,m.missed(3,-1).size());
        Mastery.Summary all=m.summary(ALL_BOOKS,-1,5);
        assertEquals(2,all.right);
        assertEquals(1,all.untested);
        assertEquals(2,all.missed.size());
        assertEquals(2,m.missedCount(ALL_BOOKS));
        assertEquals(-18,all.missed.get(0).card);
        assertEquals(3,all.missed.get(1).book);
    }
    @Test public void onlyTheLatestConfirmedAnswerInAnotherBuiltInBookCounts(){
        Mastery m=new Mastery();
        m.record(CET,0,41,true,1,1,2,2);
        assertFalse(m.confirmedElsewhere(CET,41));
        assertTrue(m.confirmedElsewhere(1,41));
        assertFalse(m.confirmedElsewhere(1,42));
        assertFalse(m.confirmedElsewhere(Books.FIRST_CUSTOM,41));
        m.record(CET,1,41,false,2,2,2,2);
        assertFalse(m.confirmedElsewhere(1,41));
        assertEquals(1,m.missedCount(CET));
        m.record(Books.FIRST_CUSTOM,-1,41,true,3,1,2,0);
        assertFalse(m.confirmedElsewhere(1,41));
        m.record(4,-1,41,true,4,1,2,0);
        assertTrue(m.confirmedElsewhere(CET,41));
        assertFalse(m.confirmedElsewhere(4,41));
        assertEquals(1,m.missedCount(CET));
    }
    private Card voiced(int id,String word){
        return WordIndex.entry(id,word,"测试释义",List.of(new Reading(1,"",true,word,word,null,null)));
    }
    @Test public void samplingTestsOnlyUnansweredMasteredWordsInTheRequestedScope(){
        Mastery m=new Mastery();
        Card a=voiced(1,"red"),b=voiced(2,"green"),c=voiced(3,"blue");
        m.record(CET,0,a.id,true,1,1,2,2);
        m.record(CET,1,b.id,false,2,2,2,2);
        List<Card> words=List.of(a,b,c);
        Mastery.Pool combined=m.pool(CET,-1),advanced=m.pool(CET,1),other=m.pool(1,-1);
        for(Mastery.Pool pool:List.of(combined,advanced,other)){
            pool.include(a,2);pool.include(b,3);pool.include(c,1);
        }
        assertFalse(combined.preferredTo(null));
        assertTrue(combined.draw(words,new Random(0)).isEmpty());
        List<Quiz.Question> picks=advanced.draw(words,new Random(1));
        assertEquals(1,picks.size());
        assertSame(a,picks.get(0).word);
        assertEquals(Quiz.SPELL,picks.get(0).kind);
        assertEquals(2,other.draw(words,new Random(0)).size());
        assertTrue(other.preferredTo(advanced));
    }
    @Test public void selectionCountsDistinctPlayableSpellingsAndBreaksTiesByBookId(){
        Mastery m=new Mastery();
        Mastery.Pool cet=m.pool(CET,-1),exam=m.pool(2,-1),later=m.pool(4,-1);
        cet.include(voiced(1,"red"),2);
        exam.include(voiced(2,"tear"),2);exam.include(voiced(3,"tear"),2);
        later.include(voiced(4,"word"),2);later.include(voiced(5,"work"),2);
        assertTrue(cet.preferredTo(exam));
        assertFalse(exam.preferredTo(cet));
        assertTrue(later.preferredTo(exam));
        exam.include(voiced(6,"away"),3);
        assertTrue(exam.preferredTo(later));
    }
    @Test public void fiveUniqueTargetsWithNoVoiceUseBookTextAndSkipEmptyDefinitions(){
        Mastery m=new Mastery();
        int book=Books.FIRST_CUSTOM;
        m.record(book,-1,-2,false,100,1,2,0);
        Mastery.Pool pool=m.pool(book,-1);
        List<Card> words=new ArrayList<>();
        words.add(WordIndex.entry(-1,"red","Red!",List.of()));
        words.add(WordIndex.entry(-2,"green","测试释义",List.of()));
        words.add(WordIndex.entry(-3,"blue","测试释义",List.of()));
        words.add(WordIndex.entry(-4,"blue","测试释义",List.of()));
        for(String word:List.of("yellow","black","white","orange","pink"))
            words.add(WordIndex.entry(-words.size()-1,word,"测试释义",List.of()));
        for(Card word:words)pool.include(word,2);
        for(int seed=0;seed<10;seed++){
            List<Quiz.Question> questions=pool.draw(words,new Random(seed));
            assertEquals(5,questions.size());
            Set<String> spellings=new HashSet<>();
            for(Quiz.Question q:questions){
                assertTrue(q.word.id< -2);
                assertEquals(Books.TEXT,q.kind);
                assertTrue(spellings.add(q.word.spell));
            }
        }
    }
}
