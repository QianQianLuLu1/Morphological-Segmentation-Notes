package com.chaiciji.app;

import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.os.SystemClock;
import android.view.View;
import static com.chaiciji.app.Ui.*;

/** Foil lives on the rim; the white reading surface and rarity label remain legible. */
final class RewardArt {
    private static final int[] IRIS={0xff53b79e,0xffb5ffea,0xff8cbef1,0xffeacfff,0xff86ece4,0xfffaf8ba,0xff87b6dd};
    private static final int[] GOLD={0xff925919,0xffffcf52,0xfffff4ae,0xffdfa22d,0xffffde71,0xfffff5c6,0xffac6824};
    private final Paint light=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Matrix shift=new Matrix();
    private final RectF bounds=new RectF();
    private final Ui u;
    private final int finish;
    private long start=-1;
    static GradientDrawable rim(Ui u,int tier,int radius){
        GradientDrawable g=new GradientDrawable(GradientDrawable.Orientation.TL_BR,tier==2?GOLD:IRIS);
        g.setCornerRadius(u.dp(radius));g.setStroke(u.dp(1),tier==2?0xffa16e22:0xff397981);
        return g;
    }
    RewardArt(Ui u,int finish){
        this.u=u;this.finish=finish;
        light.setStyle(Paint.Style.STROKE);light.setStrokeWidth(u.dp(5));
        light.setShader(new LinearGradient(0,0,u.dp(128),u.dp(58),
                new int[]{0x00ffffff,0x99ffffff,0xffffffff,0x22ffffff,0x00ffffff},null,Shader.TileMode.CLAMP));
    }
    void draw(Canvas canvas,View view){
        if(u.glass.reduced()){start=0;return;}
        if(start==0 || !view.isShown() || !view.hasWindowFocus())return;
        long t=SystemClock.uptimeMillis();
        if(start<0)start=t;
        float f=(t-start)/(finish==2?2250f:1750f);
        if(f>=1)return;
        float glide=.55f*f+.45f*MotionSpec.between(f,0,1);
        float left=(view.getWidth()+view.getHeight()*.46f+u.dp(240))*glide-u.dp(200);
        light.setAlpha(Math.round(255*MotionSpec.between(f,0,.16f)*(1-MotionSpec.between(f,.75f,1))));
        shift.setTranslate(left,0);light.getShader().setLocalMatrix(shift);
        float i=u.dp(4);
        bounds.set(i,i,view.getWidth()-i,view.getHeight()-i);
        canvas.drawRoundRect(bounds,u.dp(22),u.dp(22),light);
        view.postInvalidateOnAnimation();
    }
    @android.annotation.SuppressLint("ViewConstructor")
    static final class Medal extends View {
        private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path=new Path();
        private static final int[] RIBBONS={TEAL,0xff35699b,0xff7856ae,0xffa6641c};
        private final int level,series;
        private final boolean earned;
        private final Shader metal;
        private final int dark,bright;
        Medal(Ui u,int series,int level,boolean earned){
            super(u.ctx);
            this.earned=earned;this.level=level;this.series=series;
            dark=earned?new int[]{0xff8c4d2a,0xff526c83,0xff88520d}[level]:0xff98a9a3;
            bright=earned?new int[]{0xfff9b884,0xffbfdbea,0xffffcc4b}[level]:0xffdce6e1;
            metal=new LinearGradient(5,9,55,52,new int[]{bright,earned?0xfffffae6:0xfff7faf8,bright,dark},null,Shader.TileMode.CLAMP);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }
        @Override protected void onDraw(Canvas c){
            float scale=Math.min(getWidth(),getHeight())/68f;
            c.translate(getWidth()/2f,getHeight()/2f);
            c.scale(scale,scale);c.translate(-34,-33);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(earned?RIBBONS[series]:0xffbfcec9);
            path.rewind();path.moveTo(20,33);path.lineTo(48,33);path.lineTo(54,64);path.lineTo(43,59);
            path.lineTo(36,66);path.lineTo(34,48);path.lineTo(32,66);path.lineTo(25,59);path.lineTo(14,64);
            path.close();c.drawPath(path,paint);
            paint.setColor(dark);c.drawCircle(34,28,25,paint);
            paint.setShader(metal);c.drawCircle(34,27,23.5f,paint);paint.setShader(null);
            paint.setStyle(Paint.Style.STROKE);paint.setColor(dark);paint.setStrokeWidth(1.3f);
            c.drawCircle(34,27,19,paint);
            paint.setStyle(Paint.Style.FILL);
            path.rewind();
            for(int j=0;j<10;j++){
                double a=j*Math.PI/5-Math.PI/2;
                float r=j%2==0?13:6.4f;
                float x=34+r*(float)Math.cos(a),y=27+r*(float)Math.sin(a);
                if(j==0)path.moveTo(x,y);else path.lineTo(x,y);
            }
            path.close();c.drawPath(path,paint);
            for(int j=0;j<=level;j++)c.drawCircle(34+(j-level*.5f)*6,42,1.3f,paint);
            if(earned){
                paint.setColor(WHITE);c.drawPath(FoilArt.star(49,13,7,path),paint);
                paint.setColor(bright);c.drawPath(FoilArt.star(6,27,5,path),paint);
            }
        }
    }
}
