package com.chaiciji.app;

import org.junit.Test;
import static org.junit.Assert.*;
import java.util.Arrays;

public class SpeechAudioTest {
    @Test public void oneVowelStillHasBothBoundaryTokensAndUnsignedIds(){
        assertArrayEquals(new long[]{0,83,0},SpeechAudio.input(new byte[]{83}));
        assertArrayEquals(new long[]{0,156,24,4,0},SpeechAudio.input(new byte[]{(byte)156,24,4}));
        assertArrayEquals(new long[]{0,54,156,86,46,0},SpeechAudio.input(new byte[]{54,(byte)156,86,46}));
    }
    @Test public void trimKeepsQuietConsonantsAndAvoidsClipping(){
        float[] wave=new float[48000];
        Arrays.fill(wave,12000,24000,.5f);
        wave[11900]=.012f;wave[24100]=-.008f;
        wave[15000]=-1.25f;
        short[] pcm=SpeechAudio.pcm(wave);
        assertTrue(pcm.length>=12201 && pcm.length<19000);
        int first=0,last=pcm.length-1;
        while(pcm[first]==0)first++;
        while(pcm[last]==0)last--;
        assertEquals(12200,last-first);
        assertTrue(pcm[first+3100]<-26000 && pcm[first+3100]>Short.MIN_VALUE);
        assertTrue(first>=960 && pcm.length-last>=1400);
    }
    @Test public void longerExamplesKeepTheirEndingWithoutRelaxingWordLimits(){
        float[] wave=new float[SpeechAudio.RATE*8];
        Arrays.fill(wave,.25f);
        assertThrows(IllegalArgumentException.class,()->SpeechAudio.pcm(wave));
        assertEquals(wave.length,SpeechAudio.pcm(wave,true).length);
        float[] tooLong=new float[SpeechAudio.RATE*19];
        Arrays.fill(tooLong,.25f);
        assertThrows(IllegalArgumentException.class,()->SpeechAudio.pcm(tooLong,true));
    }
    @Test public void unusableAudioNeverEntersPlayback(){
        assertThrows(IllegalArgumentException.class,()->SpeechAudio.pcm(new float[24000]));
        float[] wave=new float[24000];
        Arrays.fill(wave,.25f);
        wave[19000]=Float.NaN;
        assertThrows(IllegalArgumentException.class,()->SpeechAudio.pcm(wave));
    }
}
