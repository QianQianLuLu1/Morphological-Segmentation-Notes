package com.chaiciji.app;

import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.view.View;
import static com.chaiciji.app.Ui.*;

/** Book themes decorate the paper and headband independently of the earned foil. */
final class ThemeArt {
    private static final int[][] COLORS={
        {0xff528774,0xffb4eacc},{0xff00617a,0xff45cfcc},{0xffa93a52,0xffffbc78},{0xff453580,0xff9fa1fd},
        {0xff205e45,0xff9dcc75},{0xff477aa6,0xffb4e9ff},{0xffa05a20,0xffffda6e}
    };
    private ThemeArt(){}
    static GradientDrawable rim(Ui u,int theme,int radius){
        GradientDrawable rim=new GradientDrawable(GradientDrawable.Orientation.TL_BR,COLORS[theme]);
        rim.setCornerRadius(u.dp(radius));rim.setStroke(u.dp(1),COLORS[theme][0]);return rim;
    }
    static Drawable panel(Ui u,int theme,boolean sample){
        int[] palette=COLORS[theme];
        int light=sample?palette[1]:androidx.core.graphics.ColorUtils.blendARGB(u.colors.surface(WHITE),palette[1],u.colors.night?.14f:.26f);
        int dark=sample?palette[0]:androidx.core.graphics.ColorUtils.blendARGB(u.colors.surface(WHITE),palette[0],u.colors.night?.18f:.12f);
        return new Pattern(u,theme,dark,light,sample);
    }
    static View sample(Ui u,int theme){
        View card=new View(u.ctx);
        card.setBackground(panel(u,theme,true));
        card.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return card;
    }
    private static final class Pattern extends Drawable {
        final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        final Path path=new Path(),clip=new Path();
        final RectF area=new RectF();
        final int theme,base,accent,ink;
        final float radius;
        final boolean sample;
        Shader gradient;
        Pattern(Ui u,int theme,int base,int accent,boolean sample){
            this.theme=theme;this.base=base;this.accent=accent;this.sample=sample;
            this.radius=u.dp(sample?13:19);
            ink=sample?0xafffffff:u.colors.night?0x33ffffff:Glass.alpha(COLORS[theme][0],49);
        }
        @Override protected void onBoundsChange(Rect r){
            area.set(r);gradient=new LinearGradient(0,0,r.width(),r.height(),base,accent,Shader.TileMode.CLAMP);
            clip.rewind();
            float b=sample?radius:0;
            clip.addRoundRect(area,new float[]{radius,radius,radius,radius,b,b,b,b},Path.Direction.CW);
        }
        @Override public void draw(Canvas c){
            if(area.isEmpty())return;
            int checkpoint=c.save();c.clipPath(clip);
            p.setShader(gradient);p.setStyle(Paint.Style.FILL);c.drawRect(area,p);
            p.setShader(null);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(1.6f);p.setColor(ink);
            p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeJoin(Paint.Join.ROUND);
            c.translate(area.right-area.height()*1.9f,area.top);float scale=area.height()/64f;
            c.scale(scale,scale);
            switch(theme){
                case 1:
                    for(int j=0;j<5;j++){
                        path.rewind();float y=25+j*10;
                        path.moveTo(-13,y);path.cubicTo(15,y+19,43,y-30,67,y-11);
                        path.cubicTo(89,y+9,108,y-21,131,y-8);c.drawPath(path,p);
                    }
                    break;
                case 2:
                    c.drawCircle(74,27,17,p);
                    for(int j=0;j<4;j++){
                        path.rewind();path.moveTo(-15,37+j*8);
                        path.quadTo(29,13+j*8,57,40+j*6);path.quadTo(92,29+j*6,132,36+j*6);c.drawPath(path,p);
                    }
                    break;
                case 3:
                    c.rotate(-19,65,31);c.drawOval(18,12,116,51,p);c.drawCircle(66,30,22,p);
                    p.setStyle(Paint.Style.FILL);c.drawPath(FoilArt.star(97,16,8,path),p);
                    c.drawPath(FoilArt.star(29,32,6,path),p);c.drawCircle(62,8,3,p);break;
                case 4:
                    for(int j=0;j<3;j++){
                        float x=30+j*29;c.drawLine(x,66,x+19,-2,p);
                        c.drawLine(x+5,36,x+13,38,p);
                        path.rewind();path.moveTo(x+11,35);path.quadTo(x+32,28,x+37,10);
                        path.quadTo(x+14,17,x+11,35);c.drawPath(path,p);
                        path.rewind();path.moveTo(x+9,32);path.quadTo(x+15,15,x-8,5);
                        path.quadTo(x-6,27,x+9,32);c.drawPath(path,p);
                    }break;
                case 5:
                    for(int j=0;j<6;j++){
                        c.drawLine(68,31,68,1,p);c.drawLine(68,15,60,8,p);c.drawLine(68,15,76,8,p);
                        c.rotate(60,68,31);
                    }
                    c.drawCircle(68,31,8,p);c.drawCircle(30,43,3,p);c.drawCircle(110,17,3,p);break;
                case 6:
                    c.drawCircle(65,40,18,p);c.drawCircle(65,40,22,p);
                    for(int j=0;j<24;j++){
                        c.drawLine(65,14,65,j%2==0?-14:5,p);c.rotate(15,65,40);
                    }break;
                default:
                    c.drawRoundRect(39,11,84,55,9,9,p);
                    c.drawPath(FoilArt.star(61,33,12,path),p);
            }
            c.restoreToCount(checkpoint);
        }
        @Override public void setAlpha(int alpha){p.setAlpha(alpha);}
        @Override public void setColorFilter(ColorFilter filter){p.setColorFilter(filter);}
        @Override public int getOpacity(){return PixelFormat.TRANSLUCENT;}
    }
}
