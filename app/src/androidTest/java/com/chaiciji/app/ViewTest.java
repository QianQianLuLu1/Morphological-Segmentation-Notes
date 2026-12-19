package com.chaiciji.app;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.SystemClock;
import android.view.ContextThemeWrapper;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.Test;

import java.util.concurrent.FutureTask;

import static org.junit.Assert.*;

public final class ViewTest {
    private static void runOnMain(Runnable test) throws Exception {
        FutureTask<Void> work = new FutureTask<>(test, null);
        InstrumentationRegistry.getInstrumentation().runOnMainSync(work);
        // Surface failures to JUnit without crashing the application process.
        work.get();
    }

    private static Context context() {
        return new ContextThemeWrapper(
                InstrumentationRegistry.getInstrumentation().getTargetContext(),
                R.style.Theme_Chaiciji);
    }

    private static final class Events implements PackStage.Listener {
        int opened;
        boolean partial;
        @Override public void torn() { opened++; }
        @Override public void hint(boolean partial) { this.partial = partial; }
    }

    private static PackStage layout(Events events, int count, int w, int h) {
        Context c = context();
        float d = c.getResources().getDisplayMetrics().density;
        // Use the reduced-motion option to hold the pack steady for deterministic touch input.
        PackStage stage = new PackStage(c, 0, count, true, events);
        new android.widget.FrameLayout(c).addView(stage);
        int width = Math.round(w*d), height = Math.round(h*d);
        stage.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
        stage.layout(0, 0, width, height);
        Bitmap backing = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        stage.draw(new Canvas(backing));
        backing.recycle();
        return stage;
    }

    private static void swipe(PackStage view, float from, float to, float offset) {
        float d = view.getResources().getDisplayMetrics().density;
        float s = Math.min(Math.min(view.getWidth()*.685f/300, view.getHeight()*.815f/408), 1.3f*d);
        float angle = (float) Math.toRadians(-4.5);
        long now = SystemClock.uptimeMillis();
        for (int i=0; i<=18; i++) {
            float x = from+(to-from)*i/18-150, y = -155+offset;
            float px = view.getWidth()*.5f+s*(x*(float)Math.cos(angle)-y*(float)Math.sin(angle));
            float py = view.getHeight()*.494f+s*(x*(float)Math.sin(angle)+y*(float)Math.cos(angle));
            int action = i==0 ? MotionEvent.ACTION_DOWN :
                    (i==18 ? MotionEvent.ACTION_UP : MotionEvent.ACTION_MOVE);
            MotionEvent ev = MotionEvent.obtain(now, now+10L*i, action, px, py, 0);
            try { view.onTouchEvent(ev); } finally { ev.recycle(); }
        }
    }

    @Test public void sealMustStartOnTabAndResumesAcrossSizes() throws Exception {
        runOnMain(()-> {
            for (int count : new int[]{1, 5}) {
                Events events = new Events();
                PackStage first = layout(events, count, 360, 480);
                swipe(first, 133, 321, 0);    // Middle of a sealed pack.
                swipe(first, 10, 318, 153);   // Across the mascot.
                swipe(first, 10, -36, 0);     // Wrong direction.
                assertEquals(0, first.tearProgress(), .0001);
                assertEquals(0, events.opened);
                swipe(first, 10, 158, 0);
                assertTrue(events.partial);
                assertEquals(.51, first.tearProgress(), .03);
                assertEquals(0, events.opened);
                PackStage rotated = layout(events, count, 600, 310);
                rotated.restoreFront(first.tearProgress());
                assertEquals(first.tearProgress(), rotated.tearProgress(), .001);
                swipe(rotated, 151, 319, 0);
                swipe(rotated, 10, 319, 0);
                assertEquals(1, events.opened);
            }
        });
    }

    @Test public void cancelledTearRetainsItsEdgeAndIgnoresTheRestOfThePointerStream() throws Exception {
        runOnMain(()->{
            Events events=new Events();
            PackStage stage=layout(events,5,360,480);
            int[] clicks={0};
            stage.setOnClickListener(v->clicks[0]++);
            float density=stage.getResources().getDisplayMetrics().density;
            long now=SystemClock.uptimeMillis();
            for(int action:new int[]{MotionEvent.ACTION_DOWN,MotionEvent.ACTION_CANCEL,MotionEvent.ACTION_UP}){
                MotionEvent event=MotionEvent.obtain(now,now+10,action,55*density,118*density,0);
                try{stage.onTouchEvent(event);}finally{event.recycle();}
            }
            assertEquals("A cancelled gesture never becomes a click",0,clicks[0]);
            assertEquals(0,events.opened);
            swipe(stage,10,171,0);
            float edge=stage.tearProgress();
            swipe(stage,160,35,0);
            assertEquals(edge,stage.tearProgress(),.001f);
            swipe(stage,158,320,0);
            assertEquals(1,events.opened);
        });
    }

    private static TextView find(View view, String value) {
        if (view instanceof TextView && ((TextView)view).getText().toString().contains(value)) {
            return (TextView)view;
        }
        if (view instanceof ViewGroup) {
            ViewGroup container = (ViewGroup) view;
            for (int i=0; i<container.getChildCount(); i++) {
                TextView item = find(container.getChildAt(i), value);
                if (item!=null) return item;
            }
        }
        return null;
    }

