package com.chaiciji.app;

import android.os.Bundle;
import android.text.TextUtils;
import android.view.View;
import android.widget.*;
import java.util.*;
import static com.chaiciji.app.Rules.*;
import static com.chaiciji.app.Ui.*;

/** The group list is derived from real card fragments, so it follows catalog updates. */
final class Topics {
    private static final String[] KINDS={"前缀","词根","后缀"};
    private final Screens s;
    private final MainActivity a;
    private final Ui u;
    private int kind,position;
    private boolean revealed;
    private Group current;
    private static final class Group {
        final String part;
        final List<Card> cards=new ArrayList<>();
        final Set<String> glosses=new LinkedHashSet<>();
        Group(String part){this.part=part;}
        String title(){
            List<String> distinct=new ArrayList<>(glosses);
            return String.join("、",distinct.subList(0,Math.min(3,distinct.size())))+(distinct.size()>3?"等":"");
        }
        String examples(){
            Set<String> words=new LinkedHashSet<>();
            for(Card c:cards){
                words.add(c.word);
                if(words.size()==3)break;
            }
            return String.join("   ·   ",words);
        }
    }
    Topics(Screens screens){s=screens;a=s.a;u=s.u;}
    private List<Group> groups(){
        Map<String,Group> all=new TreeMap<>();
        for(Card c:a.state.cards){
            Morphology m=c.morphology;
            if(m==null)continue;
            for(int i=0;i<m.parts.length;i++)if(m.types[i].equals(KINDS[kind])){
                Group g=all.computeIfAbsent(m.parts[i],Group::new);
                if(g.cards.isEmpty() || g.cards.get(g.cards.size()-1)!=c)g.cards.add(c);
                Collections.addAll(g.glosses,m.glosses[i].split("、"));
            }
        }
        List<Group> result=new ArrayList<>(all.values());
        result.sort(Comparator.comparingInt((Group g)->g.cards.size()).reversed());
        return result;
    }
    void save(Bundle b){
        if(s.route==null || !s.route.startsWith("topic"))return;
        b.putInt("topicKind",kind);
        if(current!=null)b.putString("topicPart",current.part);
        b.putInt("topicIndex",position);b.putBoolean("topicOpen",revealed);
    }
    boolean restore(Bundle b,String route){
        if(!route.startsWith("topic"))return false;
        kind=b.getInt("topicKind");
        if(!route.equals("topics")){
            for(Group g:groups())if(g.part.equals(b.getString("topicPart"))){
                current=g;
                if(route.equals("topicWords"))words();
                else study(Math.min(g.cards.size()-1,b.getInt("topicIndex")),b.getBoolean("topicOpen"),false);
                return true;
            }
        }
        open();return true;
    }
    void open(){
        current=null;
        LinearLayout view=u.col(),top=u.col();
        u.add(view,a.bar("词根词缀专题",true,u.tool(INFO,"专题说明",()->s.notice("怎样学构词",
                "同一片段可能在不同词里表示不同含义。对照例词看具体意思，再用「专题学习」逐个回想。这里可以自由练习，不计入抽卡和每日任务。"))),MATCH,60);
        u.pad(top,18,4);
        u.add(top,u.segment(KINDS,kind,i->{if(kind!=i){kind=i;open();}}),MATCH,44);
        List<Group> groups=groups();
        u.add(top,u.fitStart("共 "+groups.size()+" 组  ·  按关联词卡数排列",10,14,SUB,false),MATCH,39);
        u.add(view,top,MATCH,WRAP);
        u.add(view,s.list("topics/"+kind,groups.size(),i->{
            Group g=groups.get(i);
            LinearLayout item=s.panel(WHITE),head=u.row();
            u.pad(item,15,12);
            u.add(head,u.fitStart(g.part,12,21,TEAL,true),0,30,1);
            u.add(head,u.chip(g.cards.size()+" 张",AQUA,TEAL),WRAP,26);
            u.add(item,head,MATCH,WRAP);
            u.add(item,u.txt(g.title(),15,INK,true),MATCH,WRAP);u.gap(item,5);
            TextView sample=u.txt(g.examples(),14,SUB,false);
            sample.setSingleLine();sample.setEllipsize(TextUtils.TruncateAt.END);
            u.add(item,sample,MATCH,WRAP);
            u.click(item,()->{current=g;words();});return item;
        }),MATCH,0,1);
        a.page(view,s::study,false);s.route="topics";
    }
    private void words(){
        Group g=current;
        LinearLayout view=u.col(),top=u.col();
        u.add(view,a.bar(g.part,true,u.chip(g.cards.size()+" 张词卡",AQUA,TEAL)),MATCH,57);
        u.pad(top,19,5);
        u.add(top,u.fitStart(g.title(),11,16,INK,true),MATCH,32);
        u.add(top,u.button("专题学习",MINT,INK,()->study(0,false,true)),MATCH,49);
        u.add(view,top,MATCH,WRAP);u.gap(view,6);
        u.add(view,s.list("topicWords/"+kind+"/"+g.part,g.cards.size(),i->{
            Card c=g.cards.get(i);
            LinearLayout item=s.panel(WHITE);
            u.pad(item,14,12);
            u.add(item,u.txt(c.word,19,INK,true),MATCH,WRAP);
            u.add(item,u.txt(String.join(" + ",c.morphology.parts),14,TEAL,true),MATCH,WRAP);u.gap(item,4);
            u.add(item,u.txt(c.morphology.hint,14,SUB,false),MATCH,WRAP);
            u.click(item,()->study(i,true,true));return item;
        }),MATCH,0,1);
        a.page(view,this::open,false);s.route="topicWords";
    }
    private void study(int index,boolean answer,boolean fresh){
        position=index;revealed=answer;
        List<Card> words=current.cards;
        LinearLayout root=u.col(),body=u.col();
        u.add(root,a.bar(current.part+"  ·  回想词义",true,u.chip((index+1)+" / "+words.size(),AQUA,TEAL)),MATCH,54);
        u.pad(body,18,10);
        WordSheet card=new WordSheet(u,words.get(index),2,answer,null,true);
        u.add(body,card,MATCH,0,1);u.gap(body,10);
        String next=index+1==words.size()?"完成专题":"下一个";
        TextView action=u.button(answer?next:"查看答案",MINT,INK,()->{});
        action.setOnClickListener(v->{
            if(!revealed){revealed=true;card.showAnswer();action.setText(next);}
            else if(index+1<words.size())study(index+1,false,true);
            else words();
        });
        u.add(body,action,MATCH,49);u.add(root,body,MATCH,0,1);
        a.page(root,this::words,false);s.route="topicStudy";card.present(fresh);
    }
}
