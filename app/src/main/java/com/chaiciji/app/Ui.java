package com.chaiciji.app;

import android.content.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.*;
import android.widget.*;
import static android.view.ViewGroup.LayoutParams.*;
import static android.view.Gravity.*;

final class Ui {
    static final int INK=0xff183831, PAPER=0xfffaf9f4, WHITE=0xffffffff, SUB=0xff61736c,
        LINE=0xffdfe6de, WASH=0xffedf1e9, MINT=0xff99ead0, AQUA=0xffd9f6ea, TEAL=0xff08735f,
        SUN=0xffffda72, PEACH=0xffff926d, BLUSH=0xffffe5d8, LILAC=0xffd5c7ff, BLUE=0xffaddefc;
    static final int[] SOFT={0xffe8eeeb,0xffd9eeff,0xffeee6ff,0xffffedb8};
    static final int[] DARK={0xff51625f,0xff22629e,0xff6f43ab,0xff8b4e05};
    static final int[] GLOW={0xffbbeedc,0xff60bdff,0xffb37aff,0xffffbd21};
    static final Typeface BOLD=Typeface.create("sans-serif",Typeface.BOLD);
    static final Typeface HEAVY=Typeface.create("sans-serif-black",Typeface.NORMAL);
    static final Typeface MEDIUM=Typeface.create("sans-serif-medium",Typeface.NORMAL);
    static final Typeface MONO=Typeface.create("monospace",Typeface.BOLD);
    static final int MATCH=MATCH_PARENT,WRAP=WRAP_CONTENT;
    final Context ctx;
    final float density;
    final Glass glass;
    final Appearance colors;
    android.app.Dialog modal;
    Haptics haptics;
    final SpeechPlayer speech;
    View currentPage;
    private final android.util.LruCache<String,Float> progress=new android.util.LruCache<>(64);
    boolean onPage(View v){
        return currentPage!=null && v.isAttachedToWindow() && Motion.active(v,currentPage);
    }
    Ui(Context c){this(c,null);}
    Ui(Context c,View root){
        ctx=c; density=c.getResources().getDisplayMetrics().density;
        colors=new Appearance(c);glass=new Glass(c,colors);
        haptics=new Haptics(root,glass.prefs,new Haptics.AndroidDevice(c));
        speech=new SpeechPlayer(c);
    }
    // A changed filter can relayout a whole grid on an existing page.
    // Schedule the cue against the result frame so layout cannot age it out.
    void pageFeedback(HapticPolicy.Cue cue){
        View page=currentPage;
        if(page!=null && (!page.isLaidOut() || page.isLayoutRequested()))
            haptics.onFirstFrame(page,cue,()->page==currentPage);
        else haptics.fire(cue);
    }
    boolean compact(){return ctx.getResources().getConfiguration().screenHeightDp<=720;}
    boolean wide(){
        android.content.res.Configuration c=ctx.getResources().getConfiguration();
        return c.screenWidthDp>=500 && c.screenWidthDp>c.screenHeightDp;
    }
    boolean narrowSide(){
        android.content.res.Configuration c=ctx.getResources().getConfiguration();
        return wide() && (c.screenWidthDp<770 || c.fontScale>1.15f);
    }
    // Keep card/gesture content full height in landscape. The side can scroll
    // independently in short split-screen windows or at large font sizes.
    LinearLayout split(View content,LinearLayout side,int preferred,boolean sideFirst) {
        android.view.WindowMetrics m=ctx.getSystemService(WindowManager.class).getCurrentWindowMetrics();
        Insets insets=m.getWindowInsets().getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());
        int width=Math.round((m.getBounds().width()-insets.left-insets.right)/density);
        float share=narrowSide() && preferred>=340?.5f:.46f;
        int sideDp=Math.min(preferred,Math.max(220,(int)(width*share)));
        side.setGravity(CENTER_VERTICAL);
        ScrollView sc=scroll(side);sc.setFillViewport(true);
        LinearLayout flow=row();
        if(sideFirst)add(flow,sc,sideDp,MATCH);
        add(flow,content,0,MATCH,1);
        if(!sideFirst)add(flow,sc,sideDp,MATCH);
        return flow;
    }
    int dp(float v){return Math.round(v*density);}
    LinearLayout col(){return group(LinearLayout.VERTICAL);}
    LinearLayout row(){return group(LinearLayout.HORIZONTAL);}
    private LinearLayout group(int orientation) {
        LinearLayout l=new LinearLayout(ctx);
        l.setOrientation(orientation);
        l.setGravity(orientation==LinearLayout.HORIZONTAL?CENTER_VERTICAL:TOP);
        return l;
    }
    LinearLayout.LayoutParams lp(int w,int h,float weight){
        return new LinearLayout.LayoutParams(w<0?w:dp(w),h<0?h:dp(h),weight);
    }
    <T extends View> T add(LinearLayout parent,T child,int w,int h,float weight) {
        parent.addView(child,lp(w,h,weight));return child;
    }
    <T extends View> T add(LinearLayout parent,T child,int w,int h) {return add(parent,child,w,h,0);}
    void gap(LinearLayout parent,int size){
        boolean h=parent.getOrientation()==LinearLayout.HORIZONTAL;
        add(parent,new Space(ctx),h?size:1,h?1:size);
    }
    void grow(LinearLayout parent){add(parent,new Space(ctx),0,0,1);}
    void pad(View v,int x,int y){v.setPadding(dp(x),dp(y),dp(x),dp(y));}
    TextView txt(CharSequence label,float sp,int color,boolean bold) {
        return styleText(new TextView(ctx),label,sp,color,bold);
    }
    // TextView itself requests feedback only after a selection actually starts
    // or its handle moves. Keep the editor, action mode and touch dispatch intact.
    TextView selectable(CharSequence label,float sp){
        TextView text=new TextView(ctx){
            @Override public boolean performHapticFeedback(int effect){return performHapticFeedback(effect,0);}
            @Override public boolean performHapticFeedback(int effect,int flags){
                if(!isAttachedToWindow() || !isHapticFeedbackEnabled())return false;
                if(effect==HapticFeedbackConstants.LONG_PRESS)return haptics.fire(getRootView(),HapticPolicy.Cue.HOLD);
                if(effect==HapticFeedbackConstants.TEXT_HANDLE_MOVE)return haptics.fire(getRootView(),HapticPolicy.Cue.HANDLE);
                return false;
            }
        };
        styleText(text,label,sp,INK,false);
        text.setLineSpacing(dp(3),1.12f);text.setTextIsSelectable(true);
        return text;
    }
    private TextView styleText(TextView t,CharSequence label,float sp,int color,boolean bold){
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP,sp); t.setTextColor(colors.foreground(color));
        if(bold)t.setTypeface(BOLD);
        t.setIncludeFontPadding(false);
        t.setText(label);t.setGravity(CENTER_VERTICAL); t.setLineSpacing(dp(2),1);
        return t;
    }
    TextView mid(CharSequence label,float sp,int color,boolean bold){
        TextView t=txt(label,sp,color,bold);t.setGravity(CENTER);
        return t;
    }
    TextView fit(String label,int min,int max,int color,boolean bold){
        TextView t=mid(label,max,color,bold);
        t.setMaxLines(1);
        // Prefer the requested font scale. A fixed-size control must still fit the entire
        // label at 200%, even when a scaled minimum would exceed its bounds.
        android.util.DisplayMetrics metrics=ctx.getResources().getDisplayMetrics();
        int ceiling=Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP,max,metrics));
        int floor=Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP,min,metrics));
        t.setAutoSizeTextTypeUniformWithConfiguration(Math.min(dp(min),floor),ceiling,Math.max(1,dp(1)),TypedValue.COMPLEX_UNIT_PX);
        return t;
    }
    TextView fitStart(String label,int min,int max,int color,boolean bold){
        TextView t=fit(label,min,max,color,bold);
        t.setGravity(START|CENTER_VERTICAL);return t;
    }
    GradientDrawable shape(int fill,int radius,int stroke,float sw){
        GradientDrawable g=new GradientDrawable();
        g.setColor(colors.surface(fill));g.setCornerRadius(dp(radius));
        if(sw>0)g.setStroke(Math.max(1,dp(sw)),colors.outline(stroke));
        return g;
    }
    GradientDrawable shape(int fill,int radius){return shape(fill,radius,0,0);}
    void click(View v,Runnable action) {
        click(v,17,action);
    }
    void click(View v,int radius,Runnable action) {
        v.setOnClickListener(view->{
            if(view.isEnabled() && Motion.active(view,null))action.run();
        });
        v.setFocusable(true);
        Motion.bind(this,v,radius,null);
    }
    TextView chip(String label,int bg,int fg){
        TextView t=fit(label,9,12,fg,true);
        t.setEllipsize(TextUtils.TruncateAt.END);pad(t,10,2);
        t.setBackground(shape(bg,10));return t;
    }
    TextView button(String label,int bg,int fg,Runnable action){
        TextView t=fit(label,11,16,colors.actionText(bg,fg),true);pad(t,10,3);
        glass.finish(t,16,colors.action(bg));click(t,16,action);return t;
    }
    EditText field(String hint,int type,int length){
        EditText field=new EditText(ctx){
            @Override public void setError(CharSequence error,Drawable icon){
                super.setError(error,icon);
                if(error!=null && isLaidOut() && !glass.reduced()){
                    Motion.finishEffect(this);
                    Motion.tween(Ui.this,this,216,0,Motion.EASE,t->
                            setTranslationX(t==1?0:(float)(Math.sin(t*Math.PI*3)*dp(4)*(1-t))));
                }
            }
        };
        field.setSingleLine(true);field.setInputType(type);
        field.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_DONE |
                android.view.inputmethod.EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        field.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(length)});
        field.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        field.setHint(hint);field.setTextSize(19);field.setTextColor(colors.foreground(INK));field.setHintTextColor(colors.foreground(SUB));
        GradientDrawable surface=shape(WHITE,15,TEAL,1.3f);
        field.setBackground(surface);pad(field,14,8);field.setGravity(CENTER);
        field.setMinimumHeight(dp(56));
        int normal=colors.outline(TEAL),active=colors.foreground(TEAL);
        float[] focus={0};
        field.setOnFocusChangeListener((v,focused)->{
            if(focused)KeyboardMotion.focused(this,field);
            float start=focus[0],end=focused?1:0;
            v.setTranslationX(0);
            Motion.tween(this,v,Motion.QUICK,0,Motion.EASE,t->{
                focus[0]=start+(end-start)*t;
                surface.setStroke(Math.max(1,dp(1.3f+focus[0]*.75f)),
                        androidx.core.graphics.ColorUtils.blendARGB(normal,active,focus[0]));
            });
        });
        return field;
    }
    void dismissKeyboard(View v){
        if(v==null || !v.isAttachedToWindow())return;
        ctx.getSystemService(android.view.inputmethod.InputMethodManager.class).hideSoftInputFromWindow(v.getWindowToken(),0);
        v.clearFocus();
    }
    ProgressTrack track(int done,int max,int color,int base){
        return track(null,done,max,color,base);
    }
    ProgressTrack track(String key,int done,int max,int color,int base){
        float f=MotionSpec.fraction(done,max);
        Float old=key==null?null:progress.put(key,f);
        return new ProgressTrack(this,old==null?f:old,f,color,base);
    }
    Icon icon(int type,int color){return new Icon(ctx,type,colors.foreground(color));}
    FrameLayout tool(int type,String description,Runnable action){
        FrameLayout f=new FrameLayout(ctx);
        f.setContentDescription(description);f.setMinimumWidth(dp(42));
        f.addView(icon(type,INK),new FrameLayout.LayoutParams(dp(23),dp(23),CENTER));
        glass.control(f,22,WHITE);click(f,22,action);return f;
    }
    ChoiceBar segment(String[] labels,int selected,java.util.function.IntConsumer onChange){
        return new ChoiceBar(this,labels,selected,onChange,null,false);
    }
    // Scroll under the floating navigation while keeping the final item reachable.
    void behindNavigation(ViewGroup view){
        if(wide())return;
        view.setPadding(view.getPaddingLeft(),view.getPaddingTop(),view.getPaddingRight(),view.getPaddingBottom()+dp(82));
        view.setClipToPadding(false);
    }
    LinearLayout placeholder(int type,String text){
        LinearLayout group=col();group.setGravity(CENTER);pad(group,18,0);
        FrameLayout badge=new FrameLayout(ctx);
        glass.control(badge,24,AQUA);
        badge.addView(icon(type,TEAL),new FrameLayout.LayoutParams(dp(25),dp(25),CENTER));
        add(group,badge,48,48);gap(group,11);
        add(group,mid(text,15,SUB,true),MATCH,WRAP);
        return group;
    }
    ScrollView scroll(LinearLayout body) {
        ScrollView v=new ScrollView(ctx);
        v.setVerticalScrollBarEnabled(false);
        v.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);
        v.addView(body,new ScrollView.LayoutParams(MATCH_PARENT,WRAP_CONTENT));
        return v;
    }
    static final int PACK=1, BOOK=2, GRID=3, ACCOUNT=4, HISTORY=5, BACK=6, RIGHT=7, DOWN=8, CHECK=9,
        CARD=10, STACK=11, LOCK=12, STAR=13, CLOCK=14, CLOSE=15, PLUS=16, SPARK=17, EYE=18, ALERT=19, VIBE=20, INFO=21, REPLAY=22, ARROW=23,
        TARGET=24, GRAPH=25, QUIZ=26, MISTAKES=27, ARCHIVE=28, LEFT=29, AUDIO=30, SEARCH=31;
    @android.annotation.SuppressLint("ViewConstructor") // Only instantiated in Java.
    static final class Icon extends View {
        int type,color;
        final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        final Path path=new Path();
        Icon(Context c,int t,int col){super(c);type=t;color=col;}
        private void line(Canvas c,float... values){
            path.rewind();path.moveTo(values[0],values[1]);
            for(int i=2;i<values.length;i+=2)path.lineTo(values[i],values[i+1]);
            c.drawPath(path,p);
        }
        private void box(Canvas c,float x,float y,float w,float h,float r){c.drawRoundRect(x,y,x+w,y+h,r,r,p);}
        @Override protected void onDraw(Canvas c){
            c.scale(getWidth()/24f,getHeight()/24f);
            p.setColor(color);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(1.9f);
            p.setStrokeJoin(Paint.Join.ROUND);p.setStrokeCap(Paint.Cap.ROUND);
            switch(type){
                case SEARCH:c.drawCircle(10,10,6.8f,p);line(c,15,15,21,21);break;
                case PACK:
                    box(c,4,2,16,20,2);line(c,4,6,20,6);line(c,4,18,20,18);
                    line(c,12,9,13,11,15,12,13,13,12,15,11,13,9,12,11,11,12,9);break;
                case BOOK:
                    path.rewind();path.moveTo(12,6);path.quadTo(8,3,2,4);path.lineTo(2,19);
                    path.quadTo(8,18,12,21);path.quadTo(16,18,22,19);path.lineTo(22,4);
                    path.quadTo(16,3,12,6); path.lineTo(12,21);c.drawPath(path,p);break;
                case GRID:
                    box(c,3,3,7,7,1.6f);box(c,14,3,7,7,1.6f);box(c,3,14,7,7,1.6f);box(c,14,14,7,7,1.6f);break;
                case ACCOUNT:
                    c.drawCircle(12,7,4,p);
                    path.rewind();path.moveTo(4,21);path.cubicTo(4,12,20,12,20,21);path.close();c.drawPath(path,p);break;
                case HISTORY: case REPLAY:
                    c.drawArc(3,3,21,21,225,296,false,p);
                    line(c,2,4,2,9,7,9);if(type==HISTORY)line(c,12,7.5f,12,12,15.5f,14);break;
                case BACK:line(c,15,5,8,12,15,19);break;
                case RIGHT:line(c,9,5,16,12,9,19);break;
                case ARROW:line(c,4,12,20,12);line(c,13,5,20,12,13,19);break;
                case LEFT:line(c,15,6,9,12,15,18);break;
                case TARGET:c.drawCircle(11,13,9,p);c.drawCircle(11,13,5,p);line(c,11,13,21,3);line(c,18,2,17,7,22,6);break;
                case GRAPH:box(c,3,13,4,8,1);box(c,10,8,4,13,1);box(c,17,3,4,18,1);break;
                case QUIZ:box(c,4,4,16,18,3);p.setStyle(Paint.Style.FILL);box(c,8,1,8,5,2);
                    p.setStyle(Paint.Style.STROKE);line(c,8,13,11,16,16,10);break;
                case MISTAKES:box(c,4,3,16,18,2);line(c,5,17,20,17);line(c,10,8,15,13);line(c,10,13,15,8);break;
                case ARCHIVE:box(c,2,3,20,5,2);line(c,4,8,4,20,20,20,20,8);line(c,10,12,14,12);break;
                case AUDIO:line(c,3,10,7,10,12,5,12,19,7,14,3,14,3,10);
                    c.drawArc(9,7,18,17,-48,96,false,p);c.drawArc(5,3,22,21,-48,96,false,p);break;
                case DOWN:line(c,6,9,12,15,18,9);break;
                case CHECK:line(c,4,12,10,18,20,6);break;
                case STACK:line(c,5,19,2.5f,5,14,2.5f);c.rotate(8,13,13);box(c,8,6,13,15,2);line(c,12,12,17,12);line(c,12,15,15,15);break;
                case CARD:c.rotate(-10,12,12);box(c,5,3,14,18,2);line(c,9,9,15,9);line(c,9,13,13,13);break;
                case LOCK:box(c,5,10,14,11,2); c.drawArc(8,3,16,12,180,180,false,p);line(c,8,7,8,10);line(c,16,7,16,10);line(c,12,14,12,17);break;
                case STAR:case SPARK:
                    line(c,11,3,13.3f,9,20,11.7f,13.5f,14,11,21,8.7f,14.2f,2,11.7f,8.7f,9,11,3);
                    if(type==SPARK){line(c,19,2,19,7);line(c,16.5f,4.5f,21.5f,4.5f);}break;
                case CLOCK:c.drawCircle(12,12,9,p);line(c,12,6,12,12,16,14);break;
                case CLOSE:line(c,6,6,18,18);line(c,18,6,6,18);break;
                case PLUS:line(c,5,12,19,12);line(c,12,5,12,19);break;
                case EYE:path.rewind();path.moveTo(2,12);path.quadTo(12,-2,22,12);path.quadTo(12,26,2,12);c.drawPath(path,p);c.drawCircle(12,12,3,p);break;
                case VIBE:box(c,7,3,10,18,2);line(c,4,8,2,12,4,16);line(c,20,8,22,12,20,16);break;
                default:c.drawCircle(12,12,9,p);line(c,12,11,12,17);c.drawPoint(12,7,p);
            }
        }
    }
}
