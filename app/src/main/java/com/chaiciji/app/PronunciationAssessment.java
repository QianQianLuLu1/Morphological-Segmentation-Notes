package com.chaiciji.app;

import android.content.Context;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import static com.chaiciji.app.PronunciationCoach.*;

/** A session's native model is created, used and disposed on the same serial queue.
 * A retake invalidates its predecessor even when the native call is still returning. */
final class PronunciationAssessment {
    private static final ExecutorService worker=Executors.newSingleThreadExecutor(
            action->new Thread(action,"Chaiciji pronunciation"));
    private final Context app;
    private PronunciationEngine engine; // worker only
    private volatile int generation;

    PronunciationAssessment(Context context){app=context.getApplicationContext();}
    void cancel(){generation++;}
    void release(){
        cancel();
        worker.execute(this::unload);
    }
    private void unload(){
        if(engine!=null){engine.close();engine=null;}
    }
    void assess(String word,String ipa,short[] original,Consumer<Report> completed){
        int ticket=++generation;
        worker.execute(()->{
            if(ticket!=generation)return;
            Report result;
            try{
                Quality quality=quality(original);
                if(quality!=Quality.CLEAR)result=Report.skipped(quality);
                else{
                    if(ticket!=generation)return;
                    if(engine==null)engine=new PronunciationEngine(app);
                    if(ticket!=generation)return;
                    // The view may wipe the original during a native call. The temporary
                    // input belongs to this single call and is erased in all exit paths.
                    short[] input=original.clone();
                    try{
                        if(ticket!=generation)return;
                        result=parse(engine.score(word,ipa,input),word,input.length);
                    }finally{Arrays.fill(input,(short)0);}
                }
            }catch(Exception | LinkageError | OutOfMemoryError e){
                unload();
                result=Report.skipped(Quality.UNAVAILABLE);
            }
            Report answer=result;
            if(ticket==generation)app.getMainExecutor().execute(()->{
                if(ticket==generation)completed.accept(answer);
            });
        });
    }

    private static double number(JSONObject object,String key,double limit) throws JSONException {
        double value=object.getDouble(key);
        if(!Double.isFinite(value) || value<0 || value>limit)throw new JSONException("Invalid "+key);
        return value;
    }
    private static String key(String text){
        return text.toLowerCase(Locale.ROOT).replaceAll("[\\s-]+","");
    }
    static Report parse(String json,String word,int frames) throws JSONException {
        JSONObject root=new JSONObject(json);
        if(root.has("error"))return Report.skipped(Quality.UNAVAILABLE);
        JSONArray warnings=root.getJSONArray("warnings");
        if(warnings.length()!=0){
            String warning=warnings.getString(0);
            if(warning.contains("silent"))return Report.skipped(Quality.QUIET);
            if(warning.contains("too long") || warning.contains("very short"))return Report.skipped(Quality.SHORT);
            return Report.skipped(Quality.MISSED);
        }
        JSONArray words=root.getJSONArray("words");
        if(words.length()==0 || number(root,"completeness",1)<1)return Report.skipped(Quality.MISSED);
        double duration=(double)frames/RATE;
        double sum=0;
        int aligned=0;
        StringBuilder text=new StringBuilder(),stress=new StringBuilder();
        ArrayList<Phone> phones=new ArrayList<>();
        for(int i=0;i<words.length();i++){
            JSONObject w=words.getJSONObject(i);
            if(w.getBoolean("omitted") || number(w,"present_prob",1)<.5)
                return Report.skipped(Quality.MISSED);
            String label=w.getString("text");
            text.append(label);
            sum+=number(w,"score",10);
            JSONArray symbols=w.getJSONArray("phones");
            if(symbols.length()==0)return Report.skipped(Quality.MISSED);
            int before=aligned;
            for(int j=0;j<symbols.length();j++){
                JSONObject symbol=symbols.getJSONObject(j);
                String ipa=display(symbol.getString("ipa"));
                // Allow one 20 ms model frame and the scorer's 30 ms offset,
                // then clamp to the available recording before replay.
                double start=number(symbol,"start",duration+.05);
                double end=number(symbol,"end",duration+.05);
                if(ipa.isEmpty() || end<start)throw new JSONException("Invalid sound");
                Phone phone=new Phone(ipa,number(symbol,"score",2),number(symbol,"prob",1),
                        Math.min(duration,start),Math.min(duration,end));
                if(phone.aligned())aligned++;
                phones.add(phone);
            }
            if(before==aligned)return Report.skipped(Quality.MISSED);
            // The primary-stress syllable has a probability only when the model
            // could judge a multi-syllable word. Do not infer stress from loudness.
            JSONArray syllables=w.getJSONArray("syllables");
            for(int j=0;j<syllables.length() && syllables.length()>1;j++){
                JSONObject syllable=syllables.getJSONObject(j);
                if(!syllable.has("stress_prob"))continue;
                double confidence=number(syllable,"stress_prob",1);
                if(stress.length()>0)stress.append('\n');
                if(words.length()>1)stress.append(label).append(" · ");
                stress.append("第 ").append(j+1).append(" 音节")
                        .append(confidence>=.5?"的主重音清晰。":"要重读，试着读得稍长、稍响。");
            }
        }
        if(!key(text.toString()).equals(key(word)))return Report.skipped(Quality.MISSED);
        return new Report(Quality.CLEAR,percent(sum,words.length()),
                Collections.unmodifiableList(phones),stress.toString());
    }
}
