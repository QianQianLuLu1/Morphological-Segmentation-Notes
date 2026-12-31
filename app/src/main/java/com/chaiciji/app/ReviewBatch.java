package com.chaiciji.app;

import java.util.*;
import java.util.function.Function;

/** A drill can contain several books, including two copies of the same sense.
 * The undo receipt belongs to the current result, never to the whole queue. */
final class ReviewBatch {
    record Word(int book,int card) {}
    final Set<Word> missed=new LinkedHashSet<>();
    long at;
    List<Word> targets=List.of();

    void include(int book,int card){
        if(book>=0 && (book>=Books.FIRST_CUSTOM?card<0:card>0))missed.add(new Word(book,card));
    }
    List<Word> available(Function<Word,Long> queuedAt){
        List<Word> result=new ArrayList<>();
        for(Word w:missed)if(queuedAt.apply(w)==null)result.add(w);
        return result;
    }
    void plan(Function<Word,Long> queuedAt,long now){
        targets=available(queuedAt);
        at=now;
    }
    List<Word> added(Function<Word,Long> queuedAt){
        List<Word> result=new ArrayList<>();
        for(Word w:targets)if(missed.contains(w) && Objects.equals(queuedAt.apply(w),at))result.add(w);
        return result;
    }
}
