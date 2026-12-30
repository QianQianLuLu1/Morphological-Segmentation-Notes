package com.chaiciji.app;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

/** One painted track, with no layout or accessibility events between the two real values. */
@android.annotation.SuppressLint("ViewConstructor")
final class ProgressTrack extends View {
    private final Ui u;
    private final Paint ink=new Paint(Paint.ANTI_ALIAS_FLAG);
    private float displayed,target;
    private boolean presented;
    private long started,limit;

    ProgressTrack(Ui ui,float start,float end,int color,int base){
        super(ui.ctx);
        u=ui;displayed=start;target=end;
        ink.setColor(u.colors.surface(u.colors.action(color)));
        setBackground(ui.shape(base,6));
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }
    @Override protected void onAttachedToWindow(){
        super.onAttachedToWindow();
        if(!presented && displayed!=target)move(target,72);
        presented=true;
    }
    void update(int value,int max){
        float next=MotionSpec.fraction(value,max);
        if(limit>0 || next!=target){
            limit=0;
            move(next,0);
        }
    }
    // Recording length is real time, independent of the system animator multiplier.
    // The once-per-second status update also supplies the discrete reduced-motion value.
    void recording(long start,int seconds,int elapsed){
        Motion.finishEffect(this);
        started=start;limit=seconds*1000L;
        target=MotionSpec.fraction(elapsed,seconds);
        invalidate();
    }
    @Override protected void onDetachedFromWindow(){
        limit=0;
        super.onDetachedFromWindow();
    }
    private void move(float next,int delay){
        target=next;
        float from=displayed;
        Motion.tween(u,this,360,delay,Motion.TRAVEL,t->{
            displayed=from+(next-from)*t;
            invalidate();
        });
    }
    @Override protected void onDraw(Canvas canvas){
        if(limit>0){
            boolean reduced=u.glass.reduced();
            displayed=reduced?target:
                    MotionSpec.unit((android.os.SystemClock.elapsedRealtime()-started)/(float)limit);
            if(displayed<1 && !reduced)postInvalidateOnAnimation();
        }
        if(displayed<=0)return;
        float radius=getHeight()*.5f;
        canvas.drawRoundRect(0,0,Math.max(radius,getWidth()*displayed),getHeight(),radius,radius,ink);
    }
}
