package com.sidnamo.aiagent;

import org.junit.Test;
import java.util.List;
import static org.junit.Assert.*;

/** 1.0.16: self labelling of unknown glyphs from the score flow (v -> v+1). */
public class DigitSequenceTest {
    static PixelDigits.Segmentation frame(int v){return PixelDigitsTest.scene(String.valueOf(v),v*31L+7);}
    static final List<ScoreRegion.Result> BLIND=List.of(PixelDigitsTest.ocr(null,""),PixelDigitsTest.ocr(null,""));
    /** One frame through the region path: sequence read, decision (OCR blind), accept; returns the decision. */
    static PixelDigits.Decision step(PixelDigits.Sequence q,PixelDigits.Templates t,int shown){
        var d=PixelDigits.decide(BLIND,q.read(frame(shown),t));
        q.accept(d,t);
        return d;
    }
    static Integer value(PixelDigits.Decision d){return d.result().reading().present()?d.result().reading().value():null;}

    @Test public void learnsTheDigitsFromOneUserLabel(){
        var t=new PixelDigits.Templates();
        assertTrue(t.learn(frame(1),"1",true).ok());
        var q=new PixelDigits.Sequence();
        var tracker=new RewardModel.ProgressTracker();RewardModel.Observation prev=null;double reward=0;
        for(int v=1;v<=22;v++){
            var d=step(q,t,v);
            assertEquals("value at "+v,Integer.valueOf(v),value(d));
            if(v>=2&&v<=9)assertEquals(PixelDigits.Method.INFERRED,d.method());
            var obs=new RewardModel.Observation(new RewardModel.Metric("region",v),false,false,false);
            Double r=tracker.observe(prev,obs);if(r!=null&&r>0)reward+=r;
            prev=tracker.metricTrusted()?obs:null;
            // Same display seen again: read from the provisional/confirmed shape, no new guess.
            assertEquals(Integer.valueOf(v),value(step(q,t,v)));
        }
        assertTrue("+1 steps earn the progress reward",reward>0);
        // 0..9 all confirmed: 2..9 reused in 12..19, 0 confirmed by 11 (read without a guess).
        for(int d=0;d<10;d++)assertTrue("digit "+d,t.count(d)>0);
        assertEquals(0,q.pendingCount());
        // A fresh sequence reads with templates only.
        var r=PixelDigits.read(frame(57),t);
        assertEquals(Integer.valueOf(57),r.reading().present()?r.reading().value():null);
    }
    @Test public void wrongGuessIsDroppedWhenTheFlowBreaks(){
        var t=new PixelDigits.Templates();t.learn(frame(1),"1",true);
        var q=new PixelDigits.Sequence();
        step(q,t,1);
        // The score jumped 1 -> 3 between captures: "3" is guessed as 2 (provisional).
        var d=step(q,t,3);
        assertEquals(Integer.valueOf(2),value(d));
        assertEquals(1,q.pendingCount());assertEquals(0,t.count(2)+t.count(3));
        // Next the user-visible score reads 1 again (known glyphs only): not +1 from 2 -> guess dropped.
        step(q,t,1);
        assertEquals(0,q.pendingCount());assertEquals(1,q.droppedCount());
        assertEquals(0,t.count(2)+t.count(3));
    }
    @Test public void ocrDisagreementDropsTheGuess(){
        var t=new PixelDigits.Templates();t.learn(frame(1),"1",true);
        var q=new PixelDigits.Sequence();step(q,t,1);
        var tpl=q.read(frame(3),t);
        assertTrue(tpl.provisional());
        var d=PixelDigits.decide(List.of(PixelDigitsTest.ocr(3,"3"),PixelDigitsTest.ocr(null,"")),tpl);
        assertEquals(ScoreRegion.Reason.MISMATCH,d.result().reason());
        q.accept(d,t);
        assertEquals(0,q.pendingCount());
        // OCR agreeing with a guess confirms it at once.
        var q2=new PixelDigits.Sequence();step(q2,t,1);
        var d2=PixelDigits.decide(List.of(PixelDigitsTest.ocr(2,"2"),PixelDigitsTest.ocr(null,"")),q2.read(frame(2),t));
        assertEquals(PixelDigits.Method.BOTH,d2.method());
        assertEquals(1,q2.accept(d2,t));
        assertEquals(1,t.count(2));
    }
    @Test public void noGuessWithoutAFlowOrWithTwoUnknownShapes(){
        var t=new PixelDigits.Templates();t.learn(frame(1),"1",true);
        var q=new PixelDigits.Sequence();
        // No accepted value yet: nothing is guessed.
        assertFalse(value(step(q,t,2))!=null);
        assertEquals(0,q.pendingCount());
        // Two different unknown shapes (23 after 22 is impossible here; use 1 -> "23" length mismatch and 9 -> "10").
        var q2=new PixelDigits.Sequence();
        var empty=new PixelDigits.Templates();
        // Flow known from OCR (value 22), display 23: two unknown shapes -> no guess.
        var ocr22=PixelDigits.decide(List.of(PixelDigitsTest.ocr(22,"22"),PixelDigitsTest.ocr(null,"")),q2.read(frame(22),empty));
        q2.accept(ocr22,empty);
        assertNull(value(PixelDigits.decide(BLIND,q2.read(frame(23),empty))));
    }
    @Test public void resetRestartsAtZeroAndDoesNotGuessTheSameValue(){
        var t=new PixelDigits.Templates();t.learn(frame(1),"1",true);
        var q=new PixelDigits.Sequence();
        step(q,t,1);
        q.reset();
        assertEquals(Integer.valueOf(0),q.last());
        // "0" right after the reset could be the unchanged 0: not guessed as 1.
        assertNull(value(step(q,t,0)));
        assertEquals(0,q.pendingCount());
        assertEquals(Integer.valueOf(1),value(step(q,t,1)));
    }
    @Test public void carryOverUsesKnownDigits(){
        var t=new PixelDigits.Templates();t.learn(frame(9),"9",true);t.learn(frame(1),"1",true);
        var q=new PixelDigits.Sequence();
        step(q,t,9);
        // 9 -> 10: "1" known, "0" unknown -> guessed as 0 because 10 is v+1.
        var d=step(q,t,10);
        assertEquals(Integer.valueOf(10),value(d));
        // 11 read without a guess confirms the 0.
        assertEquals(Integer.valueOf(11),value(step(q,t,11)));
        assertEquals(1,t.count(0));
    }
}
