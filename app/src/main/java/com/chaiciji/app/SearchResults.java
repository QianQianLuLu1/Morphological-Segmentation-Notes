package com.chaiciji.app;

import android.text.Editable;
import android.text.TextWatcher;
import android.view.MotionEvent;
import android.view.View;
import android.widget.EditText;
import java.util.List;
import java.util.concurrent.ForkJoinPool;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;

/** Keep the last rows painted during typing. Only a matching result can become interactive. */
@android.annotation.SuppressLint("ViewConstructor")
final class SearchResults extends Motion.Slot {
    private final Ui ui;
    private int generation;
    private Runnable pending;
    private boolean waiting;

    SearchResults(Ui u){super(u);ui=u;setClipChildren(true);}
    boolean waiting(){return waiting;}
    boolean current(View row){return !waiting && ui.onPage(row);}
    @Override public boolean onInterceptTouchEvent(MotionEvent event){
        return waiting || super.onInterceptTouchEvent(event);
    }
    void watch(EditText field,Consumer<String> changed){
        field.addTextChangedListener(new TextWatcher(){
            @Override public void beforeTextChanged(CharSequence v,int i,int n,int next){}
            @Override public void onTextChanged(CharSequence v,int i,int n,int next){}
            @Override public void afterTextChanged(Editable v){changed.accept(v.toString());}
        });
    }
    <T> void load(Supplier<List<T>> filter,Function<List<T>,View> render){
        clearPending();
        // A restored list must exist by the first pre-draw for the return flight and focus.
        if(getChildCount()==0){
            show(render.apply(filter.get()),Ui.MATCH,0,0);
            return;
        }
        waiting=true;
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        int requested=generation;
        pending=()->{
            pending=null;
            if(!ui.onPage(this))return;
            ForkJoinPool.commonPool().execute(()->{
                List<T> items=filter.get();
                getContext().getMainExecutor().execute(()->{
                    if(requested!=generation || !ui.onPage(this))return;
                    waiting=false;
                    setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_AUTO);
                    show(render.apply(items),Ui.MATCH,0,6);
                });
            });
        };
        postDelayed(pending,85);
    }
    private void clearPending(){
        generation++;
        if(pending!=null){removeCallbacks(pending);pending=null;}
    }
    @Override protected void onDetachedFromWindow(){clearPending();super.onDetachedFromWindow();}
}
