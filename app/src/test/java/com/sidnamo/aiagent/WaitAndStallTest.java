package com.sidnamo.aiagent;

import static org.junit.Assert.*;

import java.time.ZoneOffset;
import org.junit.Test;

/** 1.0.18: waiting is learned, the fast gate does not stall needlessly, and a missing score is not a death. */
public class WaitAndStallTest {
    private static final long T0=1_700_000_000_000L;
    private static RewardModel.Observation score(Integer v){
        return new RewardModel.Observation(v==null?null:new RewardModel.Metric("region",v),false,false,false);
    }

    @Test public void trustedUnchangedScoreIsSteadyEvenAfterAGap(){
        var t=new RewardModel.ProgressTracker();
        assertNull(t.observe(null,score(5)));assertFalse(t.steady());            // baseline of the round
        assertEquals(0.0,t.observe(score(5),score(5)),0);assertTrue(t.steady());
        assertNull(t.observe(score(5),score(null)));assertFalse(t.steady());     // score not visible
        assertNull(t.observe(null,score(5)));assertTrue(t.steady());              // same as before the gap: 0, not dropped
        assertEquals(2.0,t.observe(score(5),score(7)),0);assertFalse(t.steady());
        assertNull(t.observe(score(7),score(6)));assertFalse(t.steady());        // lower: ambiguous, still dropped
        t.interruptEvidence();assertFalse(t.steady());
    }

    @Test public void unchangedScoreBecomesZeroRewardSamples(){
        var c=new FastCredit();var a=Inputs.blank();var b=Inputs.blank();
        c.add(new FastCredit.Step(a,0,3,b,3,100));     // WAIT
        c.add(new FastCredit.Step(a,1,3,b,3,200));
        c.add(new FastCredit.Step(a,0,3,b,3,300));
        assertTrue(c.settle(400,0.0,true,false).isEmpty());
        var out=c.release(300+FastCredit.HOLD);
        assertEquals(3,out.size());
        for(var s:out){assertEquals(0,s.reward(),0);assertFalse(s.terminal());}
        assertEquals(0,out.get(0).step().action());
        // A score that is shown but unreadable still drops the interval (unchanged rule).
        c.add(new FastCredit.Step(a,0,3,b,3,500));
        assertTrue(c.settle(600,null,true,false).isEmpty());assertEquals(0,c.size());
    }

    @Test public void scoreGainAndDeathSharesAreUnchanged(){
        var c=new FastCredit();var a=Inputs.blank();var b=Inputs.blank();
        for(long at=100;at<=300;at+=100)c.add(new FastCredit.Step(a,1,3,b,3,at));
        c.settle(350,3.0,true,false);
        var out=c.drain();
        double total=1+.85+.85*.85;
        assertEquals(3*.85*.85/total,out.get(0).reward(),1e-9);
        assertEquals(3*.85/total,out.get(1).reward(),1e-9);
        assertEquals(3/total,out.get(2).reward(),1e-9);
        // Death after zero-reward (waiting) samples: penalty shares as before, added to the 0 base.
        var d=new FastCredit();
        for(long at=8000;at<=9000;at+=250)d.add(new FastCredit.Step(a,0,3,b,3,at));
        d.settle(9100,0.0,true,false);
        var dead=d.death(9000,9600,-2);
        assertEquals(5,dead.size());
        double sum=0;for(int i=0;i<5;i++)sum+=Math.pow(FastCredit.DECAY,4-i);
        for(int i=0;i<5;i++)assertEquals(-2*Math.pow(FastCredit.DECAY,4-i)/sum,dead.get(i).reward(),1e-9);
        assertTrue(dead.get(4).terminal());
    }

