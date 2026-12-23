package com.sidnamo.aiagent;

import static org.junit.Assert.*;

import org.junit.Test;

/** 1.0.21 per-game reward settings: defaults give exactly the old rewards; scaling, death, wait, buttons. */
public class RewardSettingsTest {
    private static RewardModel.Observation score(int v){return new RewardModel.Observation(new RewardModel.Metric("score",v),false,false,false);}
    private static final RewardModel.Observation LOST=new RewardModel.Observation(null,true,false,false);
    private static final RewardModel.Observation LOST_SCORE=new RewardModel.Observation(new RewardModel.Metric("score",3),true,false,false);
    private static final RewardModel.Observation WON=new RewardModel.Observation(new RewardModel.Metric("score",9),false,true,false);

    @Test public void defaultsReproduceTheOldRewardsExactly(){
        var d=RewardSettings.DEFAULT;
        assertTrue(d.defaults());
        assertEquals(1.0,d.scorePerPoint(),0);assertEquals(-2.0,d.deathPenalty(),0);assertEquals(0.0,d.waitReward(),0);
        // RewardModel.reward for gains, caps, losses, wins and unknowns.
        var cases=new RewardModel.Observation[][]{{score(0),score(1)},{score(3),score(3)},{score(0),score(12)},{score(5),score(2)},
            {score(4),LOST_SCORE},{score(4),LOST},{score(4),WON},{null,score(1)},{score(1),null}};
        for(var c:cases){
            Double raw=RewardModel.reward(c[0],c[1]);
            assertEquals(raw,d.observed(raw,c[1]));
        }
        // ProgressTracker sequence (gain, steady, OCR jump, terminal).
        var a=new RewardModel.ProgressTracker();var b=new RewardModel.ProgressTracker();
        RewardModel.Observation prev=null;
        for(var o:new RewardModel.Observation[]{score(0),score(1),score(1),score(3),score(900),score(4),LOST_SCORE}){
            Double raw=a.observe(prev,o),viaSettings=d.observed(b.observe(prev,o),o);
            assertEquals(raw,viaSettings);prev=o;
        }
        // Terminal text rewards.
        assertEquals(TapLearning.terminalReward(LOST),d.observed(TapLearning.terminalReward(LOST),LOST));
        assertEquals(Double.valueOf(5.0),d.observed(TapLearning.terminalReward(WON),WON));
        assertNull(d.observed(null,LOST));
        // Steps: wait 0 and no buttons change nothing.
        var markers=new MarkerLayout();
        for(int a2=0;a2<NeuralPolicy.ACTIONS;a2++){
            assertEquals(.37,d.step(.37,a2,false,null),0);
            assertEquals(.37,d.step(.37,a2,false,markers),0);
            assertEquals(-2.0,d.step(-2.0,a2,true,markers),0);
        }
        assertEquals(RewardSettings.DEFAULT,RewardSettings.decode(null));
        assertEquals(RewardSettings.DEFAULT,RewardSettings.decode("x,y"));
        assertEquals("점수 +1.0/점 · 죽음 -2.0 · 대기 0.0 · 버튼 없음",d.label(null));
    }

    @Test public void scoreScalesTheCappedGainAndDeathAppliesToEveryLoss(){
        var s=new RewardSettings(15,-35,-3);   // +1.5/point, death -3.5, wait -0.3
        assertEquals(1.5,s.observed(RewardModel.reward(score(0),score(1)),score(1)),1e-9);
        assertEquals(7.5,s.observed(RewardModel.reward(score(0),score(12)),score(12)),1e-9);   // cap 5 x 1.5
        assertEquals(0.0,s.observed(0.0,score(3)),0);                                          // steady stays 0
        assertEquals(-3.5,s.observed(RewardModel.reward(score(4),LOST_SCORE),LOST_SCORE),1e-9);
        assertEquals(-3.5,s.observed(TapLearning.terminalReward(LOST),LOST),1e-9);             // result text
        assertEquals(-3.5,s.deathPenalty(),1e-9);                                              // death region / score reset
        assertEquals(5.0,s.observed(TapLearning.terminalReward(WON),WON),0);                   // win unchanged
        assertNull(s.observed(RewardModel.reward(score(5),score(2)),score(2)));               // never invented
        var zero=new RewardSettings(0,0,0);
        assertEquals(0.0,zero.observed(3.0,score(3)),0);assertEquals(0.0,zero.observed(-2.0,LOST),0);
    }

    @Test public void waitAndButtonRewardsGoOnAiStepsOnly(){
        var s=new RewardSettings(10,-20,-3);
        var l=new MarkerLayout();
        int[] p=new int[120*120];java.util.Arrays.fill(p,0xff234567);
        var f=new PixelTemplateControls.Frame(p,120,120);
        assertTrue(l.add(new MarkerLayout.Marker(MarkerLayout.Kind.FOUR,.4f,.6f,.10f,MarkerLayout.patch(f,.4f,.6f),
            MarkerLayout.DEFAULT_SIZE,MarkerLayout.DEFAULT_HOLD,MarkerLayout.DEFAULT_GAP,new byte[]{0,-3,0,0})));
        assertEquals(-.3,s.step(0,0,false,l),1e-9);         // WAIT
        assertEquals(.7,s.step(1,0,false,null),1e-9);
        assertEquals(-.3,s.step(0,2,false,l),1e-9);         // button ↓
        assertEquals(1.0,s.step(1,1,false,l),1e-9);         // button ↑ (0)
        assertEquals(1.0,s.step(1,2,false,null),1e-9);      // not marker mode
        assertEquals(1.0,s.step(1,0,true,l),0);             // human demonstrations unchanged
        assertEquals(1.0,s.step(1,2,true,l),0);
        assertEquals("점수 +1.0/점 · 죽음 -2.0 · 대기 -0.3 · 버튼 1↓ -0.3",s.label(l));
    }

    @Test public void savedValuesRoundTripAndAreClamped(){
        var s=new RewardSettings(25,-50,10);
        assertEquals(s,RewardSettings.decode(s.encode()));
        var c=new RewardSettings(99,5,-40);
        assertEquals(30,c.score());assertEquals(0,c.death());assertEquals(-10,c.waiting());
        assertEquals(new RewardSettings(30,-50,10),RewardSettings.decode("40,-90,11"));
        assertEquals("+0.5",RewardSettings.tenths(5));assertEquals("-2.0",RewardSettings.tenths(-20));assertEquals("0.0",RewardSettings.tenths(0));
        // Button rewards edited from the settings screen keep the markers (and the model identity).
        var l=new MarkerLayout();
        int[] p=new int[120*120];java.util.Arrays.fill(p,0xff234567);
        var f=new PixelTemplateControls.Frame(p,120,120);
        assertTrue(l.add(new MarkerLayout.Marker(MarkerLayout.Kind.VERTICAL,.4f,.6f,.10f,MarkerLayout.patch(f,.4f,.6f))));
        var edited=l.withRewards(java.util.List.of(new byte[]{0,-10}));
        assertEquals(l.identity(),edited.identity());
        assertEquals(-1.0,MarkerLayout.decode(edited.encode()).reward(2),1e-9);
        assertEquals(0,l.reward(2),0);
    }
}
