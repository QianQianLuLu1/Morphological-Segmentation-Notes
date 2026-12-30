package com.chaiciji.app;

import android.content.SharedPreferences;
import android.graphics.*;
import android.os.SystemClock;
import android.view.View;
import android.widget.*;
import androidx.core.view.OneShotPreDrawListener;
import java.util.ArrayList;
import java.util.Locale;
import static android.view.Gravity.*;
import static com.chaiciji.app.Rules.*;
import static com.chaiciji.app.Ui.*;
import static com.chaiciji.app.SpeechPlayer.Status;

/** One accessible action per pronunciation. Hidden labels never enter the text tree. */
@android.annotation.SuppressLint("ViewConstructor")
final class PronunciationPanel extends LinearLayout {
    static final String AUTO="autoPronounce", US="pronounceUS", SPEED="pronounceSpeed";
    static final float[] RATES={.8f,1f,1.2f};
    private final Ui u;
    private final Card card;
    private final ArrayList<Line> lines=new ArrayList<>();
    private final ArrayList<TextView> labels=new ArrayList<>();
    private boolean requested;

    PronunciationPanel(Ui ui,Card word,boolean answer){
        super(ui.ctx);
        u=ui;card=word;
        setOrientation(VERTICAL);
        u.gap(this,4);
        for(Reading reading:word.readings){
            if(word.readings.size()>1){
                TextView label=u.txt("",13,SUB,true);
                u.pad(label,5,5);
                labels.add(u.add(this,label,MATCH,WRAP));
            }
            LinearLayout pair=u.col();
            pair.setBackground(u.shape(u.colors.night?WASH:0xfff3f8f5,16,u.colors.night?LINE:0xffe6efe9,1));
            for(boolean us:new boolean[]{false,true}){
                if(us){
                    View rule=new View(getContext());
                    rule.setBackgroundColor(u.colors.night?u.colors.surface(LINE):0xffdceae2);
                    LayoutParams lp=u.lp(MATCH,1,0);
                    lp.setMargins(u.dp(14),0,u.dp(14),0);
                    pair.addView(rule,lp);
                }
                lines.add(u.add(pair,new Line(reading,us),MATCH,WRAP));
            }
            u.add(this,pair,MATCH,WRAP);
        }
        describe(answer);
    }
    void describe(boolean answer){
        for(int i=0;i<card.readings.size();i++){
            Reading reading=card.readings.get(i);
            String label="";
            if(!labels.isEmpty()){
                label=answer?reading.label:"读法 "+(i+1);
                Motion.text(u,labels.get(i),label);
            }
            lines.get(i*2).describe(label);
            lines.get(i*2+1).describe(label);
        }
    }

    // The page calls this after attaching the actual face, never while measuring the next card.
    void ready(boolean fresh){
        // Manual reading, challenge placeholders and restored pages never allocate the model.
        SharedPreferences prefs=u.glass.prefs;
        // The face accepts taps as soon as it flips over, before the animation settles.
        if(requested || !fresh || !prefs.getBoolean(AUTO,false))return;
        int session=u.speech.session();
        if(session<0)return;
        OneShotPreDrawListener.add(this,()->post(()->{
            if(!u.speech.current(session) || !visiblePage())return;
            for(Line line:lines)if(line.reading.primary && line.us==prefs.getBoolean(US,true)){
                line.speak();return;
            }
        }));
        postInvalidateOnAnimation();
    }
    static float speed(Ui u){
        int rate=u.glass.prefs.getInt(SPEED,1);
        return rate>=0 && rate<RATES.length?RATES[rate]:1f;
    }
    private boolean visiblePage(){
        return isShown() && (u.onPage(this) || u.modal!=null && u.modal.isShowing()
                && getRootView()==u.modal.getWindow().getDecorView());
    }

