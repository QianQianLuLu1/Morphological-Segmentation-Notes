package com.chaiciji.app;

import android.os.Bundle;
import android.text.InputType;
import android.text.TextUtils;
import android.view.View;
import android.widget.*;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import static com.chaiciji.app.Rules.*;
import static com.chaiciji.app.Ui.*;
import static com.chaiciji.app.Statistics.*;
import static com.chaiciji.app.HapticPolicy.Cue;

/** Practice responses stay in the Activity. Formal samples use the regular quiz pages. */
final class DrillPages {
    private static final DateTimeFormatter STAMP=DateTimeFormatter.ofPattern("M月d日 HH:mm",Locale.CHINA);
    private final Screens s;
    private final MainActivity a;
    private final Ui u;
    private final Random random=new Random();
    private int book,mode,index,next;
    private boolean spelling;
    private String origin;
    private List<List<Mastery.Entry>> groups;
    private List<PriorityDrill.Pick> priority=Collections.emptyList();
    private static final class Item {
        final int book;
        final Card word;
        String given;
        Item(int book,Card word){this.book=book;this.word=word;}
        boolean right(boolean spelling){
            return spelling?Quiz.accepts(word,given):word.word.equals(given);
        }
    }
    private List<Item> round=new ArrayList<>();
    private EditText input;
    private Drill.Puzzle puzzle;
    private ReviewOffer review;
    private long seed;

    DrillPages(Screens screens){s=screens;a=s.a;u=s.u;}
    private boolean active(){return s.route!=null && s.route.startsWith("drill");}
    boolean dated(){return spelling && active();}
    void newDay(){leave();}
    private String title(){return !priority.isEmpty()?"优先练习":spelling?"看义拼写":"拆词练习";}
    private String source(int volume,int scope){
        if(volume==ALL_BOOKS)return "全部词书";
        if(volume==CET)return WordIndex.NAMES[0]+(scope<0?"":" · "+MODES[scope]);
        String name=a.state.books.get(volume).name;
        return "全部词书".equals(name)?"自定义 · "+name:name;
    }

