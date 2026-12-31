package com.chaiciji.app;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class ScenesTest {
    private String sample(){
        StringBuilder data=new StringBuilder();
        int card=1,voice=200001;
        for(int book=0;book<5;book++)for(int item=0;item<4;item++){
            data.append("S\t").append(book).append(item<2?"\ttalk\t":"\tread\t").append("练习").append(item);
            for(String word:List.of("book","red","bag"))data.append('\t').append(card++).append('\t').append(word);
            data.append('\n');
            for(int j=0;j<5;j++)data.append("L\t").append(voice++)
                    .append("\tThe book is in the red bag.\t书在红色的包里。\tEBgE\tEBkE\n");
            for(int j=0;j<2;j++)data.append("Q\t包是什么颜色？\t红\t蓝\t黄\t0\t原文 red 指红色。\n");
        }
        return data.toString();
    }
    private List<Scenes.Scene> parse(String content)throws IOException{
        return Scenes.read(new ByteArrayInputStream(content.getBytes(StandardCharsets.UTF_8)));
    }
    @Test public void parsesIndependentSentenceVoicesAndChoices()throws Exception{
        List<Scenes.Scene> scenes=parse(sample());
        assertEquals(20,scenes.size());assertTrue(scenes.get(0).talk());assertFalse(scenes.get(3).talk());
        assertEquals(200100,scenes.get(19).lines().get(4).id());
        assertEquals(0,scenes.get(0).questions().get(0).correct());
        Rules.Reading r=scenes.get(0).lines().get(0).reading();
        assertEquals(0,r.index);
        assertArrayEquals(new byte[]{16,24,4},r.ukTokens);
        assertArrayEquals(new byte[]{16,25,4},r.usTokens);
    }
    @Test public void rejectsMissingVoiceWrongCardAndDuplicateAudioKey(){
        String data=sample();
        assertThrows(IOException.class,()->parse(data.replaceFirst("EBgE","AAAA")));
        assertThrows(IOException.class,()->parse(data.replaceFirst("200002","200001")));
        assertThrows(IOException.class,()->parse(data.replaceFirst("book","books")));
        assertThrows(IOException.class,()->parse(data.replaceFirst("黄\t0","黄\t3")));
    }
    @Test public void linksOnlyWholeWords(){
        Scenes.Target card=new Scenes.Target(4,"book");
        assertTrue(card.inText().matcher("Book a table.").find());
        assertFalse(card.inText().matcher("books in a bookshop").find());
    }
}
