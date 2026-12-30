package com.chaiciji.app;

import android.content.Context;
import android.graphics.*;
import android.os.SystemClock;
import android.view.*;
import java.util.Random;
import static com.chaiciji.app.FoilArt.*;
import static com.chaiciji.app.Ui.*;

/** Native port of the progressive seal mechanic from chrisocling/card-pack-opening (MIT).
 * A single drawing surface handles the seal, flap, confetti and each reveal's light. */
@android.annotation.SuppressLint("ViewConstructor") // Built by the activity with its gesture listener.
final class PackStage extends View {
    interface Listener {
        void torn();
        void hint(boolean partial);
        default void notch(){}
        default void active(boolean pressed){}
    }
    final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
    private final Path slit=new Path(),flap=new Path(),face=new Path(),star=new Path(),edge=outline();
    private final RectF dst=new RectF(0,0,W,H);
    private final float[] jag=new float[49];
    private final Random random=new Random();
    private final Particle[] particles=new Particle[156];
    private int nextParticle;
    private final Listener listener;
    private int pool;
    private final int count;
    private boolean reduced;
    private final boolean touchLight;
    private final Motion.Light light=new Motion.Light();
    private final Path screenClip=new Path();
    private Bitmap previousArt;
    private long refreshTime;
    private final float d;
    static final long IDLE_MS=4200;
    private long start=SystemClock.uptimeMillis(),awakeUntil=start+IDLE_MS;
    private Bitmap art,strip;
    private Shader halo,packHalo,shine,dotFade;
    private final boolean night;
    private static final int SEGMENTS=16,STRIP_HEIGHT=SEAL+6,STRIP_MS=510;
    private final float[] mesh=new float[4*(SEGMENTS+1)];
    private final Path curl=new Path(),rim=new Path();
    private final Shader fold=new LinearGradient(-32,0,8,0,
            new int[]{0x00123636,0x3a123636,0x80ffffff,0x00ffffff},null,Shader.TileMode.CLAMP);
    private float[] dots;
    private int dotCount;
    private final Path chip=new Path(),sparkle=new Path();
    private final float sparkleMargin;
    private float scale=1,angle=-5,cx,cy,front,startFront,downX,downY,look;
    private final int[] origin=new int[2];
    private float startX,startY,startScale,startAngle;
    private long heldAt,releasedAt;
    private float releasedLook,releasedPressure,initialPressure,tiltY,pull,speed,lastX;
    private long sampledAt;
    private boolean drag,swiped,releasedDrag;
    private long ripTime,showTime,nudge;
    private long turnTime;
    private int pointer=-1,tier=-1;
    private boolean award;
    static final long REVEAL_MS=3400;
    private final float[] point=new float[2];
    private final Matrix inverse=new Matrix(), model=new Matrix(),fingerSpace=new Matrix();
    private final Matrix falling=new Matrix(),backPose=new Matrix();
    private final float[] pose=new float[9];
    private CardTurn opening;
    static final class Particle {
        long birth;
        float x,y,vx,vy,spin,life,width,gravity;
        int color,shape;
    }
    PackStage(Context c,int pool,int count,boolean reduced,Listener listener) {
        super(c);this.pool=pool;this.count=count;this.reduced=reduced;this.listener=listener;
        night=Appearance.isDark(c);
        touchLight=c.getSharedPreferences("preferences",Context.MODE_PRIVATE).getBoolean("touchLight",true);
        d=getResources().getDisplayMetrics().density;
        sparkleMargin=(getResources().getConfiguration().screenHeightDp<=720?8f:13f)*d;
        star(0,0,1,sparkle);
        chip.moveTo(0,-1);chip.lineTo(1.35f,1);chip.lineTo(-1,0);chip.close();
        for(int i=0;i<particles.length;i++) particles[i]=new Particle();
        for(int j=1;j<jag.length-1;j++) jag[j]=(j%2==0?-1:1)*(1+random.nextFloat()*2.8f);
        if(listener==null){setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);return;}
        setClickable(true);setFocusable(true);setContentDescription("按住卡包顶部虚线，向右滑动撕开。无障碍操作可双击拆开");
        setAccessibilityDelegate(new AccessibilityDelegate(){
            @Override public boolean performAccessibilityAction(View host,int action,android.os.Bundle args){
                if(action==android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK && !award && ripTime==0){advance(W,Step.MOVE);return true;}
                return super.performAccessibilityAction(host,action,args);
            }
        });
    }
    @Override public boolean onKeyDown(int code,KeyEvent event){
        if(code==KeyEvent.KEYCODE_DPAD_RIGHT && ripTime==0 && !award){advance(front+W/4f,Step.MOVE);return true;}
        return super.onKeyDown(code,event);
    }
    private void wake(boolean pressed){
        if(reduced || award || ripTime!=0)return;
        long now=SystemClock.uptimeMillis();
        if(now>awakeUntil)start+=now-awakeUntil;
        awakeUntil=now+IDLE_MS;
        if(listener!=null)listener.active(pressed);
        invalidate();
    }
    private void wrap(){
        art=new FoilArt(null).wrapper(scale*1.12f,pool,count,night);
        strip=Bitmap.createBitmap(art,0,0,art.getWidth(),Math.round(art.getHeight()*STRIP_HEIGHT/(float)H));
        strip.prepareToDraw();
    }
    void changePool(int next) {
        if(pool==next || award || ripTime!=0)return;
        pool=next;
        if(art==null)return;
        if(reduced)previousArt=null;
        else if(previousArt==null || SystemClock.uptimeMillis()-refreshTime>70)previousArt=art;
        wrap();
        refreshTime=SystemClock.uptimeMillis();
        wake(false);
        updateGlow();invalidate();
    }
    /** Preserve the foil's on-screen position across the home / tearing layout change. */
    void launchFrom(PackStage old) {
        if(old==null || reduced || old.award || !old.isLaidOut() || old.ripTime!=0)return;
        old.getLocationInWindow(origin);
        point[0]=W*.5f;point[1]=H*.5f;old.model.mapPoints(point);
        startX=point[0]+origin[0];startY=point[1]+origin[1];
        startScale=old.scale;startAngle=old.angle;
    }
    void reduceMotion(boolean value){
        if(value==reduced)return;
        reduced=value;
        if(value) {
            light.stop();previousArt=null;
            for(Particle particle:particles)particle.birth=0;
            if(award)finishExit();
        }
        invalidate();
    }
    void reveal(int rarity,CardTurn turn){
        previousArt=null;light.stop();
        boolean animate=turn!=null && !reduced;
        if(animate && ripTime!=0 && art!=null){
            opening=turn;
            packHalo=halo;
        }else finishExit();
        tier=rarity;award=true;showTime=animate?SystemClock.uptimeMillis():SystemClock.uptimeMillis()-REVEAL_MS-100;
        setContentDescription(null);setAccessibilityDelegate(null);setClickable(false);setFocusable(false);setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        updateGlow();
        if(animate && getWidth()>0)burst(getWidth()/2f,getHeight()*.55f,12+rarity*4,false);
        invalidate();
    }
    private void finishExit(){
        opening=null;art=strip=null;packHalo=dotFade=shine=null;dots=null;
    }
    // The parent records the moving mask. Retire it on the last sample even
    // when a paused window won't receive another draw until it resumes.
    boolean updateExit(){
        if(opening==null)return false;
        if(opening.foilMs>=CardTurn.FOIL_MS)finishExit();
        return true;
    }
    void turn(){
        if(turnTime!=0 || reduced || !award)return;
        turnTime=SystemClock.uptimeMillis();
        int n=6+tier*11;
        for(int sign=-1;sign<=1;sign+=2)burst(getWidth()*(.5f+.27f*sign),getHeight()*.42f,n,false);
        invalidate();
    }
    private void updateGlow(){
        if(getWidth()<1 || getHeight()<1)return;
        int col=tier<0?(pool==2?0xffc5a9ff:pool==1?0xff8fcfff:0xff82eac7):GLOW[tier];
        int core=tier<0?(night?72:174):(night?128:254);
        int edge=tier<0?(night?30:85):(night?56:153);
        halo=new RadialGradient(0,0,1,
                new int[]{Glass.alpha(col,core),Glass.alpha(col,edge),col&0xffffff},
                new float[]{0,.7f,1},Shader.TileMode.CLAMP);
        Matrix extent=new Matrix();
        extent.setScale(getWidth()*.5f,getHeight()*.49f);
        extent.postTranslate(getWidth()*.5f,getHeight()*.49f);
        halo.setLocalMatrix(extent);
    }
    @Override protected void onSizeChanged(int w,int h,int ow,int oh) {
        if(w<2 || h<2)return;
        scale=Math.min(Math.min(w*.685f/W,h*.815f/H),1.3f*d);
        cx=w*.5f;cy=h*.494f;
        updateGlow();
        if(!award && count>0 && (ripTime==0 || art==null)) {
            // An accessibility click can arrive before the first layout or draw.
            getLocationInWindow(origin);
            position(cx,cy,scale,0,0);
            int step=Math.max(1,(int)(18*d));
            dots=new float[2*(w/step+1)*(h/step+1)];dotCount=0;
            for(int y=(int)(7*d);y<h;y+=step)for(int x=(int)(8*d);x<w;x+=step){
                dots[dotCount++]=x; dots[dotCount++]=y;
            }
            dotFade=new LinearGradient(0,0,0,h,new int[]{0x00498d7c,0x29498d7c,0x00498d7c},null,Shader.TileMode.CLAMP);
            wrap();
            shine=new LinearGradient(-42,0,42,0,new int[]{0x00ffffff,0x26ffffff,0x50ffffff,0x11ffffff,0x00ffffff},null,Shader.TileMode.CLAMP);
        }
    }
    @Override protected void onLayout(boolean changed,int left,int top,int right,int bottom){
        if(ripTime==0 || art==null || !isAttachedToWindow())return;
        // Reparenting from the seal page to the card page changes the stage bounds.
        int x=origin[0],y=origin[1];
        getLocationInWindow(origin);
        int dx=x-origin[0],dy=y-origin[1];
        model.postTranslate(dx,dy);
        for(Particle b:particles)if(b.birth!=0){b.x+=dx;b.y+=dy;}
    }
    private Paint fill(int color){
        p.setShader(null);p.setStyle(Paint.Style.FILL);p.setColor(color);return p;
    }
    private Paint pen(int color,float width){
        fill(color);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(width);p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeJoin(Paint.Join.ROUND);return p;
    }
    private float unit(float x){return Math.max(0,Math.min(1,x));}
    private float curve(float t){t=unit(t);return 1-(1-t)*(1-t)*(1-t);}
    private void backdrop(Canvas c,float t,float r){
        int w=getWidth(),h=getHeight();
        int remaining=opening==null?0:Math.round(255*(1-opening.extraction));
        if(remaining>0){
            fill(WHITE).setShader(packHalo);p.setAlpha(remaining);
            c.drawRect(0,0,w,h,p);
        }
        if(remaining<255){
            fill(WHITE).setShader(halo);p.setAlpha(255-remaining);
            c.drawRect(0,0,w,h,p);
        }
        if(tier<0 || remaining>0){
            int opacity=tier<0?255:remaining;
            if(dots!=null){
                pen(WHITE,2.1f*d).setShader(dotFade);p.setAlpha(opacity);
                c.drawPoints(dots,0,dotCount,p);
            }
            deco(c,.098f*w,h*.27f,d*(14+1.5f*(float)Math.sin(t*2)),SUN,opacity);
            deco(c,.895f*w,h*.7f,d*16,WHITE,opacity);
            deco(c,.157f*w,h*.8f,d*9,PEACH,opacity);
            deco(c,.855f*w,h*.14f,d*10,LILAC,opacity);
            c.drawCircle(w*.1f,h*.65f,4*d,pen(Glass.alpha(night?MINT:INK,opacity),1.6f*d));
            c.drawCircle(w*.9f,h*.24f,3*d,fill(Glass.alpha(night?MINT:INK,opacity)));
            c.drawCircle(w*.076f,h*.33f,2.4f*d,fill(Glass.alpha(TEAL,opacity)));
            c.drawCircle(w*.932f,h*.63f,2.7f*d,fill(Glass.alpha(PEACH,opacity)));
        } else if(!reduced && turnTime!=0 && r<1.42f) {
            float strength=(1-curve(Math.min(1,r/1.42f)))*(tier+1)*.25f;
            c.save();c.translate(w/2f,h*.48f);c.rotate(r*18);
            if(tier>0)for(int i=0;i<10+4*tier;i++){
                c.rotate(360f/(10+4*tier));
                c.drawArc(-w,-w,w,w,0,10,true,fill(((int)(112*strength)<<24)|0xffffff));
            }
            if(r<.59f){
                float k=curve(r/.59f);
                pen(WHITE,(2.5f+tier)*d*(1-.74f*k)).setAlpha(Math.round(194*strength*(1-k)));
                c.drawCircle(0,0,Math.min(w,h)*(.19f+.42f*k),p);
            }
            c.restore();
        }
    }
    // A short, fading twinkle is visible beside the card after the burst.
    // Stop drawing once it settles so a reader can leave the answer open.
    private void twinkle(Canvas c,float t){
        if(t<.42f || t>=REVEAL_MS*.001f)return;
        float envelope=unit((t-.42f)*2.5f)*unit((REVEAL_MS*.001f-t)*1.35f);
        float side=sparkleMargin;
        int stars=4+tier*2;
        for(int i=0;i<stars;i++){
            float a=t*4.4f+i*2.7f;
            float pulse=(float)(.55+.45*Math.cos(a));
            float x=side*(1+.21f*(float)Math.sin(a*.53f));
            if((i&1)==1)x=getWidth()-x;
            float y=getHeight()*(.1f+.8f*((i*7+3)%stars+.5f)/stars)+(1.9f-t)*10*d;
            float size=Math.min(side*.81f,(4.5f+tier)*d)*(.45f+.55f*pulse);
            c.save();c.translate(x,y);c.scale(size,size);
            fill(DARK[tier]).setAlpha((int)(envelope*pulse*160));
            c.drawPath(sparkle,p);
            fill(WHITE).setAlpha((int)(envelope*pulse*240));
            c.drawCircle(0,0,.32f,p);c.restore();
        }
    }
    private void deco(Canvas c,float x,float y,float size,int color,int opacity) {
        star(x,y,size,star);
        c.drawPath(star,fill(Glass.alpha(color,opacity)));
        c.drawPath(star,pen(Glass.alpha(INK,opacity),1.7f*d));
    }
    private void burst(float x,float y,int n,boolean foil){
        if(reduced)return;
        long now=SystemClock.uptimeMillis();
        for(int i=0;i<n;i++){
            Particle b=particles[nextParticle++%particles.length];
            b.birth=now;b.x=x;b.y=y;b.shape=random.nextInt(foil?3:4);
            b.life=.5f+random.nextFloat()*(foil?.52f:1.05f);
            float theta=random.nextFloat()*(float)Math.PI*(foil?1:2);
            float speed=(foil?80:135)+random.nextFloat()*(foil?264:210+tier*40);
            b.vx=((float)Math.cos(theta)*speed+(foil?this.speed*119:0))*d;
            b.vy=((float)-Math.sin(theta)*speed-(foil?50+46*pull:55))*d;
            b.gravity=d*(foil?675:360);b.spin=random.nextFloat()*580-290;
            b.width=(foil?2:3)*d+random.nextFloat()*d*(foil?4:5);
            b.color=foil ? (i%3==0?MINT:i%3==1?PEACH:i%4==0?LILAC:SUN)
                    : (i%4==0?WHITE:i%4==1?(tier==3?0xffff8b3a:SUN):GLOW[tier]);
        }
    }
    private boolean drawParticles(Canvas c,long now){
        boolean live=false;
        for(Particle b:particles){
            if(b.birth==0)continue;
            float t=(now-b.birth)*.001f;
            if(t>b.life){b.birth=0;continue;}
            live=true;
            float u=t/b.life;
            float x=b.x+b.vx*t, y=b.y+b.vy*t+.5f*b.gravity*t*t;
            float size=b.width*(1-.62f*u);
            c.save();c.translate(x,y);c.rotate(t*b.spin);
            fill(b.color).setAlpha((int)(255*unit((1-u)*2.4f)));
            if(b.shape==0)c.drawRoundRect(-size,-size*.38f,size*1.4f,size*.38f,1,1,p);
            else if(b.shape==1) {
                c.scale(size,size);c.drawPath(chip,p);
            }else if(b.shape==2)c.drawCircle(0,0,size*.6f,p);
            else {c.scale(size*1.65f,size*1.65f);c.drawPath(sparkle,p);}
            c.restore();
        }
        return live;
    }
    @Override protected void onDraw(Canvas c) {
        long now=SystemClock.uptimeMillis();
        float t=reduced?0:(Math.min(now,awakeUntil)-start)*.001f;
        float r=award?(now-showTime)*.001f:0;
        backdrop(c,t,turnTime==0?0:(now-turnTime)*.001f);
        if(!award){
            drawFoil(c,now,t);
            if(!reduced && touchLight && light.active() && ripTime==0) {
                edge.transform(model,screenClip);
                c.save();c.clipPath(screenClip);light.draw(c,87*d);c.restore();
            }
        }
        else if(!reduced)twinkle(c,r);
        boolean live=drawParticles(c,now);
        if(!reduced && ((!award && (ripTime==0 ? now<awakeUntil:now-ripTime<STRIP_MS)) ||
                (award && now-showTime<REVEAL_MS) || live))postInvalidateOnAnimation();
    }
    /** Draw the actual card back in foil coordinates. The front and the clip share the same torn edge. */
    int placeBack(Canvas c,View shell,CardTurn turn){
        if(art==null || ripTime==0)return 0;
        int w=shell.getWidth(),h=shell.getHeight();
        if(w==0 || h==0)return 0;
        // Leave 16 units at each crimp, 10 below the seam and 16 above the base.
        float fit=Math.min((W-32f)/w,(H-SEAL-26f)/h);
        float lift=H*.08f,travel=10+h*fit-lift+12;
        float p=turn.extraction,a=turn.fall;
        // In landscape the short back expands downwards as it centres on the page.
        // Reserve its extra travel beyond the first quarter-wrapper of free fall.
        float growth=Math.max(0,H*.5f+h*.5f/scale-(SEAL+travel)-H*.25f);
        float drop=travel*turn.slide+H*.60f*a+growth*turn.release;
        falling.setTranslate(-a*(14+speed*12),drop);
        falling.preRotate(a*(13+5*speed),W*.5f,220);
        if(turn.release>=1)return 0;

        int save=c.save();
        if(p<1){
            backPose.setConcat(model,falling);
            flap.transform(backPose,screenClip);
            c.clipPath(screenClip);
        }
        float x=shell.getLeft()+w*.5f,y=shell.getTop()+h*.5f;
        float centre=SEAL+10+h*fit*.5f-lift*p*(2-p);
        backPose.setScale(fit,fit,x,y);
        backPose.postTranslate(W*.5f-x,centre-y);
        backPose.postConcat(model);
        if(turn.release>0){
            // Blend the captured tilt, shear and translation back to the reading layout.
            backPose.getValues(pose);
            for(int i=0;i<6;i++)pose[i]*=1-turn.release;
            pose[Matrix.MSCALE_X]+=turn.release;
            pose[Matrix.MSCALE_Y]+=turn.release;
            backPose.setValues(pose);
        }
        c.concat(backPose);
        return save;
    }
    void foreground(Canvas c){
        if(opening==null)return;
        long now=SystemClock.uptimeMillis();
        drawFoil(c,now,(now-start)*.001f);
    }
    private void position(float x,float y,float zoom,float hold,float gaze){
        model.setTranslate(-W*.5f,-H*.5f);
        model.postScale(zoom,zoom);
        if(hold>0)model.postSkew(.017f*tiltY*hold,gaze*.003f);
        model.postRotate(angle);model.postTranslate(x,y);model.invert(inverse);
    }
    private float pressure(long now){
        if(reduced)return 0;
        if(pointer<0)return releasedPressure*(1-curve((now-releasedAt)/(float)Motion.RELEASE));
        return initialPressure+(1-initialPressure)*curve((now-heldAt)/85f);
    }
    private void drawFoil(Canvas c,long now,float t) {
        if(art!=null) {
            float shake=(now-nudge)*.001f;
            float idle=reduced?0:unit((awakeUntil-now)/630f);
            float hold=pressure(now);
            float gaze=(pointer>=0?look:releasedLook)*hold;
            if(ripTime==0){
                float entrance=reduced?1:curve(t/.46f);
                float wiggle=shake<.33f && !reduced ? (float)Math.sin(shake*75)*(1-shake/.33f)*6*d:0;
                float bob=(float)Math.sin(t*1.96f)*4*d*idle;
                float x=cx+wiggle+(1-entrance)*(startScale>0?startX-origin[0]-cx:getWidth()*.55f);
                float y=cy+bob+(1-entrance)*(startScale>0?startY-origin[1]-cy:0);
                angle=-4.5f+(startScale>0?startAngle+4.5f:12)*(1-entrance)+(float)Math.sin(t*1.32)*1.3f*idle+gaze*.52f;
                float zoom=scale*(1+((pointer<0?releasedDrag:drag)?.014f:-.012f)*hold);
                if(startScale>0)zoom+=(1-entrance)*(startScale-scale);
                position(x,y,zoom,hold,gaze);
            }
            c.save();c.concat(model);
            if(ripTime==0){
                c.save();c.translate(3-gaze,7-tiltY*4*hold);c.drawPath(edge,fill(0x241a4f43));c.restore();
            }
            p.setShader(null);p.setColor(WHITE);p.setStyle(Paint.Style.FILL);
            c.save();
            if(ripTime!=0)c.concat(falling);
            if(front>0)c.clipOutPath(flap);
            // Even the longest first reveal clears the seam by 309 ms.
            int opacity=opening==null?255:Math.round(255*(1-curve((opening.foilMs-310)/360f)));
            if(previousArt!=null && now-refreshTime<205){
                c.drawBitmap(previousArt,null,dst,fill(WHITE));
                fill(WHITE).setAlpha(Math.round(255*curve((now-refreshTime)/205f)));
                c.drawBitmap(art,null,dst,p);
            }else {
                previousArt=null;fill(WHITE).setAlpha(opacity);c.drawBitmap(art,null,dst,p);
            }
            if(!reduced && ripTime==0){
                float sweep=((t+.61f)%4f)*341-240;
                if((sweep<580 && idle>0) || hold>0){
                    c.save();c.clipPath(edge);
                    c.translate(sweep*(1-hold)+(235+look*46)*hold,0);c.skew(-.41f+gaze*.023f,0);
                    fill(WHITE).setShader(shine);p.setAlpha(Math.round(255*Math.max(hold,idle)));
                    c.drawRect(-42,0,42,H,p);c.restore();
                }
            }
            c.save();c.translate(150,233);c.rotate(5);
            float blink=1-idle*(1-Math.min(1,Math.abs((t+1.9f)%3.9f-1.95f)*12));
            if(opacity==255)face(c,p,face,reduced?0:gaze,blink,ripTime!=0?2:drag?1:0);
            else if(opacity>0){
                c.saveLayerAlpha(-40,-28,40,34,opacity);
                face(c,p,face,0,1,2);c.restore();
            }
            c.restore();
            if(front>0) {
                c.save();c.clipRect(9,SEAL-10,W-9,SEAL+10);
                pen(0x7347e7cc,10).setAlpha(opacity*115/255);c.drawPath(slit,p);
                pen(WHITE,4).setAlpha(opacity);c.drawPath(slit,p);c.restore();
            }
            c.restore();
            if(front>0){
                // The loose strip can keep flying while the store is busy. The pouch waits.
                float elapsed=opening==null?now-ripTime:showTime-ripTime+opening.foilMs-CardTurn.LEAD_MS;
                drawFlap(c,ripTime==0?0:elapsed,hold);
            }
            if(ripTime==0){
                if(drag && !reduced && touchLight){
                    float reach=Math.min(W-10,Math.max(9,front));
                    c.drawCircle(reach,SEAL,24,fill(0x46fff9c9));
                    c.drawCircle(reach,SEAL,17,fill(0x8afffff4));
                }
                float cycle=(t*.6f) % 1f;
                float q=front+15+Math.max(0,W-front-30)*(reduced?0:cycle);
                q=Math.min(q,W-9);
                if(!drag && idle>0){
                    float fade=unit(cycle*8)*unit((1-cycle)*8)*idle;
                    fill(WHITE).setAlpha(Math.round(112*fade));c.drawCircle(q,SEAL,9,p);
                    fill(MILK).setAlpha(Math.round(255*fade));c.drawCircle(q,SEAL,4,p);
                    pen(INK,1.4f).setAlpha(Math.round(255*fade));c.drawCircle(q,SEAL,4,p);
                }
                {
                    float xx=Math.min(W-10,Math.max(9,front));
                    if(!reduced && shake<.43f){
                        pen(SUN,3).setAlpha(Math.round((1-shake/.43f)*198));
                        c.drawCircle(xx,SEAL,13+15*curve(shake/.43f),p);
                    }
                    c.drawCircle(xx,SEAL,12,fill(SUN));c.drawCircle(xx,SEAL,12,pen(INK,1.8f));
                    c.drawLine(xx-5,SEAL,xx+5,SEAL,pen(INK,2));
                    c.drawLine(xx+5,SEAL,xx+1,SEAL-4,p);c.drawLine(xx+5,SEAL,xx+1,SEAL+4,p);
                }
            }
            c.restore();
        }
    }
    private float liftAt(float x,float tension){
        float free=Math.max(0,front-x)/W;
        return free*(.57f+.43f*free)*tension;
    }
    /** Keep the uncut side pinned. The free end bends farther as the finger pulls upwards. */
    private void drawFlap(Canvas c,float elapsedMs,float hold){
        if(strip==null)return;
        float a=unit(elapsedMs/STRIP_MS);
        if(a>=1)return;
        float tension=62+(15+pull*28+Math.max(0,speed)*11)*hold;
        for(int i=0;i<=SEGMENTS;i++){
            float x=W*i/(float)SEGMENTS,y=-liftAt(x,tension);
            int k=i*2,bottom=k+2*(SEGMENTS+1);
            mesh[k]=mesh[bottom]=x;
            mesh[k+1]=y;mesh[bottom+1]=STRIP_HEIGHT+y;
        }
        curl.rewind();rim.rewind();
        curl.moveTo(0,-110);curl.lineTo(0,SEAL+mesh[1]);
        rim.moveTo(0,SEAL+mesh[1]);
        for(int i=1;i<jag.length;i++){
            float dx=W/(float)(jag.length-1),x=Math.min(front,i*dx);
            float tooth=jag[i-1]+(jag[i]-jag[i-1])*unit((x-(i-1)*dx)/dx);
            float y=SEAL+tooth-liftAt(x,tension);
            curl.lineTo(x,y);rim.lineTo(x,y);
            if(x>=front)break;
        }
        curl.lineTo(front,-110);curl.close();
        c.save();
        if(ripTime!=0){
            c.translate(a*(71+100*speed),-a*(325+pull*60)+92*a*a);
            c.rotate(a*(39+14*speed),150,SEAL);
        }
        int alpha=Math.round(255*(1-MotionSpec.between(a,.08f,1)));
        c.save();c.clipPath(curl);
        fill(WHITE).setAlpha(alpha);
        c.drawBitmapMesh(strip,SEGMENTS,1,mesh,0,null,0,p);
        c.translate(front,0);
        fill(WHITE).setShader(fold);p.setAlpha(alpha);
        c.drawRect(-32,0,0,SEAL+5,p);
        c.restore();
        c.clipRect(8,-110,W-8,SEAL+10);
        pen(MILK,2.7f).setAlpha(alpha);c.drawPath(rim,p);
        c.restore();
    }
    float tearProgress(){return ripTime==0?front/W:0;}
    void restoreFront(float progress){
        if(progress>0 && progress<1){advance(progress*W,Step.RESTORE);listener.hint(true);}
    }
    private enum Step { RESTORE, START, MOVE }
    private void advance(float target,Step step) {
        if(listener==null||ripTime!=0||award||target<=front+.5f)return;
        float prev=front;
        front=target>=W-6?W:target;
        flap.rewind();slit.rewind();
        // Extend above the entire lifted back, including when the bag slides down.
        flap.moveTo(0,-H);flap.lineTo(0,SEAL);slit.moveTo(0,SEAL);
        for(int i=1;i<jag.length;i++){
            float left=(i-1f)*W/(jag.length-1),right=i*(float)W/(jag.length-1);
            float x=Math.min(front,right);
            float y=SEAL+jag[i-1]+(jag[i]-jag[i-1])*(x-left)/(right-left);
            flap.lineTo(x,y);slit.lineTo(x,y);
            if(x>=front)break;
        }
        flap.lineTo(front,-H);flap.close();
        point[0]=front;point[1]=SEAL;model.mapPoints(point);
        if(isAttachedToWindow())burst(point[0],point[1],Math.min(7,1+(int)((front-prev)/4)),true);
        if(front==W){
            getLocationInWindow(origin);
            ripTime=SystemClock.uptimeMillis();
            releasedAt=ripTime;releasedLook=look;releasedPressure=1;releasedDrag=drag;
            drag=false;pointer=-1;
            if(getParent()!=null)getParent().requestDisallowInterceptTouchEvent(false);
            for(int i=0;i<8;i++) {
                point[0]=15+i*38;point[1]=SEAL;model.mapPoints(point);burst(point[0],point[1],7,true);
            }
            listener.torn();
        }else if(step==Step.START || (step==Step.MOVE && (int)(front*4/W)>(int)(prev*4/W))){
            // A single input sample can skip several notches. Never backfill them.
            listener.notch();
        }
        invalidate();
    }
    @Override public boolean performClick() {
        super.performClick();
        if(listener!=null && ripTime==0&&!award){nudge=SystemClock.uptimeMillis();wake(false);listener.hint(front>0);invalidate();}
        return true;
    }
    @Override public boolean onTouchEvent(MotionEvent event){
        if(listener==null || award || ripTime!=0 || art==null)return false;
        int action=event.getActionMasked();
        if(action==MotionEvent.ACTION_DOWN){
            point[0]=event.getX();point[1]=event.getY();inverse.mapPoints(point);
            boolean attempt=point[0]>-19 && point[0]<W+19 && point[1]>-10 && point[1]<H+10;
            if(!attempt)return false;
            // Freeze the input transform. The foil can flex under a stationary finger
            // without the tear advancing by itself.
            fingerSpace.set(inverse);
            initialPressure=pressure(SystemClock.uptimeMillis());
            pointer=event.getPointerId(0);
            if(!reduced && touchLight)light.flash(event.getX(),event.getY());
            downX=point[0];downY=point[1];startFront=front;swiped=false;
            float slop=Math.min(56,Math.max(38,24*d/scale));
            drag=Math.abs(downY-SEAL)<slop && downX<=front+slop;
            heldAt=SystemClock.uptimeMillis();sampledAt=event.getEventTime();
            speed=pull=0;lastX=downX;
            look=Math.max(-3,Math.min(3,(downX-150)*.02f));
            tiltY=Math.max(-1,Math.min(1,(downY-204)/204));
            wake(true);
            getParent().requestDisallowInterceptTouchEvent(true);
            invalidate();return true;
        }
        if(pointer<0)return false;
        if(action==MotionEvent.ACTION_POINTER_UP && event.getPointerId(event.getActionIndex())!=pointer)return true;
        if(action==MotionEvent.ACTION_MOVE || action==MotionEvent.ACTION_UP){
            int slot=event.findPointerIndex(pointer);
            if(slot>=0){
                light.move(event.getX(slot),event.getY(slot));
                point[0]=event.getX(slot);point[1]=event.getY(slot);fingerSpace.mapPoints(point);
                look=Math.max(-3,Math.min(3,(point[0]-150)*.02f));
                tiltY=Math.max(-1,Math.min(1,(point[1]-204)/204));
                pull=Math.max(-1,Math.min(1,(downY-point[1])/48));
                speed=MotionSpec.foilSpeed(speed,point[0]-lastX,event.getEventTime()-sampledAt);
                lastX=point[0];sampledAt=event.getEventTime();
                invalidate();
                float dx=point[0]-downX;
                if(drag && Math.abs(point[1]-SEAL)<65 && dx>4) {
                    float travel=Math.max(48,W-downX);
                    advance(startFront+dx/travel*(W-startFront),swiped?Step.MOVE:Step.START);
                    swiped=true;
                }
            }
        }
        if(action==MotionEvent.ACTION_UP||action==MotionEvent.ACTION_CANCEL||action==MotionEvent.ACTION_POINTER_UP) {
            if(!reduced && ripTime==0) {
                releasedAt=SystemClock.uptimeMillis();releasedLook=look;
                releasedPressure=pressure(releasedAt);releasedDrag=drag;
            }
            pointer=-1;drag=false;look=0;
            wake(false);
            if(action!=MotionEvent.ACTION_UP)light.stop();else light.release();
            if(ripTime==0 && action==MotionEvent.ACTION_UP){
                if(!swiped) performClick();else listener.hint(true);
            }
            getParent().requestDisallowInterceptTouchEvent(false);invalidate();
        }
        return true;
    }
}
