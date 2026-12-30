package com.chaiciji.app;

/** Samples absolute time rather than integrating frame deltas, including on a skipped frame. */
final class CardTurn {
    static final int LEAD_MS=64,FOIL_MS=680;
    private static final float CLEAR=.25f;
    final int duration;
    private final boolean first;
    private final float lift;
    float scale,alpha,rotation,rotationY,y,actions,deck,caption;
    // The wrapper and back use the same sample, even if a frame is skipped.
    float foilMs,extraction,slide,fall,release;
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
        float t=unit(time);
        foilMs=LEAD_MS+t*duration;
        extraction=first?unit(t/CLEAR):1;
        float tail=unit((t-CLEAR)*duration/(FOIL_MS-LEAD_MS-CLEAR*duration));
        // Carry the pouch's velocity through clearance, then ease it to rest.
        slide=extraction*extraction*(2-extraction)
                +Math.max(0,t/CLEAR-1)*(1-tail)*(1-tail);
        fall=smooth(tail);
        release=first?smooth(unit((t-CLEAR)/.24f)):1;
        if(time>=1){
            front=true;
            scale=alpha=actions=deck=caption=1;
            y=rotation=rotationY=0;
            return;
        }
        float rise=out(unit(t/(first?.58f:.50f)));
        float spin=smooth(unit((t-(first?.275f:.218f))/(first?.57f:.62f)));
        float arc=(float)Math.sin(t*Math.PI);
        float edge=(float)Math.sin(spin*Math.PI);
        float land=unit((t-.76f)/.24f);
        float settle=(float)Math.sin(land*Math.PI)*(1-land);
        // While inside, the pack's matrix supplies the entire 2D pose.
        // Later backs peel up from the deck edge instead of growing from the centre.
        y=((first?.13f:.026f)*(1-rise)-lift*arc+.023f*settle)*release;
        float start=first?.43f:.94f;
        scale=start+(1-start)*rise-.083f*arc-.127f*edge+.026f*settle;
        if(release<1)scale=1+(scale-1)*release;
        rotation=((first?-7.5f:2.2f)*(1-rise)-1.1f*edge)*release;
        alpha=first?1:MotionSpec.between(t,0,.15f);
        front=spin>=.5f;
        rotationY=180*(front?spin-1:spin);
        deck=MotionSpec.between(t,.71f,.96f);
        caption=MotionSpec.between(t,.75f,.95f);
        actions=out(unit((t-.79f)/.21f));
    }
}
