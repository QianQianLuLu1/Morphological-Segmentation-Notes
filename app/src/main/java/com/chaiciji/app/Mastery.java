package com.chaiciji.app;

import java.util.*;
import static com.chaiciji.app.Rules.Card;
import static com.chaiciji.app.Statistics.*;

/** Compare current self-rated mastery with the last formal answer in the
 * seven-day window. Ratings qualify cards but cannot replace an answer. */
final class Mastery {
    static final class Entry {
        final int book,mode,card;
        final boolean right;
        final long at,sequence;
        Entry(int book,int mode,int card,boolean right,long at,long sequence){
            this.book=book;this.mode=mode;this.card=card;
            this.right=right;this.at=at;this.sequence=sequence;
        }
        private static Entry latest(Entry a,Entry b){
            return a.at>b.at || a.at==b.at && a.sequence>b.sequence?a:b;
        }
    }
    static final class Summary {
        int right,untested;
        final List<Entry> missed=new ArrayList<>();
        int tested(){return right+missed.size();}
        // Both rates use learned cards. A tested miss is evidence of zero confirmed
        // cards, while an empty sample cannot be expressed as a measured percentage.
        String confirmedLabel(int learned){
            return tested()==0?"暂无实测":right+" / "+learned;
        }
        private void include(Map<Integer,Entry> entries){
            for(Entry e:entries.values()){
                if(e.right)right++;
                else missed.add(e);
            }
        }
    }
    private final Map<Integer,Map<Integer,Entry>> books=new HashMap<>();
    private final List<Map<Integer,Entry>> modes=Arrays.asList(new HashMap<>(),new HashMap<>(),new HashMap<>());
    void record(int book,int mode,int card,boolean right,long at,long sequence,int bookStreak,int modeStreak){
        if(bookStreak<2 && (book!=CET || modeStreak<2))return;
        Entry e=new Entry(book,mode,card,right,at,sequence);
        if(bookStreak>=2)books.computeIfAbsent(book,k->new HashMap<>()).merge(card,e,Entry::latest);
        if(book==CET && modeStreak>=2)modes.get(mode).merge(card,e,Entry::latest);
    }
    Summary summary(int book,int mode,int mastered){
        Summary result=new Summary();
        if(book==ALL_BOOKS)books.values().forEach(result::include);
        else if(book==CET && mode>=0)result.include(modes.get(mode));
        else if(books.containsKey(book))result.include(books.get(book));
        result.untested=Math.max(0,mastered-result.right-result.missed.size());
        result.missed.sort(Comparator.comparingLong((Entry e)->e.at).reversed()
                .thenComparingInt(e->e.book).thenComparingInt(e->e.card));
        return result;
    }
    List<Entry> missed(int book,int mode){return summary(book,mode,0).missed;}
    String cardLabel(int book,int card){
        Entry latest=books.getOrDefault(book,Collections.emptyMap()).get(card);
        return latest==null?"自评掌握":latest.right?"实测确认":"建议巩固";
    }
    int missedCount(int book){
        if(book==ALL_BOOKS)return books.keySet().stream().mapToInt(this::missedCount).sum();
        int count=0;
        for(Entry e:books.getOrDefault(book,Collections.emptyMap()).values())if(!e.right)count++;
        return count;
    }
    boolean confirmedElsewhere(int book,int card){
        return confirmingBook(book,card)>=CET;
    }
    int confirmingBook(int book,int card){
        if(book<CET || book>=Books.FIRST_CUSTOM || card<=0)return -1;
        for(int other=CET;other<Books.FIRST_CUSTOM;other++){
            if(other==book)continue;
            Entry e=books.getOrDefault(other,Collections.emptyMap()).get(card);
            if(e!=null && e.right)return other;
        }
        return -1;
    }

    /** Keep a book's learned distractors separate from its untested targets.
     * The selected book owns every answer, even in the all-books report. */
    static final class Pool {
        final int book;
        private final Set<Integer> tested;
        private final Set<String> spellings=new HashSet<>();
        private final List<Card> targets=new ArrayList<>(),learned=new ArrayList<>();
        private Pool(int book,Set<Integer> tested){this.book=book;this.tested=tested;}
        void include(Card word,int streak){
            if(word==null || !word.active)return;
            learned.add(word);
            if(streak<2 || tested.contains(word.id))return;
            // Imported terms may have neither a recording nor a usable definition.
            if(word.primaryReading()==null && (book==CET || Quiz.definition(word).isEmpty()))return;
            targets.add(word);
            spellings.add(word.spell);
        }
        boolean preferredTo(Pool other){
            return !spellings.isEmpty() && (other==null || spellings.size()>other.spellings.size() ||
                    spellings.size()==other.spellings.size() && book<other.book);
        }
        List<Quiz.Question> draw(Collection<Card> library,Random random){
            List<Quiz.Question> result=Quiz.draw(targets,learned,library,Quiz.MIX,Drill.SIZE,random);
            if(book!=CET)Quiz.fillText(result,targets,Drill.SIZE,random);
            return result;
        }
    }
    Pool pool(int book,int mode){
        Map<Integer,Entry> answers=book==CET && mode>=0?modes.get(mode):books.getOrDefault(book,Collections.emptyMap());
        return new Pool(book,answers.keySet());
    }
}
