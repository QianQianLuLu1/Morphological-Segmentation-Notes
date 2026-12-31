package com.chaiciji.app;

import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import java.util.*;
import static com.chaiciji.app.Rules.*;
import static com.chaiciji.app.Statistics.*;

/** Seven recorded local dates. Deriving this view never changes an existing due date. */
final class WeakWords {
    static final int FORGOT=0,FUZZY=1,CLEARED=2,INCORRECT=3;
    static final class Entry {
        final int book,mode,card;
        int reason,errors,forgotten;
        long at=-1;
        private long sequence;
        private boolean answer;
        private ReviewOrder combinedOrder;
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
        ReviewOrder order(){
            if(combinedOrder!=null)return combinedOrder;
            if(reason==CLEARED)return ReviewOrder.NORMAL;
            if(reason==FUZZY)return ReviewOrder.FUZZY;
            return errors+forgotten>=2?ReviewOrder.REPEATED:ReviewOrder.MISSED;
        }
    }
    private static final Comparator<Entry> ORDER=Comparator.comparing(Entry::order)
            .thenComparing(Comparator.comparingLong((Entry e)->e.at).reversed())
            .thenComparingInt(e->e.book).thenComparingInt(e->e.card).thenComparingInt(e->e.mode);

    private final List<List<Entry>> modes=Arrays.asList(new ArrayList<>(),new ArrayList<>(),new ArrayList<>());
    private final Map<Integer,List<Entry>> books=new HashMap<>();
    private final Map<Integer,Integer> reached=new HashMap<>();
    int recentCount(int book){return reached.getOrDefault(book,0);}
    List<Entry> list(int book,int mode){
        if(book==CET && mode>=0)return modes.get(mode);
        return books.getOrDefault(book,Collections.emptyList());
    }
    boolean afterMiss(int book,int mode,int card){
        for(Entry e:list(book,mode))if(e.card==card)return e.reason==INCORRECT;
        return false;
    }

    // Resolve the same event inside the grading transaction, even when the
    // caller has no UI snapshot (or an answer arrived after that snapshot).
    static boolean afterMiss(SQLiteDatabase db,int book,int mode,int card,long now){
        long day=Learning.day(now);
        String where=" WHERE day BETWEEN ?1 AND ?2 AND card=?3 AND "+(book==CET?"mode":"book")+"=?4";
        String sql="SELECT 0,at,0,id FROM "+(book==CET?"review_info JOIN reviews ON review=id":"book_reviews")+where+
                " UNION ALL SELECT 1-correct,at,1,"+(book==CET?"rowid FROM answers":"id FROM book_answers")+where+
                " ORDER BY 2 DESC,3 DESC,4 DESC LIMIT 1";
        try(Cursor c=db.rawQuery(sql,new String[]{""+(day-6),""+day,""+card,""+(book==CET?mode:book)})){
            return c.moveToFirst() && c.getInt(0)==1;
        }
    }

    List<List<Entry>> groups(Store.State state,int book,int mode){
        return Drill.groups(list(book,mode),e->state.word(e.card).spell);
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
                int result=c.getInt(3);
                long at=c.getLong(4),sequence=c.getLong(6);
                boolean answer=c.getInt(5)!=0;
                if(answer){
                    Learning.Word combined=book==CET?state.learning.words.get(card):null;
                    int streak=book!=CET?p.streak:combined==null?0:combined.remembered;
                    state.mastery.record(book,mode,card,result==CLEARED,at,sequence,streak,p.streak);
                }
                Entry e=recent.computeIfAbsent(p,ignored->new Entry(book,mode,card));
                e.record(result,at,answer,sequence);
            }
        }
        Map<Integer,Entry> cet=new HashMap<>();
        Set<Integer> cetCards=new HashSet<>();
        for(Map.Entry<Progress,Entry> item:recent.entrySet()){
            Entry e=item.getValue();
            if(e.book==CET)cetCards.add(e.card);
            else reached.merge(e.book,1,Integer::sum);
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
        reached.put(CET,cetCards.size());
        books.put(CET,new ArrayList<>(cet.values()));
        List<Entry> all=new ArrayList<>();
        for(List<Entry> list:books.values()){list.sort(ORDER);all.addAll(list);}
        for(List<Entry> list:modes)list.sort(ORDER);
        all.sort(ORDER);
        books.put(ALL_BOOKS,all);
    }
    static Entry combine(Entry a,Entry b){
        Entry first=ORDER.compare(a,b)<=0?a:b;
        Entry merged=new Entry(CET,first.mode,first.card);
        merged.reason=first.reason;merged.at=first.at;
        // Only the displayed totals cross modes. One miss in each of two
        // different modes must never promote the combined card.
        merged.combinedOrder=first.order();
        merged.errors=a.errors+b.errors;merged.forgotten=a.forgotten+b.forgotten;
        return merged;
    }
}
