package com.chaiciji.app;

import java.io.IOException;
import java.util.*;
import static com.chaiciji.app.SyncLog.*;
import static com.chaiciji.app.SyncLog.Kind.*;

/** A deterministic projection of the same event set, independent of provider listing order. */
final class SyncMerge {
    final Map<Key,Versions> history=new LinkedHashMap<>();
    final Map<Key,Row> rows=new TreeMap<>(Comparator.comparing(Key::text));
    private final List<Row> copies=new ArrayList<>();
    final List<String> details=new ArrayList<>();
    int conflicts;
    void add(Edit e)throws IOException{
        history.computeIfAbsent(e.row().key(),k->new Versions()).add(e);
    }
    String parents(Key k)throws IOException{
        Versions v=history.get(k);
        return v==null?"":v.parents();
    }
    // Publish a conflict decision once, including its generated copies. Otherwise a later
    // unrelated batch would present the same conflict again or resurrect a deleted copy.
    List<Row> decisions(Map<Key,Row> materialized)throws IOException{
        List<Row> out=new ArrayList<>();
        for(Map.Entry<Key,Versions> e:history.entrySet()){
            Key k=e.getKey();
            List<Edit> heads=e.getValue().heads();
            Row last=heads.get(heads.size()-1).row();
            Row actual=materialized.get(k);
            boolean divergent=heads.size()>1 && heads.stream().anyMatch(h->!last.equals(h.row()));
            boolean remapped=switch(k.kind()){
                case BOOK,TERM,QUEUE,REVIEW,ANSWER -> actual==null?!last.deleted():
                    last.deleted() || (k.kind()==BOOK && !last.equals(actual));
                default -> false;
            };
            if(divergent || remapped)out.add(actual==null?new Row(k,Collections.emptyList()):actual);
        }
        for(Row row:materialized.values())if(row.key().custom() && !history.containsKey(row.key()))out.add(row);
        out.sort(Comparator.comparing(r->r.key().text()));
        return out;
    }
    private void conflict(String message){
        conflicts++;
        if(details.size()<5)details.add(message);
    }
    private static String shortened(String original,String suffix){
        int end=Math.min(original.length(),32-suffix.length());
        if(end>0 && Character.isHighSurrogate(original.charAt(end-1)))end--;
        return original.substring(0,end)+suffix;
    }
    private static Row notebook(String book,String name){
        return new Row(new Key(BOOK,book,"name"),Collections.singletonList(name));
    }
    private String name(String book)throws IOException{
        Key k=new Key(BOOK,book,"name");
        Row row=rows.get(k);
        if(row==null){
            Versions versions=history.get(k);
            if(versions==null)throw invalid();
            row=versions.lastLive();
        }
        return row.get(0);
    }
    private void copyTerm(Row term,String version)throws IOException{
        String b=stable("conflict-book/"+version);
        copies.add(notebook(b,shortened(name(term.key().book()),"（冲突副本）")));
        copies.add(new Row(new Key(TERM,b,stable("conflict-term/"+version)),term.values()));
    }
    private void competing(Row choice,Edit other)throws IOException{
        Row r=other.row();
        if(choice.equals(r))return;
        String b=choice.key().book();
        switch(choice.key().kind()){
            case BOOK -> {
                if(r.deleted())conflict("删除与改名同时发生，保留了「"+choice.get(0)+"」。");
                else{
                    conflict("词书改名冲突，保留「"+choice.get(0)+"」及「"+r.get(0)+"」副本。");
                    String copy=stable("renamed-book/"+other.revision());
                    copies.add(notebook(copy,shortened(r.get(0),"（冲突副本）")));
                    for(Row t:rows.values())if(t.key().kind()==TERM && t.key().book().equals(b))
                        copies.add(new Row(new Key(TERM,copy,stable(copy+t.key().id())),t.values()));
                }
            }
            case TERM -> {
                if(r.deleted())conflict("删除与修改同时发生，保留了 "+choice.get(0)+" 的修改。");
                else{
                    conflict(choice.get(0)+" 的释义同时被修改，另一份已存为冲突副本。");
                    copyTerm(r,other.revision());
                }
            }
            case PLAN -> {
                if(!r.deleted() && !choice.deleted() && (r.number(0)!=Learning.DEFAULT || !r.get(2).isEmpty()))
                    conflict((choice.key().custom()?name(b):WordIndex.NAMES[Integer.parseInt(b)])+
                            " 的计划冲突，合并后每日 "+choice.get(0)+" 词。");
            }
            case GAME -> conflict("同一挑战有两份进度，已保留通过或完成更多的一份。");
            default -> {}
        }
    }
    void resolve()throws IOException{
        rows.clear();copies.clear();details.clear();conflicts=0;
        List<List<Edit>> parallel=new ArrayList<>();
        for(Map.Entry<Key,Versions> entry:history.entrySet()){
            List<Edit> heads=entry.getValue().heads();
            Row chosen=heads.get(heads.size()-1).row();
            if(!chosen.deleted())rows.put(entry.getKey(),chosen);
            if(heads.size()>1)parallel.add(heads);
        }
        for(List<Edit> heads:parallel){
            Row chosen=heads.get(heads.size()-1).row();
            for(int i=0;i<heads.size()-1;i++)competing(chosen,heads.get(i));
        }
        // A deletion can race with an offline addition or a new grade on another device.
        // Preserve the referenced entry until the learner explicitly removes it again.
        for(Row row:new ArrayList<>(rows.values())){
            Key key=row.key();
            if(!key.custom() || key.kind()==CHECKIN)continue;
            String b=key.book();
            Key book=new Key(BOOK,b,"name");
            if(!rows.containsKey(book)){
                String recovered=shortened(name(b),"（冲突副本）");
                rows.put(book,notebook(b,recovered));
                conflict("词书删除时另一台设备仍有更新，已保留「"+recovered+"」。");
            }
            String id=switch(key.kind()){
                case REVIEW,ANSWER -> row.get(0);
                case QUEUE -> key.id();
                default -> null;
            };
            if(id!=null){
                Key term=new Key(TERM,b,id);
                if(!rows.containsKey(term)){
                    Versions versions=history.get(term);
                    if(versions==null)throw invalid();
                    Row recovered=versions.lastLive();
                    rows.put(term,recovered);
                    conflict(recovered.get(0)+" 仍有新的学习记录，已保留词条。");
                }
            }
        }
        // Concurrent additions to the same notebook may independently use the same spelling.
        Map<String,Row> spellings=new HashMap<>();
        Map<String,Key> moved=new HashMap<>();
        for(Row row:new ArrayList<>(rows.values()))if(row.key().kind()==TERM){
            String b=row.key().book();
            String norm=new BookImport.Entry(row.get(0),row.get(1),row.number(2)).norm;
            if(spellings.putIfAbsent(b+"/"+norm,row)!=null){
                copyTerm(row,row.key().id());
                Key copy=copies.get(copies.size()-1).key();
                moved.put(b+"/"+row.key().id(),copy);
                rows.remove(row.key());
                conflict(row.get(0)+" 在两台设备上分别添加，另一份已存为冲突副本。");
            }
        }
        if(!moved.isEmpty())for(Row r:new ArrayList<>(rows.values())){
            Key k=r.key();
            if(k.kind()!=REVIEW && k.kind()!=ANSWER && k.kind()!=QUEUE)continue;
            Key copy=moved.get(k.book()+"/"+(k.kind()==QUEUE?k.id():r.get(0)));
            if(copy==null)continue;
            List<String> v=new ArrayList<>(r.values());
            if(k.kind()!=QUEUE)v.set(0,copy.id());
            Key next=new Key(k.kind(),copy.book(),k.kind()==QUEUE?copy.id():k.id());
            rows.remove(k);rows.put(next,new Row(next,v));
        }
        // Honor later edits/removals of a conflict copy. Do not generate another copy on replay.
        for(Row r:copies)if(!history.containsKey(r.key()) &&
                !(r.key().kind()==TERM && history.containsKey(new Key(BOOK,r.key().book(),"name")) &&
                        !rows.containsKey(new Key(BOOK,r.key().book(),"name"))))rows.putIfAbsent(r.key(),r);
        Set<String> names=new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        Collections.addAll(names,WordIndex.NAMES);
        for(Map.Entry<Key,Row> entry:rows.entrySet())if(entry.getKey().kind()==BOOK){
            String current=Notebooks.name(entry.getValue().get(0));
            if(!names.add(current)){
                String renamed;
                int i=1;
                do{renamed=shortened(current,"（副本"+(i++)+"）");}while(!names.add(renamed));
                entry.setValue(notebook(entry.getKey().book(),renamed));
                conflict("同名词书分别保留，另一份名为「"+renamed+"」。");
            }
        }
    }
}
