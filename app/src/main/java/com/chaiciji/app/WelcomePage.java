package com.chaiciji.app;

import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.*;
import java.io.IOException;
import static com.chaiciji.app.Ui.*;

/** One optional setup screen. An unfinished draft belongs to the window only. */
final class WelcomePage {
    private final MainActivity a;
    private final Ui u;
    private static final int[] GOALS={5,Learning.DEFAULT,20};
    private int book,goal=1;
    private EditText custom;

    WelcomePage(MainActivity owner){a=owner;u=a.u;}

    void save(Bundle out){
        out.putInt("welcomeBook",book);out.putInt("welcomeGoal",goal);
        out.putString("welcomeCount",custom.getText().toString());
    }

    void show(Bundle saved){
        a.tab=1;
        if(saved!=null){
            book=saved.getInt("welcomeBook",0);
            goal=saved.getInt("welcomeGoal",1);
        }
        boolean wide=u.wide(),compact=u.compact();
        LinearLayout page=u.col(),top=u.row();
        u.pad(top,20,compact?3:6);
        u.add(top,u.icon(BOOK,TEAL),24,24);u.gap(top,8);
        u.add(top,u.fitStart("拆词记",14,20,INK,true),0,44,1);
        u.add(top,u.button("跳过",WHITE,TEAL,()->finish(true)),76,46);
        u.add(page,top,MATCH,WRAP);
        LinearLayout body=wide?u.row():u.col();
        body.setGravity(Gravity.CENTER);
        u.pad(body,wide?24:20,wide?5:compact?10:20);
        LinearLayout intro=u.col();
        u.add(intro,u.txt("从一个词开始",compact?25:29,INK,true),MATCH,WRAP);
        u.gap(intro,compact?5:9);
        u.add(intro,u.txt(wide?"词书、目标和考试日期都可稍后调整。":"拆开看懂词义，到期再复习。",16,SUB,false),MATCH,WRAP);
        u.gap(intro,compact?10:20);
        LinearLayout card=a.screens.panel(WHITE);
        if(compact)u.pad(card,15,10);
        LinearLayout sample=u.row();
        TextView word=u.fitStart("review",20,34,INK,true);
        word.setTypeface(HEAVY);
        u.add(sample,word,0,48,1);
        u.add(sample,u.chip("复习",AQUA,TEAL),68,34);
        u.add(card,sample,MATCH,WRAP);
        u.gap(card,compact?6:12);
        LinearLayout parts=u.row();
        part(parts,"re-   回",AQUA);u.gap(parts,8);
        u.add(parts,u.icon(PLUS,SUB),16,16);u.gap(parts,8);
        part(parts,"view   看",SOFT[3]);
        u.add(card,parts,MATCH,WRAP);u.gap(card,compact?8:13);
        u.add(card,u.txt("回头再看一遍，就是复习。",15,SUB,false),MATCH,WRAP);
        u.add(intro,card,MATCH,WRAP);
        u.gap(intro,compact?8:12);
        LinearLayout guide=a.screens.panel(0xffeef8f3);
        u.add(guide,u.txt("第一次学习可以这样做",15,INK,true),MATCH,WRAP);u.gap(guide,5);
        u.add(guide,u.txt("1  完成今日新词和到期复习",13,SUB,false),MATCH,WRAP);
        u.add(guide,u.txt("2  按记忆程度选择忘记、模糊或记住",13,SUB,false),MATCH,WRAP);
        u.add(guide,u.txt("3  之后可用小测和练习确认掌握",13,SUB,false),MATCH,WRAP);
        u.add(guide,u.txt("抽卡和挑战可以稍后再使用。",13,TEAL,false),MATCH,WRAP);
        u.add(intro,guide,MATCH,WRAP);
        u.add(body,intro,wide?0:MATCH,WRAP,wide?1:0);
        u.gap(body,wide?25:compact?16:26);
        LinearLayout settings=u.col();
        u.add(settings,u.txt("选择词书",18,INK,true),MATCH,WRAP);u.gap(settings,compact?5:10);
        u.add(settings,choices(WordIndex.NAMES,book,i->book=i),MATCH,compact?49:56);
        u.gap(settings,compact?10:22);
        u.add(settings,u.txt("每日新词",18,INK,true),MATCH,WRAP);u.gap(settings,compact?5:10);
        String[] options={"5 个","10 个","20 个","自定义"};
        u.add(settings,choices(options,goal,this::chooseGoal),MATCH,compact?49:56);
        custom=u.field("输入 1 到 999",InputType.TYPE_CLASS_NUMBER,3);
        if(compact)custom.setMinimumHeight(u.dp(48));
        custom.setContentDescription("每日新词数");
        if(saved!=null)custom.setText(saved.getString("welcomeCount",""));
        custom.setVisibility(goal==GOALS.length?View.VISIBLE:View.GONE);
        custom.setOnEditorActionListener((v,action,event)->{
            if(action!=EditorInfo.IME_ACTION_DONE)return false;
            finish(false);return true;
        });
        u.gap(settings,compact?6:12);u.add(settings,custom,MATCH,WRAP);
        u.gap(settings,compact?8:12);
        u.add(settings,u.button("开始学习",INK,WHITE,()->finish(false)),MATCH,compact?49:56);
        if(!wide){
            u.gap(settings,compact?10:14);
            u.add(settings,u.mid("词书和目标可随时调整，也可以稍后设置考试日期。",13,SUB,false),MATCH,WRAP);
        }
        u.add(body,settings,wide?0:MATCH,WRAP,wide?1:0);
        ScrollView scroll=u.scroll(body);scroll.setFillViewport(true);
        u.add(page,scroll,MATCH,0,1);
        a.page(page,()->finish(true),false);
    }

