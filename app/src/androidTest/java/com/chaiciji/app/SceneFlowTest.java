package com.chaiciji.app;

import android.text.Spanned;
import android.text.style.ClickableSpan;
import android.widget.TextView;
import androidx.test.core.app.ActivityScenario;
import androidx.test.platform.app.InstrumentationRegistry;
import java.util.*;
import org.junit.Rule;
import org.junit.Test;
import static com.chaiciji.app.InteractionTest.*;
import static org.junit.Assert.*;

public class SceneFlowTest {
    @Rule public final TestHome home=new TestHome(4);

    private static void tap(ActivityScenario<MainActivity> scene,String label){
        await(scene,label);
        scene.onActivity(a->control(a,label).performClick());
    }

    @Test public void eachTargetResolvesToTheBookAndEachSentenceHasTwoReadings()throws Exception{
        android.content.Context context=InstrumentationRegistry.getInstrumentation().getTargetContext();
        WordIndex index=Store.readLibrary(context).dictionary;
        List<Scenes.Scene> items=Scenes.read(context.getAssets().open("scenes.tsv"));
        Set<Integer> ids=new HashSet<>();
        assertEquals(20,items.size());
        for(Scenes.Scene item:items){
            assertTrue(item.title(),item.belongs(index));
            for(Scenes.Line line:item.lines()){
                assertTrue(ids.add(line.id()));
                assertEquals(0,line.reading().index);
                assertTrue(SpeechAudio.input(line.reading().ukTokens).length>4);
                assertTrue(SpeechAudio.input(line.reading().usTokens).length>4);
            }
        }
        assertEquals(100,ids.size());
    }

    @Test public void readingAndAnswersSurviveRotationWithoutGradingAndQueueCanBeUndone(){
        requireTestProfile();
        Map<Integer,Priority.Request> prior=new LinkedHashMap<>();
        Set<Integer> learned=new HashSet<>();
        int[] answered=new int[1];
        try(ActivityScenario<MainActivity> scene=ActivityScenario.launch(MainActivity.class)){
            tap(scene,"专项练习");await(scene,"语境阅读");
            scene.onActivity(a->{
                assertEquals(4,a.book);
                prior.putAll(a.state.album(4).queued);
                Books.Volume v=a.state.books.get(4);
                answered[0]=v.answered;
                learned.addAll(v.learned.keySet());
            });
            tap(scene,"语境阅读");tap(scene,"没写完的访谈报告");
            await(scene,"做两道理解题");
            scene.onActivity(a->{
                assertNotNull(findDescription(a.u.currentPage,"第 1 句，听英音"));
                assertNotNull(findDescription(a.u.currentPage,"第 1 句，听美音"));
                TextView line=textStartingWith(a.u.currentPage,"Could I have an extension");
                Spanned english=(Spanned)line.getText();
                assertEquals(2,english.getSpans(0,english.length(),ClickableSpan.class).length);
                assertNull(find(a.u.currentPage,"访谈作业可以延期交吗？"));
                findDescription(a.u.currentPage,"第 1 句，看译文").performClick();
            });
            scene.recreate();await(scene,"访谈作业可以延期交吗？");
            tap(scene,"做两道理解题");tap(scene,"A   录音文件损坏");
            scene.recreate();await(scene,"正确答案  B   一位受访者不在学校");
            tap(scene,"下一题");tap(scene,"C   今天交两份，周一补交一份");
            tap(scene,"查看练习结果");await(scene,"没写完的访谈报告  ·  答对 1 / 2 题");
            scene.onActivity(a->assertEquals(prior,a.state.album(4).queued));
            if(!prior.keySet().containsAll(List.of(100370,101891,4639))){
                tap(scene,"将目标词加入复习");await(scene,"撤销本次加入");
                scene.recreate();tap(scene,"撤销本次加入");await(scene,"将目标词加入复习");
            }
            scene.onActivity(a->{
                assertEquals(prior,a.state.album(4).queued);
                assertEquals(learned,a.state.books.get(4).learned.keySet());
                assertEquals(answered[0],a.state.books.get(4).answered);
            });
        }
    }
}
