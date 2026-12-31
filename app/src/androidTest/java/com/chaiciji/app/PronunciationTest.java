package com.chaiciji.app;

import android.content.Context;
import android.view.View;
import androidx.test.core.app.ActivityScenario;
import androidx.test.platform.app.InstrumentationRegistry;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicBoolean;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import static com.chaiciji.app.InteractionTest.*;
import static com.chaiciji.app.PronunciationCoach.*;
import static org.junit.Assert.*;

public class PronunciationTest {
    @org.junit.Rule public final TestHome home=new TestHome(0);
    private final Context context=InstrumentationRegistry.getInstrumentation().getTargetContext();

    private JSONObject result() throws Exception {
        JSONObject phone=new JSONObject().put("ipa","ɹ").put("start",.1).put("end",.25)
                .put("score",.9).put("prob",.3);
        JSONArray syllables=new JSONArray().put(new JSONObject()).put(new JSONObject().put("stress_prob",.2));
        JSONObject word=new JSONObject().put("omitted",false).put("present_prob",.9).put("text","record")
                .put("score",8.2).put("prob",.32).put("phones",new JSONArray().put(phone)).put("syllables",syllables);
        return new JSONObject().put("warnings",new JSONArray()).put("words",new JSONArray().put(word))
                .put("completeness",1);
    }
    @Test public void incompleteOrUnrecognizedTargetsNeverGetANumericScore() throws Exception {
        JSONObject raw=result();
        assertEquals(Quality.MISSED,PronunciationAssessment.parse(raw.toString(),"read",RATE).quality());
        raw.put("completeness",0);
        assertEquals(-1,PronunciationAssessment.parse(raw.toString(),"record",RATE).score());
        raw=result();raw.getJSONArray("warnings").put("audio is silent");
        assertEquals(Quality.QUIET,PronunciationAssessment.parse(raw.toString(),"record",RATE).quality());
        raw=result();raw.getJSONArray("words").getJSONObject(0).put("omitted",true);
        assertEquals(Quality.MISSED,PronunciationAssessment.parse(raw.toString(),"record",RATE).quality());
    }
    @Test public void phoneFeedbackShowsSeparateWordAndSoundScalesAndSupportsReplay() throws Exception {
        Report report=PronunciationAssessment.parse(result().toString(),"record",RATE);
        assertEquals(82,report.score());assertEquals(0,report.priority());
        assertTrue(report.stress().contains("第 2 音节"));
        try(ActivityScenario<MainActivity> scene=ActivityScenario.launch(MainActivity.class)){
            await(scene,"我的");
            scene.onActivity(a->{
                android.widget.LinearLayout panel=a.u.col();
                AtomicBoolean heard=new AtomicBoolean();
                PronunciationPanel.feedback(a.u,panel,report,p->heard.set(p.ipa().equals("ɹ")));
                assertNotNull(find(panel,"美音跟读   82 / 100"));
                View symbol=findDescription(panel,"音素 ɹ，0.9 / 2，建议再练");
                assertNotNull(symbol);
                new Popups(a.u,"练习").content(panel,null);
                symbol.performClick();
                assertTrue(heard.get());
            });
        }
    }
    @Test public void accentAndHomographSelectionsChangeTheTargetBeforeRecording(){
        try(ActivityScenario<MainActivity> scene=ActivityScenario.launch(MainActivity.class)){
            await(scene,"我的");
            scene.onActivity(a->{
                a.readAlong.open(a.state.card(435),false);
                View dialog=a.u.modal.getWindow().getDecorView();
                find(dialog,"美式").performClick();
                assertNotNull(textStartingWith(dialog,"低音  /beɪs/"));
                find(dialog,"读法 2").performClick();
                assertNotNull(textStartingWith(dialog,"鲈鱼  /bæs/"));
                find(dialog,"英式").performClick();
                assertTrue(textStartingWith(dialog,"鲈鱼  /bæs/").getText().toString().contains("回放对照"));
                assertFalse(find(dialog,"开始录音").isEnabled());
                assertFalse(find(dialog,"回放录音").isEnabled());
                a.readAlong.close();
            });
        }
    }

    // Exercise the shipped ABI, assets and real JNI without requesting microphone
    // permission or relying on the acoustic environment of an emulator.
    @Test public void bundledRuntimeScoresAnOfflineDemoAndRejectsAnUnknownReading() throws Exception {
        Rules.Card card=Store.readLibrary(context).byId[3914];
        Rules.Reading reading=card.primaryReading();
        short[] demo;
        try(Kokoro kokoro=new Kokoro(context.getAssets())){
            demo=kokoro.synthesize(reading,true,1f,()->false);
        }
        int count=(int)((long)demo.length*RATE/SpeechAudio.RATE);
        short[] pcm=new short[count+RATE/2];
        for(int i=0;i<count;i++)pcm[i+RATE/4]=demo[(int)((long)i*SpeechAudio.RATE/RATE)];
        try(PronunciationEngine engine=new PronunciationEngine(context)){
            JSONObject result=new JSONObject(engine.score(card.word,reading.usIpa,pcm));
            assertFalse(result.has("error"));
            JSONObject word=result.getJSONArray("words").getJSONObject(0);
            assertEquals("record",word.getString("text"));
            assertTrue(word.getDouble("score")>=0 && word.getDouble("score")<=10);
            assertTrue(word.getJSONArray("phones").length()>1);
            try{engine.score(card.word,"?",pcm);fail("Unknown IPA must not use the default reading");}
            catch(java.io.IOException expected){assertNotNull(expected);}
        }finally{Arrays.fill(pcm,(short)0);}
    }
}
