package com.chaiciji.app;

import android.animation.ValueAnimator;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.widget.FrameLayout;
import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;

import static com.chaiciji.app.Ui.*;

/** One material palette per window. Only the backing artwork is filtered. */
final class Glass {
    enum Level {
        CLEAR("真实", 6, 0x67, .5f), NATURAL("自然", 14, 0x99, .375f), SOFT("柔和", 24, 0xc5, .25f);
        final String label;
        final int blur, tint;
        final float resolution;
        Level(String label, int blur, int tint, float resolution) {
            this.label=label; this.blur=blur; this.tint=tint; this.resolution=resolution;
        }
    }
    final SharedPreferences prefs;
    final Appearance colors;
    private final float density;
    private final Set<Pane> live=Collections.newSetFromMap(new WeakHashMap<>());
    private Level level;
    private ValueAnimator change;
    private float blend=1;
    float durationScale=1;
    Source ambient;

    Glass(Context context,Appearance colors) {
        this.colors=colors;
        density=context.getResources().getDisplayMetrics().density;
        prefs=context.getSharedPreferences("preferences", Context.MODE_PRIVATE);
        int n=prefs.getInt("materialLevel", Level.NATURAL.ordinal());
        level=n>=0 && n<Level.values().length ? Level.values()[n] : Level.NATURAL;
    }
    Level level(){return level;}
    boolean reduced(){return durationScale<=0 || prefs.getBoolean("reduced",false) || !android.animation.ValueAnimator.areAnimatorsEnabled();}
    boolean light(){return prefs.getBoolean("touchLight",true);}
    void select(int index) {
        Level next=Level.values()[index];
        if(next==level) return;
        if(change!=null)change.cancel();
        boolean animate=!reduced();
        if(animate)for(Pane p:live)p.retainSample();
        level=next;
        prefs.edit().putInt("materialLevel",index).apply();
        if(!animate){updateBlend(1);return;}
        // Interpolate two fixed radii instead of compiling a blur effect on every frame.
        change=ValueAnimator.ofFloat(0,1);
        change.setDuration(Motion.SWAP);change.setInterpolator(Motion.TRAVEL);
        change.addUpdateListener(v->updateBlend((float)v.getAnimatedValue()));
        change.start();
    }
    private void updateBlend(float fraction){
        blend=fraction;
        for(Pane p:live){
            if(fraction>=1)p.previous=null;
            if(p.host.isAttachedToWindow())p.invalidateSelf();
        }
    }
    void finishChanges(){
        if(change!=null && change.isStarted())change.end();
    }

    /**
     * Record the visible source once, keeping hardware display lists for its children.
     * Panes that read a source must always be outside that source's subtree.
     */
    @android.annotation.SuppressLint("ViewConstructor")
    static final class Source extends FrameLayout {
        private final RenderNode pixels=new RenderNode("Backdrop source");
        private boolean capture=true;
        Source(Context context) { super(context); }
        void setCapture(boolean value) {
            if(capture==value) return;
            capture=value;
            if(!value) pixels.discardDisplayList();
            invalidate();
        }
        @Override protected void dispatchDraw(Canvas canvas) {
            int width=getWidth(), height=getHeight();
            if(!capture || !canvas.isHardwareAccelerated() || width<1 || height<1) {
                super.dispatchDraw(canvas);return;
            }
            pixels.setPosition(0,0,width,height);
            RecordingCanvas record=pixels.beginRecording();
            try {super.dispatchDraw(record);}
            finally {pixels.endRecording();}
            canvas.drawRenderNode(pixels);
        }
        @Override protected void onDetachedFromWindow() {
            pixels.discardDisplayList();
            super.onDetachedFromWindow();
        }
    }