    @Test public void curiosityDoesNotPayGesturesForTheSceneMovingByItself(){
        var moving=Inputs.block(0,0,8,8,1f);      // big change that happens while waiting
        var c=new FastCredit();
        for(long at=100;at<=2000;at+=100)c.add(new FastCredit.Step(Inputs.blank(),0,3,moving,3,at));
        c.add(new FastCredit.Step(Inputs.blank(),1,3,Inputs.block(8,8,16,16,1f),3,2100)); // gesture: same amount of change
        var out=new java.util.ArrayList<>(c.settle(2200,null,false,false)); // the oldest are already past the hold
        out.addAll(c.drain());
        assertEquals(21,out.size());
        for(int i=0;i<20;i++)assertEquals(0,out.get(i).reward(),0);              // WAIT stays the 0 reference
        assertTrue(out.get(20).reward()<=0);                                     // no bonus for background motion
        assertTrue(c.background()>.2);
        // Without background motion a gesture that changes the screen is still rewarded.
        var fresh=new FastCredit();
        fresh.add(new FastCredit.Step(Inputs.blank(),1,3,Inputs.block(8,8,16,16,1f),3,100));
        fresh.settle(200,null,false,false);
        assertTrue(fresh.drain().get(0).reward()>0);
    }

    @Test public void gateLivesLongerOnlyWhileTheStreamKeepsComing(){
        assertEquals(FastGateRule.Verdict.LIVE,FastGateRule.judge(1500,false));
        assertEquals(FastGateRule.Verdict.NEEDS_FRAME,FastGateRule.judge(3000,false));
        assertEquals(FastGateRule.Verdict.LIVE,FastGateRule.judge(3000,true));
        assertEquals(FastGateRule.Verdict.LIVE,FastGateRule.judge(FastGateRule.EXTENDED,true));
        assertEquals(FastGateRule.Verdict.EXPIRED,FastGateRule.judge(FastGateRule.EXTENDED+1,true));
        assertEquals(FastGateRule.Verdict.EXPIRED,FastGateRule.judge(-1,true));
        // A full screenshot cycle in fast mode fits inside the extended gate lifetime.
        assertTrue(FastGateRule.MAX_CAPTURE_GAP<FastGateRule.EXTENDED);
        var p=new CapturePace();
        for(int i=0;i<5;i++){p.failure();p.sample(SceneHints.Genre.UNKNOWN,3500,true,true);}
        assertTrue(p.delay()>FastGateRule.BASE);
        assertEquals(CapturePace.FAST_MAX,p.delay(true));
        assertEquals("안전 확인 대기(마지막 확인 3.2초 전)",FastGateRule.waiting(3200));
        assertEquals("안전 확인 대기(아직 확인 없음)",FastGateRule.waiting(-1));
    }

    @Test public void controlRowShowsWhyAndLogsChanges(){
        var b=new StatusBoard(ZoneOffset.UTC);
        assertEquals("조작: -",b.rows(T0).get(1));
        b.control("안전 확인 대기","안전 확인 대기(마지막 확인 2.1초 전)",T0);
        b.control("안전 확인 대기","안전 확인 대기(마지막 확인 3.2초 전)",T0+1100);
        assertEquals("조작: 조작 멈춤: 안전 확인 대기(마지막 확인 3.2초 전)",b.rows(T0+1100).get(1));
        assertEquals(1,b.events().size());assertEquals("조작 멈춤: 안전 확인 대기",b.events().get(0).text());
        b.control(StatusBoard.RUNNING,null,T0+2000);
        assertEquals("조작: 조작 중",b.rows(T0+2000).get(1));
        assertEquals("조작 재개",b.events().get(0).text());
        b.control("게임 창 접근 대기",null,T0+3000);
        assertEquals("조작: 조작 멈춤: 게임 창 접근 대기",b.rows(T0+3000).get(1));
        assertEquals(3,b.events().size());
    }

    private static final ScoreRegion.Reading FIVE=new ScoreRegion.Reading(ScoreRegion.Kind.VALUE,5);
    private static final ScoreRegion.Reading ZERO=new ScoreRegion.Reading(ScoreRegion.Kind.VALUE,0);
    private static final ScoreRegion.Reading MISSING=ScoreRegion.Reading.MISSING_READING;

