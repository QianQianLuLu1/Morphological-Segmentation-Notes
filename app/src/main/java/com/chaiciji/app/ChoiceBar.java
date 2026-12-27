package com.chaiciji.app;

import android.animation.ValueAnimator;
import android.graphics.*;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.function.IntConsumer;

import static android.view.Gravity.CENTER;
import static com.chaiciji.app.Ui.*;

/** Segmented controls and navigation share a single, continuously moving selection. */
@android.annotation.SuppressLint("ViewConstructor")
final class ChoiceBar extends LinearLayout {
    private final Ui u;
    private final TextView[] labels;
    private final Icon[] icons;
    private final boolean rail,nav;
    private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect=new RectF();
    private int selection;
    private float position,extension;
    private ValueAnimator slide;
    private Glass.Source source;

    ChoiceBar(Ui ui,String[] names,int selected,IntConsumer pick,Glass.Source backdrop,boolean rail){
        super(ui.ctx);
        u=ui;nav=backdrop!=null;this.rail=rail;
        labels=new TextView[names.length];icons=new Icon[names.length];
        setOrientation(rail?VERTICAL:HORIZONTAL);
        setGravity(CENTER);
        setWillNotDraw(false);
        if(nav) {
            u.pad(this,rail?4:6,rail?8:5);
            backdrop(backdrop);
            setElevation(u.dp(6));
            setOutlineAmbientShadowColor(0x77416054);
            setOutlineSpotShadowColor(0x6740635a);
        } else {
            u.pad(this,4,4);
            u.glass.control(this,18,0xffdeece5);
        }
        for(int i=0;i<names.length;i++){
            int index=i;
            View item;
            if(nav) {
                LinearLayout cell=u.col();cell.setGravity(CENTER);
                icons[i]=u.icon(i+1,INK);
                u.add(cell,icons[i],22,22);u.gap(cell,3);
                labels[i]=u.fit(names[i],8,12,INK,true);
                u.add(cell,labels[i],MATCH,getResources().getConfiguration().fontScale>1.15f?25:18);
                item=cell;
            } else item=labels[i]=u.fit(names[i],10,14,INK,true);
            item.setContentDescription(names[i]);
            u.click(item,nav?25:14,()->{
                if(index==selection)return;
                // A tab change may be rejected while a store operation is pending.
                if(!nav)select(index,true);
                pick.accept(index);
                if(selection==index && isAttachedToWindow())u.pageFeedback(HapticPolicy.Cue.SELECT);
            });
            if(rail)u.add(this,item,MATCH,0,1);else u.add(this,item,0,MATCH,1);
        }
        select(selected,false);
    }
    void backdrop(Glass.Source next) {
        if(source==next)return;
        source=next;
        u.glass.panel(this,32,WHITE,source);
    }
    void select(int index,boolean animate){
        if(slide!=null)slide.cancel();
        boolean move=animate && isLaidOut() && !u.glass.reduced();
        selection=index;
        float begin=position,stretch=extension;
        int[] initial=new int[labels.length];
        for(int i=0;i<labels.length;i++){
            initial[i]=labels[i].getCurrentTextColor();
            labels[i].setTypeface(i==index?BOLD:MEDIUM);
            getChildAt(i).setSelected(i==index);
        }
        if(!move){settle();return;}
        slide=ValueAnimator.ofFloat(0,1);
        slide.setDuration(nav?Motion.TAB:Motion.SWAP);slide.setInterpolator(Motion.TRAVEL);
        slide.addUpdateListener(v->{
            float f=(float)v.getAnimatedValue();
            position=begin+(index-begin)*f;
            // Stretch along the direction of movement, not across the label.
            extension=stretch*(1-f)+Math.min(1,Math.abs(index-begin))*4*f*(1-f);
            for(int i=0;i<labels.length;i++){
                tint(i,androidx.core.graphics.ColorUtils.blendARGB(initial[i],labelColor(i),f));
                if(nav){
                    float lift=i==index?extension:0;
                    icons[i].setTranslationY(-u.dp(2)*lift);
                    icons[i].setScaleX(1+.078f*lift);icons[i].setScaleY(1+.078f*lift);
                }
            }
            invalidate();
        });
        slide.start();
    }
    private int labelColor(int i){
        return u.colors.foreground(i==selection?INK:0xff50675f);
    }
    private void tint(int i,int color){
        if(labels[i].getCurrentTextColor()!=color)labels[i].setTextColor(color);
        if(nav && icons[i].color!=color){icons[i].color=color;icons[i].invalidate();}
    }
    void settle(){
        if(slide!=null){slide.cancel();slide=null;}
        position=selection;extension=0;
        for(int i=0;i<labels.length;i++){
            tint(i,labelColor(i));
            if(nav)Motion.rest(icons[i]);
        }
        invalidate();
    }
    void display(boolean show,boolean animate){
        boolean wasVisible=getVisibility()==VISIBLE;
        animate().cancel();
        setImportantForAccessibility(show?IMPORTANT_FOR_ACCESSIBILITY_AUTO:IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        for(int i=0;i<getChildCount();i++)getChildAt(i).setEnabled(show);
        if(!animate || u.glass.reduced() || !wasVisible && !show){
            setVisibility(show?VISIBLE:GONE);Motion.rest(this);return;
        }
        if(show){
            setVisibility(VISIBLE);
            if(!wasVisible){
                setAlpha(0);setTranslationX(rail?-u.dp(12):0);setTranslationY(rail?0:u.dp(12));
            }
            animate().alpha(1).translationX(0).translationY(0).setDuration(Motion.TAB)
                    .setStartDelay(0).setInterpolator(Motion.TRAVEL).start();
        }else{
            animate().alpha(0).translationX(rail?-u.dp(10):0).translationY(rail?0:u.dp(10))
                    .setDuration(120).setStartDelay(0).setInterpolator(Motion.EXIT)
                    .withEndAction(()->setVisibility(GONE)).start();
        }
    }
    @Override protected void onDraw(Canvas canvas){
        super.onDraw(canvas);
        int from=(int)position, to=Math.min(from+1,getChildCount()-1);
        float f=position-from;
        View a=getChildAt(from),b=getChildAt(to);
        rect.set(a.getLeft()+(b.getLeft()-a.getLeft())*f,a.getTop()+(b.getTop()-a.getTop())*f,
                a.getRight()+(b.getRight()-a.getRight())*f,a.getBottom()+(b.getBottom()-a.getBottom())*f);
        if(nav) {
            if(rail)rect.inset(0,Math.max(0,(rect.height()-u.dp(65))*.5f));
            else rect.inset(Math.max(1,(rect.width()-u.dp(86))*.5f),0);
        }
        float reach=u.dp(nav?6:4)*extension;
        if(rail)rect.inset(0,-reach);else rect.inset(-reach,0);
        float radius=u.dp(nav?27:14);
        p.setStyle(Paint.Style.FILL);
        p.setColor(0x10183e33);canvas.save();canvas.translate(0,u.density);
        canvas.drawRoundRect(rect,radius,radius,p);canvas.restore();
        p.setColor(u.colors.night?0xff236050:nav?0xdf99ead0:0xfaffffff);canvas.drawRoundRect(rect,radius,radius,p);
        p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(1);
        p.setColor(u.colors.night?0x5599ead0:0xaaffffff);canvas.drawRoundRect(rect,radius,radius,p);
    }
    @Override protected void onDetachedFromWindow(){
        settle();
        super.onDetachedFromWindow();
    }
}
