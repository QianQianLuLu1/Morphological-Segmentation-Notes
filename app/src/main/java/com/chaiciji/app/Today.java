package com.chaiciji.app;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;
import static com.chaiciji.app.Rules.*;
import static com.chaiciji.app.Store.*;

/** The daily queue is derived from committed ratings. No independent cursor can drift. */
final class Today {
    private Today(){}
    private static final DateTimeFormatter REVIEW_TIME=DateTimeFormatter.ofPattern("MM-dd HH:mm",Locale.CHINA);
    // Use the effective schedule (including earlier deadlines and manual
    // requests). An enrolled card without a rating has no review date yet.
    static String nextReview(State state,int book,long now){
        long due=Long.MAX_VALUE;
        List<Map<Integer,Progress>> queues=book==0?state.modes:List.of(state.books.get(book).learned);
        for(Map<Integer,Progress> queue:queues)for(Progress p:queue.values())
            if(p.reviews>0)due=Math.min(due,p.due);
        if(due==Long.MAX_VALUE)return "暂无";
        if(due<=now)return "现在";
        return REVIEW_TIME.format(Instant.ofEpochMilli(due).atZone(ZoneId.systemDefault()));
    }
    static final class Task {
        final int mode;
        final Progress word;
        Task(int mode,Progress word){this.mode=mode;this.word=word;}
        boolean fresh(){return word.reviews==0;}
    }
    static Task next(State state,int preferred,long now){return next(state,preferred,now,0);}
    static Task next(State state,int preferred,long now,int focus){
        return next(state,preferred,now,focus,null);
    }
    // A null history preserves the original order. The same tie-breaker applies
    // to enrolled new cards and the pool used to fill an automatic pack.
    private static Comparator<Card> newOrder(int focus,Mastery history){
        Comparator<Card> order=Comparator.comparingInt((Card c)->c.frequency.score(focus)).reversed();
        return history==null?order:order.thenComparingInt(c->history.confirmedElsewhere(0,c.id)?1:0);
    }
    static Task next(State state,int preferred,long now,int focus,Mastery history){
        Task due=null,first=null;
        Learning.Overview o=state.learning;
        Comparator<Card> order=newOrder(focus,history);
        for(int i=0;i<MODES.length;i++){
            int m=(preferred+i)%MODES.length;
            for(Progress p:state.modes.get(m).values()){
                if(p.reviews>0){
                    if(p.dueBefore(due==null?null:due.word,now))due=new Task(m,p);
                }else if(o.needed()>0 && !o.words.containsKey(p.id) &&
                        matches(state.card(p.id),o.pool(),0,0,state.copies[p.id]) &&
                        (first==null || order.compare(state.card(p.id),state.card(first.word.id))<0))first=new Task(m,p);
            }
        }
        if(due!=null)return due;
        if(o.needed()>0){
            for(int i=0;i<MODES.length;i++){
                int mode=(preferred+i)%MODES.length;
                Progress pin=Priority.first(state,mode,o.pool());
                if(pin!=null)return new Task(mode,pin);
            }
        }
        return first;
    }
    static int familiarCount(State state,int book){
        if(book<0 || book>=Books.FIRST_CUSTOM)return 0;
        Album album=state.album(book);
        Map<Integer,?> learned=book==0?state.learning.words:state.books.get(book).learned;
        int count=0;
        for(Card c:album.cards){
            if(learned.containsKey(c.id) || album.queued.containsKey(c.id) || Priority.reserved(album.active,c.id))continue;
            if(book==0 && !matches(c,state.learning.pool(),0,0,state.copies[c.id]))continue;
            if(state.mastery.confirmedElsewhere(book,c.id))count++;
        }
        return count;
    }
    static List<int[]> packs(List<Card> available,int need,Random random){
        return packs(available,need,random,0);
    }
    static List<int[]> packs(List<Card> available,int need,Random random,int focus){
        return packs(available,need,random,focus,null);
    }
    static List<int[]> packs(List<Card> available,int need,Random random,int focus,Mastery history){
        Collections.shuffle(available,random);
        if(focus!=0 || history!=null)available.sort(newOrder(focus,history));
        List<int[]> packs=new ArrayList<>();
        for(int start=0;start<available.size() && need>0;){
            int n=1;
            if(need>=5 && available.size()-start>=5){
                HashSet<String> spellings=new HashSet<>();
                for(int i=start;i<start+5;i++)spellings.add(available.get(i).spell);
                if(spellings.size()==5)n=5;
            }
            int[] ids=new int[n];
            for(int i=0;i<n;i++)ids[i]=available.get(start++).id;
            packs.add(ids);
            need-=n;
        }
        return packs;
    }
}