    // A paper ground catching a little of the foil colour. No idle animation loop.
    @android.annotation.SuppressLint("ViewConstructor")
    static final class Paper extends View {
        private final Appearance colors;
        final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
        final float density;
        private Shader upper,lower,edge,oldUpper,oldLower;
        private ValueAnimator change;
        private float mix=1;
        private int accent=MINT,origin=MINT;
        void settle(){if(change!=null && change.isStarted())change.end();}
        Paper(Context context,Appearance colors) {
            super(context);
            this.colors=colors;
            density=getResources().getDisplayMetrics().density;
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }
        void accent(int accent,boolean animate) {
            if(this.accent==accent)return;
            if(change!=null && change.isStarted()){
                change.cancel();
                this.accent=androidx.core.graphics.ColorUtils.blendARGB(origin,this.accent,mix);
                gradients(getWidth(),getHeight());
                mix=1;oldUpper=oldLower=null;
            }
            if(animate && upper!=null){
                origin=this.accent;
                oldUpper=upper;oldLower=lower;
                change=ValueAnimator.ofFloat(0,1);change.setDuration(Motion.TAB);change.setInterpolator(Motion.TRAVEL);
                change.addUpdateListener(a->{
                    mix=(float)a.getAnimatedValue();
                    if(mix>=1)oldUpper=oldLower=null;
                    invalidate();
                });
                change.start();
            }
            this.accent=accent;
            gradients(getWidth(),getHeight());
            invalidate();
        }
        @Override protected void onSizeChanged(int w,int h,int oldW,int oldH){gradients(w,h);}
        private void gradients(int w,int h) {
            if(w<1||h<1)return;
            float r=Math.min(w*.84f,350*density);
            upper=new RadialGradient(w*.83f,-16*density,r,alpha(accent,colors.night?33:119),alpha(accent,0),Shader.TileMode.CLAMP);
            lower=new RadialGradient(w*.23f,h+12*density,r*.85f,alpha(accent,colors.night?22:103),alpha(accent,0),Shader.TileMode.CLAMP);
            edge=new RadialGradient(w*.91f,h-20*density,r*.71f,colors.night?0x15ffda72:0x50ffda72,0x00ffda72,Shader.TileMode.CLAMP);
        }
        @Override protected void onDraw(Canvas c) {
            c.drawColor(colors.paper);
            if(oldUpper!=null){
                paint.setAlpha(Math.round((1-mix)*255));
                paint.setShader(oldUpper);c.drawPaint(paint);
                paint.setShader(oldLower);c.drawPaint(paint);
            }
            paint.setAlpha(Math.round(mix*255));
            paint.setShader(upper); c.drawPaint(paint);
            paint.setShader(lower); c.drawPaint(paint);
            paint.setAlpha(255);
            paint.setShader(edge); c.drawPaint(paint);
        }
        @Override protected void onDetachedFromWindow(){
            settle();
            super.onDetachedFromWindow();
        }
    }

