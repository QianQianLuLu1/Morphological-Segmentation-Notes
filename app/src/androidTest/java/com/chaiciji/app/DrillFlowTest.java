package com.chaiciji.app;

import android.widget.EditText;
import android.view.View;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.core.app.ActivityScenario;
import java.util.*;
import org.junit.Rule;
import org.junit.Test;
import static com.chaiciji.app.InteractionTest.*;
import static org.junit.Assert.*;

public class DrillFlowTest {
    @Rule public final TestHome home=new TestHome(0);

    private static void tap(ActivityScenario<MainActivity> scene,String label){
        await(scene,label);
        scene.onActivity(a->control(a,label).performClick());
    }

    private static View popup(MainActivity a){
        assertNotNull(a.u.modal);
        return a.u.modal.getWindow().getDecorView();
    }
    @Test public void priorityRoundUsesOnlyThisBookAndReturnsToItWithoutFormalAnswers(){
        requireTestProfile();
        int[] book=new int[1],term=new int[1];
        long[] due=new long[1];
        try(ActivityScenario<MainActivity> scene=ActivityScenario.launch(MainActivity.class)){
            await(scene,"我的词书");
            scene.onActivity(a->a.update(db->{
                int id=book[0]=Notebooks.create(db,"优先练习 "+UUID.randomUUID().toString().substring(0,8));
                Notebooks.add(db,id,List.of(new BookImport.Entry("bright","明亮的",0),
                        new BookImport.Entry("sky","sky!",0)));
                List<Rules.Card> words=db.state().books.get(id).words;
                int first=term[0]=words.get(0).id;
                long now=System.currentTimeMillis();
                Books.grade(db,id,first,0,1,now-1);
                Books.grade(db,id,words.get(1).id,0,0,now);
            },unused->a.openBook(book[0])));
            tap(scene,"优先练这 1 个");await(scene,"近期自评模糊");
            scene.onActivity(a->{
                due[0]=a.state.books.get(book[0]).learned.get(term[0]).due;
                assertTrue(a.screens.dated());
                assertNull(find(a.u.currentPage,"bright"));
                ((EditText)findDescription(a.u.currentPage,"拼写答案")).setText("bri");
            });
            scene.recreate();await(scene,"bri");
            tap(scene,"查看答案");tap(scene,"查看成绩");await(scene,"将错词加入复习");
            scene.onActivity(a->assertTrue(a.state.books.get(book[0]).customPriority.isEmpty()));
            tap(scene,"将错词加入复习");await(scene,"撤销本次加入");
            scene.recreate();tap(scene,"撤销本次加入");await(scene,"将错词加入复习");
            tap(scene,"返回学习");tap(scene,"优先练这 1 个");await(scene,"明亮的");
            scene.onActivity(a->{
                a.screens.newDay();
                assertEquals("bookDashboard",a.screens.route);
                assertEquals(book[0],a.book);
                Books.Volume volume=a.state.books.get(book[0]);
                assertTrue(volume.customPriority.isEmpty());
                assertEquals(1,volume.mistakes.size());
                assertEquals(0,volume.answered);
                assertEquals(1,volume.learned.get(term[0]).reviews);
                assertEquals(due[0],volume.learned.get(term[0]).due);
                a.update(db->Notebooks.delete(db,book[0]),unused->a.openBook(0));
            });
            openReports(scene);
        }
    }
    @Test public void viewedAnswersRequireOptInAndBatchUndoSurvivesRotation(){
        requireTestProfile();
        Map<Integer,Priority.Request> previous=new LinkedHashMap<>();
        Set<Integer> expected=new HashSet<>(),learned=new HashSet<>();
        try(ActivityScenario<MainActivity> scene=ActivityScenario.launch(MainActivity.class)){
            tap(scene,"专项练习");await(scene,"拆词练习");
            scene.onActivity(a->{
                previous.putAll(a.state.album(0).queued);
                expected.addAll(previous.keySet());
                learned.addAll(a.state.learning.words.keySet());
            });
            tap(scene,"拆词练习");
            for(int i=0;i<Drill.SIZE;i++){
                tap(scene,"查看答案");await(scene,"已查看答案");
                scene.onActivity(a->{
                    WordSheet sheet=a.u.currentPage.findViewById(R.id.reading_card);
                    expected.add(sheet.w.id);
                });
                tap(scene,i+1==Drill.SIZE?"查看成绩":"下一题");
            }
            await(scene,"将错词加入复习");
            scene.onActivity(a->assertEquals(previous,a.state.album(0).queued));
            tap(scene,"将错词加入复习");await(scene,"撤销本次加入");
            scene.recreate();await(scene,"撤销本次加入");
            scene.onActivity(a->{
                assertEquals(expected,a.state.album(0).queued.keySet());
                assertEquals(learned,a.state.learning.words.keySet());
            });
            tap(scene,"撤销本次加入");await(scene,"将错词加入复习");
            scene.onActivity(a->assertEquals(previous,a.state.album(0).queued));
        }
    }
    @Test public void oneWordPracticeCoversTheAnswerAndReturnsToTheSameUngradedCard(){
        requireTestProfile();
        int[] book=new int[1];
        try(ActivityScenario<MainActivity> scene=ActivityScenario.launch(MainActivity.class)){
            await(scene,"我的词书");
            scene.onActivity(a->a.update(db->{
                int id=book[0]=Notebooks.create(db,"单题 "+UUID.randomUUID().toString().substring(0,8));
                Notebooks.add(db,id,List.of(BookImport.Entry.reference(db.state().card(2492))));
            },unused->a.openBook(book[0])));
            openReports(scene);await(scene,"本书统计");
            tap(scene,"开始今日学习");await(scene,"查看答案");
            scene.onActivity(a->assertNull(find(a.u.currentPage,"试着拼一次")));
            tap(scene,"查看答案");tap(scene,"查看译文");tap(scene,"试着拼一次");
            scene.onActivity(a->{
                View v=popup(a);
                assertNull(find(v,"impossible"));
                assertNull(find(a.u.currentPage,"impossible"));
                assertTrue(find(v,"im-").performClick());
            });
            scene.recreate();await(scene,"记住了");
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();
            scene.onActivity(a->{
                View v=popup(a);
                assertFalse(find(v,"im-").isEnabled());
                assertTrue(find(v,"possible").performClick());
                assertTrue(find(v,"提交答案").performClick());
                assertNotNull(find(v,"回答正确"));
                assertTrue(find(v,"再拼一次").performClick());
                assertTrue(find(v,"查看答案").performClick());
                assertNull(find(v,"将错词加入复习"));
            });
            scene.recreate();await(scene,"记住了");
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();
            scene.onActivity(a->{
                assertNotNull(find(popup(a),"已查看答案"));
                assertTrue(find(popup(a),"返回卡片").performClick());
            });
            await(scene,"收起译文");
            scene.onActivity(a->{
                assertTrue(a.state.books.get(book[0]).learned.isEmpty());
                a.update(db->Notebooks.delete(db,book[0]),unused->a.openBook(0));
            });
            openReports(scene);
        }
    }
    @Test public void drillsRestoreSelectionsAndFeedbackWithoutChangingProgressOrReviewTime(){
        requireTestProfile();
        int[] book=new int[1],term=new int[1];
        long[] due=new long[1];
        try(ActivityScenario<MainActivity> scene=ActivityScenario.launch(MainActivity.class)){
            await(scene,"我的词书");
            scene.onActivity(a->a.update(db->{
                int id=book[0]=Notebooks.create(db,"拆词练习 "+UUID.randomUUID().toString().substring(0,8));
                Notebooks.add(db,id,List.of(BookImport.Entry.reference(db.state().card(2492))));
                int card=term[0]=db.state().books.get(id).words.get(0).id;
                long now=System.currentTimeMillis();
                Books.grade(db,id,card,0,2,now-2);Books.grade(db,id,card,1,2,now-1);
                Books.answer(db,id,card,UUID.randomUUID().toString(),0,Quiz.SPELL,"?",now);
            },unused->a.openBook(book[0])));
            openReports(scene);await(scene,"本书统计");
            scene.onActivity(a->due[0]=a.state.books.get(book[0]).learned.get(term[0]).due);
            tap(scene,"拆词练习");tap(scene,"im-");
            scene.recreate();await(scene,"im");
            scene.onActivity(a->{
                assertFalse(control(a,"im-").isEnabled());
                assertFalse(control(a,"提交答案").isEnabled());
                assertNull(find(a.u.currentPage,"impossible"));
            });
            tap(scene,"撤销");tap(scene,"possible");tap(scene,"重置");
            tap(scene,"im-");tap(scene,"possible");tap(scene,"提交答案");
            await(scene,"回答正确");scene.recreate();await(scene,"回答正确");
            tap(scene,"查看成绩");tap(scene,"返回学习");
            openReports(scene);tap(scene,"本书统计");tap(scene,"查看建议巩固的词");tap(scene,"看义拼写");
            scene.onActivity(a->((EditText)findDescription(a.u.currentPage,"拼写答案")).setText("imposs"));
            scene.recreate();await(scene,"imposs");tap(scene,"查看答案");
            tap(scene,"查看成绩");scene.recreate();await(scene,"重练错题");
            scene.onActivity(a->assertTrue(a.state.books.get(book[0]).customPriority.isEmpty()));
            tap(scene,"将错词加入复习");await(scene,"撤销本次加入");
            scene.recreate();await(scene,"撤销本次加入");
            scene.onActivity(a->{
                Books.Volume v=a.state.books.get(book[0]);
                assertEquals(Set.of(term[0]),v.customPriority.keySet());
                assertEquals(Rules.ReviewOrder.MANUAL,v.learned.get(term[0]).order);
                assertEquals(2,v.learned.get(term[0]).reviews);
            });
            tap(scene,"撤销本次加入");await(scene,"将错词加入复习");
            scene.onActivity(a->assertTrue(a.state.books.get(book[0]).customPriority.isEmpty()));
            tap(scene,"重练错题");
            await(scene,"提交答案");
            scene.onActivity(a->((EditText)findDescription(a.u.currentPage,"拼写答案")).setText("impossible"));
            tap(scene,"提交答案");await(scene,"回答正确");tap(scene,"查看成绩");
            tap(scene,"返回建议巩固");await(scene,"看义拼写");scene.recreate();await(scene,"看义拼写");
            scene.onActivity(a->{
                Books.Volume v=a.state.books.get(book[0]);
                assertEquals(1,v.mastered);assertEquals(1,v.answered);assertEquals(0,v.right);
                assertEquals(1,v.mistakes.size());assertEquals(2,v.learned.get(term[0]).reviews);
                assertEquals(due[0],v.learned.get(term[0]).due);
                assertEquals(1,a.state.mastery.missed(book[0],-1).size());
                a.getOnBackPressedDispatcher().onBackPressed();
            });
            openReports(scene);await(scene,"本书统计");
            scene.onActivity(a->a.update(db->Notebooks.delete(db,book[0]),unused->a.openBook(0)));
            openReports(scene);
        }
    }
    @Test public void customPriorityListCanCancelAnUnlearnedTermAfterLeavingTheDrill(){
        requireTestProfile();
        int[] book=new int[1];
        try(ActivityScenario<MainActivity> scene=ActivityScenario.launch(MainActivity.class)){
            await(scene,"我的词书");
            scene.onActivity(a->a.update(db->{
                int id=book[0]=Notebooks.create(db,"优先学习 "+UUID.randomUUID().toString().substring(0,8));
                Notebooks.add(db,id,List.of(BookImport.Entry.reference(db.state().card(2492))));
            },unused->a.openBook(book[0])));
            openReports(scene);await(scene,"本书统计");
            tap(scene,"拆词练习");tap(scene,"查看答案");tap(scene,"查看成绩");
            tap(scene,"将错词加入复习");await(scene,"撤销本次加入");
            tap(scene,"返回学习");tap(scene,"优先复习");await(scene,"优先新词");
            scene.recreate();await(scene,"优先新词");
            tap(scene,"取消复习");await(scene,"本书暂无优先复习的词");
            scene.onActivity(a->{
                Books.Volume v=a.state.books.get(book[0]);
                assertTrue(v.customPriority.isEmpty());
                assertTrue(v.learned.isEmpty());
                assertTrue(v.mistakes.isEmpty());
                a.update(db->Notebooks.delete(db,book[0]),unused->a.openBook(0));
            });
            openReports(scene);
        }
    }
}