    void panel(LinearLayout body,int volume,int scope,int learned,int mastered){
        Mastery.Summary result=a.state.mastery.summary(volume,scope,mastered);
        s.label(body,"掌握程度");
        android.content.res.Configuration bounds=a.getResources().getConfiguration();
        boolean stacked=bounds.screenWidthDp<360 || bounds.screenWidthDp<520 && bounds.fontScale>1.3f;
        LinearLayout box=s.panel(WHITE),counts=stacked?u.col():u.row();
        if(!stacked)counts.setGravity(android.view.Gravity.TOP);
        String key="mastery/"+volume+"/"+scope;
        metric(counts,key+"/self","自评掌握",learned==0?"暂无已学词":mastered+" / "+learned,
                mastered,learned,TEAL,stacked);
        u.gap(counts,15);
        metric(counts,key+"/measured","实测确认",result.confirmedLabel(learned),
                result.right,result.tested()==0?0:learned,DARK[1],stacked);
        u.add(box,counts,MATCH,WRAP);u.gap(box,12);
        u.add(box,u.txt("两项比例都按已学词数计算。连续两次自评记住算掌握。其中近 7 天最后一次正式答题正确的词计入实测确认，每题只看首次提交。",14,SUB,false),MATCH,WRAP);
        if(mastered>0){
            u.gap(box,9);
            u.add(box,u.txt("自评掌握词中，未通过 "+result.missed.size()+" 词，未测 "+result.untested+" 词。",14,INK,true),MATCH,WRAP);
        }
        if(!result.missed.isEmpty()){
            u.gap(box,13);
            LinearLayout actions=stacked?u.col():u.row();
            u.add(actions,u.button("查看建议巩固的词",WASH,INK,()->open(volume,scope,false)),stacked?MATCH:0,48,stacked?0:1.35f);
            if(result.missed.stream().anyMatch(this::hasPrompt)){
                u.gap(actions,8);
                u.add(actions,u.button("直接练习",AQUA,TEAL,()->open(volume,scope,true)),stacked?MATCH:0,48,stacked?0:1);
            }
            u.add(box,actions,MATCH,WRAP);
        }
        if(result.untested>0){
            u.gap(box,13);
            String rule=volume==ALL_BOOKS?"从可测词最多的一本抽取，":"";
            u.add(box,u.txt(rule+"每轮最多 5 题。正式计分，答错会加入错词本并安排复习。",14,SUB,false),MATCH,WRAP);
            u.gap(box,8);
            u.add(box,u.button("抽测未测词",INK,WHITE,()->sample(volume,scope)),MATCH,49);
        }
        u.add(body,box,MATCH,WRAP);
    }
    static Mastery.Pool select(Store.State state,int volume,int scope){
        Mastery.Pool best=null;
        if(volume==ALL_BOOKS || volume==CET){
            Mastery.Pool cet=state.mastery.pool(CET,scope);
            if(scope<0){
                state.learning.words.forEach((id,w)->cet.include(state.card(id),w.remembered));
            }else{
                for(Progress p:state.modes.get(scope).values())
                    if(p.reviews>0)cet.include(state.card(p.id),p.streak);
            }
            if(cet.preferredTo(null))best=cet;
        }
        if(volume!=CET)for(Books.Volume v:state.books.all.values()){
            if(volume!=ALL_BOOKS && volume!=v.id)continue;
            Mastery.Pool candidates=state.mastery.pool(v.id,-1);
            for(Progress p:v.learned.values())candidates.include(v.card(state.dictionary,p.id),p.streak);
            if(candidates.preferredTo(best))best=candidates;
        }
        return best;
    }
    private void sample(int volume,int scope){
        if(a.busy)return;
        boolean report="report".equals(s.route);
        if(!report && !"bookStats".equals(s.route))return;
        Store.State snapshot=a.state;
        int[] owner={-1};
        List<Quiz.Question> questions=new ArrayList<>();
        a.update(db->{
            questions.clear();
            Mastery.Pool pool=select(snapshot,volume,scope);
            if(pool==null)return;
            owner[0]=pool.book;
            List<Card> library=pool.book==CET?Arrays.asList(snapshot.cards):snapshot.books.get(pool.book).words;
            questions.addAll(pool.draw(library,random));
        },session->{
            if(snapshot.learning.date!=a.state.learning.date){
                if(report)s.reports.resume();else s.books.stats(volume);
                a.toast("已更新今天的复核范围，请重新抽测");
            }else if(questions.isEmpty()){
                s.notice("暂无可测词","当前范围没有可用的未测词。自建词书中没有发音的词，请补充能提示词义的释义。");
            }else if(owner[0]==CET)s.practice.sample(scope,questions);
            else s.books.sample(owner[0],questions,report);
        },false);
    }
    void openMissed(int volume){open(volume,-1,false);}
    void priority(int volume){
        if(a.busy || volume!=a.book)return;
        if(a.state.learning.date!=Learning.day(System.currentTimeMillis())){
            a.update(null,unused->a.selectTab(1));
            return;
        }
        priority=PriorityDrill.select(a.state,volume);
        if(priority.isEmpty()){a.selectTab(1);return;}
        book=volume;mode=-1;spelling=true;origin="home";groups=null;
        List<Item> items=new ArrayList<>();
        for(PriorityDrill.Pick pick:priority)items.add(new Item(book,pick.word()));
        begin(items);
    }
    private void open(int volume,int scope,boolean practice){
        if(a.busy)return;
        priority=Collections.emptyList();
        book=volume;mode=scope;spelling=true;
        // The suggestion list is launched from the book dashboard's report
        // panel. Returning to that dashboard keeps the study actions available
        // after a free practice round, even when the panel was opened from the
        // separate book-statistics page.
        origin=s.route==null || "bookStats".equals(s.route)?"home":s.route;
        if(practice){
            // Let the learner try recall before showing the list of English answers.
            groups=playable(a.state.mastery.missed(book,mode));
            if(!groups.isEmpty()){start(0);return;}
        }
        list();
    }
    private void metric(LinearLayout row,String key,String title,String value,int count,int total,int color,boolean stacked){
        LinearLayout item=u.col(),label=u.row();
        item.setScreenReaderFocusable(true);
        item.setContentDescription(title+"，"+(total>0?count+" 词，已学 "+total+" 词，占 "+Math.round(100.0*count/total)+"%":value));
        u.add(label,u.fitStart(title,11,15,INK,true),0,29,1);
        if(total>0)u.add(label,u.fit(Math.round(100.0*count/total)+"%",10,14,color,true),48,29);
        u.add(item,label,MATCH,WRAP);
        u.add(item,u.fitStart(value,11,total>0?21:17,total>0?color:SUB,true),MATCH,36);
        if(total>0){
            u.gap(item,5);
            u.add(item,u.track(key,count,total,color,WASH),MATCH,7);
        }
        u.add(row,item,stacked?MATCH:0,WRAP,stacked?0:1);
    }
    private void back(){
        if("report".equals(origin))s.reports.resume();
        else if("bookStats".equals(origin))s.books.stats(book);
        else if("home".equals(origin) && book>0 && a.state.books.get(book)!=null)s.books.open(book);
        else a.selectTab(1);
    }
    private void leave(){
        u.dismissKeyboard(input);input=null;
        if(spelling && priority.isEmpty())list();else a.selectTab(1);
    }
    private boolean hasPrompt(Mastery.Entry e){
        // The built-in bank has Chinese definitions. Only user glosses can
        // consist solely of the answer or punctuation.
        return e.card>0 || !Quiz.definition(a.state.word(e.card)).isEmpty();
    }
    private List<List<Mastery.Entry>> playable(List<Mastery.Entry> entries){
        List<Mastery.Entry> available=new ArrayList<>();
        for(Mastery.Entry e:entries)if(hasPrompt(e))available.add(e);
        return Drill.groups(available,e->a.state.word(e.card).spell);
    }
    void list(){
        u.dismissKeyboard(input);input=null;puzzle=null;round.clear();
        List<Mastery.Entry> entries=a.state.mastery.missed(book,mode);
        groups=playable(entries);
        LinearLayout root=u.col();
        u.add(root,a.bar("建议巩固",true,u.tool(INFO,"掌握复核规则",()->s.notice("掌握复核规则",
                "连续两次自评记住，仍算已掌握。这里列出其中近 7 天最后一次正式答错的词。每题只看首次提交，之后正式答对就移出。\n\n"+
                "四六级汇总时按卡号合并各模式。不同词书分别计算。自由练习不计分，不改错词本。可在结果页手动安排错词复习。"))),MATCH,u.compact()?52:62);
        TextView label=u.fitStart(source(book,mode)+"  ·  "+entries.size()+" 词",10,16,TEAL,true);
        u.pad(label,19,0);label.setEllipsize(TextUtils.TruncateAt.END);
        u.add(root,label,MATCH,38);
        if(entries.isEmpty())u.add(root,u.placeholder(CHECK,"暂无需要巩固的词"),MATCH,0,1);
        else{
            u.add(root,s.list("drill/"+book+"/"+mode,entries.size(),i->row(entries.get(i))),MATCH,0,1);
            LinearLayout footer=u.col();u.pad(footer,19,9);
            String text=groups.isEmpty()?"这些词没有可用于拼写的释义。":"每组最多 5 词 · 自由练习不计分";
            u.add(footer,u.mid(text,13,SUB,false),MATCH,WRAP);
            if(!groups.isEmpty()){
                u.gap(footer,8);
                u.add(footer,u.button("看义拼写",INK,WHITE,()->start(0)),MATCH,49);
            }
            u.add(root,footer,MATCH,WRAP);
        }
        a.page(root,this::back,false);s.route="drillList";
    }
    private View row(Mastery.Entry e){
        Card word=a.state.word(e.card);
        LinearLayout row=s.panel(WHITE),head=u.row();
        TextView name=u.fitStart(word.word,12,20,INK,true);
        name.setEllipsize(TextUtils.TruncateAt.END);name.setMaxLines(2);
        u.add(head,name,0,WRAP,1);u.gap(head,8);u.add(head,u.icon(RIGHT,SUB),16,16);
        u.add(row,head,MATCH,WRAP);u.gap(row,6);
        TextView gloss=u.txt(word.meaning,15,INK,false);
        gloss.setMaxLines(2);gloss.setEllipsize(TextUtils.TruncateAt.END);
        u.add(row,gloss,MATCH,WRAP);u.gap(row,8);
        String time=STAMP.format(Instant.ofEpochMilli(e.at).atZone(ZoneId.systemDefault()));
        u.add(row,u.txt(source(e.book,e.mode)+"  ·  "+time+" 答错",13,TEAL,true),MATCH,WRAP);
        u.click(row,()->new Popups(u,word.word).word(word,null));
        return row;
    }

