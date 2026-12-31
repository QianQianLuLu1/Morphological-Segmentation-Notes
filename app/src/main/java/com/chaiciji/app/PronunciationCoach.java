package com.chaiciji.app;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/** PCM checks and practice feedback. No grades, history, microphone or device state. */
final class PronunciationCoach {
    static final int RATE=16_000;
    static final int WORD_SECONDS=8, EXAMPLE_SECONDS=20;
    private static final int FRAME=RATE/50; // 20 ms
    private PronunciationCoach(){}

    enum Quality {
        CLEAR(""),
        SHORT("录音太短。听完示范，停一下再完整读一遍。"),
        QUIET("没听清声音。请靠近麦克风，检查录音权限后重录。"),
        LOUD("声音有破音。离麦克风稍远一点再录。"),
        NOISY("背景声较强。换个安静的地方，等一下再开口。"),
        CUT("开头或结尾可能没录全。开口前和读完后各停半秒再试。"),
        MISSED("没听清完整的目标词。请对照示范，只读屏幕上的内容。"),
        UNAVAILABLE("本次无法评分。可回放对照，或重新录音再试。");
        final String message;
        Quality(String message){this.message=message;}
    }

    // Ignore DC offset and isolated peaks. A likely vowel must outlast a tap,
    // exceed the background floor and have some energy below the hiss range.
    // These are quality guards only. Pronunciada decides whether the target was heard.
    static Quality quality(short[] pcm){
        if(pcm==null || pcm.length<RATE/4)return Quality.SHORT;
        int n=pcm.length/FRAME;
        double[] rms=new double[n];
        int[] crossings=new int[n];
        int clipped=0;
        for(int i=0;i<n;i++){
            long sum=0,square=0;
            int start=i*FRAME;
            for(int j=start;j<start+FRAME;j++){
                int x=pcm[j];
                sum+=x;square+=(long)x*x;
                if(Math.abs(x)>=32600)clipped++;
                if(j>start && (x<0)!=(pcm[j-1]<0))crossings[i]++;
            }
            double mean=(double)sum/FRAME;
            rms[i]=Math.sqrt(Math.max(0,(double)square/FRAME-mean*mean));
        }
        if(clipped>pcm.length/100)return Quality.LOUD;
        double[] levels=rms.clone();
        Arrays.sort(levels);
        double strong=levels[n-3];
        if(strong<95)return Quality.QUIET;
        double floor=levels[n/8];
        if(strong<floor*2.5)return Quality.NOISY;
        double threshold=Math.max(70,Math.max(strong*.08,floor*1.8));
        int voiced=0,active=0;
        for(int i=0;i<n;i++)if(rms[i]>=threshold){
            active++;
            if(crossings[i]<FRAME*.32)voiced++;
        }
        if(active<4)return Quality.SHORT;
        if(voiced<2 || voiced*5<active)return Quality.NOISY;
        double boundary=Math.max(strong*.25,threshold);
        if(rms[0]>boundary && rms[1]>boundary || rms[n-1]>boundary && rms[n-2]>boundary)
            return Quality.CUT;
        return Quality.CLEAR;
    }

    // The native word head reports a grade on 0–10. A phrase gets the
    // arithmetic mean of its word grades, never a probability or fluency score.
    static int percent(double sum,int words){
        if(words<1 || !Double.isFinite(sum) || sum<0 || sum>10d*words)throw new IllegalArgumentException();
        return (int)Math.round(10*sum/words);
    }

    record Phone(String ipa,double score,double probability,double start,double end){
        boolean practice(){return probability<.5;}
        String grade(){return String.format(Locale.ROOT,"%.1f / 2",score);}
        String tip(){return "/"+ipa+"/  "+grade()+"\n"+guide(ipa);}
        boolean aligned(){return end>start;}
        // Adjacent sounds help distinguish very short stops. Copy before the fade
        // so the full recording and any subsequent replay stay untouched.
        short[] clip(short[] original){
            if(original==null || !aligned())return null;
            int from=Math.max(0,(int)Math.round((start-.10)*RATE));
            int to=Math.min(original.length,(int)Math.round((end+.10)*RATE));
            if(from>=to-1)return null;
            short[] part=Arrays.copyOfRange(original,from,to);
            int ramp=Math.min(RATE/200,part.length/2);
            for(int i=0;i<ramp;i++){
                part[i]=(short)(part[i]*i/ramp);
                part[part.length-1-i]=(short)(part[part.length-1-i]*i/ramp);
            }
            return part;
        }
    }

