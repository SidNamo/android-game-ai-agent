package com.sidnamo.aiagent;

import static org.junit.Assert.*;

import java.nio.ByteBuffer;
import java.util.Base64;
import org.junit.Test;

/** 1.0.21 per-direction button rewards: storage/compatibility, step reward, human samples excluded. */
public class MarkerRewardTest {
    private static final int[] PIXELS=new int[120*120];
    static{java.util.Arrays.fill(PIXELS,0xff234567);}
    private static final PixelTemplateControls.Frame F=new PixelTemplateControls.Frame(PIXELS,120,120);

    private static MarkerLayout.Marker four(byte[] rewards){
        return new MarkerLayout.Marker(MarkerLayout.Kind.FOUR,.4f,.6f,.10f,MarkerLayout.patch(F,.4f,.6f),
            MarkerLayout.DEFAULT_SIZE,MarkerLayout.DEFAULT_HOLD,MarkerLayout.DEFAULT_GAP,rewards);
    }
    private static MarkerLayout.Marker tap(byte[] rewards){
        return new MarkerLayout.Marker(MarkerLayout.Kind.TAP,.7f,.7f,.10f,MarkerLayout.patch(F,.7f,.7f),
            MarkerLayout.DEFAULT_SIZE,MarkerLayout.DEFAULT_HOLD,MarkerLayout.DEFAULT_GAP,rewards);
    }

    @Test public void rewardsPersistWithoutChangingTheModelIdentity(){
        var plain=new MarkerLayout();
        assertTrue(plain.add(four(null)));assertTrue(plain.add(tap(null)));
        String oldIdentity=plain.identity();
        // Four-way drag: only ↓ (direction 1) at -1.0; tap at -0.3.
        var l=new MarkerLayout();
        assertTrue(l.add(four(new byte[]{0,-10,0,0})));assertTrue(l.add(tap(new byte[]{-3})));
        assertEquals(oldIdentity,l.identity());                    // same model namespace
        var copy=MarkerLayout.decode(l.encode());
        assertEquals(2,copy.count());
        assertArrayEquals(new byte[]{0,-10,0,0},copy.markers().get(0).rewards());
        assertArrayEquals(new byte[]{-3},copy.markers().get(1).rewards());
        assertEquals(oldIdentity,copy.identity());
        assertEquals("1↓ -1 · 2◎ -0.3",copy.rewardLabel());
        assertEquals("없음",plain.rewardLabel());
        // Action slots: 1 ↑, 2 ↓, 3 ←, 4 →, 5 tap.
        assertEquals(0,copy.reward(1),0);assertEquals(-1.0,copy.reward(2),1e-9);assertEquals(0,copy.reward(4),0);
        assertEquals(-.3,copy.reward(5),1e-9);assertEquals(0,copy.reward(6),0);assertEquals(0,copy.reward(0),0);
        // Values are limited to -2.0 .. +2.0 (tenths -20..20).
        var big=four(new byte[]{50,-50,20,-20});
        assertArrayEquals(new byte[]{20,-20,20,-20},big.rewards());
        assertEquals("+2",MarkerLayout.value(20));assertEquals("+0.5",MarkerLayout.value(5));assertEquals("-1.5",MarkerLayout.value(-15));assertEquals("0",MarkerLayout.value(0));
    }

    @Test public void oldSavesReadAsZeroAndNoRewardsKeepTheOldFormat(){
        var l=new MarkerLayout();
        assertTrue(l.add(four(null)));assertTrue(l.add(tap(new byte[]{0})));
        String data=l.encode();
        assertEquals(1,ByteBuffer.wrap(Base64.getDecoder().decode(data)).getInt());   // unchanged legacy format
        var back=MarkerLayout.decode(data);
        assertEquals(2,back.count());
        assertArrayEquals(new byte[4],back.markers().get(0).rewards());
        assertArrayEquals(new byte[1],back.markers().get(1).rewards());
        // Version 2 (custom size) without rewards stays version 2.
        var custom=new MarkerLayout();
        assertTrue(custom.add(new MarkerLayout.Marker(MarkerLayout.Kind.HOLD,.5f,.5f,.1f,MarkerLayout.patch(F,.5f,.5f),50,600,50)));
        assertEquals(2,ByteBuffer.wrap(Base64.getDecoder().decode(custom.encode())).getInt());
        assertEquals(1,MarkerLayout.decode(custom.encode()).count());
        // Rewards use version 3; a damaged or out-of-range save loads nothing.
        var r=new MarkerLayout();assertTrue(r.add(tap(new byte[]{7})));
        byte[] raw=Base64.getDecoder().decode(r.encode());
        assertEquals(3,ByteBuffer.wrap(raw).getInt());
        byte[] bad=raw.clone();bad[bad.length-1]=99;
        assertEquals(0,MarkerLayout.decode(Base64.getEncoder().encodeToString(bad)).count());
        byte[] cut=java.util.Arrays.copyOf(raw,raw.length-1);
        assertEquals(0,MarkerLayout.decode(Base64.getEncoder().encodeToString(cut)).count());
        byte[] extra=java.util.Arrays.copyOf(raw,raw.length+1);
        assertEquals(0,MarkerLayout.decode(Base64.getEncoder().encodeToString(extra)).count());
        // A full 29-slot layout with rewards still fits the stored size limit.
        var full=new MarkerLayout();
        for(int i=0;i<3;i++)assertTrue(full.add(new MarkerLayout.Marker(MarkerLayout.Kind.EIGHT,.4f,.6f,.10f,MarkerLayout.patch(F,.4f,.6f),50,600,60,new byte[]{1,2,3,4,5,6,7,8})));
        for(int i=0;i<5;i++)assertTrue(full.add(tap(new byte[]{-20})));
        assertEquals(29,full.slots());
        assertTrue(full.encode().length()<=4096);
        assertEquals(29,MarkerLayout.decode(full.encode()).slots());
        assertEquals(-2.0,MarkerLayout.decode(full.encode()).reward(29),1e-9);
    }

    @Test public void stepRewardAddsTheButtonValueForAiOnly(){
        var l=new MarkerLayout();
        assertTrue(l.add(four(new byte[]{0,-10,0,0})));
        // Score up +1 on ↓ gives 0; death -2 on ↓ gives -3; other directions unchanged.
        assertEquals(0,MarkerLayout.stepReward(1,l,2,false),1e-9);
        assertEquals(-3,MarkerLayout.stepReward(-2,l,2,false),1e-9);
        assertEquals(1,MarkerLayout.stepReward(1,l,1,false),1e-9);
        assertEquals(-1,MarkerLayout.stepReward(0,l,2,false),1e-9);
        // Human demonstrations/imitation samples never get it.
        assertEquals(1,MarkerLayout.stepReward(1,l,2,true),1e-9);
        assertEquals(.5,MarkerLayout.stepReward(.5,null,2,false),1e-9);
        // FastCredit sample (AI step) reward + button value, as enqueued for training.
        var credit=new FastCredit();
        var s=Inputs.blank();var n=Inputs.blank();
        credit.add(new FastCredit.Step(s,2,0b111,n,0b111,100));
        var out=credit.settle(200,1.0,true,false);
        assertTrue(out.isEmpty());                                  // held
        var released=credit.release(200+FastCredit.HOLD);
        assertEquals(1,released.size());
        assertEquals(0,MarkerLayout.stepReward(released.get(0).reward(),l,released.get(0).step().action(),false),1e-9);
    }
}