    void parts(){
        if(a.busy)return;
        priority=Collections.emptyList();
        book=a.book;mode=-1;spelling=false;origin=null;groups=null;
        Books.Volume volume=a.state.books.get(book);
        List<Card> words=book==CET?a.collection().cards:volume.words;
        Set<Integer> learned=book==CET?a.state.learning.words.keySet():volume.learned.keySet();
        List<Card> picks=Drill.pick(words,learned,random);
        if(picks.isEmpty()){
            s.notice("暂无拆词题","这本词书还没有带拆词讲解的词。可换一本词书再试。");
            return;
        }
        List<Item> items=new ArrayList<>();
        for(Card c:picks)items.add(new Item(book,c));
        begin(items);
    }
    private void start(int group){
        if(group>=groups.size()){list();return;}
        next=group+1;
        List<Item> items=new ArrayList<>();
        for(Mastery.Entry e:groups.get(group))items.add(new Item(e.book,a.state.word(e.card)));
        begin(items);
    }
    private void begin(List<Item> items){
        review=null;round=items;index=0;seed=random.nextLong();question(null,null);
    }
    private void question(String draft,int[] selection){
        input=null;puzzle=null;
        Item item=round.get(index);
        LinearLayout body=u.col(),prompt=s.panel(INK),actions=u.wide()?u.col():body;
        u.pad(body,18,14);
        u.add(prompt,u.fit(source(item.book,-1)+"  ·  自由练习",10,14,MINT,true),MATCH,26);
        for(PriorityDrill.Pick pick:priority)if(pick.word().id==item.word.id)
            u.add(prompt,u.fit(pick.reason().label,10,14,SUN,false),MATCH,24);
        u.gap(prompt,8);
        u.add(prompt,u.mid(Quiz.definition(item.word),22,WHITE,true),MATCH,WRAP);
        u.gap(prompt,11);
        String rule=spelling?"根据释义写出英文单词或短语":
                "依次选出 "+item.word.morphology.parts.length+" 个词块，有 1 个干扰项";
        u.add(prompt,u.mid(rule,14,MINT,false),MATCH,WRAP);
        u.add(body,prompt,MATCH,WRAP);
        if(!u.wide())u.gap(body,14);
        if(spelling)spelling(actions,item,draft);
        else{
            puzzle=new Drill.Puzzle(item.word,a.state.dictionary.all,seed+index);
            DrillTiles.add(u,actions,puzzle,selection,value->submit(item,value));
        }
        u.gap(actions,10);
        u.add(actions,u.button("查看答案",WHITE,TEAL,()->submit(item,"")),MATCH,48);
        u.gap(actions,9);
        u.add(actions,u.mid("查看答案计作本轮未答对，不改学习记录。",13,SUB,false),MATCH,WRAP);
        View page=u.scroll(body);
        if(u.wide()){
            u.pad(actions,16,10);
            page=u.split(page,actions,360,false);
        }
        s.quizStep("drillQuestion",title(),index,round.size(),false,page,this::leave);
    }
    private void spelling(LinearLayout body,Item item,String draft){
        EditText edit=u.field("输入英文单词",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS|
                InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,80);
        input=edit;edit.setContentDescription("拼写答案");
        if(draft!=null){edit.setText(draft);edit.setSelection(edit.length());}
        u.add(body,edit,MATCH,WRAP);u.gap(body,13);
        Runnable check=()->{
            String text=edit.getText().toString().trim();
            if(text.isEmpty())edit.setError("请先填写单词");else submit(item,text);
        };
        edit.setOnEditorActionListener((v,action,event)->{check.run();return true;});
        u.add(body,u.button("提交答案",INK,WHITE,check),MATCH,51);
    }
    private void submit(Item item,String answer){
        if(a.busy || !"drillQuestion".equals(s.route) || round.get(index)!=item || item.given!=null)return;
        u.dismissKeyboard(input);input=null;puzzle=null;
        item.given=answer;
        feedback();
        u.pageFeedback(item.right(spelling)?Cue.SUCCESS:Cue.WARNING);
    }
    private void feedback(){
        Item item=round.get(index);
        boolean right=item.right(spelling),last=index+1==round.size();
        LinearLayout page=u.col(),bar=u.col(),note=u.col();
        u.pad(page,17,10);
        note.setBackground(u.shape(right?AQUA:BLUSH,15));u.pad(note,12,8);
        String label=right?"回答正确":item.given.isEmpty()?"已查看答案":"回答错误";
        TextView verdict=u.fitStart(label+(right || item.given.isEmpty()?"":"  ·  你的答案  "+item.given),10,16,right?TEAL:DARK[3],true);
        verdict.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        u.add(note,verdict,MATCH,25);
        String solution=spelling?item.word.word:String.join(" + ",item.word.morphology.parts);
        u.add(note,u.fitStart(solution,10,17,INK,true),MATCH,28);
        u.add(bar,note,MATCH,WRAP);u.gap(bar,11);
        WordSheet face=new WordSheet(u,item.word,0,true,null,true,item.book);
        TextView action=u.button(last?"查看成绩":"下一题",INK,WHITE,()->{
            if(!"drillFeedback".equals(s.route) || round.get(index)!=item)return;
            if(last)complete(null);else{index++;question(null,null);}
        });
        if(u.wide()){
            u.pad(bar,10,9);u.add(bar,action,MATCH,50);
            u.add(page,u.split(face,bar,265,false),MATCH,MATCH);
        }else{
            u.add(page,bar,MATCH,WRAP);
            u.add(page,face,MATCH,0,1);u.gap(page,12);u.add(page,action,MATCH,50);
        }
        s.quizStep("drillFeedback",title(),index,round.size(),true,page,this::leave);
        face.present(false);
    }
    private void complete(Bundle saved){
        List<Item> retry=new ArrayList<>();
        review=new ReviewOffer(a);
        for(Item item:round)if(!item.right(spelling)){
            retry.add(new Item(item.book,item.word));
            review.include(item.book,item.word.id);
        }
        if(saved!=null)review.restore(saved);
        LinearLayout body=u.col(),hero=s.panel(INK);
        u.add(hero,u.fit(title()+"  ·  本轮答对",10,16,MINT,true),MATCH,28);
        u.add(hero,u.fit((round.size()-retry.size())+" / "+round.size(),22,43,WHITE,true),MATCH,68);
        u.add(hero,u.mid(spelling?"自由练习不计分。参加正式测试可以更新复核结果。":
                "本轮不计分，不会自动改变学习进度或复习时间。",14,MINT,false),MATCH,WRAP);
        u.add(body,hero,MATCH,WRAP);u.gap(body,14);
        if(!retry.isEmpty()){
            review.attach(body,true);
            u.add(body,u.button("重练错题",MINT,INK,()->begin(retry)),MATCH,50);u.gap(body,10);
        }
        boolean fromList=spelling && priority.isEmpty(),more=fromList && next<groups.size();
        u.add(body,u.button(!spelling?"再练一组":more?"下一组":"从头再练",AQUA,TEAL,()->{
            if(!priority.isEmpty())priority(book);
            else if(spelling)start(more?next:0);
            else parts();
        }),MATCH,50);u.gap(body,10);
        u.add(body,u.button(fromList?"返回建议巩固":"返回学习",WHITE,INK,this::leave),MATCH,50);
        s.subpage("drillResult","练习完成",body,null,this::leave);
    }

