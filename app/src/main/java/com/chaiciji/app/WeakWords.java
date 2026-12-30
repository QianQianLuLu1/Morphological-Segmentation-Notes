package com.chaiciji.app;

import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import java.util.*;
import static com.chaiciji.app.Rules.*;
import static com.chaiciji.app.Statistics.*;

/** Seven recorded local dates. Derived on the store worker, never saved as a
 * second mistake list or written back to a card's schedule. */
final class WeakWords {
    static final int FORGOT=0,FUZZY=1,CLEARED=2,INCORRECT=3;
    private static final int GROUP_SIZE=5;
    static final class Entry {
        final int book,mode,card;
        int reason,errors,forgotten;
        long at=-1;
        private long sequence;
        private boolean answer;
        Entry(int book,int mode,int card){this.book=book;this.mode=mode;this.card=card;}
        private void record(int result,long time,boolean quiz,long id){
            if(result==FORGOT)forgotten++;
            if(result==INCORRECT)errors++;
            // At the same millisecond a quiz follows its prerequisite rating.
            // Within each ledger prefer the later inserted row.
            if(time>at || time==at && (quiz==answer?id>sequence:quiz)){
                at=time;reason=result;answer=quiz;sequence=id;
            }
        }
        ReviewOrder order(){return reason==FUZZY?ReviewOrder.FUZZY:ReviewOrder.MISSED;}
    }
    private static final Comparator<Entry> ORDER=Comparator.comparing(Entry::order)
            .thenComparing(Comparator.comparingLong((Entry e)->e.at).reversed())
            .thenComparingInt(e->e.book).thenComparingInt(e->e.card).thenComparingInt(e->e.mode);

    private final List<List<Entry>> modes=Arrays.asList(new ArrayList<>(),new ArrayList<>(),new ArrayList<>());
    private final Map<Integer,List<Entry>> books=new HashMap<>();
    List<Entry> list(int book,int mode){
        if(book==CET && mode>=0)return modes.get(mode);
        return books.getOrDefault(book,Collections.emptyList());
    }

    // Put each entry in the first available group without its spelling. A
    // second sense or another book's entry is deferred, never discarded.
    List<List<Entry>> groups(Store.State state,int book,int mode){
        List<List<Entry>> result=new ArrayList<>();
        Map<String,Integer> nextForSpelling=new HashMap<>();
        int firstOpen=0;
        for(Entry e:list(book,mode)){
            String spell=state.word(e.card).spell;
            int group=Math.max(firstOpen,nextForSpelling.getOrDefault(spell,0));
            if(group==result.size())result.add(new ArrayList<>(GROUP_SIZE));
            result.get(group).add(e);
            nextForSpelling.put(spell,group+1);
            while(firstOpen<result.size() && result.get(firstOpen).size()==GROUP_SIZE)firstOpen++;
        }
        return result;
    }

    private static Map<Integer,Progress> schedule(Store.State state,int book,int mode){
        return book==CET?state.modes.get(mode):state.books.get(book).learned;
    }
    void read(Store.State state,SQLiteDatabase db){
        long today=state.learning.date;
        String[] days={Long.toString(today-6),Long.toString(today)};
        // One Progress instance per (book, mode, card). Skip archived cards
        // and pending new words even if there is old history for the same ID.
        Map<Progress,Entry> recent=new IdentityHashMap<>();
        String dates=" WHERE day BETWEEN ?1 AND ?2";
        String outcome="CASE correct WHEN 1 THEN "+CLEARED+" ELSE "+INCORRECT+" END";
        String sql="SELECT 0,mode,card,grade,at,0,id FROM review_info JOIN reviews ON review=id"+dates+
                " UNION ALL SELECT 0,mode,card,"+outcome+",at,1,rowid FROM answers"+dates+
                " UNION ALL SELECT book,-1,card,grade,at,0,id FROM book_reviews"+dates+
                " UNION ALL SELECT book,-1,card,"+outcome+",at,1,id FROM book_answers"+dates;
        try(Cursor c=db.rawQuery(sql,days)){
            while(c.moveToNext()){
                int book=c.getInt(0),mode=c.getInt(1),card=c.getInt(2);
                Progress p=schedule(state,book,mode).get(card);
                if(p==null || p.reviews==0)continue;
                Entry e=recent.computeIfAbsent(p,ignored->new Entry(book,mode,card));
                e.record(c.getInt(3),c.getLong(4),c.getInt(5)!=0,c.getLong(6));
            }
        }
        Map<Integer,Entry> cet=new HashMap<>();
        for(Map.Entry<Progress,Entry> item:recent.entrySet()){
            Entry e=item.getValue();
            if(e.reason==CLEARED)continue;
            Progress p=item.getKey();
            if(p.order!=ReviewOrder.MANUAL)schedule(state,e.book,e.mode).put(e.card,p.ordered(e.order()));
            if(e.book==CET){
                modes.get(e.mode).add(e);
                // In combined views keep one card, highlighting its most
                // pressing unresolved mode. Mode-specific counts stay separate.
                cet.merge(e.card,e,WeakWords::combine);
            }else books.computeIfAbsent(e.book,k->new ArrayList<>()).add(e);
        }
        books.put(CET,new ArrayList<>(cet.values()));
        List<Entry> all=new ArrayList<>();
        for(List<Entry> list:books.values()){list.sort(ORDER);all.addAll(list);}
        for(List<Entry> list:modes)list.sort(ORDER);
        all.sort(ORDER);
        books.put(ALL_BOOKS,all);
    }
    private static Entry combine(Entry a,Entry b){
        Entry first=ORDER.compare(a,b)<=0?a:b;
        Entry merged=new Entry(CET,first.mode,first.card);
        merged.reason=first.reason;merged.at=first.at;
        merged.errors=a.errors+b.errors;merged.forgotten=a.forgotten+b.forgotten;
        return merged;
    }
}
