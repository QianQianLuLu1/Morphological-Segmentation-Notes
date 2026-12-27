package com.chaiciji.app;

import android.graphics.*;
import java.util.Random;
import static com.chaiciji.app.Ui.*;

/** Original foil and paper character. The wrapper is rasterized once per size, not per frame. */
final class FoilArt {
    static final int W=300,H=408,SEAL=49;
    static final int MILK=0xfffffff1, RED=0xffff744d, PETROL=0xff123936;
    final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
    private Canvas c;
    FoilArt(Canvas canvas){c=canvas;}
    private Paint fill(int color){p.setShader(null);p.setColor(color);p.setStyle(Paint.Style.FILL);return p;}
    private Paint pen(int color,float w){
        fill(color);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(w);
        p.setStrokeJoin(Paint.Join.ROUND);p.setStrokeCap(Paint.Cap.ROUND);return p;
    }
    private void write(String text,float x,float y,float size,int color,Typeface font,float tracking){
        fill(color);p.setTextSize(size);p.setTextAlign(Paint.Align.CENTER);p.setLetterSpacing(tracking);
        p.setTypeface(font);c.drawText(text,x,y,p);
    }
    private Path shape(float... pt){
        Path s=new Path();s.moveTo(pt[0],pt[1]);
        for(int i=2;i<pt.length;i+=2) s.lineTo(pt[i],pt[i+1]);
        s.close();return s;
    }
    private void sticker(Path path,int col,float stroke) {
        c.drawPath(path,fill(col));c.drawPath(path,pen(PETROL,stroke));
    }
    static Path star(float x,float y,float r,Path q){
        q.rewind();q.moveTo(x,y-r);
        q.quadTo(x+r*.13f,y-r*.13f,x+r*.84f,y);
        q.quadTo(x+r*.13f,y+r*.13f,x,y+r);
        q.quadTo(x-r*.13f,y+r*.13f,x-r*.84f,y);
        q.quadTo(x-r*.13f,y-r*.13f,x,y-r);q.close();return q;
    }
    private void star(float x,float y,float size,int color,float line) {
        Path st=star(x,y,size,new Path());c.drawPath(st,fill(color));if(line>0)c.drawPath(st,pen(PETROL,line));
    }
    private void round(float l,float t,float r,float b,float rad,int color,float line){
        c.drawRoundRect(l,t,r,b,rad,rad,fill(color));
        if(line>0)c.drawRoundRect(l,t,r,b,rad,rad,pen(PETROL,line));
    }
    private void limb(Path path,float size){
        c.drawPath(path,pen(MILK,size+8));c.drawPath(path,pen(PETROL,size));
    }
    private void shoe(float x,float y,float angle) {
        c.save();c.translate(x,y);c.rotate(angle);
        Path s=new Path();s.moveTo(-12,-12);s.quadTo(-14,-15,-6,-15);s.lineTo(3,-14);
        s.lineTo(7,-9);s.cubicTo(19,-11,25,-5,23,6);s.quadTo(23,10,17,10);
        s.lineTo(-10,10);s.quadTo(-15,9,-15,5);s.close();
        c.drawPath(s,pen(MILK,10));sticker(s,RED,3.3f);
        round(-15,3,23,11,3,MILK,3);
        c.drawLine(5,-8,2,-5,pen(MILK,2.5f));
        c.drawLine(11,-8,8,-5,pen(MILK,2.5f));c.restore();
    }

