package com.chaiciji.app;

import android.content.Context;
import android.database.sqlite.SQLiteDatabase;
import androidx.test.platform.app.InstrumentationRegistry;
import java.util.*;
import java.io.*;
import org.junit.*;
import static org.junit.Assert.*;
import static com.chaiciji.app.Store.*;

public class AlbumTest {
    private static final Context context=InstrumentationRegistry.getInstrumentation().getTargetContext();
    static Catalog catalog;
    Local store;
    long now;
    @BeforeClass public static void load() throws Exception {catalog=readLibrary(context);}
    @Before public void setup(){store=new Local(context,catalog,null);now=System.currentTimeMillis();}
    @After public void close(){store.close();}
    @Test public void summarySeparatesEarlierBadgesAndNextReviewsByBook(){
        long today=Learning.day(now),start=Rewards.midnight(today);
        for(int b=1;b<=2;b++){
            List<Rules.Card> cards=catalog.dictionary.books.get(b);
            for(int i=0;i<10;i++){
                // Book 1 crossed both thresholds yesterday. Book 2 crosses them today.
                long day=today-(b==1?1:0)-(i==9?0:i<4?2:1);
                assertTrue(Books.grade(store,b,cards.get(i).id,0,2,Rewards.midnight(day)+i));
            }
        }
        State s=store.state();
        assertEquals("",s.album(1).rewards.earnedToday());
        assertEquals("收集达人 · 10 张\n坚持学习 · 3 天",s.album(2).rewards.earnedToday());
        assertEquals(2,s.album(1).rewards.badges());
        assertEquals(2,s.album(2).rewards.badges());
        assertEquals("暂无",Today.nextReview(s,0,start));
        assertEquals("暂无",Today.nextReview(s,3,start));
        long firstDue=Rewards.midnight(today-3)+3*Rules.DAY;
        assertEquals("现在",Today.nextReview(s,1,firstDue));
        assertNotEquals("现在",Today.nextReview(s,2,firstDue));
    }
    @Test public void learningAndGoldStayInOneBookEvenForSharedWords(){
        for(int word:new int[]{6,100012}){
            assertTrue(Books.grade(store,1,word,0,2,now));
            assertFalse(Books.grade(store,1,word,0,2,now));
            assertEquals(1,store.state().album(1).copies(word));
            assertTrue(Books.grade(store,1,word,1,2,now+1));
            assertEquals(1,store.state().album(1).rewards.tier(word));
            String id=UUID.randomUUID().toString();
            for(int slot=0;slot<2;slot++){
                assertTrue(Books.answer(store,1,word,id,slot,0,catalog.dictionary.card(word).word,now+slot+2));
                assertFalse(Books.answer(store,1,word,id,slot,0,"",now+slot+3));
            }
            assertTrue(Books.grade(store,1,word,2,0,now+5));
            State after=store.state();
            assertEquals(2,after.album(1).rewards.tier(word));
            assertEquals(1,after.album(1).copies(word));
            assertEquals(0,after.album(2).copies(word));
            assertEquals(0,after.rewards.tier(word));
            assertEquals(0,after.owned);
        }
    }
    @Test public void unfinishedPacksReserveIndependentSlotsAndSurviveBackup() throws Exception {
        store.open(0,5,1);
        int[] original=store.state().active.ids;
        for(int book=1;book<=4;book++){
            Album.open(store,book,5);
            Pack pack=store.state().album(book).active;
            assertEquals(1,pack.shown);
            Set<String> spellings=new HashSet<>();
            for(int card:pack.ids){
                assertTrue(catalog.dictionary.contains(book,card));
                assertTrue(spellings.add(catalog.dictionary.card(card).spell));
            }
            Album.advance(store,book,pack.id,1);
            Album.advance(store,book,pack.id,1);
            Album.open(store,book,1);
            State s=store.state();
            assertEquals(2,s.album(book).owned());assertEquals(2,s.album(book).active.shown);
            assertEquals(pack.ids[0],s.books.get(book).next(s.dictionary,false,now).id);
            assertTrue(Books.grade(store,book,pack.ids[0],0,1,now));
            assertEquals(1,store.state().album(book).copies(pack.ids[0]));
            assertEquals(0,s.album(book).copies(pack.ids[2]));
        }
        assertThrows(IllegalArgumentException.class,()->Album.open(store,5,1));
        File file=File.createTempFile("pack",".ccj",context.getCacheDir());
        try{
            Backup.write(store,file);
            Pack open=store.state().album(3).active;
            for(int i=2;i<=5;i++)Album.advance(store,3,open.id,i);
            assertNull(store.state().album(3).active);
            Backup.replace(store,file,Backup.inspect(store,file).digest);
            State restored=store.state();
            assertArrayEquals(original,restored.active.ids);
            assertArrayEquals(open.ids,restored.album(3).active.ids);
            assertEquals(2,restored.album(3).active.shown);
            assertEquals(2,restored.album(4).owned());
            assertEquals(1,restored.album(0).owned());
        }finally{
            file.delete();File undo=Backup.previous(store);if(undo!=null)undo.delete();
        }
    }
    @Test public void topicPinIsCancelableAndCountsOnlyAfterRating() throws Exception {
        for(int book:new int[]{0,1,2}){
            Priority.set(store,book,6,1,true,now);
            Priority.set(store,book,6,1,true,now+10);
            State s=store.state();
            assertTrue(s.album(book).queued.containsKey(6));
            assertEquals(1,s.album(book).queued.size());
            assertEquals(0,s.album(book).owned());
            if(book==0){
                Today.Task next=Today.next(s,0,now+10);
                assertEquals(6,next.word.id);assertEquals(1,next.mode);
                assertEquals(0,s.learning.fresh);
                store.grade(next.mode,next.word,2,now+11);
            }else{
                Books.Volume v=s.books.get(book);
                assertEquals(6,v.next(s.dictionary,false,now).id);assertEquals(0,v.fresh);
                Books.grade(store,book,6,0,2,now+11);
            }
            State graded=store.state();
            assertEquals(1,graded.album(book).copies(6));
            assertFalse(graded.album(book).queued.containsKey(6));
            Priority.set(store,book,6,0,true,now+12);
            s=store.state();
            if(book==0)assertEquals(6,Today.next(s,0,now+13).word.id);
            else assertEquals(6,s.books.get(book).next(s.dictionary,true,now+13).id);
            Priority.set(store,book,6,0,false,now+13);
            State canceled=store.state();
            assertEquals(now+11+3*Rules.DAY,book==0?canceled.modes.get(1).get(6).due:canceled.books.get(book).learned.get(6).due);
        }
        Priority.set(store,4,6,2,true,now+20);
        File file=File.createTempFile("priority",".ccj",context.getCacheDir());
        try{
            Backup.write(store,file);
            Priority.set(store,4,6,2,false,now+22);
            Backup.replace(store,file,Backup.inspect(store,file).digest);
            assertTrue(store.state().album(4).queued.containsKey(6));
        }finally{file.delete();File undo=Backup.previous(store);if(undo!=null)undo.delete();}
    }
    @Test public void drillBatchPreservesGradesAndExistingSchedulesAndRollsBackOnFailure(){
        Books.grade(store,1,6,0,2,now-2);
        Books.answer(store,1,6,UUID.randomUUID().toString(),0,Quiz.SPELL,"?",now-1);
        Priority.set(store,4,6,1,true,now-1);
        State before=store.state();
        long due=before.books.get(1).learned.get(6).due;
        List<ReviewBatch.Word> changes=List.of(new ReviewBatch.Word(1,6),new ReviewBatch.Word(0,6));
        Priority.batch(store,changes,2,now,true);
        Priority.batch(store,changes,2,now,true);
        State active=store.state();
        assertEquals(6,active.books.get(1).next(active.dictionary,true,now).id);
        assertEquals(6,active.next(2,true,now).id);
        assertEquals(0,active.owned);assertEquals(0,active.draws);
        assertEquals(1,active.books.get(1).answered);
        assertTrue(active.books.get(1).mistakes.contains(6));
        Priority.batch(store,changes,2,now,false);
        State undone=store.state();
        assertEquals(due,undone.books.get(1).learned.get(6).due);
        assertTrue(undone.album(4).queued.containsKey(6));
        assertTrue(undone.album(0).queued.isEmpty());
        try{
            Priority.batch(store,List.of(changes.get(0),new ReviewBatch.Word(0,100012)),2,now,true);
            fail("Invalid CET member");
        }catch(IllegalArgumentException expected){
            assertTrue(store.state().album(1).queued.isEmpty());
        }
    }
    @Test public void clozeMasksAllWholeWordsAndCoversEveryExample(){
        int total=0;
        for(Rules.Card w:catalog.cards)if(!w.example.isEmpty()){
            String prompt=Quiz.mask(w);
            assertTrue(w.word,!prompt.isEmpty());
            assertEquals(w.word,w.id==1534||w.id==3883?2:1,prompt.split("____",-1).length-1);total++;
        }
        assertTrue(total>5000);
        assertEquals("____ dogs ____?",Quiz.mask("do","Do dogs do?"));
        assertEquals("",Quiz.mask("do","A dog."));
    }
    @Test public void starsAndFirstAnswersSurviveRetryAndRestore() throws Exception {
        for(int book:new int[]{0,1}){
            int count=0;
            for(Rules.Card c:catalog.cards)if(catalog.dictionary.contains(1,c.id) && c.word.matches("[a-z]{4,10}") && !c.example.isEmpty()){
                if(book==0){
                    Priority.set(store,0,c.id,1,true,now);store.grade(1,new Rules.Progress(c.id,0,0,now),2,now);
                }else Books.grade(store,1,c.id,0,2,now);
                if(++count==6)break;
            }
            Games.Round game=Games.start(store,book,true,now);
            assertEquals(5,game.size());
            assertEquals(game.quiz.id,Games.start(store,book,true,now).quiz.id);
            Set<Integer> kinds=new HashSet<>();
            for(int i=0;i<5;i++){
                Quiz.Question q=game.quiz.questions.get(i);kinds.add(q.kind);
                Games.submit(store,game,i,q.word.word,now+i);
                Games.submit(store,game,i,"",now+i);
            }
            assertTrue(kinds.containsAll(Arrays.asList(0,1,3)));
            assertTrue(Games.start(store,book,true,now).won);
            assertEquals(1,store.state().album(book).stars);
            game=Games.start(store,book,false,now);
            for(int i=0;i<5;i++)Games.submit(store,game,i,"",now+5+i);
            Games.Round failed=Games.start(store,book,false,now);
            assertTrue(failed.done());assertFalse(failed.won);
            assertEquals(1,store.state().album(book).stars);
            Games.Round retry=Games.retry(store,failed);
            for(int i=0;i<5;i++)Games.submit(store,retry,i,i==4?"":retry.quiz.questions.get(i).word.word,now+11+i);
            State after=store.state();
            assertEquals(2,after.album(book).stars);
            assertEquals(2,after.album(book).stage);
            Statistics report=Statistics.read(store.getReadableDatabase(),-1,Learning.day(now),book);
            assertEquals(10,report.answered);assertEquals(2,report.rounds.size());
            assertTrue(report.rounds.stream().anyMatch(r->"每日挑战".equals(r.practice())));
            assertTrue(report.rounds.stream().anyMatch(r->"拼写闯关 · 第 1 关".equals(r.practice())));
            assertFalse(after.learning.achieved);
            assertEquals(5,book==0?after.learning.mistakes:after.books.get(book).mistakes.size());
            String table=book==0?"answers":"book_answers";
            assertEquals(10,android.database.DatabaseUtils.longForQuery(store.getReadableDatabase(),"SELECT count(*) FROM "+table,null));
        }
        File file=File.createTempFile("game",".ccj",context.getCacheDir());
        try{
            Backup.write(store,file);
            Backup.replace(store,file,Backup.inspect(store,file).digest);
            assertEquals(2,store.state().album(0).stars);assertEquals(2,store.state().album(1).stars);
            assertTrue(Games.start(store,1,true,now).won);
        }finally{file.delete();File undo=Backup.previous(store);if(undo!=null)undo.delete();}
    }
    @Test public void goalsUnlockPerBookButCountOnlyOneCheckIn(){
        for(int i=0;i<3;i++){
            long date=now+86400000L*i;
            for(int book=1;book<=2;book++){
                Books.goal(store,book,1,null,date);
                Books.grade(store,book,store.state().books.get(book).words.get(i).id,0,2,date);
            }
        }
        State after=store.state();
        assertEquals(3,after.album(1).bestGoal);
        assertEquals(3,after.album(2).bestGoal);
        assertEquals(0,after.album(0).bestGoal);
        assertEquals(3,android.database.DatabaseUtils.longForQuery(store.getReadableDatabase(),"SELECT count(*) FROM checkins",null));
    }
    @Test public void earnedThemesArePermanentAndTravelWithTheBook() throws Exception {
        assertThrows(IllegalArgumentException.class,()->Games.select(store,1,1));
        for(int i=0;i<5;i++){
            long date=now+i*86400000L;
            Books.goal(store,1,1,null,date);
            Books.grade(store,1,store.state().books.get(1).words.get(i).id,0,2,date);
            Games.Round r=Games.start(store,1,true,date);
            for(int j=0;j<r.size();j++)Games.submit(store,r,j,r.quiz.questions.get(j).word.word,date+1);
        }
        assertEquals(5,store.state().album(1).stars);
        Games.select(store,1,4);Games.select(store,1,1);
        assertThrows(IllegalArgumentException.class,()->Games.select(store,2,1));
        File file=File.createTempFile("theme",".ccj",context.getCacheDir());
        try{
            Backup.write(store,file);Games.select(store,1,0);
            Backup.replace(store,file,Backup.inspect(store,file).digest);
            assertEquals(1,store.state().album(1).theme);
            assertEquals(0,store.state().album(2).theme);
            assertTrue(Games.unlocked(store.getReadableDatabase(),1,4));
        }finally{file.delete();File undo=Backup.previous(store);if(undo!=null)undo.delete();}
    }
    @Test public void unfinishedDailyRoundCannotScoreAfterMidnightOrEraseTheNextDay() throws Exception {
        int book=2;
        Books.grade(store,book,6,0,2,now);
        Books.grade(store,book,100012,0,2,now);
        Games.Round round=Games.start(store,book,true,now);
        assertEquals(2,round.size());
        round=Games.submit(store,round,0,"",now);
        assertFalse(round.done());
        long next=now+Rules.DAY;
        Games.Round late=Games.submit(store,round,1,"",next);
        assertEquals(1,late.replies.size());
        Games.Round tomorrow=Games.start(store,book,true,next);
        assertNotEquals(round.quiz.id,tomorrow.quiz.id);
        for(int i=0;i<tomorrow.size();i++)Games.submit(store,tomorrow,i,"",next);
        State state=store.state();
        assertEquals(3,state.books.get(book).answered);
        assertEquals(1,state.album(book).stars);
        assertEquals(2,state.books.get(book).mistakes.size());
        assertFalse(state.learning.achieved);
        File file=File.createTempFile("overnight",".ccj",context.getCacheDir());
        try{
            Backup.write(store,file);
            assertEquals(1,Backup.inspect(store,file).stars);
        }finally{file.delete();}
    }
    @Test public void previewRejectsAnImpossibleSpellingLevelAndAnUnearnedReward() throws Exception {
        int book=1;
        Books.grade(store,book,6,0,2,now);
        Games.Round round=Games.start(store,book,false,now);
        assertEquals(Quiz.ARRANGE,round.quiz.questions.get(0).kind);
        File file=File.createTempFile("wrong-stage",".ccj",context.getCacheDir());
        try{
            SQLiteDatabase db=store.getWritableDatabase();
            db.execSQL("UPDATE play_questions SET kind=?",new Object[]{Quiz.CLOZE});
            Backup.write(store,file);
            assertThrows(IOException.class,()->Backup.inspect(store,file));
            db.execSQL("UPDATE play_questions SET kind=?",new Object[]{Quiz.ARRANGE});
            db.execSQL("UPDATE play_rounds SET won=1");
            Backup.write(store,file);
            assertThrows(IOException.class,()->Backup.inspect(store,file));
            db.execSQL("UPDATE play_rounds SET won=0");
            db.execSQL("INSERT INTO book_themes VALUES(1,2)");
            Backup.write(store,file);
            assertThrows(IOException.class,()->Backup.inspect(store,file));
            db.execSQL("DELETE FROM book_themes");
            db.execSQL("UPDATE play_questions SET kind=?",new Object[]{Quiz.SPELL});
            db.execSQL("UPDATE play_rounds SET number=2");
            Backup.write(store,file);
            assertThrows(IOException.class,()->Backup.inspect(store,file));
            db.execSQL("UPDATE play_rounds SET number=1");
            db.execSQL("UPDATE play_questions SET hint=1,kind=?",new Object[]{Quiz.ARRANGE});
            Backup.write(store,file);
            assertThrows(IOException.class,()->Backup.inspect(store,file));
        }finally{file.delete();}
    }
}