    private ChoiceBar choices(String[] labels,int selection,java.util.function.IntConsumer change){
        ChoiceBar bar=u.segment(labels,selection,change);
        for(int i=0;i<bar.getChildCount();i++)u.pad(bar.getChildAt(i),5,0);
        return bar;
    }

    private void part(LinearLayout row,String text,int fill){
        TextView label=u.fit(text,11,16,INK,true);
        label.setBackground(u.shape(fill,14));
        u.add(row,label,0,46,1);
    }

    private void chooseGoal(int index){
        goal=index;
        if(goal==GOALS.length){
            Reflow.visible(u,custom,true);
            custom.requestFocus();
            custom.post(()->{
                if(custom.hasFocus())a.getSystemService(InputMethodManager.class)
                        .showSoftInput(custom,InputMethodManager.SHOW_IMPLICIT);
            });
        }else{
            custom.setError(null);
            u.dismissKeyboard(custom);
            Reflow.visible(u,custom,false);
        }
    }

    private int count(){
        if(goal<GOALS.length)return GOALS[goal];
        try{return Integer.parseInt(custom.getText().toString());}
        catch(NumberFormatException ignored){return 0;}
    }

    private void finish(boolean skip){
        if(a.busy)return;
        int target=skip?Learning.DEFAULT:count(),selected=skip?0:book;
        if(target<1 || target>Learning.MAX){
            custom.setError("请输入 1 到 999 之间的整数");custom.requestFocus();return;
        }
        u.dismissKeyboard(custom);
        a.update(local->{
            if(!a.prefs.getBoolean("welcomePending",false))return;
            if(!skip){
                long now=System.currentTimeMillis();
                if(selected==0)Learning.target(local.getWritableDatabase(),target,now);
                else Books.goal(local,selected,target,null,now);
            }
            // The default startup policy follows the most recent rated book.
            // Until that first rating it follows the choice made here.
            if(!a.prefs.edit().putInt("firstBook",selected).putBoolean("welcomePending",false).commit())
                throw new IOException();
        },session->a.openBook(selected),false);
    }
}
