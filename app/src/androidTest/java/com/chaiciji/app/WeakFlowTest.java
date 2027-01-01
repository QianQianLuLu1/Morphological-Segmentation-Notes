package com.chaiciji.app;

import android.view.View;
import androidx.test.core.app.ActivityScenario;
import java.util.*;
import org.junit.*;
import static com.chaiciji.app.InteractionTest.*;
import static org.junit.Assert.*;

public class WeakFlowTest {
    @Rule public final TestHome home=new TestHome(0);
    private void tap(ActivityScenario<MainActivity> scene,String name){
        await(scene,name);
        scene.onActivity(a->{
            View item=find(a.u.currentPage,name);
            assertNotNull(name,item);
            while(!item.isClickable() && item.getParent() instanceof View)item=(View)item.getParent();
            assertTrue(name,item.performClick());
        });
    }
    private void back(ActivityScenario<MainActivity> scene){
        scene.onActivity(a->a.getOnBackPressedDispatcher().onBackPressed());
    }
    @Test public void priorityExplainsRepeatedFailuresWithoutChangingTheNextDueTime(){
        requireTestProfile();
        int[] book=new int[1],term=new int[1];
        long[] due=new long[1];
        try(ActivityScenario<MainActivity> scene=ActivityScenario.launch(MainActivity.class)){
            await(scene,"我的词书");
            scene.onActivity(a->a.update(db->{
                int id=book[0]=Notebooks.create(db,"反复失误 "+UUID.randomUUID().toString().substring(0,8));
                Notebooks.add(db,id,List.of(new BookImport.Entry("shore","岸边",0)));
                int word=term[0]=db.state().books.get(id).words.get(0).id;
                long now=System.currentTimeMillis();
                Books.grade(db,id,word,0,0,now-1);
                Books.grade(db,id,word,1,0,now);
                due[0]=db.state().books.get(id).learned.get(word).due;
            },unused->a.openBook(book[0])));
            await(scene,"1 个词近 7 天答错或忘记至少 2 次");
            tap(scene,"优先练这 1 个");await(scene,"近 7 天答错或忘记至少 2 次");
            back(scene);tap(scene,"复习巩固");tap(scene,"薄弱词");
            await(scene,"反复失误");await(scene,"答错 0 次  ·  忘记 2 次");
            scene.onActivity(a->{
                Books.Volume v=a.state.books.get(book[0]);
                assertEquals(due[0],v.learned.get(term[0]).due);
                assertEquals(0,v.answered);
                a.update(db->Notebooks.delete(db,book[0]),unused->a.openBook(0));
            });
            openReports(scene);
        }
    }
    @Test public void studyAndReportOpenTheMatchingListAndRememberItsOrigin() throws InterruptedException {
        try(ActivityScenario<MainActivity> scene=ActivityScenario.launch(MainActivity.class)){
            await(scene,"我的词书");tap(scene,"复习巩固");tap(scene,"薄弱词");
            tap(scene,"挑战");scene.recreate();await(scene,"挑战");
            scene.onActivity(a->assertTrue(control(a,"挑战").isSelected()));
            recreateDuringRestore(scene);await(scene,"全部");
            scene.onActivity(a->assertTrue(control(a,"挑战").isSelected()));
            back(scene);openReports(scene);tap(scene,"学习统计");await(scene,"打卡日历");
            tap(scene,"近 30 天");tap(scene,"薄弱词");await(scene,"全部词书");
            scene.recreate();await(scene,"全部词书");
            back(scene);await(scene,"打卡日历");
            scene.onActivity(a->assertTrue(control(a,"近 30 天").isSelected()));
        }
    }

    @Test public void optionalRoundUsesAtMostFiveDistinctWordsAndNeverGradesOrTests() throws InterruptedException {
        requireTestProfile();
        int[] id=new int[1];
        try(ActivityScenario<MainActivity> scene=ActivityScenario.launch(MainActivity.class)){
            await(scene,"我的词书");
            scene.onActivity(a->a.update(db->{
                int book=id[0]=Notebooks.create(db,"专项练习 "+UUID.randomUUID().toString().substring(0,8));
                List<BookImport.Entry> terms=new ArrayList<>();
                for(String word:List.of("spring","summer","autumn","winter","season","climate"))
                    terms.add(new BookImport.Entry(word,"专项测试释义",0));
                Notebooks.add(db,book,terms);
                long now=System.currentTimeMillis();
                for(Rules.Card card:db.state().books.get(book).words)Books.grade(db,book,card.id,0,0,now++);
            },unused->a.openBook(id[0])));
            await(scene,"词书计划");
            openReports(scene);tap(scene,"本书统计");await(scene,"学习日历与成绩");
            scene.onActivity(a->{
                assertTrue("Book statistics must refresh across midnight",a.screens.dated());
                a.screens.newDay();
                assertNotNull(find(a.u.currentPage,"学习日历与成绩"));
            });
            tap(scene,"薄弱词");
            await(scene,"专项练习");scene.recreate();await(scene,"专项练习");
            back(scene);await(scene,"学习日历与成绩");back(scene);await(scene,"词书计划");
            tap(scene,"复习巩固");tap(scene,"薄弱词");tap(scene,"专项练习");
            await(scene,"1 / 5");
            scene.onActivity(a->{
                assertTrue(a.screens.dated());
                a.screens.newDay();
                assertNull(find(a.u.currentPage,"查看答案"));
            });
            tap(scene,"专项练习");
            Set<String> seen=new HashSet<>();
            for(int i=0;i<5;i++){
                await(scene,(i+1)+" / 5");
                scene.onActivity(a->{
                    View root=a.u.currentPage;
                    assertNull(find(root,"专项测试释义"));assertNull(find(root,"记住了"));
                    for(Rules.Card card:a.state.books.get(id[0]).words)
                        if(find(root,card.word)!=null)assertTrue(seen.add(card.word));
                });
                tap(scene,"查看答案");await(scene,"专项测试释义");
                if(i==1){
                    scene.recreate();await(scene,"2 / 5");await(scene,"专项测试释义");
                    recreateDuringRestore(scene);await(scene,"2 / 5");await(scene,"专项测试释义");
                }
                tap(scene,i==4?"完成练习":"下一个");
            }
            await(scene,"返回薄弱词");assertEquals(5,seen.size());
            scene.recreate();await(scene,"下一组");tap(scene,"下一组");
            await(scene,"1 / 1");tap(scene,"查看答案");tap(scene,"完成练习");
            await(scene,"再练一遍");
            tap(scene,"返回薄弱词");back(scene);await(scene,"词书计划");
            scene.onActivity(a->a.update(null,x->a.openBook(id[0])));
            scene.recreate();await(scene,"词书计划");
            scene.onActivity(a->{
                Books.Volume v=a.state.books.get(id[0]);
                assertEquals(6,v.fresh);assertEquals(0,v.repeated);assertEquals(0,v.answered);
                assertEquals(6,v.mistakes.size());
                assertEquals(6,a.state.weak.list(id[0],-1).size());
                for(Rules.Progress p:v.learned.values())assertEquals(1,p.reviews);
                a.update(db->Notebooks.delete(db,id[0]),unused->a.openBook(0));
            });
            openReports(scene);
        }
    }
}
