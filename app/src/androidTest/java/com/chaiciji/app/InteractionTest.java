package com.chaiciji.app;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.Switch;
import android.widget.ScrollView;
import android.widget.TextView;
import androidx.activity.BackEventCompat;
import androidx.recyclerview.widget.RecyclerView;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.test.core.app.ActivityScenario;
import androidx.test.platform.app.InstrumentationRegistry;
import android.view.accessibility.AccessibilityNodeInfo;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.Test;
import static org.junit.Assert.*;

/** Exercise the same labelled controls that are exposed to keyboard and touch users. */
public final class InteractionTest {
    @org.junit.Rule public final TestHome home=new TestHome(-2);
    static View find(View root, String label) {
        if (root.getVisibility() != View.VISIBLE) return null;
        if (root instanceof TextView && label.contentEquals(((TextView) root).getText())) return root;
        if (root instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) root;
            for (int i=0; i<group.getChildCount(); i++) {
                View hit = find(group.getChildAt(i), label);
                if (hit != null) return hit;
            }
        }
        return null;
    }

    static View control(MainActivity a, String label) {
        View hit = find(a.getWindow().getDecorView(), label);
        assertNotNull(label, hit);
        while (!hit.isClickable() && hit.getParent() instanceof View) hit = (View) hit.getParent();
        assertTrue(label, hit.isClickable());
        return hit;
    }

    static void await(ActivityScenario<MainActivity> scene, String label) {
        long limit = SystemClock.uptimeMillis() + 15000;
        AtomicBoolean found = new AtomicBoolean();
        do {
            scene.onActivity(a -> found.set(find(a.getWindow().getDecorView(), label) != null));
            if (found.get()) return;
            SystemClock.sleep(40);
        } while (SystemClock.uptimeMillis() < limit);
        fail("Missing control " + label);
    }

    /** Expand the study dashboard's lower-priority test and report actions. */
    static void openReports(ActivityScenario<MainActivity> scene) {
        await(scene,"测试与统计");
        scene.onActivity(a->{
            if(find(a.u.currentPage,"单词测试")==null && find(a.u.currentPage,"词书测试")==null)
                control(a,"测试与统计").performClick();
        });
    }

    // A font change and a resize can recreate the activity twice before the
    // first replacement has received its initial database snapshot.
    static void recreateDuringRestore(ActivityScenario<MainActivity> scene) throws InterruptedException {
        CountDownLatch started=new CountDownLatch(1),release=new CountDownLatch(1);
        try{
            scene.onActivity(a->a.app.update(db->{
                started.countDown();
                try{
                    if(!release.await(30,TimeUnit.SECONDS))throw new IllegalStateException("Restore test stalled");
                }catch(InterruptedException e){
                    Thread.currentThread().interrupt();throw new IllegalStateException(e);
                }
            },unused->{},error->fail(error.toString())));
            assertTrue(started.await(5,TimeUnit.SECONDS));
            scene.recreate();
            scene.onActivity(a->assertNull(a.state));
            scene.recreate();
            scene.onActivity(a->assertNull(a.state));
        }finally{release.countDown();}
    }

    static View findDescription(View view,String prefix){
        CharSequence name=view.getContentDescription();
        if(name!=null && name.toString().startsWith(prefix))return view;
        if(view instanceof ViewGroup){
            ViewGroup group=(ViewGroup)view;
            for(int i=0;i<group.getChildCount();i++){
                View hit=findDescription(group.getChildAt(i),prefix);
                if(hit!=null)return hit;
            }
        }
        return null;
    }

    static TextView textStartingWith(View view,String prefix){
        if(view instanceof TextView && ((TextView)view).getText().toString().startsWith(prefix))return (TextView)view;
        if(view instanceof ViewGroup){
            ViewGroup group=(ViewGroup)view;
            for(int i=0;i<group.getChildCount();i++){
                TextView found=textStartingWith(group.getChildAt(i),prefix);
                if(found!=null)return found;
            }
        }
        return null;
    }

    @Test public void filteringKeepsTheIdentityOfRetainedCardsAndTheLastSelectionWins(){
        try(ActivityScenario<MainActivity> scene=ActivityScenario.launch(MainActivity.class)){
            await(scene,"图鉴");
            scene.onActivity(a -> {
                control(a,"图鉴").performClick();
                control(a,"清除筛选").performClick();
            });
            await(scene,"共 5377 张");
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();
            long[] id={-1};
            AtomicReference<String> number=new AtomicReference<>();
            scene.onActivity(a -> {
                View root=a.getWindow().getDecorView();
                TextView first=textStartingWith(root,"#");
                number.set(first.getText().toString());
                View host=first;
                while(!(host instanceof RecyclerView))host=(View)host.getParent();
                RecyclerView grid=(RecyclerView)host;
                id[0]=grid.getChildItemId(grid.getChildAt(0));
                assertNotEquals("Stable identity for the current card",RecyclerView.NO_ID,id[0]);
                String course=textStartingWith(grid.getChildAt(0),"CET-").getText().toString().startsWith("CET-4")?"四级":"六级";
                for(String label:new String[]{"六级","四级","全部",course})control(a,label).performClick();
                assertTrue(control(a,course).isSelected());
                assertNotNull(find(root,course.equals("四级")?"共 4114 张":"共 1263 张"));
            });
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();
            scene.onActivity(a -> {
                View root=a.getWindow().getDecorView();
                View tile=find(root,number.get());
                assertNotNull(tile);
                while(!(tile.getParent() instanceof RecyclerView))tile=(View)tile.getParent();
                assertEquals(id[0],((RecyclerView)tile.getParent()).getChildItemId(tile));
                control(a,"清除筛选").performClick();
            });
        }
    }

    static void assertReadable(TextView label){
        assertNotNull(label);
        String title=label.getText().toString();
        android.text.Layout layout=label.getLayout();
        int last=layout.getLineCount()-1;
        assertTrue(title+" wraps out of view",last>=0 && last<label.getMaxLines());
        assertTrue(title+" clipped vertically",layout.getLineBottom(last)<=
                label.getHeight()-label.getCompoundPaddingTop()-label.getCompoundPaddingBottom()+1);
        assertEquals(title,title.length(),layout.getLineEnd(last));
        for(int i=0;i<=last;i++){
            assertEquals(title,0,layout.getEllipsisCount(i));
            assertTrue(title+" clipped horizontally",layout.getLineWidth(i)<=
                    label.getWidth()-label.getCompoundPaddingLeft()-label.getCompoundPaddingRight()+1);
        }
        if(last==0)assertTrue(title+" exceeds the label",label.getPaint().measureText(title)<=
                label.getWidth()-label.getCompoundPaddingLeft()-label.getCompoundPaddingRight()+1);
    }

    @Test public void studyAndGradingKeepLabelsAndIntervalsReadable(){
        try(ActivityScenario<MainActivity> scene=ActivityScenario.launch(MainActivity.class)){
            await(scene,"学习");
            scene.onActivity(a->{
                // Only the activity snapshot changes. The device's learning data is untouched.
                a.mode=1;
                a.state=new Store.State(new Store.Catalog(java.util.Arrays.asList(a.state.cards),"test"),
                        new int[a.state.copies.length],a.state.books);
                a.state.modes.get(1).put(3205,new Rules.Progress(3205,0,0,0));
                for(int id=1;id<1000;id++)a.state.modes.get(1).put(id,new Rules.Progress(id,0,0,0));
                control(a,"学习").performClick();
                control(a,"学习模式").performClick();
            });
            await(scene,"学习新词");
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();
            scene.onActivity(a->{
                for(String label:new String[]{"到期复习","待学新词","1000 词","学习新词","图鉴",
                        "我的学习列表","从图鉴添加单词","学习并自评后，会在这里安排复习"})
                    assertReadable((TextView)find(a.root,label));
                assertReadable(textStartingWith(a.root,"先看部分释义"));
                assertReadable(textStartingWith(a.root,"已学 "));
                control(a,"学习新词").performClick();
            });
            await(scene,"语境提示");
            scene.onActivity(a->control(a,"查看答案").performClick());
            await(scene,"记住了");
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();
            scene.onActivity(a->{
                for(String title:new String[]{"本轮剩余 1000 词","忘了","15 分钟后","模糊","6 小时后","记住了","3 天后"})
                    assertReadable((TextView)find(a.root,title));
            });
        }
    }

    @Test public void bothLicenseTextsAreReadableAndSelectableInTheOfflineApp(){
        try(ActivityScenario<MainActivity> scene=ActivityScenario.launch(MainActivity.class)){
            await(scene,"我的");
            scene.onActivity(a->control(a,"我的").performClick());
            await(scene,"词库来源与开源许可");
            scene.onActivity(a->control(a,"词库来源与开源许可").performClick());
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();
            scene.onActivity(a->{
                TextView body=textStartingWith(a.root,"拆词记 1.");
                assertNotNull(body);assertTrue(body.isTextSelectable());
                String text=body.getText().toString();
                assertTrue(text.contains("Statement of Purpose"));
                assertTrue(text.contains("4. Limitations and Disclaimers."));
                assertTrue(text.contains("Paternité - 2.0"));
                assertTrue(text.contains("8. Divers"));
                for(String title:new String[]{"来源","CC0 全文","CC BY 法文全文"})
                    assertReadable((TextView)control(a,title));
                ScrollView scroll=scrollAround(body);
                control(a,"CC0 全文").performClick();
                int english=scroll.getScrollY();assertTrue(english>0);
                control(a,"CC BY 法文全文").performClick();
                assertTrue(scroll.getScrollY()>english);
                control(a,"来源").performClick();
                assertEquals(0,scroll.getScrollY());
                scroll.scrollTo(0,body.getHeight());
                assertTrue(scroll.getScrollY()>0);
                assertFalse(scroll.canScrollVertically(1));
            });
        }
    }

    private static RecyclerView albumGrid(MainActivity a){
        View tile=textStartingWith(a.root,"#");
        while(!(tile instanceof RecyclerView))tile=(View)tile.getParent();
        return (RecyclerView)tile;
    }

    @Test public void emptyResultsAndAnExcludedAnchorKeepTheNearestReadingPosition(){
        try(ActivityScenario<MainActivity> scene=ActivityScenario.launch(MainActivity.class)){
            await(scene,"图鉴");
            scene.onActivity(a->{
                // An empty collection makes the "owned" filter empty even on a reused device.
                a.state=new Store.State(new Store.Catalog(java.util.Arrays.asList(a.state.cards),"test"),
                        new int[a.state.copies.length],a.state.books);
                control(a,"图鉴").performClick();control(a,"清除筛选").performClick();
            });
            await(scene,"共 5377 张");
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();
            scene.onActivity(a->((GridLayoutManager)albumGrid(a).getLayoutManager())
                    .scrollToPositionWithOffset(3210,-25));
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();
            int[] original=new int[1],nearest=new int[1];
            scene.onActivity(a->{
                RecyclerView grid=albumGrid(a);
                int pos=((GridLayoutManager)grid.getLayoutManager()).findFirstVisibleItemPosition();
                assertTrue(pos>3200);
                original[0]=(int)grid.getAdapter().getItemId(pos);
                assertEquals("Before filtering",-25,grid.findViewHolderForItemId(original[0]).itemView.getTop()-grid.getPaddingTop());
                int level=a.state.card(original[0]).level;
                for(int distance=1;distance<pos;distance++){
                    int forward=(int)grid.getAdapter().getItemId(pos+distance);
                    int backward=(int)grid.getAdapter().getItemId(pos-distance);
                    if(a.state.card(forward).level!=level){nearest[0]=forward;break;}
                    if(a.state.card(backward).level!=level){nearest[0]=backward;break;}
                }
                assertNotEquals(0,nearest[0]);
                control(a,"全部状态").performClick();
                View hit=find(a.u.modal.getWindow().getDecorView(),"已获得");
                while(!hit.isClickable())hit=(View)hit.getParent();
                hit.performClick();
            });
            await(scene,"没有符合条件的卡牌");
            scene.onActivity(a->control(a,"清除筛选").performClick());
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();
            scene.onActivity(a->{
                RecyclerView grid=albumGrid(a);
                assertNotNull(grid.findViewHolderForItemId(original[0]));
                assertEquals("After clearing empty result",-25,grid.findViewHolderForItemId(original[0]).itemView.getTop()-grid.getPaddingTop());
                control(a,a.state.card(original[0]).level==4?"六级":"四级").performClick();
            });
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();
            scene.onActivity(a->{
                RecyclerView grid=albumGrid(a);
                assertNull(grid.findViewHolderForItemId(original[0]));
                RecyclerView.ViewHolder match=grid.findViewHolderForItemId(nearest[0]);
                assertNotNull(match);
                assertEquals(-25,match.itemView.getTop()-grid.getPaddingTop());
                control(a,"清除筛选").performClick();
            });
        }
    }

    @Test public void filteringDeepInTheAlbumPreservesCardAndOffsetAcrossRecreation(){
        try(ActivityScenario<MainActivity> scene=ActivityScenario.launch(MainActivity.class)){
            await(scene,"图鉴");
            scene.onActivity(a->{
                control(a,"图鉴").performClick();
                control(a,"清除筛选").performClick();
            });
            await(scene,"共 5377 张");
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();
            scene.onActivity(a->((GridLayoutManager)albumGrid(a).getLayoutManager())
                    .scrollToPositionWithOffset(2610,-37));
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();
            int[] anchor=new int[1];
            scene.onActivity(a->{
                RecyclerView grid=albumGrid(a);
                GridLayoutManager layout=(GridLayoutManager)grid.getLayoutManager();
                anchor[0]=(int)grid.getAdapter().getItemId(layout.findFirstVisibleItemPosition());
                assertTrue(layout.findFirstVisibleItemPosition()>=2605);
                control(a,a.state.card(anchor[0]).level==4?"四级":"六级").performClick();
            });
            for(int step=0;step<2;step++){
                if(step!=0){scene.recreate();await(scene,"收藏图鉴");}
                InstrumentationRegistry.getInstrumentation().waitForIdleSync();
                scene.onActivity(a->{
                    RecyclerView grid=albumGrid(a);
                    RecyclerView.ViewHolder item=grid.findViewHolderForItemId(anchor[0]);
                    assertNotNull("A surviving card must remain in view",item);
                    assertEquals(-37,item.itemView.getTop()-grid.getPaddingTop());
                });
            }
            scene.onActivity(a->control(a,"清除筛选").performClick());
        }
    }

    // Opt in only on a dedicated debug installation. This drives real draws and reviews.
    static void requireTestProfile(){
        org.junit.Assume.assumeTrue("Pass -e motionProfile true on a disposable test device",
                Boolean.parseBoolean(InstrumentationRegistry.getArguments().getString("motionProfile")));
    }
    static void collect(ActivityScenario<MainActivity> scene){
        await(scene,"单抽");
        scene.onActivity(a -> control(a,"单抽").performClick());
        await(scene,"沿虚线向右撕开");
        InstrumentationRegistry.getInstrumentation().waitForIdleSync();
        scene.onActivity(a -> assertTrue(findDescription(a.getWindow().getDecorView(),"按住卡包顶部")
                .performAccessibilityAction(AccessibilityNodeInfo.ACTION_CLICK,null)));
        takeSingle(scene);
    }
    private static void takeSingle(ActivityScenario<MainActivity> scene){
        await(scene,"收下卡片");
        long until=SystemClock.uptimeMillis()+6000;
        do {
            scene.onActivity(a -> {
                if(find(a.getWindow().getDecorView(),"收下卡片")!=null)
                    control(a,"收下卡片").performClick();
            });
            AtomicBoolean home=new AtomicBoolean();
            scene.onActivity(a -> home.set(find(a.getWindow().getDecorView(),"单抽")!=null &&
                    find(a.getWindow().getDecorView(),"五连抽")!=null));
            if(home.get())return;
            SystemClock.sleep(45);
        }while(SystemClock.uptimeMillis()<until);
        fail("Failed to collect a single card");
    }

    @Test public void theFirstBackEmergesGraduallyWithinTheWidthOfTheWrapper(){
        requireTestProfile();
        try(ActivityScenario<MainActivity> scene=ActivityScenario.launch(MainActivity.class)){
            await(scene,"单抽");
            scene.onActivity(a -> control(a,"单抽").performClick());
            await(scene,"沿虚线向右撕开");
            SystemClock.sleep(500); // Let the entrance finish before opening without a finger.
            int[] samples=new int[4]; // narrow strip, substantial area, side leak, early exposure
            AtomicBoolean lightFirstFrame=new AtomicBoolean();
            AtomicBoolean hiddenBack=new AtomicBoolean();
            AtomicBoolean clearExit=new AtomicBoolean();
            AtomicBoolean crossesHeader=new AtomicBoolean();
            scene.onActivity(a -> {
                View root=a.getWindow().getDecorView();
                View stage=findDescription(root,"按住卡包顶部");
                float width=Math.min(stage.getWidth()*.685f,stage.getHeight()*.815f*300/408);
                width=Math.min(width,390*a.u.density);
                int maxWidth=(int)Math.ceil(width/5);
                clearExit.set(a.u.wide()); // Landscape uses the whole column for the card.
                Bitmap frame=Bitmap.createBitmap(root.getWidth()/5,root.getHeight()/5,Bitmap.Config.ARGB_8888);
                int[] row=new int[frame.getWidth()];
                Canvas canvas=new Canvas(frame);
                canvas.scale(.2f,.2f);
                root.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener(){
                    @Override public boolean onPreDraw(){
                        if(!a.animating || !(stage.getParent() instanceof ViewGroup))return true;
                        ViewGroup group=(ViewGroup)stage.getParent();
                        View card=group.getChildAt(1);
                        if(card==null)return true;
                        if(card.getVisibility()!=View.VISIBLE){
                            // Leave the first layout of the newly attached wrapper free of text layout.
                            View face=((ViewGroup)card).getChildAt(1);
                            if(face==null || !face.isLaidOut())lightFirstFrame.set(true);
                            return true;
                        }
                        boolean turning=card.getRotationY()!=0;
                        if(turning && (clearExit.get() || Math.abs(card.getRotationY())>45)){
                            card.setForeground(null);
                            root.getViewTreeObserver().removeOnPreDrawListener(this);
                            frame.recycle();
                            return true;
                        }
                        // Mark just the real back layer, leaving both its clip and the foil intact.
                        if(turning)card.setForeground(null);
                        else if(card.getForeground()==null)card.setForeground(new ColorDrawable(Color.MAGENTA));
                        frame.eraseColor(0);
                        ((View)group.getParent()).draw(canvas);
                        int pixels=0;
                        // On very tall screens the foil doesn't reach the empty footer until
                        // the back has started turning and the wrapper has begun fading.
                        int footer=group.getBottom()/5+3;
                        for(int y=turning?footer:0;y<frame.getHeight();y++){
                            frame.getPixels(row,0,row.length,0,y,row.length,1);
                            int left=row.length,right=-1,foil=0;
                            for(int x=0;x<row.length;x++){
                                if(row[x]==Color.MAGENTA){
                                    pixels++;left=Math.min(x,left);right=x;
                                }
                                if(Color.alpha(row[x])>(turning?96:240))foil++;
                            }
                            if(y>=footer && foil>maxWidth/2)clearExit.set(true);
                            if(y<group.getTop()/5-2 && Color.alpha(row[row.length/2])>12)crossesHeader.set(true);
                            if(right-left>maxWidth)samples[2]++;
                        }
                        if(turning)return true;
                        float ratio=card.getHeight()/(float)card.getWidth();
                        float area=maxWidth*maxWidth*Math.min(ratio,1/ratio);
                        if(stage.getContentDescription()!=null){
                            hiddenBack.set(true);
                            samples[3]+=pixels;
                        }
                        if(pixels>0 && pixels<area*.20f)samples[0]++;
                        if(samples[0]>0 && pixels>area*.35f)samples[1]++;
                        return true;
                    }
                });
                assertTrue(stage.performAccessibilityAction(AccessibilityNodeInfo.ACTION_CLICK,null));
            });
            takeSingle(scene);
            assertTrue("Lay out the wrapper before measuring the hidden face",lightFirstFrame.get());
            assertTrue("Draw the back under the mask before the lift",hiddenBack.get());
            assertEquals("The back stays inside the torn bag during the lead-in",0,samples[3]);
            assertEquals("No card edges outside the bag before the turn",0,samples[2]);
            assertTrue("First a strip, then the back",samples[0]>0 && samples[1]>0);
            assertTrue("The falling foil clears the scene without a hard cut",clearExit.get());
            assertFalse("The detached strip must stay below the header",crossesHeader.get());
        }
    }

    @Test public void recreatingKeepsTheTearOrSettlesTheAlreadyDrawnCard() throws Exception {
        requireTestProfile();
        try(ActivityScenario<MainActivity> scene=ActivityScenario.launch(MainActivity.class)){
            await(scene,"单抽");
            scene.onActivity(a -> control(a,"单抽").performClick());
            await(scene,"沿虚线向右撕开");
            AtomicReference<Store.State> before=new AtomicReference<>(),opened=new AtomicReference<>();
            scene.onActivity(a -> {
                PackStage stage=(PackStage)findDescription(a.getWindow().getDecorView(),"按住卡包顶部");
                before.set(a.state);
                for(int i=0;i<2;i++)stage.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_DPAD_RIGHT));
                assertEquals(.5f,stage.tearProgress(),.001f);
            });
            scene.recreate();
            await(scene,"沿虚线向右撕开");
            CountDownLatch lifting=new CountDownLatch(1);
            scene.onActivity(a -> {
                View root=a.getWindow().getDecorView();
                PackStage stage=(PackStage)findDescription(root,"按住卡包顶部");
                assertEquals(.5f,stage.tearProgress(),.001f);
                assertEquals(before.get().draws,a.state.draws);
                root.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener(){
                    @Override public boolean onPreDraw(){
                        if(a.animating && stage.getContentDescription()==null){
                            root.getViewTreeObserver().removeOnPreDrawListener(this);
                            opened.set(a.state);
                            lifting.countDown();
                        }
                        return true;
                    }
                });
                assertTrue(stage.performAccessibilityAction(AccessibilityNodeInfo.ACTION_CLICK,null));
            });
            assertTrue("First reveal did not start",lifting.await(6,TimeUnit.SECONDS));
            scene.recreate();
            await(scene,"收下卡片");
            scene.onActivity(a -> {
                assertFalse("Do not replay the reveal",a.animating);
                assertEquals(before.get().draws+1,a.state.draws);
                assertEquals(before.get().packCount+1,a.state.packCount);
                assertEquals(opened.get().active.id,a.state.active.id);
                assertEquals(1,a.state.active.shown);
                int id=opened.get().active.ids[0];
                assertEquals(id,a.state.active.ids[0]);
                assertNotNull(find(a.getWindow().getDecorView(),"NO. "+a.state.card(id).number()));
            });
            takeSingle(scene);
        }
    }

    @Test public void gradingChangesOneCardAndKeepsTheSessionHeaderAndFocus(){
        requireTestProfile();
        try(ActivityScenario<MainActivity> scene=ActivityScenario.launch(MainActivity.class)){
            await(scene,"学习");
            scene.onActivity(a -> {
                control(a,"学习").performClick();
                control(a,"学习模式").performClick();
                control(a,"入门").performClick();
                control(a,"抽卡").performClick();
            });
            collect(scene);collect(scene);
            scene.onActivity(a -> {
                control(a,"学习").performClick();
                control(a,"学习新词").performClick();
            });
            await(scene,"记住了");
            AtomicReference<View> header=new AtomicReference<>();
            AtomicReference<String> after=new AtomicReference<>();
            scene.onActivity(a -> {
                View root=a.getWindow().getDecorView();
                header.set(find(root,"学习新词"));
                View back=findDescription(root,"返回");
                assertTrue(back.requestFocusFromTouch());
                CharSequence count=textStartingWith(root,"本轮剩余 ").getText();
                after.set("本轮剩余 "+(Integer.parseInt(count.toString().split(" ")[1])-1)+" 词");
                View action=control(a,"记住了");
                View accent=findDescription(root,"播放英音");
                assertNotNull(accent);
                action.performClick();action.performClick();
                assertTrue(a.busy);
                int stopped=a.u.speech.session();
                accent.performClick();
                assertEquals("The graded card must stay silent while its score is saved",
                        stopped,a.u.speech.session());
            });
            await(scene,after.get());
            scene.onActivity(a -> {
                View root=a.getWindow().getDecorView();
                assertSame("The heading stays on screen between words",header.get(),find(root,"学习新词"));
                assertTrue(findDescription(root,"返回").isFocused());
            });
        }
    }

    @Test public void leavingDetailsRestoresFocusToTheCardThatWasOpened(){
        checkAlbumFocus(false);
    }

    @Test public void recreatedDetailsReturnToTheFocusedAlbumCard(){
        checkAlbumFocus(true);
    }

    private static void checkListReturn(ActivityScenario<MainActivity> scene,String key,String title){
        await(scene,title);
        // The profile entry and the async history page have the same title.
        AtomicBoolean ready=new AtomicBoolean();
        long limit=SystemClock.uptimeMillis()+6000;
        do{
            scene.onActivity(a->ready.set(!a.busy && a.root.findViewWithTag(key)!=null));
            if(ready.get())break;
            SystemClock.sleep(30);
        }while(SystemClock.uptimeMillis()<limit);
        scene.onActivity(a->{
            View row=a.root.findViewWithTag(key);
            assertNotNull(key,row);
            assertTrue(row.requestFocusFromTouch());
            row.performClick();
        });
        await(scene,"单词详情");
        scene.recreate();
        await(scene,"单词详情");
        scene.onActivity(a->a.getOnBackPressedDispatcher().onBackPressed());
        await(scene,title);
        InstrumentationRegistry.getInstrumentation().waitForIdleSync();
        scene.onActivity(a->{
            View row=a.root.findViewWithTag(key);
            assertNotNull(key,row);
            assertTrue("Focus on "+key,row.isFocused());
        });
    }

    @Test public void recreatedDetailsReturnToSummaryHistoryAndStudyWithoutMotion(){
        requireTestProfile();
        try(ActivityScenario<MainActivity> scene=ActivityScenario.launch(MainActivity.class)){
            await(scene,"五连抽");
            boolean[] prior={false};
            scene.onActivity(a->{
                prior[0]=a.prefs.getBoolean("reduced",false);
                a.prefs.edit().putBoolean("reduced",true).apply();a.motionPreferenceChanged();
            });
            try{
                scene.onActivity(a->control(a,"五连抽").performClick());
                await(scene,"沿虚线向右撕开");
                scene.onActivity(a->assertTrue(findDescription(a.root,"按住卡包顶部")
                        .performAccessibilityAction(AccessibilityNodeInfo.ACTION_CLICK,null)));
                long[] packId={0};int[] cardId={0};
                for(int slot=1;slot<=5;slot++){
                    int current=slot;
                    String label=slot==5?"本包一览":"下一张";
                    await(scene,label);
                    scene.onActivity(a->{
                        assertEquals(current,a.state.active.shown);
                        packId[0]=a.state.active.id;cardId[0]=a.state.active.ids[0];
                        control(a,label).performClick();
                    });
                    await(scene,slot==5?"返回抽卡":"五连抽   "+(slot+1)+" / 5");
                }
                checkListReturn(scene,"row/"+cardId[0],"本包一览");
                scene.onActivity(a->control(a,"返回抽卡").performClick());
                scene.onActivity(a->control(a,"我的").performClick());
                scene.onActivity(a->control(a,"抽卡记录").performClick());
                checkListReturn(scene,"history/"+packId[0]+"/"+cardId[0],"抽卡记录");
                scene.onActivity(a->a.back());
                scene.onActivity(a->control(a,"我的学习列表").performClick());
                await(scene,"我的学习列表");
                InstrumentationRegistry.getInstrumentation().waitForIdleSync();
                String[] enrolledKey={null};
                scene.onActivity(a->{
                    int first=a.state.modes.get(a.mode).keySet().iterator().next();
                    enrolledKey[0]="row/"+first;
                });
                checkListReturn(scene,enrolledKey[0],"我的学习列表");
            }finally{
                scene.onActivity(a->{a.prefs.edit().putBoolean("reduced",prior[0]).apply();a.motionPreferenceChanged();});
            }
        }
    }

    private void checkAlbumFocus(boolean recreate){
        requireTestProfile();
        try(ActivityScenario<MainActivity> scene=ActivityScenario.launch(MainActivity.class)){
            collect(scene);
            scene.onActivity(a -> {
                control(a,"图鉴").performClick();control(a,"清除筛选").performClick();
            });
            await(scene,"共 5377 张");
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();
            AtomicReference<String> source=new AtomicReference<>();
            scene.onActivity(a -> {
                TextView number=textStartingWith(a.getWindow().getDecorView(),"#");
                source.set(number.getText().toString());
                View item=control(a,source.get());
                assertTrue(item.requestFocusFromTouch());
                item.performClick();
            });
            await(scene,"单词详情");
            SystemClock.sleep(430);
            if(recreate){
                scene.recreate();
                await(scene,"单词详情");
            }
            scene.onActivity(a -> a.getOnBackPressedDispatcher().onBackPressed());
            await(scene,source.get());
            SystemClock.sleep(420);
            scene.onActivity(a -> {
                View item=control(a,source.get());
                assertTrue("Focus should land on the original card",item.isFocused());
                assertEquals(1,item.getAlpha(),.001f);
            });
        }
    }

    private static ScrollView scrollAround(View child) {
        View view = child;
        while (!(view instanceof ScrollView) && view.getParent() instanceof View)
            view = (View) view.getParent();
        assertTrue(view instanceof ScrollView);
        return (ScrollView) view;
    }

    @Test public void returningFromCreditsKeepsTheSameSettingsInReach() {
        try (ActivityScenario<MainActivity> scene = ActivityScenario.launch(MainActivity.class)) {
            await(scene, "我的");
            scene.onActivity(a -> control(a, "我的").performClick());
            String link = "词库来源与开源许可";
            await(scene, link);
            androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().waitForIdleSync();
            int[] offset = {0};
            scene.onActivity(a -> {
                View item = control(a, link);
                ScrollView page = scrollAround(item);
                page.scrollTo(0, page.getChildAt(0).getHeight());
                offset[0] = page.getScrollY();
                item.performClick();
                assertNull(find(a.getWindow().getDecorView(), "减少动态效果"));
            });
            scene.onActivity(a -> a.getOnBackPressedDispatcher().onBackPressed());
            await(scene, "减少动态效果");
            androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().waitForIdleSync();
            scene.onActivity(a -> assertEquals(offset[0], scrollAround(control(a, link)).getScrollY()));
        }
    }

    @Test public void studyActionClearsTheFloatingNavigation(){
        try(ActivityScenario<MainActivity> scene=ActivityScenario.launch(MainActivity.class)){
            await(scene,"学习");
            scene.onActivity(a->control(a,"学习").performClick());
            await(scene,"复习巩固");
            scene.onActivity(a->control(a,"复习巩固").performClick());
            await(scene,"薄弱词");
            SystemClock.sleep(380);
            scene.onActivity(a->{
                android.content.res.Configuration display=a.getResources().getConfiguration();
                if(display.screenHeightDp<540 || display.screenWidthDp>=display.screenHeightDp)return;
                View action=control(a,"薄弱词"),navigation=control(a,"图鉴");
                int[] button=new int[2],bar=new int[2];
                action.getLocationOnScreen(button);navigation.getLocationOnScreen(bar);
                assertTrue("The shortcuts below today's primary action should clear the floating tabs",
                        button[1]+action.getHeight()<=bar[1]);
            });
        }
    }

    @Test public void backFollowsEitherEdgeAndCancelReturnsToTheSamePage() {
        try (ActivityScenario<MainActivity> scene = ActivityScenario.launch(MainActivity.class)) {
            await(scene, "我的");
            scene.onActivity(a -> control(a, "我的").performClick());
            String title = "词库来源与开源许可";
            await(scene, title);
            scene.onActivity(a -> control(a, title).performClick());
            int[] atRest = new int[2];
            SystemClock.sleep(410);
            scene.onActivity(a -> find(a.getWindow().getDecorView(),title).getLocationInWindow(atRest));
            for(int edge : new int[]{BackEventCompat.EDGE_LEFT, BackEventCompat.EDGE_RIGHT}){
                scene.onActivity(a -> {
                    View link = find(a.getWindow().getDecorView(),title);
                    int sign = edge == BackEventCompat.EDGE_LEFT ? 1 : -1;
                    float start = sign>0 ? 0 : a.getWindow().getDecorView().getWidth();
                    a.getOnBackPressedDispatcher().dispatchOnBackStarted(new BackEventCompat(start,180,0,edge));
                    a.getOnBackPressedDispatcher().dispatchOnBackProgressed(new BackEventCompat(start+sign*200,180,.8f,edge));
                    int[] position = new int[2];
                    link.getLocationInWindow(position);
                    if(a.reduced()) assertArrayEquals(atRest,position);
                    else assertTrue("Page should move away from the active edge",(position[0]-atRest[0])*sign>5);
                    a.getOnBackPressedDispatcher().dispatchOnBackCancelled();
                });
                SystemClock.sleep(320);
                scene.onActivity(a -> {
                    int[] position = new int[2];
                    find(a.getWindow().getDecorView(),title).getLocationInWindow(position);
                    assertArrayEquals(atRest,position);
                });
            }
            scene.onActivity(a -> {
                a.getOnBackPressedDispatcher().dispatchOnBackStarted(new BackEventCompat(0,180,0,0));
                a.getOnBackPressedDispatcher().dispatchOnBackProgressed(new BackEventCompat(200,180,.6f,0));
                a.getOnBackPressedDispatcher().onBackPressed();
            });
            await(scene,"点触光感");
        }
    }

    @Test public void navigationRemainsUsableDuringRapidSwitchesAndSelectionFollowsContent() {
        try (ActivityScenario<MainActivity> scene = ActivityScenario.launch(MainActivity.class)) {
            await(scene, "图鉴");
            scene.onActivity(a -> {
                View album = control(a, "图鉴");
                View study = control(a, "学习");
                for(int i=0;i<3;i++) {
                    album.performClick();
                    assertTrue(album.isAttachedToWindow());
                    assertTrue(album.isSelected());
                    assertNotNull(find(a.getWindow().getDecorView(), "收藏图鉴"));
                    study.performClick();
                    assertTrue(study.isSelected());
                    assertFalse(album.isSelected());
                    assertNotNull(find(a.getWindow().getDecorView(), "今日任务"));
                }
            });
        }
    }

    @Test public void previousPageBridgesTheFirstFrameWithoutRemainingInteractive() {
        try (ActivityScenario<MainActivity> scene = ActivityScenario.launch(MainActivity.class)) {
            await(scene,"五连抽");
            AtomicReference<View> old=new AtomicReference<>();
            scene.onActivity(a -> {
                View button=control(a,"五连抽");
                old.set(button);
                assertTrue(button.isLaidOut());
                control(a,"学习").performClick();
                View root=a.getWindow().getDecorView();
                assertNull("Exited controls must leave the interactive tree", find(root,"五连抽"));
                assertNotNull(find(root,"今日任务"));
                assertEquals("Keep the old page visible until the new one can draw",
                        !a.reduced(), button.isAttachedToWindow());
            });
            long limit=SystemClock.uptimeMillis()+4000;
            AtomicBoolean attached=new AtomicBoolean(true);
            do {
                scene.onActivity(a -> attached.set(old.get().isAttachedToWindow()));
                if(!attached.get())break;
                SystemClock.sleep(32);
            } while (SystemClock.uptimeMillis()<limit);
            assertFalse("Exit overlay must be released",attached.get());
        }
    }

    @Test public void recreatingSettingsRetainsTheSelectedMaterialAndLight() {
        try (ActivityScenario<MainActivity> scene = ActivityScenario.launch(MainActivity.class)) {
            await(scene, "我的");
            String[] original = {"自然"};
            boolean[] light = {true};
            scene.onActivity(a -> {
                control(a, "我的").performClick();
                for (String name : new String[]{"真实", "自然", "柔和"}) {
                    if (control(a, name).isSelected()) original[0] = name;
                }
                Switch touch = (Switch) control(a, "点触光感");
                light[0] = touch.isChecked();
                touch.performClick();
                for (String name : new String[]{"自然", "真实", "柔和"}) {
                    control(a, name).performClick();
                    assertTrue(control(a, name).isSelected());
                }
            });
            scene.recreate();
            await(scene, "柔和");
            scene.onActivity(a -> {
                assertTrue(control(a, "柔和").isSelected());
                assertFalse(control(a, "真实").isSelected());
                Switch touch = (Switch) control(a, "点触光感");
                assertNotEquals(light[0], touch.isChecked());
                control(a, original[0]).performClick();
                touch.performClick();
            });
        }
    }

    @Test public void changingPoolModeOrAlbumFilterKeepsTheFocusedControl() {
        try (ActivityScenario<MainActivity> scene = ActivityScenario.launch(MainActivity.class)) {
            await(scene,"图鉴");
            scene.onActivity(a -> {
                String[] tabs={"抽卡","学习","图鉴"};
                String[][] labels={{"全部","四级","六级"},{"入门","进阶","挑战"},{"全部","四级","六级"}};
                for(int i=0;i<tabs.length;i++){
                    control(a,tabs[i]).performClick();
                    if(i==1)control(a,"学习模式").performClick();
                    String initial=labels[i][0];
                    for(String name:labels[i]) if(control(a,name).isSelected())initial=name;
                    View primary=i==1?control(a,"学习新词"):null;
                    View change=control(a,initial.equals(labels[i][1])?labels[i][2]:labels[i][1]);
                    assertTrue(change.requestFocusFromTouch());
                    change.performClick();
                    assertTrue(tabs[i],change.isFocused() && change.isAttachedToWindow() && change.isSelected());
                    if(primary!=null)assertSame("Mode change leaves actions in place",primary,control(a,"学习新词"));
                    control(a,initial).performClick();
                }
            });
        }
    }
}
