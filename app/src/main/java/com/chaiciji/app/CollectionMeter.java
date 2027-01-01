package com.chaiciji.app;

import android.animation.ValueAnimator;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.util.TypedValue;
import android.view.View;
import java.util.Locale;

/** A single visual value drives the counter and the track. Accessibility always gets the final count. */
@android.annotation.SuppressLint("ViewConstructor")
final class CollectionMeter extends View {
    private final Paint ink=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final char[] digits="000.00%".toCharArray();
    private final float from,to,baseline,track;
    private final Ui u;
    private float fraction;
    private ValueAnimator fill;
    private boolean presented;

    CollectionMeter(Ui ui,float start,float end){
        super(ui.ctx);
        u=ui;from=start;to=end;fraction=to;
        ink.setTypeface(Ui.HEAVY);
        ink.setTextSize(Math.min(u.dp(51),TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_SP,36,getResources().getDisplayMetrics())));
        baseline=(u.dp(56)-ink.ascent()-ink.descent())*.5f;
        track=u.dp(9);
        setContentDescription(String.format(Locale.CHINA,"%.2f%%",end*100));
    }
    @Override protected void onAttachedToWindow(){
        super.onAttachedToWindow();
        if(presented || from==to || u.glass.reduced())return;
        presented=true;
        fraction=from;
        fill=ValueAnimator.ofFloat(from,to);
        fill.setStartDelay(83);
        fill.setInterpolator(Motion.TRAVEL);fill.setDuration(MotionSpec.METER_MS);
        fill.addUpdateListener(a->{fraction=(float)a.getAnimatedValue();invalidate();});
        fill.start();
    }
    void settle(){
        if(fill!=null){fill.cancel();fill=null;}
        presented=true;fraction=to;invalidate();
    }
    @Override protected void onDetachedFromWindow(){settle();super.onDetachedFromWindow();}
    @Override protected void onDraw(Canvas c){
        int value=Math.round(fraction*10000);
        int start=value>=10000?0:value>=1000?1:2;
        for(int i=5;i>=start;i--)if(i!=3){
            digits[i]=(char)('0'+value%10);value/=10;
        }
        ink.setColor(u.colors.foreground(Ui.INK));c.drawText(digits,start,digits.length-start,0,baseline,ink);
        float h=getHeight(),r=track*.5f;
        ink.setColor(u.colors.night?0x38ffffff:0x88ffffff);c.drawRoundRect(0,h-track,getWidth(),h,r,r,ink);
        if(fraction<=0)return;
        ink.setColor(u.colors.foreground(Ui.TEAL));
        c.drawRoundRect(0,h-track,Math.max(r,getWidth()*fraction),h,r,r,ink);
    }
}
