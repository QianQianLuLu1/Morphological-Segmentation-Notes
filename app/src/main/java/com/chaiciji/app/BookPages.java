package com.chaiciji.app;

import android.os.Bundle;
import android.text.*;
import android.view.*;
import android.widget.*;
import java.time.LocalDate;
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
    void sample(int book,List<Quiz.Question> questions,boolean fromReport){
        id=book;quiz.sample(questions,fromReport);
    }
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
        else if(route.equals("bookPriority") && book().custom())priority();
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
            "bookSummary".equals(s.route) || quiz.inQuickQuiz() ||
            "bookLearn".equals(s.route) || "bookPlan".equals(s.route) || "bookStats".equals(s.route);}
    void newDay(){
        if("bookShelf".equals(s.route))shelf();
        else if("bookStats".equals(s.route) && book()!=null)stats();
        else if("bookPlan".equals(s.route)){
            Bundle draft=new Bundle();plan.save(draft);plan.open(draft);
        }else if(quiz.inQuickQuiz())quiz.finishQuickQuiz();
        else if(book()!=null)dashboard();else shelf();
    }
    void tick(){
        if("bookDashboard".equals(s.route) && book()!=null)s.dashboard.refresh(book(),System.currentTimeMillis());
        if("bookPlan".equals(s.route) && book()!=null)plan.refreshTiming();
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
                u.add(tile,u.track("shelf/"+v.id,v.learned.size(),v.words.size(),DARK[slot-1],WHITE),MATCH,6);u.gap(tile,6);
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
        LinearLayout body=u.col();
        s.dashboard.daily(body,v,u.compact(),()->{
            long now=System.currentTimeMillis();
            if(v.date!=Learning.day(now)){a.update(null,ignored->dashboard());return;}
            if(v.words.isEmpty())notebooks.manual(0,null);
            else if(StudyHome.offerQuickQuiz(v,now))quiz.quickQuiz();
            else if(v.needed()==0 && v.due(now)==0)stats();
            else start(TODAY);
        });
        s.dashboard.shortcuts(body,u.compact(),v,()->quiz.setup(false),()->list(4),this::stats);
        if(!v.custom())s.dashboard.topics(body);
        LinearLayout links=s.panel(WHITE);u.pad(links,14,2);
        if(v.custom() && v.words.stream().anyMatch(c->c.morphology!=null)){
            s.dashboard.parts(links);
            s.line(links);
        }
        if(!v.customPriority.isEmpty()){
            s.entry(links,REPLAY,"优先复习",v.customPriority.size()+" 词",this::priority);
            s.line(links);
        }
        s.entry(links,SEARCH,"浏览与查词",progress(v),()->list(0));
        u.add(body,links,MATCH,WRAP);u.gap(body,11);
        if(!v.words.isEmpty()){
            LinearLayout more=s.dashboard.more(body),buttons=u.row();
            u.add(buttons,u.button("学新词",SUN,INK,()->start(NEW)),0,49,1);u.gap(buttons,10);
            u.add(buttons,u.button("到期复习",AQUA,TEAL,()->start(DUE)),0,49,1);
            u.add(more,buttons,MATCH,WRAP);
            if(!v.custom()){u.gap(more,10);s.dashboard.games(more);}
        }
        if(v.custom()){
            LinearLayout manage=s.panel(WHITE);u.pad(manage,15,6);
            s.entry(manage,PLUS,"添加单词","",()->notebooks.manual(0,null));s.line(manage);
            s.entry(manage,ARCHIVE,"导入单词","TXT / CSV",notebooks::instructions);s.line(manage);
            s.entry(manage,BOOK,"管理词书","更名或删除",notebooks::manage);
            u.add(body,manage,MATCH,WRAP);
        }
        LinearLayout root=u.col(),tools=u.row();
        u.add(tools,u.button("我的词书",AQUA,TEAL,this::shelf),94,42);u.gap(tools,5);
        u.add(tools,s.lookup.button(),42,42);
        u.add(tools,u.tool(INFO,"词书复习规则",()->s.notice("词书复习规则",
                "先回想词义，再翻开答案并自评。\n\n忘记了 · 15 分钟后复习\n有点模糊 · 6 小时后复习\n记住了 · 3 天后复习，连续记住间隔加倍，上限 60 天。\n\n忘记或测试答错会进入本书错词。答对一次或连续两次记住会移出。测试答错时，下一次复习最晚提前到明天。\n\n近 7 天最近一次记录是正式答错时，下次自评记住后先隔 3 天再复习，之后恢复正常间隔。\n\n"+WeakPages.ORDER)),42,42);
        u.add(root,a.bar(v.name,false,tools),MATCH,63);
        body.setPadding(u.dp(19),u.dp(5),u.dp(19),u.dp(26));
        ScrollView scroll=u.scroll(body);u.behindNavigation(scroll);u.add(root,scroll,MATCH,0,1);
        a.page(root,null,true);s.route="bookDashboard";s.resumeReading(scroll,"bookScroll/"+id);
    }
    void stats(int book){id=book;stats();}
    private void stats(){
        int volume=id;
        Statistics.FollowUp[] sample=new Statistics.FollowUp[1];
        a.update(db->sample[0]=Statistics.FollowUp.read(db.getReadableDatabase(),volume,-1,LocalDate.now().toEpochDay()),
                token->showStats(sample[0]),false);
    }
    private void showStats(Statistics.FollowUp sample){
        Volume v=book();
        if(v==null){shelf();return;}
        LinearLayout body=u.col(),hero=s.panel(INK);
        u.add(hero,u.txt(progress(v)+" 词",21,WHITE,true),MATCH,WRAP);u.gap(hero,12);
        u.add(hero,u.track("stats/"+v.id,v.learned.size(),v.words.size(),MINT,0x44ffffff),MATCH,7);
        u.gap(hero,10);
        u.add(hero,u.txt("学习中 "+(v.learned.size()-v.mastered)+" 词  ·  学习 "+v.days+" 天",15,MINT,true),MATCH,WRAP);
        u.add(body,hero,MATCH,WRAP);
        s.drills.panel(body,id,-1,v.learned.size(),v.mastered);u.gap(body,13);
        LinearLayout info=s.panel(WHITE);
        int reviews=0;
        for(Progress p:v.learned.values())reviews+=p.reviews-1;
        String when=Today.nextReview(a.state,v.id,System.currentTimeMillis());
        String rate=v.answered==0?"暂无":Math.round(v.right*100f/v.answered)+"%";
        for(String line:new String[]{"今日新学 "+v.fresh+" 词，复习 "+v.repeated+" 次","累计复习 "+reviews+" 次","下次复习  "+when,
                "测试答对 "+v.right+" / "+v.answered+" 题","正确率  "+rate,"本书错词 "+v.mistakes.size()+" 词"}){
            TextView t=u.txt(line,16,INK,true);u.pad(t,2,10);u.add(info,t,MATCH,WRAP);
        }
        s.line(info);u.gap(info,9);s.reports.delayedScore(info,sample);u.gap(info,10);
        s.line(info);s.weak.link(info,id,-1);
        u.add(body,info,MATCH,WRAP);
        u.gap(body,13);
        u.add(body,u.button("学习日历与成绩",AQUA,TEAL,()->s.reports.open(v.id)),MATCH,48);u.gap(body,12);
        u.add(body,u.txt("测试只统计本词书已提交的答案。自评掌握和实测确认分开显示，实测结果不改变自评次数。",14,SUB,false),MATCH,WRAP);
        s.subpage("bookStats","本书统计",body,null,this::dashboard);
    }
    private String key(){return "bookList/"+id;}
    private void priority(){
        Volume v=book();
        List<Integer> ids=new ArrayList<>(v.customPriority.keySet());
        LinearLayout root=u.col();
        u.add(root,a.bar("优先复习",true,u.chip(ids.size()+" 词",AQUA,TEAL)),MATCH,58);
        if(ids.isEmpty())u.add(root,u.placeholder(BOOK,"本书暂无优先复习的词"),MATCH,0,1);
        else u.add(root,s.list("bookPriority/"+id,ids.size(),i->{
            Card card=v.user.get(ids.get(i));
            LinearLayout item=s.panel(WHITE),row=u.row();
            u.add(row,u.fitStart(card.word,12,20,INK,true),0,42,1);
            u.add(row,cancelPriority(card.id,this::priority),106,46);
            u.add(item,row,MATCH,WRAP);
            u.add(item,u.txt(v.learned.containsKey(card.id)?"提前复习":"优先新词",14,TEAL,true),MATCH,WRAP);
            u.gap(item,5);u.add(item,u.txt(card.meaning,15,SUB,false),MATCH,WRAP);
            return item;
        }),MATCH,0,1);
        a.page(root,this::dashboard,false);s.route="bookPriority";
    }
    private TextView cancelPriority(int card,Runnable refresh){
        int volume=id;
        TextView button=u.button("取消复习",AQUA,TEAL,()->{});
        button.setOnClickListener(view->{
            if(a.busy || !u.onPage(view) || volume!=id)return;
            View page=u.currentPage;
            a.update(db->Priority.set(db,volume,card,1,false,System.currentTimeMillis()),session->{
                // A scroll can recycle the tapped row before the write completes.
                if(page!=u.currentPage)return;
                if(refresh!=null)refresh.run();else view.setVisibility(View.GONE);
                a.toast("已取消优先安排");
                if(u.haptics.current(session))u.haptics.fire(HapticPolicy.Cue.CONFIRM);
            });
        });
        return button;
    }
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
        SearchResults hits=new SearchResults(u);
        TextView count=u.fitStart("",10,14,SUB,true);
        count.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        Runnable filterWords=()->{
            String text=query;
            int type=filter;
            long now=System.currentTimeMillis();
            hits.load(()->matches(v,text,type,now),found->{
                Motion.text(u,count,a.getString(R.string.book_matches,found.size()));
                if(found.isEmpty())return u.placeholder(SEARCH,type==4?"没有匹配的错词":"没有匹配的单词");
                return s.words(key(),found,card->{
                    Progress p=v.learned.get(card.id);
                    LinearLayout item=s.panel(WHITE),header=u.row();u.pad(item,14,10);
                    u.add(header,u.fitStart(card.word,11,19,INK,true),0,33,1);u.gap(header,6);
                    String label=v.mistakes.contains(card.id)?"错词":p==null?"未学":p.due<=now?"到期":
                            p.streak>=2?a.state.mastery.cardLabel(v.id,card.id):"已学";
                    u.add(header,u.chip(label,AQUA,TEAL),WRAP,28);
                    u.add(item,header,MATCH,WRAP);
                    TextView gloss=u.txt(card.meaning,14,SUB,false);
                    gloss.setMaxLines(2);gloss.setEllipsize(TextUtils.TruncateAt.END);u.add(item,gloss,MATCH,WRAP);
                    item.setTag(key()+"/"+card.id);
                    u.click(item,()->{
                        if(!hits.current(item))return;
                        u.dismissKeyboard(input);detail(card.id,true,item);
                    });return item;
                });
            });
        };
        u.add(box,u.segment(FILTERS,filter,i->{filter=i;s.resetPosition(key());filterWords.run();}),MATCH,44);
        LinearLayout foot=u.row();u.add(foot,count,0,42,1);
        if(!v.mistakes.isEmpty())u.add(foot,u.button("错词练习",AQUA,TEAL,()->{u.dismissKeyboard(input);quiz.setup(true);}),104,39);
        u.add(box,foot,MATCH,WRAP);u.add(root,box,MATCH,WRAP);u.add(root,hits,MATCH,0,1);
        hits.watch(input,text->{query=text;s.resetPosition(key());filterWords.run();});
        input.setOnEditorActionListener((view,action,event)->{u.dismissKeyboard(input);return true;});
        filterWords.run();
        a.page(root,()->{u.dismissKeyboard(input);dashboard();},false);s.route="bookList";
    }
    private static List<Card> matches(Volume v,String text,int type,long now){
        if(type==0 && text.trim().isEmpty())return v.words;
        List<Card> found=new ArrayList<>();
        for(Card card:text.trim().isEmpty()?v.words:Lookup.find(v.words,text)){
            Progress p=v.learned.get(card.id);
            if(type==0 || type==1 && p==null || type==2 && p!=null ||
                    type==3 && p!=null && p.due<=now || type==4 && v.mistakes.contains(card.id))found.add(card);
        }
        return found;
    }
    void detail(int word,boolean fresh){detail(word,fresh,null);}
    private void detail(int word,boolean fresh,View source){
        selected=word;Card c=card(word);
        if(c==null){browse();return;}
        LinearLayout root=u.col(),box=u.col(),actions=u.row();
        u.add(root,a.bar("单词详情",true,null),MATCH,54);
        u.pad(box,17,8);
        WordSheet face=new WordSheet(u,c,0,true,null);
        u.add(box,face,MATCH,0,1);u.gap(box,10);
        if(book().custom()){
            if(book().customPriority.containsKey(word)){
                u.add(actions,cancelPriority(word,null),0,47,1);u.gap(actions,8);
            }
            u.add(actions,u.button("编辑释义",AQUA,TEAL,()->notebooks.manual(word,null)),0,47,1);u.gap(actions,8);
            u.add(actions,u.button("移出词书",BLUSH,INK,()->notebooks.remove(word)),0,47,1);
        }else{
            u.add(actions,s.priorityButton(c),0,47,1);u.gap(actions,8);
            u.add(actions,u.button("加入单词本",MINT,INK,()->notebooks.offer(c)),0,47,1);
        }
        u.add(box,actions,MATCH,WRAP);
        u.add(root,box,MATCH,0,1);
        s.wordDetail("bookDetail",root,this::browse,source,face);
        face.present(fresh);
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
        if(next==null && (session==NEW || session==TODAY && v.needed()>0))
            next=v.next(a.state.dictionary,false,now,s.studyPages.familiarity(v.id));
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
        LinearLayout box=u.col();
        Motion.Slot controls=new Motion.Slot(u);
        u.pad(box,u.compact()?12:17,7);
        WordSheet sheet=WordSheet.study(u,c,2,answer,null);
        u.add(box,sheet,MATCH,0,1);u.gap(box,9);
        Runnable grades=()->{
            if(revision==0)sheet.showPriorStudy(s.studyPages.familiarity(id),id);
            LinearLayout actions=u.row();
            String[] names={"忘记了","有点模糊","记住了"};
            int[] colors={BLUSH,SUN,MINT};
            Progress current=book().learned.getOrDefault(c.id,new Progress(c.id,0,0,0));
            boolean missed=a.state.weak.afterMiss(id,-1,c.id);
            for(int i=0;i<3;i++){
                int grade=i;
                if(i>0)u.gap(actions,7);
                LinearLayout option=s.gradeOption(names[i],colors[i],nextInterval(current,1,i,missed),true);
                u.click(option,()->{
                    if(u.onPage(sheet))grade(c,grade);
                });
                u.add(actions,option,0,50,1);
            }
            controls.show(actions,MATCH,0,7);
        };
        if(answer)grades.run();
        else controls.show(u.button("查看答案",INK,WHITE,()->{
            if(sheet.answered || !u.onPage(sheet))return;
            revealed=true;sheet.showAnswer();grades.run();
        }),MATCH,0,7);
        u.add(box,controls,MATCH,50);
        s.cardStep("bookLearn",revision>0?"词书复习":"词书学习",completed,limit,box,this::dashboard);
        sheet.present(fresh);
        a.startTiming(fresh);
    }
    private void grade(Card c,int grade){
        if(a.busy || c.id!=selected || !revealed)return;
        long now=System.currentTimeMillis();
        if(book().date!=Learning.day(now)){a.update(null,ignored->dashboard());return;}
        int book=id,expected=revision;
        u.speech.stop();
        long elapsed=a.studyElapsed();
        boolean[] saved={false};
        a.updateLearning(db->saved[0]=Books.grade(db,book,c.id,expected,grade,now,elapsed),token->{
            if(!saved[0]){dashboard();a.toast("本词进度已变化，请重新进入学习");return;}
            completed++;if(grade==2)remembered++;
            advance();
        });
    }
    private void summary(){
        LinearLayout body=u.col(),hero=s.panel(INK);
        u.add(hero,u.txt("完成 "+completed+" 词",24,WHITE,true),MATCH,WRAP);u.gap(hero,8);
        u.add(hero,u.txt("记住了 "+remembered+" 词 · 复习时间已更新",15,MINT,true),MATCH,WRAP);
        s.dashboard.weekly(hero);
        u.add(body,hero,MATCH,WRAP);u.gap(body,17);
        Volume v=book();
        boolean quick=!v.custom() && v.fresh+v.repeated>0;
        if(quick){
            u.add(body,u.button("测测今天学的词",MINT,INK,quiz::quickQuiz),MATCH,52);u.gap(body,8);
            u.add(body,u.txt("从今天新学和复习的词中出最多 5 题。已答题目计入本书测试，错词最晚明天复习，打卡保留。",14,SUB,false),MATCH,WRAP);
            u.gap(body,16);
        }
        if(!v.custom())s.dashboard.earnings(body,v.id);
        u.add(body,u.button("词书测试",quick?AQUA:MINT,quick?TEAL:INK,()->quiz.setup(false)),MATCH,50);u.gap(body,10);
        u.add(body,u.button("返回词书",WHITE,INK,this::dashboard),MATCH,50);
        s.subpage("bookSummary","本轮完成",body,null,this::dashboard);
    }
}
