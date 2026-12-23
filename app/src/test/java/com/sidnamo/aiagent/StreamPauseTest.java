package com.sidnamo.aiagent;

import static org.junit.Assert.*;

import org.junit.Test;

/** 1.0.25: screen sharing stops only on the user's AI stop and restarts on resume. */
public class StreamPauseTest {
    @Test public void onlyTheUsersStopStopsTheStream(){
        assertTrue(StreamPause.stopsStream(StreamPause.Reason.USER_MENU));
        for(var r:new StreamPause.Reason[]{StreamPause.Reason.MENU_HOLD,StreamPause.Reason.EDITOR,StreamPause.Reason.HEAT,StreamPause.Reason.RESET})
            assertFalse(r.name(),StreamPause.stopsStream(r));
    }
    @Test public void menuCloseDecidesStopAndRestart(){
        // running AI, user pressed "AI 중지" in the menu
        assertEquals(StreamPause.Action.STOP,StreamPause.onMenuClose(false,true,true,false,true));
        // menu opened and closed without changing anything: the temporary pause never touches the stream
        assertEquals(StreamPause.Action.NONE,StreamPause.onMenuClose(false,false,true,false,true));
        assertEquals(StreamPause.Action.NONE,StreamPause.onMenuClose(true,true,false,true,true));
        // resume after our stop restarts it; a stream that was never ours stays as it was
        assertEquals(StreamPause.Action.RESTART,StreamPause.onMenuClose(true,false,false,true,true));
        assertEquals(StreamPause.Action.NONE,StreamPause.onMenuClose(true,false,false,false,true));
        assertEquals(StreamPause.Action.NONE,StreamPause.onMenuClose(true,false,true,true,true));
        // no stream to stop; evaluation / observe-only sessions never use it
        assertEquals(StreamPause.Action.NONE,StreamPause.onMenuClose(false,true,false,false,true));
        assertEquals(StreamPause.Action.NONE,StreamPause.onMenuClose(false,true,true,false,false));
        assertEquals(StreamPause.Action.NONE,StreamPause.onMenuClose(true,false,false,true,false));
    }
    @Test public void refusedConsentResumesInSlowMode(){
        assertTrue(StreamPause.resumeAfterConsent(false,false));
        assertTrue(StreamPause.resumeAfterConsent(true,false));
        assertFalse(StreamPause.resumeAfterConsent(true,true));   // death editor path stays paused
        assertTrue(StreamPause.lane(false).contains("느린 모드"));
        assertTrue(StreamPause.consentMessage(false,false).startsWith("화면공유 꺼짐 · 느린 모드"));
        assertTrue(StreamPause.consentMessage(false,false).contains("화면공유 켜기"));
        assertTrue(StreamPause.consentMessage(false,true).contains("죽음 등록 취소"));
        assertEquals("화면공유 재시작",StreamPause.consentMessage(true,false));
    }
    @Test public void pendingRestartStates(){
        assertEquals(StreamPause.Wait.STARTED,StreamPause.wait(true,1,100,50));
        assertEquals(StreamPause.Wait.REFUSED,StreamPause.wait(false,-1,100,50));
        assertEquals(StreamPause.Wait.PENDING,StreamPause.wait(false,1,100,50));
        assertEquals(StreamPause.Wait.FAILED,StreamPause.wait(false,1,20000,StreamPause.START_TIMEOUT_MS+1));
        assertEquals(StreamPause.Wait.PENDING,StreamPause.wait(false,0,60_000,0));
        assertEquals(StreamPause.Wait.EXPIRED,StreamPause.wait(false,0,StreamPause.ANSWER_TIMEOUT_MS+1,0));
    }
    @Test public void menuHoldRemembersTheStateBeforeOpening(){
        var h=new OwnOverlays.MenuHold();
        h.open(false);h.toggleWanted();
        assertFalse(h.before());assertTrue(h.close(true));
        h.open(true);h.open(false);           // second open is a no-op
        assertTrue(h.before());h.toggleWanted();assertFalse(h.close(true));
        h.open(true);h.reset();assertFalse(h.before());assertFalse(h.open());
    }
}
