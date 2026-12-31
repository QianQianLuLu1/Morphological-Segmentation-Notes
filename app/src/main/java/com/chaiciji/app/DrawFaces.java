package com.chaiciji.app;

import android.view.*;
import android.widget.TextView;
import java.util.*;
import static com.chaiciji.app.Ui.*;

/** Two views of the same draw. Only the outer pack controls can advance its position. */
@android.annotation.SuppressLint("ViewConstructor")
final class DrawFaces extends ViewGroup {
    static final int FRONT=1, USAGE=2;
    private static final int BOTH=FRONT|USAGE;
    private final Ui u;
    private final boolean pair;
    private final ChoiceBar tabs;
    private final View title,more,seal;
    private final List<Block> blocks=new ArrayList<>();
    private final Runnable details;
    private final int slop;
    private int page;
    private boolean open,tracking,swiping;
    private float downX,downY;
    private static final class Block {
        final int side,priority;
        final View full;
        View shortForm,shown;
        Block(int side,int priority,View full){this.side=side;this.priority=priority;this.full=full;}
    }

    DrawFaces(Ui u,boolean pair,View title,View seal,Runnable details){
        super(u.ctx);
        this.u=u;this.pair=pair;this.title=title;this.seal=seal;this.details=details;
        slop=ViewConfiguration.get(u.ctx).getScaledTouchSlop();
        u.pad(this,u.compact()?12:16,5);
        tabs=pair?u.segment(new String[]{"记忆卡","用法卡"},0,i->change(i,false)):null;
        if(tabs!=null)addView(tabs);
        addView(title);
        more=u.button("查看完整内容",WASH,TEAL,details);
        addView(more);addView(seal);
        seal.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    // Natural reading order is independent of which blocks yield space first.
    void block(int side,int priority,View view){
        blocks.add(new Block(side,priority,view));
        addView(view,indexOfChild(more));
    }
    void preview(View full,String label){
        for(Block b:blocks)if(b.full==full && b.shortForm==null){
            TextView text=u.txt(label,14,INK,true);
            text.setMaxLines(1);
            text.setEllipsize(android.text.TextUtils.TruncateAt.END);
            text.setContentDescription(label+"，查看完整内容");
            text.setBackground(u.shape(WASH,12));u.pad(text,10,4);
            u.click(text,12,details);
            b.shortForm=text;addView(text,indexOfChild(full)+1);return;
        }
    }
    void reveal(boolean answered,int index){
        open=answered;
        page=pair && open && index==1?1:0;
        if(tabs!=null){tabs.select(page,false);display(tabs,answered);}
        describe();
        requestLayout();
    }
    private void describe(){
        if(pair && open)setAccessibilityPaneTitle(page==0?"记忆卡，第 1 张，共 2 张":"用法卡，第 2 张，共 2 张");
    }
    int page(){return page;}
    private boolean available(){
        return pair && open && (!(u.ctx instanceof MainActivity a) || !a.animating && !a.busy);
    }
    private void change(int next,boolean gesture){
        if(!available() || next==page || next<0 || next>1){
            if(tabs!=null)tabs.select(page,false);
            return;
        }
        u.speech.stop();
        page=next;
        if(gesture){tabs.select(next,true);u.pageFeedback(HapticPolicy.Cue.SELECT);}
        requestLayout();
        if(!u.glass.reduced())Motion.enter(u,this,next==1?12:-12,0,Motion.SWAP,0);
        describe();
    }

    @Override public boolean onInterceptTouchEvent(MotionEvent event){
        switch(event.getActionMasked()){
            case MotionEvent.ACTION_DOWN:
                downX=event.getX();downY=event.getY();swiping=false;
                tracking=available() && downX>u.dp(12) && downX<getWidth()-u.dp(12);
                break;
            case MotionEvent.ACTION_MOVE:
                detect(event);
                break;
            case MotionEvent.ACTION_POINTER_DOWN:
            case MotionEvent.ACTION_CANCEL:
                tracking=swiping=false;
        }
        return swiping;
    }
    private void detect(MotionEvent e){
        if(!tracking || swiping)return;
        float x=Math.abs(e.getX()-downX),y=Math.abs(e.getY()-downY);
        if(y>slop && y>=x)tracking=false;
        else if(x>slop && x>y*1.5f)swiping=true;
    }
    @android.annotation.SuppressLint("ClickableViewAccessibility") // Every gesture has a named tab button.
    @Override public boolean onTouchEvent(MotionEvent event){
        if(!tracking)return false;
        switch(event.getActionMasked()){
            case MotionEvent.ACTION_MOVE:detect(event);break;
            case MotionEvent.ACTION_UP:
                float delta=event.getX()-downX;
                if(swiping && Math.abs(delta)>=Math.max(slop*2,u.dp(36)) && Math.abs(delta)>Math.abs(event.getY()-downY))
                    change(page+(delta<0?1:-1),true);
                tracking=swiping=false;
                break;
            case MotionEvent.ACTION_CANCEL:
            case MotionEvent.ACTION_POINTER_DOWN:
                tracking=swiping=false;
        }
        return true;
    }

    private static int exact(int px){return MeasureSpec.makeMeasureSpec(Math.max(0,px),MeasureSpec.EXACTLY);}
    private static int h(View v){return v==null?0:v.getMeasuredHeight();}
    private static void display(View v,boolean show){
        if(v!=null)v.setVisibility(show?VISIBLE:GONE);
    }
    @Override protected void onMeasure(int widthSpec,int heightSpec){
        int width=MeasureSpec.getSize(widthSpec),height=MeasureSpec.getSize(heightSpec);
        int w=exact(width-getPaddingLeft()-getPaddingRight());
        int free=Math.max(0,height-getPaddingTop()-getPaddingBottom());
        boolean switchable=pair && open;
        if(switchable){
            tabs.measure(w,exact(Math.min(u.dp(46),free/2)));free-=h(tabs);
        }
        int titleHeight=Math.min(u.dp(free<u.dp(330)?42:56),Math.max(0,free-u.dp(44)));
        title.measure(w,exact(titleHeight));free-=h(title);
        more.measure(w,exact(Math.min(free,u.dp(44))));
        int side=switchable?(page==0?FRONT:USAGE):BOTH;
        int used=0;
        for(Block b:blocks){
            b.shown=null;
            if((b.side&side)==0)continue;
            b.full.measure(w,MeasureSpec.makeMeasureSpec(0,MeasureSpec.UNSPECIFIED));
            if(h(b.full)>0){
                b.shown=b.full;used+=h(b.full);
                if(b.shortForm!=null)b.shortForm.measure(w,exact(u.dp(44)));
            }
        }
        // Keep whole text and actions together. A separate, scrollable dialog always
        // contains everything that did not fit, including attribution and audio.
        boolean overflow=used>free;
        if(overflow){
            free-=h(more);
            for(int priority=0;priority<=5 && used>free;priority++){
                for(Block b:blocks)if(b.shown!=null && b.priority==priority && used>free){
                    if(b.shortForm!=null && h(b.shortForm)<h(b.shown)){
                        used-=h(b.shown)-h(b.shortForm);b.shown=b.shortForm;
                    }else if(b.shortForm==null){
                        used-=h(b.shown);b.shown=null;
                    }
                }
            }
            for(int priority=0;priority<=5 && used>free;priority++)
                for(Block b:blocks)if(b.priority==priority && b.shown!=null && used>free){
                    used-=h(b.shown);b.shown=null;
                }
        }
        for(Block b:blocks){
            display(b.full,b.shown==b.full);
            if(b.shortForm!=null)display(b.shortForm,b.shown==b.shortForm);
        }
        display(more,overflow);
        seal.measure(w,exact(free-used));
        setMeasuredDimension(width,height);
    }
    @Override protected void onLayout(boolean changed,int l,int t,int r,int bottom){
        int x=getPaddingLeft(),y=getPaddingTop();
        for(int i=0;i<getChildCount();i++){
            View child=getChildAt(i);
            if(child.getVisibility()==GONE)continue;
            child.layout(x,y,x+child.getMeasuredWidth(),y+h(child));y+=h(child);
        }
    }
}
