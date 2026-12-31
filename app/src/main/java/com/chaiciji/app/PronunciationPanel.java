package com.chaiciji.app;

import android.content.SharedPreferences;
import android.graphics.*;
import android.os.SystemClock;
import android.view.View;
import android.widget.*;
import androidx.core.view.OneShotPreDrawListener;
import java.util.ArrayList;
import java.util.Locale;
import java.util.function.Consumer;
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
    static String transcription(Reading reading,boolean us){
        return "/"+(us?reading.usIpa:reading.ukIpa)+"/";
    }

    /** One control per expected sound. The visible mark and spoken label also
     * expose a practice suggestion when the learner cannot distinguish colours. */
    static void feedback(Ui u,LinearLayout body,PronunciationCoach.Report report,
                         Consumer<PronunciationCoach.Phone> listen){
        u.gap(body,14);
        LinearLayout card=u.col();u.pad(card,12,12);
        card.setBackground(u.shape(WHITE,16,LINE,1));
        u.add(body,card,MATCH,WRAP);
        int focus=report.priority();
        TextView score=u.txt("美音跟读   "+report.score()+" / 100",20,INK,true);
        score.setAccessibilityHeading(true);
        u.add(card,score,MATCH,WRAP);u.gap(card,6);
        String help=focus<0?"点按音素，回听对应片段。":"带 * 的音建议再练，点按可回听片段。";
        u.add(card,u.txt(help,14,SUB,false),MATCH,WRAP);
        TextView tip=u.txt("",15,INK,false);
        tip.setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE);
        ArrayList<TextView> buttons=new ArrayList<>();
        int cols=u.ctx.getResources().getConfiguration().screenWidthDp<340?3:4;
        LinearLayout row=null;
        for(int j=0;j<report.phones().size();j++){
            if(j%cols==0){u.gap(card,7);row=u.add(card,u.row(),MATCH,WRAP);}
            else u.gap(row,6);
            int index=j;
            PronunciationCoach.Phone phone=report.phones().get(index);
            boolean weak=phone.practice();
            int bg=weak?BLUSH:AQUA,fg=weak?0xff943909:TEAL;
            TextView symbol=u.fit(phone.ipa()+(weak?" *":""),12,19,fg,true);
            symbol.setTextLocale(Locale.US);
            symbol.setContentDescription("音素 "+phone.ipa()+"，"+phone.grade()+
                    (weak?"，建议再练":"")+(phone.aligned()?"，回放片段":"，查看发音提示"));
            symbol.setBackground(u.shape(bg,12,fg,j==focus?2:0));
            symbol.setSelected(j==focus);
            u.click(symbol,12,()->{
                for(int k=0;k<buttons.size();k++){
                    boolean selected=k==index,practice=report.phones().get(k).practice();
                    TextView button=buttons.get(k);
                    button.setSelected(selected);
                    button.setBackground(u.shape(practice?BLUSH:AQUA,12,practice?0xff943909:TEAL,selected?2:0));
                }
                Motion.text(u,tip,phone.tip()+(phone.aligned()?"":"\n该音没有可单独回放的片段。"));
                listen.accept(phone);
            });
            buttons.add(u.add(row,symbol,0,48,1));
            if(index==report.phones().size()-1){
                for(int spare=index%cols+1;spare<cols;spare++){u.gap(row,6);u.add(row,new Space(u.ctx),0,1,1);}
            }
        }
        u.gap(card,10);
        tip.setText(focus<0?"各音都比较清楚，试试连贯地再读一遍。":report.phones().get(focus).tip());
        u.add(card,tip,MATCH,WRAP);
        if(!report.stress().isEmpty()){
            u.gap(card,8);u.add(card,u.txt(report.stress(),15,TEAL,true),MATCH,WRAP);
        }
        u.gap(card,8);
        u.add(card,u.txt("评分仅供跟读练习参考，不计入学习进度。",13,SUB,false),MATCH,WRAP);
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
            ipa=transcription(reading,us);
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