    // Local coordinates are relative to the character centre. Keep the eyes out of the
    // static art so they can follow a finger, blink and squeeze during a tear.
    void character(){
        c.save();
        Path arm=new Path();arm.moveTo(-44,-7);arm.quadTo(-72,-3,-72,15);
        limb(arm,8);
        arm.rewind();arm.moveTo(47,-4);arm.quadTo(71,-2,74,-20);
        limb(arm,8);
        c.drawCircle(-73,17,12,fill(MILK));c.drawCircle(-73,17,9,pen(PETROL,3.3f));
        c.drawCircle(75,-22,12,fill(MILK));c.drawCircle(75,-22,9,pen(PETROL,3.3f));
        Path leg=new Path();leg.moveTo(-19,41);leg.quadTo(-23,59,-37,67);limb(leg,10);
        leg.rewind();leg.moveTo(19,40);leg.quadTo(24,53,39,56);limb(leg,10);
        shoe(-42,69,23);shoe(46,54,-34);
        Path body=new Path();body.moveTo(-40,-57);body.lineTo(19,-57);body.lineTo(55,-24);
        body.lineTo(55,33);body.quadTo(55,48,40,48);body.lineTo(-40,48);
        body.quadTo(-55,48,-55,33);body.lineTo(-55,-42);body.quadTo(-55,-57,-40,-57);body.close();
        c.drawPath(body,pen(MILK,13));c.save();c.translate(2,4);sticker(body,0xff87dac4,4);c.restore();
        sticker(body,MILK,4);
        Path foot=new Path();foot.moveTo(-53,32);foot.quadTo(-40,43,12,39);
        foot.quadTo(46,37,53,25);foot.lineTo(53,34);foot.quadTo(53,46,40,46);
        foot.lineTo(-40,46);foot.quadTo(-53,46,-53,32);
        c.drawPath(foot,fill(0xffffe5bc));
        Path fold=new Path();fold.moveTo(19,-57);fold.lineTo(55,-24);fold.lineTo(28,-24);
        fold.quadTo(19,-24,19,-34);fold.close();
        sticker(fold,SUN,3.5f);
        c.drawOval(-43,4,-24,14,fill(0xffffac91));c.drawOval(24,4,43,14,fill(0xffffac91));
        c.drawLine(-39,-39,-21,-39,pen(0xffff9364,4));
        c.drawLine(-39,-31,-29,-31,pen(0xffff9364,4));
        c.restore();
    }
    static void face(Canvas c,Paint p,Path path,float dx,float blink,int reaction) {
        p.setShader(null);p.setColor(PETROL);p.setStyle(Paint.Style.FILL);
        if(reaction==0){
            float h=1.6f+7.7f*blink;
            c.drawOval(-26+dx,-6-h,-15+dx,-6+h,p);c.drawOval(15+dx,-6-h,26+dx,-6+h,p);
            if (blink>.7f) {p.setColor(WHITE);c.drawCircle(-22+dx,-10,1.7f,p);c.drawCircle(19+dx,-10,1.7f,p);}
        } else {
            p.setStrokeJoin(Paint.Join.ROUND);p.setStrokeCap(Paint.Cap.ROUND);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(4.7f);
            path.rewind();
            for(int i=-1;i<=1;i+=2) {
                if(reaction==1){path.moveTo(i*28,-14);path.lineTo(i*15,-6);path.lineTo(i*28,1);}
                else {path.moveTo(i*28,-4);path.quadTo(i*20,-18,i*13,-4);}
            }
            c.drawPath(path,p);
        }
        path.rewind();p.setColor(PETROL);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(4);
        p.setStrokeCap(Paint.Cap.ROUND);
        if(reaction==1) {
            path.moveTo(-14,17);path.quadTo(-10,8,-5,15);path.quadTo(0,21,5,15);path.quadTo(10,8,14,17);
        } else {
            path.moveTo(-13,7);path.quadTo(-11,24,0,24);path.quadTo(11,24,13,7);path.close();
            p.setStyle(Paint.Style.FILL_AND_STROKE);c.drawPath(path,p);
            p.setStyle(Paint.Style.FILL);p.setColor(RED);c.drawOval(-7,14,7,22,p);return;
        }
        c.drawPath(path,p);
    }
    static Path outline(){
        Path q=new Path();
        q.moveTo(4,8);
        for(int i=0;i<36;i++) {q.lineTo(4+(i+.5f)*292/36,3);q.lineTo(4+(i+1f)*292/36,8);}
        q.lineTo(294,28);q.lineTo(295,44);q.lineTo(290,49);q.lineTo(295,54);
        q.quadTo(292,175,295,272);q.lineTo(294,381);q.lineTo(296,400);
        for(int i=0;i<36;i++){q.lineTo(296-(i+.5f)*292/36,405);q.lineTo(296-(i+1f)*292/36,400);}
        q.lineTo(6,381);q.lineTo(5,276);q.quadTo(8,155,5,54);
        q.lineTo(10,49);q.lineTo(5,44);q.lineTo(6,28);q.close();
        return q;
    }
    private void gradient(int[] colors,float[] stops,float x,float y,float ex,float ey){
        fill(WHITE).setShader(new LinearGradient(x,y,ex,ey,colors,stops,Shader.TileMode.CLAMP));
    }
    Bitmap wrapper(float scale,int pool,int count,boolean night) {
        int w=Math.max(300,Math.min(1200,(int)(W*scale)));
        int h=Math.round(w*(H/(float)W));
        Bitmap art=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);
        c=new Canvas(art);c.scale(w/(float)W,h/(float)H);
        Path edge=outline();
        c.save();c.clipPath(edge);
        int[] foil=pool==3 ? new int[]{0xffc85951,0xffff9584,0xffffe4b8,0xfffff3db,0xffffad9a,0xffff987d,0xffffdf8c,0xffef7569} :
            pool==4 ? new int[]{0xff345cc0,0xff719dff,0xffd1ddff,0xffdef7ff,0xff83c6ff,0xff5290dd,0xffb0cfff,0xff648bdc} :
            pool==5 ? new int[]{0xff7745bf,0xffc98eff,0xffe6c4ff,0xffffedfa,0xffd9b9ff,0xffb584fc,0xfff9c5ec,0xff9976d9} :
            pool==6 ? new int[]{0xffcf8731,0xfff4c45f,0xfffff0c4,0xfffffbd4,0xffffd371,0xfff3b85d,0xffffdb8e,0xffefaa43} :
            pool==2 ? new int[]{0xff9173ec,0xffc5b2ff,0xffd7dafe,0xfffcddff,0xffcda6ff,0xff9b9cf6,0xffe6baff,0xffa393ed} :
            pool==1 ? new int[]{0xff268bc4,0xff77c8f6,0xffcaf8ff,0xffc5f6e8,0xff71cdf1,0xff70a8ff,0xff80e6ee,0xff60b0ff} :
            new int[]{0xff159c92,0xff51dac1,0xffb4ffe0,0xffb7f6fe,0xff7be9cc,0xff40ceba,0xff81ebe2,0xff66ceb9};
        gradient(foil,null,0,10,295,317);c.drawRect(0,0,W,H,p);
        // Diffracted foil, screen-printed dots and pressure crimps.
        gradient(new int[]{0x003878ff,0x80ac92ff,0x96faa4f6,0x9afff8b9,0x0084ffd4,0x36b6ffff,0x8fa399ff,0x77fdc8ea,0x8affeead,0x0096efff},null,48,365,202,0);
        c.drawRect(0,0,W,H,p);
        for(int x=20;x<=280;x+=9)for(int y=65;y<377;y+=9)
            c.drawCircle(x+(y/9%2)*4,y,1,fill(0x43ffffff));
        Path ray=new Path();
        for(int i=0;i<22;i++){
            c.save();c.rotate(i*(360f/22),150,239);ray.rewind();ray.moveTo(150,239);ray.lineTo(124,-40);ray.lineTo(178,-40);ray.close();
            c.drawPath(ray,fill(i%2==0?0x30ffffff:0x14ffffff));c.restore();
        }
        gradient(new int[]{0x9902565a,0x13ffffff,0x7100564a,0xafffffff,0x080c6c6a,0x16067972,0x24ffffff,0x04007160,
            0x37ffffff,0x0b0d5f56,0xa8ffffff,0x88064650,0x79ffffff,0x9606505a},
            new float[]{0,.025f,.039f,.059f,.087f,.14f,.22f,.53f,.72f,.91f,.945f,.964f,.976f,1},0,0,300,0);
        c.drawRect(0,0,W,H,p);
        Random random=new Random(71);
        for(int i=0;i<45;i++){
            c.save();
            if(i%2==0){c.translate(300,0);c.scale(-1,1);}
            float y=20+random.nextFloat()*366;
            c.drawPath(shape(7,y,16+random.nextFloat()*25,y+random.nextFloat()*28-14,8,y+3),fill(i%3==0?0x2203292a:0x50ffffff));c.restore();
        }
        for(int edgeY:new int[]{0,380}){
            gradient(new int[]{0xff39a195,0xff9fe5f0,0xfff1dcf6,0xffedfad3,0xff7de5ca,0xff8ad6ed,0xffcbbcfb,0xff6cddc3,0xff37a694},null,0,0,W,0);
            c.drawRect(3,edgeY,297,edgeY+28,p);
            for(int i=5;i<298;i+=4){
                c.drawLine(i,edgeY,i,edgeY+28,pen(0x9949877e,1.45f));
                c.drawLine(i+1.55f,edgeY,i+1.55f,edgeY+28,pen(0xcaffffff,1.25f));
            }
            float y=edgeY==0?28:380;
            c.drawLine(4,y,296,y,pen(0xaf18463b,1.8f));
            c.drawLine(5,y+2,295,y+2,pen(0xbbffffff,1.6f));
        }
        if(night){
            // Tint only the foil substrate. Leave the printed mascot and
            // instructions bright, and keep the tear line visible in shadow.
            int shade=new int[]{0xff063e39,0xff0a2751,0xff331950,0xff6f2020,0xff152d59,0xff421c5b,0xff5e3a12}[pool];
            gradient(new int[]{Glass.alpha(shade,149),Glass.alpha(shade,87),Glass.alpha(shade,168)},
                    null,0,22,W,H);
            c.drawRect(0,0,W,H,p);
        }
        int seam=night?MILK:PETROL;
        for(int i=27;i<273;i+=13)c.drawLine(i,SEAL,i+6,SEAL,pen(seam,2.4f));
        c.drawPath(shape(11,43,21,49,11,55),fill(seam));
        c.drawPath(shape(287,43,277,49,287,55),fill(seam));
        // A small print label and outlined logotype.
        c.save();c.translate(150,111);c.rotate(-4);
        p.setTypeface(BOLD);p.setTextAlign(Paint.Align.CENTER);p.setTextSize(52);p.setFakeBoldText(true);p.setLetterSpacing(.045f);
        c.drawText("拆词记",1,14,pen(PETROL,12));c.drawText("拆词记",0,9,pen(MILK,11));c.drawText("拆词记",0,9,fill(PETROL));
        p.setFakeBoldText(false);
        round(-73,21,73,41,11,PETROL,0);write("W O R D   C L U B",0,35,11,MILK,HEAVY,.07f);c.restore();
        star(43,99,14,MILK,2.4f);star(255,125,20,SUN,2.6f);
        star(239,80,6,MILK,0);star(61,143,6,MILK,0);
        c.save();c.translate(149,235);c.rotate(-10);
        c.drawOval(-120,-43,120,43,pen(0xeffffff8,4));
        c.drawOval(-122,-46,122,46,pen(PETROL,1.4f));c.restore();
        c.save();c.translate(150,233);c.rotate(5);character();c.restore();
        star(56,269,16,SUN,2.5f);star(254,184,12,MILK,2.5f);star(243,289,10,MILK,2);
        c.drawCircle(46,206,6,fill(0xffff9163));c.drawCircle(46,206,6,pen(INK,1.8f));
        round(30,333,137,361,14,MILK,2);
        write(new String[]{"CET-4 / 6","CET-4","CET-6","高考","考研","IELTS","TOEFL"}[pool],83.5f,352.5f,15,PETROL,HEAVY,.04f);
        round(147,333,270,361,14,count==5?SUN:PETROL,2);
        write(count==5?"5 CARDS":"1 CARD",208.5f,352.5f,15,count==5?PETROL:MILK,HEAVY,.08f);
        c.restore();
        c.drawPath(edge,pen(PETROL,2.6f));c=null;
        art.prepareToDraw();return art;
    }
}
