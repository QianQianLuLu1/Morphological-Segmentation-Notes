package com.chaiciji.app;

/** Samples absolute time rather than integrating frame deltas, including on a skipped frame. */
final class CardTurn {
    final int duration;
    private final boolean first;
    private final float lift;
    float scale,alpha,rotation,rotationY,y,actions;
    boolean front;

    CardTurn(boolean first,int rarity){
        this.first=first;
        duration=first?896+rarity*28:716+rarity*26;
        lift=.034f+.004f*rarity;
    }
    private static float unit(float f){return Math.min(1,Math.max(0,f));}
    private static float smooth(float t){return t*t*(3-2*t);}
    private static float out(float t){float d=1-t;return 1-d*d*d;}
    void sample(float time){
        if(time>=1){
            front=true;
            scale=alpha=actions=1;
            y=rotation=rotationY=0;
            return;
        }
        float t=unit(time);
        float rise=out(unit(t/(first?.58f:.50f)));
        float spin=smooth(unit((t-(first?.275f:.218f))/(first?.57f:.62f)));
        float arc=(float)Math.sin(t*Math.PI);
        float edge=(float)Math.sin(spin*Math.PI);
        float land=unit((t-.76f)/.24f);
        float settle=(float)Math.sin(land*Math.PI)*(1-land);
        y=(first?.13f:.106f)*(1-rise)-lift*arc+.023f*settle;
        float start=first?.43f:.64f;
        scale=start+(1-start)*rise-.083f*arc-.127f*edge+.026f*settle;
        rotation=(first?-7.5f:5.5f)*(1-rise)-1.1f*edge;
        alpha=unit(t*(first?7:8));
        front=spin>=.5f;
        rotationY=180*(front?spin-1:spin);
        actions=out(unit((t-.79f)/.21f));
    }
}
