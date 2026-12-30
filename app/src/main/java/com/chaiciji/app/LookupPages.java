package com.chaiciji.app;

import android.os.Bundle;
import android.text.*;
import android.view.*;
import android.widget.*;
import java.util.*;
import static com.chaiciji.app.Rules.*;
import static com.chaiciji.app.Ui.*;

/** Dictionary views never reveal a pack, change ownership or start a CET review. */
final class LookupPages {
    private final Screens s;
    private final MainActivity a;
    private final Ui u;
    private String query="";
    private int selected;
    LookupPages(Screens screens){s=screens;a=s.a;u=s.u;}
    View button(){return u.tool(SEARCH,"搜索单词",()->{
        query="";s.resetPosition("lookupRows");open();u.pageFeedback(HapticPolicy.Cue.SELECT);
    });}
    void save(Bundle b){
        if("lookup".equals(s.route) || "lookupDetail".equals(s.route) || "bookName".equals(s.route)){
            b.putString("lookupQuery",query);b.putInt("lookupWord",selected);
        }
    }
    void restoreContext(Bundle b){
        query=b.getString("lookupQuery","");selected=b.getInt("lookupWord");
    }
    void returnToWord(int id){
        Card card=a.state.word(id);
        if(card!=null)preview(card,false);else open();
    }
    boolean restore(Bundle b,String route){
        if(!route.equals("lookup") && !route.equals("lookupDetail"))return false;
        restoreContext(b);
        Card card=a.state.word(selected);
        if(route.equals("lookupDetail") && card!=null)preview(card,false);
        else open();
        return true;
    }
    private void open(){
        LinearLayout view=u.col(),row=u.row();
        u.add(view,a.bar("查单词",true,null),MATCH,60);
        u.pad(row,18,2);
        EditText input=u.field("英文、中文释义或部分拼写",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS,80);
        input.setTextSize(16);input.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
        input.setContentDescription("输入英文或中文");
        input.setText(query);input.setSelection(query.length());
        u.add(row,input,0,WRAP,1);u.gap(row,8);
        u.add(row,u.tool(CLOSE,"清空搜索",()->input.setText("")),42,42);
        u.add(view,row,MATCH,WRAP);
        TextView label=u.txt("",14,SUB,false);u.pad(label,20,12);
        label.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        u.add(view,label,MATCH,WRAP);
        SearchResults results=new SearchResults(u);
        u.add(view,results,MATCH,0,1);
        Runnable filter=()->{
            String text=query;
            Store.State snapshot=a.state;
            results.load(()->find(snapshot,text),hits->{
                if(text.trim().isEmpty()){
                    Motion.text(u,label,"可查看未收集的单词。查词不增加图鉴收集数。");
                    LinearLayout samples=u.col();u.pad(samples,19,4);
                    s.label(samples,"试试这些词");
                    for(String term:new String[]{"impossible","lead","colour","记忆"}){
                        s.entry(samples,SEARCH,term,"",()->{
                            if(!results.current(samples))return;
                            input.setText(term);input.setSelection(term.length());u.dismissKeyboard(input);
                        });
                        s.line(samples);
                    }
                    return u.scroll(samples);
                }
                Motion.text(u,label,hits.isEmpty()?"没有匹配的单词，试试更短的拼写或中文释义。":"找到 "+hits.size()+" 条结果");
                if(hits.isEmpty())return u.placeholder(SEARCH,"试试单词的一部分");
                return s.words("lookupRows",hits,word->{
                    View rowItem=result(word);
                    rowItem.setTag("lookup/"+word.id);
                    u.click(rowItem,()->{
                        if(!results.current(rowItem))return;
                        u.dismissKeyboard(input);preview(word,true,rowItem);
                    });
                    return rowItem;
                });
            });
        };
        results.watch(input,text->{query=text;s.resetPosition("lookupRows");filter.run();});
        input.setOnEditorActionListener((v,id,event)->{u.dismissKeyboard(input);return true;});
        filter.run();
        a.page(view,()->{u.dismissKeyboard(input);a.selectTab(a.tab);},false);
        s.route="lookup";
    }
    private static List<Card> find(Store.State snapshot,String text){
        if(text.trim().isEmpty())return Collections.emptyList();
        List<Card> source=snapshot.dictionary.all;
        if(!snapshot.books.terms.isEmpty()){
            source=new ArrayList<>(source);
            for(Card c:snapshot.books.terms.values()){
                Card original=snapshot.dictionary.exact(c.word);
                if(original==null || !original.meaning.equals(c.meaning))source.add(c);
            }
        }
        return Lookup.find(source,text);
    }
    private View result(Card c){
        LinearLayout item=s.panel(WHITE),line=u.row();
        u.pad(item,15,12);
        u.add(line,u.fitStart(c.word,12,19,INK,true),0,32,1);
        u.add(line,u.chip(c.level>0?"CET-"+c.level:c.id<0?"自定义":"扩展词",SOFT[c.tier],DARK[c.tier]),WRAP,27);
        u.add(item,line,MATCH,WRAP);
        TextView gloss=u.txt(c.meaning,14,SUB,false);
        gloss.setMaxLines(2);gloss.setEllipsize(TextUtils.TruncateAt.END);
        u.add(item,gloss,MATCH,WRAP);
        return item;
    }
    private void preview(Card card,boolean fresh){preview(card,fresh,null);}
    private void preview(Card card,boolean fresh,View source){
        selected=card.id;
        LinearLayout view=u.col();
        String status=card.id<0?"自定义":a.inCollection(card)?(a.collection().copies(card.id)>0?"已收集":"未收集"):"其他词书";
        u.add(view,a.bar("词典详情",true,u.chip(status,AQUA,TEAL)),MATCH,59);
        LinearLayout box=u.col();u.pad(box,17,8);
        WordSheet face=new WordSheet(u,card,0,true,null);
        u.add(box,face,MATCH,0,1);u.gap(box,10);
        u.add(box,u.button("加入单词本",MINT,INK,()->s.books.notebooks.offer(card)),MATCH,49);
        u.add(view,box,MATCH,0,1);
        s.wordDetail("lookupDetail",view,this::open,source,face);
        face.present(fresh);
    }
}