    @Test public void maskedAnswersAreAbsentFromTheTextTreeUntilRequested() throws Exception {
        runOnMain(()-> {
            Ui ui = new Ui(context());
            Rules.Card card = new Rules.Card(1, "review", "review", "rɪˈvju", "v. 复习，评论，回顾",
                    "We review the notes after class.", 4, 2, "", "reviewer", "", "", "原创");
            for (int mode=0; mode<3; mode++) {
                int[] callbacks = {0};
                WordSheet sheet = new WordSheet(ui, card, mode, false, ()->callbacks[0]++);
                assertEquals(mode==0, sheet.answered);
                assertEquals(mode!=2, find(sheet,card.example)!=null);
                if (mode!=0) {
                    assertNull(find(sheet,card.meaning));
                    assertNull(find(sheet,card.family));
                    if (mode==2) {
                        assertNull(find(sheet,card.ipa));
                        assertTrue(find(sheet, "给我提示").performClick());
                        assertNotNull(find(sheet,card.ipa));
                        assertNull(find(sheet,card.meaning));
                        assertNull(find(sheet,card.example));
                    } else {
                        assertNotNull(find(sheet, "复"));
                        assertNull(find(sheet, "回顾"));
                    }
                    TextView reveal=find(sheet, "查看答案");
                    TextView sound=find(sheet,card.ipa);
                    TextView example=find(sheet,card.example);
                    assertTrue(reveal.performClick());
                    // A queued second access action can target the just-removed button.
                    reveal.performClick();
                    assertEquals(1,callbacks[0]);
                    assertSame("Reading the answer keeps the current pronunciation",sound,find(sheet,card.ipa));
                    if(example!=null)assertSame("The existing example remains selectable",example,find(sheet,card.example));
                }
                assertTrue(sheet.answered);
                assertNotNull(find(sheet,card.meaning));
                assertNotNull(find(sheet,card.family));
                assertNotNull(find(sheet,card.example));
                assertNull(find(sheet,"查看答案"));
            }
        });
    }

    @Test public void touchLightsTheContactPointAndCancelDoesNotClick() throws Exception {
        runOnMain(() -> {
            Context context = new ContextThemeWrapper(context(), R.style.Theme_Chaiciji) {
                @Override public SharedPreferences getSharedPreferences(String name, int mode) {
                    return super.getSharedPreferences("preferences".equals(name) ? "test-press" : name, mode);
                }
            };
            Ui ui = new Ui(context);
            SharedPreferences prefs = ui.glass.prefs;
            int[] clicks = {0};
            View control = ui.button("查看答案", Ui.INK, Ui.WHITE, () -> clicks[0]++);
            int w=ui.dp(240), h=ui.dp(52);
            control.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY));
            control.layout(0,0,w,h);
            Bitmap b=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);
            Canvas canvas=new Canvas(b);
            try {
                for (boolean reduced : new boolean[]{false,true}) {
                    for (boolean enabled : new boolean[]{true,false}) {
                        prefs.edit().putBoolean("reduced",reduced).putBoolean("touchLight",enabled).apply();
                        b.eraseColor(0);
                        control.draw(canvas);
                        long now=SystemClock.uptimeMillis();
                        MotionEvent down=MotionEvent.obtain(now,now,MotionEvent.ACTION_DOWN,w*.2f,h*.5f,0);
                        MotionEvent cancel=MotionEvent.obtain(now,now+15,MotionEvent.ACTION_CANCEL,w*.2f,h*.5f,0);
                        try {
                            assertTrue(control.dispatchTouchEvent(down));
                            control.draw(canvas);
                            int left=android.graphics.Color.red(b.getPixel(w/5,h/2));
                            int right=android.graphics.Color.red(b.getPixel(4*w/5,h/2));
                            if(enabled && !reduced && android.animation.ValueAnimator.areAnimatorsEnabled()) {
                                assertTrue("Touch highlight should be local",left>right+20);
                                SystemClock.sleep(340);
                                b.eraseColor(0);control.draw(canvas);
                                int held=android.graphics.Color.red(b.getPixel(w/5,h/2));
                                assertTrue("Long press keeps a soft contact, without another flash",held>right+6 && held<left);
                            } else {
                                assertEquals("No light when disabled or motion is reduced",right,left);
                            }
                            assertEquals(0,android.graphics.Color.alpha(b.getPixel(0,0)));
                            control.dispatchTouchEvent(cancel);
                            assertFalse(control.isPressed());
                            assertEquals(0,clicks[0]);
                            b.eraseColor(0);
                            control.draw(canvas);
                            assertEquals(b.getPixel(4*w/5,h/2),b.getPixel(w/5,h/2));
                        } finally {down.recycle();cancel.recycle();}
                    }
                }
                assertTrue(control.performClick());
                assertEquals(1,clicks[0]);
            } finally {prefs.edit().clear().apply();b.recycle();}
        });
    }
}
