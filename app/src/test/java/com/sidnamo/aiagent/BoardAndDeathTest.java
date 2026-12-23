package com.sidnamo.aiagent;

import static org.junit.Assert.*;

import java.time.ZoneOffset;
import java.util.List;
import org.junit.Test;

/** 1.0.14: fixed status board, death-moment estimate and where the loss penalty goes. */
public class BoardAndDeathTest {
    private static final long T0=1_700_000_000_000L; // 2023-11-14 22:13:20 UTC

    @Test public void boardRowsKeepTheirOrderAndMomentaryMessagesBecomeEvents(){
        var b=new StatusBoard(ZoneOffset.UTC);
        var rows=b.rows(T0);
        assertEquals(14+StatusBoard.EVENTS,rows.size());
        for(int i=0;i<StatusBoard.ROWS.size();i++)assertTrue(rows.get(i),rows.get(i).startsWith(StatusBoard.ROWS.get(i)+":"));
        b.post("고속 조작 중 · 화면/아이콘",T0);
        b.post("화면 처리 지연 · 2600ms",T0+1000);           // momentary: must not replace 상태
        rows=b.rows(T0+1000);
        assertEquals("상태: 고속 조작 중 · 화면/아이콘",rows.get(0));
        assertEquals(" 22:13:21 화면 처리 지연 · 2600ms",rows.get(14));
        b.speedFast("12.0Hz",345,6);b.score("[지정 영역] 17",17);
        b.loss(T0+2000,"죽음 영역 일치 0.02 (기준 0.05, 고속)");
        b.reward(1.5,T0+1500);b.reward(-2,T0+2000);
        b.deathDelay("자동 0.80s (죽음 3회 중앙값)");b.grid("켜짐 · 고속");
        rows=b.rows(T0+3000);
        // Same rows in the same order, only values changed.
        for(int i=0;i<StatusBoard.ROWS.size();i++)assertTrue(rows.get(i).startsWith(StatusBoard.ROWS.get(i)+":"));
        assertEquals("속도·학습: 고속 12.0Hz · 모델 학습 345회 · 시범 6 | 기본 -",rows.get(2));
        assertEquals("점수: [지정 영역] 17",rows.get(3));
        assertEquals("패배: 1회 · 마지막 22:13:22 · 근거 죽음 영역 일치 0.02 (기준 0.05, 고속)",rows.get(4));
        assertEquals("보상: 마지막 -2.00 (22:13:22) · 최근 1분 +합 1.50 · -합 -2.00",rows.get(5));
        assertEquals("죽음 연출: 자동 0.80s (죽음 3회 중앙값)",rows.get(6));
        assertEquals("그리드: 켜짐 · 고속",rows.get(7));
        assertEquals("학습 범위: 전체",rows.get(8));
        assertEquals("보상 설정: 점수 +1.0/점 · 죽음 -2.0 · 대기 0.0 · 버튼 없음",rows.get(9));
        assertEquals("경험 저장: -",rows.get(10));
        assertEquals("발열: 정상",rows.get(11));
        assertEquals("판: 판 0 · 기록 없음",rows.get(12));
        assertEquals("최근 이벤트:",rows.get(13));
        assertTrue(rows.get(14).contains("패배 1"));                         // newest first
        assertEquals("패배 1 · 점수 17 · 학습 345",b.collapsed());
        // Rewards older than one minute leave the sums.
        assertTrue(b.rows(T0+62_000).get(5).endsWith("+합 0.00 · -합 -2.00"));
        assertTrue(b.rows(T0+63_000).get(5).endsWith("+합 0.00 · -합 0.00"));
    }
    @Test public void fastAndBaseLearningCountsDoNotOverwriteEachOther(){
        var b=new StatusBoard(ZoneOffset.UTC);
        assertEquals("속도·학습: 고속 - | 기본 -",b.rows(T0).get(2));
        b.speedFast("12.0Hz",4123,6);b.speedBase("화면 처리 80ms",312,2);
        b.speedFast("11.5Hz",4124,6);b.speedBase("화면 처리 90ms",313,2); // both paths alternate
        assertEquals("속도·학습: 고속 11.5Hz · 모델 학습 4,124회 · 시범 6 | 기본 화면 처리 90ms · 모델 학습 313회 · 시범 2",b.rows(T0).get(2));
        assertEquals("패배 0 · 점수 - · 학습 4124",b.collapsed());
        b.fastOn(false);                                                  // screen share off: last value kept
        assertEquals("속도·학습: 고속 11.5Hz · 모델 학습 4,124회 · 시범 6 (꺼짐) | 기본 화면 처리 90ms · 모델 학습 313회 · 시범 2",b.rows(T0).get(2));
        assertEquals("패배 0 · 점수 - · 학습 313",b.collapsed());
    }
    @Test public void boardKeepsOnlyTheLastFiveEventsAndMergesRepeats(){
        var b=new StatusBoard(ZoneOffset.UTC);
        for(int i=0;i<8;i++)b.event("오류 "+i,T0+i*1000);
        var e=b.events();
        assertEquals(5,e.size());assertEquals("오류 7",e.get(0).text());assertEquals("오류 3",e.get(4).text());
        b.event("오류 7",T0+9000);b.event("오류 7",T0+9500);
        assertEquals(5,b.events().size());assertEquals(3,b.events().get(0).count());
        assertTrue(b.rows(T0+9500).get(14).endsWith("오류 7 (x3)"));
        assertTrue(StatusBoard.momentary("OCR 인식 오류 · 재시도"));
        assertTrue(StatusBoard.momentary("점수 영역 저장 · 자동 학습 재개"));
        assertFalse(StatusBoard.momentary("고속 조작 중 · 지정 마커"));
        assertFalse(StatusBoard.momentary("결과 화면 · 재시작 버튼 확인 중"));
        b.reset();assertEquals("패배 0 · 점수 - · 학습 -",b.collapsed());assertEquals(5,b.events().size()); // events survive a new session
    }

