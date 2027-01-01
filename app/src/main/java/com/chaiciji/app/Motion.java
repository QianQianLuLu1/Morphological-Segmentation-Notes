package com.chaiciji.app;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.TimeInterpolator;
import android.animation.ValueAnimator;
import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.SystemClock;
import android.view.*;
import android.view.animation.PathInterpolator;
import android.widget.FrameLayout;
import android.widget.TextView;
import java.util.EnumMap;
import java.util.ArrayList;
import androidx.core.view.OneShotPreDrawListener;
import androidx.dynamicanimation.animation.FloatValueHolder;
import androidx.dynamicanimation.animation.SpringAnimation;
import androidx.dynamicanimation.animation.SpringForce;

/** Motion timing and transient interaction feedback. Never takes over a touch stream. */
final class Motion {
    static final PathInterpolator EASE=new PathInterpolator(.2f,.75f,.21f,1);
    static final PathInterpolator EXIT=new PathInterpolator(.33f,.08f,.36f,1);
    static final PathInterpolator SETTLE=new PathInterpolator(.22f,1.24f,.39f,1);
    static final PathInterpolator TRAVEL=new PathInterpolator(.22f,.66f,.18f,1);
    static final int RELEASE=194, QUICK=MotionSpec.FEEDBACK_MS, SWAP=MotionSpec.CONTENT_MS,
            TAB=MotionSpec.TAB_MS, PAGE=MotionSpec.PAGE_MS, PAPER=MotionSpec.REVEAL_MS;
    private Motion(){}

    interface Frame { void draw(float t); }

    /** One spring per moving scalar. A second target keeps the current velocity. */
    static final class Spring {
        private final Frame apply;
        private SpringAnimation spring;
        Spring(Frame apply){this.apply=apply;}
        void to(Ui u,float current,float target,float stiffness,float damping){
            if(spring==null){
                spring=new SpringAnimation(new FloatValueHolder(),target);
                spring.setMinimumVisibleChange(.001f);
                spring.addUpdateListener((a,x,v)->apply.draw(x));
            }
            if(!spring.isRunning())spring.setStartValue(current).setStartVelocity(0);
            // DynamicAnimation reads the platform's duration scale from API 33 onward.
            if(android.os.Build.VERSION.SDK_INT<33)stiffness=MotionSpec.stiffness(stiffness,u.glass.durationScale);
            SpringForce force=spring.getSpring();
            force.setStiffness(stiffness).setDampingRatio(damping);
            spring.animateToFinalPosition(target);
        }
        void stop(){if(spring!=null)spring.cancel();}
    }

    // Only the owner knows its end state (a disabled key may be at 25% opacity).
    // A keyed tag leaves the stable IDs used by PaperFlight and scrolling intact.
    private static final class Effects {
        final EnumMap<MotionSpec.Channel,Effect> values=new EnumMap<>(MotionSpec.Channel.class);
    }
    private static Effects effects(View view,boolean create){
        Effects values=(Effects)view.getTag(R.id.motion_effects);
        if(values==null && create){values=new Effects();view.setTag(R.id.motion_effects,values);}
        return values;
    }
    private static boolean hasEffect(View view){
        Effects values=effects(view,false);
        return values!=null && !values.values.isEmpty();
    }
    private static final class Effect extends AnimatorListenerAdapter implements View.OnAttachStateChangeListener {
        final View owner;
        final ValueAnimator clock=ValueAnimator.ofFloat(0,1);
        final MotionSpec.Channel channel;
        final Runnable done;
        boolean cancelled;
        Effect(View view,MotionSpec.Channel channel,Frame frame,int ms,int delay,TimeInterpolator curve,Runnable done){
            owner=view;
            this.channel=channel;
            this.done=done;
            effects(owner,true).values.put(channel,this);
            owner.addOnAttachStateChangeListener(this);
            clock.setInterpolator(curve);
            clock.setStartDelay(delay);clock.setDuration(ms);
            clock.addUpdateListener(a->frame.draw(a.getAnimatedFraction()));
            clock.addListener(this);
            frame.draw(0);
            clock.start();
        }
        @Override public void onAnimationEnd(Animator a){
            Effects values=effects(owner,false);
            if(values!=null && values.values.get(channel)==this){
                values.values.remove(channel);
                if(values.values.isEmpty())owner.setTag(R.id.motion_effects,null);
            }
            owner.removeOnAttachStateChangeListener(this);
            if(!cancelled && done!=null)done.run();
        }
        @Override public void onAnimationCancel(Animator a){cancelled=true;}
        @Override public void onViewAttachedToWindow(View v){}
        @Override public void onViewDetachedFromWindow(View v){clock.end();}
    }
    private static void stop(View v,MotionSpec.Channel channel,boolean finish){
        Effects values=effects(v,false);
        Effect effect=values==null?null:values.values.get(channel);
        if(effect!=null){
            if(finish)effect.clock.end();else effect.clock.cancel();
        }
    }
    private static void stopAll(View view,boolean finish){
        Effects values=effects(view,false);
        if(values==null)return;
        for(Effect effect:new ArrayList<>(values.values.values())){
            if(finish)effect.clock.end();else effect.clock.cancel();
        }
    }
    static void finishEffect(View view){stopAll(view,true);}

