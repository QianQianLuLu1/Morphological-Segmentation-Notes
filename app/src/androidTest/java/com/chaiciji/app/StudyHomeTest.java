package com.chaiciji.app;

import android.database.MatrixCursor;
import android.view.View;
import android.widget.LinearLayout;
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

    @Test public void feedbackSummaryKeepsTodayLearningPrimaryAndProfileIsGrouped(){
        try(ActivityScenario<MainActivity> scene=ActivityScenario.launch(MainActivity.class)){
            await(scene,"我的词书");
            scene.onActivity(a->control(a,"学习").performClick());
            await(scene,"学习反馈");
            scene.onActivity(a->{
                assertNotNull(find(a.u.currentPage,"查看学习统计"));
                assertNotNull(find(a.u.currentPage,"今日任务"));
                control(a,"我的").performClick();
            });
            await(scene,"学习设置");
            scene.onActivity(a->{
                for(String title:new String[]{"提醒与目标","数据与安全","外观与交互","关于与许可"})
                    assertNotNull(find(a.u.currentPage,title));
                assertNotNull(find(a.u.currentPage,"数据备份与恢复"));
                assertNotNull(find(a.u.currentPage,"学习提醒"));
            });
        }
    }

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
                    View header=control(a,"学习模式");
                    header.performClick();
                    OneShotPreDrawListener.add(header,()->header.post(laidOut::countDown));
                });
                assertTrue(laidOut.await(5,TimeUnit.SECONDS));
                scene.onActivity(a->{
                    View action=control(a,"学习新词"),header=control(a,"学习模式");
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
                assertNull(textStartingWith(a.u.currentPage,"预计还需"));
                state.modes.get(2).put(3,new Rules.Progress(3,1,0,0));
                a.screens.refreshCounts();
                assertNotNull(find(a.u.currentPage,"还有 1 项到期复习"));
                assertNotNull(find(a.u.currentPage,"预计还需 1 分钟"));
                assertNotNull(find(a.u.currentPage,"开始今日学习"));
                state.modes.get(2).clear();
                a.screens.refreshCounts();
                assertNull(textStartingWith(a.u.currentPage,"预计还需"));
                o.plan=null;o.required=10;o.fresh=10;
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
                assertNull(textStartingWith(a.u.currentPage,"预计还需"));
                assertTrue(control(a,"继续拆卡").isEnabled());
                state.modes.get(1).put(2,new Rules.Progress(2,1,0,0));
                a.screens.refreshCounts();
                assertNotNull(find(a.u.currentPage,"开始今日学习"));
                assertNotNull(find(a.u.currentPage,"先复习 1 项，还有 1 个新词需拆卡"));
                assertNotNull(find(a.u.currentPage,"预计还需 1 分钟"));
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
                state.learning.mistakes=2;
                state.mastery.record(0,2,1,false,1,1,2,2);
                state.mastery.record(1,-1,2,false,1,2,2,2);
                for(int id=1;id<=7;id++)state.modes.get(id%3).put(id,new Rules.Progress(id,1,0,0));
                a.state=state;
                a.selectTab(1);
                View page=a.u.currentPage;
                assertNotNull(find(page,"优先练这 1 个"));
                assertNotNull(find(page,"1 个词自评已掌握，近期实测答错"));
                assertNull(find(page,"词根词缀专题"));
                assertNull(find(page,"语境阅读"));
                control(a,"专项练习").performClick();
                assertNull(find(page,"薄弱词"));
                control(a,"复习巩固").performClick();
                assertNull(find(page,"单词测试"));
                assertNull(find(page,"学习统计"));
                control(a,"测试与统计").performClick();
                for(String text:new String[]{"今日任务","新词 6 / 10","先复习 7 项，再学 4 个新词",
                        "预计还需 4 分钟","开始今日学习","薄弱词","建议巩固","单词测试","错词本","学习统计","测试与统计","拆词练习","词根词缀专题","学习模式","挑战与练习"})
                    assertNotNull(text,find(page,text));
                View weak=control(a,"薄弱词"),wrong=control(a,"错词本"),missed=control(a,"建议巩固");
                assertSame(weak.getParent(),wrong.getParent());
                assertSame(weak.getParent(),missed.getParent());
                assertNotNull(find(weak,"0"));assertNotNull(find(wrong,"2"));assertNotNull(find(missed,"1"));
                assertSame(control(a,"单词测试").getParent(),control(a,"学习统计").getParent());
                assertNotSame(weak.getParent(),control(a,"单词测试").getParent());
                assertNull(find(page,"学习新词"));
                assertNull(find(page,"每日挑战"));
                control(a,"学习模式").performClick();
                int previous=a.mode;
                control(a,"挑战").performClick();
                assertNotNull(find(page,"学习新词"));
                assertNotNull(textStartingWith(page,"本模式暂无待学新词"));
                assertNotNull(find(page,"先复习 7 项，再学 4 个新词"));
                assertNotNull(find(page,"预计还需 4 分钟"));
                control(a,Rules.MODES[previous]).performClick();
                control(a,"挑战与练习").performClick();
                assertNotNull(find(page,"每日挑战"));
                assertNotNull(find(page,"拼写闯关"));
            });
            scene.recreate();await(scene,"学习新词");await(scene,"每日挑战");
            scene.onActivity(a->{
                assertNotNull(find(a.u.currentPage,"语境阅读"));
                control(a,"专项练习").performClick();
                assertNull(find(a.u.currentPage,"拆词练习"));
                assertNotNull(find(a.u.currentPage,"薄弱词"));
                control(a,"复习巩固").performClick();
                assertNull(find(a.u.currentPage,"薄弱词"));
                control(a,"学习模式").performClick();
                assertNull(find(a.u.currentPage,"学习新词"));
                assertNotNull(find(a.u.currentPage,"每日挑战"));
                control(a,"挑战与练习").performClick();
                assertNull(find(a.u.currentPage,"每日挑战"));
            });
        }
    }

    @Test public void topicExpansionBelongsToEachBook(){
        try(ActivityScenario<MainActivity> scene=ActivityScenario.launch(MainActivity.class)){
            await(scene,"专项练习");
            scene.onActivity(a->{
                control(a,"专项练习").performClick();
                assertNotNull(find(a.u.currentPage,"语境阅读"));
                a.openBook(3);
            });
            await(scene,"雅思");
            scene.onActivity(a->{
                assertNull(find(a.u.currentPage,"语境阅读"));
                control(a,"专项练习").performClick();
            });
            scene.recreate();await(scene,"语境阅读");
            scene.onActivity(a->{
                control(a,"专项练习").performClick();a.openBook(0);
            });
            openReports(scene);await(scene,"拆词练习");
        }
    }

    @Test public void emptyCustomBookDoesNotPromiseTimeOrOfferPacks(){
        try(ActivityScenario<MainActivity> scene=ActivityScenario.launch(MainActivity.class)){
            await(scene,"我的词书");
            scene.onActivity(a->{
                try(MatrixCursor cursor=new MatrixCursor(new String[]{"id","name","target","exam","reserve"})){
                    cursor.addRow(new Object[]{Books.FIRST_CUSTOM,"空词书",10,null,0});
                    assertTrue(cursor.moveToFirst());
                    Books.Volume book=new Books.Volume(cursor,a.state.learning.date,a.state.dictionary);
                    book.required=10;
                    LinearLayout body=a.u.col();
                    new StudyHome(a.screens).daily(body,book,true,()->{});
                    assertNotNull(find(body,"添加第一个单词"));
                    assertNull(find(body,"自己拆包"));
                    assertNull(textStartingWith(body,"预计还需"));
                    book.fresh=book.required;
                    assertFalse(StudyHome.offerQuickQuiz(book,System.currentTimeMillis()));
                }
            });
        }
    }

    @Test public void quickQuizOnlyReplacesProgressAfterTodaysTasksAndYieldsToDueReviews(){
        try(ActivityScenario<MainActivity> scene=ActivityScenario.launch(MainActivity.class)){
            await(scene,"我的词书");
            scene.onActivity(a->{
                long now=System.currentTimeMillis();
                for(int id=1;id<Books.FIRST_CUSTOM;id++){
                    try(MatrixCursor cursor=new MatrixCursor(new String[]{"id","name","target","exam","reserve"})){
                        cursor.addRow(new Object[]{id,WordIndex.NAMES[id],10,null,0});
                        assertTrue(cursor.moveToFirst());
                        Books.Volume v=new Books.Volume(cursor,Learning.day(now),a.state.dictionary);
                        StudyHome dashboard=new StudyHome(a.screens);
                        LinearLayout body=a.u.col();
                        dashboard.daily(body,v,true,()->{});
                        assertNotNull(find(body,"查看学习进度"));
                        assertNull(find(body,"测测今天学的词"));
                        v.repeated=1;
                        dashboard.refresh(v,now);
                        assertNotNull(find(body,"测测今天学的词"));
                        assertFalse(StudyHome.offerQuickQuiz(v,Learning.tomorrow(now)));
                        v.required=1;
                        dashboard.refresh(v,now);
                        assertNotNull(find(body,"开始今日学习"));
                        v.fresh=1;
                        int card=v.words.get(0).id;
                        v.learned.put(card,new Rules.Progress(card,1,1,now+1));
                        dashboard.refresh(v,now);
                        assertNotNull(find(body,"测测今天学的词"));
                        dashboard.refresh(v,now+1);
                        assertNull(find(body,"测测今天学的词"));
                        assertNotNull(find(body,"开始今日学习"));
                    }
                }
            });
        }
    }

    @Test public void missedShortcutReturnsToTheSameDashboardAfterRotation(){
        try(ActivityScenario<MainActivity> scene=ActivityScenario.launch(MainActivity.class)){
            await(scene,"我的词书");
            scene.onActivity(a->{
                control(a,"挑战与练习").performClick();
                control(a,"复习巩固").performClick();
                control(a,"建议巩固").performClick();
                assertEquals("drillList",a.screens.route);
            });
            scene.recreate();await(scene,"建议巩固");
            scene.onActivity(a->{
                assertEquals("drillList",a.screens.route);
                a.getOnBackPressedDispatcher().onBackPressed();
            });
            await(scene,"每日挑战");
            scene.onActivity(a->{
                assertEquals(0,a.book);
                assertNotNull(find(a.u.currentPage,"今日任务"));
            });
        }
    }
}
