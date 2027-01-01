package com.chaiciji.app;

import java.io.*;
import java.nio.ByteBuffer;
import java.nio.charset.*;
import java.text.Normalizer;
import java.util.*;
import java.util.function.Function;
import java.util.regex.Pattern;
import static com.chaiciji.app.Rules.Card;

/** A preview is data only. Reading a document cannot change the user's library. */
final class BookImport {
    static final int MAX_BYTES=2*1024*1024,MAX_LINES=10000;
    private static final Pattern WORD=Pattern.compile("[\\p{IsLatin}\\p{M}0-9 ./'’+‐‑–-]+");
    private static final Pattern LETTER=Pattern.compile("\\p{IsLatin}");
    private static final Pattern CONTROL=Pattern.compile("[\\p{Cc}\\p{Cf}\\p{Cs}]");
    final List<Entry> entries=new ArrayList<>();
    final List<Update> updates=new ArrayList<>();
    final List<String> errors=new ArrayList<>();
    int duplicates,unchanged;
    static final class Entry {
        final String word,meaning,norm;
        final int ref;
        Entry(String word,String meaning,int ref){
            this.word=word;this.meaning=meaning;this.ref=ref;
            this.norm=Lookup.normalize(word);
            if(word.length()>80 || norm.length()>500 || norm.isEmpty() || !WORD.matcher(word).matches()
                    || !LETTER.matcher(word).find())throw new IllegalArgumentException("请填写 1 至 80 个字符的英文单词或短语");
            validateMeaning(meaning,ref);
        }
        static Entry reference(Card c){
            if(c.id<=0)throw new IllegalArgumentException("请选择词典中的单词");
            return new Entry(c.word,"",c.id);
        }
        static Entry parse(String word,String meaning,Function<String,Card> lookup){
            String form=Normalizer.normalize(word,Normalizer.Form.NFKC).trim();
            if(form.length()>80 || !WORD.matcher(form).matches() || CONTROL.matcher(word).find())
                throw new IllegalArgumentException("请填写 1 至 80 个字符的英文单词或短语");
            Card known=lookup.apply(form);
            return new Entry(known==null?form:known.word,meaning.trim(),known==null?0:known.id);
        }
    }
    static final class Update {
        final int card,ref;
        final String meaning;
        Update(int card,int ref,String meaning){this.card=card;this.ref=ref;this.meaning=meaning.trim();}
    }
    static void validateMeaning(String value,int ref){
        if(ref==0 && value.trim().isEmpty())throw new IllegalArgumentException("词库未收录，请补充释义");
        if(value.length()>500 || CONTROL.matcher(value).find())
            throw new IllegalArgumentException("释义限 500 字，不能包含控制字符");
    }
    static BookImport read(InputStream in,Function<String,Card> lookup,Set<String> existing) throws IOException {
        return readInternal(in,lookup,existing,Collections.emptyMap(),false);
    }
    /** Preview an import that may explicitly update existing custom definitions. */
    static BookImport read(InputStream in,Function<String,Card> lookup,Map<String,Card> existing,
                           boolean updateExisting) throws IOException {
        return readInternal(in,lookup,Collections.emptySet(),existing,updateExisting);
    }
    private static BookImport readInternal(InputStream in,Function<String,Card> lookup,Set<String> existing,
                                           Map<String,Card> existingCards,boolean updateExisting) throws IOException {
        if(in==null)throw new IOException("无法读取所选文件");
        ByteArrayOutputStream buffer=new ByteArrayOutputStream();
        byte[] part=new byte[8192];
        for(int n;(n=in.read(part))!=-1;){
            if(buffer.size()+n>MAX_BYTES)throw new IOException("每次最多读取 2 MB，请拆分后再导入");
            buffer.write(part,0,n);
        }
        String text;
        try{text=StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(buffer.toByteArray())).toString();}
        catch(CharacterCodingException e){throw new IOException("文件编码不符，请另存为 UTF-8 的 TXT 或 CSV");}
        if(text.startsWith("\ufeff"))text=text.substring(1);
        BookImport result=new BookImport();
        Set<String> seen=new HashSet<>(existing);
        Set<String> seenExisting=new HashSet<>();
        int row=0;boolean first=true;
        try(BufferedReader lines=new BufferedReader(new StringReader(text))){
            for(String line;(line=lines.readLine())!=null;){
                if(++row>MAX_LINES)throw new IOException("每次最多读取 10,000 行，请拆分后导入");
                if(line.trim().isEmpty())continue;
                try{
                    String[] fields=fields(line);
                    if(first && header(fields))continue;
                    Entry e=Entry.parse(fields[0],fields[1],lookup);
                    Card current=updateExisting?existingCards.get(e.norm):null;
                    if(current!=null){
                        if(!seenExisting.add(e.norm)){result.duplicates++;continue;}
                        if(current.meaning.trim().equals(e.meaning.trim()))result.unchanged++;
                        else result.updates.add(new Update(current.id,e.ref,e.meaning));
                    }else if(seen.add(e.norm))result.entries.add(e);else result.duplicates++;
                }catch(IllegalArgumentException ex){
                    String sample=line.substring(0,Math.min(32,line.length()));
                    result.errors.add("第 "+row+" 行 · "+ex.getMessage()+"\n"+CONTROL.matcher(sample).replaceAll(" "));
                }finally{first=false;}
            }
        }
        return result;
    }
    private static boolean header(String[] fields){
        String w=fields[0].toLowerCase(Locale.ROOT),m=fields[1].toLowerCase(Locale.ROOT);
        return ("word".equals(w) || "单词".equals(w) || "英文".equals(w)) &&
                ("释义".equals(m) || "中文".equals(m) || "meaning".equals(m) || "definition".equals(m) || "translation".equals(m));
    }
    // One physical line per entry. Protect quoted commas and "" escapes. An unclosed
    // quote is a bad row and must not consume valid entries on following lines.
    private static String[] fields(String line){
        String[] out={"",""};
        char split=line.indexOf('\t')>=0?'\t':',';
        StringBuilder value=new StringBuilder();
        int column=0;
        boolean quoted=false,closed=false;
        for(int i=0;i<line.length();i++){
            char ch=line.charAt(i);
            if(quoted){
                if(ch!='"')value.append(ch);
                else if(i+1<line.length() && line.charAt(i+1)=='"'){value.append(ch);i++;}
                else{quoted=false;closed=true;}
            }else if(ch==split){
                if(column==1)throw new IllegalArgumentException("列数过多，含英文逗号的释义请用双引号包围");
                out[column++]=value.toString().trim();value.setLength(0);closed=false;
            }else if(closed){
                if(!Character.isWhitespace(ch))throw new IllegalArgumentException("引号后有多余内容");
            }else if(ch=='"'){
                if(!value.toString().trim().isEmpty())throw new IllegalArgumentException("双引号格式有误");
                value.setLength(0);quoted=true;
            }else value.append(ch);
        }
        if(quoted)throw new IllegalArgumentException("双引号没有闭合");
        out[column]=value.toString().trim();
        return out;
    }
}
