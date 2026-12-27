package com.chaiciji.app;

import android.content.Context;
import android.database.sqlite.SQLiteDatabase;
import androidx.test.platform.app.InstrumentationRegistry;
import java.io.File;
import java.time.*;
import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;
import static com.chaiciji.app.Rules.*;
import static com.chaiciji.app.Store.*;

/** An isolated eight-day fixture also exercises the export path used in the illustrated guide. */
public class StudyHistoryTest {
    private final Context ctx=InstrumentationRegistry.getInstrumentation().getTargetContext();
    private long morning(LocalDate date){return date.atTime(8,0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();}
    @Test public void collectionAndRecallMedalsCountEachCardOnceAcrossModes() throws Exception {
        String name="medals-"+UUID.randomUUID()+".db";
        LocalDate today=LocalDate.now();
        try(Local local=new Local(ctx,readLibrary(ctx),name)){
            SQLiteDatabase db=local.getWritableDatabase();
            List<Card> words=new ArrayList<>();
            for(Card c:local.catalog.cards)
                if(c.id>=2492 && c.morphology!=null && words.size()<105)words.add(c);
            long start=morning(today.minusDays(10));
            db.beginTransaction();
            try{
                for(int i=0;i<words.size();i++){
                    int id=words.get(i).id;
                    db.execSQL("INSERT INTO packs VALUES(?,?,0,1,1,1)",new Object[]{i+1,start+i});
                    db.execSQL("INSERT INTO draws VALUES(?,0,?,?,?)",new Object[]{i+1,id,i%3,start+i});
                    db.execSQL("INSERT INTO collection VALUES(?,1,?)",new Object[]{id,start+i});
                    db.execSQL("INSERT INTO progress VALUES(?,?,0,0,?)",new Object[]{i%3,id,start+i});
                }
                db.setTransactionSuccessful();
            }finally{db.endTransaction();}
            State initial=local.state();
            for(int i=0;i<100;i++){
                int id=words.get(i).id;
                local.grade(i%3,initial.modes.get(i%3).get(id),2,morning(today.minusDays(9-i/20))+i);
            }
            State learned=local.state();
            for(int i=0;i<60;i++){
                int id=words.get(i).id;
                local.grade(i%3,learned.modes.get(i%3).get(id),2,morning(today.minusDays(4-i/15))+i);
            }
            long now=morning(today);
            Learning.plan(db,ExamPlan.start(1,today.toEpochDay()+90,7,today.toEpochDay()),now);
            for(int i=100;i<105;i++){
                int id=words.get(i).id;
                local.grade(i%3,initial.modes.get(i%3).get(id),2,now+i);
            }
            List<Quiz.Question> questions=new ArrayList<>();
            for(int i=0;i<10;i++)questions.add(new Quiz.Question(words.get(i),Quiz.SPELL,List.of(),false));
            for(int run=0;run<2;run++){
                Quiz.Round round=new Quiz.Round(UUID.randomUUID().toString(),now+run*1000,Quiz.SPELL,-1,false,questions);
                for(int i=0;i<10;i++)Learning.answer(db,round,i,words.get(i).word,now+run*1000+i);
            }
            State result=local.state();
            assertEquals(10,result.rewards.gold);
            assertEquals(60,result.rewards.flash);
            assertEquals(10,result.rewards.longest);
            assertEquals(105,result.rewards.owned);
            assertEquals(8,result.rewards.badges());
            assertEquals(10,result.rewards.todayGold);
            assertTrue(result.rewards.earnedToday().contains("金卡收藏家"));
            assertEquals(2,result.rewards.tier(words.get(0).id));
            assertEquals(1,result.rewards.tier(words.get(10).id));
            if("true".equals(InstrumentationRegistry.getArguments().getString("guideFixture")))
                Backup.write(local,new File(ctx.getCacheDir(),"medals.ccj"));
        }finally{ctx.deleteDatabase(name);}
    }
    @Test public void eightStudyDaysWithUnequalTargetsAndReviewQueuesRoundTrip() throws Exception {
        String name="calendar-"+UUID.randomUUID()+".db";
        File file=File.createTempFile("history-",".ccj",ctx.getCacheDir());
        int[] daily={12,10,8,13,15,9,11,6};
        LocalDate date=LocalDate.now();
        try(Local local=new Local(ctx,readLibrary(ctx),name)){
            SQLiteDatabase db=local.getWritableDatabase();
            int[] ids=new int[90];
            for(int i=0;i<ids.length;i++){
                int card=ids[i]=1+(i*53+379)%5377;
                long t=morning(date.minusDays(8))+i*1000L;
                db.execSQL("INSERT INTO packs VALUES(?,?,0,1,1,1)",new Object[]{i+1,t});
                db.execSQL("INSERT INTO draws VALUES(?,0,?,?,?)",new Object[]{i+1,card,i%3,t});
                db.execSQL("INSERT INTO collection VALUES(?,1,?)",new Object[]{card,t});
                db.execSQL("INSERT INTO progress VALUES(?,?,0,0,?)",new Object[]{i%3,card,t});
            }
            int cursor=0;
            for(int d=0;d<daily.length;d++){
                // Start 15 min later each day so a previous day's final card is due before this session begins.
                long t=morning(date.minusDays(7-d))+d*900000L;
                State before=local.state();
                for(int m=0;m<3;m++){
                    int count=0;
                    for(Progress p:before.modes.get(m).values()){
                        if(p.reviews==0 || p.due>t || d==7 && count>=3)continue;
                        local.grade(m,p,p.id%7==0?1:2,t+=5000);count++;
                    }
                }
                for(int n=0;n<daily[d];n++){
                    int m=cursor%3,card=ids[cursor++];
                    local.grade(m,before.modes.get(m).get(card),n%7==0?1:2,t+=5000);
                }
            }
            long today=date.toEpochDay();
            State last=local.state();
            List<Quiz.Question> questions=new ArrayList<>();
            for(int i=0;i<10;i++)questions.add(new Quiz.Question(last.card(ids[i]),Quiz.SPELL,List.of(),false));
            long started=morning(date)+7200000;
            Quiz.Round test=new Quiz.Round(UUID.randomUUID().toString(),started,Quiz.SPELL,-1,false,questions);
            for(int i=0;i<10;i++)Learning.answer(db,test,i,i%4==0?"":questions.get(i).word.word,started+10000*i);
            Statistics all=Statistics.read(db,-1,today);
            assertEquals(84,all.learned);assertEquals(6,all.pending);assertEquals(8,all.studyDays);
            assertEquals(8,all.current);assertEquals(8,all.longest);assertEquals(7,all.right);
            assertEquals(10,all.answered);assertEquals(3,local.state().learning.mistakes);
            assertTrue(all.mastered>0);assertTrue(all.repeats>0);
            for(int i=0;i<8;i++){
                Statistics.Day day=all.days.get(today-7+i);
                assertEquals(daily[i],day.fresh);
                assertEquals("day "+i+" with "+day.repeats+" reviews",daily[i]>=10,day.achieved);
            }
            for(int mode=0;mode<3;mode++){
                Statistics report=Statistics.read(db,mode,today);
                assertEquals(28,report.learned);assertEquals(2,report.pending);
                assertEquals(mode==0?4:3,report.answered);
            }
            Backup.write(local,file);
            Backup.Report preview=Backup.inspect(local,file);
            assertEquals(5,preview.achievements);assertEquals(90,preview.owned);
            if("true".equals(InstrumentationRegistry.getArguments().getString("guideFixture")))
                Backup.write(local,new File(ctx.getCacheDir(),"guide.ccj"));
        }finally{ctx.deleteDatabase(name);file.delete();}
    }
}
