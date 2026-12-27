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
    private String query="";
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
        for(Card c:a.collection().cards){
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
        b.putInt("topicKind",kind);b.putString("topicQuery",query);
        if(current!=null)b.putString("topicPart",current.part);
        b.putInt("topicIndex",position);b.putBoolean("topicOpen",revealed);
    }
    boolean restore(Bundle b,String route){
        if(!route.startsWith("topic"))return false;
        kind=b.getInt("topicKind");query=b.getString("topicQuery","");
        if(route.equals("topicQueue")){queue();return true;}
        if(!route.equals("topics")){
            for(Group g:groups())if(g.part.equals(b.getString("topicPart"))){
                current=g;
                if(route.equals("topicWords"))words();
                else study(Math.min(g.cards.size()-1,b.getInt("topicIndex")),b.getBoolean("topicOpen"),false);
                return true;
            }
        }
        index();return true;
    }
    void open(){query="";kind=0;index();}
    private void index(){
        current=null;
        LinearLayout view=u.col(),top=u.col();
        u.add(view,a.bar("词根词缀专题",true,u.tool(INFO,"专题说明",()->s.notice("怎样学构词",
                "同一片段在不同词中可能有多种含义。搜片段、中文或例词，点开专题对照记忆。这里可以自由练习。\n\n加入复习后，已学词提前复习，未学词优先作为本书新词。仅在正式学习中自评后计入进度，随时可取消。"))),MATCH,60);
        u.pad(top,18,4);
        EditText search=u.field("片段、含义或例词",android.text.InputType.TYPE_CLASS_TEXT|
                android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS,50);
        search.setContentDescription("搜索构词");search.setTextSize(16);search.setText(query);search.setSelection(query.length());
        LinearLayout row=u.row();u.add(row,search,0,WRAP,1);u.gap(row,5);
        u.add(row,u.tool(CLOSE,"清空搜索",()->search.setText("")),40,40);u.add(top,row,MATCH,WRAP);u.gap(top,8);
        TextView info=u.fitStart("",9,14,SUB,false);
        FrameLayout results=new FrameLayout(a);
        Runnable render=()->{
            if(!search.isAttachedToWindow() || !"topics".equals(s.route))return;
            List<Group> groups=groups();
            String q=query.trim().toLowerCase(Locale.ROOT);
            if(!q.isEmpty()){
                groups.removeIf(g->!g.part.contains(q) && g.glosses.stream().noneMatch(t->t.contains(q)) &&
                    g.cards.stream().noneMatch(c->c.word.toLowerCase(Locale.ROOT).contains(q) || c.meaning.contains(q)));
                groups.sort(Comparator.comparingInt(g->g.part.equals(q)?0:g.part.contains(q)?1:2));
            }
            info.setText(a.getString(R.string.topic_count,a.bookName(),groups.size()));
            results.removeAllViews();
            if(groups.isEmpty())results.addView(u.placeholder(BOOK,"没有匹配的专题，试试其他片段或类别"));
            else results.addView(s.list(key(),groups.size(),i->{
            Group g=groups.get(i);
            LinearLayout item=s.panel(WHITE),head=u.row();
            u.pad(item,15,12);
            u.add(head,u.fitStart(g.part,12,21,TEAL,true),0,30,1);
            long count=g.cards.stream().filter(c->s.learned(c.id)).count();
            u.add(head,u.chip("已学 "+count+" / "+g.cards.size(),AQUA,TEAL),WRAP,26);
            u.add(item,head,MATCH,WRAP);
            u.add(item,u.txt(g.title(),15,INK,true),MATCH,WRAP);u.gap(item,5);
            TextView sample=u.txt(g.examples(),14,SUB,false);
            sample.setSingleLine();sample.setEllipsize(TextUtils.TruncateAt.END);
            u.add(item,sample,MATCH,WRAP);
            u.click(item,()->{u.dismissKeyboard(search);current=g;words();});return item;
            }));
        };
        u.add(top,u.segment(KINDS,kind,i->{if(kind!=i){kind=i;render.run();}}),MATCH,44);
        LinearLayout foot=u.row();u.add(foot,info,0,45,1);
        u.add(foot,u.button("优先复习 "+a.collection().queued.size(),AQUA,TEAL,()->{u.dismissKeyboard(search);queue();}),113,39);
        u.add(top,foot,MATCH,49);u.add(view,top,MATCH,WRAP);u.add(view,results,MATCH,0,1);
        search.addTextChangedListener(new android.text.TextWatcher(){
            public void beforeTextChanged(CharSequence v,int i,int n,int next){}
            public void onTextChanged(CharSequence v,int i,int n,int next){}
            public void afterTextChanged(android.text.Editable value){
                query=value.toString();s.resetPosition(key());
                search.removeCallbacks(render);search.postDelayed(render,90);
            }
        });
        search.setOnEditorActionListener((v,action,e)->{u.dismissKeyboard(search);return true;});
        a.page(view,()->{u.dismissKeyboard(search);a.selectTab(1);},false);s.route="topics";search.post(render);
    }
    private String key(){return "topics/"+a.scope()+"/"+kind;}
    private void queue(){
        List<Integer> ids=new ArrayList<>(a.collection().queued.keySet());
        LinearLayout view=u.col();
        u.add(view,a.bar("优先复习",true,u.chip(a.bookName(),AQUA,TEAL)),MATCH,58);
        if(ids.isEmpty())u.add(view,u.placeholder(BOOK,"还没有安排，翻开专题词卡后可加入复习"),MATCH,0,1);
        else u.add(view,s.list("priority/"+a.scope(),ids.size(),i->{
            int id=ids.get(i);
            Card c=a.collectedWord(id);
            LinearLayout item=s.panel(WHITE),row=u.row();
            u.add(row,u.fitStart(c.word,12,20,INK,true),0,39,1);
            u.add(row,s.priorityButton(c,this::queue),112,45);u.add(item,row,MATCH,WRAP);
            u.add(item,u.txt(s.learned(id)?"提前复习":"优先新词",14,TEAL,true),MATCH,WRAP);u.gap(item,5);
            u.add(item,u.txt(c.meaning,15,SUB,false),MATCH,WRAP);return item;
        }),MATCH,0,1);
        a.page(view,this::index,false);s.route="topicQueue";
    }
    private void words(){
        Group g=current;
        LinearLayout view=u.col(),top=u.col();
        u.add(view,a.bar(g.part,true,u.chip(g.cards.size()+" 张词卡",AQUA,TEAL)),MATCH,57);
        u.pad(top,19,5);
        u.add(top,u.fitStart(g.title(),11,16,INK,true),MATCH,32);
        u.add(top,u.button("专题学习",MINT,INK,()->study(0,false,true)),MATCH,49);
        u.add(view,top,MATCH,WRAP);u.gap(view,6);
        u.add(view,s.list("topicWords/"+a.scope()+"/"+kind+"/"+g.part,g.cards.size(),i->{
            Card c=g.cards.get(i);
            LinearLayout item=s.panel(WHITE);
            u.pad(item,14,12);
            LinearLayout row=u.row();u.add(row,u.fitStart(c.word,12,19,INK,true),0,31,1);
            String state=a.collection().queued.containsKey(c.id)?"已安排":s.learned(c.id)?"已学":"未学";
            u.add(row,u.chip(state,AQUA,TEAL),WRAP,26);u.add(item,row,MATCH,WRAP);
            u.add(item,u.txt(String.join(" + ",c.morphology.parts),14,TEAL,true),MATCH,WRAP);u.gap(item,4);
            u.add(item,u.txt(c.morphology.hint,14,SUB,false),MATCH,WRAP);
            u.click(item,()->study(i,true,true));return item;
        }),MATCH,0,1);
        a.page(view,this::index,false);s.route="topicWords";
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
        LinearLayout controls=u.row();
        Runnable priority=()->{
            if(controls.getChildCount()>0)controls.removeAllViews();
            u.add(controls,s.priorityButton(words.get(index)),0,49,1);u.gap(controls,8);
            u.add(controls,action,0,49,1);
        };
        action.setOnClickListener(v->{
            if(!revealed){revealed=true;card.showAnswer();action.setText(next);priority.run();}
            else if(index+1<words.size())study(index+1,false,true);
            else words();
        });
        if(answer)priority.run();else u.add(controls,action,MATCH,49);
        u.add(body,controls,MATCH,49);u.add(root,body,MATCH,0,1);
        a.page(root,this::words,false);s.route="topicStudy";card.present(fresh);
    }
}
