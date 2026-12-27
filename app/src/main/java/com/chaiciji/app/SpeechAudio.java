package com.chaiciji.app;

/** Kokoro v1.0 accepts unsigned vocabulary IDs wrapped by zeroes and emits mono audio. */
final class SpeechAudio {
    static final int RATE=24000;
    private SpeechAudio(){}

    static long[] input(byte[] tokens){
        if(tokens.length<1 || tokens.length>510)throw new IllegalArgumentException("Invalid token count");
        // The lexicon already includes each isolated reading's pause and stress hints.
        long[] ids=new long[tokens.length+2];
        for(int i=0;i<tokens.length;i++)ids[i+1]=tokens[i]&255;
        return ids;
    }

    static short[] pcm(float[] samples){return pcm(samples,false);}

    static short[] pcm(float[] samples,boolean sentence){
        int first=samples.length,last=-1,active=0;
        float peak=0;
        for(int i=0;i<samples.length;i++){
            float a=Math.abs(samples[i]);
            peak=Math.max(peak,a);
            if(a>.01f)active++;
            if(a>.002f){first=Math.min(first,i);last=i;}
        }
        if(!Float.isFinite(peak) || peak<.015f || peak>5f || active<200 || last-first<RATE*7/100
                || samples.length>RATE*(sentence?18:6))throw new IllegalArgumentException("Invalid speech signal");
        // Leave 60/100 ms either side for unvoiced onsets and quiet final consonants.
        int start=Math.max(0,first-RATE*60/1000);
        int end=Math.min(samples.length,last+1+RATE/10);
        float gain=Math.min(1.6f,.91f/peak)*Short.MAX_VALUE;
        short[] out=new short[end-start];
        for(int i=0;i<out.length;i++){
            // A 3 ms ramp prevents clicks in the occasional non-zero boundary sample.
            float fade=Math.min(1f,Math.min(i,out.length-i-1)/72f);
            out[i]=(short)Math.round(samples[start+i]*gain*fade);
        }
        return out;
    }
}