    void save(Bundle out){
        if(!active())return;
        out.putInt("drillBook",book);out.putInt("drillMode",mode);
        out.putBoolean("drillSpell",spelling);out.putString("drillOrigin",origin);
        out.putBoolean("drillPriority",!priority.isEmpty());
        out.putLong("drillDay",a.state.learning.date);
        if(round.isEmpty())return;
        if(review!=null)review.save(out);
        int[] ids=new int[round.size()*2];String[] answers=new String[round.size()];
        for(int i=0;i<round.size();i++){
            Item item=round.get(i);
            ids[2*i]=item.book;ids[2*i+1]=item.word.id;answers[i]=item.given;
        }
        out.putIntArray("drillIds",ids);out.putStringArray("drillAnswers",answers);
        out.putInt("drillIndex",index);out.putInt("drillNext",next);out.putLong("drillSeed",seed);
        if(input!=null)out.putString("drillText",input.getText().toString());
        if(puzzle!=null)out.putIntArray("drillSelected",puzzle.selection());
    }
    boolean restore(Bundle b,String route){
        if(!route.startsWith("drill"))return false;
        book=b.getInt("drillBook");mode=b.getInt("drillMode",-1);
        spelling=b.getBoolean("drillSpell");origin=b.getString("drillOrigin",b.getBoolean("drillReport")?"report":"bookStats");
        if(book>CET && a.state.books.get(book)==null)return false;
        if("report".equals(origin))s.reports.restoreFilters(b);
        if(b.getBoolean("drillPriority")){
            if(!spelling || book!=a.book || b.getLong("drillDay")!=a.state.learning.date)return false;
            priority=PriorityDrill.select(a.state,book);
            if(priority.isEmpty())return false;
        }else if(spelling){
            if("drillList".equals(route) || b.getLong("drillDay")!=a.state.learning.date){list();return true;}
            groups=playable(a.state.mastery.missed(book,mode));
        }
        int[] ids=b.getIntArray("drillIds");String[] answers=b.getStringArray("drillAnswers");
        if(ids==null || answers==null || ids.length!=2*answers.length)return false;
        index=b.getInt("drillIndex");next=b.getInt("drillNext");seed=b.getLong("drillSeed");
        round=new ArrayList<>();
        for(int i=0;i<answers.length;i++){
            int volume=ids[2*i],card=ids[2*i+1];
            Card c=a.state.word(card);
            if(c==null || !c.active || !spelling && c.morphology==null)return false;
            if(!priority.isEmpty()){
                if(volume!=book || priority.stream().noneMatch(pick->pick.word().id==card))return false;
            }else if(spelling && groups.stream().flatMap(Collection::stream).noneMatch(e->e.book==volume && e.card==card)){
                list();return true;
            }
            Item item=new Item(volume,c);item.given=answers[i];round.add(item);
        }
        if(index<0 || index>=round.size())return false;
        if("drillResult".equals(route))complete(b);
        else if(round.get(index).given!=null)feedback();
        else question(b.getString("drillText"),b.getIntArray("drillSelected"));
        return true;
    }
}
