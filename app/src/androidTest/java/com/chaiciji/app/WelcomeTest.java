package com.chaiciji.app;

import android.content.SharedPreferences;
import android.widget.EditText;
import androidx.test.core.app.ActivityScenario;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.*;
import static com.chaiciji.app.InteractionTest.*;
import static org.junit.Assert.*;

public class WelcomeTest {
    @Rule public final TestHome home=new TestHome(-1);
    private SharedPreferences prefs;
    private int oldStart;
    @Before public void enable(){
        prefs=InstrumentationRegistry.getInstrumentation().getTargetContext().getSharedPreferences("preferences",0);
        oldStart=prefs.getInt("firstBook",-1);
        prefs.edit().putBoolean("welcomePending",true).remove("firstBook").apply();
    }
    @After public void reset(){
        SharedPreferences.Editor e=prefs.edit().putBoolean("welcomePending",false);
        if(oldStart<0)e.remove("firstBook");else e.putInt("firstBook",oldStart);
        e.apply();
    }
    @Test public void customGoalSurvivesRotationAndOnlyChangesChosenBook() throws InterruptedException {
        requireTestProfile();
        int[] before=new int[3];
        ExamPlan[] plan=new ExamPlan[1];
        try(ActivityScenario<MainActivity> scene=ActivityScenario.launch(MainActivity.class)){
            await(scene,"选择词书");
            scene.onActivity(a->{
                before[0]=a.state.learning.target;
                before[1]=a.state.books.get(3).target;
                plan[0]=a.state.books.get(3).plan;
                before[2]=a.state.draws;
                for(String name:WordIndex.NAMES)assertNotNull(control(a,name));
                assertTrue(control(a,"四六级").isSelected());
                assertTrue(control(a,"10 个").isSelected());
                control(a,"雅思").performClick();
                control(a,"自定义").performClick();
                EditText input=(EditText)findDescription(a.u.currentPage,"每日新词数");
                input.setText("0");control(a,"开始学习").performClick();
                assertTrue(prefs.getBoolean("welcomePending",false));
                assertNotNull(input.getError());
                input.setText("17");
            });
            scene.recreate();await(scene,"17");
            recreateDuringRestore(scene);await(scene,"17");
            scene.onActivity(a->{
                assertTrue(control(a,"雅思").isSelected());
                control(a,"开始学习").performClick();
            });
            await(scene,"词书计划");
            scene.onActivity(a->{
                assertFalse(prefs.getBoolean("welcomePending",true));
                assertEquals(3,prefs.getInt("firstBook",-1));
                assertEquals(3,a.book);
                assertEquals(17,a.state.books.get(3).target);
                assertEquals(before[0],a.state.learning.target);
                assertEquals(before[2],a.state.draws);
                a.update(local->Books.goal(local,3,before[1],plan[0],System.currentTimeMillis()),x->a.openBook(0));
            });
            await(scene,"我的词书");
        }
    }
    @Test public void skipDiscardsDraftAndDoesNotReopen(){
        try(ActivityScenario<MainActivity> scene=ActivityScenario.launch(MainActivity.class)){
            await(scene,"选择词书");
            scene.onActivity(a->{
                control(a,"托福").performClick();control(a,"20 个").performClick();
                control(a,"跳过").performClick();
            });
            await(scene,"我的词书");
            scene.onActivity(a->{
                assertFalse(prefs.getBoolean("welcomePending",true));
                assertEquals(0,a.book);
            });
            scene.recreate();await(scene,"我的词书");
            scene.onActivity(a->assertNull(find(a.u.currentPage,"选择词书")));
        }
    }
}
