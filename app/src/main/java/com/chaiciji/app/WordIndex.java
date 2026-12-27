package com.chaiciji.app;

import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import java.util.*;
import static com.chaiciji.app.Rules.*;

/** Built once per installed dictionary. A reference book holds pointers, never CET ownership. */
final class WordIndex {
    static final String[] NAMES={"四六级","高考","考研","雅思","托福"};
    final Map<Integer,List<Card>> books=new LinkedHashMap<>();
    final List<Card> all;
    private final Map<Integer,Card> byId=new HashMap<>();
    private final Map<String,Card> spellings=new HashMap<>();
    private final Map<Integer,Integer> membership=new HashMap<>();
    WordIndex(List<Card> cet,SQLiteDatabase db){
        for(int i=1;i<NAMES.length;i++)books.put(i,new ArrayList<>());
        List<Card> words=new ArrayList<>();
        for(Card word:cet)if(word.active)words.add(word);
        if(db!=null){
            try(Cursor c=db.rawQuery("SELECT id,word,meaning,uk_ipa,us_ipa,uk_tokens,us_tokens FROM extra ORDER BY id",null)){
                while(c.moveToNext()){
                    Reading sound=new Reading(1,"",true,c.getString(3),c.getString(4),c.getBlob(5),c.getBlob(6));
                    words.add(entry(c.getInt(0),c.getString(1),c.getString(2),Collections.singletonList(sound)));
                }
            }
        }
        for(Card card:words){
            byId.put(card.id,card);
            spellings.putIfAbsent(card.key.main,card);
        }
        for(Card card:words)if(!card.aliases.isEmpty()){
            for(String alternate:card.aliases.split(" / "))spellings.putIfAbsent(Lookup.normalize(alternate),card);
        }
        if(db!=null){
            try(Cursor c=db.rawQuery("SELECT book,card FROM book_cards ORDER BY book,card",null)){
                while(c.moveToNext()){
                    int book=c.getInt(0),id=c.getInt(1);
                    Card card=byId.get(id);
                    if(card==null)continue;
                    books.get(book).add(card);
                    membership.merge(id,1<<book,(a,b)->a|b);
                }
            }
        }
        books.replaceAll((k,v)->{
            v.sort(Comparator.comparing(card->card.key.main));
            return Collections.unmodifiableList(v);
        });
        all=Collections.unmodifiableList(words);
    }
    static Card entry(int id,String word,String meaning,List<Reading> readings){
        return new Card(id,word,Lookup.normalize(word),readings.isEmpty()?"":readings.get(0).usIpa,meaning,
                "",0,0,"","","","","",true,"",readings);
    }
    Card card(int id){return byId.get(id);}
    boolean contains(int book,int id){
        return book>=1 && book<NAMES.length && (membership.getOrDefault(id,0)&(1<<book))!=0;
    }
    Card exact(String word){return spellings.get(Lookup.normalize(word));}
    String label(Card card){
        if(card.id<0)return "自定义词书";
        int mask=membership.getOrDefault(card.id,0);
        StringJoiner names=new StringJoiner(" · ");
        for(int i=1;i<NAMES.length;i++)if((mask & (1<<i))!=0)names.add(NAMES[i]);
        return names.toString();
    }
}
