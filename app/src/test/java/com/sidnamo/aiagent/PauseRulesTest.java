package com.sidnamo.aiagent;

import static org.junit.Assert.*;

import org.junit.Test;

/** 1.0.17: setup buttons work while paused; pause only stops control, learning and judgment. */
public class PauseRulesTest {
    @Test public void gridShownWhilePaused(){
        assertTrue(PauseRules.gridVisible(true,true,false,true,true));
        assertTrue(PauseRules.gridVisible(true,false,false,true,true));
        assertFalse(PauseRules.gridVisible(false,true,false,true,true));
        assertFalse(PauseRules.gridVisible(true,true,true,true,true));
        assertFalse(PauseRules.gridVisible(true,true,false,false,true));
        assertFalse(PauseRules.gridVisible(true,true,false,true,false));
    }
    @Test public void gridHiddenReasonExplainsWaiting(){
        assertNull(PauseRules.gridHiddenReason(false,true,true));
        assertTrue(PauseRules.gridHiddenReason(false,false,true).contains("게임 창 대기"));
        assertTrue(PauseRules.gridHiddenReason(false,true,false).contains("게임"));
        assertTrue(PauseRules.gridHiddenReason(true,true,true).contains("픽셀"));
    }
    @Test public void deathEditorAllowedWhilePausedWithStream(){
        assertNull(PauseRules.deathEditorRefusal(true,true,true,false,true));
        assertNull(PauseRules.deathEditorRefusal(true,true,true,false,false));
    }
    @Test public void deathEditorAsksForScreenShare(){
        assertTrue(PauseRules.deathEditorRefusal(false,true,true,false,true).contains("화면 공유를 먼저 켜세요"));
        assertTrue(PauseRules.deathEditorRefusal(true,false,true,false,false).contains("화면 공유를 먼저 켜세요"));
        assertNotNull(PauseRules.deathEditorRefusal(true,true,true,true,false));
        assertNotNull(PauseRules.deathEditorRefusal(true,true,false,false,false));
    }
    @Test public void pausedNeverJudgesOrActs(){
        assertFalse(PauseRules.fastJudgeAllowed(true,false,false));
        assertFalse(PauseRules.fastJudgeAllowed(false,true,false));
        assertFalse(PauseRules.fastJudgeAllowed(false,false,true));
        assertTrue(PauseRules.fastJudgeAllowed(false,false,false));
    }
    @Test public void pausedFramesSlowerButStillFresh(){
        assertTrue(PauseRules.frameInterval(true)>PauseRules.frameInterval(false));
        // ProjectionFeed.fresh accepts frames up to 220 ms old; paused frames must still arrive within that.
        assertTrue(PauseRules.frameInterval(true)<220);
    }
}
