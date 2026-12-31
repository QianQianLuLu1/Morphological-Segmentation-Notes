package com.chaiciji.app;

import android.os.Bundle;
import android.text.TextUtils;
import android.view.View;
import android.widget.*;
import java.util.*;
import static com.chaiciji.app.Rules.*;
import static com.chaiciji.app.Statistics.*;
import static com.chaiciji.app.Ui.*;
import static com.chaiciji.app.WeakWords.*;

/** Browsing and recall are read-only. A round never creates a quiz or a rating. */
final class WeakPages {
    static final String ORDER="只排已到期的词。手动优先的词排最前，随后按反复失误、单次失误、模糊、其他词的顺序复习。同一档先复习更早到期的词。\n\n"+
            "同一词书、同一模式下，近 7 天正式测试首次作答错误和自评忘记合计至少 2 次，最近一次仍答错或忘记，就算反复失误。正式答对或自评记住会解除该标记，自评模糊则按模糊处理。";
    private final Screens s;
    private final MainActivity a;
    private final Ui u;
    private int book,mode,index,next;
    private String origin;
    private final List<Entry> round=new ArrayList<>();
    private List<List<Entry>> groups;
    private WordSheet sheet;
    private boolean single;

    WeakPages(Screens screens){s=screens;a=s.a;u=s.u;}
    boolean active(){return "weakList".equals(s.route) || "weakStudy".equals(s.route) || "weakEnd".equals(s.route);}
    private List<Entry> entries(){return a.state.weak.list(book,mode);}
    private String name(int id){
        if(id==ALL_BOOKS)return "全部词书";
        if(id==CET)return WordIndex.NAMES[0];
        String name=a.state.books.get(id).name;
        return "全部词书".equals(name)?"自定义 · "+name:name;
    }
    private String source(Entry e){return name(e.book)+(e.book==CET?" · "+MODES[e.mode]:"");}
    private String reason(Entry e){
        if(e.order()==ReviewOrder.REPEATED)return "反复失误";
        return e.reason==INCORRECT?"测试答错":e.reason==FORGOT?"忘记了":"有点模糊";
    }
    void link(LinearLayout parent,int volume,int scope){
        int count=a.state.weak.list(volume,scope).size();
        s.entry(parent,REPLAY,"薄弱词","近 7 天 · "+count+" 词",()->open(volume,scope));
    }
    void open(int volume,int scope){
        origin=s.route;book=volume;mode=scope;
        list();
    }
    private void back(){
        if("report".equals(origin))s.reports.resume();
        else if("bookStats".equals(origin))s.books.stats(book);
        else a.selectTab(1);
    }
    void save(Bundle out){
        if(!active())return;
        out.putString("weakOrigin",origin);out.putInt("weakBook",book);out.putInt("weakMode",mode);
        out.putLong("weakDay",a.state.learning.date);
        if(round.isEmpty())return;
        int[] ids=new int[round.size()*2];
        for(int i=0;i<round.size();i++){
            ids[2*i]=round.get(i).book;ids[2*i+1]=round.get(i).card;
        }
        out.putIntArray("weakIds",ids);out.putInt("weakIndex",index);
        out.putBoolean("weakSingle",single);out.putInt("weakNext",next);
        if(sheet!=null){
            out.putBoolean("weakAnswer",sheet.answered);out.putBoolean("weakHint",sheet.hint);
        }
    }
    boolean restore(Bundle b,String route){
        if(!"weakList".equals(route) && !"weakStudy".equals(route) && !"weakEnd".equals(route))return false;
        origin=b.getString("weakOrigin");book=b.getInt("weakBook");mode=b.getInt("weakMode",-1);
        if(book>CET && a.state.books.get(book)==null)return false;
        if("report".equals(origin))s.reports.restoreFilters(b);
        int[] ids=b.getIntArray("weakIds");
        if(ids==null || b.getLong("weakDay")!=a.state.learning.date){list();return true;}
        for(int i=0;i<ids.length;i+=2){
            for(Entry e:entries())if(e.book==ids[i] && e.card==ids[i+1]){round.add(e);break;}
        }
        index=b.getInt("weakIndex");next=b.getInt("weakNext");single=b.getBoolean("weakSingle");
        if(!single)groups=a.state.weak.groups(a.state,book,mode);
        if(round.size()*2!=ids.length || index>=round.size())list();
        else if("weakEnd".equals(route))complete();
        else study(b.getBoolean("weakAnswer"),b.getBoolean("weakHint"),false);
        return true;
    }