    // An overlay can still be attached when a posted click or speech callback arrives.
    static void retire(View view){
        view.setTag(R.id.motion_retired,Boolean.TRUE);
        view.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        stopAll(view,false);
        view.animate().cancel();
    }
    // A null page also admits independently hosted controls such as dialog buttons.
    static boolean active(View view,View page){
        for(View child=view;child!=null;child=child.getParent() instanceof View p?p:null){
            if(child.getTag(R.id.motion_retired)!=null)return false;
            if(child==page)return true;
        }
        return page==null;
    }
    static void tween(Ui u,View owner,int ms,int delay,TimeInterpolator curve,Frame frame){
        tween(u,owner,MotionSpec.Channel.CONTENT,ms,delay,curve,null,frame);
    }
    /** A cancellable visual effect with an optional completion callback. */
    static void tween(Ui u,View owner,int ms,int delay,TimeInterpolator curve,Runnable done,Frame frame){
        tween(u,owner,MotionSpec.Channel.CONTENT,ms,delay,curve,done,frame);
    }
    static void tween(Ui u,View owner,MotionSpec.Channel channel,int ms,int delay,
                      TimeInterpolator curve,Frame frame){
        tween(u,owner,channel,ms,delay,curve,null,frame);
    }
    static void tween(Ui u,View owner,MotionSpec.Channel channel,int ms,int delay,
                      TimeInterpolator curve,Runnable done,Frame frame){
        stop(owner,channel,false);
        if(u.glass.reduced()){frame.draw(1);if(done!=null)done.run();return;}
        new Effect(owner,channel,frame,ms,delay,curve,done);
    }

    /** Fade and translate one surface while keeping visibility and cleanup atomic. */
    static void surface(Ui u,View view,boolean show,boolean rail,Runnable done){
        boolean visible=view.getVisibility()==View.VISIBLE;
        if(show){
            view.setVisibility(View.VISIBLE);
            if(!visible){view.setAlpha(0);view.setTranslationX(rail?-u.dp(12):0);view.setTranslationY(rail?0:u.dp(12));}
            float alpha=view.getAlpha(),x=view.getTranslationX(),y=view.getTranslationY();
            tween(u,view,MotionSpec.Channel.SURFACE,MotionSpec.TAB_MS,0,TRAVEL,done,t->{
                view.setAlpha(alpha+(1-alpha)*t);
                view.setTranslationX(x*(1-t));view.setTranslationY(y*(1-t));
            });
        }else if(!visible){view.setVisibility(View.GONE);if(done!=null)done.run();}
        else{
            float alpha=view.getAlpha(),x=view.getTranslationX(),y=view.getTranslationY();
            tween(u,view,MotionSpec.Channel.SURFACE,MotionSpec.EXIT_MS,0,EXIT,()->{view.setVisibility(View.GONE);if(done!=null)done.run();},t->{
                view.setAlpha(alpha*(1-t));
                view.setTranslationX(x+(rail?-u.dp(10):0)*t);
                view.setTranslationY(y+(rail?0:u.dp(10))*t);
            });
        }
    }
    static void rotate(Ui u,View arrow,boolean expanded){
        float start=arrow.getRotation(),to=expanded?180:0;
        if(!arrow.isAttachedToWindow()){stopAll(arrow,false);arrow.setRotation(to);return;}
        tween(u,arrow,expanded?SWAP:RELEASE,0,TRAVEL,t->arrow.setRotation(start+(to-start)*t));
    }
    /** A one-shot confirmation on a small icon, never on the text beside it. */
    static void mark(Ui u,View icon,int delay){
        tween(u,icon,300,delay,SETTLE,t->{
            float scale=.78f+.22f*t;
            icon.setScaleX(scale);icon.setScaleY(scale);
            icon.setRotation(-8*(1-t));icon.setAlpha(.62f+.38f*Math.min(1,t));
        });
    }
    static void picker(Ui u,android.app.Dialog picker){
        picker.getWindow().setWindowAnimations(u.glass.reduced()?0:R.style.DialogMotion);
        picker.setOnDismissListener(d->{if(u.modal==picker)u.modal=null;});
        u.modal=picker;
        picker.show();
    }
    static void enabled(Ui u,View view,boolean enabled,float dim){
        float start=view.getAlpha(),goal=enabled?1:dim;
        boolean changed=enabled!=view.isEnabled();
        view.setEnabled(enabled);
        if(!view.isLaidOut() || u.glass.reduced()){
            stopAll(view,true);view.setAlpha(goal);
        }else if(changed){
            stopAll(view,true);
            tween(u,view,QUICK,0,EASE,t->view.setAlpha(start+(goal-start)*t));
        }
    }
    static void filter(Ui u,TextView view,boolean selected,String label){
        int fill=selected?Ui.TEAL:Ui.AQUA,ink=u.colors.foreground(selected?Ui.WHITE:Ui.TEAL);
        boolean change=view.isSelected()!=selected && view.isLaidOut() && !u.glass.reduced();
        view.setSelected(selected);
        if(!change || !(view.getBackground() instanceof GradientDrawable shape) || shape.getColor()==null){
            if(label!=null)text(u,view,label);
            if(change || !view.isLaidOut() || view.getBackground()==null || u.glass.reduced()){
                stopAll(view,true);
                view.setTextColor(ink);view.setBackground(u.shape(fill,14));
            }
            return;
        }
        if(label!=null)view.setText(label);
        int start=view.getCurrentTextColor(),end=u.colors.surface(fill);
        int old=shape.getColor().getDefaultColor();
        stopAll(view,true);
        tween(u,view,QUICK,0,EASE,t->{
            shape.setColor(androidx.core.graphics.ColorUtils.blendARGB(old,end,t));
            view.setTextColor(androidx.core.graphics.ColorUtils.blendARGB(start,ink,t));
        });
    }

