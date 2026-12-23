package com.sidnamo.aiagent;

import java.util.Locale;

/**
 * 1.0.18: how long a safety-checked screenshot (the fast gate) keeps allowing stream-driven control.
 * Within {@link #BASE} ms it is always usable. Up to {@link #EXTENDED} ms it stays usable only while
 * fresh screen-share frames keep arriving and no frame-to-frame scene jump or blank frame is seen
 * ({@link #scene}); gradual scrolling away from the checked frame is allowed. Window, payment/other-app and tree checks are unchanged and run
 * separately before every gesture.
 */
final class FastGateRule {
    static final long BASE=2000, EXTENDED=6000;
    /** Longest gap a fast-mode screenshot cycle may take: loop delay plus the slowest accepted frame. */
    static final long MAX_CAPTURE_GAP=CapturePace.FAST_MAX+CapturePace.FRAME_LIMIT;
    enum Verdict { LIVE, NEEDS_FRAME, EXPIRED }
    /** Scene check for one stream frame: OK, BLANK (no contrast / secure), CHANGED (vs gate), ABRUPT (frame-to-frame jump). */
    enum Scene { OK, BLANK, CHANGED, ABRUPT }
    static final float MIN_CONTRAST=.10f;
    /**
     * 1.0.18: within {@link #BASE} the frame must still look like the safety-checked reference (unchanged).
     * After that the scene may drift (scrolling roads, moving background): only a jump between two
     * successive stream frames (ad, popup, menu swap) or a blank/secure frame stops control. previous
     * null falls back to the reference. Payment/other-app/window checks run before every gesture anyway.
     */
    static Scene scene(long age,VisualEncoder.Frame reference,VisualEncoder.Frame previous,VisualEncoder.Frame frame){
        if(frame==null)return Scene.BLANK;
        if(contrast(frame)<MIN_CONTRAST)return Scene.BLANK;
        if(age<=BASE)return FastVision.comparable(reference,frame)?Scene.OK:Scene.CHANGED;
        return FastVision.comparable(previous!=null?previous:reference,frame)?Scene.OK:Scene.ABRUPT;
    }
    /** Luminance range of the lower 3/4 (the part {@link FastVision#comparable} looks at). */
    static float contrast(VisualEncoder.Frame f){
        float lo=1,hi=0;float[] l=f.luminance();
        for(int i=VisualEncoder.PIXELS/4;i<VisualEncoder.PIXELS;i++){lo=Math.min(lo,l[i]);hi=Math.max(hi,l[i]);}
        return hi-lo;
    }
    static String reason(Scene s){
        return switch(s){case BLANK -> "빈/보안 화면";case ABRUPT -> "장면 급변(확인 대기)";case CHANGED -> "화면 바뀜(비교 불가)";default -> "";};
    }
    /** freshFrame: a screen-share frame newer than the feed's freshness limit is available. */
    static Verdict judge(long age,boolean freshFrame){
        if(age<0||age>EXTENDED)return Verdict.EXPIRED;
        if(age<=BASE)return Verdict.LIVE;
        return freshFrame?Verdict.LIVE:Verdict.NEEDS_FRAME;
    }
    /** "안전 확인 대기(마지막 확인 3.2초 전)" or "안전 확인 대기(아직 확인 없음)". */
    static String waiting(long age){
        if(age<0)return "안전 확인 대기(아직 확인 없음)";
        return String.format(Locale.ROOT,"안전 확인 대기(마지막 확인 %.1f초 전)",age/1000.0);
    }
    private FastGateRule(){}
}
