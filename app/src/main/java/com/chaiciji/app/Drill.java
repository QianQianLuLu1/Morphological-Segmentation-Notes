package com.chaiciji.app;

import java.util.*;
import java.util.function.Function;
import static com.chaiciji.app.Rules.*;

/** Generating and scoring a puzzle has no side effects. */
final class Drill {
    static final int SIZE=5;

    static List<Card> pick(List<Card> source,Set<Integer> learned,Random random){
        List<Card> known=new ArrayList<>(),fresh=new ArrayList<>(),round=new ArrayList<>(SIZE);
        for(Card c:source)if(c.active && c.morphology!=null)
            (learned.contains(c.id)?known:fresh).add(c);
        Set<String> spellings=new HashSet<>();
        for(List<Card> pool:Arrays.asList(known,fresh)){
            Collections.shuffle(pool,random);
            for(Card c:pool)if(!spellings.contains(c.spell) && !Quiz.definition(c).isEmpty()){
                spellings.add(c.spell);
                round.add(c);
                if(round.size()==SIZE)return round;
            }
        }
        return round;
    }

    // Fill the first available group without this spelling. Defer other
    // senses and books to later groups without dropping a single entry.
    static <T> List<List<T>> groups(List<T> entries,Function<T,String> spelling){
        List<List<T>> result=new ArrayList<>();
        Map<String,Integer> nextForSpelling=new HashMap<>();
        int firstOpen=0;
        for(T e:entries){
            String spell=spelling.apply(e);
            int group=Math.max(firstOpen,nextForSpelling.getOrDefault(spell,0));
            if(group==result.size())result.add(new ArrayList<>(SIZE));
            result.get(group).add(e);
            nextForSpelling.put(spell,group+1);
            while(firstOpen<result.size() && result.get(firstOpen).size()==SIZE)firstOpen++;
        }
        return result;
    }

    static final class Puzzle {
        final List<String> tiles;
        private final List<Integer> chosen=new ArrayList<>();
        Puzzle(Card card,List<Card> library,long seed){
            Random random=new Random(seed);
            List<String> answer=Arrays.asList(card.morphology.parts);
            List<String> options=new ArrayList<>(answer);
            options.add(extra(card,library,random));
            Collections.shuffle(options,random);
            // Never hand out the answer in the first N positions.
            if(options.subList(0,answer.size()).equals(answer))Collections.swap(options,0,answer.size());
            tiles=Collections.unmodifiableList(options);
        }
        private static String letters(String part){return part.replace("-","");}
        private static String extra(Card c,List<Card> library,Random random){
            Set<String> used=new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
            used.add(c.word);
            for(String part:c.morphology.parts)used.add(letters(part));
            List<String> types=Arrays.asList(c.morphology.types);
            int start=library.isEmpty()?0:random.nextInt(library.size());
            for(int i=0;i<library.size();i++){
                Morphology other=library.get((i+start)%library.size()).morphology;
                if(other==null)continue;
                int first=random.nextInt(other.parts.length);
                for(int j=0;j<other.parts.length;j++){
                    int k=(first+j)%other.parts.length;
                    if(types.contains(other.types[k]) && !used.contains(letters(other.parts[k])))
                        return other.parts[k];
                }
            }
            // A small offline dictionary may contain only the question itself.
            for(String part:new String[]{"un-","-ful","-ment","-er","pre-","-ly"})
                if(!used.contains(letters(part)))return part;
            throw new IllegalStateException("Too many word parts");
        }
        boolean full(){return chosen.size()==tiles.size()-1;}
        boolean used(int position){return chosen.contains(position);}
        boolean take(int position){
            if(position<0 || position>=tiles.size() || full() || used(position))return false;
            chosen.add(position);return true;
        }
        void undo(){if(!chosen.isEmpty())chosen.remove(chosen.size()-1);}
        void reset(){chosen.clear();}
        int[] selection(){return chosen.stream().mapToInt(Integer::intValue).toArray();}
        String spelling(){
            StringBuilder text=new StringBuilder();
            for(int pos:chosen)text.append(letters(tiles.get(pos)));
            return text.toString();
        }
    }
}
