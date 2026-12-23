package com.sidnamo.aiagent;
final class CapturePace {
    /** 1.0.18: screenshot loop delay in fast mode, and the slowest frame still accepted (see {@link FastGateRule}). */
    static final long FAST_MAX=650, FRAME_LIMIT=2400;
    private long delay=1200;
    private int slow;
    long delay(){return delay;}
    /** Fast mode keeps the safety screenshots well inside the gate lifetime regardless of slow samples. */
    long delay(boolean fast){return fast?FAST_MAX:delay;}
    void reset(){delay=1200;slow=0;}
    void sample(SceneHints.Genre genre,long latency,boolean warm,boolean semanticBusy){
        long target=switch(genre){case IDLE -> 1800;case RACING,SURVIVAL -> 650;default -> 1000;};
        if(warm||semanticBusy)target=Math.max(target,2000);
        if(latency>target){slow=Math.min(4,slow+1);target=Math.max(target,Math.min(4000,latency+300));}
        else slow=Math.max(0,slow-1);
        if(slow>=2)target=Math.max(target,1800);
        delay=Math.max(600,Math.min(4000,target));
    }
    void failure(){delay=Math.min(4000,Math.max(1200,delay*2));}
}