    record Report(Quality quality,int score,List<Phone> phones,String stress){
        static Report skipped(Quality reason){
            return new Report(reason,-1,java.util.Collections.emptyList(),"");
        }
        // Focus the lowest grade among sounds the recognizer marks as uncertain.
        // A strong overall score does not suppress a useful individual suggestion.
        int priority(){
            int first=-1;
            for(int i=0;i<phones.size();i++){
                Phone p=phones.get(i);
                if(p.practice() && (first<0 || p.score()<phones.get(first).score()))first=i;
            }
            return first;
        }
    }

    // ZIPA uses an affricate glyph and a tie between the halves of a diphthong.
    static String display(String symbol){
        return symbol.replace("͡","").replace("ʤ","dʒ").replace("ʧ","tʃ").replace("ɡ","g");
    }
    static String guide(String ipa){
        return switch(ipa){
            case "θ" -> "舌尖轻触上下齿之间，送气，让声带保持放松。";
            case "ð" -> "舌尖轻触上下齿之间，送气时让喉咙轻轻振动。";
            case "ɹ","r" -> "舌尖向后稍收，别碰上颚，双唇微微前伸。";
            case "l" -> "舌尖抵住上齿龈，让气流从舌头两侧通过。";
            case "w" -> "先收圆双唇，迅速滑向后面的元音。";
            case "v" -> "上齿轻触下唇，送气时让声带振动。";
            case "f" -> "上齿轻触下唇，让气流从缝隙擦过。";
            case "z" -> "舌尖靠近上齿龈，气流通过窄缝，同时让声带振动。";
            case "s" -> "舌尖靠近上齿龈，送出细而连续的气流。";
            case "ʃ" -> "双唇微圆，舌面靠近上齿龈后方，让气流持续擦过。";
            case "ʒ" -> "双唇微圆，舌面靠近上齿龈后方，同时让喉咙振动。";
            case "tʃ" -> "舌面先贴紧上齿龈后方，再放开成短促的摩擦音。";
            case "dʒ" -> "先挡住气流，再带着声带振动放开成摩擦音。";
            case "ŋ" -> "抬起舌后部抵住软腭，让气流经鼻腔通过。";
            case "n" -> "舌尖抵住上齿龈，让气流经鼻腔通过。";
            case "m" -> "双唇轻合，保持喉咙振动，让气流从鼻腔通过。";
            case "t","d" -> "舌尖抵住上齿龈，短暂停住气流。词尾收住，不额外加元音。";
            case "k","g" -> "舌后部抬起抵住软腭，短暂停住气流，词尾避免带出元音。";
            case "b","p" -> "双唇合拢挡住气流，再轻轻打开。词尾避免多读一个元音。";
            case "h" -> "口形准备好后面的元音，先轻轻呼出一股气。";
            case "j" -> "抬高舌面前部，随即滑向下一个元音。";
            case "æ" -> "嘴角向两侧展开，下巴放低，舌头靠前。";
            case "ɪ" -> "双唇放松，舌面前部稍抬，发音短而松。";
            case "i" -> "嘴角稍向两侧展开，舌位靠前、抬高，保持音色稳定。";
            case "ɛ","e" -> "嘴角稍向两侧展开，舌位靠前，开口适中。";
            case "ɑ","a","ɒ" -> "下巴放低，舌面放松，舌位靠后。";
            case "ɔ" -> "舌位靠后，双唇略圆，保持开口。";
            case "ʌ" -> "嘴唇自然放松，舌头居中，短促发声。";
            case "ə" -> "放松下巴和舌头，轻快带过这个弱读音。";
            case "ɚ","ɝ","ɜ" -> "舌头向后收，舌尖悬空，在元音中保持卷舌音色。";
            case "ʊ" -> "双唇略圆，舌后部轻抬，发音短而松。";
            case "u" -> "双唇收圆，抬高舌头后部，保持音色稳定。";
            case "aɪ","eɪ","ɔɪ" -> "从第一个元音自然滑向 /ɪ/，中间连贯地发一个音节。";
            case "aʊ","oʊ" -> "由第一个元音滑向 /ʊ/，嘴唇逐渐收圆。";
            default -> "慢速听一遍示范，留意这个音前后的口形变化，再连起来读。";
        };
    }
}
