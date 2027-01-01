package com.chaiciji.app;

import android.content.Context;
import android.os.SystemClock;
import android.view.View;
import android.widget.EditText;
import androidx.test.core.app.ActivityScenario;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.*;
import java.util.concurrent.atomic.AtomicBoolean;
import static com.chaiciji.app.InteractionTest.*;
import static org.junit.Assert.*;

/** Drive new screens using the same labels and accessibility controls as the learner. */
public class FunFlowTest {
    @Rule public final TestHome home=new TestHome(3);
    private void tap(ActivityScenario<MainActivity> scene,String caption){
        await(scene,caption);scene.onActivity(a->control(a,caption).performClick());
    }
    private void idle(ActivityScenario<MainActivity> scene){
        long end=SystemClock.uptimeMillis()+15000;
        AtomicBoolean ready=new AtomicBoolean();
        do{
            scene.onActivity(a->ready.set(!a.busy && !a.animating && a.state!=null));
            if(ready.get())return;
            SystemClock.sleep(35);
        }while(SystemClock.uptimeMillis()<end);
        fail("The action did not complete");
    }
    private void seed(ActivityScenario<MainActivity> scene){
        requireTestProfile();
        await(scene,"雅思");
        scene.onActivity(a->a.update(db->{
            Books.Volume v=db.state().books.get(3);
            long now=System.currentTimeMillis();
            for(Rules.Card card:v.words)if(card.word.matches("[a-z]{4,8}") && card.word.chars().distinct().count()<card.word.length() && card.bilingual!=null && !Quiz.definition(card).isEmpty()){
                if(!v.learned.containsKey(card.id))Books.grade(db,3,card.id,0,2,now);
                break;
            }
        },token->a.selectTab(1)));
        idle(scene);
    }
    @Test public void letterTilesAndFailedRoundRestoreWithoutScoringTheRetry(){
        try(ActivityScenario<MainActivity> scene=ActivityScenario.launch(MainActivity.class)){
            seed(scene);tap(scene,"挑战与练习");tap(scene,"拼写闯关");tap(scene,"进入第 1 关");
            await(scene,"字母排序  ·  首答计分");
            int[] prior=new int[2];
            scene.onActivity(a->{
                prior[0]=a.state.books.get(3).answered;
                prior[1]=a.state.books.get(3).fresh;
            });
            scene.onActivity(a->{
                java.util.ArrayList<View> twins=twins(a);
                twins.get(1).performClick();
                assertTrue(twins.get(0).isEnabled());assertFalse(twins.get(1).isEnabled());
            });
            scene.recreate();await(scene,"退一格");
            scene.onActivity(a->{
                java.util.ArrayList<View> twins=twins(a);
                assertTrue(twins.get(0).isEnabled());assertFalse(twins.get(1).isEnabled());
                control(a,"退一格").performClick();
                assertTrue(twins.get(0).isEnabled());assertTrue(twins.get(1).isEnabled());
            });
            tap(scene,"不会，查看答案");await(scene,"回答错误");
            scene.recreate();await(scene,"回答错误");tap(scene,"查看成绩");await(scene,"还差一点");
            tap(scene,"重试本关");await(scene,"字母排序  ·  重试练习");
            scene.onActivity(a->{
                String word=a.state.books.get(3).learned.keySet().stream().map(i->a.state.word(i).word).findFirst().get();
                for(int i=0;i<word.length();i++)clickLetter(a.u.currentPage,word.substring(i,i+1));
            });
            scene.recreate();tap(scene,"提交答案");await(scene,"回答正确");tap(scene,"查看成绩");await(scene,"第 1 关通过");
            scene.onActivity(a->{
                assertEquals(prior[0]+1,a.state.books.get(3).answered);
                assertEquals(prior[1],a.state.books.get(3).fresh);
                assertTrue(a.state.album(3).stars>=1);
                assertEquals(2,a.state.album(3).stage);
            });
            tap(scene,"进入下一关");await(scene,"看义拼写  ·  首答计分");
        }
    }
    private static java.util.ArrayList<View> twins(MainActivity a){
        java.util.Map<String,java.util.ArrayList<View>> byLetter=new java.util.LinkedHashMap<>();
        groupLetters(a.u.currentPage,byLetter);
        return byLetter.values().stream().filter(v->v.size()>1).findFirst().get();
    }
    private static void groupLetters(View v,java.util.Map<String,java.util.ArrayList<View>> out){
        if(v instanceof android.widget.TextView){
            String caption=((android.widget.TextView)v).getText().toString();
            if(v.isClickable() && caption.matches("[a-z]"))out.computeIfAbsent(caption,k->new java.util.ArrayList<>()).add(v);
        }else if(v instanceof android.view.ViewGroup){
            android.view.ViewGroup g=(android.view.ViewGroup)v;
            for(int i=0;i<g.getChildCount();i++)groupLetters(g.getChildAt(i),out);
        }
    }
    private static boolean clickLetter(View v,String letter){
        if(v instanceof android.widget.TextView && v.isEnabled() && letter.contentEquals(((android.widget.TextView)v).getText())){
            v.performClick();return true;
        }
        if(v instanceof android.view.ViewGroup){
            android.view.ViewGroup group=(android.view.ViewGroup)v;
            for(int i=0;i<group.getChildCount();i++)if(clickLetter(group.getChildAt(i),letter))return true;
        }
        return false;
    }
    @Test public void clozeKeepsItsDraftAndNeverShowsAnswerOrSpeechEarly(){
        try(ActivityScenario<MainActivity> scene=ActivityScenario.launch(MainActivity.class)){
            seed(scene);openReports(scene);tap(scene,"词书测试");tap(scene,"例句填空");tap(scene,"开始测试");
            await(scene,"提交答案");
            scene.onActivity(a->{
                for(int id:a.state.books.get(3).learned.keySet()){
                    Rules.Card c=a.state.word(id);
                    assertNull(find(a.u.currentPage,c.word));
                    assertNull(find(a.u.currentPage,c.example));
                    assertNull(find(a.u.currentPage,c.bilingual.translation));
                }
                assertNull(find(a.u.currentPage,"播放美音"));
                EditText input=(EditText)findDescription(a.u.currentPage,"拼写答案");
                input.setText("wrongexample");
            });
            scene.recreate();await(scene,"wrongexample");tap(scene,"提交答案");await(scene,"回答错误");
            await(scene,"美音朗读");scene.recreate();await(scene,"英音朗读");
            await(scene,"例句跟读");await(scene,"单词跟读");
        }
    }
    @Test public void dailyRoundRestoresOnTheSameQuestionAndAwardsOnlyOnce(){
        try(ActivityScenario<MainActivity> scene=ActivityScenario.launch(MainActivity.class)){
            seed(scene);tap(scene,"挑战与练习");tap(scene,"每日挑战");tap(scene,"开始或继续挑战");
            await(scene,"例句填空  ·  首答计分");
            int[] prior=new int[3];
            scene.onActivity(a->{
                prior[0]=a.state.books.get(3).answered;prior[1]=a.state.album(3).stars;prior[2]=a.state.books.get(3).fresh;
                ((EditText)findDescription(a.u.currentPage,"拼写答案")).setText("spelling");
            });
            scene.recreate();await(scene,"spelling");tap(scene,"提交答案");await(scene,"回答错误");
            scene.recreate();tap(scene,"查看成绩");await(scene,"今日挑战完成");tap(scene,"返回学习");
            tap(scene,"每日挑战");tap(scene,"查看今日成绩");await(scene,"今日挑战完成");
            scene.onActivity(a->{
                assertEquals(prior[0]+1,a.state.books.get(3).answered);assertEquals(prior[1]+1,a.state.album(3).stars);
                assertEquals(prior[2],a.state.books.get(3).fresh);
                assertTrue(a.state.album(3).dailyDone);
            });
        }
    }
    @Test public void browsingAnotherBookDoesNotOverrideLastRatingAndStartupCanBeFixed(){
        int[] last={0};
        try(ActivityScenario<MainActivity> scene=ActivityScenario.launch(MainActivity.class)){
            await(scene,"雅思");
            scene.onActivity(a->last[0]=a.state.lastBook);
            tap(scene,"我的词书");tap(scene,"托福");tap(scene,"我的");tap(scene,"启动首页");
            scene.onActivity(a->findDescription(a.u.modal.getWindow().getDecorView(),"上次学习的词书").performClick());
        }
        try(ActivityScenario<MainActivity> scene=ActivityScenario.launch(MainActivity.class)){
            await(scene,"我的词书");
            scene.onActivity(a->assertEquals(last[0],a.book));
            tap(scene,"我的");tap(scene,"启动首页");
            scene.onActivity(a->findDescription(a.u.modal.getWindow().getDecorView(),"考研").performClick());
        }
        try(ActivityScenario<MainActivity> scene=ActivityScenario.launch(MainActivity.class)){
            await(scene,"考研");await(scene,"今日任务");
            scene.onActivity(a->assertEquals(2,a.book));
        }
    }
    @Test public void cancelingTheOnlyPriorityImmediatelyShowsAnEmptyList(){
        requireTestProfile();
        try(ActivityScenario<MainActivity> scene=ActivityScenario.launch(MainActivity.class)){
            await(scene,"雅思");
            scene.onActivity(a->a.update(db->Priority.set(db,3,6,1,true,System.currentTimeMillis()),token->a.selectTab(1)));
            idle(scene);tap(scene,"专项练习");tap(scene,"词根词缀专题");tap(scene,"优先复习 1");
            tap(scene,"取消复习");idle(scene);
            scene.onActivity(a->{
                assertTrue(a.collection().queued.isEmpty());
                assertNull(find(a.u.currentPage,"加入复习"));
                assertNull(find(a.u.currentPage,"取消复习"));
                assertNotNull(find(a.u.currentPage,"可从专题词卡或自由练习结果页加入复习"));
            });
            scene.recreate();await(scene,"可从专题词卡或自由练习结果页加入复习");
        }
    }
}
