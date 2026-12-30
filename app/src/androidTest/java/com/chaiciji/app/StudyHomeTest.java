package com.chaiciji.app;

import android.view.View;
import android.widget.ScrollView;
import androidx.core.view.OneShotPreDrawListener;
import androidx.test.core.app.ActivityScenario;
import java.util.Arrays;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.Rule;
import org.junit.Test;
import static com.chaiciji.app.InteractionTest.*;
import static org.junit.Assert.*;

public class StudyHomeTest {
    @Rule public final TestHome home=new TestHome(0);

    @Test public void expandedModeActionsClearTheFloatingNavigation() throws Exception {
        try(ActivityScenario<MainActivity> scene=ActivityScenario.launch(MainActivity.class)){
            await(scene,"我的词书");
            boolean[] reduced=new boolean[1];
            CountDownLatch laidOut=new CountDownLatch(1);
            try{
                scene.onActivity(a->{
                    reduced[0]=a.prefs.getBoolean("reduced",false);
                    a.prefs.edit().putBoolean("reduced",true).apply();
                    a.motionPreferenceChanged();
                    View header=control(a,"分模式学习");
                    header.performClick();
                    OneShotPreDrawListener.add(header,()->header.post(laidOut::countDown));
                });
                assertTrue(laidOut.await(5,TimeUnit.SECONDS));
                scene.onActivity(a->{
                    View action=control(a,"学习新词"),header=control(a,"分模式学习");
                    View parent=action;
                    while(!(parent instanceof ScrollView))parent=(View)parent.getParent();
                    int[] window=new int[2],button=new int[2],start=new int[2];
                    parent.getLocationInWindow(window);action.getLocationInWindow(button);header.getLocationInWindow(start);
                    int room=parent.getHeight()-parent.getPaddingBottom();
                    assertTrue("Section header scrolled out of view",start[1]>=window[1]);
                    if(button[1]+action.getHeight()-start[1]<=room)
                        assertTrue("Mode action is behind navigation",button[1]+action.getHeight()<=window[1]+room);
                });
            }finally{
                scene.onActivity(a->{
                    a.prefs.edit().putBoolean("reduced",reduced[0]).apply();a.motionPreferenceChanged();
                });
            }
        }
    }

    @Test public void noFalseCheckInDuringReviewPeriodAndDueWorkReappears(){
        try(ActivityScenario<MainActivity> scene=ActivityScenario.launch(MainActivity.class)){
            await(scene,"我的词书");
            scene.onActivity(a->{
                Store.State state=new Store.State(new Store.Catalog(Arrays.asList(a.state.cards),"demo"),
                        new int[a.state.copies.length],a.state.books);
                a.state=state;
                Learning.Overview o=state.learning;
                o.plan=new ExamPlan(1,o.date,2);
                o.required=0;o.remaining=4;
                a.selectTab(1);
                assertNotNull(find(a.u.currentPage,"复习期，暂无到期任务"));
                assertNull(find(a.u.currentPage,"今日任务已完成"));
                assertNull(find(a.u.currentPage,"开始今日学习"));
                state.modes.get(2).put(3,new Rules.Progress(3,1,0,0));
                a.screens.refreshCounts();
                assertNotNull(find(a.u.currentPage,"还有 1 项到期复习"));
                assertNotNull(find(a.u.currentPage,"开始今日学习"));
                state.modes.get(2).clear();o.plan=null;o.required=10;o.fresh=10;
                o.achieved=true;state.album(0).goalToday=true;
                a.selectTab(1);
                assertNotNull(find(a.u.currentPage,"今日任务已完成"));
                assertNotNull(find(a.u.currentPage,"回顾今日学习"));
                assertNotNull(textStartingWith(a.u.currentPage,"本书达标"));
            });
        }
    }

    @Test public void onlyUnrevealedSlotsThatBlockTheGoalReplaceTheStartAction(){
        try(ActivityScenario<MainActivity> scene=ActivityScenario.launch(MainActivity.class)){
            await(scene,"我的词书");
            scene.onActivity(a->{
                Store.State state=new Store.State(new Store.Catalog(Arrays.asList(a.state.cards),"demo"),
                        new int[a.state.copies.length],a.state.books);
                a.state=state;
                state.active=new Store.Pack(1,0,0,5,4,new int[]{1,2,3,4,5});
                state.learning.required=1;state.learning.remaining=2;
                a.selectTab(1);
                assertNotNull(find(a.u.currentPage,"开始今日学习"));
                assertNotNull(find(a.u.currentPage,"继续拆卡"));
                state.learning.remaining=1;
                a.selectTab(1);
                assertNull(find(a.u.currentPage,"开始今日学习"));
                assertNotNull(find(a.u.currentPage,"剩余新词在未拆完的卡包里"));
                assertTrue(control(a,"继续拆卡").isEnabled());
                state.modes.get(1).put(2,new Rules.Progress(2,1,0,0));
                a.screens.refreshCounts();
                assertNotNull(find(a.u.currentPage,"开始今日学习"));
                assertNotNull(find(a.u.currentPage,"先复习 1 项，还有 1 个新词需拆卡"));
            });
        }
    }

    @Test public void dailyProgressIsIndependentOfTheSelectedMode(){
        try(ActivityScenario<MainActivity> scene=ActivityScenario.launch(MainActivity.class)){
            await(scene,"我的词书");
            scene.onActivity(a->{
                // A read-only example. Changing the mode must not change the daily queue.
                Store.State state=new Store.State(new Store.Catalog(Arrays.asList(a.state.cards),"demo"),
                        new int[a.state.copies.length],a.state.books);
                state.learning.fresh=6;
                state.learning.required=10;
                for(int id=1;id<=7;id++)state.modes.get(id%3).put(id,new Rules.Progress(id,1,0,0));
                a.state=state;
                a.selectTab(1);
                View page=a.u.currentPage;
                for(String text:new String[]{"今日任务","新词 6 / 10","先复习 7 项，再学 4 个新词",
                        "开始今日学习","薄弱词","单词测试","错词本","学习统计","词根词缀专题","分模式学习","更多练习"})
                    assertNotNull(text,find(page,text));
                assertNull(find(page,"学习新词"));
                assertNull(find(page,"每日挑战"));
                control(a,"分模式学习").performClick();
                int previous=a.mode;
                control(a,"挑战").performClick();
                assertNotNull(find(page,"学习新词"));
                assertNotNull(textStartingWith(page,"本模式暂无待学新词"));
                assertNotNull(find(page,"先复习 7 项，再学 4 个新词"));
                control(a,Rules.MODES[previous]).performClick();
                control(a,"更多练习").performClick();
                assertNotNull(find(page,"每日挑战"));
                assertNotNull(find(page,"拼写闯关"));
            });
            scene.recreate();await(scene,"学习新词");await(scene,"每日挑战");
            scene.onActivity(a->{
                control(a,"分模式学习").performClick();
                assertNull(find(a.u.currentPage,"学习新词"));
                assertNotNull(find(a.u.currentPage,"每日挑战"));
                control(a,"更多练习").performClick();
                assertNull(find(a.u.currentPage,"每日挑战"));
            });
        }
    }
}
