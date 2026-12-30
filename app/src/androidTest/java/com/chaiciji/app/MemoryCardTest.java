package com.chaiciji.app;

import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import androidx.test.core.app.ActivityScenario;
import java.util.ArrayList;
import java.util.List;
import org.junit.Rule;
import org.junit.Test;
import static com.chaiciji.app.InteractionTest.await;
import static org.junit.Assert.*;

public class MemoryCardTest {
    @Rule public final TestHome home=new TestHome(0);

    private static void read(View view,List<String> labels){
        if(view.getVisibility()!=View.VISIBLE)return;
        if(view instanceof TextView)labels.add(((TextView)view).getText().toString());
        if(view instanceof ViewGroup){
            ViewGroup group=(ViewGroup)view;
            for(int i=0;i<group.getChildCount();i++)read(group.getChildAt(i),labels);
        }
    }
    private static List<String> labels(View view){
        List<String> result=new ArrayList<>();read(view,result);return result;
    }
    private static void ordered(List<String> text,String... expected){
        int previous=-1;
        for(String label:expected){
            int now=text.indexOf(label);
            assertTrue("Missing or misplaced "+label+" in "+text,now>previous);
            assertEquals("Duplicate "+label,now,text.lastIndexOf(label));
            previous=now;
        }
    }
    @Test public void memoryComesFirstOnlyAfterRevealAndDoesNotRepeat(){
        try(ActivityScenario<MainActivity> scene=ActivityScenario.launch(MainActivity.class)){
            await(scene,"我的词书");
            scene.onActivity(a->{
                for(int mode:new int[]{0,1,2}){
                    WordSheet card=new WordSheet(a.u,a.state.word(102344),mode,false,null);
                    if(mode!=0){
                        if(mode==2)card.showHint();
                        List<String> hidden=labels(card);
                        assertEquals(mode==1,hidden.contains("例句"));
                        for(String secret:new String[]{"拆词记忆","联想记忆","greed","be greedy for power","单词跟读"})
                            assertFalse(secret,hidden.contains(secret));
                        card.showAnswer();
                    }
                    card.showAnswer();
                    ordered(labels(card),card.w.meaning,"拆词记忆","greed","-y","例句","单词跟读","联想记忆","be greedy for power");
                }
                WordSheet word=new WordSheet(a.u,a.state.word(4774),2,false,null);
                assertFalse(labels(word).contains("tear a page out"));
                word.showAnswer();
                ordered(labels(word),"tear a page out","例句","例句跟读","易混词");
                WordSheet plain=new WordSheet(a.u,a.state.word(8),0,true,null);
                ordered(labels(plain),"联想记忆","abolish a tax","例句","单词跟读");
                assertFalse(labels(plain).contains("拆词记忆"));
            });
        }
    }
}