    @android.annotation.SuppressLint("ViewConstructor")
    private final class Line extends LinearLayout {
        final Reading reading;
        final boolean us;
        final String ipa;
        final TextView text;
        final Speaker speaker;
        Line(Reading reading,boolean us){
            super(u.ctx);
            this.reading=reading;this.us=us;
            ipa="/"+(us?reading.usIpa:reading.ukIpa)+"/";
            setGravity(CENTER_VERTICAL);setMinimumHeight(u.dp(48));
            u.pad(this,u.compact()?8:12,4);
            TextView accent=u.mid(us?"美":"英",13,us?(u.colors.night?DARK[3]:0xff77410d):TEAL,true);
            accent.setBackground(u.shape(u.colors.night?(us?SOFT[3]:AQUA):us?0xffffe9bb:0xffcff1e3,9));
            accent.setMinWidth(u.dp(29));accent.setMinHeight(u.dp(27));
            u.pad(accent,4,2);
            u.add(this,accent,WRAP,WRAP);
            text=u.mid(ipa,17,INK,false);
            text.setTextLocale(us?Locale.US:Locale.UK);
            text.setBreakStrategy(android.graphics.text.LineBreaker.BREAK_STRATEGY_SIMPLE);
            u.pad(text,6,3);
            u.add(this,text,0,WRAP,1);
            speaker=u.add(this,new Speaker(),30,30);
            accent.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            text.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            u.click(this,14,this::speak);
        }
        @Override public CharSequence getAccessibilityClassName(){return Button.class.getName();}
        void describe(String label){
            setContentDescription((us?"播放美音，":"播放英音，")+card.word+
                    (label.isEmpty()?"":"，"+label)+"，"+ipa);
        }
        void speak(){
            if(!visiblePage())return;
            // A graded card is still attached until the asynchronous save finishes.
            if(u.ctx instanceof MainActivity && ((MainActivity)u.ctx).busy)return;
            requested=true;
            u.speech.play(card,reading,us,speed(u),this::state);
        }
        void state(Status status){
            if(!visiblePage())return;
            boolean playing=status==Status.PLAYING,loading=status==Status.PREPARING;
            boolean failed=status==Status.FAILED;
            int start=text.getCurrentTextColor(),end=u.colors.foreground(playing || loading?TEAL:INK);
            android.graphics.drawable.GradientDrawable surface=u.shape(AQUA,14);
            int from=getBackground()==null?0:getBackground().getAlpha(),to=playing || loading?255:0;
            setBackground(surface);
            Motion.tween(u,this,Motion.QUICK,0,Motion.EASE,t->{
                text.setTextColor(androidx.core.graphics.ColorUtils.blendARGB(start,end,t));
                surface.setAlpha(Math.round(from+(to-from)*t));
            });
            setStateDescription(playing?"正在播放":loading?"正在准备":failed?"播放失败，点按重试":null);
            speaker.state=status;speaker.invalidate();
            if(failed && visiblePage() && u.ctx instanceof MainActivity)
                ((MainActivity)u.ctx).toast("暂时无法朗读，请再次点按重试");
        }
    }

    @android.annotation.SuppressLint("ViewConstructor")
    private final class Speaker extends View {
        final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        final Path path=new Path();
        Status state=Status.IDLE;
        Speaker(){
            super(u.ctx);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            path.moveTo(5,12);path.lineTo(9,12);path.lineTo(14,8);path.lineTo(14,22);
            path.lineTo(9,18);path.lineTo(5,18);path.close();
            p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeJoin(Paint.Join.ROUND);
        }
        @Override protected void onDraw(Canvas canvas){
            canvas.scale(getWidth()/30f,getHeight()/30f);
            boolean playing=state==Status.PLAYING,loading=state==Status.PREPARING;
            boolean motion=(playing || loading) && !u.glass.reduced();
            int color=u.colors.foreground(state==Status.FAILED?0xffa4381f:TEAL);
            p.setStyle(Paint.Style.FILL);p.setColor(playing?TEAL:loading?u.colors.surface(WHITE):0x00000000);
            canvas.drawCircle(15,15,15,p);
            p.setColor(playing?WHITE:color);
            p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(1.9f);
            float phase=(SystemClock.uptimeMillis()%780)/780f;
            if(loading){
                canvas.drawArc(8,8,22,22,motion?phase*360:-80,255,false,p);
            }else{
                canvas.drawPath(path,p);
                canvas.drawArc(9,9,21,21,-33,66,false,p);
                if(motion)p.setAlpha((int)(168+85*Math.cos(phase*Math.PI*2)));
                canvas.drawArc(5,5,25,25,-39,78,false,p);
            }
            if(motion)postInvalidateOnAnimation();
        }
    }
}