    @Test public void blinkingOrCoveredScoreIsNotADeath(){
        var d=new ScoreResetDeath();long t=0;
        for(int i=0;i<20;i++){assertEquals(ScoreResetDeath.Status.NORMAL,d.observe(i%2==0?FIVE:MISSING,t+=500,true));}
        // Two readings, then gone: not read steadily enough this round.
        var e=new ScoreResetDeath();
        e.observe(FIVE,100,true);e.observe(FIVE,200,true);
        for(int i=0;i<6;i++)assertEquals(ScoreResetDeath.Status.NORMAL,e.observe(MISSING,300+i*500,true));
        // A game that never shows a score in the region never dies by "missing".
        var f=new ScoreResetDeath();
        for(int i=0;i<10;i++)assertEquals(ScoreResetDeath.Status.NORMAL,f.observe(MISSING,i*500,true));
    }

    @Test public void missingScoreIsIgnoredWhileADeathRegionIsRegistered(){
        var d=new ScoreResetDeath();
        for(int i=0;i<5;i++)d.observe(FIVE,i*100,false);
        for(int i=0;i<6;i++)assertEquals(ScoreResetDeath.Status.NORMAL,d.observe(MISSING,1000+i*500,false));
        assertTrue(d.armed());
        // A reset to 0 is still a loss.
        assertEquals(ScoreResetDeath.Status.PENDING,d.observe(ZERO,5000,false));
        assertEquals(ScoreResetDeath.Status.CONFIRMED,d.observe(ZERO,5500,false));
    }

    @Test public void steadyScoreThatVanishesIsStillALossWithoutADeathRegion(){
        var d=new ScoreResetDeath();
        for(int i=0;i<ScoreResetDeath.STABLE_READS;i++)d.observe(FIVE,i*100,true);
        assertEquals(ScoreResetDeath.Status.PENDING,d.observe(MISSING,1000,true));
        assertEquals(ScoreResetDeath.Status.PENDING,d.observe(MISSING,1500,true));
        assertEquals(ScoreResetDeath.Status.CONFIRMED,d.observe(MISSING,2000,true));
        assertEquals(1000,d.seen());assertFalse(d.zero());assertEquals(0,d.run());
    }

    /** Horizontal road/grass bands (period 16 rows) scrolled down by shift rows; invert swaps the scene. */
    private static VisualEncoder.Frame bands(int shift,boolean invert){
        int side=VisualEncoder.SIDE;int[] p=new int[VisualEncoder.PIXELS];
        for(int y=0;y<side;y++){boolean light=((y+shift)/8)%2==0^invert;for(int x=0;x<side;x++)p[y*side+x]=Inputs.gray(light?.8f:.2f);}
        return VisualEncoder.frame(p);
    }
    @Test public void scrollingBackgroundKeepsTheExtendedGateButASceneJumpStopsIt(){
        var reference=bands(0,false);
        VisualEncoder.Frame previous=reference;
        // One row per frame for 3 s of frames: drifts far from the reference, never jumps.
        for(int shift=1;shift<=40;shift++){
            var frame=bands(shift,false);long age=FastGateRule.BASE+shift*100L;
            assertEquals("shift "+shift,FastGateRule.Scene.OK,FastGateRule.scene(age,reference,previous,frame));
            previous=frame;
        }
        assertFalse(FastVision.comparable(reference,bands(8,false)));             // old rule would have stopped here
        // Popup/menu swap between two successive frames: stop, with its own reason.
        var jump=FastGateRule.scene(FastGateRule.BASE+500,reference,previous,bands(40,true));
        assertEquals(FastGateRule.Scene.ABRUPT,jump);assertEquals("장면 급변(확인 대기)",FastGateRule.reason(jump));
        // Blank / secure frame: stop.
        int[] gray=Inputs.fill(Inputs.gray(.5f));
        assertEquals(FastGateRule.Scene.BLANK,FastGateRule.scene(FastGateRule.BASE+500,reference,previous,VisualEncoder.frame(gray)));
        // Within BASE the frame is still compared with the safety-checked reference (unchanged rule).
        assertEquals(FastGateRule.Scene.CHANGED,FastGateRule.scene(1000,reference,previous,bands(8,false)));
        assertEquals(FastGateRule.Scene.OK,FastGateRule.scene(1000,reference,null,bands(1,false)));
    }
}
