package com.chaiciji.app;

import android.app.Dialog;
import android.graphics.Insets;
import android.view.*;
import android.widget.*;
import java.util.function.Consumer;
import java.util.function.IntConsumer;

import static com.chaiciji.app.Ui.*;
import static com.chaiciji.app.HapticPolicy.Cue;

/** Native window focus, Back and accessibility are retained for every modal surface. */
final class Popups {
    private final Ui u;
    private final Dialog dialog;
    private final LinearLayout body;
    private final Cue opening;
    private Runnable onDismiss;

    Popups(Ui ui,String title){this(ui,title,Cue.SELECT);}
    Popups(Ui ui,String title,Cue opening) {
        u=ui;
        this.opening=opening;
        dialog=new Dialog(ui.ctx,R.style.ChaicijiPopup);
        dialog.setTitle(title);
        body=u.col();u.pad(body,20,20);
        TextView heading=u.txt(title,21,INK,true);
        heading.setAccessibilityHeading(true);
        u.add(body,heading,MATCH,WRAP);u.gap(body,16);
        ScrollView content=u.scroll(body);
        content.setAccessibilityPaneTitle(title);
        dialog.setContentView(content);
    }
    private void dismiss(Runnable action,Cue feedback){
        if(!dialog.isShowing())return;
        dialog.dismiss();
        if(action!=null)action.run();
        if(feedback!=null)u.pageFeedback(feedback);
    }
    void choices(String[] values,int selected,IntConsumer picked){
        for(int i=0;i<values.length;i++){
            int index=i;
            String[] parts=values[i].split("　",2);
            LinearLayout option=u.row(),text=u.col();
            u.pad(option,14,11);
            boolean active=i==selected;
            u.glass.finish(option,16,active?AQUA:WHITE);
            u.add(text,u.txt(parts[0],16,active?TEAL:INK,true),MATCH,WRAP);
            if(parts.length==2) {
                u.gap(text,3);u.add(text,u.txt(parts[1],13,SUB,false),MATCH,WRAP);
            }
            u.add(option,text,0,WRAP,1);
            if(active){
                Icon check=u.add(option,u.icon(CHECK,TEAL),22,22);
                if(!u.glass.reduced()){
                    check.setScaleX(.68f);check.setScaleY(.68f);
                    check.animate().scaleX(1).scaleY(1).setStartDelay(64)
                            .setDuration(Motion.SWAP).setInterpolator(Motion.SETTLE).start();
                }
            }
            option.setSelected(active);option.setContentDescription(values[i]);
            option.setMinimumHeight(u.dp(50));
            u.click(option,16,()->dismiss(()->picked.accept(index),active?null:Cue.SELECT));
            u.add(body,option,MATCH,WRAP);u.gap(body,7);
        }
        u.gap(body,5);
        u.add(body,u.button("取消",WASH,INK,dialog::cancel),MATCH,48);
        show(true);
    }
    void word(Rules.Card c,Runnable back){
        u.speech.stop();
        u.add(body,u.txt(c.meaning,17,INK,true),MATCH,WRAP);
        if(!c.readings.isEmpty()){
            u.gap(body,11);u.add(body,new PronunciationPanel(u,c,true),MATCH,WRAP);
        }
        if(c.morphology!=null){
            u.gap(body,14);
            u.add(body,u.txt(String.join(" + ",c.morphology.parts),16,TEAL,true),MATCH,WRAP);
            u.gap(body,5);u.add(body,u.txt(c.morphology.hint,15,SUB,false),MATCH,WRAP);
        }
        WordSheet.exampleAnswer(u,body,c);
        u.gap(body,16);
        if(back!=null){u.add(body,u.button("返回关联词",AQUA,TEAL,()->dismiss(back,null)),MATCH,48);u.gap(body,7);}
        u.add(body,u.button("关闭",INK,WHITE,dialog::cancel),MATCH,48);
        onDismiss=u.speech::stop;
        show(true);
    }
    void message(String message,String ok){
        message(message,ok,null,null,null,true);
    }
    void message(String message,String ok,Runnable confirm,String cancel,Runnable negative,boolean cancelable) {
        TextView text=u.selectable(message,15);
        u.add(body,text,MATCH,WRAP);u.gap(body,21);
        LinearLayout buttons=u.row();
        if(cancel!=null) {
            u.add(buttons,u.button(cancel,WASH,INK,()->dismiss(negative,Cue.SELECT)),0,50,1);
            u.gap(buttons,10);
        }
        u.add(buttons,u.button(ok,INK,WHITE,()->dismiss(confirm,confirm==null?Cue.SELECT:Cue.CONFIRM)),0,50,1);
        u.add(body,buttons,MATCH,WRAP);
        show(cancelable);
    }
    Dialog content(View view,Runnable closed){
        u.add(body,view,MATCH,WRAP);
        onDismiss=closed;show(true);return dialog;
    }
    private void show(boolean cancelable){
        Window window=dialog.getWindow();
        WindowManager manager=u.ctx.getSystemService(WindowManager.class);
        WindowMetrics metrics=manager.getCurrentWindowMetrics();
        Insets insets=metrics.getWindowInsets().getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());
        int width=metrics.getBounds().width()-insets.left-insets.right;
        window.setWindowAnimations(u.glass.reduced()?0:R.style.DialogMotion);
        // A device can revoke cross-window blurring while a dialog is open, e.g. on battery saver.
        Consumer<Boolean> update=enabled->{
            Glass.Level level=u.glass.level();
            int alpha=enabled?Math.max(184,level.tint):Math.min(251,214+level.tint/6);
            if(u.colors.night)alpha=Math.max(alpha,236);
            window.setBackgroundDrawable(u.shape(Glass.alpha(u.colors.paper,alpha),27,u.colors.night?0x55749d90:0xdfffffff,1));
            window.setDimAmount(u.colors.night?.5f:enabled?.18f:.28f);
            window.setBackgroundBlurRadius(enabled?u.dp(level.blur):0);
        };
        update.accept(manager.isCrossWindowBlurEnabled());
        dialog.setCancelable(cancelable);
        dialog.setCanceledOnTouchOutside(cancelable);
        if(u.modal!=null)u.modal.dismiss();
        u.modal=dialog;
        u.haptics.onFirstFrame(body,opening,()->u.modal==dialog && dialog.isShowing());
        // Explicit cancel, outside tap and Back share one path. Programmatic
        // replacement and activity destruction call dismiss(), never cancel().
        dialog.setOnCancelListener(d->{if(u.modal==dialog)u.haptics.fire(Cue.SELECT);});
        dialog.setOnDismissListener(d->{
            manager.removeCrossWindowBlurEnabledListener(update);
            if(u.modal==dialog)u.modal=null;
            if(onDismiss!=null)onDismiss.run();
        });
        dialog.show();
        window.setLayout(Math.min(u.dp(390),width-u.dp(32)),WRAP);
        manager.addCrossWindowBlurEnabledListener(update);
    }
}