    void list(){
        round.clear();sheet=null;groups=null;
        boolean inline=book==CET && u.wide();
        LinearLayout root=u.col(),top=inline?u.row():u.col();
        u.add(root,a.bar("薄弱词",true,u.tool(INFO,"薄弱词规则",()->s.notice("怎样判断薄弱词",
                "看今天和前 6 天的正式自评和首次答题。最近一次是答错、忘记或模糊，就列在这里。之后正式答对或自评记住，会移出对应模式的薄弱词。错词本仍按原规则处理。\n\n"+
                "每本词书独立统计。四六级各模式分开判断，汇总时同一张卡只列一次，显示最需巩固的模式，次数合计仍薄弱的模式。\n\n"+ORDER+
                "\n\n专项练习每组最多 5 词，不计时，也不改变学习记录。"))),MATCH,u.compact()?52:62);
        u.pad(top,19,0);
        LinearLayout summary=u.row();
        TextView title=u.fitStart(name(book),11,17,INK,true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        u.add(summary,title,0,38,1);u.gap(summary,8);
        TextView count=u.add(summary,u.fit("",10,14,TEAL,true),inline?118:134,38);
        count.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        Motion.Slot results=new Motion.Slot(u);
        u.add(top,summary,inline?0:MATCH,WRAP,inline?1:0);
        if(book==CET){
            if(inline)u.gap(top,12);
            u.add(top,u.segment(Quiz.SCOPES,mode+1,i->{
                s.saveListPosition();
                int direction=i-1>mode?1:-1;
                mode=i-1;groups=null;
                showRows(results,count,direction);
            }),inline?0:MATCH,46,inline?1.2f:0);
            if(!inline)u.gap(top,7);
        }
        u.add(root,top,MATCH,WRAP);
        u.add(root,results,MATCH,0,1);
        a.page(root,this::back,false);s.route="weakList";
        showRows(results,count,0);
    }
    private void showRows(Motion.Slot results,TextView count,int direction){
        List<Entry> rows=entries();
        Motion.text(u,count,"近 7 天 · "+rows.size()+" 词");
        LinearLayout content=u.col();
        if(rows.isEmpty()){
            u.add(content,u.placeholder(CHECK,"近 7 天暂无薄弱词\n继续学习，按时复习就好"),MATCH,0,1);
        }else{
            u.add(content,s.list("weak/"+book+"/"+mode,rows.size(),i->row(rows.get(i))),MATCH,0,1);
            LinearLayout footer=u.row();u.pad(footer,19,10);
            u.add(footer,u.fitStart("每组最多 5 词 · 不计成绩",9,13,SUB,false),0,48,1);u.gap(footer,10);
            u.add(footer,u.button("专项练习",INK,WHITE,()->start(0)),128,50);
            u.add(content,footer,MATCH,WRAP);
        }
        results.show(content,MATCH,14*direction,0);
    }
    private View row(Entry e){
        Card word=a.state.word(e.card);
        LinearLayout box=s.panel(WHITE),head=u.row();
        u.pad(box,15,13);
        TextView label=u.fitStart(word.word,13,20,INK,true);
        if(word.word.length()>16)label.setMaxLines(2);
        label.setEllipsize(TextUtils.TruncateAt.END);
        u.add(head,label,0,WRAP,1);u.gap(head,6);
        u.add(head,u.chip(reason(e),e.reason==FUZZY?SOFT[3]:BLUSH,DARK[3]),88,29);
        u.gap(head,6);u.add(head,u.icon(RIGHT,SUB),14,14);
        u.add(box,head,MATCH,WRAP);u.gap(box,6);
        TextView meaning=u.txt(word.meaning,15,INK,false);
        meaning.setMaxLines(2);meaning.setEllipsize(TextUtils.TruncateAt.END);
        u.add(box,meaning,MATCH,WRAP);u.gap(box,9);
        LinearLayout detail=u.row();
        TextView from=u.fitStart(source(e),9,13,TEAL,true);
        from.setEllipsize(TextUtils.TruncateAt.END);
        u.add(detail,from,0,24,1);u.gap(detail,6);
        u.add(detail,u.fit("答错 "+e.errors+" 次  ·  忘记 "+e.forgotten+" 次",9,13,SUB,false),0,24,1.4f);
        u.add(box,detail,MATCH,WRAP);
        u.click(box,()->{
            round.clear();round.add(e);single=true;index=0;
            study(true,false,true);
        });
        return box;
    }
    private void start(int group){
        if(groups==null)groups=a.state.weak.groups(a.state,book,mode);
        if(group>=groups.size()){list();return;}
        round.clear();round.addAll(groups.get(group));
        single=false;index=0;next=group+1;
        study(false,false,true);
    }
    private void study(boolean answer,boolean hint,boolean fresh){
        Entry e=round.get(index);
        LinearLayout body=u.col(),controls=u.col();
        u.pad(body,17,8);
        WordSheet face=new WordSheet(u,a.state.word(e.card),2,answer,null,true,e.book);
        sheet=face;
        if(hint && !answer)face.showHint();
        String after=single?"返回薄弱词":index+1==round.size()?"完成练习":"下一个";
        TextView action=u.button(answer?after:"查看答案",MINT,INK,()->{});
        action.setOnClickListener(v->{
            if(sheet!=face || !u.onPage(face))return;
            if(!face.answered){face.showAnswer();Motion.text(u,action,after);return;}
            if(single)list();
            else if(index+1==round.size())complete();
            else{index++;study(false,false,true);}
        });
        u.add(controls,u.fit(source(e)+"  ·  "+reason(e),9,14,SUB,true),MATCH,34);
        u.add(controls,action,MATCH,50);
        if(u.wide()){
            u.pad(controls,12,8);
            u.add(body,u.split(face,controls,244,false),MATCH,MATCH);
        }else{
            u.add(body,face,MATCH,0,1);u.add(body,controls,MATCH,WRAP);
        }
        s.cardStep("weakStudy",single?"薄弱词详情":"专项练习",index,single?0:round.size(),body,this::list);
        face.present(fresh);
    }
    private void complete(){
        sheet=null;
        LinearLayout body=u.col(),done=s.panel(INK);
        u.add(done,u.txt("已练习 "+round.size()+" 词",24,WHITE,true),MATCH,WRAP);u.gap(done,9);
        u.add(done,u.txt("学习记录和复习时间保持不变。",15,MINT,false),MATCH,WRAP);
        u.add(body,done,MATCH,WRAP);u.gap(body,16);
        boolean more=next<groups.size();
        u.add(body,u.button(more?"下一组":"再练一遍",MINT,INK,()->start(more?next:0)),MATCH,51);
        u.gap(body,10);u.add(body,u.button("返回薄弱词",WHITE,INK,this::list),MATCH,51);
        s.subpage("weakEnd","练习完成",body,null,this::list);
    }
}
