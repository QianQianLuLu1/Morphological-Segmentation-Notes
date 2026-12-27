package com.chaiciji.app;

import android.os.Bundle;
import android.text.*;
import android.view.*;
import android.widget.*;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import static com.chaiciji.app.Ui.*;
import static com.chaiciji.app.Rules.*;
import static com.chaiciji.app.Books.Volume;

/** Opening a word never records a grade. Only built-in books offer collections. */
final class BookPages {
    final Screens s;
    final MainActivity a;
    final Ui u;
    final NotebookPages notebooks;
    private final BookPlanPage plan;
    private final BookQuizPages quiz;
    private int id,selected,filter;
    private String query="";
    private TextView dueLabel;
    private int session,limit,completed,remembered,revision;
    private boolean revealed;
    private static final int TODAY=0,NEW=1,DUE=2;
    private static final String[] FILTERS={"全部","未学","已学","到期","错词"};

    BookPages(Screens screens){
        s=screens;a=s.a;u=s.u;
        notebooks=new NotebookPages(this);
        quiz=new BookQuizPages(this);
        plan=new BookPlanPage(this);
    }
    Volume book(){return a.state.books.get(id);}
    Card card(int word){return book().card(a.state.dictionary,word);}
    void save(Bundle b){
        if(s.route==null || !s.route.startsWith("book"))return;
        b.putInt("book",id);b.putInt("volumeSelected",selected);b.putInt("bookFilter",filter);
        b.putString("bookQuery",query);
        b.putInt("bookSession",session);b.putInt("bookLimit",limit);
        b.putInt("bookCount",completed);b.putInt("bookRemembered",remembered);
        b.putBoolean("bookAnswer",revealed);b.putInt("bookRevision",revision);
        b.putLong("bookDay",a.state.learning.date);
        notebooks.save(b);quiz.save(b);plan.save(b);
    }
    boolean restore(Bundle b,String route){
        if(!route.startsWith("book"))return false;
        id=b.getInt("book");selected=b.getInt("volumeSelected");filter=b.getInt("bookFilter");
        query=b.getString("bookQuery","");
        if(route.equals("bookShelf"))shelf();
        else if(route.equals("bookName"))notebooks.restore(b,route);
        else if(book()==null)shelf();
        else if(route.equals("bookPlan"))plan.open(b);
        else if(route.equals("bookList"))browse();
        else if(route.equals("bookDetail") && card(selected)!=null)detail(selected,false);
        else if(route.equals("bookStats"))stats();
        else if((route.equals("bookLearn") || route.equals("bookSummary")) && b.getLong("bookDay")==a.state.learning.date){
            session=b.getInt("bookSession");limit=b.getInt("bookLimit");
            completed=b.getInt("bookCount");remembered=b.getInt("bookRemembered");
            if(route.equals("bookSummary"))summary();
            else if(card(selected)==null)dashboard();
            else if(reviews(selected)!=b.getInt("bookRevision")){completed++;advance();}
            else learn(card(selected),b.getBoolean("bookAnswer"),false);
        }else if(!notebooks.restore(b,route) && !quiz.restore(b,route))dashboard();
        return true;
    }
    boolean dated(){return "bookDashboard".equals(s.route) || "bookShelf".equals(s.route) ||
            "bookLearn".equals(s.route) || "bookPlan".equals(s.route);}
    void newDay(){
        if("bookShelf".equals(s.route))shelf();
        else if("bookPlan".equals(s.route)){
            Bundle draft=new Bundle();plan.save(draft);plan.open(draft);
        }else if(book()!=null)dashboard();else shelf();
    }
    void tick(){
        if("bookDashboard".equals(s.route) && dueLabel!=null && book()!=null)
            dueLabel.setText(a.getString(R.string.book_due,book().due(System.currentTimeMillis())));
    }
    void shelf(){
        LinearLayout body=u.col(),cet=s.panel(WHITE);
        u.pad(cet,15,4);
        s.entry(cet,CARD,"四六级学习","已收集 "+a.state.owned+" / "+a.state.cards.length,()->a.openBook(0));
        u.add(body,cet,MATCH,WRAP);u.gap(body,10);
        s.label(body,"备考词书");
        for(int k=1;k<=3;k+=2){
            LinearLayout row=u.row();
            for(int slot=k;slot<=k+1;slot++){
                Volume v=a.state.books.get(slot);
                LinearLayout tile=s.panel(SOFT[slot-1]),heading=u.row();
                u.pad(tile,14,14);
                u.add(heading,u.icon(BOOK,DARK[slot-1]),22,22);u.gap(heading,7);
                u.add(heading,u.fitStart(v.name,12,21,INK,true),0,35,1);
                u.add(heading,u.icon(RIGHT,DARK[slot-1]),16,16);
                u.add(tile,heading,MATCH,WRAP);u.gap(tile,11);
                u.add(tile,u.track(v.learned.size(),v.words.size(),DARK[slot-1],WHITE),MATCH,6);u.gap(tile,6);
                u.add(tile,u.fitStart(progress(v),9,14,DARK[slot-1],true),MATCH,25);
                u.click(tile,()->open(v.id));
                if(slot>k)u.gap(row,11);
                u.add(row,tile,0,WRAP,1);
            }
            u.add(body,row,MATCH,WRAP);u.gap(body,11);
        }
        u.add(body,u.txt("各词书单独记录学习和复习。任意一本完成当日目标，即可打卡。",14,SUB,false),MATCH,WRAP);
        u.gap(body,14);
        LinearLayout head=u.row();
        u.add(head,u.fitStart("自定义词书",12,18,INK,true),0,48,1);
        u.add(head,u.button("新建词书",MINT,INK,()->notebooks.name(false,0,null)),112,45);
        u.add(body,head,MATCH,WRAP);u.gap(body,8);
        LinearLayout customs=s.panel(WHITE);u.pad(customs,14,7);
        boolean empty=true;
        for(Volume v:a.state.books.all.values())if(v.custom()){
            if(!empty)s.line(customs);
            s.entry(customs,BOOK,v.name,progress(v),()->open(v.id));empty=false;
        }
        if(empty){
            TextView hint=u.txt("把查到的词收进自己的单词本，也可以手动录入或从 TXT、CSV 导入。",15,SUB,false);
            u.pad(hint,3,12);u.add(customs,hint,MATCH,WRAP);
        }
        u.add(body,customs,MATCH,WRAP);
        s.subpage("bookShelf","我的词书",body,u.tool(INFO,"词书说明",()->s.notice("关于词书",
                "四本备考词书按 ECDICT 考试标签整理，供参考学习。同形异义的四六级单词按义项分卡，词条数可能多于拼写数。\n\n内置词书独立抽卡、收集和解锁成就，自定义词书保留普通学习。打卡日历跨词书共享，每天只记一次。")),()->a.selectTab(a.tab));
    }
    static String progress(Volume v){return "已学 "+v.learned.size()+" / "+v.words.size();}
    void showList(){id=a.book;list(0);}
    void showPlan(){id=a.book;plan.open(null);}
    void open(int book){
        id=book;filter=0;query="";selected=0;
        a.prefs.edit().putInt("recentBook",id).apply();
        dashboard();
    }
    void dashboard(){
        Volume v=book();
        if(v==null){shelf();return;}
        a.book=id;a.tab=1;
        LinearLayout body=u.col(),hero=s.panel(INK),head=u.row();
        int count=v.due(System.currentTimeMillis());
        u.add(head,u.fitStart("今日任务",12,19,WHITE,true),0,33,1);
        u.add(head,u.fit((v.album!=null && v.album.goalToday?"本书达标  ·  ":a.state.learning.achieved?"已打卡  ·  ":"")+"连续 "+a.state.learning.streak+" 天",10,13,MINT,true),0,33,1);
        u.add(hero,head,MATCH,WRAP);u.gap(hero,9);
        if(v.plan!=null){
            u.add(hero,u.fitStart(v.reviewing()?"复习期 · 暂停自动学新词":"距考试 "+(v.plan.exam-v.date)+" 天 · 留 "+v.plan.reserve+" 天复习",
                    11,15,SUN,true),MATCH,30);u.gap(hero,8);
        }
        u.add(hero,u.track(v.fresh,v.words.isEmpty()?1:v.required,MINT,0x44ffffff),MATCH,7);
        u.gap(hero,6);LinearLayout row=u.row();
        String status=v.reviewing()?"今日复习":v.words.isEmpty()?"还没有单词":v.required==0?"新词已学完":"新词 "+v.fresh+" / "+v.required;
        u.add(row,u.fitStart(status,9,15,WHITE,true),0,29,1);
        dueLabel=u.add(row,u.fit(a.getString(R.string.book_due,count),9,14,WHITE,false),0,29,1);
        dueLabel.setGravity(Gravity.END|Gravity.CENTER_VERTICAL);
        u.add(hero,row,MATCH,WRAP);u.gap(hero,11);
        boolean empty=v.words.isEmpty();
        LinearLayout actions=u.row();
        u.add(actions,u.button(empty?"添加第一个单词":"开始今日学习",MINT,INK,
                ()->{if(empty)notebooks.manual(0,null);else start(TODAY);}),0,50,1.6f);
        if(!v.custom()){
            u.gap(actions,9);
            u.add(actions,u.button(v.album.active==null?"自己拆包":"继续拆卡",0xff3a5a52,WHITE,
                    ()->{if(v.album.active==null)a.openTab(0);else a.resumeCard();}),0,50,1);
        }
        u.add(hero,actions,MATCH,WRAP);
        u.add(body,hero,MATCH,WRAP);u.gap(body,13);
        LinearLayout buttons=u.row();
        u.add(buttons,u.button("学新词",SUN,INK,()->start(NEW)),0,49,1);u.gap(buttons,10);
        u.add(buttons,u.button("到期复习",AQUA,TEAL,()->start(DUE)),0,49,1);
        u.add(body,buttons,MATCH,WRAP);u.gap(body,13);
        if(!v.custom())s.studyPages.extras(body);
        LinearLayout stats=s.panel(WHITE);u.pad(stats,15,6);
        s.entry(stats,SEARCH,"浏览与查词",progress(v),()->list(0));s.line(stats);
        s.entry(stats,TARGET,"词书计划",v.plan==null?"每日 "+v.target+" 词":LocalDate.ofEpochDay(v.plan.exam).toString(),()->plan.open(null));s.line(stats);
        s.entry(stats,QUIZ,"词书测试",v.answered+" 题",()->quiz.setup(false));s.line(stats);
        s.entry(stats,MISTAKES,"本书错词",v.mistakes.size()+" 词",()->list(4));s.line(stats);
        s.entry(stats,GRAPH,"本书统计",v.days+" 天",this::stats);
        if(!v.custom()){s.line(stats);s.entry(stats,BOOK,"词根词缀专题","拆词记忆",s.topics::open);}
        u.add(body,stats,MATCH,WRAP);
        if(v.custom()){
            u.gap(body,14);
            LinearLayout manage=s.panel(WHITE);u.pad(manage,15,6);
            s.entry(manage,PLUS,"添加单词","",()->notebooks.manual(0,null));s.line(manage);
            s.entry(manage,ARCHIVE,"导入单词","TXT / CSV",notebooks::instructions);s.line(manage);
            s.entry(manage,BOOK,"管理词书","更名或删除",notebooks::manage);
            u.add(body,manage,MATCH,WRAP);
        }
        u.gap(body,13);
        u.add(body,u.txt("本书单独安排复习。先完成到期复习，再学满今日新词即可打卡。",13,SUB,false),MATCH,WRAP);
        LinearLayout root=u.col(),tools=u.row();
        u.add(tools,u.button("我的词书",AQUA,TEAL,this::shelf),94,42);u.gap(tools,5);
        u.add(tools,s.lookup.button(),42,42);
        u.add(tools,u.tool(INFO,"词书复习规则",()->s.notice("词书复习规则",
                "先回想词义，再翻开答案并自评。\n\n忘记了 · 15 分钟后复习\n有点模糊 · 6 小时后复习\n记住了 · 3 天后复习，连续记住间隔加倍，上限 60 天。\n\n忘记或测试答错会进入本书错词。答对一次或连续两次记住会移出。测试答错时，下一次复习最晚提前到明天。")),42,42);
        u.add(root,a.bar(v.name,false,tools),MATCH,63);
        body.setPadding(u.dp(19),u.dp(5),u.dp(19),u.dp(26));
        ScrollView scroll=u.scroll(body);u.behindNavigation(scroll);u.add(root,scroll,MATCH,0,1);
        a.page(root,null,true);s.route="bookDashboard";s.resumeReading(scroll,"bookScroll/"+id);
    }
    private void stats(){
        Volume v=book();
        LinearLayout body=u.col(),hero=s.panel(INK);
        u.add(hero,u.txt(progress(v)+" 词",21,WHITE,true),MATCH,WRAP);u.gap(hero,12);
        u.add(hero,u.track(v.learned.size(),v.words.size(),MINT,0x44ffffff),MATCH,7);
        u.gap(hero,10);
        u.add(hero,u.txt("已掌握 "+v.mastered+" 词  ·  学习 "+v.days+" 天",15,MINT,true),MATCH,WRAP);
        u.add(body,hero,MATCH,WRAP);u.gap(body,13);
        LinearLayout info=s.panel(WHITE);
        int reviews=0;long next=Long.MAX_VALUE;
        for(Progress p:v.learned.values()){reviews+=p.reviews-1;next=Math.min(next,p.due);}
        String when=next==Long.MAX_VALUE?"暂无":next<=System.currentTimeMillis()?"现在":
                DateTimeFormatter.ofPattern("MM-dd HH:mm",Locale.CHINA).format(Instant.ofEpochMilli(next).atZone(ZoneId.systemDefault()));
        String rate=v.answered==0?"暂无":Math.round(v.right*100f/v.answered)+"%";
        for(String line:new String[]{"今日新学 "+v.fresh+" 词，复习 "+v.repeated+" 次","累计复习 "+reviews+" 次","下次复习  "+when,
                "测试答对 "+v.right+" / "+v.answered+" 题","正确率  "+rate,"本书错词 "+v.mistakes.size()+" 词"}){
            TextView t=u.txt(line,16,INK,true);u.pad(t,2,10);u.add(info,t,MATCH,WRAP);
        }
        u.add(body,info,MATCH,WRAP);u.gap(body,13);
        u.add(body,u.button("学习日历与成绩",AQUA,TEAL,()->s.reports.open(v.id)),MATCH,48);u.gap(body,12);
        u.add(body,u.txt("连续两次自评记住计为掌握。测试只统计本词书已提交的答案。",14,SUB,false),MATCH,WRAP);
        s.subpage("bookStats","本书统计",body,null,this::dashboard);
    }
    private String key(){return "bookList/"+id;}
    void list(int type){query="";filter=type;s.resetPosition(key());browse();}
    private void browse(){
        Volume v=book();
        LinearLayout root=u.col(),box=u.col();
        u.add(root,a.bar("浏览与查词",true,v.custom()?u.tool(PLUS,"新单词",()->notebooks.manual(0,null)):null),MATCH,54);
        u.pad(box,18,3);
        EditText input=u.field("在本书中搜英文或中文",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS,80);
        input.setTextSize(16);input.setContentDescription("书内查词");input.setText(query);input.setSelection(query.length());
        input.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
        LinearLayout row=u.row();u.add(row,input,0,WRAP,1);u.gap(row,6);u.add(row,u.tool(CLOSE,"清空搜索",()->input.setText("")),40,40);
        u.add(box,row,MATCH,WRAP);u.gap(box,9);
        FrameLayout hits=new FrameLayout(a);
        TextView count=u.fitStart("",10,14,SUB,true);
        Runnable filterWords=()->{
            if(!input.isAttachedToWindow() || !"bookList".equals(s.route))return;
            long now=System.currentTimeMillis();
            List<Card> found=new ArrayList<>();
            for(Card card:query.trim().isEmpty()?v.words:Lookup.find(v.words,query)){
                Progress p=v.learned.get(card.id);
                if(filter==0 || filter==1 && p==null || filter==2 && p!=null ||
                        filter==3 && p!=null && p.due<=now || filter==4 && v.mistakes.contains(card.id))found.add(card);
            }
            count.setText(a.getString(R.string.book_matches,found.size()));hits.removeAllViews();
            if(found.isEmpty())hits.addView(u.mid(filter==4?"没有匹配的错词":"没有匹配的单词",15,SUB,false));
            else hits.addView(s.list(key(),found.size(),i->{
                Card card=found.get(i);Progress p=v.learned.get(card.id);
                LinearLayout item=s.panel(WHITE),header=u.row();u.pad(item,14,10);
                u.add(header,u.fitStart(card.word,11,19,INK,true),0,33,1);u.gap(header,6);
                String label=v.mistakes.contains(card.id)?"错词":p==null?"未学":p.due<=now?"到期":p.streak>=2?"掌握":"已学";
                u.add(header,u.chip(label,AQUA,TEAL),WRAP,28);
                u.add(item,header,MATCH,WRAP);
                TextView gloss=u.txt(card.meaning,14,SUB,false);
                gloss.setMaxLines(2);gloss.setEllipsize(TextUtils.TruncateAt.END);u.add(item,gloss,MATCH,WRAP);
                u.click(item,()->{u.dismissKeyboard(input);detail(card.id,true);});return item;
            }));
        };
        u.add(box,u.segment(FILTERS,filter,i->{filter=i;s.resetPosition(key());filterWords.run();}),MATCH,44);
        LinearLayout foot=u.row();u.add(foot,count,0,42,1);
        if(!v.mistakes.isEmpty())u.add(foot,u.button("错词练习",AQUA,TEAL,()->{u.dismissKeyboard(input);quiz.setup(true);}),104,39);
        u.add(box,foot,MATCH,WRAP);u.add(root,box,MATCH,WRAP);u.add(root,hits,MATCH,0,1);
        input.addTextChangedListener(new TextWatcher(){
            public void beforeTextChanged(CharSequence v,int i,int n,int next){}
            public void onTextChanged(CharSequence v,int i,int n,int next){}
            public void afterTextChanged(Editable value){
                query=value.toString();s.resetPosition(key());
                input.removeCallbacks(filterWords);input.postDelayed(filterWords,100);
            }
        });
        input.setOnEditorActionListener((view,action,event)->{u.dismissKeyboard(input);return true;});
        a.page(root,()->{u.dismissKeyboard(input);dashboard();},false);s.route="bookList";input.post(filterWords);
    }
    void detail(int word,boolean fresh){
        selected=word;Card c=card(word);
        if(c==null){browse();return;}
        LinearLayout root=u.col(),box=u.col(),actions=u.row();
        u.add(root,a.bar("单词详情",true,null),MATCH,54);
        u.pad(box,17,8);
        WordSheet face=new WordSheet(u,c,0,true,null);
        u.add(box,face,MATCH,0,1);u.gap(box,10);
        if(book().custom()){
            u.add(actions,u.button("编辑释义",AQUA,TEAL,()->notebooks.manual(word,null)),0,47,1);u.gap(actions,8);
            u.add(actions,u.button("移出词书",BLUSH,INK,()->notebooks.remove(word)),0,47,1);
        }else{
            u.add(actions,s.priorityButton(c),0,47,1);u.gap(actions,8);
            u.add(actions,u.button("加入单词本",MINT,INK,()->notebooks.offer(c)),0,47,1);
        }
        u.add(box,actions,MATCH,WRAP);
        u.add(root,box,MATCH,0,1);
        a.page(root,this::browse,false);s.route="bookDetail";face.present(fresh);
    }

