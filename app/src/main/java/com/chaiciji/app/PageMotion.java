package com.chaiciji.app;

import android.os.Bundle;
import android.view.View;
import android.widget.FrameLayout;
import androidx.activity.BackEventCompat;

/** The real page owns input immediately. The outgoing overlay is for drawing only. */
final class PageMotion {
    enum Kind { TAB, OPEN, CLOSE, REPLACE, WAIT, FLIP, FOIL, DETAIL, RETURN }
    private final Ui u;
    private final FrameLayout host;
    final PaperFlight flight;
    private View currentSheet;
    private String originKey;
    private boolean restoreFocus;
    private View outgoing, gesture, rebounding;
    private final Motion.Spring recoil=new Motion.Spring(this::rebound);
    private float releaseX,releaseY,releaseScale,releaseAlpha;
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
        stopRebound(false);
        flight.finish();
        gesture=host.getChildAt(0);
        gesture.animate().cancel();
        // Take over a settling surface in place. If it has not appeared yet, finish
        // the crossfade so a paused back gesture cannot leave two pages superimposed.
        if(gesture.getAlpha()<.55f){
            discard();Motion.rest(gesture);
        }
        capture(gesture);
        edge=event.getSwipeEdge()==BackEventCompat.EDGE_LEFT?1:-1;
        startY=event.getTouchY();
    }
    void drag(BackEventCompat event){
        if(gesture==null)return;
        float f=MotionSpec.unit(event.getProgress());
        float scale=releaseScale*(1-f)+.942f*f;
        gesture.setScaleX(scale);gesture.setScaleY(scale);
        gesture.setTranslationX(releaseX*(1-f)+edge*u.density*MotionSpec.backTravel(gesture.getWidth()/u.density,f));
        gesture.setTranslationY(releaseY*(1-f)+f*Math.max(-u.dp(15),Math.min(u.dp(15),(event.getTouchY()-startY)*.08f)));
        gesture.setAlpha(releaseAlpha*(1-f)+.89f*f);
    }
    private void capture(View page){
        releaseX=page.getTranslationX();releaseY=page.getTranslationY();
        releaseScale=page.getScaleX();releaseAlpha=page.getAlpha();
    }
    private void rebound(float amount){
        if(rebounding==null)return;
        float scale=1+(releaseScale-1)*amount;
        rebounding.setTranslationX(releaseX*amount);rebounding.setTranslationY(releaseY*amount);
        rebounding.setScaleX(scale);rebounding.setScaleY(scale);
        rebounding.setAlpha(Math.min(1,1+(releaseAlpha-1)*amount));
        if(amount==0)rebounding=null;
    }
    private void stopRebound(boolean reset){
        recoil.stop();
        if(reset && rebounding!=null)Motion.rest(rebounding);
        rebounding=null;
    }
    void cancelBack(){
        if(gesture==null)return;
        View page=gesture;
        gesture=null;
        if(u.glass.reduced()){Motion.rest(page);return;}
        rebounding=page;
        capture(page);
        recoil.to(u,1,0,1730,.93f);
    }
    private void discard(){
        if(outgoing==null)return;
        outgoing.animate().cancel();
        // Activity recreation can detach the overlay before onPause finishes.
        // ViewOverlay.remove() dereferences the parent internally, so guard the
        // already-detached surface instead of crashing during a relaunch.
        if(outgoing.getParent()!=null){
            try{host.getOverlay().remove(outgoing);}
            catch(NullPointerException ignored){
                // The platform overlay may retain a stale parent during a
                // rotation. The surface is disposable and is cleared below.
            }
        }
        outgoing=null;
    }
    void finish(){
        stopRebound(true);
        gesture=null;
        flight.finish();
        discard();
        if(host.getChildCount()!=0)Motion.rest(host.getChildAt(0));
    }

    void replace(View next,FrameLayout.LayoutParams size,Kind kind,int direction,boolean animate,
                 View origin,View sheet){
        View old=host.getChildAt(0);
        stopRebound(false);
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
            Motion.retire(old);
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
        // Leave the last frame in place for quick local I/O. A result can supersede
        // the waiting page before it becomes visible, without delaying the work.
        int hold=kind==Kind.WAIT?116:0;
        boolean tabs=kind==Kind.TAB,swap=kind==Kind.REPLACE || kind==Kind.WAIT;
        boolean closing=kind==Kind.CLOSE || kind==Kind.RETURN;
        int sign=swiped?-edge:tabs?direction:closing?-1:1;
        int travel=detail || swap?0:tabs?18:closing?13:24;
        boolean vertical=tabs && u.wide() && !swiped;
        float endX=exit.getTranslationX()-(detail||flip||vertical||foil||swap?0:sign*u.dp(swiped?24:tabs?12:15));
        float endY=exit.getTranslationY()-(vertical?sign*u.dp(12):swap?u.dp(4):0);
        int duration=detail?MotionSpec.DETAIL_EXIT_MS:flip?MotionSpec.FLIP_EXIT_MS:
                swap?MotionSpec.REPLACE_EXIT_MS:132;
        float startAlpha=exit.getAlpha(),startX=exit.getTranslationX(),startY=exit.getTranslationY();
        float startScaleX=exit.getScaleX(),startScaleY=exit.getScaleY();
        float targetY=flip?-u.dp(12):endY,targetScaleX=flip?.965f:startScaleX,targetScaleY=flip?.965f:startScaleY;
        Motion.tween(u,exit,MotionSpec.Channel.SURFACE,duration,hold,Motion.EXIT,
                ()->{if(outgoing==exit)discard();},t->{
                    exit.setAlpha(startAlpha*(1-t));
                    exit.setTranslationX(startX+(endX-startX)*t);
                    exit.setTranslationY(startY+(targetY-startY)*t);
                    exit.setScaleX(startScaleX+(targetScaleX-startScaleX)*t);
                    exit.setScaleY(startScaleY+(targetScaleY-startScaleY)*t);
                });
        if(!flip && !foil){
            // Fade text through the paper colour, especially where two headings coincide.
            int delay=exit.getAlpha()<.4f?0:detail?68:swiped?18:swap?38:48;
            next.setAlpha(0);next.setTranslationX(vertical?0:sign*u.dp(travel));
            next.setTranslationY(vertical?sign*u.dp(travel):swap?u.dp(7):0);
            float nextX=next.getTranslationX(),nextY=next.getTranslationY();
            Motion.tween(u,next,MotionSpec.Channel.SURFACE,(tabs?Motion.TAB:closing||swap?Motion.SWAP:Motion.PAGE)-delay,
                    hold+delay,Motion.TRAVEL,t->{
                        next.setAlpha(t);next.setTranslationX(nextX*(1-t));next.setTranslationY(nextY*(1-t));
                    });
        }
    }
}
