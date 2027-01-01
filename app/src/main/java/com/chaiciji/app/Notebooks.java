package com.chaiciji.app;

import android.content.ContentValues;
import android.database.Cursor;
import android.database.sqlite.*;
import java.util.*;
import static android.database.DatabaseUtils.longForQuery;

/** Only user-created volumes are editable. All writes go through Store's worker. */
final class Notebooks {
    private Notebooks(){}
    static String name(String value){
        String name=value.trim();
        if(name.isEmpty() || name.length()>32 || name.matches(".*[\\p{Cc}\\p{Cf}\\p{Cs}].*")
                || name.contains("\n") || name.contains("\r"))
            throw new IllegalArgumentException("词书名称需为 1 至 32 个字符");
        if(WordIndex.NAMES[0].equals(name))throw new IllegalArgumentException("请换一个词书名称");
        return name;
    }
    private static SQLiteDatabase editable(Store.Local store,int id){
        SQLiteDatabase db=store.getWritableDatabase();
        if(id<Books.FIRST_CUSTOM || longForQuery(db,"SELECT COUNT(*) FROM books WHERE id=?",new String[]{""+id})!=1)
            throw new IllegalArgumentException("请选择自定义词书");
        return db;
    }
    static int create(Store.Local store,String value){
        ContentValues v=new ContentValues();v.put("name",name(value));
        try{return (int)store.getWritableDatabase().insertOrThrow("books",null,v);}
        catch(SQLiteConstraintException e){throw new IllegalArgumentException("已经有同名词书了");}
    }
    static void rename(Store.Local store,int book,String value){
        SQLiteDatabase db=editable(store,book);
        try{db.execSQL("UPDATE books SET name=? WHERE id=?",new Object[]{name(value),book});}
        catch(SQLiteConstraintException e){throw new IllegalArgumentException("已经有同名词书了");}
    }
    static void delete(Store.Local store,int book){
        SQLiteDatabase db=editable(store,book);
        db.beginTransaction();
        try{
            db.delete("books","id=?",new String[]{""+book});
            StudyTime.cleanup(db);
            db.setTransactionSuccessful();
        }finally{db.endTransaction();}
    }
    static BookImport.Entry entry(Store.Local store,Rules.Card card){
        if(card.id>0)return BookImport.Entry.reference(card);
        // The chosen homograph matters. Copy the original reference and override,
        // not just the rendered text or a fresh lookup by spelling.
        try(Cursor c=store.getReadableDatabase().rawQuery(
                "SELECT word,meaning,ref FROM book_terms WHERE id=?",new String[]{""+(-card.id)})){
            if(!c.moveToFirst())throw new IllegalArgumentException("词条已移出词书");
            return new BookImport.Entry(c.getString(0),c.getString(1),c.getInt(2));
        }
    }
    static int add(Store.Local store,int book,List<BookImport.Entry> entries){
        return applyImport(store,book,entries,Collections.emptyList())[0];
    }
    /** Apply additions and definition updates as one user-confirmed import. */
    static int[] applyImport(Store.Local store,int book,List<BookImport.Entry> entries,
                             List<BookImport.Update> updates){
        SQLiteDatabase db=editable(store,book);
        int added=0,updated=0;
        db.beginTransaction();
        try{
            added=insertEntries(store,db,book,entries);
            for(BookImport.Update update:updates){
                if(update.card>=0)throw new IllegalArgumentException("词条已变化，请重新预览");
                String[] args={""+book,""+(-update.card)};
                if(longForQuery(db,"SELECT COUNT(*) FROM book_terms WHERE book=? AND id=?",args)!=1)
                    throw new IllegalArgumentException("词条已变化，请重新预览");
                int ref=(int)longForQuery(db,"SELECT ref FROM book_terms WHERE book=? AND id=?",args);
                if(ref!=update.ref)throw new IllegalArgumentException("词库已更新，请重新预览");
                BookImport.validateMeaning(update.meaning,ref);
                db.execSQL("UPDATE book_terms SET meaning=? WHERE book=? AND id=?",
                        new Object[]{update.meaning,book,-update.card});
                updated++;
            }
            db.setTransactionSuccessful();
        }finally{db.endTransaction();}
        return new int[]{added,updated};
    }
    private static int insertEntries(Store.Local store,SQLiteDatabase db,int book,List<BookImport.Entry> entries){
        int n=0;
        try(SQLiteStatement insert=db.compileStatement("INSERT INTO book_terms(book,word,norm,meaning,ref) "+
                "VALUES(?,?,?,?,?) ON CONFLICT(book,norm) DO NOTHING")){
            insert.bindLong(1,book);
            for(BookImport.Entry e:entries){
                if(e.ref!=0){
                    Rules.Card c=store.catalog.dictionary.card(e.ref);
                    if(c==null || !c.word.equals(e.word))throw new IllegalArgumentException("词库已更新，请重新预览");
                }
                insert.bindString(2,e.word);insert.bindString(3,e.norm);
                insert.bindString(4,e.meaning);insert.bindLong(5,e.ref);
                if(insert.executeInsert()!=-1)n++;
            }
        }
        return n;
    }
    static void edit(Store.Local store,int book,int card,String meaning){
        SQLiteDatabase db=editable(store,book);
        int ref=(int)longForQuery(db,"SELECT ref FROM book_terms WHERE book=? AND id=?",new String[]{""+book,""+(-card)});
        BookImport.validateMeaning(meaning.trim(),ref);
        db.execSQL("UPDATE book_terms SET meaning=? WHERE book=? AND id=?",new Object[]{meaning.trim(),book,-card});
    }
    static void remove(Store.Local store,int book,int card){
        editable(store,book).delete("book_terms","book=? AND id=?",new String[]{""+book,""+(-card)});
    }
}
