package com.chaiciji.app;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.os.SystemClock;
import android.view.ContextThemeWrapper;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityNodeInfo;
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
        int opened,notches;
        @Override public void notch(){notches++;}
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
                assertEquals("Misplaced and reversed drags cannot advance a notch",0,events.notches);
                assertEquals(0, events.opened);
                swipe(first, 10, 158, 0);
                assertTrue(events.partial);
                assertEquals(.51, first.tearProgress(), .03);
                assertEquals("First movement, 25% and 50%",3,events.notches);
                assertEquals(0, events.opened);
                PackStage rotated = layout(events, count, 600, 310);
                rotated.restoreFront(first.tearProgress());
                assertEquals("Restoring the torn edge is silent",3,events.notches);
                assertEquals(first.tearProgress(), rotated.tearProgress(), .001);
                swipe(rotated, 151, 319, 0);
                swipe(rotated, 10, 319, 0);
                assertEquals("Continuation plus 75%, no extra step at completion",5,events.notches);
                assertEquals(1, events.opened);
            }
        });
    }

    @Test public void openingBeforeTheFirstLayoutStillHidesTheCardInTheBag() throws Exception {
        runOnMain(()->{
            Events events=new Events();
            PackStage stage=new PackStage(context(),0,1,false,events);
            assertTrue(stage.performAccessibilityAction(AccessibilityNodeInfo.ACTION_CLICK,null));
            assertEquals("One accessibility action skips intermediate ticks",0,events.notches);
            assertEquals(1,events.opened);
            stage.layout(0,0,720,1080);
            Bitmap frame=Bitmap.createBitmap(720,1080,Bitmap.Config.ARGB_8888);
            Canvas canvas=new Canvas(frame);
            stage.draw(canvas);
            View shell=new View(context());
            shell.layout(40,60,680,1020);
            CardTurn turn=new CardTurn(true,0);
            turn.sample(0);
            int save=stage.placeBack(canvas,shell,turn);
            Paint marker=new Paint();
            marker.setColor(Color.MAGENTA);
            canvas.drawRect(40,60,680,1020,marker);
            if(save!=0)canvas.restoreToCount(save);
            assertEquals("Back escaped before the lift",0,magentaPixels(frame));
            assertEquals("The wrapper covers the centre",255,Color.alpha(frame.getPixel(360,540)));
            frame.recycle();
        });
    }

    @Test public void theOpenedWrapperStaysOnStageUntilTheFirstCardIsReady() throws Exception {
        PackStage[] stage=new PackStage[1];
        runOnMain(()->{
            Events events=new Events();
            stage[0]=layout(events,1,360,480);
            stage[0].reduceMotion(false);
            swipe(stage[0],10,319,0);
            assertEquals(1,events.opened);
        });
        // Simulate a slow store callback, longer than the entire foil exit.
        SystemClock.sleep(760);
        runOnMain(()->{
            int w=stage[0].getWidth(),h=stage[0].getHeight();
            Bitmap frame=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);
            stage[0].draw(new Canvas(frame));
            int ink=0;
            for(int y=h/4;y<h*3/4;y+=4)for(int x=w/4;x<w*3/4;x+=4){
                int c=frame.getPixel(x,y);
                if(Color.alpha(c)>240 && Color.green(c)<110)ink++;
            }
            frame.recycle();
            assertTrue("The printed bag must still cover the centre",ink>100);
        });
    }

    @Test public void changingToLegendaryLightDoesNotFlashOnTheFirstFrame() throws Exception {
        runOnMain(()->{
            PackStage stage=layout(new Events(),1,360,480);
            stage.reduceMotion(false);
            swipe(stage,10,319,0);
            int w=stage.getWidth(),h=stage.getHeight();
            Bitmap frame=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);
            Canvas canvas=new Canvas(frame);
            stage.draw(canvas);
            int before=frame.getPixel(w/10,h/2);
            frame.eraseColor(0);
            CardTurn turn=new CardTurn(true,3);
            turn.sample(0);
            stage.reveal(3,turn);
            stage.draw(canvas);
            assertEquals("The glow beside the pack should not switch colours at once",
                    before,frame.getPixel(w/10,h/2));
            turn.sample(.25f);
            frame.eraseColor(0);
            stage.draw(canvas);
            int after=frame.getPixel(w/10,h/2);
            assertTrue("The new glow should be golden",Color.red(after)>Color.blue(after));
            frame.recycle();
        });
    }

    @Test public void expandingBackNeverReentersTheBagInWideWindows() throws Exception {
        runOnMain(()->{
            PackStage stage=layout(new Events(),5,850,280);
            stage.reduceMotion(false);
            swipe(stage,10,319,0);
            int w=stage.getWidth(),h=stage.getHeight();
            View shell=new View(context());
            float d=stage.getResources().getDisplayMetrics().density;
            int x=Math.round(16*d),y=Math.round(9*d);
            shell.layout(x,y,w-x,h-y);
            CardTurn turn=new CardTurn(true,3);
            stage.reveal(3,turn);
            Bitmap image=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);
            Canvas canvas=new Canvas(image);
            Paint marker=new Paint();
            marker.setColor(Color.MAGENTA);
            for(int i=25;i<=48;i++){
                turn.sample(i/100f);
                image.eraseColor(0);
                int save=stage.placeBack(canvas,shell,turn);
                // A point on the Y rotation axis at the very bottom of the back.
                float bottom=h*(.5f+turn.y)+shell.getHeight()*turn.scale*.5f;
                canvas.drawRect(w*.5f-12*d,bottom-6*d,w*.5f+12*d,bottom,marker);
                canvas.restoreToCount(save);
                int before=magentaPixels(image);
                stage.foreground(canvas);
                assertTrue("Bottom edge missing at "+i+"%",before>0);
                assertEquals("Bag caught up with the card at "+i+"%",before,magentaPixels(image));
            }
            image.recycle();
        });
    }
    private static int magentaPixels(Bitmap image){
        int w=image.getWidth(),count=0;
        int[] row=new int[w];
        for(int y=0;y<image.getHeight();y++){
            image.getPixels(row,0,w,0,y,w,1);
            for(int c:row)if(c==Color.MAGENTA)count++;
        }
        return count;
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

    @Test public void everyIntermediateCardShowsAChineseHint() throws Exception {
        Store.Catalog library=Store.readLibrary(context());
        java.util.regex.Pattern chinese=java.util.regex.Pattern.compile("[一-龥]");
        int contextClues=0;
        for(Rules.Card word:library.cards){
            String hint=word.intermediateHint();
            assertTrue(word.word,chinese.matcher(hint).find());
            assertNotEquals(word.meaning,hint);
            if(!word.clue.isEmpty()){
                contextClues++;
                String answer=word.meaning.substring(word.partOfSpeech().length()).trim().split("[，；（ 　]",2)[0];
                assertFalse(word.word,hint.contains(answer));
            }
        }
        assertEquals(444,contextClues);
    }

    @Test public void largeTextOnANarrowCardKeepsTheNumberAndContextReadable() throws Exception {
        Store.Catalog library=Store.readLibrary(context());
        runOnMain(()->{
            Context base=context();
            android.content.res.Configuration config=new android.content.res.Configuration(base.getResources().getConfiguration());
            config.fontScale=2f;config.screenWidthDp=320;config.screenHeightDp=640;
            Ui ui=new Ui(new ContextThemeWrapper(base.createConfigurationContext(config),R.style.Theme_Chaiciji));
            WordSheet sheet=new WordSheet(ui,library.byId[3205],1,false,null,true);
            int width=ui.dp(280),height=ui.dp(360);
            sheet.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(height,View.MeasureSpec.EXACTLY));
            sheet.layout(0,0,width,height);
            TextView number=find(sheet,"NO. 3205");
            assertNotNull(number);
            View head=(View)number.getParent();
            assertTrue("Card number exceeds the paper",number.getRight()<=head.getWidth()-head.getPaddingRight());
            assertEquals("Card number must fit",1,number.getLineCount());
            TextView grammar=find(sheet,"n. / vi. / vt.");
            assertNotNull(grammar);
            assertTrue("Do not stack individual letters",grammar.getLineCount()<=2);
            assertNotNull(find(sheet,"鸟用树枝搭建的住所"));
            assertNull(find(sheet,"巢"));
        });
    }

    @Test public void bilingualToolsOnlyAppearAfterAnswerAndTranslationIsOptional() throws Exception {
        Store.Catalog library=Store.readLibrary(context());
        runOnMain(()->{
            Ui ui=new Ui(context());
            for(int mode=0;mode<3;mode++){
                WordSheet sheet=new WordSheet(ui,library.byId[3],mode,false,null);
                String translated="UN 是 United Nations（联合国）的缩写。";
                if(mode!=0){
                    if(mode==2)sheet.showHint();
                    assertNull(find(sheet,"查看译文"));
                    assertNull(find(sheet,"英音朗读"));
                    assertNull(find(sheet,"美音朗读"));
                    assertNull(find(sheet,translated));
                    sheet.showAnswer();
                }
                assertNotNull(find(sheet,"英音朗读"));
                assertNotNull(find(sheet,"美音朗读"));
                assertNull(find(sheet,translated));
                assertTrue(find(sheet,"查看译文").performClick());
                assertNotNull(find(sheet,translated));
                assertTrue(find(sheet,"收起译文").performClick());
                assertNull(find(sheet,translated));
            }
        });
    }

    @Test public void wordPartsAreVisibleOnlyWithTheFullAnswer() throws Exception {
        Store.Catalog library=Store.readLibrary(context());
        runOnMain(()->{
            Ui ui=new Ui(context());
            for(int mode=0;mode<3;mode++){
                WordSheet sheet=new WordSheet(ui,library.byId[2492],mode,false,null);
                if(mode!=0){
                    assertNull(find(sheet,"拆词记忆"));
                    if(mode==2)sheet.showHint();
                    assertNull(find(sheet,"拆词记忆"));
                    assertNull(find(sheet,"否定“有可能”"));
                    sheet.showAnswer();
                }
                assertNotNull(find(sheet,"拆词记忆"));
                assertNotNull(find(sheet,"im-"));
                assertNotNull(find(sheet,"possible"));
            }
            assertNull(find(new WordSheet(ui,library.byId[3205],0,true,null),"拆词记忆"));
        });
    }

    @Test public void shortMeaningsGetAContextClueWithoutGivingAwayTheAnswer() throws Exception {
        Store.Catalog library=Store.readLibrary(context());
        runOnMain(()->{
            Ui ui=new Ui(context());
            for(boolean study:new boolean[]{true,false}){
                WordSheet sheet=new WordSheet(ui,library.byId[169],1,false,null,study);
                assertNotNull(find(sheet,"语境提示"));
                assertNotNull(find(sheet,"n."));
                assertNotNull(find(sheet,"轻金属"));
                assertNull(find(sheet,"铝"));
                assertNotNull(find(sheet,library.byId[169].example));
                sheet.showAnswer();
                assertNotNull(find(sheet,"n. 铝"));
            }
            WordSheet challenge=new WordSheet(ui,library.byId[169],2,false,null);
            challenge.showHint();
            assertNull(find(challenge,"轻金属"));
            assertNull(find(challenge,"铝"));
        });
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
