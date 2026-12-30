package com.chaiciji.app;

import android.graphics.Rect;
import android.view.*;
import android.widget.EditText;
import android.widget.ScrollView;
import androidx.core.view.OneShotPreDrawListener;
import java.util.List;

/** The window lays out at the final inset once. Compensate only the views that actually moved. */
final class KeyboardMotion extends WindowInsetsAnimation.Callback {
    private final Ui u;
    private final int[] xy=new int[2];
    private WindowInsetsAnimation ime;
    private View page,editor,content,footer;
    private int fieldY,footY;

    KeyboardMotion(Ui u){super(DISPATCH_MODE_CONTINUE_ON_SUBTREE);this.u=u;}

    static void focused(Ui u,View field){
        OneShotPreDrawListener.add(field,()->{
            if(field.hasFocus() && u.onPage(field))reveal(u,field);
        });
        field.invalidate();
    }
    private static ScrollView scrollParent(View v){
        for(ViewParent p=v.getParent();p!=null;p=p.getParent())if(p instanceof ScrollView scroll)return scroll;
        return null;
    }
    private static void reveal(Ui u,View field){
        ScrollView scroll=scrollParent(field);
        if(scroll==null)return;
        int extra=Math.min(u.dp(66),Math.max(0,scroll.getHeight()-field.getHeight()-u.dp(6)));
        field.requestRectangleOnScreen(new Rect(0,0,field.getWidth(),field.getHeight()+extra),true);
    }
    private int y(View view){view.getLocationInWindow(xy);return xy[1];}
    @Override public void onPrepare(WindowInsetsAnimation animation){
        if((animation.getTypeMask()&WindowInsets.Type.ime())==0)return;
        finish();
        page=u.currentPage;
        if(page==null)return;
        ime=animation;
        View focused=page.findFocus();
        if(focused instanceof EditText && focused.isLaidOut()){
            editor=focused;fieldY=y(editor);
            ScrollView scroll=scrollParent(editor);
            if(scroll!=null)content=scroll.getChildAt(0);
        }
        footer=page.findViewById(R.id.motion_anchor);
        if(footer!=null)footY=y(footer);
    }
    @Override public WindowInsetsAnimation.Bounds onStart(WindowInsetsAnimation animation,WindowInsetsAnimation.Bounds bounds){
        if(animation!=ime)return bounds;
        if(page!=u.currentPage){finish();return bounds;}
        if(editor!=null && editor.hasFocus() && u.onPage(editor)){
            reveal(u,editor);
            fieldY-=y(editor);
        }else content=null;
        if(footer!=null)footY-=y(footer);
        if(u.glass.reduced())finish();else position(1);
        return bounds;
    }
    @Override public WindowInsets onProgress(WindowInsets insets,List<WindowInsetsAnimation> active){
        if(ime!=null && active.contains(ime)){
            if(page!=u.currentPage || u.glass.reduced())finish();
            else position(1-MotionSpec.unit(ime.getInterpolatedFraction()));
        }
        return insets;
    }
    private void position(float remaining){
        if(content!=null)content.setTranslationY(fieldY*remaining);
        if(footer!=null)footer.setTranslationY(footY*remaining);
    }
    @Override public void onEnd(WindowInsetsAnimation animation){if(animation==ime)finish();}
    void finish(){
        position(0);
        ime=null;editor=page=content=footer=null;
    }
}