    static void rest(View target){
        stopAll(target,true);
        target.animate().cancel();
        target.setAlpha(1);
        target.setTranslationX(0);target.setTranslationY(0);
        target.setScaleX(1);target.setScaleY(1);
    }

    /** Run layout once, then visually carry an existing row from its previous position. */
    static void followBelow(Ui u,View panel){
        if(!panel.isLaidOut() || u.glass.reduced() || !(panel.getParent() instanceof ViewGroup stack))return;
        for(int i=stack.indexOfChild(panel)+1;i<stack.getChildCount();i++){
            View row=stack.getChildAt(i);
            if(row.isShown() && !(row instanceof android.widget.Space))follow(u,row);
        }
    }
    static void follow(Ui u,View view){
        if(u.glass.reduced() || !view.isLaidOut() || view.getHeight()==0)return;
        float y=view.getY();
        OneShotPreDrawListener.add(view,()->{
            if(view.getParent() instanceof View parent && parent.getTag(R.id.motion_layout)!=null)return;
            float delta=y-view.getTop();
            if(Math.abs(delta)<1 || u.glass.reduced())return;
            float travel=Math.max(-u.dp(54),Math.min(u.dp(54),delta)),alpha=view.getAlpha();
            tween(u,view,SWAP,0,TRAVEL,t->{
                view.setAlpha(alpha+(1-alpha)*t);
                view.setTranslationY(travel*(1-t));
            });
        });
    }

    /** Update semantics immediately. Repeated updates never blink the label off. */
    static void text(Ui u,TextView label,CharSequence value){
        if(value.toString().contentEquals(label.getText()))return;
        boolean visible=label.isLaidOut() && label.isAttachedToWindow() && !u.glass.reduced();
        float opacity=label.getAlpha(),offset=label.getTranslationY();
        boolean moving=hasEffect(label);
        stopAll(label,true);
        label.setText(value);
        if(!visible || !label.isEnabled())return;
        float alpha=moving?Math.max(.65f,opacity):.64f;
        float dy=moving?offset:u.dp(3);
        tween(u,label,QUICK,0,EASE,t->{
            label.setAlpha(alpha+(1-alpha)*t);label.setTranslationY(dy*(1-t));
        });
    }

    static void enter(Ui u,View target,float dx,float dy,int duration,int delay){
        target.animate().cancel();
        int x=u.dp(dx),y=u.dp(dy);
        tween(u,target,duration,delay,EASE,t->{
            target.setAlpha(Math.min(1,t*1.16f));
            target.setTranslationX(x*(1-t));target.setTranslationY(y*(1-t));
        });
    }

