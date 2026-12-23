package com.sidnamo.aiagent;

/**
 * Loss without any text: a score that was above zero turns into 0 (two successive observations)
 * or disappears (three successive observations). Ambiguous readings neither confirm nor reset.
 * After a confirmed loss it re-arms only when a positive score is seen again.
 *
 * <p>1.0.18: "the score disappeared" is a loss only when the caller allows it (no registered death
 * region) and only after the score was read {@link #STABLE_READS} times in a row right before it
 * vanished in this round. A score that blinks, is briefly covered, or is not where the region was
 * drawn therefore never becomes a death. A reset to 0 is judged as before.
 */
final class ScoreResetDeath {
    enum Status { NORMAL, PENDING, CONFIRMED }
    static final int ZERO_CONFIRM=2, MISSING_CONFIRM=3, STABLE_READS=3;
    static final long SPAN=8000;
    private boolean armed,allZero,missingEligible;
    private int streak,run;
    private long first,seen;
    private int lastPositive;
    void clear(){armed=false;streak=0;run=0;}
    void disarm(){armed=false;streak=0;run=0;}
    boolean armed(){return armed;}
    /** Successive present readings (value shown) just before now in this round. */
    int run(){return run;}
    /** 1.0.14: time of the first zero/missing observation of the last confirmed loss (death screen first seen). */
    long seen(){return seen;}
    /** Last positive score before the reset (evidence text). */
    int lastPositive(){return lastPositive;}
    /** True when the last confirmed loss was a reset to 0 (false: the score disappeared). */
    boolean zero(){return allZero;}
    Status observe(ScoreRegion.Reading r,long now){return observe(r,now,true);}
    /** missingCounts: the score disappearing may count as a loss (false while a death region is registered). */
    Status observe(ScoreRegion.Reading r,long now,boolean missingCounts){
        if(r==null||r.kind()==ScoreRegion.Kind.AMBIGUOUS){streak=0;run=0;return Status.NORMAL;}
        if(r.present()&&r.value()>0){armed=true;streak=0;run++;lastPositive=(int)Math.min(Integer.MAX_VALUE,r.value());return Status.NORMAL;}
        if(!armed){if(r.present())run++;else run=0;return Status.NORMAL;}
        boolean zero=r.present();
        if(streak==0||now<first||now-first>SPAN){streak=0;first=now;allZero=true;missingEligible=missingCounts&&run>=STABLE_READS;}
        if(zero)run++;else run=0;
        if(!zero&&!(missingEligible&&missingCounts)){streak=0;return Status.NORMAL;}
        streak++;allZero&=zero;
        if(streak>=(allZero?ZERO_CONFIRM:MISSING_CONFIRM)){armed=false;streak=0;run=0;seen=first;return Status.CONFIRMED;}
        return Status.PENDING;
    }
}
