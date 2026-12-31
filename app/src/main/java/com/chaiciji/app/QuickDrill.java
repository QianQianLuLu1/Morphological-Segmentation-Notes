package com.chaiciji.app;

import android.app.Dialog;
import android.graphics.Rect;
import android.os.Bundle;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.concurrent.ThreadLocalRandom;
import static com.chaiciji.app.Ui.*;
import static com.chaiciji.app.HapticPolicy.Cue;

/** A single optional puzzle over a revealed card. The host owns navigation and grading. */
final class QuickDrill {
    static final String TITLE="试着拼一次";
    private final MainActivity a;
    private final Ui u;
    private final Rules.Card word;
    private final LinearLayout body;
    private final ReviewOffer review;
    private final boolean drawing;
    private Dialog dialog;
    private Drill.Puzzle puzzle;
    private long seed;
    private String answer;

    QuickDrill(MainActivity activity,Rules.Card word,int book,boolean drawing){
        a=activity;u=a.u;this.word=word;this.drawing=drawing;
        body=u.col();
        review=new ReviewOffer(a);
        if(drawing)review.include(book,word.id);
    }
    void open(Bundle saved,Runnable closed){
        u.speech.stop();
        if(saved==null)seed=nextSeed();
        else{
            seed=saved.getLong("seed");answer=saved.getString("answer");
            review.restore(saved);
        }
        if(answer==null)question(saved==null?null:saved.getIntArray("chosen"));
        else feedback();
        dialog=new Popups(u,TITLE,saved==null?Cue.SELECT:null).content(body,closed);
    }
    Bundle save(){
        Bundle out=new Bundle();
        out.putLong("seed",seed);out.putString("answer",answer);
        if(puzzle!=null)out.putIntArray("chosen",puzzle.selection());
        review.save(out);
        return out;
    }
    private static long nextSeed(){return ThreadLocalRandom.current().nextLong();}
    private void question(int[] chosen){
        body.removeAllViews();
        LinearLayout prompt=u.col();u.pad(prompt,13,12);prompt.setBackground(u.shape(AQUA,16));
        u.add(prompt,u.mid(Quiz.definition(word),19,INK,true),MATCH,WRAP);u.gap(prompt,6);
        u.add(prompt,u.mid("选出 "+word.morphology.parts.length+" 个词块，留下 1 个干扰项",14,TEAL,false),MATCH,WRAP);
        u.add(body,prompt,MATCH,WRAP);u.gap(body,14);
        puzzle=new Drill.Puzzle(word,a.state.dictionary.all,seed);
        DrillTiles.add(u,body,puzzle,chosen,this::submit);
        u.gap(body,9);
        LinearLayout actions=u.row();
        u.add(actions,u.button("查看答案",WASH,TEAL,()->submit("")),0,48,1);u.gap(actions,8);
        u.add(actions,u.button("返回卡片",WHITE,INK,this::close),0,48,1);
        u.add(body,actions,MATCH,WRAP);
    }
    private void submit(String value){
        if(answer!=null || dialog!=u.modal || a.busy)return;
        answer=value;puzzle=null;
        feedback();
        scrollToStart();
        u.haptics.fire(word.word.equals(value)?Cue.SUCCESS:Cue.WARNING);
    }
    private void feedback(){
        body.removeAllViews();
        boolean right=word.word.equals(answer);
        LinearLayout box=u.col();u.pad(box,14,12);box.setBackground(u.shape(right?AQUA:BLUSH,16));
        String result=right?"回答正确":answer.isEmpty()?"已查看答案":"回答错误";
        TextView verdict=u.txt(result,16,right?TEAL:DARK[3],true);
        verdict.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        u.add(box,verdict,MATCH,WRAP);
        if(!right && !answer.isEmpty()){
            u.gap(box,5);u.add(box,u.txt("你的答案  "+answer,14,INK,false),MATCH,WRAP);
        }
        u.gap(box,6);u.add(box,u.txt(word.word,22,INK,true),MATCH,WRAP);u.gap(box,6);
        u.add(box,u.txt(String.join(" + ",word.morphology.parts),16,INK,true),MATCH,WRAP);
        u.add(body,box,MATCH,WRAP);u.gap(body,12);
        u.add(body,u.txt(word.morphology.hint,16,INK,false),MATCH,WRAP);u.gap(body,10);
        if(drawing && (!right || review.added()))review.attach(body,false);
        else{
            String note=drawing?"本题不计分，返回后继续拆卡。":"本题不计分，返回原词卡自评后安排复习。";
            u.add(body,u.txt(note,14,SUB,false),MATCH,WRAP);u.gap(body,14);
        }
        u.add(body,u.button("返回卡片",INK,WHITE,this::close),MATCH,49);u.gap(body,8);
        u.add(body,u.button("再拼一次",WASH,TEAL,()->{
            if(dialog!=u.modal || a.busy)return;
            seed=nextSeed();answer=null;question(null);scrollToStart();
        }),MATCH,48);
    }
    private void scrollToStart(){
        // The submit button can be several screens below the prompt in landscape.
        body.post(()->{
            if(dialog==u.modal && body.isShown())
                body.requestRectangleOnScreen(new Rect(0,0,body.getWidth(),1),true);
        });
    }
    void close(){if(dialog!=null && dialog==u.modal)dialog.dismiss();}
}
