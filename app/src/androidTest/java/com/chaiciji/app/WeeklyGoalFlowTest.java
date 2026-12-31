package com.chaiciji.app;

import android.content.Context;
import android.content.SharedPreferences;
import android.database.sqlite.SQLiteDatabase;
import android.view.View;
import androidx.test.core.app.ActivityScenario;
import androidx.test.platform.app.InstrumentationRegistry;
import java.time.LocalDate;
import java.util.List;
import org.junit.Rule;
import org.junit.Test;
import static com.chaiciji.app.InteractionTest.*;
import static org.junit.Assert.*;

public class WeeklyGoalFlowTest {
    @Rule public final TestHome home=new TestHome(0);
    private static final Context context=InstrumentationRegistry.getInstrumentation().getTargetContext();

    @Test public void onlyDistinctCompletedDatesFromMondayThroughTodayCount() throws Exception {
        try(Store.Local store=new Store.Local(context,Store.readLibrary(context),null)){
            SQLiteDatabase db=store.getWritableDatabase();
            long monday=LocalDate.of(2026,12,28).toEpochDay();
            for(long day:new long[]{monday-1,monday,monday+4,monday+6})
                db.execSQL("INSERT INTO achievements VALUES(?,1,?)",new Object[]{day,Rewards.midnight(day)});
            for(long day:new long[]{monday,monday+1})
                db.execSQL("INSERT INTO book_days VALUES(?,1,1,?)",new Object[]{day,Rewards.midnight(day)});
            // Completing a rating does not by itself contribute a day to the goal.
            assertTrue(Books.grade(store,1,2778,0,2,Rewards.midnight(monday+2)));
            Learning.Overview wed=Learning.overview(db,Rewards.midnight(monday+2));
            assertFalse(wed.achieved);
            assertEquals(2,wed.weeklyCount);
            Learning.Overview jan1=Learning.overview(db,Rewards.midnight(monday+4));
            assertTrue(jan1.achieved);
            assertEquals(3,jan1.weeklyCount);
            assertEquals(4,Learning.overview(db,Rewards.midnight(monday+6)).weeklyCount);
            assertEquals(0,Learning.overview(db,Rewards.midnight(monday+7)).weeklyCount);
        }
    }

    @Test public void anAchievedCustomBookDaySurvivesDeletionAndAnotherBook() throws Exception {
        try(Store.Local store=new Store.Local(context,Store.readLibrary(context),null)){
            long now=System.currentTimeMillis();
            int book=Notebooks.create(store,"每周打卡");
            Notebooks.add(store,book,List.of(new BookImport.Entry("stagehand","舞台工作人员",0)));
            int card=store.state().books.get(book).words.get(0).id;
            assertTrue(Books.grade(store,book,card,0,2,now));
            Notebooks.delete(store,book);
            assertEquals(1,store.state().learning.weeklyCount);
            Books.goal(store,1,1,null,now);
            assertTrue(Books.grade(store,1,2778,0,2,now));
            assertEquals(1,store.state().learning.weeklyCount);
        }
    }

    private static void choose(MainActivity a,String label){
        control(a,"每周目标").performClick();
        View option=find(a.u.modal.getWindow().getDecorView(),label);
        assertNotNull(label,option);
        while(!option.isClickable() && option.getParent() instanceof View)option=(View)option.getParent();
        assertTrue(option.performClick());
    }

    @Test public void oneLocalPreferenceForAllBooksCanBeDisabledAndReenabled(){
        SharedPreferences prefs=context.getSharedPreferences("preferences",0);
        int saved=prefs.getInt(WeeklyGoal.KEY,-1);
        prefs.edit().remove(WeeklyGoal.KEY).apply();
        try(ActivityScenario<MainActivity> scene=ActivityScenario.launch(MainActivity.class)){
            await(scene,"我的词书");
            scene.onActivity(a->{
                assertEquals(5,WeeklyGoal.target(a));
                int count=a.state.learning.weeklyCount;
                a.selectTab(3);
                choose(a,"关闭");
                assertEquals("",WeeklyGoal.label(a));
                choose(a,"打卡 7 天");
                assertEquals(7,WeeklyGoal.target(a));
                a.openBook(1);
                assertEquals(WeeklyGoal.label(count,7),WeeklyGoal.label(a));
            });
            scene.recreate();
            await(scene,"我的词书");
            scene.onActivity(a->assertEquals(7,WeeklyGoal.target(a)));
        }finally{
            if(saved<0)prefs.edit().remove(WeeklyGoal.KEY).apply();
            else prefs.edit().putInt(WeeklyGoal.KEY,saved).apply();
        }
    }
}
