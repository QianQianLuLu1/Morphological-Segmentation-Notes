package com.chaiciji.app;

import java.util.*;

/** Pure draw and review rules, shared with the JVM tests. */
final class Rules {
    static final String[] MODES = {"入门", "进阶", "挑战"};
    static final String[] POOLS = {"全部", "四级", "六级"};
    static final String[] TIERS = {"普通", "稀有", "史诗", "传说"};
    static final int[] LEVELS = {0, 4, 6};
    static final long DAY = 86_400_000L;
    private static final int[][] MINUTES = {{5,120,1440},{15,360,4320},{30,720,10080}};

    static final class Reading {
        final int index;
        final String label,ukIpa,usIpa;
        final boolean primary;
        final byte[] ukTokens,usTokens;
        Reading(int index,String label,boolean primary,String ukIpa,String usIpa,byte[] ukTokens,byte[] usTokens){
            this.index=index;this.label=label;this.primary=primary;
            this.ukIpa=ukIpa;this.usIpa=usIpa;this.ukTokens=ukTokens;this.usTokens=usTokens;
        }
    }
    static final class Example {
        final String translation;
        final Reading audio;
        Example(String translation,byte[] ukTokens,byte[] usTokens){
            this.translation=translation;
            // Word readings start at one. Zero keeps the example in its own cache entry.
            audio=new Reading(0,"例句",false,"","",ukTokens,usTokens);
        }
    }
    static final class Morphology {
        final String[] parts,types,glosses;
        final String hint;
        Morphology(String parts,String types,String glosses,String hint){
            this.parts=parts.split("[|]");this.types=types.split("[|]");
            this.glosses=glosses.split("[|]");this.hint=hint;
        }
    }
    static final class Frequency {
        static final Frequency NONE=new Frequency(0,0,0,0);
        static final String[] ORDER={"默认顺序","四级阅读优先","六级高频优先"};
        static final String[] FILTER={"不限词频","四级阅读高频","六级真题高频"};
        final int reading4,occurrences6,months6,years6;
        Frequency(int four,int six,int months,int years){
            reading4=four;occurrences6=six;months6=months;years6=years;
        }
        int score(int focus){
            return focus==1?reading4:focus==2?occurrences6:0;
        }
        String label(){
            String a=reading4>0?"四级阅读 "+reading4+" 次":"";
            String b=occurrences6>0?"六级 "+occurrences6+" 次 · 跨 "+years6+" 年":"";
            return a.isEmpty()?b:b.isEmpty()?a:a+"　"+b;
        }
    }
    static final class Card {
        final Example bilingual;
        final Frequency frequency;
        final Lookup.Key key;
        final int id, level, tier;
        final boolean active;
        final List<Reading> readings;
        final Morphology morphology;
        final String word, spell, ipa, meaning, example, aliases, family, source, author, license,clue;
        Card(int id, String word, String spell, String ipa, String meaning, String example,
             int level, int tier, String aliases, String family, String source, String author, String license) {
            this(id,word,spell,ipa,meaning,example,level,tier,aliases,family,source,author,license,true,"");
        }
        Card(int id, String word, String spell, String ipa, String meaning, String example,
             int level, int tier, String aliases, String family, String source, String author, String license,
             boolean active,String clue) {
            this(id,word,spell,ipa,meaning,example,level,tier,aliases,family,source,author,license,active,clue,Collections.emptyList());
        }
        Card(int id, String word, String spell, String ipa, String meaning, String example,
             int level, int tier, String aliases, String family, String source, String author, String license,
             boolean active,String clue,List<Reading> readings) {
            this(id,word,spell,ipa,meaning,example,level,tier,aliases,family,source,author,license,active,clue,readings,null);
        }
        Card(int id, String word, String spell, String ipa, String meaning, String example,
             int level, int tier, String aliases, String family, String source, String author, String license,
             boolean active,String clue,List<Reading> readings,Morphology morphology) {
            this(id,word,spell,ipa,meaning,example,level,tier,aliases,family,source,author,license,
                    active,clue,readings,morphology,Frequency.NONE);
        }
        Card(int id, String word, String spell, String ipa, String meaning, String example,
             int level, int tier, String aliases, String family, String source, String author, String license,
             boolean active,String clue,List<Reading> readings,Morphology morphology,Frequency frequency) {
            this(id,word,spell,ipa,meaning,example,level,tier,aliases,family,source,author,license,
                    active,clue,readings,morphology,frequency,null);
        }
        Card(int id, String word, String spell, String ipa, String meaning, String example,
             int level, int tier, String aliases, String family, String source, String author, String license,
             boolean active,String clue,List<Reading> readings,Morphology morphology,Frequency frequency,Example bilingual) {
            this.bilingual=bilingual;
            this.frequency=frequency;
            this.key=new Lookup.Key(word,aliases,family);
            this.morphology=morphology;
            this.readings=Collections.unmodifiableList(readings);
            this.active=active;this.clue=clue;
            this.id=id; this.word=word; this.spell=spell; this.ipa=ipa; this.meaning=meaning;
            this.example=example; this.level=level; this.tier=tier; this.aliases=aliases;
            this.family=family; this.source=source; this.author=author; this.license=license;
        }
        Reading primaryReading(){
            for(Reading reading:readings)if(reading.primary)return reading;
            return null;
        }
        String number(){return String.format(Locale.ROOT, "%04d", id);}
        String detail(){return "CET-" + level + " · " + TIERS[tier];}
        String partOfSpeech(){
            if(meaning.startsWith("情态"))return "情态动词";
            if(meaning.startsWith("vt.vi."))return "vt.vi.";
            int end=meaning.indexOf('.');
            if(level==0 && (end<1 || end>8 || !meaning.substring(0,end).matches("[a-z]+")))return "";
            return end<0?"":meaning.substring(0,end+1);
        }
        String intermediateHint(){
            if(!clue.isEmpty())return clue;
            String term=meaning.substring(partOfSpeech().length()).trim().split("[，；（ 　]",2)[0];
            return term.substring(0,Math.min(2,term.length()/2));
        }
    }

