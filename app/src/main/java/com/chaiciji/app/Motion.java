package com.chaiciji.app;

import android.animation.ValueAnimator;
import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.os.SystemClock;
import android.view.*;
import android.view.animation.PathInterpolator;
import android.widget.FrameLayout;
import android.widget.TextView;
import androidx.core.view.OneShotPreDrawListener;

/** Motion timing and transient interaction feedback. Never takes over a touch stream. */
final class Motion {
    static final PathInterpolator EASE=new PathInterpolator(.2f,.75f,.21f,1);
    static final PathInterpolator EXIT=new PathInterpolator(.33f,.08f,.36f,1);
    static final PathInterpolator SETTLE=new PathInterpolator(.22f,1.24f,.39f,1);
    static final PathInterpolator TRAVEL=new PathInterpolator(.22f,.66f,.18f,1);
    static final int PRESS=78, RELEASE=196, QUICK=165, SWAP=212, TAB=252, PAGE=288, PAPER=345;
    private Motion(){}

    static void rest(View target){
        target.animate().cancel();
        target.setAlpha(1);
        target.setTranslationX(0);target.setTranslationY(0);
        target.setScaleX(1);target.setScaleY(1);
    }

    /** Run layout once, then visually carry an existing row from its previous position. */
    static void follow(Ui u,View view){
        if(u.glass.reduced() || !view.isLaidOut() || view.getHeight()==0)return;
        float y=view.getY();
        OneShotPreDrawListener.add(view,()->{
            float delta=y-view.getTop();
            if(Math.abs(delta)<1 || u.glass.reduced())return;
            view.animate().cancel();
            view.setAlpha(1);
            view.setTranslationY(Math.max(-u.dp(38),Math.min(u.dp(38),delta)));
            view.animate().translationY(0).setStartDelay(0).setDuration(SWAP).setInterpolator(TRAVEL).start();
        });
    }

    /** Update semantics immediately. Repeated updates never blink the label off. */
    static void text(Ui u,TextView label,CharSequence value){
        if(value.toString().contentEquals(label.getText()))return;
        boolean visible=label.isLaidOut() && label.isAttachedToWindow() && !u.glass.reduced();
        label.animate().cancel();
        label.setText(value);
        if(!visible){label.setAlpha(1);label.setTranslationY(0);return;}
        label.setAlpha(.52f);label.setTranslationY(u.dp(4));
        label.animate().alpha(1).translationY(0).setStartDelay(0).setDuration(QUICK).setInterpolator(EASE).start();
    }

    static void enter(Ui u,View target,float dx,float dy,int duration,int delay){
        target.animate().cancel();
        if(u.glass.reduced()) {
            target.setAlpha(1);target.setTranslationX(0);target.setTranslationY(0);return;
        }
        target.setAlpha(0);target.setTranslationX(u.dp(dx));target.setTranslationY(u.dp(dy));
        target.animate().alpha(1).translationX(0).translationY(0).setStartDelay(delay)
                .setDuration(duration).setInterpolator(EASE).start();
    }

    /** One interactive child. A replaced child can only draw, never receive a second tap. */
    @android.annotation.SuppressLint("ViewConstructor")
    static final class Slot extends FrameLayout {
        private final Ui u;
        private View leaving;
        Slot(Ui ui){
            super(ui.ctx);u=ui;
            setClipChildren(false);
        }
        void show(View next,int height,int dx,int dy){
            View old=getChildAt(0);
            boolean move=old!=null && old.isLaidOut() && isAttachedToWindow() && !u.glass.reduced();
            discard();
            if(old!=null){
                old.animate().cancel();
                old.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
                removeView(old);
            }
            addView(next,new LayoutParams(Ui.MATCH,height,Gravity.CENTER));
            if(!move)return;
            leaving=old;
            getOverlay().add(old);
            old.animate().alpha(0).translationX(-u.dp(dx)*.58f).translationY(-u.dp(dy)*.58f)
                    .setStartDelay(0).setDuration(132).setInterpolator(EXIT)
                    .withEndAction(()->{if(leaving==old)discard();}).start();
            enter(u,next,dx,dy,SWAP-48,48);
        }
        private void discard(){
            if(leaving==null)return;
            leaving.animate().cancel();getOverlay().remove(leaving);leaving=null;
        }
        @Override protected void onDetachedFromWindow(){
            discard();
            if(getChildCount()>0)rest(getChildAt(0));
            super.onDetachedFromWindow();
        }
    }


    static void bind(Ui ui,View host,int radius,View face) {
        Press feedback=new Press(ui,host,radius,face);
        host.setForeground(feedback);
        host.setOnTouchListener(feedback);
        host.addOnAttachStateChangeListener(feedback);
    }
    static void reset(View view) {
        if(view.getForeground() instanceof Press)((Press)view.getForeground()).clear();
    }