    /** One interactive child. A replaced child can only draw, never receive a second tap. */
    @android.annotation.SuppressLint("ViewConstructor")
    static class Slot extends FrameLayout {
        private final Ui u;
        private View leaving;
        Slot(Ui ui){
            super(ui.ctx);u=ui;
            setClipChildren(false);
        }
        void show(View next,int height,int dx,int dy){
            View old=getChildAt(0);
            boolean move=old!=null && isAttachedToWindow() && !u.glass.reduced();
            boolean take=move && old.isLaidOut() && (leaving==null || old.getAlpha()>=leaving.getAlpha());
            boolean focus=old!=null && old.hasFocus() && !old.isInTouchMode();
            if(take || !move)discard();
            if(old!=null){
                retire(old);
                removeView(old);
            }
            addView(next,new LayoutParams(Ui.MATCH,height,Gravity.CENTER));
            if(focus && !next.hasFocus())next.requestFocus(View.FOCUS_FORWARD);
            if(take){
                leaving=old;
                getOverlay().add(old);
            }
            if(leaving==null)return;
            View exit=leaving;
            exit.animate().cancel();
            float startAlpha=exit.getAlpha(),startX=exit.getTranslationX(),startY=exit.getTranslationY();
            float endX=startX-u.dp(dx)*.55f,endY=startY-u.dp(dy)*.55f;
            tween(u,exit,MotionSpec.Channel.CONTENT,MotionSpec.EXIT_MS,0,EXIT,
                    ()->{if(leaving==exit)discard();},t->{
                        exit.setAlpha(startAlpha*(1-t));
                        exit.setTranslationX(startX+(endX-startX)*t);
                        exit.setTranslationY(startY+(endY-startY)*t);
                    });
            int delay=exit.getAlpha()<.42f?0:38;
            enter(u,next,dx,dy,SWAP-delay,delay);
        }
        private void discard(){
            if(leaving==null)return;
            leaving.animate().cancel();
            if(leaving.getParent()!=null){
                try{getOverlay().remove(leaving);}
                catch(NullPointerException ignored){
                    // Rotation may detach the overlay between the parent check
                    // and removal. The outgoing surface is disposable.
                }
            }
            leaving=null;
        }
        @Override protected void onDetachedFromWindow(){
            discard();
            if(getChildCount()>0)rest(getChildAt(0));
            super.onDetachedFromWindow();
        }
    }


    static void bind(Ui ui,View host,int radius,View face) {
        if(host.getForeground() instanceof Press){
            Press prior=(Press)host.getForeground();
            prior.clear();
            host.removeOnAttachStateChangeListener(prior);
        }
        Press feedback=new Press(ui,host,radius,face);
        host.setForeground(feedback);
        host.setOnTouchListener(feedback);
        host.addOnAttachStateChangeListener(feedback);
    }
    static void reset(View view) {
        if(view.getForeground() instanceof Press)((Press)view.getForeground()).clear();
    }
    /** Animate a selection on the same rounded outline as the press, without changing padding. */
    static void outline(Ui u,View item,boolean selected,int color){
        if(item.isSelected()==selected)return;
        item.setSelected(selected);
        if(!(item.getForeground() instanceof Press press))return;
        float from=press.selection,to=selected?1:0;
        if(selected)press.border=u.colors.outline(color);
        if(!item.isLaidOut()){
            press.selection=to;press.invalidateSelf();return;
        }
        tween(u,item,QUICK,0,EASE,t->{
            press.selection=from+(to-from)*t;
            press.invalidateSelf();
        });
    }

    static void settleTree(View view){
        stopAll(view,true);
        Reflow.finish(view);
        if(view instanceof Slot)((Slot)view).discard();
        if(view instanceof CollectionMeter)((CollectionMeter)view).settle();
        if(view instanceof ChoiceBar)((ChoiceBar)view).settle();
        if(view instanceof android.widget.Switch)view.jumpDrawablesToCurrentState();
        reset(view);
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
                float f=MotionSpec.between(visibility,(i-1)*.17f,1);
                float dx=i*d*4*f,dy=i*d*3.5f*f;
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(Glass.alpha(i==2?Ui.INK:Ui.MINT,Math.round(f*228)));
                c.drawRoundRect(card.getLeft()+dx,card.getTop()+dy,card.getRight()+dx,card.getBottom()+dy,r,r,paint);
                paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(d*1.35f);
                paint.setColor(Glass.alpha(Ui.INK,Math.round(f*202)));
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
        float depth,selection;
        int border;
        int pointer=-1;
        boolean down;
        final Spring pressure=new Spring(this::apply);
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
            if(u.glass.reduced() || !host.isAttachedToWindow()) {
                pressure.stop();
                depth=value?1:0;invalidateSelf();return;
            }
            if(value && depth==0)apply(.12f);
            pressure.to(u,depth,value?1:0,value?3400:1550,value?.94f:.80f);
        }
        private void apply(float fraction) {
            depth=fraction;
            float compression=MotionSpec.compression(host.getWidth()/u.density,host.getHeight()/u.density);
            float scale=1-compression*fraction;
            host.setScaleX(scale);host.setScaleY(scale);
            if(face!=null)face.setTranslationY(fraction*u.dp(4));
            invalidateSelf();
        }
        void clear() {
            pressure.stop();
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
            if(selection>0){
                p.setColor(Glass.alpha(border,Math.round(selection*255)));
                p.setStrokeWidth(u.dp(3.6f));p.setStyle(Paint.Style.STROKE);
                canvas.drawRoundRect(bounds,radius,radius,p);
            }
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
