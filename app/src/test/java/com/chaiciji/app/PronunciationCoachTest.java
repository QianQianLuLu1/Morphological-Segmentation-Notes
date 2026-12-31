package com.chaiciji.app;

import java.util.Arrays;
import java.util.List;
import java.util.Random;
import org.junit.Test;
import static com.chaiciji.app.PronunciationCoach.*;
import static org.junit.Assert.*;

public class PronunciationCoachTest {
    private static short[] voice(int start,int end){
        short[] pcm=new short[RATE];
        for(int i=start;i<end;i++)pcm[i]=(short)(4500*Math.sin(2*Math.PI*i*230/RATE));
        return pcm;
    }

    @Test public void signalChecksSeparateSilenceImpulsesAndNoiseFromSpeechLikeAudio(){
        assertEquals(Quality.SHORT,quality(new short[RATE/5]));
        short[] pcm=new short[RATE];
        assertEquals(Quality.QUIET,quality(pcm));
        Arrays.fill(pcm,(short)900); // DC offset must not pass for speech
        pcm[RATE/2]=Short.MIN_VALUE;
        assertEquals(Quality.QUIET,quality(pcm));
        Random rng=new Random(100);
        for(int i=0;i<pcm.length;i++)pcm[i]=(short)(rng.nextInt(4000)-2000);
        assertEquals(Quality.NOISY,quality(pcm));
        assertEquals(Quality.CLEAR,quality(voice(RATE/5,RATE*3/5)));
    }
    @Test public void clippedAndIncompleteRecordingsReturnRetryReasons(){
        short[] pcm=voice(RATE/5,RATE*3/5);
        Arrays.fill(pcm,RATE/5,RATE/4,Short.MAX_VALUE);
        assertEquals(Quality.LOUD,quality(pcm));
        assertEquals(Quality.CUT,quality(voice(0,RATE/2)));
        assertEquals(Quality.CUT,quality(voice(RATE/2,RATE)));
        assertEquals(-1,Report.skipped(Quality.MISSED).score());
    }
    @Test public void replayIncludesContextAndNeverEditsTheRecording(){
        short[] full=new short[RATE];Arrays.fill(full,(short)1000);
        short[] before=full.clone();
        short[] part=new Phone("ɪ",1.2,.3,.2,.4).clip(full);
        assertEquals(RATE*4/10,part.length);
        assertEquals(0,part[0]);assertEquals(0,part[part.length-1]);
        assertEquals(1000,part[part.length/2]);
        assertEquals(RATE/5,new Phone("eɪ",1,.4,0,.1).clip(full).length);
        assertEquals(RATE/5,new Phone("eɪ",1,.4,.9,1).clip(full).length);
        assertNull(new Phone("d",0,.1,.3,.3).clip(full));
        assertArrayEquals(before,full);
    }
    @Test public void wordScaleAndPassProbabilityStayIndependent(){
        assertEquals(0,percent(0,1));assertEquals(89,percent(8.9,1));
        assertEquals(100,percent(10,1));assertEquals(75,percent(15,2));
        assertThrows(IllegalArgumentException.class,()->percent(Double.NaN,1));
        assertThrows(IllegalArgumentException.class,()->percent(10.01,1));
        Phone ok=new Phone("l",.65,.5,.1,.3);
        Phone first=new Phone("ð",1.2,.35,.3,.4);
        Phone weakest=new Phone("ɚ",.9,.48,.4,.5);
        assertFalse(ok.practice());assertTrue(first.practice());
        assertEquals(2,new Report(Quality.CLEAR,90,List.of(ok,first,weakest),"").priority());
        assertEquals(-1,new Report(Quality.CLEAR,90,List.of(ok),"").priority());
    }
    @Test public void tipsUseFamiliarIpaAndMatchTheTarget(){
        assertEquals("tʃ",display("ʧ"));assertEquals("dʒ",display("ʤ"));
        assertEquals("eɪ",display("e͡ɪ"));
        assertTrue(guide("θ").contains("舌尖"));assertTrue(guide("ð").contains("振动"));
        assertNotEquals(guide("i"),guide("ɪ"));
    }
}
