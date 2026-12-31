package com.chaiciji.app;

import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;
import static com.chaiciji.app.Rules.*;

public class QuizTest {
    private Card card(int id,String word,String chinese,String aliases){
        return new Card(id,word,word,"","n. "+chinese,"",4,0,aliases,"","","","",true,"",
                Collections.singletonList(new Reading(0,"",true,id<3?"eə":word,word,null,null)));
    }
    @Test public void acceptsSpellingVariantsButNotRelatedDifferentWords(){
        assertTrue(Quiz.accepts(card(1,"color","颜色","colour")," CoLoUr "));
        assertTrue(Quiz.accepts(card(1,"résumé","简历",""),"resume"));
        assertTrue(Quiz.accepts(card(1,"ice cream","冰激凌",""),"Ice  cream"));
        assertFalse(Quiz.accepts(card(1,"bicycle","自行车","bike"),"bike"));
        assertFalse(Quiz.accepts(card(1,"barbecue","烧烤","BBQ"),"BBQ"));
        assertTrue(Quiz.accepts(card(1,"kilogram","千克","kilogramme / kilo"),"kilogramme"));
        assertFalse(Quiz.accepts(card(1,"kilogram","千克","kilogramme / kilo"),"kilo"));
        assertFalse(Quiz.accepts(card(1,"prince","王子","princess"),"princess"));
        assertFalse(Quiz.accepts(card(1,"color","颜色","colour"),"coloor"));
        assertFalse(Quiz.accepts(card(1,"a","一个","an"),"an"));
    }
    @Test public void questionNeverIncludesPhrasalVerbOrPronunciation(){
        assertEquals("忍受，遵守",Quiz.clue(card(1,"abide","忍受，遵守　abide by 遵守，信守","")));
        assertFalse(Quiz.clue(card(1,"deal","数量，程度（常用于 a great deal）","")).contains("deal"));
        assertFalse(Quiz.clue(card(1,"bass","低音（读 /beɪs/）","")).contains("ɪ"));
    }
    @Test public void pureChineseNotesDisambiguateTheQuestionWithoutGivingAwayAnswers(){
        assertEquals("他（宾格）",Quiz.clue(card(1,"him","他（宾格）","")));
        assertEquals("分（货币单位）",Quiz.clue(card(2,"cent","分（货币单位）","")));
        assertEquals("阅读，读懂",Quiz.clue(card(3,"read","阅读，读懂（过去式和过去分词读 /rɛd/）","")));
        assertEquals("监狱",Quiz.clue(card(4,"gaol","监狱（jail 的旧式英式拼写）","")));
        assertTrue(Quiz.accepts(card(5,"gaol","监狱",""),"jail"));
        assertTrue(Quiz.accepts(card(6,"mechanize","机械化","mechanise"),"mechanise"));
        assertTrue(Quiz.accepts(card(7,"rigor","严格","rigour"),"rigour"));
        assertFalse(Quiz.accepts(card(8,"tire","疲劳",""),"tyre"));
        assertFalse(Quiz.accepts(card(9,"petrol","汽油",""),"gasoline"));
    }
    @Test public void noDuplicateSpellingAndNoAmbiguousOptions(){
        Card a=card(1,"air","空气",""),b=card(2,"heir","继承人",""),c=card(3,"heir","继承者",""),
                d=card(4,"successor","继承人，接班人",""),e=card(5,"book","书本",""),f=card(6,"box","盒子","");
        List<Card> all=Arrays.asList(a,b,c,d,e,f);
        for(int seed=0;seed<50;seed++){
            List<Quiz.Question> quiz=Quiz.draw(all,all,all,Quiz.CHOICE,20,new Random(seed));
            assertEquals(5,quiz.size());
            Set<String> seen=new HashSet<>();
            for(Quiz.Question q:quiz){
                assertTrue(seen.add(q.word.spell));
                assertEquals(Quiz.CHOICE,q.kind);
                assertTrue(q.options.contains(q.word));
                Set<String> labels=new HashSet<>();
                for(Card option:q.options) assertTrue(labels.add(option.spell));
                assertTrue(labels.size()>=2 && labels.size()<=4);
                if(q.word==b)assertFalse(q.options.contains(d));
            }
        }
        List<Quiz.Question> single=Quiz.draw(List.of(a),List.of(a),all,Quiz.MIX,5,new Random(2));
        assertEquals(1,single.size());assertTrue(single.get(0).hint);
        assertEquals(Quiz.SPELL,single.get(0).kind);
        assertTrue(Quiz.draw(List.of(a),List.of(a),all,Quiz.CHOICE,5,new Random()).isEmpty());
    }
    @Test public void todaysRoundUsesOnlyReviewedBookCardsEvenForDistractors(){
        List<Card> book=List.of(card(1,"air","空气",""),card(2,"heir","继承人",""),
                card(3,"heir","继承者",""),card(4,"pen","钢笔",""),card(5,"cloud","云",""),
                card(6,"food","食物",""),card(7,"silver","白银",""),card(8,"egg","鸡蛋",""));
        assertTrue(Quiz.today(book,Set.of(9),new Random(2)).isEmpty());
        List<Quiz.Question> one=Quiz.today(book,Set.of(1),new Random(1));
        assertEquals(1,one.size());assertEquals(Quiz.SPELL,one.get(0).kind);
        assertTrue(one.get(0).hint); // The other homophone was not studied today.
        assertEquals(1,Quiz.today(book,Set.of(2,3),new Random(1)).size());
        Set<Integer> reviewed=Set.of(1,2,3,4,5,6,7,9);
        for(int seed=0;seed<30;seed++){
            List<Quiz.Question> round=Quiz.today(book,reviewed,new Random(seed));
            assertEquals(5,round.size());
            Set<String> seen=new HashSet<>();
            for(int i=0;i<round.size();i++){
                Quiz.Question q=round.get(i);
                assertTrue(seen.add(q.word.spell));
                assertTrue(reviewed.contains(q.word.id));
                assertTrue(q.kind==Quiz.CHOICE || q.kind==Quiz.SPELL);
                if(i>0)assertNotEquals(round.get(i-1).kind,q.kind);
                for(Card option:q.options)assertTrue(reviewed.contains(option.id));
            }
        }
    }
    @Test public void equivalentDefinitionsAreRuledOutWithoutReshufflingTheWholeBookForEveryWord(){
        List<Card> all=new ArrayList<>();
        for(int i=0;i<250;i++)all.add(card(i+1,"word"+i,"同一种释义",""));
        int[] calls={0};
        Random random=new Random(1){
            @Override public int nextInt(int n){calls[0]++;return super.nextInt(n);}
        };
        assertTrue(Quiz.draw(all,all,all,Quiz.CHOICE,20,random).isEmpty());
        assertTrue("Repeated shuffles "+calls[0],calls[0]<3*all.size());
        all.add(card(251,"other","可以区分的词义",""));
        assertEquals(20,Quiz.draw(all,all,all,Quiz.CHOICE,20,new Random(3)).size());
    }
    @Test public void customDefinitionsHideTheSpellingAndNeedAUsableClue(){
        Card english=WordIndex.entry(-1,"space ship","A SPACE   SHIP for travel.",List.of());
        assertEquals("A … for travel.",Quiz.definition(english));
        Card onlyAnswer=WordIndex.entry(-2,"ice cream","Ice cream!",List.of());
        assertEquals("",Quiz.definition(onlyAnswer));
        assertEquals("空间站",Quiz.definition(WordIndex.entry(-3,"station","station 空间站",List.of())));
    }
}