    static void settleTree(View view){
        if(view instanceof Slot)((Slot)view).discard();
        if(view instanceof CollectionMeter)((CollectionMeter)view).settle();
        if(view instanceof ChoiceBar)((ChoiceBar)view).settle();
        if(view instanceof android.widget.Switch)view.jumpDrawablesToCurrentState();
        reset(view);
        if(view.getAlpha()<1 || view.getTranslationX()!=0 || view.getTranslationY()!=0){
            float alpha=view.getAlpha();
            rest(view);
            if(!view.isEnabled() && alpha==.65f)view.setAlpha(alpha);
        }
        if(view instanceof ViewGroup){
            ViewGroup group=(ViewGroup)view;
            for(int i=0;i<group.getChildCount();i++)settleTree(group.getChildAt(i));
        }
    }

    /** Draw in the parent's canvas so the rotating hardware-cached card stays intact. */
    static final class FoilSweep {
        final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
        final Path clip=new Path();
        final int radius;
        int width,height;
        float position=-1;
        FoilSweep(Ui u,int tier) {
            radius=u.dp(26);
            int color=Ui.GLOW[tier];
            paint.setShader(new LinearGradient(-1,0,1,0,new int[]{
                    Glass.alpha(color,0),Glass.alpha(color,40),0x73ffffff,0x28ffffff,0x00ffffff},
                    new float[]{0,.28f,.45f,.67f,1},Shader.TileMode.CLAMP));
        }
        void progress(View scene,float t){
            float next=t>=.61f && t<.97f?(t-.61f)/.36f:-1;
            if(next!=position){position=next;scene.invalidate();}
        }
        void draw(Canvas c,View shell) {
            if(position<0)return;
            if(width!=shell.getWidth() || height!=shell.getHeight()){
                width=shell.getWidth();height=shell.getHeight();
                clip.rewind();clip.addRoundRect(0,0,width,height,radius,radius,Path.Direction.CW);
            }
            c.save();c.translate(shell.getLeft(),shell.getTop());c.concat(shell.getMatrix());
            c.clipPath(clip);
            c.translate(width*(-.32f+1.64f*position)+height*.20f*position,0);
            c.skew(-.20f,0);c.scale(.26f*width,1);
            c.drawRect(-1,0,1,height,paint);
            c.restore();
        }
    }

    /** Only the exposed edges of face-down cards peek out beneath a five-card draw. */
    static final class Deck {
        final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
        final int count;
        final float d;
        Deck(Ui u,int remaining){count=Math.min(remaining,2);d=u.density;}
        void edges(Canvas c,View card,float visibility){
            if(count<1 || visibility<=0)return;
            float r=26*d;
            for(int i=count;i>0;i--){
                float dx=i*d*4*visibility,dy=i*d*3.5f*visibility;
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(Glass.alpha(i==2?Ui.INK:Ui.MINT,Math.round(visibility*228)));
                c.drawRoundRect(card.getLeft()+dx,card.getTop()+dy,card.getRight()+dx,card.getBottom()+dy,r,r,paint);
                paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(d*1.35f);
                paint.setColor(Glass.alpha(Ui.INK,Math.round(visibility*202)));
                c.drawRoundRect(card.getLeft()+dx,card.getTop()+dy,card.getRight()+dx,card.getBottom()+dy,r,r,paint);
            }
        }
    }

    // Premultiplied, soft contacts. Scale a unit shader rather than allocating per frame.
    static final class Light {
        private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Shader gradient=new RadialGradient(0,0,1,
                new int[]{0xedffffff,0x99f5fffe,0x566ce5c7,0x00abfaf4},
                new float[]{0,.17f,.52f,1},Shader.TileMode.CLAMP);
        private float x,y;
        private long start=-1,released=-1;
        void flash(float x,float y) {start=SystemClock.uptimeMillis();released=-1;move(x,y);}
        void move(float x,float y) {this.x=x;this.y=y;}
        void release(){if(active())released=SystemClock.uptimeMillis();}
        void stop(){start=-1;}
        boolean active(){return start>=0;}
        boolean draw(Canvas c,float radius) {
            if(start<0)return false;
            long now=SystemClock.uptimeMillis();
            float release=released<0?0:(now-released)/(float)RELEASE;
            if(release>=1){stop();return false;}
            float remain=Math.max(0,1-(now-start)/280f);
            float size=radius*(.89f-.42f*remain*remain*remain+.11f*release);
            p.setShader(gradient);p.setAlpha(Math.round((40+175*remain*remain)*(1-release)));
            c.save();c.translate(x,y);c.scale(size,size);
            c.drawCircle(0,0,1,p);c.restore();
            return remain>0 || released>=0;
        }
    }

