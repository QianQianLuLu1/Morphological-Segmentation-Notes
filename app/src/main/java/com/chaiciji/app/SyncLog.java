package com.chaiciji.app;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;
import java.util.regex.Pattern;
import java.util.zip.*;

/** Values only. No SQL, local paths or device configuration cross the folder boundary. */
final class SyncLog {
    private SyncLog(){}
    private static final int MAGIC=0x43434a01;
    static final int LIMIT=500_000;
    private static final Pattern ID=Pattern.compile("[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}");
    private static final Pattern PART=Pattern.compile("[a-zA-Z0-9_.:-]{1,90}");
    static boolean valid(String value){return value!=null && ID.matcher(value).matches();}
    static String uuid(){return UUID.randomUUID().toString();}
    static String stable(String seed){
        try{
            byte[] digest=MessageDigest.getInstance("SHA-256").digest(seed.getBytes(StandardCharsets.UTF_8));
            java.nio.ByteBuffer b=java.nio.ByteBuffer.wrap(digest);
            return new UUID(b.getLong(),b.getLong()).toString();
        }catch(NoSuchAlgorithmException impossible){throw new AssertionError(impossible);}
    }
    static IOException invalid(){return new IOException("同步数据不完整或版本不兼容，已保留本机记录。");}

    enum Kind { BOOK,TERM,PLAN,PACK,ENROLL,REVIEW,QUIZ,ANSWER,DAILY,GAME,CHECKIN,GOAL,QUEUE,THEME,REMOVE }
    record Key(Kind kind,String book,String id) {
        Key {
            if(!("01234".contains(book) && book.length()==1) && !valid(book)
                    || !PART.matcher(id).matches())throw new IllegalArgumentException("无效的记录编号");
        }
        boolean custom(){return book.length()>1;}
        String text(){return kind.name()+"/"+book+"/"+id;}
        static Key parse(String s){
            String[] parts=s.split("/",-1);
            if(parts.length!=3)throw new IllegalArgumentException("无效的记录编号");
            return new Key(Kind.valueOf(parts[0]),parts[1],parts[2]);
        }
    }
    // An empty value list is a tombstone. Keeping it prevents an offline device from resurrecting a deletion.
    record Row(Key key,List<String> values) {
        Row {values=Collections.unmodifiableList(new ArrayList<>(values));}
        boolean deleted(){return values.isEmpty();}
        String get(int i){return values.get(i);}
        int number(int i){return Integer.parseInt(get(i));}
        long time(int i){return Long.parseLong(get(i));}
        Long nullable(int i){return get(i).isEmpty()?null:time(i);}
        void size(int size)throws IOException{if(values.size()!=size)throw invalid();}
        String fingerprint(){
            StringBuilder s=new StringBuilder(key.text());
            for(String v:values)s.append('/').append(v.length()).append(':').append(v);
            return stable(s.toString());
        }
    }
    record Edit(String revision,String parents,long clock,String device,Row row) {}
    record Batch(String group,String id,String catalog,boolean custom,long created,List<Edit> changes) {}
    static byte[] encode(Row row)throws IOException{
        ByteArrayOutputStream raw=new ByteArrayOutputStream();
        try(DataOutputStream out=new DataOutputStream(raw)){
            out.writeInt(row.values.size());
            for(String value:row.values)out.writeUTF(value);
        }
        return raw.toByteArray();
    }
    static Row decode(Key key,byte[] data)throws IOException{
        try(DataInputStream in=new DataInputStream(new ByteArrayInputStream(data))){
            int n=in.readInt();
            if(n<0 || n>128)throw invalid();
            ArrayList<String> values=new ArrayList<>(n);
            for(int i=0;i<n;i++){
                String value=in.readUTF();
                if(value.length()>500 || value.indexOf('\0')>=0)throw invalid();
                values.add(value);
            }
            if(in.read()!=-1)throw invalid();
            return new Row(key,values);
        }
    }
    static void write(Batch batch,File file)throws IOException{
        try(DataOutputStream out=new DataOutputStream(new BufferedOutputStream(
                new GZIPOutputStream(new BufferedOutputStream(new FileOutputStream(file)))))){
            out.writeInt(MAGIC);out.writeUTF(batch.group);out.writeUTF(batch.id);
            out.writeUTF(batch.catalog);out.writeBoolean(batch.custom);out.writeLong(batch.created);
            out.writeInt(batch.changes.size());
            for(Edit edit:batch.changes){
                out.writeUTF(edit.revision);out.writeUTF(edit.parents);out.writeLong(edit.clock);
                out.writeUTF(edit.device);out.writeUTF(edit.row.key.text());
                byte[] data=encode(edit.row);
                out.writeInt(data.length);out.write(data);
            }
        }
    }
    static Batch read(File file)throws IOException{
        if(file.length()>Backup.MAX_BYTES)throw invalid();
        try(DataInputStream in=new DataInputStream(new BufferedInputStream(
                new GZIPInputStream(new BufferedInputStream(new FileInputStream(file)))))){
            if(in.readInt()!=MAGIC)throw invalid();
            String group=in.readUTF(),id=in.readUTF(),catalog=in.readUTF();
            boolean custom=in.readBoolean();long created=in.readLong();
            int count=in.readInt();
            if(!valid(group)||!valid(id)||catalog.length()>100||created<0||count<1||count>LIMIT)throw invalid();
            List<Edit> changes=new ArrayList<>();
            long budget=Backup.MAX_BYTES;
            for(int i=0;i<count;i++){
                String rev=in.readUTF(),parents=in.readUTF();long clock=in.readLong();
                String device=in.readUTF(),name=in.readUTF();
                Key key=Key.parse(name);
                if(custom!=key.custom() || clock<1 || clock>=Long.MAX_VALUE/2 || !valid(rev) ||
                        !valid(device) || parents.length()>2368)throw invalid();
                if(!parents.isEmpty())for(String parent:parents.split(",",-1))
                    if(!valid(parent) || parent.equals(rev))throw invalid();
                int size=in.readInt();
                if(size<4 || size>32768 || (budget-=size+name.length()+parents.length()+100)<0)throw invalid();
                byte[] bytes=new byte[size];in.readFully(bytes);
                changes.add(new Edit(rev,parents,clock,device,decode(key,bytes)));
            }
            if(in.read()!=-1)throw invalid();
            return new Batch(group,id,catalog,custom,created,Collections.unmodifiableList(changes));
        }catch(IllegalArgumentException|IndexOutOfBoundsException malformed){throw invalid();}
    }
    /** Causal parents handle offline edits. A deterministic tie-breaker makes import order irrelevant. */
    static final class Versions {
        private final Map<String,Edit> edits=new HashMap<>();
        private final Set<String> superseded=new HashSet<>();
        void add(Edit e)throws IOException{
            Edit previous=edits.putIfAbsent(e.revision,e);
            if(previous!=null && !e.equals(previous))throw invalid();
            if(!e.parents.isEmpty())Collections.addAll(superseded,e.parents.split(","));
        }
        List<Edit> heads()throws IOException{
            for(Edit e:edits.values())if(!e.parents.isEmpty())for(String p:e.parents.split(",")){
                Edit parent=edits.get(p);
                if(parent==null)throw new IOException("文件夹还缺少较早的同步记录，请等文件到齐后重试。");
                if(e.clock<=parent.clock)throw invalid();
            }
            ArrayList<Edit> heads=new ArrayList<>();
            for(Edit e:edits.values())if(!superseded.contains(e.revision))heads.add(e);
            if(heads.isEmpty()||heads.size()>64)throw invalid();
            heads.sort(ORDER);
            return heads;
        }
        String parents()throws IOException{
            StringJoiner ids=new StringJoiner(",");
            for(Edit e:heads())ids.add(e.revision);
            return ids.toString();
        }
        Row lastLive()throws IOException{
            return edits.values().stream().filter(e->!e.row.deleted()).max(ORDER).orElseThrow(SyncLog::invalid).row;
        }
    }
    // Concurrent reveals advance a pack. A completed challenge survives another device's partial round.
    // A fresh installation's unmodified ten-word default never overwrites an explicit plan.
    private static long rank(Row r){
        if(r.deleted())return 0;
        return switch(r.key.kind){
            case PACK -> r.number(3)*10L+r.number(2);
            case GAME -> r.number(4)*100_000_000L+r.number(3)*10L+r.number(5);
            case REMOVE -> r.time(0);
            case DAILY -> r.number(2);
            case PLAN -> r.number(0)==Learning.DEFAULT && r.get(2).isEmpty()?0:1;
            case BOOK,TERM -> 1;
            default -> 0;
        };
    }
    static final Comparator<Edit> ORDER=Comparator.comparingLong((Edit e)->rank(e.row))
            .thenComparingLong(Edit::clock).thenComparing(Edit::device).thenComparing(Edit::revision);
}
