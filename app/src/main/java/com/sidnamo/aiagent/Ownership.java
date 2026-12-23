package com.sidnamo.aiagent;

/** Human-priority ownership. On external games only observed input is known. */
final class Ownership {
    static final long QUIET_MS=3500;
    private long humanAt;
    private boolean manual;
    /** 1.0.23 "직접 플레이(시연)": the AI never operates, only learns from the human's play. */
    private boolean demo;
    Ownership(long now){humanAt=now;}
    void human(long now){humanAt=now;}
    void manual(boolean value,long now){manual=value;humanAt=now;}
    boolean manual(){return manual;}
    void demo(boolean value,long now){demo=value;humanAt=now;}
    boolean demo(){return demo;}
    long humanAt(){return humanAt;}
    boolean ready(long now){return !manual&&!demo&&now-humanAt>=QUIET_MS;}
}