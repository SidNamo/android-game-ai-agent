package com.sidnamo.aiagent;

/**
 * 1.0.17: pure rules for what the overlay buttons may do while the AI is paused. Setup (grid, death
 * region, score region, learning view) is normally done while paused, so pause never blocks them;
 * pause only stops control, learning, reward and death judgment.
 */
final class PauseRules {
    /** Stream frame interval: full rate while playing, a lower rate while paused (frames are only kept, never judged). */
    static final int PLAY_FRAME_MS=45,PAUSED_FRAME_MS=150;
    static int frameInterval(boolean paused){return paused?PAUSED_FRAME_MS:PLAY_FRAME_MS;}
    /** The grid follows the game window whether or not the AI is paused. */
    static boolean gridVisible(boolean wanted,boolean paused,boolean picking,boolean hasRoot,boolean hasTarget){
        return wanted&&!picking&&hasRoot&&hasTarget;
    }
    /** Why a wanted grid is hidden, or null when it can be shown. */
    static String gridHiddenReason(boolean picking,boolean hasRoot,boolean hasTarget){
        if(!hasTarget)return "게임 미선택";
        if(!hasRoot)return "게임 창 대기 · 게임 화면/접근성 연결 확인";
        if(picking)return "픽셀 선택 중";
        return null;
    }
    /**
     * The death editor needs the screen-share stream of this session (registration compares with the
     * recorded gameplay frames). Paused is allowed: the stream keeps running while paused.
     * Returns the refusal shown to the user, or null when the editor may open.
     */
    static String deathEditorRefusal(boolean streamRunning,boolean sameEpoch,boolean pilot,boolean evaluation,boolean paused){
        if(evaluation)return "죽음 영역 불가 · 평가 모드";
        if(!pilot)return "죽음 영역 불가 · 학습 세션이 아님";
        if(!streamRunning||!sameEpoch)return "죽음 영역 · 화면 공유를 먼저 켜세요 (빠른 모드)";
        return null;
    }
    /** Fast-lane frames may be judged/learned/acted on only while not paused (frames are still kept while paused). */
    static boolean fastJudgeAllowed(boolean paused,boolean editorOpen,boolean picking){
        return !paused&&!editorOpen&&!picking;
    }
    private PauseRules(){}
}