    private static final class Press extends Drawable implements View.OnTouchListener,
            View.OnAttachStateChangeListener {
        final View host,face;
        final Ui u;
        final float radius;
        final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        final Path outline=new Path();
        final RectF bounds=new RectF();
        final Light light=new Light();
        final int slop;
        float depth;
        int pointer=-1;
        boolean down;
        ValueAnimator pressure;
        Press(Ui ui,View host,int r,View face) {
            u=ui;this.host=host;this.face=face;radius=u.dp(r);
            slop=ViewConfiguration.get(host.getContext()).getScaledTouchSlop();
        }
        @Override protected void onBoundsChange(Rect b) {
            bounds.set(b);
            outline.rewind();outline.addRoundRect(bounds,radius,radius,Path.Direction.CW);
        }
        @Override public boolean isStateful(){return true;}
        @Override protected boolean onStateChange(int[] state) {
            if(!host.isEnabled())clear();
            else if(pointer<0)press(host.isPressed());
            return true;
        }
        // Observer only. Returning false leaves performClick and accessibility to the original View.
        @android.annotation.SuppressLint("ClickableViewAccessibility")
        @Override public boolean onTouch(View view,MotionEvent event) {
            if(!host.isEnabled()){clear();return false;}
            int action=event.getActionMasked();
            if(action==MotionEvent.ACTION_DOWN) {
                pointer=event.getPointerId(0);
                if(!u.glass.reduced() && !down && depth==0){
                    host.setPivotX(host.getWidth()*.41f+event.getX()*.18f);
                    host.setPivotY(host.getHeight()*.41f+event.getY()*.18f);
                }
                if(u.glass.light()&&!u.glass.reduced())light.flash(event.getX(),event.getY());
                press(true);invalidateSelf();
            } else if(action==MotionEvent.ACTION_MOVE && pointer>=0) {
                int i=event.findPointerIndex(pointer);
                if(i<0) {cancel();return false;}
                float x=event.getX(i),y=event.getY(i);
                if(x < -slop || y < -slop || x>view.getWidth()+slop || y>view.getHeight()+slop)cancel();
                else if(light.active()){light.move(x,y);invalidateSelf();}
            } else if(action==MotionEvent.ACTION_CANCEL ||
                    action==MotionEvent.ACTION_POINTER_UP && event.getPointerId(event.getActionIndex())==pointer) {
                cancel();
            } else if(action==MotionEvent.ACTION_UP) {
                pointer=-1;light.release();press(false);invalidateSelf();
            }
            // Native View, Switch and scrolling parents retain click, drag and cancellation.
            return false;
        }
        private void cancel(){pointer=-1;light.stop();press(false);invalidateSelf();}
        private void press(boolean value) {
            if(down==value)return;
            down=value;
            if(pressure!=null)pressure.cancel();
            if(u.glass.reduced() || !host.isAttachedToWindow()) {
                depth=value?1:0;invalidateSelf();return;
            }
            if(value && depth==0)apply(.12f);
            pressure=ValueAnimator.ofFloat(depth,value?1:0);
            pressure.setDuration(value?PRESS:RELEASE);
            pressure.setInterpolator(value?EASE:SETTLE);
            pressure.addUpdateListener(a->apply((float)a.getAnimatedValue()));
            pressure.start();
        }
        private void apply(float fraction) {
            depth=fraction;
            float compression=Math.min(.037f,u.dp(4)/(float)Math.max(1,host.getWidth()));
            float scale=1-compression*fraction;
            host.setScaleX(scale);host.setScaleY(scale);
            if(face!=null)face.setTranslationY(fraction*u.dp(4));
            invalidateSelf();
        }
        void clear() {
            if(pressure!=null){pressure.cancel();pressure=null;}
            pointer=-1;down=false;light.stop();apply(0);
        }
        @Override public void draw(Canvas canvas) {
            if(!host.isEnabled())return;
            if(depth>0) {
                p.setStyle(Paint.Style.FILL);
                p.setColor(Glass.alpha(Ui.INK,(int)(depth*28)));
                canvas.drawRoundRect(bounds,radius,radius,p);
            }
            canvas.save();canvas.clipPath(outline);
            if(light.draw(canvas,Math.min(u.dp(93),Math.max(bounds.width(),bounds.height())*.8f)))
                host.postInvalidateOnAnimation();
            if(host.isFocused() && !host.isInTouchMode()) {
                p.setColor(Ui.TEAL);p.setStrokeWidth(u.dp(4));p.setStyle(Paint.Style.STROKE);
                canvas.drawRoundRect(bounds,radius,radius,p);
            }
            canvas.restore();
        }
        @Override public void onViewAttachedToWindow(View v){}
        @Override public void onViewDetachedFromWindow(View v){clear();}
        @Override public void setAlpha(int value){}
        @Override public void setColorFilter(ColorFilter filter){}
        @Override public int getOpacity(){return PixelFormat.TRANSLUCENT;}
    }
}
