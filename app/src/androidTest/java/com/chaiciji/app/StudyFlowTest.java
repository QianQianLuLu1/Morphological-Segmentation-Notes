package com.chaiciji.app;

import android.view.*;
import android.widget.EditText;
import android.widget.TextView;
import androidx.test.core.app.ActivityScenario;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;
import static org.junit.Assert.*;
import static com.chaiciji.app.InteractionTest.*;

public class StudyFlowTest {
    @org.junit.Rule public final TestHome home=new TestHome(0);
    @Test public void wordPartsFilterCombinesWithCourseAndSurvivesRotation(){
        try(ActivityScenario<MainActivity> scene=ActivityScenario.launch(MainActivity.class)){
            click(scene,"图鉴");click(scene,"清除筛选");
            click(scene,"有拆解");await(scene,"共 1767 张");
            click(scene,"六级");await(scene,"共 502 张");
            scene.recreate();await(scene,"共 502 张");
            click(scene,"清除筛选");await(scene,"共 5377 张");
        }
    }
    private void choose(ActivityScenario<MainActivity> scene,String label){
        scene.onActivity(a->{
            View row=findDescription(a.u.modal.getWindow().getDecorView(),label);
            assertNotNull(label,row);row.performClick();
        });
    }
    @Test public void searchReadsWordsWithoutCollectingAndKeepsInputOnRotation(){
        try(ActivityScenario<MainActivity> scene=ActivityScenario.launch(MainActivity.class)){
            click(scene,"图鉴");await(scene,"收藏图鉴");
            int[] prior=new int[1];
            scene.onActivity(a->{
                prior[0]=a.state.draws;
                View search=findDescription(a.u.currentPage,"搜索单词");
                assertNotNull(search);search.performClick();
            });
            await(scene,"查单词");
            scene.onActivity(a->((EditText)findDescription(a.u.currentPage,"输入英文或中文")).setText("  ImPossIble "));
            await(scene,"找到 1 条结果");
            click(scene,"impossible");await(scene,"拆词记忆");
            scene.recreate();await(scene,"词典详情");await(scene,"impossible");
            scene.onActivity(a->{assertEquals(prior[0],a.state.draws);a.getOnBackPressedDispatcher().onBackPressed();});
            await(scene,"查单词");await(scene,"impossible");
            scene.onActivity(a->((EditText)findDescription(a.u.currentPage,"输入英文或中文")).setText("不可能的"));
            await(scene,"impossible");
            scene.onActivity(a->assertEquals(prior[0],a.state.draws));
        }
    }
    @Test public void examFrequenciesFilterAndResetWithoutUnlockingCards(){
        try(ActivityScenario<MainActivity> scene=ActivityScenario.launch(MainActivity.class)){
            click(scene,"图鉴");click(scene,"清除筛选");
            click(scene,"高频筛选");choose(scene,"四级阅读高频");await(scene,"共 643 张");
            scene.recreate();await(scene,"共 643 张");
            click(scene,"四级高频");choose(scene,"六级真题高频");await(scene,"共 1314 张");
            click(scene,"清除筛选");await(scene,"共 5377 张");
        }
    }
    @Test public void rootSamplesDeduplicateSpellingsAndGlossesWithoutDroppingSenses(){
        try(ActivityScenario<MainActivity> scene=ActivityScenario.launch(MainActivity.class)){
            click(scene,"学习");click(scene,"专项练习");click(scene,"词根词缀专题");click(scene,"词根");
            scene.onActivity(a->((EditText)findDescription(a.u.currentPage,"搜索构词")).setText("TRACT"));
            await(scene,"abstract   ·   attract   ·   contract");
            click(scene,"tract");await(scene,"8 张词卡");
            click(scene,"专题学习");await(scene,"1 / 8");
            scene.onActivity(a->{
                View page=a.u.currentPage;
                View back=findDescription(page,"返回");
                assertTrue(back.requestFocusFromTouch());
                control(a,"查看答案").performClick();
                View next=control(a,"下一个");
                next.performClick();
                next.performClick();
                assertSame(page,a.u.currentPage);
                assertSame(back,findDescription(page,"返回"));
                assertTrue(back.isFocused());
                assertNotNull(find(page,"2 / 8"));
                assertNotNull(find(page,"查看答案"));
                assertNull(find(page,"拆词记忆"));
                assertNull(find(page,"下一个"));
            });
        }
    }
    @Test public void rootsOfferRelatedWordsAndAnUnscoredStudySession(){
        try(ActivityScenario<MainActivity> scene=ActivityScenario.launch(MainActivity.class)){
            click(scene,"学习");click(scene,"专项练习");click(scene,"词根词缀专题");await(scene,"前缀");
            click(scene,"后缀");
            scene.onActivity(a->((EditText)findDescription(a.u.currentPage,"搜索构词")).setText("-ATE"));
            await(scene,"-ate");click(scene,"-ate");
            click(scene,"专题学习");await(scene,"查看答案");
            scene.onActivity(a->{
                assertNull(find(a.u.currentPage,"拆词记忆"));
                assertNull(find(a.u.currentPage,"加入复习"));
                assertNull(find(a.u.currentPage,"联想记忆"));
            });
            click(scene,"查看答案");await(scene,"拆词记忆");
            click(scene,"加入复习");await(scene,"取消复习");
            scene.recreate();await(scene,"下一个");click(scene,"取消复习");await(scene,"加入复习");
            click(scene,"下一个");await(scene,"查看答案");
        }
    }
    @Test public void medalsExplainTheFourIndependentCollections(){
        try(ActivityScenario<MainActivity> scene=ActivityScenario.launch(MainActivity.class)){
            click(scene,"我的");click(scene,"成就中心");await(scene,"金卡收藏家");
            scene.recreate();await(scene,"记忆大师");
            readable(scene,"收集达人","坚持学习","记忆大师","金卡收藏家");
        }
    }
    @Test public void dailyActionsRemainVisibleAndIndependentFromMode(){
        try(ActivityScenario<MainActivity> scene=ActivityScenario.launch(MainActivity.class)){
            click(scene,"学习");await(scene,"开始今日学习");
            readable(scene,"开始今日学习","自己拆包","每日目标");
            click(scene,"学习模式");click(scene,"挑战");
            scene.recreate();await(scene,"开始今日学习");
            click(scene,"自己拆包");await(scene,"单抽");
            click(scene,"学习");click(scene,"入门");
        }
    }
    @Test public void todaysSessionSurvivesRecreationButDoesNotStartTomorrowAutomatically(){
        requireTestProfile();
        try(ActivityScenario<MainActivity> scene=ActivityScenario.launch(MainActivity.class)){
            click(scene,"学习");await(scene,"开始今日学习");
            int[] prior={0};
            scene.onActivity(a->{
                Learning.Overview o=a.state.learning;
                if(o.needed()==0 && o.plan==null){
                    prior[0]=o.target;
                    a.update(store->Learning.target(store.getWritableDatabase(),o.fresh+1,System.currentTimeMillis()),ignored->{});
                }
            });
            committed(scene);
            click(scene,"开始今日学习");await(scene,"今日学习");
            scene.recreate();await(scene,"今日学习");
            // Simulate an Activity saved before midnight then restored on the next day.
            scene.onActivity(a->a.state.learning.date--);
            scene.recreate();await(scene,"开始今日学习");
            scene.onActivity(a->assertEquals(Learning.day(System.currentTimeMillis()),a.state.learning.date));
            if(prior[0]>0){
                scene.onActivity(a->a.update(store->Learning.target(store.getWritableDatabase(),prior[0],System.currentTimeMillis()),ignored->{}));
                committed(scene);
            }
        }
    }
    @Test public void examDayExplainsRevisionAndTomorrowInsteadOfReportingAnInvalidPlan(){
        requireTestProfile();
        try(ActivityScenario<MainActivity> scene=ActivityScenario.launch(MainActivity.class)){
            click(scene,"学习");await(scene,"开始今日学习");
            long now=System.currentTimeMillis(),today=Learning.day(now);
            scene.onActivity(a->a.update(store->Learning.plan(store.getWritableDatabase(),
                    ExamPlan.start(1,today,1,today-3),now-3*Rules.DAY),ignored->a.selectTab(1)));
            committed(scene);
            try{
                click(scene,"每日目标");click(scene,"备考计划");await(scene,"今天考试");
                scene.onActivity(a->{
                    assertFalse(control(a,"保存计划").isEnabled());
                    assertNull(find(a.u.currentPage,"计划待调整"));
                    assertNotNull(textStartingWith(a.u.currentPage,"今天只安排到期复习"));
                });
            }finally{
                scene.onActivity(a->{
                    int target=a.state.learning.target;
                    a.update(store->Learning.target(store.getWritableDatabase(),target,now),ignored->{});
                });
                committed(scene);
            }
        }
    }
    @Test public void prepDraftSurvivesRotationAndCanBeCancelled(){
        try(ActivityScenario<MainActivity> scene=ActivityScenario.launch(MainActivity.class)){
            click(scene,"学习");click(scene,"每日目标");click(scene,"备考计划");
            click(scene,"六级新增");
            scene.onActivity(a->((EditText)findDescription(a.u.currentPage,"预留复习天数")).setText("9"));
            scene.recreate();await(scene,"保存计划");
            scene.onActivity(a->{
                checkOrientation(a);
                assertTrue(control(a,"六级新增").isSelected());
                assertNotNull(find(a.u.currentPage,"9"));
                a.getOnBackPressedDispatcher().onBackPressed();
            });
            await(scene,"保存目标");
        }
    }
    @Test public void shortcutArtworkDoesNotClipAtCanvasEdges(){
        for(int icon:new int[]{Ui.GRAPH,Ui.QUIZ,Ui.ARCHIVE,Ui.MISTAKES,Ui.TARGET,Ui.AUDIO}){
            Ui.Icon view=new Ui.Icon(InstrumentationRegistry.getInstrumentation().getTargetContext(),icon,Ui.INK);
            view.layout(0,0,96,96);
            android.graphics.Bitmap pixels=android.graphics.Bitmap.createBitmap(96,96,android.graphics.Bitmap.Config.ARGB_8888);
            view.draw(new android.graphics.Canvas(pixels));
            for(int i=0;i<96;i++){
                assertEquals("Icon "+icon+" exceeds bottom",0,pixels.getPixel(i,95));
                assertEquals("Icon "+icon+" exceeds right",0,pixels.getPixel(95,i));
            }
            pixels.recycle();
        }
    }
    private void click(ActivityScenario<MainActivity> scene,String label){
        await(scene,label);scene.onActivity(a->control(a,label).performClick());
    }
    private void settle(){InstrumentationRegistry.getInstrumentation().waitForIdleSync();}
    private void committed(ActivityScenario<MainActivity> scene){
        long limit=android.os.SystemClock.uptimeMillis()+6000;
        java.util.concurrent.atomic.AtomicBoolean idle=new java.util.concurrent.atomic.AtomicBoolean();
        do{
            scene.onActivity(a->idle.set(!a.busy));
            if(idle.get())return;
            android.os.SystemClock.sleep(30);
        }while(android.os.SystemClock.uptimeMillis()<limit);
        fail("Rating was not committed");
    }
    private void readable(ActivityScenario<MainActivity> scene,String... labels){
        settle();
        scene.onActivity(a->{
            checkOrientation(a);
            for(String label:labels)assertReadable((TextView)find(a.u.currentPage,label));
        });
    }
    private static void checkOrientation(MainActivity a){
        if("true".equals(InstrumentationRegistry.getArguments().getString("requireLandscape")))
            assertTrue("Expected the landscape layout",a.u.wide());
    }
    @Test public void reportAndGoalTextFitsSmallScreensAtLargeFontSizes(){
        try(ActivityScenario<MainActivity> scene=ActivityScenario.launch(MainActivity.class)){
            click(scene,"学习");click(scene,"每日目标");await(scene,"保存目标");
            readable(scene,"5 词","10 词","20 词","30 词","保存目标","入门","进阶","挑战");
            scene.onActivity(a->a.getOnBackPressedDispatcher().onBackPressed());
            openReports(scene);click(scene,"学习统计");await(scene,"打卡日历");
            readable(scene,"累计已学","累计复习","学习天数","最长连续","新词","复习","测试答对","掌握程度","自评掌握","实测确认");
            scene.onActivity(a->{
                assertReadable(textStartingWith(a.u.currentPage,"连续 "));
                assertReadable(textStartingWith(a.u.currentPage,"达标 "));
            });
            click(scene,"近 30 天");readable(scene,"今天","近 30 天");
            scene.onActivity(a->a.getOnBackPressedDispatcher().onBackPressed());
            click(scene,"单词测试");await(scene,"开始测试");
            readable(scene,"5 题","20 题","听音拼写","中文选词","混合测试","开始测试");
        }
    }
    @Test public void switchingStatisticsBetweenBooksPreservesRangeAndSeparatesCetModes(){
        try(ActivityScenario<MainActivity> scene=ActivityScenario.launch(MainActivity.class)){
            click(scene,"我的");click(scene,"学习统计");click(scene,"近 30 天");
            click(scene,"全部词书");choose(scene,"高考");await(scene,"学习日历");
            scene.recreate();await(scene,"高考");await(scene,"学习日历");settle();
            scene.onActivity(a->{
                assertTrue(control(a,"近 30 天").isSelected());
                assertNull(find(a.u.currentPage,"入门"));
            });
            click(scene,"历史成绩");await(scene,"高考");
            scene.onActivity(a->a.getOnBackPressedDispatcher().onBackPressed());
            click(scene,"高考");choose(scene,"四六级");click(scene,"进阶");
            scene.recreate();await(scene,"进阶");settle();
            readable(scene,"自评掌握","实测确认");
            scene.onActivity(a->assertTrue(control(a,"进阶").isSelected()));
            click(scene,"四六级");choose(scene,"全部词书");await(scene,"打卡日历");
        }
    }
    @Test public void statsAndGoalSurviveRecreationAndKeyboardInput(){
        try(ActivityScenario<MainActivity> scene=ActivityScenario.launch(MainActivity.class)){
            click(scene,"学习");click(scene,"每日目标");await(scene,"保存目标");
            scene.onActivity(a->((EditText)findDescription(a.u.currentPage,"每日新词目标")).setText("26"));
            scene.recreate();await(scene,"保存目标");
            scene.onActivity(a->{
                assertNotNull(find(a.u.currentPage,"26"));
                a.getOnBackPressedDispatcher().onBackPressed();
            });
            openReports(scene);click(scene,"学习统计");click(scene,"近 30 天");await(scene,"打卡日历");
            scene.recreate();await(scene,"学习趋势");settle();
            scene.onActivity(a->assertTrue(control(a,"近 30 天").isSelected()));
            click(scene,"历史成绩");await(scene,"历史成绩");
        }
    }
    @Test public void oneWrongAnswerSurvivesRecreationAndOpensTargetedPractice(){
        requireTestProfile();
        try(ActivityScenario<MainActivity> scene=ActivityScenario.launch(MainActivity.class)){
            click(scene,"抽卡");await(scene,"单抽");scene.onActivity(a->a.mode=0);
            collect(scene);
            click(scene,"学习");click(scene,"学习模式");click(scene,"入门");click(scene,"学习新词");click(scene,"记住了");
            committed(scene);
            scene.onActivity(a->{if(find(a.u.currentPage,"单词测试")==null)a.getOnBackPressedDispatcher().onBackPressed();});
            openReports(scene);
            click(scene,"单词测试");click(scene,"听音拼写");click(scene,"开始测试");await(scene,"提交答案");
            scene.onActivity(a->{
                EditText input=(EditText)findDescription(a.u.currentPage,"拼写答案");
                checkOrientation(a);
                assertNotNull(input);
                if(a.u.wide() && a.getResources().getConfiguration().screenHeightDp>=320){
                    View send=control(a,"提交答案");android.graphics.Rect visible=new android.graphics.Rect();
                    assertTrue("Submission is reachable",send.getGlobalVisibleRect(visible));
                    assertEquals("Show the whole submission control in landscape",send.getHeight(),visible.height());
                }
                assertNull(findDescription(a.u.currentPage,"播放英音，"));
                input.setText("wrongwrongwrong");
            });
            scene.recreate();await(scene,"提交答案");
            scene.onActivity(a->assertNotNull(find(a.u.currentPage,"wrongwrongwrong")));
            click(scene,"提交答案");await(scene,"回答错误");settle();
            scene.recreate();await(scene,"回答错误");
            scene.onActivity(a->{
                assertTrue(a.state.learning.mistakes>0);
                a.getOnBackPressedDispatcher().onBackPressed();
            });
            await(scene,"开始测试");
            scene.onActivity(a->a.getOnBackPressedDispatcher().onBackPressed());
            click(scene,"复习巩固");click(scene,"错词本");click(scene,"错词专项练习");await(scene,"开始测试");
        }
    }
    @Test public void associationsOpenAReadableWordWithoutEnrollingIt(){
        try(ActivityScenario<MainActivity> scene=ActivityScenario.launch(MainActivity.class)){
            await(scene,"我的词书");
            scene.onActivity(a->findDescription(a.u.currentPage,"搜索单词").performClick());
            await(scene,"查单词");
            scene.onActivity(a->((EditText)findDescription(a.u.currentPage,"输入英文或中文")).setText("Accept"));
            click(scene,"accept");await(scene,"联想记忆");
            click(scene,"except");
            scene.onActivity(a->{
                View dialog=a.u.modal.getWindow().getDecorView();
                assertNotNull(find(dialog,"except"));assertNotNull(find(dialog,"关闭"));
                a.u.modal.dismiss();
                assertNotNull(find(a.u.currentPage,"accept"));
            });
        }
    }
}
