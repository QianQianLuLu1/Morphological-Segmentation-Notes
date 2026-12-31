package com.chaiciji.app;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.Pattern;
import static com.chaiciji.app.Rules.*;

/** Compiled from tools/scenes.json. A scene references specific senses, never a spelling lookup. */
final class Scenes {
    record Target(int card,String word) {
        Pattern inText(){return Pattern.compile("\\b"+Pattern.quote(word)+"\\b",Pattern.CASE_INSENSITIVE);}
    }
    record Line(int id,String english,String translation,Reading reading) {}
    record Question(String prompt,List<String> choices,int correct,String reason) {}
    record Scene(int book,boolean talk,String title,List<Target> targets,List<Line> lines,List<Question> questions) {
        String type(){return talk?"对话":"短文";}
        boolean belongs(WordIndex dictionary){
            for(Target target:targets){
                Card card=dictionary.card(target.card);
                if(card==null || !card.active || !target.word.equals(card.word) ||
                        (book==0?card.level==0:!dictionary.contains(book,card.id)))return false;
            }
            return true;
        }
    }
    private Scenes(){}
    private static IOException invalid(){return new IOException("语境材料不完整");}
    private static byte[] decode(String encoded)throws IOException{
        byte[] tokens=Base64.getDecoder().decode(encoded);
        if(tokens.length<3 || tokens.length>510)throw invalid();
        for(byte id:tokens)if(id==0)throw invalid();
        return tokens;
    }
    private static final class Passage {
        final int book;
        final boolean talk;
        final String title;
        final List<Target> targets=new ArrayList<>();
        final List<Line> lines=new ArrayList<>();
        final List<Question> questions=new ArrayList<>();
        Passage(String[] fields)throws IOException{
            if(fields.length!=10)throw invalid();
            book=Integer.parseInt(fields[1]);talk=fields[2].equals("talk");title=fields[3];
            if(book<0 || book>=5 || (!talk && !fields[2].equals("read")))throw invalid();
            for(int i=4;i<10;i+=2)targets.add(new Target(Integer.parseInt(fields[i]),fields[i+1]));
        }
        void line(String[] fields,int id)throws IOException{
            if(fields.length!=6 || !questions.isEmpty() || lines.size()>=6 || Integer.parseInt(fields[1])!=id)
                throw invalid();
            Reading audio=new Reading(0,"语境",false,"","",decode(fields[4]),decode(fields[5]));
            lines.add(new Line(id,fields[2],fields[3],audio));
        }
        void question(String[] fields)throws IOException{
            if(fields.length!=7 || lines.size()<4 || questions.size()>=2)throw invalid();
            int correct=Integer.parseInt(fields[5]);
            List<String> choices=List.of(fields[2],fields[3],fields[4]);
            if(correct<0 || correct>=3 || new HashSet<>(choices).size()!=3)throw invalid();
            questions.add(new Question(fields[1],choices,correct,fields[6]));
        }
        Scene finish()throws IOException{
            if(questions.size()!=2)throw invalid();
            for(Target target:targets){
                Pattern pattern=target.inText();
                if(lines.stream().noneMatch(line->pattern.matcher(line.english).find()))throw invalid();
            }
            return new Scene(book,talk,title,Collections.unmodifiableList(targets),
                    Collections.unmodifiableList(lines),Collections.unmodifiableList(questions));
        }
    }
    static List<Scene> read(InputStream stream)throws IOException{
        List<Scene> result=new ArrayList<>();
        int sequence=200000;
        try(BufferedReader reader=new BufferedReader(new InputStreamReader(stream,StandardCharsets.UTF_8))){
            Passage part=null;
            for(String row;(row=reader.readLine())!=null;){
                String[] fields=row.split("\t",-1);
                for(String value:fields)if(value.isEmpty())throw invalid();
                if(fields[0].equals("S")){
                    if(part!=null)result.add(part.finish());
                    part=new Passage(fields);
                }else if(part==null)throw invalid();
                else if(fields[0].equals("L"))part.line(fields,++sequence);
                else if(fields[0].equals("Q"))part.question(fields);
                else throw invalid();
            }
            if(part!=null)result.add(part.finish());
        }catch(IllegalArgumentException error){throw invalid();}
        int[] counts=new int[10];
        Set<Integer> cards=new HashSet<>();
        for(Scene scene:result){
            counts[scene.book*2+(scene.talk?1:0)]++;
            for(Target target:scene.targets)if(!cards.add(target.card))throw invalid();
        }
        for(int count:counts)if(count!=2)throw invalid();
        if(sequence!=200100)throw invalid();
        return Collections.unmodifiableList(result);
    }
}
