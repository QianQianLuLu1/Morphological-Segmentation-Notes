package com.chaiciji.app;

import java.util.*;
import static com.chaiciji.app.Rules.*;
import static com.chaiciji.app.Store.*;

/** The daily queue is derived from committed ratings. No independent cursor can drift. */
final class Today {
    private Today(){}
    static final class Task {
        final int mode;
        final Progress word;
        Task(int mode,Progress word){this.mode=mode;this.word=word;}
        boolean fresh(){return word.reviews==0;}
    }
    static Task next(State state,int preferred,long now){return next(state,preferred,now,0);}
    static Task next(State state,int preferred,long now,int focus){
        Task due=null,first=null;
        Learning.Overview o=state.learning;
        for(int i=0;i<MODES.length;i++){
            int m=(preferred+i)%MODES.length;
            for(Progress p:state.modes.get(m).values()){
                if(p.reviews>0){
                    if(p.due<=now && (due==null || p.due<due.word.due))due=new Task(m,p);
                }else if((first==null || state.card(p.id).frequency.score(focus)>
                        state.card(first.word.id).frequency.score(focus)) && o.needed()>0 && !o.words.containsKey(p.id) &&
                        matches(state.card(p.id),o.pool(),0,0,state.copies[p.id]))first=new Task(m,p);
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
    static List<int[]> packs(List<Card> available,int need,Random random){
        return packs(available,need,random,0);
    }
    static List<int[]> packs(List<Card> available,int need,Random random,int focus){
        Collections.shuffle(available,random);
        if(focus!=0)available.sort(Comparator.comparingInt((Card c)->c.frequency.score(focus)).reversed());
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
