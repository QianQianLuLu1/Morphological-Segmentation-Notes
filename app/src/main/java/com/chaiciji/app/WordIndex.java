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
    static final class Association {
        final String kind,note,example;
        final int other;
        Association(Cursor c){kind=c.getString(1);other=c.getInt(2);example=c.getString(3);note=c.getString(4);}
    }
    private final Map<Integer,List<Association>> links=new HashMap<>();
    List<Association> related(int id){return links.getOrDefault(id,Collections.emptyList());}
    private final Map<Integer,Card> byId=new HashMap<>();
    private final Map<String,Card> spellings=new HashMap<>();
    private final Map<Integer,Integer> membership=new HashMap<>();
    WordIndex(List<Card> cet,SQLiteDatabase db){
        for(int i=1;i<NAMES.length;i++)books.put(i,new ArrayList<>());
        List<Card> words=new ArrayList<>();
        for(Card word:cet)if(word.active)words.add(word);
        if(db!=null){
            try(Cursor c=db.rawQuery("SELECT id,word,meaning,uk_ipa,us_ipa,e.uk_tokens,e.us_tokens,rarity,parts,types,meanings,hint,"+
                    "x.example,x.translation,x.uk_tokens,x.us_tokens FROM extra e JOIN extra_rank r ON r.card=e.id "+
                    "LEFT JOIN extra_parts m ON m.card=e.id LEFT JOIN extra_examples x ON x.card=e.id ORDER BY id",null)){
                while(c.moveToNext()){
                    Reading sound=new Reading(1,"",true,c.getString(3),c.getString(4),c.getBlob(5),c.getBlob(6));
                    Morphology parts=c.isNull(8)?null:new Morphology(c.getString(8),c.getString(9),c.getString(10),c.getString(11));
                    String word=c.getString(1);
                    Example sentence=c.isNull(12)?null:new Example(c.getString(13),c.getBlob(14),c.getBlob(15));
                    words.add(new Card(c.getInt(0),word,Lookup.normalize(word),sound.usIpa,c.getString(2),
                            sentence==null?"":c.getString(12),0,c.getInt(7),"","","","","",true,"",
                            Collections.singletonList(sound),parts,Frequency.NONE,sentence));
                }
            }
        }
        for(Card card:words){
            byId.put(card.id,card);
            spellings.putIfAbsent(card.key.main,card);
        }
        // Related forms (bike, heroine, etc.) are useful search hits. Importing
        // one must never substitute a different headword or its pronunciation.
        if(db!=null){
            try(Cursor c=db.rawQuery("SELECT card,kind,other,example,note FROM associations ORDER BY card,kind,other",null)){
                while(c.moveToNext())if(c.getInt(2)==0 || byId.containsKey(c.getInt(2)))
                    links.computeIfAbsent(c.getInt(0),k->new ArrayList<>()).add(new Association(c));
            }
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
