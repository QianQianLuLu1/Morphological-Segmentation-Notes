package com.chaiciji.app;

import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.activity.BackEventCompat;
import androidx.test.core.app.ActivityScenario;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Rule;
import org.junit.Test;
import static com.chaiciji.app.InteractionTest.*;
import static org.junit.Assert.*;

/** Exercise interruptible transitions without recording a grade or opening a pack. */
public final class MotionFlowTest {
    @Rule public final TestHome home=new TestHome(0);

    @Test public void theSameReadingFaceRestoresItsTranslationAndCanCloseItAgain(){
        try(ActivityScenario<MainActivity> scene=ActivityScenario.launch(MainActivity.class)){
            await(scene,"我的词书");
            scene.onActivity(a->a.screens.lookup.returnToWord(3));
            await(scene,"查看译文");
            scene.onActivity(a->{
                control(a,"查看译文").performClick();
                control(a,"收起译文").performClick();
                control(a,"查看译文").performClick();
            });
            scene.recreate();
            await(scene,"收起译文");
            scene.onActivity(a->{
                WordSheet face=a.u.currentPage.findViewById(R.id.reading_card);
                assertEquals(3,face.w.id);
                String translation=face.w.bilingual.translation;
                assertNotNull(find(face,translation));
                control(a,"收起译文").performClick();
                assertNull(find(face,translation));
                assertNotNull(find(face,"查看译文"));
            });
        }
    }

    @Test public void aSecondBackGesturePicksUpTheCancelledPose(){
        try(ActivityScenario<MainActivity> scene=ActivityScenario.launch(MainActivity.class)){
            await(scene,"我的词书");
            scene.onActivity(a->control(a,"我的词书").performClick());
            await(scene,"备考词书");
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();
            scene.onActivity(a->{
                View page=a.u.currentPage;
                var dispatcher=a.getOnBackPressedDispatcher();
                dispatcher.dispatchOnBackStarted(new BackEventCompat(0,120,0,BackEventCompat.EDGE_LEFT));
                dispatcher.dispatchOnBackProgressed(new BackEventCompat(150,145,.7f,BackEventCompat.EDGE_LEFT));
                float x=page.getTranslationX(),scale=page.getScaleX();
                if(!a.reduced()){assertTrue(x>0);assertTrue(scale<1);}
                dispatcher.dispatchOnBackCancelled();
                dispatcher.dispatchOnBackStarted(new BackEventCompat(0,120,0,BackEventCompat.EDGE_LEFT));
                assertEquals(x,page.getTranslationX(),.01f);
                assertEquals(scale,page.getScaleX(),.001f);
                dispatcher.onBackPressed();
            });
            await(scene,"我的词书");
            scene.onActivity(a->assertNotNull(find(a.u.currentPage,"分模式学习")));
        }
    }

    @Test public void aQueryKeepsTheLastFrameButOnlyNewResultsCanOpen(){
        try(ActivityScenario<MainActivity> scene=ActivityScenario.launch(MainActivity.class)){
            await(scene,"我的词书");
            scene.onActivity(a->{
                findDescription(a.u.currentPage,"搜索单词").performClick();
                EditText field=(EditText)findDescription(a.u.currentPage,"输入英文或中文");
                field.setText("IMPOSSIBLE");
            });
            await(scene,"找到 1 条结果");
            await(scene,"impossible");
            scene.onActivity(a->{
                View old=control(a,"impossible");
                EditText field=(EditText)findDescription(a.u.currentPage,"输入英文或中文");
                field.setText("zzzzzzzzzzzzzzz");
                field.setText("TEAR");
                assertTrue(old.isAttachedToWindow());
                old.performClick();
                assertEquals("lookup",a.screens.route);
                assertSame(old,control(a,"impossible"));
            });
            await(scene,"tear");
            scene.onActivity(a->{
                assertNull(find(a.u.currentPage,"impossible"));
                View source=control(a,"tear");
                assertTrue(source.requestFocusFromTouch());
                source.performClick();
                assertEquals("lookupDetail",a.screens.route);
            });
            scene.recreate();
            await(scene,"词典详情");
            scene.onActivity(a->a.getOnBackPressedDispatcher().onBackPressed());
            await(scene,"tear");
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();
            scene.onActivity(a->{
                assertEquals("lookup",a.screens.route);
                assertTrue(control(a,"tear").isFocused());
                assertEquals("TEAR",((EditText)findDescription(a.u.currentPage,"输入英文或中文")).getText().toString());
            });
        }
    }

    @Test public void settlingAnInterruptedFoldRetainsTheFinalContentAndDisabledContrast(){
        try(ActivityScenario<MainActivity> scene=ActivityScenario.launch(MainActivity.class)){
            await(scene,"分模式学习");
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();
            boolean[] previous=new boolean[2];
            try{
                scene.onActivity(a->{
                    previous[0]=a.prefs.contains("reduced");
                    previous[1]=a.prefs.getBoolean("reduced",false);
                    a.prefs.edit().putBoolean("reduced",false).apply();a.motionPreferenceChanged();
                    View header=control(a,"分模式学习");
                    header.performClick();header.performClick();header.performClick();
                    assertEquals("已展开",header.getStateDescription());
                });
                InstrumentationRegistry.getInstrumentation().waitForIdleSync();
                scene.onActivity(a->{
                    View header=control(a,"分模式学习");
                    header.performClick();header.performClick();
                    LinearLayout sample=a.u.col();
                    TextView key=a.u.button("A",Ui.AQUA,Ui.TEAL,()->{});
                    a.u.add(sample,key,48,48);
                    a.root.addView(sample);
                    try{
                        Motion.enabled(a.u,key,false,.25f);
                        Motion.enter(a.u,sample,9,8,300,60);
                        a.prefs.edit().putBoolean("reduced",true).apply();a.motionPreferenceChanged();
                        assertFalse(key.isEnabled());
                        assertEquals(.25f,key.getAlpha(),0);
                        assertEquals(1,sample.getAlpha(),0);
                        assertEquals(0,sample.getTranslationX(),0);
                        assertEquals(0,sample.getTranslationY(),0);
                    }finally{a.root.removeView(sample);}
                    assertNull(((View)header.getParent()).getClipBounds());
                    assertNotNull(find(a.u.currentPage,"学习新词"));
                    header.performClick();
                    assertEquals("已收起",header.getStateDescription());
                    assertNull(find(a.u.currentPage,"学习新词"));
                });
            }finally{
                scene.onActivity(a->{
                    if(previous[0])a.prefs.edit().putBoolean("reduced",previous[1]).apply();
                    else a.prefs.edit().remove("reduced").apply();
                    a.motionPreferenceChanged();
                });
            }
        }
    }
}
