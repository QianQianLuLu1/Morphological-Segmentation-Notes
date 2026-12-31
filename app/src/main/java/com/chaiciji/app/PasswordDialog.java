package com.chaiciji.app;

import android.app.Dialog;
import android.text.InputType;
import android.view.View;
import android.view.WindowManager;
import android.widget.*;
import androidx.lifecycle.Lifecycle;
import androidx.lifecycle.LifecycleEventObserver;
import androidx.lifecycle.LifecycleOwner;
import java.util.Arrays;
import java.util.function.Consumer;
import static com.chaiciji.app.Ui.*;

/** Neither rotation nor autofill should silently restore an archive password. */
final class PasswordDialog {
    private PasswordDialog(){}
    static void ask(Ui u,String title,boolean creating,Consumer<char[]> accepted,Runnable cancel){
        ask(u,title,creating,accepted,cancel,null);
    }
    static void ask(Ui u,String title,boolean creating,Consumer<char[]> accepted,Runnable cancel,String error){
        LinearLayout form=u.col();
        if(error!=null){u.add(form,u.txt(error,14,0xff943909,true),MATCH,WRAP);u.gap(form,8);}
        u.add(form,u.txt(creating?"密码至少 8 个字符，建议使用长且独立的密码。换机也要输入此密码，遗失后无法找回。":
                "请输入创建此文件时设置的密码。密码原文不会保存在设备上。",14,SUB,false),MATCH,WRAP);
        EditText first=field(u,form,"密码"),again=creating?field(u,form,"再次输入密码"):null;
        Dialog[] dialog=new Dialog[1];
        boolean[] sent={false};
        u.gap(form,14);
        u.add(form,u.button("确认",INK,WHITE,()->{
            char[] password=read(first);
            if(creating && password.length<8 || password.length==0){
                first.setError(creating?"请至少输入 8 个字符":"请输入密码");Arrays.fill(password,'\0');return;
            }
            if(again!=null){
                char[] confirm=read(again);
                boolean same=Arrays.equals(password,confirm);
                Arrays.fill(confirm,'\0');
                if(!same){again.setError("两次密码不一致");Arrays.fill(password,'\0');return;}
            }
            sent[0]=true;dialog[0].dismiss();
            accepted.accept(password);
        }),MATCH,50);
        u.gap(form,8);
        u.add(form,u.button("取消",WASH,INK,()->dialog[0].cancel()),MATCH,48);
        Lifecycle lifecycle=u.ctx instanceof LifecycleOwner?((LifecycleOwner)u.ctx).getLifecycle():null;
        LifecycleEventObserver scrub=(owner,event)->{
            if(event==Lifecycle.Event.ON_STOP){
                first.getText().clear();if(again!=null)again.getText().clear();
            }
        };
        dialog[0]=new Popups(u,title).content(form,()->{
            if(lifecycle!=null)lifecycle.removeObserver(scrub);
            first.getText().clear();if(again!=null)again.getText().clear();
            if(!sent[0] && cancel!=null)cancel.run();
        });
        dialog[0].getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        if(lifecycle!=null)lifecycle.addObserver(scrub);
    }
    private static EditText field(Ui u,LinearLayout box,String label){
        EditText edit=u.field(label,InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD,128);
        edit.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        edit.setImportantForContentCapture(View.IMPORTANT_FOR_CONTENT_CAPTURE_NO_EXCLUDE_DESCENDANTS);
        edit.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        edit.setSaveEnabled(false);edit.setSingleLine(true);edit.setContentDescription(label);
        u.gap(box,10);u.add(box,edit,MATCH,54);
        return edit;
    }
    private static char[] read(EditText edit){
        char[] value=new char[edit.length()];
        edit.getText().getChars(0,value.length,value,0);
        return value;
    }
}
