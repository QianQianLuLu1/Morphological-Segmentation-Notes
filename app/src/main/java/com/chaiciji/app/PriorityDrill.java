package com.chaiciji.app;

import java.util.*;
import java.util.function.IntFunction;
import static com.chaiciji.app.Rules.Card;
import static com.chaiciji.app.Statistics.CET;

/** A read-only spelling round. Its order is independent of the formal review queue. */
final class PriorityDrill {
    private PriorityDrill(){}
    enum Reason {
        MASTERED("自评已掌握，近期实测答错"), REPEATED("近 7 天答错或忘记至少 2 次"),
        MISSED("近期答错或忘记"),
        FUZZY("近期自评模糊"), MISTAKE("错词本中的词");
        final String label;
        Reason(String label){this.label=label;}
    }
    record Pick(Card word,Reason reason) {}
    private record Candidate(int card,Reason reason,long at) {}

    /** Describe the highest-priority group in the actual round, after deduplication. */
    static String summary(List<Pick> picks){
        if(picks.isEmpty())return "";
        Reason first=picks.get(0).reason();
        long count=picks.stream().filter(p->p.reason()==first).count();
        return (count<picks.size()?"其中 ":"")+count+" 个词"+(first==Reason.MISTAKE?"来自错词本":first.label);
    }

    static List<Pick> select(Store.State state,int book){
        Map<Integer,Long> mistakes;
        if(book==CET){
            mistakes=new HashMap<>();
            state.learning.words.forEach((id,w)->{if(w.active)mistakes.put(id,w.lastError);});
        }else{
            Books.Volume volume=state.books.get(book);
            if(volume==null)return Collections.emptyList();
            mistakes=volume.lastMistake;
        }
        return select(book,state.mastery.missed(book,-1),state.weak.list(book,-1),mistakes,state::word);
    }

    static List<Pick> select(int book,List<Mastery.Entry> missed,List<WeakWords.Entry> weak,
                             Map<Integer,Long> mistakes,IntFunction<Card> lookup){
        List<Candidate> candidates=new ArrayList<>();
        for(Mastery.Entry e:missed)if(e.book==book && !e.right)
            candidates.add(new Candidate(e.card,Reason.MASTERED,e.at));
        for(WeakWords.Entry e:weak)if(e.book==book && e.reason!=WeakWords.CLEARED){
            Reason reason=switch(e.order()){
                case REPEATED -> Reason.REPEATED;
                case FUZZY -> Reason.FUZZY;
                default -> Reason.MISSED;
            };
            candidates.add(new Candidate(e.card,reason,e.at));
        }
        mistakes.forEach((id,at)->candidates.add(new Candidate(id,Reason.MISTAKE,at)));
        candidates.sort(Comparator.comparing(Candidate::reason)
                .thenComparing(Comparator.comparingLong(Candidate::at).reversed())
                .thenComparingInt(Candidate::card));
        // Stop at the first group. A second sense or a second signal for a
        // word never consumes another slot, and unusable glosses cost no slot.
        List<Pick> result=new ArrayList<>(Drill.SIZE);
        Set<String> seen=new HashSet<>();
        for(Candidate c:candidates){
            Card word=lookup.apply(c.card);
            if(word==null || !word.active || seen.contains(word.spell) || Quiz.definition(word).isEmpty())continue;
            seen.add(word.spell);
            result.add(new Pick(word,c.reason));
            if(result.size()==Drill.SIZE)break;
        }
        return result;
    }
}
