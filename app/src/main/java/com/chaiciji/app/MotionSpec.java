package com.chaiciji.app;

/** Unitless geometry shared by touch, drawing and the interactive back gesture. */
final class MotionSpec {
    private MotionSpec(){}

    /** Semantic motion channels keep unrelated feedback from cancelling each other. */
    enum Channel { PRESS, SELECTION, CONTENT, SURFACE, OVERLAY, GESTURE, DRAW }

    // Shared timing tokens. Scene-specific choreography can compose these values,
    // while individual screens avoid inventing another duration or curve.
    static final int FEEDBACK_MS=156;
    static final int CONTENT_MS=210;
    static final int PAGE_MS=280;
    static final int TAB_MS=246;
    static final int MODAL_IN_MS=224;
    static final int MODAL_OUT_MS=142;
    static final int REVEAL_MS=332;
    static final int EXIT_MS=120;
    static final int METER_MS=460;
    static final int REFLOW_OPEN_MS=230;
    static final int REFLOW_CLOSE_MS=185;
    static final int DETAIL_EXIT_MS=128;
    static final int FLIP_EXIT_MS=150;
    static final int REPLACE_EXIT_MS=112;

    static int delay(int index){return stagger(index);}

    /** Manual clocks use the same preference as platform animators. */
    static long duration(long base,float durationScale){
        if(base<=0 || durationScale<=0)return 0;
        return Math.round(base*Math.min(10,Math.max(.1f,durationScale)));
    }
    static float unit(float n){return Math.max(0,Math.min(1,n));}

    // A wide card should yield by a few dp, a tiny icon by a fraction of its width.
    static float compression(float widthDp,float heightDp){
        return Math.min(.043f,4f/Math.max(1,Math.max(widthDp,heightDp)));
    }
    // At a fixed damping ratio the spring's time scale is proportional to 1 / sqrt(k).
    static float stiffness(float normal,float durationScale){
        float scale=durationScale>0?Math.min(10,Math.max(.1f,durationScale)):1;
        return normal/(scale*scale);
    }
    static float fraction(int done,int total){
        return total>0?unit(done/(float)total):1;
    }
    static float between(float progress,float start,float end){
        float t=unit((progress-start)/(end-start));
        return t*t*(3-2*t);
    }
    static float backTravel(float widthDp,float progress){
        // Keep the first part anchored to the finger, then add resistance.
        float t=unit(progress);
        return Math.min(72,widthDp*.17f)*t*(1.23f-.23f*t);
    }
    static float reach(float position,float start,float target){
        if(start==target)return 0;
        float t=unit((position-start)/(target-start));
        return Math.min(1,Math.abs(target-start))*4*t*(1-t);
    }
    static int stagger(int index){return Math.min(64,Math.max(0,index)*16);}
    // Time-based rather than event-count-based, so a 120 Hz swipe has the same inertia.
    static float foilSpeed(float previous,float dx,long elapsedMs){
        if(elapsedMs<=0)return previous;
        float instantaneous=Math.max(-1,Math.min(1,dx/elapsedMs));
        return previous+(instantaneous-previous)*(float)(1-Math.exp(-elapsedMs/26.0));
    }
}
