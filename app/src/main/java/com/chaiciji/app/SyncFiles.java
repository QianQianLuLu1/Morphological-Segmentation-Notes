package com.chaiciji.app;

import java.io.IOException;
import java.util.*;
import static com.chaiciji.app.SyncLog.*;

/** One group, many immutable batches. The same pending batch can be written again
 * with a fresh attempt ID without relying on replacement, rename or modified times. */
final class SyncFiles {
    private SyncFiles(){}
    static final String PREFIX="ccjs1.",KEY="key",BUILTIN="books",CUSTOM="custom";
    record Name(String group,String scope,String batch,String attempt) {
        Name {
            if(!valid(group) || !valid(batch) || !valid(attempt) ||
                    (!KEY.equals(scope) && !BUILTIN.equals(scope) && !CUSTOM.equals(scope)) ||
                    (KEY.equals(scope)!=group.equals(batch)))throw new IllegalArgumentException();
        }
        String base(){return PREFIX+group+"."+scope+"."+batch+"."+attempt;}
        String data(){return base()+".data";}
        String commit(){return base()+".ok";}
        String purpose(){return "sync/"+base();}
        boolean anchor(){return KEY.equals(scope);}
        boolean custom(){return CUSTOM.equals(scope);}
        boolean matches(Batch b){
            return !anchor() && group.equals(b.group()) && batch.equals(b.id()) && custom()==b.custom();
        }
        static Name anchor(String group){return new Name(group,KEY,group,uuid());}
        static Name batch(Batch batch){return new Name(batch.group(),batch.custom()?CUSTOM:BUILTIN,batch.id(),uuid());}
        static Name parse(String name){
            if(name==null || !name.startsWith(PREFIX) || name.length()>140)return null;
            String[] f=name.split("\\.",-1);
            if(f.length!=6 || !("data".equals(f[5]) || "ok".equals(f[5])))return null;
            try{return new Name(f[1],f[2],f[3],f[4]);}
            catch(IllegalArgumentException ignored){return null;}
        }
    }
    /** Group committed attempts by batch ID. A remote service may show the marker
     * before its data file. A missing payload must not be mistaken for an empty folder. */
    static final class Index<T> {
        private final Map<String,T> files=new HashMap<>();
        private final Set<String> groups=new TreeSet<>();
        private final List<Name> committed=new ArrayList<>();
        void add(String display,T document)throws IOException{
            Name n=Name.parse(display);
            if(n==null)return;
            if(files.putIfAbsent(display,document)!=null)throw new IOException("发现同名同步文件，请检查文件夹后重试。");
            if(display.equals(n.commit())){
                groups.add(n.group());
                committed.add(n);
            }
        }
        boolean empty(){return groups.isEmpty();}
        Name anchor()throws IOException{
            if(empty())throw new IOException("没有找到同步组。请确保文件已到齐，或在空文件夹新建同步组。");
            if(groups.size()!=1)throw new IOException("文件夹中包含多个同步组，请为每个同步组使用独立文件夹。");
            Name found=null;
            for(Name n:committed)if(n.anchor()){
                if(found!=null)throw new IOException("发现多个组密钥文件，已停止同步。");
                found=n;
            }
            if(found==null || !files.containsKey(found.data()))throw incomplete();
            return found;
        }
        T payload(Name n)throws IOException{
            T result=files.get(n.data());
            if(result==null || !files.containsKey(n.commit()))throw incomplete();
            return result;
        }
        Map<String,List<Name>> pending(String group,boolean custom,Set<String> seen)throws IOException{
            if(!anchor().group().equals(group))throw new IOException("同步组已更换，请重新选择文件夹并核对内容。");
            Map<String,List<Name>> result=new TreeMap<>();
            for(Name n:committed){
                if(n.anchor() || (n.custom() && !custom) || seen.contains(n.batch()))continue;
                List<Name> attempts=result.computeIfAbsent(n.batch(),key->new ArrayList<>());
                if(!attempts.isEmpty() && attempts.get(0).custom()!=n.custom())throw invalid();
                attempts.add(n);
            }
            return result;
        }
    }
    interface Reader { Batch read(Name name)throws IOException; }
    static Batch received(List<Name> attempts,Set<String> unconfirmed,Reader reader)throws IOException{
        if(attempts.isEmpty())throw incomplete();
        for(Name name:attempts){
            try{return reader.read(name);}
            catch(IOException ignored){/* A different immutable retry may already be complete. */}
        }
        // A marker can arrive without its payload. Only the author still holding
        // the exact pending batch can recover by publishing another attempt.
        if(unconfirmed.contains(attempts.get(0).batch()))return null;
        throw incomplete();
    }
    static IOException incomplete(){
        return new IOException("部分同步文件缺失或未通过校验。请等文件到齐后重试，原有记录已保留。");
    }
}
