package com.chaiciji.app;

import android.os.Bundle;
import android.text.TextUtils;
import android.view.View;
import android.widget.*;
import java.util.*;
import com.chaiciji.app.RootFamilies.Group;
import static com.chaiciji.app.Rules.*;
import static com.chaiciji.app.Ui.*;

/** The group list is derived from real card fragments, so it follows catalog updates. */
final class Topics {
    private static final String[] KINDS={"前缀",RootFamilies.ROOT,"后缀"};
    private final Screens s;
    private final MainActivity a;
    private final Ui u;
    private int kind,position;
    private String query="";
    private boolean revealed,fromRewards,onlyPending;
    private Group current;
    private List<Card> session=List.of();
    Topics(Screens screens){s=screens;a=s.a;u=s.u;}
    void save(Bundle b){
        if(s.route==null || !s.route.startsWith("topic"))return;
        b.putInt("topicKind",kind);b.putString("topicQuery",query);
        b.putBoolean("topicFamilies",fromRewards);
        if(current!=null)b.putString("topicPart",current.part);
        if("topicStudy".equals(s.route)){
            b.putBoolean("topicPending",onlyPending);
            b.putInt("topicCard",session.get(position).id);
            b.putInt("topicIndex",position);b.putBoolean("topicOpen",revealed);
        }
    }
    boolean restore(Bundle b,String route){
        if(!route.startsWith("topic"))return false;
        fromRewards=b.getBoolean("topicFamilies");
        kind=fromRewards?1:b.getInt("topicKind");query=b.getString("topicQuery","");
        if(route.equals("topicQueue")){queue();return true;}
        if(!route.equals("topics")){
            Album book=a.collection();
            for(Group g:RootFamilies.groups(book.cards,book.rewards,KINDS[kind],"",fromRewards))if(g.part.equals(b.getString("topicPart"))){
                current=g;
                if(route.equals("topicWords"))words();
                else{
                    onlyPending=b.getBoolean("topicPending");
                    session=onlyPending?g.pending():g.cards;
                    int index=b.getInt("topicIndex");
                    if(b.containsKey("topicCard")){
                        index=0;
                        while(index<session.size() && session.get(index).id!=b.getInt("topicCard"))index++;
                    }
                    if(index>=session.size())words();
                    else study(index,b.getBoolean("topicOpen"),false);
                }
                return true;
            }
        }
        index();return true;
    }
    void open(){open(false);}
    void families(){open(true);}
    private void open(boolean rewards){
        fromRewards=rewards;query="";kind=rewards?1:0;
        s.resetPosition(key());index();
    }
    private void index(){
        current=null;session=List.of();
        LinearLayout view=u.col(),top=u.col();
        u.add(view,a.bar(fromRewards?"词根家族":"词根词缀专题",true,u.tool(INFO,"专题说明",()->s.notice("怎样学构词",
                "同一片段在不同词中可能有多种含义。搜片段、中文或例词，点开专题对照记忆。这里可以自由练习。\n\n"+
                "同一词根有至少 3 个不同拼写，就组成一个家族。在本书中，每个拼写首次升金点亮一格，满 3 格点亮家族。专题练习不计分。\n\n"+
                "加入复习后，已学词提前复习，未学词优先作为本书新词。仅在正式学习中自评后计入进度，随时可取消。"))),MATCH,60);
        u.pad(top,18,4);
        EditText search=u.field("片段、含义或例词",android.text.InputType.TYPE_CLASS_TEXT|
                android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS,50);
        search.setContentDescription("搜索构词");search.setTextSize(16);search.setText(query);search.setSelection(query.length());
        LinearLayout row=u.row();u.add(row,search,0,WRAP,1);u.gap(row,5);
        u.add(row,u.tool(CLOSE,"清空搜索",()->search.setText("")),40,40);u.add(top,row,MATCH,WRAP);u.gap(top,8);
        TextView info=u.fitStart("",9,14,SUB,false);
        SearchResults results=new SearchResults(u);
        info.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        Runnable render=()->{
            Album book=a.collection();
            String category=KINDS[kind],q=query;
            boolean families=fromRewards;
            results.load(()->RootFamilies.groups(book.cards,book.rewards,category,q,families),groups->{
                String countText=families?a.bookName()+" · "+groups.size()+" 个家族":
                        a.getString(R.string.topic_count,a.bookName(),groups.size());
                Motion.text(u,info,countText);
                if(groups.isEmpty())return u.placeholder(BOOK,"没有匹配的专题，试试其他片段或类别");
                return s.list(key(),groups.size(),i->{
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
                    if(g.family()){u.gap(item,5);progress(item,g);}
                    u.click(item,()->{
                        if(!results.current(item))return;
                        u.dismissKeyboard(search);s.saveListPosition();current=g;
                        s.resetPosition(wordsKey());words();
                    });
                    return item;
                });
            });
        };
        if(!fromRewards)u.add(top,u.segment(KINDS,kind,i->{if(kind!=i){kind=i;s.resetPosition(key());render.run();}}),MATCH,44);
        LinearLayout foot=u.row();u.add(foot,info,0,45,1);
        u.add(foot,u.button("优先复习 "+a.collection().queued.size(),AQUA,TEAL,()->{u.dismissKeyboard(search);s.saveListPosition();queue();}),113,39);
        u.add(top,foot,MATCH,49);u.add(view,top,MATCH,WRAP);u.add(view,results,MATCH,0,1);
        results.watch(search,text->{query=text;s.resetPosition(key());render.run();});
        search.setOnEditorActionListener((v,action,e)->{u.dismissKeyboard(search);return true;});
        a.page(view,()->{
            u.dismissKeyboard(search);
            if(fromRewards)RewardPages.open(s);else a.selectTab(1);
        },false);s.route="topics";render.run();
    }
    private String key(){return (fromRewards?"families/":"topics/")+a.scope()+"/"+kind;}
    private String wordsKey(){return key()+"/"+current.part;}
    private void queue(){
        List<Integer> ids=new ArrayList<>(a.collection().queued.keySet());
        LinearLayout view=u.col();
        u.add(view,a.bar("优先复习",true,u.chip(a.bookName(),AQUA,TEAL)),MATCH,58);
        if(ids.isEmpty())u.add(view,u.placeholder(BOOK,"可从专题词卡或自由练习结果页加入复习"),MATCH,0,1);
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
    private void progress(LinearLayout parent,Group group){
        LinearLayout row=u.row();
        String label=(group.lit()?"家族已点亮":"词根家族")+"  ·  金卡 "+group.slots()+" / "+RootFamilies.GOAL;
        u.add(row,u.fitStart(label,9,14,group.lit()?DARK[3]:TEAL,true),0,30,1);
        for(int i=0;i<RootFamilies.GOAL;i++){
            u.gap(row,4);
            View cell=new View(a);
            cell.setBackground(u.shape(i<group.slots()?GLOW[3]:LINE,5));
            u.add(row,cell,19,9);
        }
        u.add(parent,row,MATCH,30);
    }
    private void words(){
        session=List.of();
        Group g=current;
        LinearLayout view=u.col(),top=u.col();
        u.add(view,a.bar(g.part,true,u.chip(g.cards.size()+" 张词卡",AQUA,TEAL)),MATCH,57);
        u.pad(top,19,5);
        u.add(top,u.fitStart(g.title(),11,16,INK,true),MATCH,32);
        if(g.family())progress(top,g);
        LinearLayout actions=u.row();
        u.add(actions,u.button("专题学习",MINT,INK,()->start(false,0,false)),0,49,1);
        if(g.family() && !g.lit()){
            u.gap(actions,8);
            u.add(actions,u.button("专练未升金词",AQUA,TEAL,()->start(true,0,false)),0,49,1);
        }
        u.add(top,actions,MATCH,49);
        u.add(view,top,MATCH,WRAP);u.gap(view,6);
        u.add(view,s.list(wordsKey(),g.cards.size(),i->{
            Card c=g.cards.get(i);
            LinearLayout item=s.panel(WHITE);
            u.pad(item,14,12);
            LinearLayout row=u.row();u.add(row,u.fitStart(c.word,12,19,INK,true),0,31,1);
            boolean quick=g.family() && !g.lit() && !g.counted(c);
            String state=!quick && a.collection().queued.containsKey(c.id)?"已安排":s.learned(c.id)?"已学":"未学";
            if(g.family() && g.counted(c))u.add(row,u.chip(a.collection().rewards.tier(c.id)==2?"金卡":"同拼写已升金",SOFT[3],DARK[3]),WRAP,26);
            else u.add(row,u.chip(state,AQUA,TEAL),WRAP,26);
            u.add(item,row,MATCH,WRAP);
            u.add(item,u.txt(String.join(" + ",c.morphology.parts),14,TEAL,true),MATCH,WRAP);u.gap(item,4);
            u.add(item,u.txt(c.morphology.hint,14,SUB,false),MATCH,WRAP);
            if(quick){
                u.gap(item,8);
                LinearLayout tools=u.row();
                Rewards rewards=a.collection().rewards;
                String status=rewards.tier(c.id)==0?"还未解锁闪卡":"升金进度 "+(rewards.halfway(c.id)?1:0)+" / 2";
                u.add(tools,u.fitStart(status,9,13,SUB,false),0,45,1);
                u.add(tools,s.priorityButton(c),110,45);
                u.add(item,tools,MATCH,WRAP);
            }
            u.click(item,()->start(false,i,true));return item;
        }),MATCH,0,1);
        a.page(view,this::index,false);s.route="topicWords";
    }
    private void start(boolean pending,int index,boolean answer){
        if(a.busy)return;
        onlyPending=pending;
        session=pending?current.pending():current.cards;
        study(index,answer,true);
    }
    private void study(int index,boolean answer,boolean fresh){
        position=index;revealed=answer;
        List<Card> words=session;
        LinearLayout body=u.col();
        u.pad(body,18,10);
        WordSheet card=new WordSheet(u,words.get(index),2,answer,null,true);
        u.add(body,card,MATCH,0,1);u.gap(body,10);
        String next=index+1==words.size()?"完成专题":"下一个";
        Motion.Slot controls=new Motion.Slot(u);
        Runnable priority=()->{
            LinearLayout options=u.row();
            u.add(options,s.priorityButton(words.get(index)),0,49,1);u.gap(options,8);
            u.add(options,u.button(next,MINT,INK,()->{
                if(position!=index || !u.onPage(card) || a.busy)return;
                if(index+1<words.size())study(index+1,false,true);else words();
            }),0,49,1);
            controls.show(options,MATCH,0,7);
        };
        if(answer)priority.run();
        else controls.show(u.button("查看答案",MINT,INK,()->{
            if(!u.onPage(card) || card.answered)return;
            revealed=true;card.showAnswer();priority.run();
        }),MATCH,0,7);
        u.add(body,controls,MATCH,49);
        s.cardStep("topicStudy",current.part+(onlyPending?"  ·  专练未升金词":"  ·  回想词义"),index,words.size(),body,this::words);
        card.present(fresh);
    }
}
