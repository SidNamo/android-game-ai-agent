package com.sidnamo.aiagent;

import static org.junit.Assert.*;

import java.time.ZoneOffset;
import java.util.Collections;
import java.util.HashMap;
import java.util.Random;
import org.junit.Test;

/** 1.0.23 training batch setting: saved value and default, heat reduction, mean (not summed) updates. */
public class TrainingBatchTest {
    private static final class MapPrefs implements TrainingBatch.Prefs {
        final HashMap<String,Integer> map=new HashMap<>();
        @Override public int getInt(String key,int fallback){return map.getOrDefault(key,fallback);}
        @Override public void putInt(String key,int value){map.put(key,value);}
    }

    @Test public void settingDefaultsTo32AndSavesOnlyOfferedSizes(){
        var p=new MapPrefs();
        assertEquals(32,TrainingBatch.load(p));                     // never set
        assertEquals(64,TrainingBatch.save(p,64));
        assertEquals(64,TrainingBatch.load(p));
        assertEquals(Integer.valueOf(64),p.map.get(TrainingBatch.PREF));
        for(int size:new int[]{4,8,16,32})assertEquals(size,TrainingBatch.load(withSaved(size)));
        assertEquals(32,TrainingBatch.save(p,7));                    // not offered → default
        p.map.put(TrainingBatch.PREF,1000);
        assertEquals(32,TrainingBatch.load(p));                     // damaged preference → default
        assertEquals(3,TrainingBatch.index(32));
        assertEquals(0,TrainingBatch.index(4));
    }
    private static MapPrefs withSaved(int size){var p=new MapPrefs();TrainingBatch.save(p,size);return p;}

    @Test public void heatHalvesTheBatchDownToFourAndCoolingRestoresIt(){
        assertEquals(32,TrainingBatch.effective(32,0));
        assertEquals(32,TrainingBatch.effective(32,1));              // LIGHT: unchanged
        assertEquals(16,TrainingBatch.effective(32,2));              // MODERATE
        assertEquals(16,TrainingBatch.effective(32,3));              // SEVERE (learning is held anyway)
        assertEquals(32,TrainingBatch.effective(64,2));
        assertEquals(4,TrainingBatch.effective(8,2));
        assertEquals(4,TrainingBatch.effective(4,2));               // never below 4
        assertFalse(TrainingBatch.reduced(4,2));
        assertTrue(TrainingBatch.reduced(32,2));
        assertEquals("발열: 학습 배치 32 → 16",TrainingBatch.event(32,16));
        assertEquals("온도 회복: 학습 배치 16 → 32",TrainingBatch.event(16,32));
        assertNull(TrainingBatch.event(32,32));
        assertNull(TrainingBatch.event(0,32));                       // first update of a session: no event
    }

    @Test public void boardShowsBatchAndUpdateTime(){
        assertEquals("배치 32 · 1회 41ms",TrainingBatch.label(32,32,41));
        assertEquals("배치 16 (발열 축소, 설정 32) · 1회 30ms",TrainingBatch.label(32,16,30));
        assertEquals("배치 32 · 1회 -",TrainingBatch.label(32,32,-1));
        var b=new StatusBoard(ZoneOffset.UTC);
        b.speedFast("12.0Hz",345,6);b.batchFast(TrainingBatch.label(32,32,41));
        assertEquals("속도·학습: 고속 12.0Hz · 모델 학습 345회 · 배치 32 · 1회 41ms · 시범 6 | 기본 -",b.rows(0).get(2));
    }

    private static FineEncoder.Input input(int seed){
        int[] px=new int[FineEncoder.PIXELS];
        Random r=new Random(seed);
        for(int i=0;i<px.length;i++)px[i]=0xff000000|r.nextInt(0xffffff);
        return FineEncoder.input(FineEncoder.frame(px),null,null);
    }

    @Test public void sameDataGivesTheSameUpdateWhateverTheBatchSize(){
        var t=new ConvPolicy.Transition(input(1),3,2f,input(2),false,0b1111,.95f);
        var base=new ConvPolicy(new Random(5));
        float[] before=base.values(t.state());
        float[] after1=null;double norm1=0;
        for(int size:TrainingBatch.OPTIONS){
            ConvPolicy p=base.copyForTraining(9);
            p.trainOn(Collections.nCopies(size,t));
            float[] after=p.values(t.state());
            if(after1==null){after1=after;norm1=p.lastGradNorm();continue;}
            // mean gradient: 64 copies of one experience move the model exactly like one copy, not 64 times as far
            assertEquals(norm1,p.lastGradNorm(),norm1*1e-4);
            for(int a=0;a<after.length;a++)assertEquals(after1[a],after[a],1e-4f);
        }
        assertTrue(norm1>0);
        boolean moved=false;
        for(int a=0;a<before.length;a++)moved|=Math.abs(before[a]-after1[a])>1e-6f;
        assertTrue(moved);
    }

    @Test public void batchSettingControlsExperiencesPerUpdateAndKeepsTheModel(){
        var p=new ConvPolicy(new Random(3));
        assertEquals(ConvPolicy.BATCH,p.batch());                     // base lane / benchmarks: unchanged default
        p.batch(32);
        var c=p.copyForTraining(1);
        assertEquals(32,c.batch());
        assertArrayEquals(p.values(input(4)),c.values(input(4)),0f); // changing the batch never retrains
        for(int i=0;i<40;i++){
            var t=new ConvPolicy.Transition(input(10+i),i%4,i%3-1,input(11+i),i%10==9,0b1111,.95f);
            c.learnDiscounted(t.state(),t.action(),t.reward(),t.next(),t.terminal(),t.mask(),t.discount());
        }
        assertEquals(40,c.updates());
        assertTrue(c.lastUpdateMs()>=0);
        c.batch(1000);assertEquals(64,c.batch());
        c.batch(0);assertEquals(1,c.batch());
        assertEquals(3,ExperienceRules.slots(4));
        assertEquals(31,ExperienceRules.slots(32));
        // the 1.0.21 recent/old/important ratio is kept at the larger size
        assertArrayEquals(new int[]{15,8,8},ExperienceRules.batch(ExperienceRules.slots(32),384,10_000,500));
        assertArrayEquals(new int[]{15,16,0},ExperienceRules.batch(ExperienceRules.slots(32),384,10_000,0));
    }
}
