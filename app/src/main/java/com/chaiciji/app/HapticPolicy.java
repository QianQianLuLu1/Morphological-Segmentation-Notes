package com.chaiciji.app;

/** Device-independent timing and arbitration. All times use uptime milliseconds. */
final class HapticPolicy {
    enum Cue {
        TICK(0,80), HANDLE(0,80), HINT(0,400), SELECT(1,60), ON(1,80), OFF(1,80), HOLD(1,120),
        CONFIRM(2,90), SUCCESS(3,120), WARNING(4,400), REVEAL(5,0);
        final int priority,interval;
        Cue(int priority,int interval){this.priority=priority;this.interval=interval;}
    }
    static final class Request {
        final Cue cue;
        final int tier;
        final long readyAt;
        Request(Cue cue,int tier,long readyAt){
            this.cue=cue;this.tier=tier;this.readyAt=readyAt;
        }
    }
    private final long[] next=new long[Cue.values().length];
    private long gapUntil,quietUntil,waveUntil;
    private int lastPriority;
    private final long[] lastPack=new long[Books.FIRST_CUSTOM];
    private final int[] lastSlot=new int[Books.FIRST_CUSTOM];
    private volatile Request pending;
    static final long MAX_LATENESS=64;

    // Each book can resume a different unfinished pack, including lower or equal IDs.
    boolean firstReveal(int book,long pack,int slot){
        if(pack<lastPack[book] || (pack==lastPack[book] && slot<=lastSlot[book]))return false;
        lastPack[book]=pack;lastSlot[book]=slot;
        return true;
    }
    void resetReveals(){
        java.util.Arrays.fill(lastPack,0);
        java.util.Arrays.fill(lastSlot,0);
    }

    // Native feedback starts on the UI thread, waveforms on the device worker.
    // Only arbitrate in-memory state here. Never hold this lock across a device call.
    boolean current(Request request){return request!=null && request==pending;}
    synchronized void discard(Request request){if(current(request))pending=null;}
    synchronized void clear(){
        pending=null;
        // We can cancel our waveform. Native feedback already handed to the
        // window service must still finish, even across a quick off/on toggle.
        waveUntil=0;
    }

    synchronized Request offer(Cue cue,int tier,long now){
        if(now<waveUntil || now<next[cue.ordinal()])return null;
        if(now<quietUntil && cue.priority<=lastPriority)return null;
        if(pending!=null && now<=pending.readyAt+MAX_LATENESS && pending.cue.priority>=cue.priority)return null;
        // Native ticks can take ~100 ms on a reference device. Let their tail
        // finish if close, but never hold a stronger visual cue for over 40 ms.
        long ready=quietUntil-now<=40?quietUntil:gapUntil;
        return pending=new Request(cue,tier,Math.max(now,ready));
    }
    synchronized boolean start(Request request,long now,boolean adjustable){
        if(!current(request) || now<request.readyAt)return false;
        pending=null;
        if(now>request.readyAt+MAX_LATENESS)return false;
        Cue cue=request.cue;
        gapUntil=now+40;
        quietUntil=cue==Cue.REVEAL?gapUntil:now+(cue==Cue.WARNING?170:110);
        lastPriority=cue.priority;
        next[cue.ordinal()]=now+cue.interval;
        if(cue==Cue.ON || cue==Cue.OFF)next[Cue.ON.ordinal()]=next[Cue.OFF.ordinal()]=now+cue.interval;
        if(cue==Cue.REVEAL)waveUntil=now+rhythm(request.tier,adjustable).duration;
        return true;
    }

    static final class Rhythm {
        final long[] times;
        final int[] amplitudes;
        final long duration;
        private Rhythm(long[] times,int[] amplitudes){
            this.times=times;this.amplitudes=amplitudes;
            long total=0;
            for(long time:times)total+=time;
            duration=total;
        }
    }
    private static final Rhythm[] FULL={
        new Rhythm(new long[]{0,18},new int[]{0,72}),
        new Rhythm(new long[]{0,20,43,24},new int[]{0,84,0,121}),
        new Rhythm(new long[]{0,24,38,35,34,42},new int[]{0,92,0,138,0,184}),
        new Rhythm(new long[]{0,30,38,40,42,55,48,80},new int[]{0,115,0,158,0,209,0,245})
    };
    // On/off motors can round any nonzero amplitude up to full power.
    private static final Rhythm[] SIMPLE={
        new Rhythm(new long[]{0,12},null),
        new Rhythm(new long[]{0,12,43,15},null),
        new Rhythm(new long[]{0,12,38,15,34,18},null),
        new Rhythm(new long[]{0,12,38,15,42,18,48,21},null)
    };
    static Rhythm rhythm(int tier,boolean adjustable){
        return (adjustable?FULL:SIMPLE)[tier];
    }
}
