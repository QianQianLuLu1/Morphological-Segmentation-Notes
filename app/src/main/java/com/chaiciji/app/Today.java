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
    static Task next(State state,int preferred,long now){
        Task due=null,first=null;
        Learning.Overview o=state.learning;
        for(int i=0;i<MODES.length;i++){
            int m=(preferred+i)%MODES.length;
            for(Progress p:state.modes.get(m).values()){
                if(p.reviews>0){
                    if(p.due<=now && (due==null || p.due<due.word.due))due=new Task(m,p);
                }else if(first==null && o.needed()>0 && !o.words.containsKey(p.id) &&
                        matches(state.card(p.id),o.pool(),0,0,state.copies[p.id]))first=new Task(m,p);
            }
        }
        return due!=null?due:first;
    }
    static List<int[]> packs(List<Card> available,int need,Random random){
        Collections.shuffle(available,random);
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
