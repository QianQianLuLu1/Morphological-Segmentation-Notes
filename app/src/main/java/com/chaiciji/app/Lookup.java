package com.chaiciji.app;

import java.text.Normalizer;
import java.util.*;
import java.util.regex.Pattern;
import static com.chaiciji.app.Rules.Card;

/** Search accepts spelling variants. Quiz answers keep their stricter, independent rules. */
final class Lookup {
    private static final Pattern EXTRA=Pattern.compile("[\\p{M}\\s'’‐‑–-]+");
    static String normalize(String value){
        // Most built-in keys are empty or already lowercase ASCII. Avoid a
        // Unicode normalization and regex allocation for each at cold start.
        boolean ready=true;
        for(int i=0;i<value.length();i++){
            char ch=value.charAt(i);
            if(ch<'a' || ch>'z'){ready=false;break;}
        }
        if(ready)return value;
        return EXTRA.matcher(Normalizer.normalize(value,Normalizer.Form.NFKD).toLowerCase(Locale.ROOT)).replaceAll("");
    }
    static final class Key {
        final String main,aliases,family;
        Key(String word,String variants,String relatives){
            main=normalize(word);aliases=normalize(variants);family=normalize(relatives);
        }
        int match(String q,String definition){
            if(main.equals(q))return 0;
            if(!aliases.isEmpty() && ("/"+aliases+"/").contains("/"+q+"/"))return 1;
            if(main.startsWith(q))return 2;
            if(main.contains(q) || aliases.contains(q))return 3;
            if(definition.contains(q))return 4;
            return family.contains(q)?5:-1;
        }
    }
    static List<Card> find(Iterable<Card> source,String text){
        String q=normalize(text);
        if(q.isEmpty())return Collections.emptyList();
        List<List<Card>> buckets=new ArrayList<>();
        for(int i=0;i<6;i++)buckets.add(new ArrayList<>());
        for(Card c:source){
            int rank=c.key.match(q,c.meaning);
            if(rank>=0 && c.active)buckets.get(rank).add(c);
        }
        List<Card> hits=buckets.get(0);
        for(int i=1;i<buckets.size();i++)hits.addAll(buckets.get(i));
        return hits;
    }
}