    private int reviews(int word){
        Progress p=book().learned.get(word);
        return p==null?0:p.reviews;
    }
    private void start(int kind){
        Volume v=book();session=kind;completed=remembered=0;
        int due=v.due(System.currentTimeMillis());
        limit=kind==TODAY?due+v.needed():kind==DUE?due:Math.min(v.remaining(),v.needed()>0?v.needed():10);
        if(limit==0){
            if(v.words.isEmpty() && v.custom())notebooks.manual(0,null);
            else a.toast(kind==NEW?"本书新词已学完":kind==DUE?"暂时没有到期复习":"今日任务已完成，可以自由练习");
            return;
        }
        advance();
    }
    private void advance(){
        if(completed>=limit){summary();return;}
        Volume v=book();
        long now=System.currentTimeMillis();
        Card next=session==NEW?null:v.next(a.state.dictionary,true,now);
        if(next==null && (session==NEW || session==TODAY && v.needed()>0))next=v.next(a.state.dictionary,false,now);
        if(next==null){
            if(v.album!=null && v.album.active!=null && session!=DUE && v.remaining()>0 && completed==0){
                new Popups(u,"还有待揭晓的词卡").message("先完成本书的卡包，再学习剩下的新词。","继续拆卡",a::resumeCard,"稍后",null,true);
            }else summary();
            return;
        }
        learn(next,false,true);
    }
    private void learn(Card c,boolean answer,boolean fresh){
        selected=c.id;revision=reviews(selected);revealed=answer;
        LinearLayout root=u.col(),box=u.col(),actions=u.row();
        u.add(root,a.bar(revision>0?"词书复习":"词书学习",true,u.chip((completed+1)+" / "+limit,AQUA,TEAL)),MATCH,52);
        u.pad(box,u.compact()?12:17,7);
        WordSheet sheet=new WordSheet(u,c,2,answer,null,true);
        u.add(box,sheet,MATCH,0,1);u.gap(box,9);
        Runnable grades=()->{
            actions.removeAllViews();
            String[] names={"忘记了","有点模糊","记住了"};
            int[] colors={BLUSH,SUN,MINT};
            for(int i=0;i<3;i++){
                int grade=i;
                if(i>0)u.gap(actions,7);
                u.add(actions,u.button(names[i],colors[i],INK,()->grade(c,grade)),0,50,1);
            }
        };
        if(answer)grades.run();
        else u.add(actions,u.button("查看答案",INK,WHITE,()->{revealed=true;sheet.showAnswer();grades.run();}),MATCH,50);
        u.add(box,actions,MATCH,WRAP);u.add(root,box,MATCH,0,1);
        a.page(root,this::dashboard,false);s.route="bookLearn";sheet.present(fresh);
    }
    private void grade(Card c,int grade){
        if(a.busy || c.id!=selected || !revealed)return;
        long now=System.currentTimeMillis();
        if(book().date!=Learning.day(now)){a.update(null,ignored->dashboard());return;}
        int book=id,expected=revision;
        boolean checked=a.state.learning.achieved;
        u.speech.stop();
        a.update(db->Books.grade(db,book,c.id,expected,grade,now),token->{
            completed++;if(grade==2)remembered++;
            advance();
            if(!checked && a.state.learning.achieved)a.toast("今日目标已达成，打卡成功！");
        });
    }
    private void summary(){
        LinearLayout body=u.col(),hero=s.panel(INK);
        u.add(hero,u.txt("完成 "+completed+" 词",24,WHITE,true),MATCH,WRAP);u.gap(hero,8);
        u.add(hero,u.txt("记住了 "+remembered+" 词 · 复习时间已更新",15,MINT,true),MATCH,WRAP);
        u.add(body,hero,MATCH,WRAP);u.gap(body,17);
        u.add(body,u.button("词书测试",MINT,INK,()->quiz.setup(false)),MATCH,50);u.gap(body,10);
        u.add(body,u.button("返回词书",WHITE,INK,this::dashboard),MATCH,50);
        s.subpage("bookSummary","本轮完成",body,null,this::dashboard);
    }
}
