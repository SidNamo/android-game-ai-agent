package com.sidnamo.aiagent;

/**
 * 1.0.25: screen sharing follows the user's "AI 중지" choice. Only a pause chosen with the menu's
 * "AI 중지" button stops the stream; the temporary pause while the floating menu is open, an open
 * editor, heat / screen-off holds and a learning reset keep it (so opening the menu never asks for
 * consent again). Resuming restarts the stream, which needs a new system consent (a MediaProjection
 * token cannot be reused). The AI resumes either way: refused consent means the slow screenshot path.
 */
final class StreamPause {
    enum Reason{USER_MENU,MENU_HOLD,EDITOR,HEAT,RESET}
    enum Action{NONE,STOP,RESTART}
    /** Whether a pause for this reason stops screen sharing. */
    static boolean stopsStream(Reason reason){return reason==Reason.USER_MENU;}
    /**
     * The menu closed. pausedBefore: pause state when it opened; pausedAfter: the state it restores.
     * eligible: a learning session that uses the stream (pilot, not evaluation).
     */
    static Action onMenuClose(boolean pausedBefore,boolean pausedAfter,boolean streamRunning,boolean stoppedByPause,boolean eligible){
        if(!eligible)return Action.NONE;
        if(!pausedBefore&&pausedAfter)return streamRunning?Action.STOP:Action.NONE;
        if(pausedBefore&&!pausedAfter)return stoppedByPause&&!streamRunning?Action.RESTART:Action.NONE;
        return Action.NONE;
    }
    /** AI resumes after a consent answer unless the user chose to stay paused (death editor path). */
    static boolean resumeAfterConsent(boolean granted,boolean stayPaused){return !stayPaused;}
    /** Lane used after the consent answer. */
    static String lane(boolean granted){return granted?"빠른 모드(화면공유)":"느린 모드(스크린샷)";}
    /** Board event / notice after the consent answer. */
    static String consentMessage(boolean granted,boolean forDeathEditor){
        if(granted)return forDeathEditor?"화면공유 재시작 · 죽음 등록 열기":"화면공유 재시작";
        return forDeathEditor?"화면공유 미승인 · 죽음 등록 취소 (메뉴 > 화면공유 켜기로 다시)":"화면공유 꺼짐 · 느린 모드 (메뉴 > 화면공유 켜기로 다시)";
    }
    /** Consent granted but no stream after this long: report failure (slow mode continues). */
    static final long START_TIMEOUT_MS=8000, ANSWER_TIMEOUT_MS=180_000;
    enum Wait{PENDING,STARTED,REFUSED,FAILED,EXPIRED}
    /**
     * State of a pending restart. answer: 0 none yet, 1 granted, -1 refused (for this epoch);
     * answeredAgo / askedAgo in ms.
     */
    static Wait wait(boolean running,int answer,long askedAgo,long answeredAgo){
        if(running)return Wait.STARTED;
        if(answer<0)return Wait.REFUSED;
        if(answer>0)return answeredAgo>START_TIMEOUT_MS?Wait.FAILED:Wait.PENDING;
        return askedAgo>ANSWER_TIMEOUT_MS?Wait.EXPIRED:Wait.PENDING;
    }
    static String label(boolean running){return running?"화면공유 켜짐":"화면공유 꺼짐";}
    private StreamPause(){}
}
