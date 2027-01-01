package com.chaiciji.app;

import android.content.Context;
import android.database.DatabaseUtils;
import androidx.test.core.app.ActivityScenario;
import androidx.test.platform.app.InstrumentationRegistry;
import java.util.UUID;
import java.util.List;
import java.time.LocalDate;
import org.junit.Test;
import static org.junit.Assert.*;
import static com.chaiciji.app.Store.*;
import static com.chaiciji.app.InteractionTest.*;

/** Each test database is disposable. Only the labelled navigation test opens the installed app. */
public final class LearningTest {
    @org.junit.Rule public final TestHome home=new TestHome(0);
    private final Context context=InstrumentationRegistry.getInstrumentation().getTargetContext();

    @Test public void dailyCountsAreNotInflatedBySwitchingModesOrResubmitting() throws Exception {
        String name="daily-"+UUID.randomUUID()+".db";
        try(Local db=new Local(context,readLibrary(context),name)){
            db.open(0,1,0);
            int id=db.state().active.ids[0];
            db.add(id,1);
            long now=System.currentTimeMillis();
            Rules.Progress p=db.state().modes.get(0).get(id);
            db.grade(0,p,0,now);
            db.grade(0,p,0,now);
            db.grade(1,db.state().modes.get(1).get(id),0,now+1);
            assertEquals(2,DatabaseUtils.queryNumEntries(db.getReadableDatabase(),"reviews"));
            assertTrue("Record the local day for each accepted rating",
                    DatabaseUtils.longForQuery(db.getReadableDatabase(),
                            "SELECT count(*) FROM sqlite_master WHERE name='review_info'",null)>0);
            assertEquals(1,DatabaseUtils.queryNumEntries(db.getReadableDatabase(),"review_info","first_global=1"));
            assertEquals(2,DatabaseUtils.queryNumEntries(db.getReadableDatabase(),"review_info","first_mode=1"));
            assertEquals(1,DatabaseUtils.queryNumEntries(db.getReadableDatabase(),"word_stats","active=1"));
        }finally{context.deleteDatabase(name);}
    }

    private long noon(){
        return LocalDate.of(2026,11,18).atTime(12,0).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli();
    }

    @Test public void dueInAnyModeBlocksCompletionButLaterReviewsDoNotRevokeIt() throws Exception {
        String name="goals-"+UUID.randomUUID()+".db";
        try(Local store=new Local(context,readLibrary(context),name)){
            store.open(0,5,1);
            int[] ids=store.state().active.ids;
            store.advance(store.state().active.id,1,0);
            long t=noon();
            android.database.sqlite.SQLiteDatabase db=store.getWritableDatabase();
            Learning.target(db,2,t);
            store.grade(1,store.state().modes.get(1).get(ids[0]),0,t);
            store.grade(0,store.state().modes.get(0).get(ids[1]),0,t+900000);
            assertFalse(Learning.overview(db,t+900000).achieved);
            store.grade(1,store.state().modes.get(1).get(ids[0]),2,t+900001);
            Learning.Overview now=Learning.overview(db,t+1800000);
            assertTrue(now.achieved);assertEquals(2,now.fresh);assertEquals(1,now.repeated);
            assertEquals(1,now.streak);
            Learning.Overview next=Learning.overview(db,t+Rules.DAY);
            assertFalse(next.achieved);assertEquals(0,next.fresh);assertEquals(1,next.streak);
            store.grade(0,store.state().modes.get(0).get(ids[1]),2,t+Rules.DAY);
            assertEquals(2,Learning.overview(db,t+Rules.DAY).streak);
            assertEquals(0,Learning.overview(db,t+3*Rules.DAY).streak);
            assertEquals(1,DatabaseUtils.queryNumEntries(db,"achievements"));
            assertThrows(IllegalArgumentException.class,()->Learning.target(db,0,t));
        }finally{context.deleteDatabase(name);}
    }

