package com.chaiciji.app;

import android.content.Context;
import android.database.sqlite.SQLiteDatabase;
import java.io.*;
import androidx.test.platform.app.InstrumentationRegistry;
import java.util.*;
import org.junit.*;
import static org.junit.Assert.*;
import static com.chaiciji.app.Store.*;

public class UpgradeStudyTest {
    private final Context context=InstrumentationRegistry.getInstrumentation().getTargetContext();
    private final String name="prep-"+UUID.randomUUID()+".db";
    private Local store;
    private SQLiteDatabase db;
    private long now,day;
    @Before public void open() throws Exception {
        store=new Local(context,readLibrary(context),name);
        db=store.getWritableDatabase();
        day=Learning.day(System.currentTimeMillis());
        now=java.time.LocalDate.ofEpochDay(day).atTime(12,0).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli();
    }
    @After public void close(){
        File undo=Backup.previous(store);
        if(undo!=null)undo.delete();
        store.close();context.deleteDatabase(name);
    }
    private int take(int pool,int mode){
        store.open(pool,1,mode);Pack pack=store.state().active;
        store.advance(pack.id,1,mode);
        return pack.ids[0];
    }
    private void rate(int id,int mode,int grade,long time){
        store.grade(mode,store.state().modes.get(mode).get(id),grade,time);
    }
    private Quiz.Round answer(int id,boolean right,long t){
        Rules.Card card=store.state().card(id);
        Quiz.Question q=new Quiz.Question(card,Quiz.SPELL,List.of(),false);
        Quiz.Round r=new Quiz.Round(Quiz.SPELL,-1,false,List.of(q));
        Learning.answer(db,r,0,right?card.word:"",t);
        return r;
    }
    @Test public void priorityPacksPreferReadingFrequencyButNeverDisplaceDueReviews(){
        Learning.target(db,5,now);
        int old=take(1,2);
        rate(old,2,0,now-3600000);
        store.fillToday(0,now,1);
        State s=store.state();
        assertEquals(old,Today.next(s,0,now,1).word.id);
        assertEquals(4,s.counts(0,now)[0]);
        for(int id:s.modes.get(0).keySet())assertTrue(s.card(id).frequency.reading4>0);
        rate(old,2,2,now);
        s=store.state();
        assertEquals(old==4827?"to":"the",s.card(Today.next(s,0,now,1).word.id).word);
        assertEquals(1,s.learning.fresh);
    }
    @Test public void v2BackupKeepsGoldPlanAndHistory() throws Exception {
        File f=File.createTempFile("history-v2-",".ccj",context.getCacheDir());
        try{
            try(InputStream in=InstrumentationRegistry.getInstrumentation().getContext().getAssets().open("history-v2.ccj");
                FileOutputStream out=new FileOutputStream(f)){
                byte[] chunk=new byte[8192];
                for(int n;(n=in.read(chunk))!=-1;)out.write(chunk,0,n);
            }
            Backup.Report report=Backup.inspect(store,f);
            assertEquals(105,report.owned);
            Backup.replace(store,f,report.digest);
            State state=store.state();
            assertEquals(10,state.rewards.gold);
            assertEquals(105,state.learning.words.size());
            assertEquals(1,Learning.savedPlan(db,0).pool);
        }finally{f.delete();}
    }
    @Test public void missedQuizIsDueNextMorningWithoutChangingTheOriginalGrade() throws Exception {
        int id=take(1,2);
        Learning.target(db,1,now);
        rate(id,2,2,now);
        rate(id,2,2,now+1);
        long tomorrow=java.time.LocalDate.ofEpochDay(day+1).atStartOfDay(java.time.ZoneId.systemDefault())
                .toInstant().toEpochMilli();
        assertTrue(store.state().modes.get(2).get(id).due>tomorrow);
        answer(id,false,now+2);
        answer(id,false,now+3);
        State s=store.state();
        assertEquals(tomorrow,s.modes.get(2).get(id).due);
        assertEquals(0,s.dueAll(tomorrow-1));
        assertEquals(1,s.dueAll(tomorrow));
        assertEquals(2,s.modes.get(2).get(id).reviews);
        assertTrue(s.learning.achieved);
        assertEquals(1,s.rewards.tier(id));
        File file=File.createTempFile("due-",".ccj",context.getCacheDir());
        try{
            Backup.write(store,file);
            rate(id,2,0,tomorrow);
            answer(id,false,tomorrow+5);
            assertEquals(tomorrow+30*60_000L,store.state().modes.get(2).get(id).due);
            Backup.replace(store,file,Backup.inspect(store,file).digest);
            assertEquals(tomorrow,store.state().modes.get(2).get(id).due);
            rate(id,2,2,tomorrow);
            assertEquals(0,store.state().dueAll(tomorrow+Rules.DAY));
        }finally{file.delete();}
    }
    @Test public void flashAndGoldArePermanentAndOnlyNewCorrectAnswersPromote(){
        int id=take(1,0);store.add(id,1);
        rate(id,0,2,now);
        answer(id,true,now+1);answer(id,true,now+2);
        assertEquals(0,store.state().rewards.tier(id));
        rate(id,1,2,now+3);
        assertEquals(1,store.state().rewards.tier(id));
        answer(id,true,now+4);
        answer(id,false,now+5);
        Quiz.Round once=answer(id,true,now+6);
        Learning.answer(db,once,0,store.state().card(id).word,now+7);
        assertEquals(1,store.state().rewards.tier(id));
        answer(id,true,now+8);
        rate(id,0,0,now+9);answer(id,false,now+10);
        assertEquals(2,store.state().rewards.tier(id));
        assertEquals(1,store.state().rewards.gold);
        assertEquals(1,store.state().rewards.flash);
        assertEquals(2,store.state().rewards.badges());
    }
    @Test public void planCountsOnlyScopedNewCardsButRequiresAllDueReviews(){
        int six=take(2,0),four=take(1,2);
        Learning.target(db,12,now);
        Learning.plan(db,ExamPlan.start(1,day+4121,7,day),now);
        assertEquals(1,store.state().learning.required);
        rate(six,0,0,now);
        assertEquals(0,store.state().learning.fresh);
        rate(four,2,2,now+301000);
        assertFalse(Learning.overview(db,now+301000).achieved);
        rate(six,0,2,now+302000);
        assertTrue(Learning.overview(db,now+302000).achieved);
        assertEquals(0,Learning.overview(db,now+4114*Rules.DAY).required);
        Learning.Overview after=Learning.overview(db,now+4122*Rules.DAY);
        assertNull(after.plan);assertEquals(12,after.required);
    }
    @Test public void savingDuringRevisionKeepsTheBreakUntilTheBufferIsExplicitlyChanged(){
        ExamPlan saved=ExamPlan.start(1,day+3,7,day-10);
        Learning.plan(db,saved,now-10*Rules.DAY);
        Learning.Overview current=Learning.overview(db,now);
        assertTrue(current.reviewing());
        Learning.plan(db,current.plan,now);
        Learning.Overview revised=Learning.overview(db,now);
        assertEquals(7,revised.plan.reserve);
        assertTrue(revised.reviewing());
        assertEquals(0,revised.required);
        store.fillToday(1,now);
        assertEquals(0,store.state().draws);
        assertFalse(revised.achieved);
        Learning.plan(db,ExamPlan.start(2,day+3,0,day),now);
        assertEquals(421,Learning.overview(db,now).required);
        Learning.target(db,9,now);
        assertNull(store.state().learning.plan);
        assertEquals(9,store.state().learning.required);
    }
    @Test public void exactTopUpRespectsExistingCardsAndOpenPackAcrossRetries(){
        int six=take(2,2);
        rate(six,2,0,now-Rules.DAY);
        int first=take(1,1);
        store.open(1,5,1);Pack pending=store.state().active;
        Learning.plan(db,ExamPlan.start(1,day+522,7,day),now);
        assertEquals(8,store.state().learning.required);
        assertEquals(six,Today.next(store.state(),0,now).word.id);
        rate(six,2,2,now);
        assertEquals(first,Today.next(store.state(),0,now).word.id);
        store.fillToday(0,now);
        store.fillToday(0,now);
        State after=store.state();
        assertEquals(9,after.owned);
        assertEquals(9,after.draws);
        assertEquals(5,after.packCount);
        assertEquals(6,after.counts(0,now)[0]);
        assertEquals(1,after.active.shown);
        assertArrayEquals(pending.ids,after.active.ids);
        for(int i=1;i<5;i++)assertEquals(0,after.copies[pending.ids[i]]);
        for(int i=0;i<8;i++){
            Today.Task task=Today.next(store.state(),0,now);
            assertEquals(4,store.state().card(task.word.id).level);
            rate(task.word.id,task.mode,2,now+i+1);
        }
        assertNull(Today.next(store.state(),0,now+20));
        assertTrue(store.state().learning.achieved);
    }
    @Test public void lastLearningDayCanExceedManualLimitAndLeavesHiddenCardsInTheManualPack() throws Exception {
        store.open(2,5,2);
        Pack manual=store.state().active;
        Learning.plan(db,ExamPlan.start(2,day+1,7,day),now);
        store.fillToday(0,now);
        store.fillToday(0,now);
        State filled=store.state();
        assertEquals(1263,filled.learning.required);
        assertEquals(1259,filled.owned);
        assertEquals(1259,filled.draws);
        assertEquals(1258,filled.counts(0,now)[0]);
        assertArrayEquals(manual.ids,filled.active.ids);
        for(int i=1;i<5;i++)assertEquals(0,filled.copies[manual.ids[i]]);
        for(Pack pack:store.history()){
            Set<String> spellings=new HashSet<>();
            assertEquals(pack.id!=manual.id,pack.automatic);
            for(int id:pack.ids){
                assertEquals(6,filled.card(id).level);
                assertTrue(spellings.add(filled.card(id).spell));
            }
        }
        for(int shown=1;shown<=5;shown++)store.advance(manual.id,shown,2);
        store.fillToday(0,now);
        assertEquals(1263,store.state().owned);
        assertEquals(1263,store.state().draws);
        File file=File.createTempFile("large-plan-",".ccj",context.getCacheDir());
        try{
            Backup.write(store,file);
            assertEquals(1263,Backup.inspect(store,file).owned);
        }finally{file.delete();}
    }
    @Test public void dailyQuestionsResumeTheSameRoundAndNeverAffectCheckIn(){
        Learning.target(db,6,now);
        assertNull(DailyQuiz.open(store,now));
        int previous=take(1,2);
        rate(previous,2,2,now-Rules.DAY);
        store.fillToday(1,now);
        for(int i=0;i<6;i++)rate(Today.next(store.state(),1,now).word.id,1,2,now+i);
        DailyQuiz quiz=DailyQuiz.open(store,now+10);
        assertEquals(5,quiz.round.questions.size());
        for(Quiz.Question q:quiz.round.questions)assertNotEquals(previous,q.word.id);
        Learning.answer(db,quiz.round,0,"",now+11);
        DailyQuiz resumed=DailyQuiz.open(store,now+12);
        assertEquals(quiz.round.id,resumed.round.id);
        assertEquals(1,resumed.responses.size());
        assertFalse(resumed.done());
        DailyQuiz.skip(db,quiz.round.id);
        assertTrue(DailyQuiz.open(store,now+13).done());
        assertTrue(store.state().learning.achieved);
        assertNull(DailyQuiz.open(store,now+Rules.DAY));
    }
    @Test public void realV120HistoryBackfillsAndUndoRecoversPlanGoldAndDailyQuestions() throws Exception {
        int id=take(1,0);
        rate(id,0,2,now);rate(id,0,2,now+1);
        answer(id,true,now+2);answer(id,true,now+3);
        Learning.plan(db,ExamPlan.start(1,day+606,7,day),now);
        store.fillToday(1,now+5);
        DailyQuiz original=DailyQuiz.open(store,now+6);
        File file=File.createTempFile("v120-",".ccj",context.getCacheDir());
        try(InputStream in=InstrumentationRegistry.getInstrumentation().getContext().getAssets().open("history-v1.ccj");
            OutputStream out=new FileOutputStream(file)){
            Backup.copy(in,out);
        }
        try{
            Backup.Report report=Backup.inspect(store,file);
            assertEquals(84,report.learned());
            assertEquals(1,store.state().rewards.gold);
            Backup.replace(store,file,report.digest);
            assertEquals(90,store.state().owned);
            assertEquals(8,store.state().rewards.longest);
            assertTrue(store.state().rewards.flash>=32);
            assertNull(store.state().learning.plan);
            File undo=Backup.previous(store);
            Backup.replace(store,undo,Backup.inspect(store,undo).digest);
            assertEquals(day+606,store.state().learning.plan.exam);
            assertEquals(2,store.state().rewards.tier(id));
            assertEquals(original.round.id,DailyQuiz.open(store,now+7).round.id);
            assertEquals(7,store.state().owned);
            assertTrue(store.history().get(0).automatic);
        }finally{file.delete();}
    }
    @Test public void migrationReplaysOnlyPostFlashStreaksEvenAfterLaterMistakes(){
        int id=take(1,0),second=take(2,1);
        rate(id,0,2,now);rate(second,1,2,now+1);
        answer(second,true,now+2);answer(second,true,now+3);
        rate(id,0,2,now+4);rate(second,1,2,now+5);
        answer(id,true,now+6);answer(id,true,now+7);
        answer(id,false,now+8);rate(id,0,0,now+9);
        answer(second,true,now+10);answer(second,false,now+11);answer(second,true,now+12);
        db.delete("finishes",null,null);
        Rewards.backfill(db);
        Rewards rewards=store.state().rewards;
        assertEquals(2,rewards.tier(id));
        assertEquals(1,rewards.tier(second));
        assertTrue(rewards.halfway(second));
        assertEquals(2,rewards.flash);
        assertEquals(1,rewards.gold);
    }
    @Test public void backupResumesPartlyAnsweredQuizAndRejectsAnUnstudiedDay() throws Exception {
        Learning.target(db,5,now);
        store.fillToday(0,now);
        for(int i=0;i<5;i++)rate(Today.next(store.state(),0,now).word.id,0,2,now+i);
        DailyQuiz original=DailyQuiz.open(store,now+10);
        Learning.answer(db,original.round,0,"",now+11);
        File file=File.createTempFile("daily-",".ccj",context.getCacheDir());
        try{
            Backup.write(store,file);
            DailyQuiz.skip(db,original.round.id);
            Backup.replace(store,file,Backup.inspect(store,file).digest);
            DailyQuiz restored=DailyQuiz.open(store,now+12);
            assertFalse(restored.done());
            assertEquals(original.round.id,restored.round.id);
            assertEquals(List.of(""),restored.responses);
            for(int i=0;i<5;i++){
                Quiz.Question before=original.round.questions.get(i),after=restored.round.questions.get(i);
                assertEquals(before.word,after.word);assertEquals(before.options,after.options);
                assertEquals(before.hint,after.hint);assertEquals(before.kind,after.kind);
            }
            db.execSQL("UPDATE review_info SET day=day-1");
            db.execSQL("UPDATE achievements SET day=day-1");
            Backup.write(store,file);
            assertThrows(IOException.class,()->Backup.inspect(store,file));
        }finally{file.delete();}
    }
    @Test public void versionThreeArchiveKeepsCustomDefinitionsAndItsOwnMistakes() throws Exception {
        File f=File.createTempFile("history-v3-",".ccj",context.getCacheDir());
        try{
            try(InputStream in=InstrumentationRegistry.getInstrumentation().getContext().getAssets().open("history-v3.ccj");
                FileOutputStream out=new FileOutputStream(f)){
                byte[] chunk=new byte[8192];
                for(int n;(n=in.read(chunk))!=-1;)out.write(chunk,0,n);
            }
            Backup.Report report=Backup.inspect(store,f);
            assertEquals(2,report.bookAnswers);assertEquals(2,report.bookLearned);
            assertEquals(5,report.terms);assertEquals(1,report.customBooks);
            Backup.replace(store,f,report.digest);
            State snapshot=store.state();
            assertEquals(5,snapshot.lastBook);
            assertEquals("登机牌",snapshot.word(-2).meaning);
            assertEquals(2,snapshot.books.get(5).mistakes.size());
            assertEquals(0,snapshot.album(1).owned());assertEquals(0,snapshot.album(0).owned());
            assertEquals(1,android.database.DatabaseUtils.longForQuery(db,"SELECT count(*) FROM checkins",null));
        }finally{f.delete();}
    }
    @Test public void versionFourRestoresBuiltInPrioritiesAndUndoRecoversNewCustomQueue() throws Exception {
        int book=Notebooks.create(store,"本机练习");
        Notebooks.add(store,book,List.of(BookImport.Entry.reference(store.catalog.byId[2492])));
        int term=store.state().books.get(book).words.get(0).id;
        Priority.set(store,book,term,1,true,now);
        File f=File.createTempFile("history-v4-",".ccj",context.getCacheDir());
        try{
            // 1.7.0 Android 15 emulator export with all 32 format-four tables.
            try(InputStream in=InstrumentationRegistry.getInstrumentation().getContext().getAssets().open("history-v4.ccj");
                FileOutputStream out=new FileOutputStream(f)){
                Backup.copy(in,out);
            }
            Backup.Report report=Backup.inspect(store,f);
            assertEquals(2,report.queued);assertEquals(5,report.terms);
            assertEquals(33,report.bookAnswers);
            assertTrue(store.state().books.get(book).customPriority.containsKey(term));
            Backup.replace(store,f,report.digest);
            assertEquals(0,android.database.DatabaseUtils.queryNumEntries(db,"custom_priority"));
            assertEquals(2,android.database.DatabaseUtils.queryNumEntries(db,"priority"));
            assertEquals(5,android.database.DatabaseUtils.queryNumEntries(db,"play_rounds"));
            File undo=Backup.previous(store);
            Backup.replace(store,undo,Backup.inspect(store,undo).digest);
            assertEquals(Map.of(term,now),store.state().books.get(book).customPriority);
        }finally{f.delete();}
    }
    private void removeVersionEightTables(){
        List<String> names=new ArrayList<>();
        try(android.database.Cursor triggers=db.rawQuery("SELECT name FROM sqlite_master WHERE type='trigger' AND name GLOB 'sync_*'",null)){
            while(triggers.moveToNext())names.add(triggers.getString(0));
        }
        for(String name:names)db.execSQL("DROP TRIGGER "+name);
        for(String name:new String[]{"sync_changes","sync_batches","sync_meta","sync_shadow","sync_refs",
                "sync_removals","sync_deadlines","study_samples"})db.execSQL("DROP TABLE "+name);
        db.execSQL("DROP INDEX pending_pack");db.execSQL("DROP INDEX pending_book_pack");
        db.execSQL("CREATE UNIQUE INDEX one_open ON packs(closed) WHERE closed=0");
        db.execSQL("CREATE UNIQUE INDEX unfinished_book_pack ON book_packs(book) WHERE closed=0");
    }
    @Test public void versionSevenAcquiresLocalMetadataWithoutStartingSync() throws Exception {
        store.open(0,5,2);
        int[] pack=store.state().active.ids;
        removeVersionEightTables();db.setVersion(7);store.close();
        store=new Local(context,readLibrary(context),name);db=store.getWritableDatabase();
        assertEquals(8,db.getVersion());assertArrayEquals(pack,store.state().active.ids);
        assertEquals("",SyncStore.view(store).group());
        assertTrue(SyncStore.view(store).seen().isEmpty());
    }
    @Test public void versionSixDatabaseRetainsIndependentBooksAndExistingPriorities() throws Exception {
        int book=Notebooks.create(store,"复习计划");
        Notebooks.add(store,book,List.of(BookImport.Entry.reference(store.catalog.byId[2492])));
        int term=store.state().books.get(book).words.get(0).id;
        Books.grade(store,book,term,0,2,now);
        Priority.set(store,1,6,1,true,now);
        long due=store.state().books.get(book).learned.get(term).due;
        removeVersionEightTables();
        db.execSQL("DROP TABLE custom_priority");
        db.setVersion(6);
        store.close();
        store=new Local(context,readLibrary(context),name);
        db=store.getWritableDatabase();
        assertEquals(8,db.getVersion());
        State s=store.state();
        assertTrue(s.album(1).queued.containsKey(6));
        assertTrue(s.books.get(book).customPriority.isEmpty());
        assertEquals(due,s.books.get(book).learned.get(term).due);
        Priority.set(store,book,term,1,true,now+1);
        assertEquals(now+1,store.state().books.get(book).learned.get(term).due);
    }
    @Test public void migrateBookHistoryAfterFirstRememberedPairAndNeverLoseGold() throws Exception {
        String uid=UUID.randomUUID().toString();
        int card=6;
        for(int b=1;b<=2;b++){
            Books.grade(store,b,card,0,2,now);
            Books.answer(store,b,card,uid,b*4,0,"abnormal",now+1);
            Books.grade(store,b,card,1,2,now+2);
            Books.answer(store,b,card,uid,b*4+1,0,"abnormal",now+3);
            Books.answer(store,b,card,uid,b*4+2,0,b==1?"abnormal":"",now+4);
            Books.grade(store,b,card,2,0,now+5);
        }
        store.open(0,5,2);
        int[] ids=store.state().active.ids;
        removeVersionEightTables();
        db.execSQL("DROP VIEW schedule");
        db.execSQL("CREATE VIEW schedule AS SELECT p.mode,p.card,p.reviews,p.streak,CAST(coalesce(e.due,p.due) AS INTEGER) "+
                "AS due FROM progress p LEFT JOIN early_reviews e USING(mode,card)");
        for(String table:new String[]{"custom_priority","book_owned","book_finishes","book_draws","book_packs","priority",
                "book_goal_days","play_questions","play_rounds","book_themes"})db.execSQL("DROP TABLE "+table);
        db.setVersion(5);
        store.close();
        store=new Local(context,readLibrary(context),name);
        db=store.getWritableDatabase();assertEquals(8,db.getVersion());
        State s=store.state();assertArrayEquals(ids,s.active.ids);
        assertEquals(2,s.album(1).rewards.tier(card));
        assertEquals(1,s.album(2).rewards.tier(card));
        assertFalse(s.album(2).rewards.halfway(card));
        assertEquals(2,s.album(1).rewards.badges());
        assertEquals(1,s.album(2).rewards.badges());
        assertEquals(3,s.books.get(1).learned.get(card).reviews);
        assertEquals(3,s.books.get(2).answered);assertEquals(1,s.books.get(2).mistakes.size());
        assertEquals(1,s.album(1).owned());assertEquals(1,s.album(2).owned());
        assertEquals(0,s.album(3).owned());
        File f=File.createTempFile("migrate-",".ccj",context.getCacheDir());
        try{
            Backup.write(store,f);
            Backup.replace(store,f,Backup.inspect(store,f).digest);
            assertEquals(1,store.state().album(1).copies(card));assertEquals(1,store.state().album(1).rewards.gold);
        }finally{f.delete();}
    }
}
