package com.chaiciji.app;

import android.os.Bundle;
import android.text.SpannableString;
import android.text.TextPaint;
import android.text.method.LinkMovementMethod;
import android.text.style.ClickableSpan;
import android.view.View;
import android.widget.*;
import androidx.annotation.NonNull;
import java.io.IOException;
import java.util.*;
import java.util.regex.Matcher;
import static com.chaiciji.app.Scenes.*;
import static com.chaiciji.app.Ui.*;
import static com.chaiciji.app.HapticPolicy.Cue;

/** Reading and comprehension live in the current page. Only an explicit ReviewOffer writes to a queue. */
final class ScenePages {
    private final Screens s;
    private final MainActivity a;
    private final Ui u;
    private List<Scene> catalog;
    private int book,index,revealed;
    private Scene scene;
    private int[] answers;
    private ReviewOffer offer;
    private Bundle pending;

    ScenePages(Screens screens){s=screens;a=s.a;u=s.u;}
    void open(){
        if(a.busy || a.book<0 || a.book>=Books.FIRST_CUSTOM)return;
        book=a.book;
        load("scenes",new Bundle());
    }
    private void load(String route,Bundle saved){
        if(catalog!=null){show(route,saved);return;}
        pending=saved;
        s.waiting(route,"正在打开语境材料…");
        List<Scene> loaded=new ArrayList<>();
        a.update(db->{
            try{
                List<Scene> items=Scenes.read(db.context.getAssets().open("scenes.tsv"));
                for(Scene item:items)if(!item.belongs(db.catalog.dictionary))return;
                loaded.addAll(items);
            }catch(IOException unavailable){loaded.clear();}
        },ignored->{
            pending=null;
            if(loaded.isEmpty()){
                a.selectTab(1);s.notice("无法打开语境材料","请检查应用和内置词库是否完整。");
                return;
            }
            catalog=loaded;
            show(route,saved);
        },false);
    }
    private void show(String route,Bundle saved){
        if("scenes".equals(route)){list();return;}
        for(Scene item:catalog)if(item.book()==book && item.title().equals(saved.getString("title"))){
            begin(item);
            int[] selected=saved.getIntArray("answers");
            if(selected==null || selected.length!=2 || selected[0]<-1 || selected[0]>2 ||
                    selected[1]<-1 || selected[1]>2 || selected[0]==-1 && selected[1]!=-1)break;
            answers=selected.clone();
            index=saved.getInt("question");
            if(index<0 || index>1 || index==1 && answers[0]==-1)break;
            revealed=saved.getInt("revealed");
            offer.restore(saved);
            if("sceneResult".equals(route) && answers[1]>=0)result();
            else if("sceneQuestion".equals(route))question();
            else passage();
            return;
        }
        list();
    }
    private void list(){
        scene=null;offer=null;
        LinearLayout body=u.col(),intro=s.panel(INK);
        u.add(intro,u.txt(WordIndex.NAMES[book]+"  ·  对话与短文",18,WHITE,true),MATCH,WRAP);u.gap(intro,7);
        u.add(intro,u.txt("每篇有 3 个目标词和 2 道理解题。可逐句听读、查看译文。答题不计入学习进度。",14,MINT,false),MATCH,WRAP);
        u.add(body,intro,MATCH,WRAP);u.gap(body,8);
        for(boolean dialogue:new boolean[]{true,false}){
            s.label(body,dialogue?"对话":"短文");
            for(Scene item:catalog)if(item.book()==book && item.talk()==dialogue){
                LinearLayout block=s.panel(WHITE),head=u.row();
                u.add(head,u.txt(item.title(),17,INK,true),0,WRAP,1);
                u.add(head,u.txt(item.lines().size()+" 句",14,SUB,false),WRAP,WRAP);
                u.gap(head,6);u.add(head,u.icon(RIGHT,TEAL),16,16);
                u.add(block,head,MATCH,WRAP);u.gap(block,7);
                StringJoiner words=new StringJoiner("  ·  ");
                for(Target word:item.targets())words.add(word.word());
                u.add(block,u.txt(words.toString(),15,TEAL,false),MATCH,WRAP);
                u.click(block,()->{
                    begin(item);s.resetPosition("sceneTextScroll");s.resetPosition("sceneResultScroll");
                    passage();
                });
                u.add(body,block,MATCH,WRAP);u.gap(body,9);
            }
        }
        s.subpage("scenes","语境阅读",body,null,()->a.selectTab(1));
    }
    private void begin(Scene item){
        scene=item;index=revealed=0;answers=new int[]{-1,-1};
        offer=new ReviewOffer(a,true);
        for(Target word:item.targets())offer.include(book,word.card());
    }
    private void lookup(Target target){
        Rules.Card card=a.state.dictionary.card(target.card());
        new Popups(u,card.word).word(card,null);
    }
    private void passage(){
        LinearLayout body=u.col();
        u.add(body,u.txt(WordIndex.NAMES[book]+"  ·  "+scene.type()+"  ·  点下划线词查看词卡",14,TEAL,true),MATCH,WRAP);
        u.gap(body,12);
        for(int i=0;i<scene.lines().size();i++)sentence(body,scene.lines().get(i),i);
        boolean finished=answers[1]!=-1;
        String label=finished?"查看练习结果":answers[0]==-1?"做两道理解题":"继续答题";
        u.add(body,u.button(label,INK,WHITE,()->{if(finished)result();else question();}),MATCH,52);
        s.subpage("sceneText",scene.title(),body,null,this::list);
    }
    private void sentence(LinearLayout body,Line line,int i){
        LinearLayout block=s.panel(WHITE),controls=u.row();
        String marker=scene.talk()?(i%2==0?"A":"B"):"第 "+(i+1)+" 句";
        u.add(block,u.txt(marker,13,TEAL,true),MATCH,WRAP);u.gap(block,4);
        SpannableString english=new SpannableString(line.english());
        for(Target target:scene.targets()){
            Matcher match=target.inText().matcher(english);
            while(match.find())english.setSpan(new ClickableSpan(){
                @Override public void onClick(@NonNull View view){if(u.onPage(view))lookup(target);}
                @Override public void updateDrawState(@NonNull TextPaint paint){
                    paint.setColor(u.colors.foreground(TEAL));paint.setUnderlineText(true);paint.setFakeBoldText(true);
                }
            },match.start(),match.end(),SpannableString.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        TextView text=u.txt(english,18,INK,false);
        text.setTextLocale(Locale.US);text.setLineSpacing(u.dp(3),1);
        if(english.getSpans(0,english.length(),ClickableSpan.class).length>0)
            text.setMovementMethod(LinkMovementMethod.getInstance());
        u.add(block,text,MATCH,WRAP);u.gap(block,10);
        playButton(controls,line,false,i);u.gap(controls,7);
        playButton(controls,line,true,i);u.gap(controls,7);
        TextView translation=u.txt(line.translation(),16,INK,false);
        translation.setPadding(0,u.dp(12),0,0);
        translation.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        TextView toggle=u.button("看译文",WASH,INK,()->{});
        Runnable apply=()->{
            boolean show=(revealed&(1<<i))!=0;
            String action=show?"收起译文":"看译文";
            toggle.setText(action);toggle.setContentDescription("第 "+(i+1)+" 句，"+action);
            translation.setVisibility(show?View.VISIBLE:View.GONE);
        };
        toggle.setOnClickListener(v->{if(u.onPage(v)){revealed^=1<<i;apply.run();}});apply.run();
        u.add(controls,toggle,0,48,1.2f);
        u.add(block,controls,MATCH,WRAP);u.add(block,translation,MATCH,WRAP);
        u.add(body,block,MATCH,WRAP);u.gap(body,11);
    }
    private void playButton(LinearLayout row,Line line,boolean us,int i){
        String accent=us?"美音":"英音",label="听"+accent;
        TextView button=u.button(label,AQUA,TEAL,()->{});
        button.setContentDescription("第 "+(i+1)+" 句，"+label);
        button.setOnClickListener(v->{
            if(!u.onPage(v))return;
            if(v.isSelected()){u.speech.stop();return;}
            u.speech.scene(line,us,PronunciationPanel.speed(u),status->{
                boolean playing=status==SpeechPlayer.Status.PLAYING || status==SpeechPlayer.Status.PREPARING;
                button.setSelected(playing);
                String action=playing?(status==SpeechPlayer.Status.PREPARING?"准备中":"停止"):label;
                button.setText(action);
                button.setContentDescription("第 "+(i+1)+" 句，"+(playing?accent+"，":"")+action);
                if(status==SpeechPlayer.Status.FAILED && u.onPage(button))a.toast("朗读失败，请重试");
            });
        });
        u.add(row,button,0,48,1);
    }
    private void question(){
        int current=index;
        Question q=scene.questions().get(current);
        LinearLayout body=u.col();
        u.pad(body,18,16);
        u.add(body,u.txt(scene.title()+"  ·  自由练习",15,TEAL,true),MATCH,WRAP);u.gap(body,14);
        u.add(body,u.txt(q.prompt(),21,INK,true),MATCH,WRAP);u.gap(body,16);
        boolean answered=answers[current]!=-1;
        for(int i=0;i<q.choices().size();i++){
            int choice=i;
            boolean right=answered && choice==q.correct(),wrong=answered && !right && choice==answers[current];
            String tag=right?"正确答案  ":wrong?"你的选择  ":"";
            TextView option=u.txt(tag+(char)('A'+i)+"   "+q.choices().get(i),16,INK,right);
            u.pad(option,15,15);option.setMinimumHeight(u.dp(52));
            option.setBackground(u.shape(right?AQUA:wrong?BLUSH:WHITE,16));
            if(!answered)u.click(option,()->{
                if(current!=index || answers[current]!=-1 || !u.onPage(option))return;
                answers[current]=choice;question();
                u.pageFeedback(choice==q.correct()?Cue.SUCCESS:Cue.WARNING);
            });
            u.add(body,option,MATCH,WRAP);u.gap(body,10);
        }
        if(answered){
            boolean right=answers[current]==q.correct();
            TextView feedback=u.txt((right?"回答正确":"再想一想")+"  ·  "+q.reason(),16,right?TEAL:DARK[3],true);
            feedback.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
            u.add(body,feedback,MATCH,WRAP);u.gap(body,15);
            u.add(body,u.button(index==0?"下一题":"查看练习结果",INK,WHITE,()->{
                if(current!=index || !"sceneQuestion".equals(s.route))return;
                if(current==0){index=1;question();}else result();
            }),MATCH,51);u.gap(body,9);
        }
        u.add(body,u.button("回看原文",WHITE,TEAL,this::passage),MATCH,49);
        s.quizStep("sceneQuestion","阅读理解",index,2,answered,u.scroll(body),this::passage);
    }
    private void result(){
        LinearLayout body=u.col(),intro=s.panel(INK);
        int right=0;
        for(int i=0;i<2;i++)if(answers[i]==scene.questions().get(i).correct())right++;
        u.add(intro,u.txt(scene.title()+"  ·  答对 "+right+" / 2 题",19,WHITE,true),MATCH,WRAP);u.gap(intro,8);
        u.add(intro,u.txt("自由练习不计分。可以把这篇的目标词加入本书的优先复习。",14,MINT,false),MATCH,WRAP);
        u.add(body,intro,MATCH,WRAP);u.gap(body,13);
        LinearLayout words=s.panel(WHITE);u.pad(words,15,2);
        for(Target word:scene.targets()){
            if(words.getChildCount()>0)s.line(words);
            s.entry(words,BOOK,word.word(),"查看词卡",()->lookup(word));
        }
        u.add(body,words,MATCH,WRAP);u.gap(body,12);
        offer.attach(body,false);
        u.add(body,u.button("再做一次",AQUA,TEAL,()->{
            index=0;Arrays.fill(answers,-1);s.resetPosition("sceneResultScroll");question();
        }),MATCH,49);u.gap(body,9);
        u.add(body,u.button("回看原文",WHITE,TEAL,this::passage),MATCH,49);u.gap(body,9);
        u.add(body,u.button("返回篇目",INK,WHITE,this::list),MATCH,51);
        s.subpage("sceneResult","练习完成",body,null,this::list);
    }
    void save(Bundle out){
        if(s.route==null || !s.route.startsWith("scene"))return;
        Bundle local=new Bundle();
        if(pending!=null)local.putAll(pending);
        else if(scene!=null){
            local.putString("title",scene.title());local.putInt("revealed",revealed);
            local.putIntArray("answers",answers.clone());local.putInt("question",index);
            offer.save(local);
        }
        local.putInt("book",book);
        out.putBundle("sceneData",local);
    }
    boolean restore(Bundle saved,String route){
        if(!route.startsWith("scene"))return false;
        Bundle local=saved.getBundle("sceneData");
        if(local==null)return false;
        book=local.getInt("book",-1);
        if(book<0 || book>=Books.FIRST_CUSTOM || book!=a.book)return false;
        load(route,local);return true;
    }
}