    enum ReviewOrder { MANUAL, REPEATED, MISSED, FUZZY, NORMAL }
    static final class Progress {
        final int id, reviews, streak;
        final long due;
        final ReviewOrder order;
        Progress(int id,int reviews,int streak,long due){
            this(id,reviews,streak,due,ReviewOrder.NORMAL);
        }
        private Progress(int id,int reviews,int streak,long due,ReviewOrder order){
            this.id=id; this.reviews=reviews; this.streak=streak; this.due=due;this.order=order;
        }
        Progress ordered(ReviewOrder value){
            return new Progress(id,reviews,streak,due,value);
        }
        // Priority only breaks the choice between eligible reviews. Exact ties
        // retain the existing mode preference and card order.
        boolean dueBefore(Progress best,long now){
            if(reviews==0 || due>now)return false;
            if(best==null)return true;
            return order==best.order?due<best.due:order.compareTo(best.order)<0;
        }
    }
    static Progress rate(Progress old,int mode,int grade,long now) {
        return rate(old,mode,grade,now,false);
    }
    // A failed formal answer caps only the next successful rating. Queue
    // priority and the self-rating streak are independent of this adjustment.
    static Progress rate(Progress old,int mode,int grade,long now,boolean afterMiss) {
        if(mode<0 || mode>=3 || grade<0 || grade>=3) throw new IllegalArgumentException("Invalid grade");
        long base = MINUTES[mode][grade] * 60_000L;
        long delta = grade==2 ? Math.min(60*DAY, base << Math.min(6,old.streak)) : base;
        if(afterMiss && grade==2 && old.reviews>0)delta=Math.min(base,3*DAY);
        return new Progress(old.id,old.reviews+1,grade==2 ? old.streak+1 : 0,now+delta);
    }
    static String nextInterval(Progress current,int mode,int grade,boolean afterMiss){
        long minutes=rate(current,mode,grade,0,afterMiss).due/60_000L;
        return (minutes<60?minutes+" 分钟":minutes<1440?(minutes/60)+" 小时":(minutes/1440)+" 天")+"后";
    }

    /** Sample fresh cards first, then repeats. Homographs and alternate spellings share a key. */
    static int[] draw(Card[] cards, int[] owned, int pool, int size, Random rng) {
        return draw(Arrays.asList(cards),id->owned[id],pool,size,rng);
    }
    static int[] draw(List<Card> cards, java.util.function.IntUnaryOperator owned, int pool, int size, Random rng) {
        if (size!=1 && size!=5) throw new IllegalArgumentException("Invalid pack size");
        ArrayList<Card> fresh=new ArrayList<>(), old=new ArrayList<>();
        for(Card c:cards) {
            if(pool!=0 && c.level!=LEVELS[pool]) continue;
            (owned.applyAsInt(c.id)==0?fresh:old).add(c);
        }
        Set<String> used=new HashSet<>();
        int[] result=new int[size];
        int n=0;
        for(ArrayList<Card> list:Arrays.asList(fresh,old)) {
            for(int left=list.size();left>0;left--) {
                int index=rng.nextInt(left);
                Card card=list.get(index);
                list.set(index,list.get(left-1));
                if(used.add(card.spell)) result[n++]=card.id;
                if(n==size) return result;
            }
        }
        throw new IllegalStateException("Not enough distinct spellings");
    }
    // Prefer 90–120 Hz at the current resolution. When that range is absent,
    // request the lowest faster option (for example a 60/144 Hz phone).
    static boolean betterRate(float current,float candidate) {
        if(!(candidate>=89f))return false;
        if(current<89f)return true;
        if(candidate<=120.5f)return current>120.5f || candidate>current;
        return current>120.5f && candidate<current;
    }

    static boolean matches(Card c,int pool,int rarity,int status,int copies) {
        return (pool==0 || LEVELS[pool]==c.level) && (rarity==0 || rarity==c.tier+1)
            && (status==0 || (status==1)==(copies>0));
    }
}
