package com.chaiciji.app;

import android.view.View;
import android.widget.EditText;
import androidx.test.core.app.ActivityScenario;
import org.junit.Test;
import static org.junit.Assert.*;
import static com.chaiciji.app.InteractionTest.*;

public class BookFlowTest {
    @org.junit.Rule public final TestHome home=new TestHome(0);
    private static void click(ActivityScenario<MainActivity> scene,String name){
        await(scene,name);scene.onActivity(a->control(a,name).performClick());
    }
    private static void type(ActivityScenario<MainActivity> scene,String name,String text){
        scene.onActivity(a->{
            View field=findDescription(a.u.currentPage,name);
            assertNotNull(name,field);((EditText)field).setText(text);
        });
    }
    private static void back(ActivityScenario<MainActivity> scene){
        scene.onActivity(a->a.getOnBackPressedDispatcher().onBackPressed());
    }
    @Test public void quickQuizCanFinishEarlyRotateAndRetryWithoutCountingSkippedQuestions(){
        requireTestProfile();
        try(ActivityScenario<MainActivity> scene=ActivityScenario.launch(MainActivity.class)){
            click(scene,"我的词书");click(scene,"高考");await(scene,"词书计划");
            int[] before=new int[3];
            scene.onActivity(a->{
                Books.Volume v=a.state.books.get(1);
                before[0]=v.fresh;before[1]=v.answered;before[2]=a.state.books.get(2).answered;
            });
            click(scene,"词书计划");await(scene,"保存目标");
            type(scene,"每日新词数",""+(before[0]+2));click(scene,"保存目标");
            click(scene,"挑战与练习");click(scene,"学新词");
            for(int i=0;i<2;i++){click(scene,"查看答案");click(scene,"记住了");}
            scene.recreate();await(scene,"今日收获");
            scene.onActivity(a->assertNotNull(textStartingWith(a.u.currentPage,"下次复习")));
            click(scene,"测测今天学的词");await(scene,"不会，查看答案");
            click(scene,"提前结束");scene.recreate();await(scene,"本轮未答题");
            scene.onActivity(a->{
                assertNotNull(find(a.u.currentPage,"今日收获"));
                assertEquals(before[1],a.state.books.get(1).answered);
            });
            click(scene,"再测一次");await(scene,"不会，查看答案");
            scene.onActivity(a->{
                View reveal=control(a,"不会，查看答案");
                reveal.performClick();reveal.performClick();
            });
            scene.recreate();await(scene,"回答错误");
            scene.onActivity(a->{
                int card=((WordSheet)a.u.currentPage.findViewById(R.id.reading_card)).w.id;
                Books.Volume v=a.state.books.get(1);
                assertTrue(v.mistakes.contains(card));
                assertTrue(v.learned.get(card).due<=Learning.tomorrow(System.currentTimeMillis()));
            });
            click(scene,"提前结束");scene.recreate();await(scene,"答对 0 / 1 题");
            scene.onActivity(a->assertNotNull(textStartingWith(a.u.currentPage,"未答 ")));
            click(scene,"再测一次");await(scene,"不会，查看答案");
            back(scene);click(scene,"返回词书");await(scene,"词书计划");
            scene.onActivity(a->{
                assertEquals(before[0]+2,a.state.books.get(1).fresh);
                assertEquals(before[1]+1,a.state.books.get(1).answered);
                assertEquals(before[2],a.state.books.get(2).answered);
            });
        }
    }
    @Test public void studyOneReferenceTermRotateAndTestWithoutChangingCet(){
        try(ActivityScenario<MainActivity> scene=ActivityScenario.launch(MainActivity.class)){
            click(scene,"学习");click(scene,"我的词书");click(scene,"高考");await(scene,"词书计划");
            int[] before=new int[3];
            scene.onActivity(a->{
                before[0]=a.state.draws;before[1]=a.state.books.get(1).learned.size();
                before[2]=a.state.books.get(1).fresh;
            });
            click(scene,"词书计划");await(scene,"保存目标");
            type(scene,"每日新词数",""+(before[2]+1));scene.recreate();click(scene,"保存目标");
            click(scene,"挑战与练习");click(scene,"学新词");click(scene,"查看答案");scene.recreate();click(scene,"记住了");
            await(scene,"本轮完成");click(scene,"返回词书");await(scene,"词书计划");
            scene.onActivity(a->{
                assertEquals(before[0],a.state.draws);
                assertEquals(before[1]+1,a.state.books.get(1).learned.size());
                assertTrue(a.state.learning.achieved);
            });
            scene.recreate();await(scene,"词书计划");
            click(scene,"测测今天学的词");await(scene,"高考 · 随堂小测");
            click(scene,"提前结束");await(scene,"今日收获");
            click(scene,"返回词书");await(scene,"词书计划");
            openReports(scene);click(scene,"词书测试");click(scene,"看义拼写");click(scene,"开始测试");await(scene,"提交答案");
            type(scene,"拼写答案","wrongword");scene.recreate();await(scene,"wrongword");
            click(scene,"提交答案");await(scene,"回答错误");scene.recreate();await(scene,"回答错误");
            for(int i=0;i<4;i++){
                boolean[] next={false};
                scene.onActivity(a->next[0]=find(a.u.currentPage,"下一题")!=null);
                if(!next[0])break;
                click(scene,"下一题");await(scene,"提交答案");type(scene,"拼写答案","wrongword");
                click(scene,"提交答案");await(scene,"回答错误");
            }
            click(scene,"查看成绩");await(scene,"测试完成");
            scene.onActivity(a->{
                assertEquals(before[0],a.state.draws);
                assertTrue(a.state.books.get(1).mistakes.size()>0);
            });
        }
    }
    @Test public void createAddUnknownRotateSearchAndEdit(){
        String name="旅行"+System.currentTimeMillis();
        try(ActivityScenario<MainActivity> scene=ActivityScenario.launch(MainActivity.class)){
            click(scene,"学习");click(scene,"我的词书");click(scene,"新建词书");await(scene,"创建词书");
            type(scene,"词书名称",name);scene.recreate();click(scene,"创建词书");
            click(scene,"添加单词");await(scene,"保存单词");type(scene,"单词或短语","my starship");
            type(scene,"自填释义","我的星际飞船");scene.recreate();click(scene,"保存单词");
            click(scene,"浏览与查词");await(scene,"my starship");click(scene,"my starship");
            await(scene,"我的星际飞船");await(scene,"暂无离线发音");
            click(scene,"编辑释义");await(scene,"保存释义");type(scene,"自填释义","我的飞船");click(scene,"保存释义");
            await(scene,"单词详情");await(scene,"我的飞船");back(scene);await(scene,"浏览与查词");
            back(scene);click(scene,"挑战与练习");click(scene,"学新词");click(scene,"查看答案");click(scene,"记住了");
            await(scene,"本轮完成");
            scene.onActivity(a->{
                assertNull(find(a.u.currentPage,"测测今天学的词"));
                assertNull(find(a.u.currentPage,"今日收获"));
            });
            click(scene,"返回词书");await(scene,"词书计划");
            scene.onActivity(a->assertNull(find(a.u.currentPage,"测测今天学的词")));
            openReports(scene);click(scene,"词书测试");click(scene,"开始测试");
            await(scene,"提交答案");type(scene,"拼写答案","my starship");click(scene,"提交答案");await(scene,"回答正确");
        }
    }
    @Test public void studyHomeSelectsTheBookAndItsAlbumAcrossRotation(){
        try(ActivityScenario<MainActivity> scene=ActivityScenario.launch(MainActivity.class)){
            click(scene,"学习");click(scene,"我的词书");click(scene,"考研");
            click(scene,"挑战与练习");await(scene,"每日挑战");
            click(scene,"图鉴");await(scene,"共 4844 张");scene.recreate();await(scene,"共 4844 张");
            click(scene,"抽卡");await(scene,"五连抽");click(scene,"学习");await(scene,"考研");
            click(scene,"我的");click(scene,"启动首页");
            scene.onActivity(a->assertNotNull(findDescription(a.u.modal.getWindow().getDecorView(),"上次学习的词书")));
        }
    }
}
