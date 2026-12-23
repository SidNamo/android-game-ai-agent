package com.sidnamo.aiagent;

import static org.junit.Assert.*;

import java.util.List;
import org.junit.Test;

/** 1.0.23 human touch vs our own gesture, resume timing and demo mode. */
public class TouchWatchTest {
    @Test public void ownStrokeStartsAreNotHumanTouches(){
        var w=new TouchWatch();
        w.own(1000);
        assertFalse(w.human(1030));                  // our tap reaching input dispatch
        assertTrue(w.human(1100));                   // a second touch during our gesture: human
        w.own(2000);w.own(2200);                     // double tap: two strokes
        assertFalse(w.human(2010));
        assertFalse(w.human(2205));
        assertTrue(w.human(2210));                   // nothing left to claim it
        w.own(3000);
        assertTrue(w.human(2900));                   // well before our stroke: human
        assertFalse(w.human(3000));                  // the expected stroke is still unclaimed
        w.own(4000);
        assertTrue(w.human(4000+TouchWatch.LATE+1)); // our stroke never arrived; later touch is human
        assertEquals(4000+TouchWatch.LATE+1,w.lastHuman());
        w.own(5000);w.clear();
        assertTrue(w.human(5000));                   // cleared (watcher removed / new session)
    }

    @Test public void humanTouchDuringOurLongGestureIsSeen(){
        var w=new TouchWatch();
        w.own(10_000);                               // a 600ms swipe
        assertFalse(w.human(10_020));
        assertTrue(w.human(10_400));                 // the old rule ignored everything while gestureActive
    }

    @Test public void aiResumesOnlyAfterQuietTimeSinceTheLastHumanTouch(){
        var o=new Ownership(0);
        long t=10_000;
        assertTrue(o.ready(t));
        o.human(t);
        assertFalse(o.ready(t+Ownership.QUIET_MS-1));
        o.human(t+2000);                             // another touch restarts the wait
        assertFalse(o.ready(t+Ownership.QUIET_MS+1));
        assertTrue(o.ready(t+2000+Ownership.QUIET_MS));
        assertEquals("사람 조작 감지: 방금 · 3.5초 후 AI 재개",TouchWatch.label(t,t));
        assertEquals("사람 조작 감지: 방금 · 3.1초 후 AI 재개",TouchWatch.label(t,t+400));
        assertEquals("사람 조작 감지: 2.0초 전 · 1.5초 후 AI 재개",TouchWatch.label(t,t+2000));
        assertEquals("사람 조작 감지: 9.0초 전 · 0.0초 후 AI 재개",TouchWatch.label(t,t+9000));
    }

    @Test public void demoModeNeverLetsTheAiOperate(){
        var o=new Ownership(0);
        o.demo(true,1000);
        assertTrue(o.demo());
        for(long t=1000;t<600_000;t+=10_000)assertFalse(o.ready(t));
        o.demo(false,600_000);
        assertFalse(o.ready(600_000+Ownership.QUIET_MS-1)); // usual quiet time after leaving demo mode
        assertTrue(o.ready(600_000+Ownership.QUIET_MS));
        assertEquals("시연 모드 · 시연 12개 (AI 조작 안 함)",TouchWatch.demoLabel(12));
    }

    @Test public void touchesOnOurOwnWindowsAreNotGamePlay(){
        List<int[]> own=List.of(new int[]{900,100,1000,200});
        assertTrue(TouchWatch.onOwn(950,150,own));
        assertFalse(TouchWatch.onOwn(500,500,own));
        assertFalse(TouchWatch.onOwn(0,0,List.of(new int[]{0,0,50,50}))); // other apps report 0,0
    }
}
