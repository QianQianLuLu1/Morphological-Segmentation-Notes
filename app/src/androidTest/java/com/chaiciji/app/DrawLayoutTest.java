package com.chaiciji.app;

import android.content.SharedPreferences;
import android.os.SystemClock;
import android.view.*;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.ScrollView;
import android.widget.LinearLayout;
import androidx.test.core.app.ActivityScenario;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.*;
import static com.chaiciji.app.InteractionTest.*;
import static org.junit.Assert.*;

public class DrawLayoutTest {
    @Rule public final TestHome home=new TestHome(-2);
    private SharedPreferences prefs;
    private boolean previous,hadOption,reduced;
    private int mode;
    @Before public void setup(){
        prefs=InstrumentationRegistry.getInstrumentation().getTargetContext().getSharedPreferences("preferences",0);
        previous=prefs.getBoolean(WordSheet.DRAW_MEMORY,false);
        hadOption=prefs.contains(WordSheet.DRAW_MEMORY);
        reduced=prefs.getBoolean("reduced",false);mode=prefs.getInt("mode",0);
        prefs.edit().remove(WordSheet.DRAW_MEMORY).putInt("mode",0).putBoolean("reduced",true).apply();
    }
    @After public void restore(){
        SharedPreferences.Editor e=prefs.edit().putInt("mode",mode).putBoolean("reduced",reduced);
        if(hadOption)e.putBoolean(WordSheet.DRAW_MEMORY,previous);else e.remove(WordSheet.DRAW_MEMORY);
        e.apply();
    }
    @Test public void newInstallsStartWithTwoFacesButUpgradesRetainTheirPreviousChoice() throws Exception {
        SharedPreferences p=InstrumentationRegistry.getInstrumentation().getTargetContext()
                .getSharedPreferences("draw_defaults_test",0);
        try{
            p.edit().clear().apply();
            Store.initializePreferences(p,false);
            assertTrue(p.getBoolean("welcomePending",false));
            assertTrue(p.getBoolean(WordSheet.DRAW_MEMORY,false));
            p.edit().putBoolean(WordSheet.DRAW_MEMORY,false).apply();
            Store.initializePreferences(p,true);
            assertFalse(p.getBoolean(WordSheet.DRAW_MEMORY,true));
            p.edit().clear().apply();
            Store.initializePreferences(p,true);
            assertFalse(p.getBoolean("welcomePending",true));
            assertFalse(p.getBoolean(WordSheet.DRAW_MEMORY,false));
            p.edit().putBoolean(WordSheet.DRAW_MEMORY,true).apply();
            Store.initializePreferences(p,true);
            assertTrue(p.getBoolean(WordSheet.DRAW_MEMORY,false));
        }finally{p.edit().clear().apply();}
    }
    private static void measure(WordSheet v,int height){
        int w=v.u.dp(310),h=v.u.dp(height);
        v.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY));
        v.layout(0,0,w,h);
    }
    private static boolean scroll(View v){
        if(v instanceof ScrollView)return true;
        if(v instanceof ViewGroup group)for(int i=0;i<group.getChildCount();i++)
            if(scroll(group.getChildAt(i)))return true;
        return false;
    }
    private static void swipe(View host){
        long start=SystemClock.uptimeMillis();
        int[] actions={MotionEvent.ACTION_DOWN,MotionEvent.ACTION_MOVE,MotionEvent.ACTION_UP};
        for(int i=0;i<3;i++){
            MotionEvent event=MotionEvent.obtain(start,start+40L*i,actions[i],
                    host.getWidth()*(.2f+.3f*i),host.getHeight()*.52f,0);
            try{host.dispatchTouchEvent(event);}finally{event.recycle();}
        }
    }
    @Test public void noNestedScrollAndHiddenAnswersStayHiddenUntilRevealed(){
        try(ActivityScenario<MainActivity> scene=ActivityScenario.launch(MainActivity.class)){
            await(scene,"精简单卡");
            scene.onActivity(a->{
                Rules.Card word=a.state.word(2492);
                WordSheet plain=WordSheet.draw(a.u,word,0,true);
                measure(plain,990);
                assertFalse(scroll(plain));
                assertNotNull(find(plain,"查看译文"));assertNotNull(find(plain,"单词跟读"));
                for(String text:new String[]{"记忆卡","用法卡","拆词记忆","im-","联想记忆"})
                    assertNull(find(plain,text));
                control(a,"拆词记忆").performClick();
                assertTrue(prefs.getBoolean(WordSheet.DRAW_MEMORY,false));
                for(int m:new int[]{1,2}){
                    WordSheet pair=WordSheet.draw(a.u,word,m,false);
                    measure(pair,850);
                    assertFalse(scroll(pair));
                    if(m==2){pair.showHint();measure(pair,850);}
                    for(String text:new String[]{"记忆卡","用法卡","拆词记忆","im-","查看译文","单词跟读","试着拼一次"})
                        assertNull(find(pair,text));
                    pair.showAnswer();measure(pair,850);
                    assertNotNull(find(pair,"im-"));assertNull(find(pair,"例句"));
                    assertNotNull(find(pair,"试着拼一次"));
                    View tab=find(pair,"用法卡");
                    assertTrue(tab.performClick());measure(pair,850);
                    assertNull(find(pair,"im-"));assertNotNull(find(pair,"例句"));
                    assertTrue(find(pair,"查看译文").performClick());measure(pair,850);
                    assertNotNull(find(pair,word.bilingual.translation));
                    swipe((View)tab.getParent().getParent());measure(pair,850);
                    assertTrue(find(pair,"记忆卡").isSelected());
                    assertTrue(find(pair,"用法卡").performClick());measure(pair,850);
                    assertNotNull(find(pair,"收起译文"));
                    measure(pair,220);
                    View more=find(pair,"查看完整内容");assertNotNull(more);
                    assertTrue(more.getBottom()<=((View)more.getParent()).getHeight());
                }
                WordSheet regular=new WordSheet(a.u,word,0,true,null);
                assertTrue(scroll(regular));assertNotNull(find(regular,"拆词记忆"));
            });
        }
    }
    @Test public void smallDrawOpensOneQuestionFromDetailsAndReturnsWithoutDrawingOrGrading(){
        try(ActivityScenario<MainActivity> scene=ActivityScenario.launch(MainActivity.class)){
            await(scene,"精简单卡");
            int[] counts=new int[2];
            scene.onActivity(a->{
                counts[0]=a.state.draws;counts[1]=a.state.learning.words.size();
                LinearLayout box=a.u.col();
                WordSheet sheet=WordSheet.draw(a.u,a.state.card(2492),2,true);
                a.u.add(box,sheet,Ui.MATCH,200);
                a.page(box,()->a.selectTab(0),false);
            });
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();
            scene.onActivity(a->{
                control(a,"查看完整内容").performClick();
                View details=a.u.modal.getWindow().getDecorView();
                assertTrue(find(details,"试着拼一次").performClick());
                View question=a.u.modal.getWindow().getDecorView();
                assertNotSame(details,question);
                assertNull(find(question,"impossible"));
                assertTrue(find(question,"possible").performClick());
                assertTrue(find(question,"im-").performClick());
                assertTrue(find(question,"提交答案").performClick());
                assertNotNull(find(question,"回答错误"));
                if(!a.state.album(0).queued.containsKey(2492))
                    assertNotNull(find(question,"将错词加入复习"));
                assertTrue(find(question,"返回卡片").performClick());
            });
            await(scene,"impossible");
            scene.onActivity(a->{
                assertEquals(counts[0],a.state.draws);
                assertEquals(counts[1],a.state.learning.words.size());
                assertNull(a.u.modal);
            });
        }
    }
    @Test public void switchingSidesAndRecreatingNeverAdvanceThePack(){
        requireTestProfile();
        try(ActivityScenario<MainActivity> scene=ActivityScenario.launch(MainActivity.class)){
            await(scene,"精简单卡");
            scene.onActivity(a->{control(a,"拆词记忆").performClick();control(a,"单抽").performClick();});
            await(scene,"沿虚线向右撕开");
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();
            scene.onActivity(a->assertTrue(findDescription(a.root,"按住卡包顶部")
                    .performAccessibilityAction(AccessibilityNodeInfo.ACTION_CLICK,null)));
            await(scene,"用法卡");
            int[] counts=new int[3];
            scene.onActivity(a->{
                Store.State state=a.state;
                counts[0]=state.draws;counts[1]=state.active.ids[0];counts[2]=state.learning.words.size();
                control(a,"用法卡").performClick();
                WordSheet sheet=a.u.currentPage.findViewById(R.id.reading_card);
                sheet.getLayoutParams().height=a.u.dp(208);
                sheet.requestLayout();
            });
            await(scene,"查看完整内容");
            scene.onActivity(a->{
                control(a,"查看完整内容").performClick();
                assertNotNull(a.u.modal);
                View dialog=a.u.modal.getWindow().getDecorView();
                assertTrue(find(dialog,"查看译文").performClick());
            });
            scene.recreate();await(scene,"用法卡");
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();
            scene.onActivity(a->{
                assertTrue(control(a,"用法卡").isSelected());
                assertNotNull(a.u.modal);
                View dialog=a.u.modal.getWindow().getDecorView();
                assertNotNull(find(dialog,a.state.card(counts[1]).bilingual.translation));
                assertTrue(find(dialog,"返回卡片").performClick());
                assertEquals(1,a.state.active.shown);assertEquals(counts[1],a.state.active.ids[0]);
                assertEquals(counts[0],a.state.draws);assertEquals(counts[2],a.state.learning.words.size());
                control(a,"收下卡片").performClick();
            });
            await(scene,"记忆卡 + 用法卡");
            scene.onActivity(a->assertNull(a.state.active));
        }
    }
    @Test public void theOverflowDialogCannotUncoverTheChallengeAnswer(){
        try(ActivityScenario<MainActivity> scene=ActivityScenario.launch(MainActivity.class)){
            await(scene,"精简单卡");
            scene.onActivity(a->{
                control(a,"拆词记忆").performClick();
                LinearLayout page=a.u.col();
                a.u.add(page,WordSheet.draw(a.u,a.state.word(2492),2,false),Ui.MATCH,230);
                a.page(page,()->a.selectTab(0),false);
            });
            await(scene,"查看完整内容");
            scene.onActivity(a->{
                control(a,"查看完整内容").performClick();
                View dialog=a.u.modal.getWindow().getDecorView();
                assertTrue(find(dialog,"给我提示").performClick());
                assertNull(find(dialog,"im-"));assertNull(find(dialog,"查看译文"));
                assertNull(find(dialog,"拆词记忆"));assertNull(find(dialog,"例句"));
                assertNull(find(dialog,"试着拼一次"));
                assertNull(find(dialog,a.state.word(2492).meaning));
                assertTrue(find(dialog,"返回卡片").performClick());
                WordSheet original=a.u.currentPage.findViewById(R.id.reading_card);
                assertTrue(original.hint);assertFalse(original.answered);
            });
        }
    }
}
