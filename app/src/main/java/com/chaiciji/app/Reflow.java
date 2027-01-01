package com.chaiciji.app;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import androidx.core.view.OneShotPreDrawListener;

/** Change the real layout immediately. Only the exposed edge and the rows below it travel. */
final class Reflow extends Drawable implements View.OnAttachStateChangeListener {
    private final View panel;
    private final ViewGroup stack;
    private final int from;
    private final Rect crop=new Rect();
    private final int left,top;
    private int height,to;
    private RenderNode tail;
    private OneShotPreDrawListener pending;
    private ValueAnimator clock;

    static void visible(Ui u,View item,boolean show){
        if((item.getVisibility()==View.VISIBLE)==show)return;
        change(u,item,!show,()->item.setVisibility(show?View.VISIBLE:View.GONE));
    }
    static void change(Ui u,View panel,boolean closing,Runnable edit){
        if(!(panel.getParent() instanceof LinearLayout stack) || stack.getOrientation()!=LinearLayout.VERTICAL
                || !stack.isLaidOut() || !stack.isAttachedToWindow() || u.glass.reduced()){
            if(panel.getParent() instanceof View parent)finish(parent);
            edit.run();return;
        }
        Reflow old=(Reflow)stack.getTag(R.id.motion_layout);
        int start=old!=null && old.panel==panel?old.height:height(panel);
        finish(stack);
        // Do not let an unfinished answer reveal compete with this layout for translationY.
        for(int i=stack.indexOfChild(panel);i<stack.getChildCount();i++)Motion.finishEffect(stack.getChildAt(i));
        Reflow move=new Reflow(stack,panel,start);
        if(closing && start>0 && panel.isHardwareAccelerated() && panel.getWidth()>0 && panel.getHeight()>0){
            move.tail=new RenderNode("Collapsing panel");
            move.tail.setPosition(0,0,panel.getWidth(),panel.getHeight());
            RecordingCanvas canvas=move.tail.beginRecording();
            try{panel.draw(canvas);}finally{move.tail.endRecording();}
        }
        edit.run();
        stack.setTag(R.id.motion_layout,move);
        stack.addOnAttachStateChangeListener(move);
        move.pending=OneShotPreDrawListener.add(stack,()->move.begin(u));
        stack.invalidate();
    }
    private static int height(View v){return v.getVisibility()==View.GONE?0:v.getHeight();}
    private Reflow(ViewGroup stack,View panel,int start){
        this.stack=stack;this.panel=panel;
        from=height=start;
        left=panel.getLeft();top=panel.getTop();
    }
    private void begin(Ui u){
        if(stack.getTag(R.id.motion_layout)!=this)return;
        pending=null;to=height(panel);
        if(from==to || u.glass.reduced()){release();return;}
        if(from>to && tail!=null){
            setBounds(left,top,left+tail.getWidth(),top+from);
            stack.getOverlay().add(this);
        }
        clock=ValueAnimator.ofFloat(0,1);
        clock.setDuration(from<to?MotionSpec.REFLOW_OPEN_MS:MotionSpec.REFLOW_CLOSE_MS);
        clock.setInterpolator(Motion.TRAVEL);
        clock.addUpdateListener(a->frame(a.getAnimatedFraction()));
        clock.addListener(new AnimatorListenerAdapter(){
            @Override public void onAnimationEnd(Animator a){release();}
        });
        frame(0);clock.start();
    }
    private void frame(float f){
        height=from+Math.round((to-from)*f);
        if(from<to){
            crop.set(0,0,panel.getWidth(),height);
            panel.setClipBounds(crop);
        }else if(tail!=null){
            tail.setAlpha(1-f);
            invalidateSelf();
        }
        translate(height-to);
    }
    private void translate(int dy){
        int index=stack.indexOfChild(panel);
        if(index<0)return;
        for(int i=index+1;i<stack.getChildCount();i++)stack.getChildAt(i).setTranslationY(dy);
    }
    @Override public void draw(Canvas c){
        if(tail==null || !c.isHardwareAccelerated() || height<=to)return;
        c.save();c.translate(left,top);
        c.clipRect(0,to,tail.getWidth(),height);
        c.drawRenderNode(tail);
        c.restore();
    }
    static void finish(View stack){
        Reflow old=(Reflow)stack.getTag(R.id.motion_layout);
        if(old!=null){
            if(old.clock!=null)old.clock.cancel();else old.release();
        }
    }
    private void release(){
        if(pending!=null){pending.removeListener();pending=null;}
        if(tail!=null){
            stack.getOverlay().remove(this);
            tail.discardDisplayList();tail=null;
        }
        if(clock!=null){
            if(from<to)panel.setClipBounds(null);
            translate(0);
        }
        if(stack.getTag(R.id.motion_layout)==this)stack.setTag(R.id.motion_layout,null);
        stack.removeOnAttachStateChangeListener(this);
    }
    @Override public void onViewDetachedFromWindow(View v){finish(v);}
    @Override public void onViewAttachedToWindow(View v){}
    @Override public void setAlpha(int alpha){}
    @Override public void setColorFilter(ColorFilter filter){}
    @Override public int getOpacity(){return PixelFormat.TRANSLUCENT;}
}