    private static void play(DeathTiming t,long from,long to,float change){for(long at=from;at<=to;at+=100)t.step(at,change);}
    @Test public void deathMomentFromScreenResponse(){
        var t=new DeathTiming();
        // Responsive play until 9.2s, then the game stops reacting; death screen first seen at 10.0s.
        play(t,1000,9200,.05f);play(t,9300,10000,.004f);
        var e=t.estimate(10_000);
        assertEquals(DeathTiming.Basis.RESPONSE,e.basis());assertEquals(9200,e.deathAt());assertEquals(800,e.cueDelay());
        assertEquals(List.of(800L),t.samples());
        // No response cue (static screen): fall back to the moment the death screen was seen.
        var s=new DeathTiming();play(s,1000,10000,0);
        assertEquals(DeathTiming.Basis.NONE,s.estimate(10_000).basis());assertEquals(10_000,s.last().deathAt());
        // A cue needs at least two quiet steps that reach the death screen.
        var one=new DeathTiming();play(one,1000,9900,.05f);one.step(10_000,.001f);
        assertEquals(-1,one.responseCue(10_000));
    }
    @Test public void learnedMedianManualOverrideAndScoreBound(){
        var t=new DeathTiming();
        long[] delays={700,900,800};
        long seen=10_000;
        for(long d:delays){play(t,seen-9000,seen-d,.05f);play(t,seen-d+100,seen,.003f);t.estimate(seen);seen+=20_000;}
        assertEquals(3,t.sampleCount());assertEquals(800,t.learned());
        // With 3 samples the median is used even when this death has no cue.
        play(t,seen-9000,seen,.05f);
        var e=t.estimate(seen);assertEquals(DeathTiming.Basis.LEARNED,e.basis());assertEquals(seen-800,e.deathAt());
        assertTrue(t.label().startsWith("자동 0.80s (죽음 3회 중앙값)"));
        // The player was alive when the score went up: never place the death before that.
        seen+=20_000;play(t,seen-9000,seen,.05f);t.scoreUp(seen-300);
        e=t.estimate(seen);assertEquals(seen-300,e.deathAt());assertTrue(e.scoreBound());
        // Manual delay overrides everything and survives encode/decode.
        t.manual(1200);seen+=20_000;
        assertEquals(seen-1200,t.estimate(seen).deathAt());
        var back=DeathTiming.decode(t.encode());
        assertEquals(1200,back.manual());assertEquals(t.samples(),back.samples());
        assertTrue(back.label().startsWith("수동 1.20s"));
        assertEquals(0,DeathTiming.decode("garbage;s=x").sampleCount());
        t.manual(-1);assertEquals(-1,DeathTiming.decode(t.encode()).manual());
        assertTrue(new DeathTiming().label().startsWith("표본 없음"));
    }
    @Test public void lossPenaltyGoesToActionsJustBeforeTheDeathMoment(){
        var c=new FastCredit();var a=Inputs.blank();var b=Inputs.blank();
        // Actions every 200ms from 7.0s to 10.0s. Score observation at 8.5s settles (and holds) the early ones.
        for(long at=7000;at<=10_000;at+=200)c.add(new FastCredit.Step(a,1,3,b,3,at));
        assertTrue(c.settle(8500,1.0,true,false).isEmpty());
        // Death estimated at 9.0s, death screen first seen at 9.8s (animation 0.8s), confirmed at 10.0s.
        var out=c.death(9000,9800,-2.0);
        assertEquals(16,out.size());
        double penalty=0,after=0,sum=0;int terminals=0;FastCredit.Sample last=null;
        for(var s:out){
            sum+=s.reward();
            if(s.terminal()){terminals++;last=s;}
            if(s.step().endedAt()>9000+FastCredit.TOLERANCE)after+=s.reward();
        }
        assertEquals(1,terminals);assertEquals(9000,last.step().endedAt());
        assertEquals(0,after,1e-9);                                   // actions during the animation: kept, no penalty
        assertEquals(1.0-2.0,sum,1e-9);                               // score reward kept, full -2 distributed
        // The penalty is concentrated: the last action before the death moment gets the largest share.
        for(var s:out)assertTrue(last.reward()<=s.reward());
        assertTrue(last.reward()<-.5);
        assertEquals(0,c.size());
        // No action before the death moment: the first one after it takes the penalty.
        var d=new FastCredit();d.add(new FastCredit.Step(a,1,3,b,3,9500));
        var only=d.death(9000,9800,-2.0);assertEquals(1,only.size());assertTrue(only.get(0).terminal());assertEquals(-2,only.get(0).reward(),1e-9);
        // Old held samples outside the window are released unchanged.
        var e=new FastCredit();e.add(new FastCredit.Step(a,1,3,b,3,1000));e.settle(1100,2.0,true,false);e.add(new FastCredit.Step(a,1,3,b,3,8900));
        var r=e.death(9000,9500,-2.0);assertEquals(2,r.size());assertEquals(2.0,r.get(0).reward(),1e-9);assertFalse(r.get(0).terminal());
        assertEquals(-2,r.get(1).reward(),1e-9);assertTrue(r.get(1).terminal());
    }
    @Test public void penaltySharesDecayBackwardsFromTheDeathMoment(){
        var c=new FastCredit();var a=Inputs.blank();var b=Inputs.blank();
        for(long at=8000;at<=9000;at+=250)c.add(new FastCredit.Step(a,1,3,b,3,at)); // 8000..9000: 5 steps, all in [deathAt-PRE, deathAt]
        var out=c.death(9000,9600,-2.0);
        assertEquals(5,out.size());
        double total=0;for(int k=0;k<5;k++)total+=Math.pow(FastCredit.DECAY,k);
        for(int i=0;i<5;i++)assertEquals(-2*Math.pow(FastCredit.DECAY,4-i)/total,out.get(i).reward(),1e-9);
        assertTrue(out.get(4).reward()<out.get(3).reward());
    }
    @Test public void scoreResetAndRegionWatchRememberWhenTheDeathScreenWasFirstSeen(){
        var d=new ScoreResetDeath();
        var five=new ScoreRegion.Reading(ScoreRegion.Kind.VALUE,5);
        var zero=new ScoreRegion.Reading(ScoreRegion.Kind.VALUE,0);
        d.observe(five,1000);
        assertEquals(ScoreResetDeath.Status.PENDING,d.observe(zero,2000));
        assertEquals(ScoreResetDeath.Status.CONFIRMED,d.observe(zero,2700));
        assertEquals(2000,d.seen());assertEquals(5,d.lastPositive());assertTrue(d.zero());
        var w=new DeathRegion.Watch();
        assertEquals(DeathRegion.Watch.Status.PENDING,w.observe(true,5000,DeathRegion.GRID_GAP));
        assertEquals(DeathRegion.Watch.Status.CONFIRMED,w.observe(true,5200,DeathRegion.GRID_GAP));
        assertEquals(5000,w.seen());
    }
}
