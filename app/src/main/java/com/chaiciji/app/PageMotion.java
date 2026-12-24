package com.chaiciji.app;

import android.os.Bundle;
import android.view.View;
import android.widget.FrameLayout;
import androidx.activity.BackEventCompat;

/** The real page owns input immediately. The outgoing overlay is for drawing only. */
final class PageMotion {
    enum Kind { TAB, OPEN, CLOSE, FLIP, FOIL, DETAIL, RETURN }
    private final Ui u;
    private final FrameLayout host;
    final PaperFlight flight;
    private View currentSheet;
    private String originKey;
    private boolean restoreFocus;
    private View outgoing, gesture;
    private int edge = 1;
    private float startY;

    PageMotion(Ui u,FrameLayout host){
        this.u=u;
        this.host=host;
        flight=new PaperFlight(u,host);
    }

    // The source view belongs to the old window. Only its stable tag survives rotation.
    void saveDetail(Bundle out){
        if(currentSheet!=null && originKey!=null){
            out.putString("detailSource",originKey);
            out.putBoolean("detailFocus",restoreFocus);
        }
    }
    void restoreDetail(Bundle in){
        if(currentSheet==null)return;
        originKey=in.getString("detailSource");
        restoreFocus=in.getBoolean("detailFocus");
    }

    void begin(BackEventCompat event){
        if(u.glass.reduced() || host.getChildCount()==0)return;
        finish();
        gesture=host.getChildAt(0);
        edge=event.getSwipeEdge()==BackEventCompat.EDGE_LEFT?1:-1;
        startY=event.getTouchY();
    }
    void drag(BackEventCompat event){
        if(gesture==null)return;
        float f=Math.max(0,Math.min(1,event.getProgress()));
        float scale=1-.055f*f;
        gesture.setScaleX(scale);gesture.setScaleY(scale);
        gesture.setTranslationX(edge*f*Math.min(u.dp(68),gesture.getWidth()*.15f));
        gesture.setTranslationY(f*Math.max(-u.dp(15),Math.min(u.dp(15),(event.getTouchY()-startY)*.08f)));
        gesture.setAlpha(1-.11f*f);
    }
    void cancelBack(){
        if(gesture==null)return;
        View page=gesture;
        gesture=null;
        if(u.glass.reduced()){Motion.rest(page);return;}
        page.animate().scaleX(1).scaleY(1).translationX(0).translationY(0).alpha(1)
                .setStartDelay(0).setDuration(Motion.RELEASE).setInterpolator(Motion.SETTLE).start();
    }
    private void discard(){
        if(outgoing==null)return;
        outgoing.animate().cancel();
        host.getOverlay().remove(outgoing);
        outgoing=null;
    }
    void finish(){
        gesture=null;
        flight.finish();
        discard();
        if(host.getChildCount()!=0)Motion.rest(host.getChildAt(0));
    }

    void replace(View next,FrameLayout.LayoutParams size,Kind kind,int direction,boolean animate,
                 View origin,View sheet){
        View old=host.getChildAt(0);
        flight.finish();
        if(origin!=null && sheet!=null){
            kind=Kind.DETAIL;
            flight.connect(origin,next,sheet,null,false,animate);
        }else if(currentSheet!=null && originKey!=null && kind==Kind.CLOSE){
            kind=Kind.RETURN;
            flight.connect(currentSheet,next,null,originKey,restoreFocus,animate);
        }
        currentSheet=sheet;
        originKey=origin!=null?(String)origin.getTag():null;
        restoreFocus=origin!=null && origin.isFocused();
        boolean swiped=gesture!=null;
        gesture=null;
        boolean drawOld=animate;
        if(!drawOld)discard();
        if(old!=null){
            // During a rapid reversal the newer page may not have a display list yet.
            // Keep whichever surface is still visible, never an accumulation of pages.
            boolean take=drawOld && old.isLaidOut() && (sheet!=null || kind==Kind.RETURN ||
                    outgoing==null || old.getAlpha()>=outgoing.getAlpha());
            old.animate().cancel();
            old.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
            host.removeView(old);
            if(take){
                discard();
                host.getOverlay().add(old);
                outgoing=old;
            }
        }
        host.addView(next,size);
        if(outgoing==null)return;
        View exit=outgoing;
        exit.animate().cancel();
        boolean flip=kind==Kind.FLIP,foil=kind==Kind.FOIL;
        boolean detail=kind==Kind.DETAIL || kind==Kind.RETURN;
        boolean tabs=kind==Kind.TAB;
        boolean closing=kind==Kind.CLOSE || kind==Kind.RETURN;
        int sign=swiped?-edge:tabs?direction:closing?-1:1;
        int travel=detail?0:tabs?15:closing?12:22;
        boolean vertical=tabs && u.wide() && !swiped;
        float endX=exit.getTranslationX()-(detail||flip||vertical||foil?0:sign*u.dp(swiped?24:tabs?11:15));
        float endY=exit.getTranslationY()-(vertical?sign*u.dp(11):0);
        int duration=detail?128:flip?150:132;
        exit.animate().alpha(0).translationX(endX).translationY(flip?-u.dp(12):endY)
                .scaleX(flip?.965f:exit.getScaleX()).scaleY(flip?.965f:exit.getScaleY())
                .setStartDelay(0).setDuration(duration).setInterpolator(Motion.EXIT)
                .withEndAction(()->{if(outgoing==exit)discard();}).start();
        if(!flip && !foil){
            // Fade text through the paper colour, especially where two headings coincide.
            int delay=exit.getAlpha()<.4f?0:detail?83:59;
            next.setAlpha(0);next.setTranslationX(vertical?0:sign*u.dp(travel));
            next.setTranslationY(vertical?sign*u.dp(travel):0);
            next.animate().alpha(1).translationX(0).translationY(0).setStartDelay(delay)
                    .setDuration((tabs?Motion.TAB:closing?Motion.SWAP:Motion.PAGE)-delay)
                    .setInterpolator(Motion.TRAVEL).start();
        }
    }
}
