package com.chaiciji.app;

import java.util.*;
import static com.chaiciji.app.Rules.*;

/** A family is derived from a single book's root groups and permanent gold cards. */
final class RootFamilies {
    private RootFamilies(){}
    static final int GOAL=3;
    static final String ROOT="词根";

    static final class Group {
        final String part;
        final List<Card> cards=new ArrayList<>();
        private final Set<String> glosses=new LinkedHashSet<>();
        private final Set<String> gold=new HashSet<>();
        private boolean family;
        Group(String part){this.part=part;}
        private void collect(Rewards rewards){
            if(cards.size()<GOAL)return;
            Set<String> distinct=new HashSet<>();
            for(Card c:cards){
                distinct.add(c.spell);
                if(rewards.tier(c.id)==2)gold.add(c.spell);
            }
            family=distinct.size()>=GOAL;
        }
        boolean family(){return family;}
        int slots(){return Math.min(gold.size(),GOAL);}
        boolean lit(){return family && slots()==GOAL;}
        boolean counted(Card card){return gold.contains(card.spell);}
        // Keep every sense in the full topic. Only the focused exercise skips
        // duplicate spellings and words already represented by another gold card.
        List<Card> pending(){
            List<Card> result=new ArrayList<>();
            Set<String> seen=new HashSet<>(gold);
            for(Card c:cards)if(seen.add(c.spell))result.add(c);
            return result;
        }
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
        private boolean matches(String q){
            return part.contains(q) || glosses.stream().anyMatch(t->t.contains(q)) ||
                    cards.stream().anyMatch(c->c.word.toLowerCase(Locale.ROOT).contains(q) || c.meaning.contains(q));
        }
    }
    static List<Group> groups(List<Card> source,Rewards rewards,String kind,String query,boolean familiesOnly){
        Map<String,Group> all=new TreeMap<>();
        for(Card c:source){
            Morphology m=c.morphology;
            if(!c.active || m==null)continue;
            for(int i=0;i<m.parts.length;i++)if(m.types[i].equals(kind)){
                Group g=all.computeIfAbsent(m.parts[i],Group::new);
                if(g.cards.isEmpty() || g.cards.get(g.cards.size()-1)!=c)g.cards.add(c);
                Collections.addAll(g.glosses,m.glosses[i].split("、"));
            }
        }
        String q=query.trim().toLowerCase(Locale.ROOT);
        List<Group> result=new ArrayList<>();
        for(Group g:all.values()){
            if(!q.isEmpty() && !g.matches(q))continue;
            if(ROOT.equals(kind))g.collect(rewards);
            if(!familiesOnly || g.family())result.add(g);
        }
        result.sort(Comparator.comparingInt((Group g)->g.cards.size()).reversed());
        if(familiesOnly)result.sort(Comparator.comparingInt(Group::slots).reversed());
        if(!q.isEmpty())result.sort(Comparator.comparingInt(g->g.part.equals(q)?0:g.part.contains(q)?1:2));
        return result;
    }
}
