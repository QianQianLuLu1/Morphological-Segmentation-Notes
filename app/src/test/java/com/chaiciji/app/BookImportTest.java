package com.chaiciji.app;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class BookImportTest {
    private final Rules.Card known=new Rules.Card(12,"able","able","","adj. 有能力的","",4,0,"","","","","");
    private BookImport preview(String data) throws Exception {
        return BookImport.read(new ByteArrayInputStream(data.getBytes(StandardCharsets.UTF_8)),
                word->Lookup.normalize(word).equals("able")?known:null,Collections.singleton("already"));
    }
    @Test public void txtAndCsvSupportBomQuotesAndRowNumbers() throws Exception {
        BookImport result=preview("\ufeff单词,释义\r\nABLE\r\nable\r\n\r\nx-test,\"实验, \"\"新\"\"\"\n"+
                "outside\nbad,\"unterminated\nbad,错,列\nalready,已有\nsmall talk\t闲聊\n");
        assertEquals(3,result.entries.size());
        assertEquals(2,result.duplicates);
        assertEquals(3,result.errors.size());
        assertTrue(result.errors.get(0).startsWith("第 6 行"));
        assertTrue(result.errors.get(2).startsWith("第 8 行"));
        assertEquals(12,result.entries.get(0).ref);
        assertEquals("able",result.entries.get(0).word);
        assertEquals("",result.entries.get(0).meaning);
        assertEquals("实验, \"新\"",result.entries.get(1).meaning);
        assertEquals(0,result.entries.get(2).ref);
    }
    @Test public void unknownWordsNeedADefinitionAndOnlyTheFirstValidSpellingWins() throws Exception {
        BookImport result=preview("word,meaning\n外语,词\ncafé\nCafé,咖啡馆\nCafe,同词\n ,缺词\n\n- ,连接符\n"+
                "honey-moon,蜜月\nHONEY MOON,重复\nable,可以\n");
        assertEquals(3,result.entries.size());
        assertEquals(2,result.duplicates);
        assertEquals(4,result.errors.size());
        assertEquals("可以",result.entries.get(2).meaning);
        assertEquals(12,result.entries.get(2).ref);
    }
    @Test public void rejectsInvalidUtf8OversizedFilesAndBadFields() throws Exception {
        assertThrows(IOException.class,()->BookImport.read(new ByteArrayInputStream(new byte[]{-1,-2}),
                word->null,Collections.emptySet()));
        assertThrows(IOException.class,()->preview("a".repeat(BookImport.MAX_BYTES+1)));
        assertEquals(3,preview("a,"+"词".repeat(501)+"\n"+"b".repeat(81)+",乙\nx\u0000y,隐藏").errors.size());
        assertEquals(0,preview("\uFEFF").entries.size());
    }
    @Test public void aSearchAliasMustNeverReplaceTheWordBeingImported(){
        Rules.Card bicycle=new Rules.Card(14,"bicycle","bicycle","","自行车","",4,0,"bike","","","","");
        WordIndex index=new WordIndex(List.of(bicycle),null);
        assertEquals(bicycle,Lookup.find(index.all,"bike").get(0));
        BookImport.Entry informal=BookImport.Entry.parse("bike","自行车的口语说法",index::exact);
        assertEquals("bike",informal.word);assertEquals(0,informal.ref);
        assertThrows(IllegalArgumentException.class,()->BookImport.Entry.parse("bike","",index::exact));
        assertEquals(14,BookImport.Entry.parse("BICYCLE","",index::exact).ref);
    }
    @Test public void explicitUpdateModeSeparatesNewWordsDuplicatesAndUnchangedRows() throws Exception {
        Rules.Card current=new Rules.Card(-7,"stagehand","stagehand","","旧释义","",0,0,"","","","","");
        Map<String,Rules.Card> existing=Map.of("stagehand",current);
        BookImport result=BookImport.read(new ByteArrayInputStream(
                        "stagehand,新释义\nnew word,新词\nstagehand,新释义\n".getBytes(StandardCharsets.UTF_8)),
                word->null,existing,true);
        assertEquals(1,result.entries.size());
        assertEquals("new word",result.entries.get(0).word);
        assertEquals(1,result.updates.size());
        assertEquals(-7,result.updates.get(0).card);
        assertEquals(0,result.updates.get(0).ref);
        assertEquals(1,result.duplicates);
        assertEquals(0,result.unchanged);
    }
    @Test public void updateModeDoesNotRewriteAnUnchangedDefinition() throws Exception {
        Rules.Card current=new Rules.Card(-7,"stagehand","stagehand","","旧释义","",0,0,"","","","","");
        BookImport result=BookImport.read(new ByteArrayInputStream("stagehand,旧释义\n".getBytes(StandardCharsets.UTF_8)),
                word->null,Map.of("stagehand",current),true);
        assertTrue(result.entries.isEmpty());
        assertTrue(result.updates.isEmpty());
        assertEquals(1,result.unchanged);
    }
}
