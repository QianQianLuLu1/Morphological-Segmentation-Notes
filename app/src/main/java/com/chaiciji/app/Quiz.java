package com.chaiciji.app;

import java.text.Normalizer;
import java.util.*;
import java.util.regex.Pattern;
import static com.chaiciji.app.Rules.*;

/** A distractor may share neither a spelling nor a listed meaning with the prompt. */
final class Quiz {
    static final int SPELL=0, CHOICE=1, MIX=2, CLOZE=3, ARRANGE=4, MEANING=5;
    static final String[] KINDS={"听音拼写","中文选词","混合测试","例句填空"};
    static final String[] SCOPES={"全部","入门","进阶","挑战"};
    static final int[] SIZES={5,10,20};
    private static final Pattern NOTE=Pattern.compile("（[^）]*）|\\([^)]*\\)|/[^/]+/");
    private static final Pattern SPOILER=Pattern.compile("（[^）]*[a-zA-Z/][^）]*）|\\([^)]*\\)|/[^/]+/");
    private static final Pattern NON_CHINESE=Pattern.compile("[^\\p{IsHan}，、；…（）]+");
    private static final Pattern LATIN=Pattern.compile("[^\\p{IsHan}，、；…]+");
    private static final Pattern MARKS=Pattern.compile("\\p{M}+");
    // The alias column also contains abbreviations, related nouns and different-sounding synonyms.
    // Only accept explicit orthographic variants, never every value in that column.
    private static final Set<String> VARIANTS=new HashSet<>(Arrays.asList((
            "analyze appall armor authorize axe blond catalog center centimeter check cigarette "+
            "color cozy criticize dialog disk dispatch distill enroll encyclopedia endeavor esthetic favor fiber "+
            "flavor fulfill glamor gram gray harbor honor humor inquire install installment Internet jail "+
            "jeopardize kilometer know-how labor license liter maneuver mechanize meter millimeter mobilize mold neighbor "+
            "odor organize paralyze plough practise program realize recognize rigor rumor skeptical story sulfur "+
            "theater tumor tyre utilize vapor wagon").toLowerCase(Locale.ROOT).split(" ")));
    private static String normalized(String s){
        return MARKS.matcher(Normalizer.normalize(s,Normalizer.Form.NFKD)).replaceAll("")
                .trim().toLowerCase(Locale.ROOT).replace('’','\'').replace('‑','-').replace('–','-')
                .replaceAll("\\s+"," ");
    }
    static boolean accepts(Card c,String input){
        if(input==null || input.isEmpty())return false;
        String s=normalized(input);
        if(s.equals(normalized(c.word)))return true;
        if(c.word.equals("kilogram"))return s.equals("kilogramme");
        if(c.word.equals("gaol"))return s.equals("jail");
        if(c.word.equals("despatch"))return s.equals("dispatch");
        if(c.word.equals("aesthetic"))return s.equals("esthetic");
        if(c.word.equals("enquire"))return s.equals("inquire");
        if(c.word.equals("baby boom") || c.word.equals("jet lag") || c.word.equals("hot dog"))
            return c.word.replace(" ","").equals(s);
        if(!VARIANTS.contains(c.word.toLowerCase(Locale.ROOT)))return false;
        for(String other:c.aliases.split(" / "))if(!other.isEmpty() && s.equals(normalized(other)))return true;
        return false;
    }
    static String mask(Card card){return mask(card.word,card.example);}
    static String mask(String word,String sentence){
        if(sentence.isEmpty() || word.isEmpty())return "";
        String boundary="[\\p{L}\\p{M}\\p{N}]";
        Pattern pattern=Pattern.compile("(?<!"+boundary+")"+Pattern.quote(word)+"(?!"+boundary+")",
                Pattern.CASE_INSENSITIVE|Pattern.UNICODE_CASE);
        String masked=pattern.matcher(sentence).replaceAll("____");
        return masked.equals(sentence)?"":masked;
    }
    static String clue(Card c){
        String first=c.meaning.split("　",2)[0];
        String text=NON_CHINESE.matcher(SPOILER.matcher(first).replaceAll("")).replaceAll("");
        return text.replaceAll("^[，、；]+|[，、；]+$","");
    }
    static String definition(Card c){
        String text=clue(c);
        if(text.codePoints().anyMatch(Character::isLetter))return text;
        // Custom glosses may be entirely in English. Do not turn a repeated
        // spelling into a prompt made of punctuation alone.
        String spelling=c.word.replaceAll("\\s+"," ");
        String gloss=c.meaning.replaceAll("\\s+"," ");
        text=gloss.replaceAll("(?iu)"+Pattern.quote(spelling),"…");
        if(normalized(text).contains(normalized(spelling)))
            text=normalized(text).replace(normalized(spelling),"…");
        return text.codePoints().anyMatch(Character::isLetterOrDigit)?text:"";
    }
    static final class Question {
        final Card word;
        final int kind;
        final List<Card> options;
        final boolean hint;
        Question(Card word,int kind,List<Card> options,boolean hint){
            this.word=word;this.kind=kind;this.options=options;this.hint=hint;
        }
        boolean right(String answer){return kind==CHOICE?word.word.equals(answer):accepts(word,answer);}
    }
    static final class Round {
        final String id;
        final long started;
        final int kind,scope;
        final boolean wrongOnly;
        final List<Question> questions;
        Round(int kind,int scope,boolean wrongOnly,List<Question> questions){
            this(UUID.randomUUID().toString(),System.currentTimeMillis(),kind,scope,wrongOnly,questions);
        }
        Round(String id,long started,int kind,int scope,boolean wrongOnly,List<Question> questions){
            this.id=id;this.started=started;this.kind=kind;this.scope=scope;
            this.wrongOnly=wrongOnly;this.questions=questions;
        }
    }
    private static boolean sameSound(Card card,Collection<Card> library){
        Reading r=card.primaryReading();
        if(r==null)return false;
        for(Card other:library)if(!card.word.equals(other.word) || !card.aliases.equals(other.aliases)){
            for(Reading phonetic:other.readings)
                if(phonetic.ukIpa.equals(r.ukIpa) || phonetic.usIpa.equals(r.usIpa))return true;
        }
        return false;
    }
    private static Set<String> senses(Card card){
        Set<String> out=new HashSet<>();
        for(String part:NOTE.matcher(card.meaning).replaceAll("").split("[　，；、]")){
            String term=LATIN.matcher(part).replaceAll("");
            if(!term.isEmpty())out.add(term);
        }
        return out;
    }
    private static boolean overlap(Set<String> meanings,Set<String> other){
        for(String a:meanings)for(String b:other)
            if(a.equals(b) || Math.min(a.length(),b.length())>=2 && (a.contains(b)||b.contains(a)))return true;
        return false;
    }
    // Group cheap references once. Parse all senses of a spelling (including other cards)
    // only if it is actually considered for this round.
    private static final class Meanings {
        final Map<String,List<Card>> cards=new HashMap<>();
        final Map<String,Set<String>> cache=new HashMap<>();
        Meanings(Collection<Card> library){
            for(Card word:library)cards.computeIfAbsent(word.spell,k->new ArrayList<>(1)).add(word);
        }
        Set<String> get(String spelling){
            return cache.computeIfAbsent(spelling,key->{
                Set<String> all=new HashSet<>();
                for(Card word:cards.getOrDefault(key,Collections.emptyList()))all.addAll(senses(word));
                return all;
            });
        }
    }
    static List<Question> today(Collection<Card> book,Set<Integer> reviewed,Random rng){
        List<Card> pool=new ArrayList<>();
        for(Card c:book)if(c.active && reviewed.contains(c.id))pool.add(c);
        // Limit choices too, while checking for ambiguous sounds and meanings across the whole book.
        return draw(pool,pool,book,MIX,5,rng);
    }
    static List<Question> draw(List<Card> pool,List<Card> learned,Collection<Card> library,int kind,int limit,Random rng){
        List<Question> result=new ArrayList<>();
        List<Card> targets=new ArrayList<>(pool),options=new ArrayList<>(learned);
        Collections.shuffle(targets,rng);
        Set<String> used=new HashSet<>();
        Meanings meanings=(kind==CHOICE || kind==MIX) && learned.size()>1?new Meanings(library):null;
        Set<Set<String>> noOptions=new HashSet<>();
        boolean choiceFirst=rng.nextBoolean();
        for(Card w:targets){
            if(result.size()>=limit)break;
            if(!w.active)continue;
            if(kind==CLOZE){
                if(!mask(w).isEmpty() && used.add(w.spell))result.add(new Question(w,CLOZE,Collections.emptyList(),false));
                continue;
            }
            if(!used.add(w.spell))continue;
            boolean multi=kind==CHOICE || kind==MIX && (result.size()%2==0)==choiceFirst;
            Set<String> senses=multi && meanings!=null?meanings.get(w.spell):Collections.emptySet();
            if(!senses.isEmpty() && !noOptions.contains(senses) && !clue(w).isEmpty()){
                Collections.shuffle(options,rng);
                List<Card> picks=new ArrayList<>();picks.add(w);
                Set<String> labels=new HashSet<>();labels.add(w.spell);
                Set<String> taken=new HashSet<>(senses);
                for(Card c:options){
                    if(!c.active || !labels.add(c.spell))continue;
                    Set<String> candidate=meanings.get(c.spell);
                    if(candidate.isEmpty() || overlap(taken,candidate))continue;
                    picks.add(c);taken.addAll(candidate);
                    if(picks.size()==4)break;
                }
                if(picks.size()>1){
                    Collections.shuffle(picks,rng);result.add(new Question(w,CHOICE,picks,false));continue;
                }
                // Every candidate already overlapped the prompt. Equivalent
                // senses in a large imported book would repeat the same scan.
                noOptions.add(senses);
            }
            if(kind!=CHOICE && w.primaryReading()!=null)
                result.add(new Question(w,SPELL,Collections.emptyList(),sameSound(w,library)));
        }
        return result;
    }

    /** Only book_answers stores definition prompts as Books.TEXT. */
    static void fillText(List<Question> questions,List<Card> pool,int limit,Random random){
        if(questions.size()>=limit)return;
        Set<String> used=new HashSet<>();
        for(Question q:questions)used.add(q.word.spell);
        List<Card> targets=new ArrayList<>(pool);
        Collections.shuffle(targets,random);
        for(Card word:targets){
            if(questions.size()>=limit)break;
            if(word.active && !used.contains(word.spell) && !definition(word).isEmpty()){
                used.add(word.spell);
                questions.add(new Question(word,Books.TEXT,Collections.emptyList(),false));
            }
        }
    }
}
