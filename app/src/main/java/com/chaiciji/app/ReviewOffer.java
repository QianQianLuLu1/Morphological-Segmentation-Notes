package com.chaiciji.app;

import android.os.Bundle;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;
import static com.chaiciji.app.Ui.*;

/** The only optional write from free practice is an explicit request for priority. */
final class ReviewOffer {
    private final MainActivity a;
    private final Ui u;
    private final ReviewBatch batch=new ReviewBatch();
    private final boolean scene;

    ReviewOffer(MainActivity activity){this(activity,false);}
    ReviewOffer(MainActivity activity,boolean scene){a=activity;u=a.u;this.scene=scene;}
    void include(int book,int card){batch.include(book,card);}
    private Long queuedAt(ReviewBatch.Word w){
        if(w.book()>=Books.FIRST_CUSTOM)return a.state.books.get(w.book()).customPriority.get(w.card());
        Priority.Request p=a.state.album(w.book()).queued.get(w.card());
        return p==null?null:p.at();
    }
    boolean added(){return !batch.added(this::queuedAt).isEmpty();}
    void attach(LinearLayout body,boolean listWords){
        if(batch.missed.isEmpty())return;
        LinearLayout box=u.col();
        box.setBackground(u.shape(WASH,16));u.pad(box,13,13);
        u.add(body,box,MATCH,WRAP);u.gap(body,12);
        show(box,listWords);
    }
    private void show(LinearLayout box,boolean listWords){
        box.removeAllViews();
        List<ReviewBatch.Word> receipt=batch.added(this::queuedAt);
        boolean undo=!receipt.isEmpty();
        List<ReviewBatch.Word> items=undo?receipt:batch.available(this::queuedAt);
        int known=0;
        for(ReviewBatch.Word w:items){
            if(w.book()==0?a.state.learning.words.containsKey(w.card()):
                    a.state.books.get(w.book()).learned.containsKey(w.card()))known++;
        }
        String text;
        if(items.isEmpty())text=scene?"本篇目标词已在优先复习中。":"本轮错词已在优先复习中。";
        else{
            String counts=(known>0?"提前复习 "+known+" 词":"")+
                    (known>0 && known<items.size()?"，":"")+
                    (known<items.size()?"优先学 "+(items.size()-known)+" 个新词":"");
            text=(undo?"本次已安排":"按原词书安排")+" · "+counts;
            int prior=batch.missed.size()-items.size();
            if(prior>0)text+="\n另有 "+prior+" 词保留原有安排。";
        }
        TextView note=u.txt(text,14,INK,true);
        note.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        u.add(box,note,MATCH,WRAP);
        if(items.isEmpty())return;
        if(listWords){
            boolean mixed=batch.missed.stream().anyMatch(w->w.book()!=items.get(0).book());
            List<String> words=new ArrayList<>();
            for(ReviewBatch.Word item:items){
                String name=a.state.word(item.card()).word;
                if(mixed){
                    String source=item.book()==0?WordIndex.NAMES[0]:a.state.books.get(item.book()).name;
                    name+="（"+source+"）";
                }
                words.add(name);
            }
            u.gap(box,6);
            u.add(box,u.txt(String.join("、",words),14,SUB,false),MATCH,WRAP);
        }
        u.gap(box,10);
        u.add(box,u.button(undo?"撤销本次加入":scene?"将目标词加入复习":"将错词加入复习",undo?WHITE:INK,undo?TEAL:WHITE,()->{
            if(a.busy || !box.isAttachedToWindow())return;
            if(!undo)batch.plan(this::queuedAt,System.currentTimeMillis());
            List<ReviewBatch.Word> changes=undo?batch.added(this::queuedAt):batch.targets;
            int mode=a.mode;
            long at=batch.at;
            a.update(db->Priority.batch(db,changes,mode,at,!undo),session->{
                if(!box.isAttachedToWindow())return;
                show(box,listWords);
                if(u.haptics.current(session))u.haptics.fire(HapticPolicy.Cue.CONFIRM);
            });
        }),MATCH,49);
    }

    // Save the explicit selection before dispatch. On recreation the worker
    // publishes a fresh snapshot, so a completed write is never sent twice.
    void save(Bundle out){
        if(batch.targets.isEmpty())return;
        int[] keys=new int[batch.targets.size()*2];
        int i=0;
        for(ReviewBatch.Word w:batch.targets){keys[i++]=w.book();keys[i++]=w.card();}
        out.putIntArray("reviewAdded",keys);out.putLong("reviewAt",batch.at);
    }
    void restore(Bundle saved){
        int[] keys=saved.getIntArray("reviewAdded");
        if(keys==null)return;
        batch.at=saved.getLong("reviewAt");
        batch.targets=new ArrayList<>();
        for(int i=0;i+1<keys.length;i+=2)batch.targets.add(new ReviewBatch.Word(keys[i],keys[i+1]));
    }
}
