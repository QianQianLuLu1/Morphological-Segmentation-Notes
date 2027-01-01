package com.chaiciji.app;

import android.content.Context;
import android.view.View;
import android.widget.EditText;
import androidx.test.core.app.ActivityScenario;
import androidx.test.platform.app.InstrumentationRegistry;
import java.io.File;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.*;
import org.junit.Rule;
import org.junit.Test;
import static com.chaiciji.app.InteractionTest.*;
import static org.junit.Assert.*;

public class MasterySampleFlowTest {
    @Rule public final TestHome home=new TestHome(0);

    private static void tap(ActivityScenario<MainActivity> scene,String label){
        await(scene,label);
        scene.onActivity(a->control(a,label).performClick());
    }
    private static int create(ActivityScenario<MainActivity> scene,boolean report){
        int[] book={0};
        await(scene,"我的词书");
        scene.onActivity(a->a.update(db->{
            int id=book[0]=Notebooks.create(db,"掌握抽测 "+UUID.randomUUID().toString().substring(0,8));
            Notebooks.add(db,id,List.of(new BookImport.Entry("spare bell","备用车铃",0)));
            int card=db.state().books.get(id).words.get(0).id;
            long now=System.currentTimeMillis();
            Books.grade(db,id,card,0,2,now-2);
            Books.grade(db,id,card,1,2,now-1);
        },unused->{
            if(report)a.screens.reports.open(book[0]);
            else a.openBook(book[0]);
        }));
        if(!report){openReports(scene);tap(scene,"本书统计");}
        await(scene,"抽测未测词");
        scene.onActivity(a->{
            assertNotNull(find(a.u.currentPage,"自评掌握"));
            assertNotNull(find(a.u.currentPage,"实测确认"));
            assertNotNull(find(a.u.currentPage,"暂无实测"));
            assertNotNull(find(a.u.currentPage,"自评掌握词中，未通过 0 词，未测 1 词。"));
        });
        return book[0];
    }
    private static void remove(ActivityScenario<MainActivity> scene,int book){
        scene.onActivity(a->a.update(db->Notebooks.delete(db,book),unused->a.openBook(0)));
        openReports(scene);
    }
    @Test public void cetSampleUsesTheSelectedScopeAndTheSevenDayWindowAndExportsNormally() throws Exception {
        requireTestProfile();
        Context ctx=InstrumentationRegistry.getInstrumentation().getTargetContext();
        String name="sampling-"+UUID.randomUUID()+".db";
        Store.Local store=new Store.Local(ctx,Store.readLibrary(ctx),name);
        File backup=File.createTempFile("sample-",".ccj",ctx.getCacheDir());
        try{
            store.open(0,1,2);
            Store.Pack pack=store.state().active;
            int card=pack.ids[0];store.advance(pack.id,1,2);store.add(card,1);
            long day=LocalDate.now().minusDays(7).atTime(12,0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
            for(int mode:new int[]{2,1}){
                for(int i=0;i<2;i++)store.grade(mode,store.state().modes.get(mode).get(card),2,day-2+i);
            }
            for(long at:new long[]{day,System.currentTimeMillis()}){
                Store.State state=store.state();
                assertEquals(0,DrillPages.select(state,Statistics.ALL_BOOKS,-1).book);
                Mastery.Pool pool=DrillPages.select(state,0,2);
                List<Quiz.Question> questions=pool.draw(Arrays.asList(state.cards),new Random(1));
                assertEquals(1,questions.size());assertEquals(card,questions.get(0).word.id);
                Quiz.Round round=new Quiz.Round(Quiz.MIX,2,false,questions);
                String answer=questions.get(0).word.word;
                Learning.answer(store.getWritableDatabase(),round,0,answer,at);
                assertEquals(answer,Learning.answer(store.getWritableDatabase(),round,0,"?",at+1));
            }
            Store.State after=store.state();
            assertNull(DrillPages.select(after,0,-1));
            assertNull(DrillPages.select(after,0,2));
            assertNotNull(DrillPages.select(after,0,1));
            assertFalse(after.learning.wrong(card));
            Backup.write(store,backup);
            assertEquals(2,Backup.inspect(store,backup).answers);
        }finally{
            store.close();ctx.deleteDatabase(name);backup.delete();
        }
    }
    @Test public void submittedAnswerSurvivesRotationAndReturnsToItsOriginalBookStats(){
        requireTestProfile();
        try(ActivityScenario<MainActivity> scene=ActivityScenario.launch(MainActivity.class)){
            int book=create(scene,false);
            tap(scene,"抽测未测词");await(scene,"备用车铃");
            scene.onActivity(a->{
                assertNull(find(a.u.currentPage,"spare bell"));
                ((EditText)findDescription(a.u.currentPage,"拼写答案")).setText("spare bell");
            });
            scene.recreate();await(scene,"spare bell");
            scene.onActivity(a->{
                View button=control(a,"提交答案");
                button.performClick();button.performClick();
            });
            scene.recreate();await(scene,"回答正确");
            tap(scene,"查看成绩");scene.recreate();tap(scene,"返回统计");
            await(scene,"测试答对 1 / 1 题");
            scene.onActivity(a->{
                assertEquals("bookStats",a.screens.route);
                assertEquals(book,a.book);
                assertNull(find(a.u.currentPage,"暂无实测"));
                assertNotNull(find(a.u.currentPage,"自评掌握词中，未通过 0 词，未测 0 词。"));
                assertNull(find(a.u.currentPage,"抽测未测词"));
                assertEquals(1,a.state.mastery.summary(book,-1,1).right);
                assertEquals(2,a.state.books.get(book).learned.values().iterator().next().reviews);
            });
            remove(scene,book);
        }
    }
    @Test public void revealingAnAnswerIsScoredOnceAndKeepsTheReportAndActiveBookSeparate(){
        requireTestProfile();
        try(ActivityScenario<MainActivity> scene=ActivityScenario.launch(MainActivity.class)){
            int book=create(scene,true);
            tap(scene,"近 30 天");tap(scene,"抽测未测词");
            tap(scene,"不会，查看答案");scene.recreate();await(scene,"回答错误");
            scene.onActivity(a->a.getOnBackPressedDispatcher().onBackPressed());
            await(scene,"查看建议巩固的词");
            scene.onActivity(a->{
                assertEquals("report",a.screens.route);assertEquals(0,a.book);
                assertTrue(control(a,"近 30 天").isSelected());
                assertNull(find(a.u.currentPage,"暂无实测"));
                assertNotNull(find(a.u.currentPage,"0 / 1"));
                assertNotNull(find(a.u.currentPage,"自评掌握词中，未通过 1 词，未测 0 词。"));
                assertNotNull(find(a.u.currentPage,a.state.books.get(book).name));
                assertNull(find(a.u.currentPage,"抽测未测词"));
                Books.Volume v=a.state.books.get(book);
                assertEquals(1,v.answered);assertEquals(0,v.right);
                assertEquals(1,a.state.mastery.missedCount(book));
                assertEquals(1,v.mistakes.size());
                Rules.Progress p=v.learned.values().iterator().next();
                assertEquals(2,p.reviews);assertEquals(2,p.streak);
                assertTrue(p.due<=Learning.tomorrow(System.currentTimeMillis()));
            });
            remove(scene,book);
        }
    }
}
