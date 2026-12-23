package com.sidnamo.aiagent;

import java.util.ArrayDeque;
import java.util.Iterator;
import java.util.Locale;

/**
 * 1.0.23 human touch detection without touch exploration. A 1x1 overlay window with
 * FLAG_WATCH_OUTSIDE_TOUCH gets ACTION_OUTSIDE for every new touch on another window (no coordinates
 * for other apps, only the time). Our own dispatchGesture strokes cause the same event, so each stroke
 * start we dispatch is registered as an expected touch; an outside touch close to an unclaimed expected
 * start is ours, every other one is a human. This also works while our gesture is still running (the
 * old rule ignored everything during a gesture). Pure rules, unit tested.
 */
final class TouchWatch {
    /** An injected stroke reaches input dispatch from this much before to this much after its planned start. */
    static final long EARLY=40, LATE=250;
    /** Assumed release after a human touch-down (ACTION_OUTSIDE has no up) before the after frame counts. */
    static final long RELEASE=150;
    private final ArrayDeque<Long> expected=new ArrayDeque<>();
    private long lastHuman=-1;

    /** A stroke of our own gesture starts at this time (dispatch time + stroke start offset). */
    void own(long at){
        expected.addLast(at);
        while(expected.size()>32)expected.removeFirst();
    }
    /** An outside touch at this time: true when it is a human touch (an expected own stroke is consumed otherwise). */
    boolean human(long at){
        Iterator<Long> it=expected.iterator();
        while(it.hasNext()){
            long e=it.next();
            if(at>e+LATE){it.remove();continue;}       // that stroke was already delivered or dropped
            if(at>=e-EARLY){it.remove();return false;} // ours
        }
        lastHuman=at;return true;
    }
    long lastHuman(){return lastHuman;}
    void clear(){expected.clear();}

    /** True when (x,y) is on one of our own windows {l,t,r,b}; (0,0) is what other apps' touches report. */
    static boolean onOwn(float x,float y,java.util.List<int[]> own){
        if(x==0&&y==0)return false;
        for(int[] r:own)if(x>=r[0]&&x<r[2]&&y>=r[1]&&y<r[3])return true;
        return false;
    }
    /** Status text while a human holds control: "사람 조작 감지: 방금 · 3.5초 후 AI 재개". */
    static String label(long humanAt,long now){
        long ago=Math.max(0,now-humanAt),left=Math.max(0,Ownership.QUIET_MS-ago);
        String when=ago<1000?"방금":String.format(Locale.ROOT,"%.1f초 전",ago/1000.0);
        return "사람 조작 감지: "+when+" · "+String.format(Locale.ROOT,"%.1f초 후 AI 재개",left/1000.0);
    }
    /** Demo mode status: "시연 모드 · 시연 12개 (AI 조작 안 함)". */
    static String demoLabel(long demonstrations){
        return "시연 모드 · 시연 "+Math.max(0,demonstrations)+"개 (AI 조작 안 함)";
    }
}
