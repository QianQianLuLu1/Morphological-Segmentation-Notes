package com.chaiciji.app;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.PathInterpolator;
import androidx.core.view.OneShotPreDrawListener;

/** A short, reversible bridge between a particular row and its sheet, in host coordinates. */
final class PaperFlight extends Drawable {
    private final ViewGroup host;
    private final Ui u;
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path mask=new Path();
    private final RectF box=new RectF();
    private final RenderNode first=new RenderNode("Card origin"),last=new RenderNode("Card destination");
    private View source,target;
    private OneShotPreDrawListener pending;
    private ValueAnimator animator;
    private boolean opening;
    private float progress;
    private float lift;
    private int paperColor;
    private RectF from,to;

    PaperFlight(Ui u,ViewGroup host){this.u=u;this.host=host;}

    private RectF bounds(View v){
        if(v==null || !v.isAttachedToWindow() || v.getWidth()==0 || v.getHeight()==0)return null;
        Rect visible=new Rect();
        if(!v.getGlobalVisibleRect(visible) || visible.height()<v.getHeight()*.6f
                || visible.width()<v.getWidth()*.6f)return null;
        Matrix m=new Matrix();
        v.transformMatrixToGlobal(m);host.transformMatrixToLocal(m);
        RectF area=new RectF(0,0,v.getWidth(),v.getHeight());
        m.mapRect(area);
        return area;
    }
    // Record each small surface only once. Body text keeps its aspect ratio during the move.
    private void record(View v,RenderNode node){
        node.setPosition(0,0,v.getWidth(),v.getHeight());
        RecordingCanvas c=node.beginRecording();
        try{v.draw(c);}finally{node.endRecording();}
    }
    void connect(View start,View page,View sheet,Object key,boolean focus,boolean animate){
        finish();
        opening=sheet!=null;
        from=bounds(start);
        pending=OneShotPreDrawListener.add(page,()->{
            pending=null;
            View end=opening?sheet:page.findViewWithTag(key);
            to=bounds(end);
            if(to!=null && focus)end.requestFocusFromTouch();
            if(from==null || to==null || !animate || u.glass.reduced() ||
                    !host.isHardwareAccelerated() || !start.isAttachedToWindow())return;
            source=start;target=end;
            lift=Math.min(u.dp(10),Math.abs(from.centerY()-to.centerY())*.05f);
            View face=opening?end:start;
            paperColor=face instanceof WordSheet?Ui.SOFT[((WordSheet)face).w.tier]:Ui.PAPER;
            record(source,first);record(target,last);
            source.setAlpha(0);target.setAlpha(0);
            setBounds(0,0,host.getWidth(),host.getHeight());
            progress=0;
            host.getOverlay().add(this);
            animator=ValueAnimator.ofFloat(0,1);
            animator.setInterpolator(new PathInterpolator(.26f,.06f,.14f,1));
            animator.setDuration(opening?Motion.PAPER:Motion.PAGE);
            animator.addUpdateListener(a->{progress=(float)a.getAnimatedValue();invalidateSelf();});
            animator.addListener(new AnimatorListenerAdapter(){
                @Override public void onAnimationEnd(Animator a){release();}
            });
            animator.start();
        });
    }
    void finish(){
        if(pending!=null){pending.removeListener();pending=null;}
        if(animator!=null)animator.cancel();
    }
    private void release(){
        animator=null;
        host.getOverlay().remove(this);
        if(source!=null)source.setAlpha(1);
        if(target!=null)target.setAlpha(1);
        source=target=null;
        first.discardDisplayList();last.discardDisplayList();
    }
    private static float mix(float a,float b,float t){return a+(b-a)*t;}
    private void surface(Canvas c,RenderNode node,float opacity,boolean sheet){
        if(opacity<=0)return;
        float scale=box.width()/node.getWidth();
        if(!sheet)scale=Math.min(scale,box.height()/node.getHeight());
        node.setAlpha(Math.min(opacity,1));
        c.save();c.translate(box.centerX(),box.centerY());c.scale(scale,scale);
        c.translate(-node.getWidth()*.5f,-node.getHeight()*.5f);c.drawRenderNode(node);c.restore();
    }
    @Override public void draw(Canvas c){
        if(!c.isHardwareAccelerated() || animator==null)return;
        float t=progress,open=opening?t:1-t;
        box.set(mix(from.left,to.left,t),mix(from.top,to.top,t),
                mix(from.right,to.right,t),mix(from.bottom,to.bottom,t));
        box.offset(0,-Math.min(Math.max(0,box.top),4*t*(1-t)*lift));
        float radius=mix(u.dp(15),u.dp(26),open);
        mask.rewind();mask.addRoundRect(box,radius,radius,Path.Direction.CW);
        paint.setColor(Glass.alpha(Ui.INK,Math.round(78*t*(1-t))));
        c.save();c.translate(0,u.dp(5));c.drawPath(mask,paint);c.restore();
        c.save();c.clipPath(mask);
        c.drawColor(paperColor);
        surface(c,first,1-MotionSpec.between(t,.08f,.35f),!opening);
        surface(c,last,MotionSpec.between(t,.30f,.60f),opening);
        c.restore();
    }
    @Override public void setAlpha(int a){}
    @Override public void setColorFilter(ColorFilter f){}
    @Override public int getOpacity(){return PixelFormat.TRANSLUCENT;}
}