    @Test public void lastRemainingNewCardCompletesTheGoalAndRemovalResetsTheForgettingRun() throws Exception {
        String name="end-"+UUID.randomUUID()+".db";
        try(Local store=new Local(context,readLibrary(context),name)){
            store.open(0,1,0);
            int id=store.state().active.ids[0];
            android.database.sqlite.SQLiteDatabase db=store.getWritableDatabase();
            db.execSQL("UPDATE catalog SET active=(card=?)",new Object[]{id});
            assertEquals(1,Learning.overview(db,noon()).required);
            store.grade(0,store.state().modes.get(0).get(id),0,noon());
            assertTrue(Learning.overview(db,noon()).achieved);
            store.grade(0,store.state().modes.get(0).get(id),0,noon()+300000);
            assertTrue(Learning.overview(db,noon()+300000).wrong(id));
            Learning.remove(db,id);
            store.grade(0,store.state().modes.get(0).get(id),0,noon()+600000);
            assertFalse(Learning.overview(db,noon()+600000).wrong(id));
            store.grade(0,store.state().modes.get(0).get(id),0,noon()+900000);
            assertTrue(Learning.overview(db,noon()+900000).wrong(id));
            assertEquals(4,Learning.overview(db,noon()+900000).words.get(id).errors);
            assertEquals(0,Learning.overview(db,noon()+Rules.DAY).required);
            Learning.target(db,5,noon()+Rules.DAY);
            assertFalse(Learning.overview(db,noon()+Rules.DAY).achieved);
            store.grade(0,store.state().modes.get(0).get(id),2,noon()+Rules.DAY);
            assertTrue(Learning.overview(db,noon()+Rules.DAY).achieved);
        }finally{context.deleteDatabase(name);}
    }
    @Test public void wrongPracticeMovesReviewForwardWithoutRatingTheCard() throws Exception {
        String name="practice-"+UUID.randomUUID()+".db";
        try(Local store=new Local(context,readLibrary(context),name)){
            store.open(0,1,2);
            int id=store.state().active.ids[0];
            Rules.Card word=store.state().card(id);
            store.grade(2,store.state().modes.get(2).get(id),2,noon());
            long due=store.state().modes.get(2).get(id).due;
            android.database.sqlite.SQLiteDatabase db=store.getWritableDatabase();
            Quiz.Question question=new Quiz.Question(word,Quiz.SPELL,List.of(),false);
            Quiz.Round one=new Quiz.Round(0,-1,false,List.of(question));
            Learning.answer(db,one,0,"?",noon());
            Learning.answer(db,one,0,word.word,noon()+1);
            assertEquals(1,DatabaseUtils.queryNumEntries(db,"answers"));
            assertTrue(store.state().learning.wrong(id));
            assertEquals(1,store.state().learning.words.get(id).errors);
            for(int i=0;i<2;i++){
                Quiz.Round repeat=new Quiz.Round(0,2,true,List.of(question));
                Learning.answer(db,repeat,0,word.word,noon()+100+i);
                assertEquals(i==0,store.state().learning.wrong(id));
            }
            assertTrue(store.state().modes.get(2).get(id).due<due);
            assertEquals(Learning.tomorrow(noon()),store.state().modes.get(2).get(id).due);
            assertEquals(1,DatabaseUtils.queryNumEntries(db,"reviews"));
            assertEquals(1,store.state().modes.get(2).get(id).streak);
            Statistics all=Statistics.read(db,-1,Learning.day(noon()));
            assertEquals(3,all.answered);assertEquals(2,all.right);assertEquals(3,all.rounds.size());
            assertEquals(1,all.days.size());assertEquals(0,all.mastered);
            assertEquals(3,Statistics.read(db,2,Learning.day(noon())).answered);
            assertEquals(0,Statistics.read(db,0,Learning.day(noon())).answered);
            Learning.answer(db,new Quiz.Round(0,2,false,List.of(question)),0,"",noon()+300);
            assertTrue(store.state().learning.wrong(id));
            Learning.remove(db,id);
            assertFalse(store.state().learning.wrong(id));
            assertEquals(2,store.state().learning.words.get(id).errors);
        }finally{context.deleteDatabase(name);}
    }

    @Test public void allBundledCardsHaveUsablePromptsAndFullLibraryRoundsAreDistinct() throws Exception {
        List<Rules.Card> all=java.util.Arrays.asList(readLibrary(context).cards);
        java.util.regex.Pattern chinese=java.util.regex.Pattern.compile("[\\p{IsHan}，、；…（）]+");
        for(Rules.Card word:all){
            String prompt=Quiz.clue(word);
            assertTrue(word.word+" "+prompt,chinese.matcher(prompt).matches());
            assertTrue(word.word,Quiz.accepts(word,word.word));
        }
        for(int kind:new int[]{Quiz.CHOICE,Quiz.SPELL,Quiz.MIX}){
            long before=android.os.SystemClock.elapsedRealtime();
            List<Quiz.Question> round=Quiz.draw(all,all,all,kind,20,new java.util.Random(5));
            android.util.Log.i("StudyTiming","Draw 20 of "+all.size()+" ("+kind+"): "+
                    (android.os.SystemClock.elapsedRealtime()-before)+" ms");
            assertEquals(20,round.size());
            java.util.Set<String> seen=new java.util.HashSet<>();
            int choice=0;
            for(Quiz.Question q:round){
                assertTrue(seen.add(q.word.spell));
                if(q.kind==Quiz.CHOICE){choice++;assertEquals(4,q.options.size());}
            }
            assertEquals(kind==Quiz.SPELL?0:kind==Quiz.MIX?10:20,choice);
        }
    }
    @Test public void studyAndProfileExposeLearningAndRecoveryActions(){
        try(ActivityScenario<MainActivity> scene=ActivityScenario.launch(MainActivity.class)){
            await(scene,"学习");
            scene.onActivity(a->control(a,"学习").performClick());
            await(scene,"今日任务");
            scene.onActivity(a->{
                control(a,"复习巩固").performClick();
                control(a,"测试与统计").performClick();
                for(String s:new String[]{"每日目标","学习统计","单词测试","错词本","薄弱词","学习模式","挑战与练习"})
                    assertTrue(s,control(a,s).isEnabled());
                control(a,"我的").performClick();
            });
            await(scene,"数据备份与恢复");
            scene.onActivity(a->control(a,"数据备份与恢复").performClick());
            await(scene,"导出备份");
            scene.onActivity(a->assertTrue(control(a,"选择备份文件").isEnabled()));
        }
    }
}