    /** The preview is real, high-contrast foil artwork behind the live controls. */
    @android.annotation.SuppressLint("ViewConstructor")
    static final class Swatch extends View {
        final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
        final Path star=new Path();
        final Path ribbon=new Path();
        private Shader foil;
        Swatch(Context context){super(context);setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);}
        @Override protected void onSizeChanged(int w,int h,int oldW,int oldH) {
            foil=new LinearGradient(0,h,w,0,new int[]{0xff79ddc1,0xffa3ead7,0xff8bc9f0,
                0xffbeb1f9,0xffffb49b,0xffffd760},null,Shader.TileMode.CLAMP);
            ribbon.rewind();ribbon.moveTo(-w*.1f,h*.71f);
            ribbon.cubicTo(w*.22f,-h*.8f,w*.46f,h*2,w*.85f,-h*.2f);
            ribbon.lineTo(w*.9f,-h*.2f);
            ribbon.cubicTo(w*.56f,h*2.21f,w*.27f,-h*.44f,-w*.1f,h*1.24f);ribbon.close();
        }
        @Override protected void onDraw(Canvas c){
            int w=getWidth(),h=getHeight();
            paint.setShader(foil);c.drawPaint(paint);paint.setShader(null);
            paint.setColor(0x77ffffff);c.drawPath(ribbon,paint);
            paint.setColor(0x572e87c9);c.drawCircle(w*.51f,h*.18f,h*.47f,paint);
            paint.setColor(0xaffaffea);c.drawPath(FoilArt.star(w*.62f,h*.58f,h*.37f,star),paint);
            paint.setColor(0x98ffffff);c.drawPath(FoilArt.star(w*.26f,h*.03f,h*.32f,star),paint);
            paint.setColor(0x99fff0aa);c.drawCircle(w*.88f,h*.87f,h*.4f,paint);
        }
    }
    static int alpha(int color,int a){return (color&0xffffff)|(a<<24);}

    void panel(View host,int radius,int color,Source source) {
        host.setBackground(new Pane(host, radius, color,source,false));
    }
    void control(View host,int radius,int color) {
        host.setBackground(new Pane(host,radius,color,ambient,true));
    }
    // Cheap translucent accents for list rows, chips and buttons on opaque paper.
    void finish(View host,int radius,int color) {
        host.setBackground(new Pane(host,radius,color,null,true));
    }

    private final class Pane extends Drawable {
        final View host;
        final float radius;
        final int color;
        final boolean control;
        final Source source;
        final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
        final RectF box=new RectF();
        final Path mask=new Path();
        final Matrix toLocal=new Matrix(), last=new Matrix(), paperToLocal=new Matrix();
        RenderNode sample,previous;
        Level recordingLevel,previousLevel;
        int previousTint;
        Shader shine, rim;
        int opacity=255;
        Pane(View host,int radius,int color,Source source,boolean control){
            this.host=host;this.radius=radius*density;this.color=colors.surface(color);
            this.source=source;this.control=control;
            if(source!=null)live.add(this);
        }
        @Override public void getOutline(Outline out) {
            out.setRoundRect(getBounds(),radius);out.setAlpha(.55f);
        }
        @Override protected void onBoundsChange(Rect bounds) {
            box.set(bounds);
            float line=Math.max(1,.72f*density);
            box.inset(line/2,line/2);
            mask.rewind();mask.addRoundRect(box,radius,radius,Path.Direction.CW);
            recordingLevel=null;
            previous=null;
            if(bounds.isEmpty())return;
            float y=box.top+Math.max(1,box.height());
            shine=new LinearGradient(0,box.top,0,y,control?0x29ffffff:0x4cffffff,0x00ffffff,Shader.TileMode.CLAMP);
            rim=new LinearGradient(0,box.top,0,y,new int[]{0xe5ffffff,0x80ffffff,0x20133930},
                    new float[]{0,.45f,1},Shader.TileMode.CLAMP);
        }
        private void relative(Source from,Matrix matrix) {
            matrix.reset();
            from.transformMatrixToGlobal(matrix);
            host.transformMatrixToLocal(matrix);
        }
        void retainSample(){
            if(sample==null || !sample.hasDisplayList() || recordingLevel==null || !host.isShown())return;
            // An interrupted change reuses the nearest filter and the exact current tint.
            // Bound the cache at two samples, even during a sequence of rapid taps.
            previousTint=previous==null?recordingLevel.tint:
                    Math.round(previousTint*(1-blend)+recordingLevel.tint*blend);
            if(previous==null || blend>=.5f){previous=sample;previousLevel=recordingLevel;}
            sample=null;recordingLevel=null;
        }
        private void drawSample(Canvas c,RenderNode node,Level style,float alpha){
            float scale=style.resolution;
            int pad=(int)Math.ceil(style.blur*density*scale*1.6f);
            node.setAlpha(alpha);
            c.save();c.scale(1/scale,1/scale);c.translate(-pad,-pad);
            c.drawRenderNode(node);c.restore();
        }
        private boolean blur(Canvas canvas) {
            if(source==null || !canvas.isHardwareAccelerated() || !source.pixels.hasDisplayList())return false;
            if(sample==null)sample=new RenderNode("Frosted pane");
            relative(source,toLocal);
            float scale=level.resolution;
            float blur=level.blur*density;
            int pad=(int)Math.ceil(blur*scale*1.6f);
            if(recordingLevel!=level || !toLocal.equals(last) || !sample.hasDisplayList()) {
                int width=(int)Math.ceil(getBounds().width()*scale)+2*pad;
                int height=(int)Math.ceil(getBounds().height()*scale)+2*pad;
                sample.setPosition(0,0,width,height);
                if(recordingLevel!=level)sample.setRenderEffect(RenderEffect.createBlurEffect(
                        blur*scale,blur*scale,Shader.TileMode.CLAMP));
                RecordingCanvas c=sample.beginRecording();
                try {
                    c.translate(pad,pad);c.scale(scale,scale);
                    c.drawColor(colors.paper);
                    // The nav sees both the paper and the scrolling content. It cannot see itself.
                    if(source!=ambient && ambient!=null && ambient.pixels.hasDisplayList()){
                        relative(ambient,paperToLocal);
                        c.save();c.concat(paperToLocal);c.drawRenderNode(ambient.pixels);c.restore();
                    }
                    c.concat(toLocal);c.drawRenderNode(source.pixels);
                } finally {sample.endRecording();}
                last.set(toLocal);recordingLevel=level;
            }
            canvas.save();canvas.clipPath(mask);
            if(previous!=null)drawSample(canvas,previous,previousLevel,1);
            drawSample(canvas,sample,level,previous==null?1:blend);
            canvas.restore();
            return true;
        }
        @Override public void draw(Canvas canvas) {
            if(box.isEmpty())return;
            boolean sampled=blur(canvas);
            boolean dark=colors.night || color==INK || color==TEAL;
            int tint=previous==null?level.tint:Math.round(previousTint*(1-blend)+level.tint*blend);
            int a=source==null?245:sampled?tint:Math.min(248,tint+74);
            if(control) a=Math.max(a,dark?242:color==WHITE?175:206);
            else if(colors.night)a=Math.max(212,a);
            paint.setStyle(Paint.Style.FILL);paint.setShader(null);
            paint.setColor(alpha(color,a*opacity/255));
            canvas.drawRoundRect(box,radius,radius,paint);
            paint.setShader(shine);paint.setAlpha(dark?opacity/3:opacity);
            canvas.drawRoundRect(box,radius,radius,paint);
            paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(Math.max(1,.72f*density));
            paint.setShader(rim);paint.setAlpha(dark?opacity/3:opacity);
            canvas.drawRoundRect(box,radius,radius,paint);
            paint.setShader(null);
        }
        @Override public void setAlpha(int value){opacity=value;invalidateSelf();}
        @Override public void setColorFilter(ColorFilter filter){paint.setColorFilter(filter);invalidateSelf();}
        @Override public int getOpacity(){return PixelFormat.TRANSLUCENT;}
    }
}
