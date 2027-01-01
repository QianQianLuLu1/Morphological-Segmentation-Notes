package com.chaiciji.app;

import android.net.Uri;
import android.os.Bundle;
import android.text.InputType;
import android.view.*;
import android.widget.*;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import java.io.*;
import java.util.*;

import static com.chaiciji.app.Rules.*;
import static com.chaiciji.app.Ui.*;

/** The system document picker grants read access to the selected file only. */
final class NotebookPages {
    private final BookPages pages;
    private final MainActivity a;
    private final Ui u;
    private final Screens s;
    private final ActivityResultLauncher<String[]> picker;
    private EditText name,word,meaning;
    private boolean rename,fromLookup,updateExisting;
    private int pendingCard,editing;
    NotebookPages(BookPages pages){
        this.pages=pages;s=pages.s;a=s.a;u=s.u;
        picker=a.registerForActivityResult(new ActivityResultContracts.OpenDocument(),this::picked);
    }
    void save(Bundle b){
        if("bookName".equals(s.route)){
            b.putString("volumeName",name.getText().toString());b.putBoolean("renaming",rename);
            b.putInt("pendingCard",pendingCard);b.putBoolean("fromLookup",fromLookup);
        }else if("bookManual".equals(s.route)){
            b.putInt("editingTerm",editing);b.putString("termWord",word.getText().toString());
            b.putString("termMeaning",meaning.getText().toString());
        }else if("bookImport".equals(s.route)){
            b.putBoolean("updateExisting",updateExisting);
        }
    }
    boolean restore(Bundle b,String route){
        switch(route){
            case "bookName":
                fromLookup=b.getBoolean("fromLookup");
                if(fromLookup)s.lookup.restoreContext(b);
                name(b.getBoolean("renaming"),b.getInt("pendingCard"),b.getString("volumeName"));break;
            case "bookManual":manual(b.getInt("editingTerm"),b);break;
            case "bookImport":updateExisting=b.getBoolean("updateExisting",false);instructions();break;
            case "bookPreview":
                if(a.app.pendingTerms!=null && a.app.importBook==pages.book().id)preview();
                else{instructions();a.toast("请重新选择文件并预览");}
                break;
            default:return false;
        }
        return true;
    }
    private void returnFromName(){
        if(pendingCard!=0 && fromLookup)s.lookup.returnToWord(pendingCard);
        else if(pendingCard!=0 && pages.book()!=null)pages.detail(pendingCard,false);
        else if(rename)pages.dashboard();else pages.shelf();
    }
    void name(boolean change,int card,String draft){
        rename=change;pendingCard=card;
        if(card==0)fromLookup=false;
        LinearLayout body=u.col(),form=s.panel(WHITE);
        u.add(form,u.txt("词书名称",17,INK,true),MATCH,WRAP);u.gap(form,9);
        name=u.field("例如：阅读生词",InputType.TYPE_CLASS_TEXT,32);
        name.setContentDescription("词书名称");
        name.setText(draft!=null?draft:change && pages.book()!=null?pages.book().name:"");
        name.setSelection(name.length());
        u.add(form,name,MATCH,WRAP);u.gap(form,10);
        Card target=card==0?null:a.state.word(card);
        if(card!=0 && target==null){pages.shelf();return;}
        u.add(form,u.txt(target==null?"最多 32 个字符，不能重名。":"创建后将加入 "+target.word,14,SUB,false),MATCH,WRAP);
        u.add(body,form,MATCH,WRAP);u.gap(body,18);
        u.add(body,u.button(change?"保存名称":"创建词书",MINT,INK,()->{
            String value;
            try{value=Notebooks.name(name.getText().toString());}
            catch(IllegalArgumentException e){name.setError(e.getMessage());return;}
            for(Books.Volume v:a.state.books.all.values())if((!change || v!=pages.book()) && v.name.equalsIgnoreCase(value)){
                name.setError("已经有同名词书了");return;
            }
            u.dismissKeyboard(name);
            int[] id={change?pages.book().id:0};
            a.update(db->{
                if(change){Notebooks.rename(db,id[0],value);return;}
                android.database.sqlite.SQLiteDatabase tx=db.getWritableDatabase();
                tx.beginTransaction();
                try{
                    id[0]=Notebooks.create(db,value);
                    if(target!=null)Notebooks.add(db,id[0],Collections.singletonList(Notebooks.entry(db,target)));
                    tx.setTransactionSuccessful();
                }finally{tx.endTransaction();}
            },token->{
                if(target==null)pages.open(id[0]);
                else{returnFromName();a.toast("已加入「"+value+"」");}
            });
        }),MATCH,51);
        if(change){
            u.gap(body,13);
            u.add(body,u.button("删除词书",BLUSH,INK,this::delete),MATCH,49);
        }
        s.subpage("bookName",change?"管理词书":"新建词书",body,null,()->{u.dismissKeyboard(name);returnFromName();});
    }
    void manage(){name(true,0,null);}
    private void delete(){
        Books.Volume v=pages.book();
        new Popups(u,"删除「"+v.name+"」？",HapticPolicy.Cue.WARNING).message(
                "将永久删除本书的 "+v.words.size()+" 个词条及其学习和测试记录。已打卡日期和其他词书不受影响。",
                "删除词书",()->a.update(db->Notebooks.delete(db,v.id),token->{pages.shelf();a.toast("词书已删除");}),
                "取消",null,true);
    }
    void offer(Card card){
        fromLookup="lookupDetail".equals(s.route);
        List<Books.Volume> list=new ArrayList<>();
        for(Books.Volume v:a.state.books.all.values())if(v.custom())list.add(v);
        if(list.isEmpty()){name(false,card.id,null);return;}
        String[] names=new String[list.size()+1];
        for(int i=0;i<list.size();i++)names[i]=list.get(i).name;
        names[list.size()]="＋ 新建词书";
        a.pick("加入单词本",names,-1,i->{
            if(i==list.size()){name(false,card.id,null);return;}
            Books.Volume v=list.get(i);
            int[] n={0};
            a.update(db->n[0]=Notebooks.add(db,v.id,Collections.singletonList(Notebooks.entry(db,card))),
                    token->a.toast(n[0]>0?"已加入「"+v.name+"」":"「"+v.name+"」已有这个词"));
        });
    }
    private EditText input(LinearLayout form,String label,String hint,String value,int max){
        u.add(form,u.txt(label,16,INK,true),MATCH,WRAP);u.gap(form,8);
        EditText text=u.field(hint,InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS,max);
        text.setContentDescription(label);text.setTextSize(16);
        text.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
        text.setText(value);text.setSelection(text.length());u.add(form,text,MATCH,WRAP);return text;
    }
    void manual(int edit,Bundle draft){
        editing=edit;
        Books.Volume v=pages.book();
        Card current=edit==0?null:pages.card(edit);
        if(!v.custom() || edit!=0 && current==null){pages.dashboard();return;}
        boolean modifying=current!=null;
        LinearLayout body=u.col(),form=s.panel(WHITE);
        word=input(form,"单词或短语","例如：abandon",draft!=null?draft.getString("termWord"):modifying?current.word:"",80);
        word.setEnabled(!modifying);u.gap(form,14);
        meaning=input(form,"自填释义","收录词可留空",draft!=null?draft.getString("termMeaning"):
                modifying?v.overrides.get(edit):"",500);
        meaning.setSingleLine(false);meaning.setMaxLines(6);meaning.setMinLines(2);
        meaning.setHorizontallyScrolling(false);
        u.gap(form,12);
        u.add(form,u.txt("词库内的单词可以沿用原释义和发音。词库外的词请填写释义，可看义拼写，暂不提供发音。",14,SUB,false),MATCH,WRAP);
        u.add(body,form,MATCH,WRAP);u.gap(body,15);
        u.add(body,u.button(modifying?"保存释义":"保存单词",MINT,INK,()->{
            String text=meaning.getText().toString().replace('\n',' ').trim();
            u.dismissKeyboard(meaning);
            try{
                if(modifying){
                    BookImport.validateMeaning(text,current.primaryReading()==null?0:1);
                    a.update(db->Notebooks.edit(db,v.id,edit,text),token->pages.detail(edit,false));
                }else{
                    BookImport.Entry entry=BookImport.Entry.parse(word.getText().toString(),text,a.state.dictionary::exact);
                    int[] added={0};
                    a.update(db->added[0]=Notebooks.add(db,v.id,Collections.singletonList(entry)),token->{
                        if(added[0]==0){word.setError("本书已有这个词");return;}
                        pages.dashboard();a.toast("已加入 "+entry.word);
                    });
                }
            }catch(IllegalArgumentException error){a.toast(error.getMessage());}
        }),MATCH,50);
        s.subpage("bookManual",modifying?"编辑释义":"添加单词",body,null,()->{
            u.dismissKeyboard(word);
            if(modifying)pages.detail(edit,false);else pages.dashboard();
        });
    }
    void remove(int word){
        int id=pages.book().id;
        new Popups(u,"移出「"+pages.card(word).word+"」？",HapticPolicy.Cue.WARNING).message(
                "本词在这本词书中的评分和测试记录会一并删除。其他词书和打卡记录不变。",
                "确认移出",()->a.update(db->Notebooks.remove(db,id,word),token->pages.list(0)),"取消",null,true);
    }
    void instructions(){
        a.app.pendingTerms=null;
        LinearLayout body=u.col(),form=s.panel(WHITE);
        u.add(form,u.txt("导入到「"+pages.book().name+"」",17,INK,true),MATCH,WRAP);u.gap(form,13);
        u.add(form,u.txt("使用 UTF-8 编码的 TXT 或 CSV，每行一个英文单词或短语。用制表符或英文逗号分隔释义，释义含英文逗号时请用双引号包围。",15,INK,false),MATCH,WRAP);
        u.gap(form,13);
        TextView sample=u.selectable("word,meaning\nabandon,\nsmall talk,闲聊\nstagehand,舞台工作人员",15);
        sample.setBackground(u.shape(WASH,12));u.pad(sample,12,10);u.add(form,sample,MATCH,WRAP);
        u.gap(form,13);
        u.add(form,u.txt("已收录的词可以省略释义。每次最多 2 MB、10,000 行，先预览再导入。相同拼写仅保留首条有效记录，不覆盖本书已有词。",14,SUB,false),MATCH,WRAP);
        u.gap(form,10);
        Switch updates=s.preferenceSwitch(form,"更新已有释义",updateExisting);
        java.util.function.Consumer<Boolean> describe=on->updates.setStateDescription((on?"已开启，":"已关闭，")+"更新已有释义");
        describe.accept(updates.isChecked());
        updates.setOnCheckedChangeListener((button,checked)->{updateExisting=checked;describe.accept(checked);});
        u.add(form,u.txt("开启后，文件中与本书已有词条相同的行会进入更新预览。新词仍按原规则导入。",13,SUB,false),MATCH,WRAP);
        u.add(body,form,MATCH,WRAP);u.gap(body,14);
        u.add(body,u.button("选择 TXT 或 CSV",MINT,INK,()->{
            if(a.busy)return;
            try{picker.launch(new String[]{"*/*"});}
            catch(android.content.ActivityNotFoundException e){s.notice("无法选择文件","请启用系统文件管理器后重试。");}
        }),MATCH,50);
        s.subpage("bookImport","导入单词",body,null,pages::dashboard);
    }
    private void picked(Uri uri){
        if(uri==null || a.isDestroyed() || a.isFinishing())return;
        if(a.busy || a.state==null){a.root.postDelayed(()->picked(uri),120);return;}
        if(!"bookImport".equals(s.route) || pages.book()==null || !pages.book().custom())return;
        if(!"content".equals(uri.getScheme())){s.notice("无法读取","请从系统文件选择器中选择文件。");return;}
        inspect(()->a.getContentResolver().openInputStream(uri));
    }
    interface Document {InputStream read() throws IOException;}
    void inspect(Document source){
        if(a.busy)return;
        Books.Volume v=pages.book();Store app=a.app;
        app.pendingTerms=null;app.importBook=v.id;
        a.busy=true;
        s.waiting("bookPreview","正在核对单词…");
        app.update(db->{
            Map<String,Card> existing=new LinkedHashMap<>();
            for(Card c:v.words)existing.put(Lookup.normalize(c.word),c);
            try(InputStream in=source.read()){
                app.pendingTerms=updateExisting
                        ?BookImport.read(in,db.catalog.dictionary::exact,existing,true)
                        :BookImport.read(in,db.catalog.dictionary::exact,existing.keySet());
            }
        },state->{
            if(a.isDestroyed() || a.isFinishing())return;
            a.busy=false;a.state=state;preview();
        },error->{
            if(a.isDestroyed() || a.isFinishing())return;
            a.busy=false;instructions();
            String reason=error.getMessage();
            s.notice("文件未导入",reason!=null && reason.matches("^[一-龥].*")?reason:"请检查文件是否可读，使用 UTF-8 编码的 TXT 或 CSV。");
        });
    }
    private void preview(){
        BookImport data=a.app.pendingTerms;
        if(data==null){instructions();return;}
        int id=pages.book().id;
        LinearLayout root=u.col(),head=u.col(),foot=u.col();
        u.add(root,a.bar("导入预览",true,null),MATCH,54);
        u.pad(head,18,7);u.add(head,u.fitStart("导入到「"+pages.book().name+"」",11,16,INK,true),MATCH,29);
        u.add(head,u.fitStart("新增 "+data.entries.size()+"  ·  更新 "+data.updates.size()+
                "  ·  未变化 "+data.unchanged+"  ·  重复 "+data.duplicates+"  ·  错误 "+data.errors.size(),10,15,TEAL,true),MATCH,32);
        u.add(root,head,MATCH,WRAP);
        int rows=data.entries.size()+data.updates.size()+data.errors.size();
        if(rows==0)u.add(root,u.mid("没有可新增或更新的词条",16,SUB,false),MATCH,0,1);
        else u.add(root,s.list("termPreview",rows,i->{
            LinearLayout item=s.panel(WHITE);u.pad(item,13,10);
            if(i<data.errors.size())u.add(item,u.txt(data.errors.get(i),14,DARK[3],true),MATCH,WRAP);
            else if(i<data.errors.size()+data.entries.size()){
                BookImport.Entry e=data.entries.get(i-data.errors.size());
                u.add(item,u.txt(e.word,17,INK,true),MATCH,WRAP);u.gap(item,3);
                String definition=e.meaning.isEmpty()?a.state.dictionary.card(e.ref).meaning:e.meaning;
                u.add(item,u.txt(definition,14,SUB,false),MATCH,WRAP);
            }else{
                BookImport.Update update=data.updates.get(i-data.errors.size()-data.entries.size());
                Card current=pages.card(update.card);
                u.add(item,u.txt(current==null?"词条已变化":current.word,17,INK,true),MATCH,WRAP);u.gap(item,3);
                u.add(item,u.txt("更新释义："+(update.meaning.isEmpty()?"沿用词库释义":update.meaning),14,TEAL,false),MATCH,WRAP);
            }
            return item;
        }),MATCH,0,1);
        u.pad(foot,18,8);
        if(!data.entries.isEmpty() || !data.updates.isEmpty())u.add(foot,u.button(
                data.entries.isEmpty()?"更新已有释义":data.updates.isEmpty()?"仅导入新增词条":"导入并更新",MINT,INK,()->{
            int[] count={0,0};
            a.update(db->{int[] result=Notebooks.applyImport(db,id,data.entries,data.updates);
                    count[0]=result[0];count[1]=result[1];},token->{
                a.app.pendingTerms=null;updateExisting=false;pages.dashboard();
                String message=count[0]>0&&count[1]>0?"已导入 "+count[0]+" 个单词，更新 "+count[1]+" 条释义":
                        count[0]>0?"已导入 "+count[0]+" 个单词":"已更新 "+count[1]+" 条释义";
                a.toast(message);
            });
        }),MATCH,48);
        u.add(foot,u.button("重新选文件",WASH,INK,this::instructions),MATCH,46);
        u.add(root,foot,MATCH,WRAP);
        a.page(root,this::instructions,false);s.route="bookPreview";
    }
}
