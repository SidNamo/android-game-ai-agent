package com.sidnamo.aiagent;

import static org.junit.Assert.*;

import java.io.File;
import java.io.RandomAccessFile;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

/** 1.0.21 disk experience store: capacity rules, deletion order, damaged segments, batch mix. */
public class ExperienceStoreTest {
    @Rule public TemporaryFolder tmp=new TemporaryFolder();
    private static final long GB=ExperienceRules.GB;
    private static final int REC=ExperienceRules.recordBytes(FineEncoder.EXTRAS);

    @Before public void roomy(){ExperienceStore.usableOverride=1000*GB;}
    @After public void reset(){ExperienceStore.usableOverride=-1;}

    private static FineEncoder.Input input(int seed,boolean withPrevious){
        int[] px=new int[FineEncoder.PIXELS];
        Random r=new Random(seed);
        for(int i=0;i<px.length;i++)px[i]=0xff000000|r.nextInt(0xffffff);
        var cur=FineEncoder.frame(px);
        FineEncoder.Frame prev=null;
        if(withPrevious){for(int i=0;i<px.length;i++)px[i]^=0x00101010;prev=FineEncoder.frame(px);}
        return FineEncoder.input(cur,prev,null);
    }
    private static ConvPolicy.Transition step(int seed,float reward,boolean terminal){
        return new ConvPolicy.Transition(input(seed,true),seed%5,reward,input(seed+1,seed%2==0),terminal,0b11111,.95f);
    }

    @Test public void capacityBecomesRecordCount(){
        assertEquals(32+16+4*3*4096,REC);
        assertEquals(49200,REC);
        assertEquals(218240,ExperienceRules.records(10*GB,FineEncoder.EXTRAS));   // 10GB default
        assertEquals(109120,ExperienceRules.records(5*GB,FineEncoder.EXTRAS));
        assertEquals(0,ExperienceRules.records(-1,FineEncoder.EXTRAS));
        assertEquals(1364,ExperienceRules.segmentRecords(FineEncoder.EXTRAS));     // ~64MB segments
        assertTrue(1364L*REC<=64L<<20);
        assertEquals(10*GB,ExperienceRules.bytesOf(10));
        assertEquals(1*GB,ExperienceRules.bytesOf(0));
        assertEquals(50*GB,ExperienceRules.bytesOf(99));
        // Device space: keep 1GB free; what is already stored counts as room.
        assertEquals(10*GB,ExperienceRules.effectiveLimit(10*GB,0,100*GB));
        assertEquals(3*GB,ExperienceRules.effectiveLimit(10*GB,0,4*GB));
        assertEquals(5*GB,ExperienceRules.effectiveLimit(10*GB,2*GB,4*GB));
        assertEquals(0,ExperienceRules.effectiveLimit(10*GB,0,GB/2));
        assertTrue(ExperienceRules.important(-2,false));
        assertTrue(ExperienceRules.important(0,true));
        assertTrue(ExperienceRules.important(1,false));
        assertFalse(ExperienceRules.important(.12f,false));   // curiosity is not important
        assertFalse(ExperienceRules.important(-.025f,false));
    }

    private static ExperienceRules.Segment seg(String name,boolean imp,long age){return new ExperienceRules.Segment(name,imp,GB,age);}
    private static List<String> names(List<ExperienceRules.Segment> s){var out=new ArrayList<String>();for(var x:s)out.add(x.name());return out;}

    @Test public void shrinkingDeletesOldNormalFirstAndKeepsImportantReserve(){
        // 10GB full: 8 normal + 2 important (the reserve of a 10GB limit is 2GB). Shrink to 5GB.
        var all=new ArrayList<ExperienceRules.Segment>();
        for(int i=0;i<8;i++)all.add(seg("n"+i,false,10+i));
        all.add(seg("i0",true,1));all.add(seg("i1",true,15));
        assertTrue(ExperienceRules.evict(all,10*GB).isEmpty());
        // 5GB: reserve 1GB, so the oldest important (older than every normal) goes first, then old normal ones.
        assertEquals(List.of("i0","n0","n1","n2","n3"),names(ExperienceRules.evict(all,5*GB)));
        // 3GB: reserve 0.6GB, so the remaining important segment competes by age (n5 is not newer than i1).
        assertEquals(List.of("i0","n0","n1","n2","n3","n4","n5"),names(ExperienceRules.evict(all,3*GB)));
        // Important inside the reserve are never deleted while normal ones remain.
        var inside=new ArrayList<ExperienceRules.Segment>();
        for(int i=0;i<6;i++)inside.add(seg("n"+i,false,100+i));
        inside.add(seg("i0",true,1));
        // limit 5GB, reserve 1GB: the 1GB important segment is inside it, so only normals go, oldest first.
        assertEquals(List.of("n0","n1"),names(ExperienceRules.evict(inside,5*GB)));
        // Nothing but important left: oldest first.
        var only=List.of(seg("a",true,3),seg("b",true,1),seg("c",true,2));
        assertEquals(List.of("b","c"),names(ExperienceRules.evict(only,GB)));
        assertEquals(3,ExperienceRules.evict(only,0).size());
    }

    @Test public void batchMixesRecentOldAndImportant(){
        assertArrayEquals(new int[]{2,1,1},ExperienceRules.batch(4,384,10_000,500));
        assertArrayEquals(new int[]{2,2,0},ExperienceRules.batch(4,384,10_000,0));    // no important yet
        assertArrayEquals(new int[]{2,0,2},ExperienceRules.batch(4,384,0,500));       // only important on disk
        assertArrayEquals(new int[]{0,3,1},ExperienceRules.batch(4,1,10_000,500));    // RAM has only the newest
        assertArrayEquals(new int[]{0,0,4},ExperienceRules.batch(4,1,0,500));
        assertArrayEquals(new int[]{4,0,0},ExperienceRules.batch(4,384,0,0));
        for(int ram:new int[]{1,2,384})for(long n:new long[]{0,1,9})for(long i:new long[]{0,1,9}){
            if(ram<=1&&n+i==0)continue;   // nothing to replay (the caller keeps the old batch then)
            int[] p=ExperienceRules.batch(4,ram,n,i);
            assertEquals(4,p[0]+p[1]+p[2]);
            if(i>0&&(n>0||ram>1))assertTrue(p[2]>=1);   // important share guaranteed when there is any
        }
    }

    @Test public void statusText(){
        assertEquals("3.2GB / 10GB · 12만 개 (중요 4천)",ExperienceRules.status((long)(3.2*GB),10*GB,10*GB,120_000,4_000));
        assertEquals("0GB / 10GB · 0 개 (중요 0)",ExperienceRules.status(0,10*GB,10*GB,0,0));
        assertEquals("1.5GB / 10GB · 1.2만 개 (중요 950) · 저장 공간 부족: 4GB까지만",ExperienceRules.status(3*GB/2,10*GB,4*GB,12_345,950));
        assertEquals("4.5천",ExperienceRules.count(4_500));
        assertEquals("21만",ExperienceRules.count(218_240));
    }

    @Test public void codecRoundTripsAndRejectsDamage(){
        var t=step(7,-2,true);
        byte[] b=ExperienceStore.encode(t,FineEncoder.EXTRAS,123);
        assertEquals(REC,b.length);
        assertTrue(ExperienceStore.isImportant(b));
        var back=ExperienceStore.decode(b,FineEncoder.EXTRAS);
        assertNotNull(back);
        assertEquals(t.action(),back.action());assertEquals(-2f,back.reward(),0);assertTrue(back.terminal());
        assertEquals(t.mask(),back.mask());assertEquals(.95f,back.discount(),0);
        assertArrayEquals(t.state().current().lum(),back.state().current().lum());
        assertArrayEquals(t.state().previous().gm(),back.state().previous().gm());
        assertArrayEquals(t.next().current().rb(),back.next().current().rb());
        assertNull(back.next().previous());   // seed 8: no previous frame
        for(int i=0;i<FineEncoder.EXTRAS;i++)assertEquals(t.state().extras()[i],back.state().extras()[i],1/127f);
        assertFalse(ExperienceStore.isImportant(ExperienceStore.encode(step(3,0,false),FineEncoder.EXTRAS,1)));
        b[20000]^=1;
        assertNull(ExperienceStore.decode(b,FineEncoder.EXTRAS));
        assertNull(ExperienceStore.decode(new byte[REC],FineEncoder.EXTRAS));
        assertNull(ExperienceStore.encode(step(1,0,false),FineEncoder.EXTRAS+1,1));
    }

    private File root() throws Exception {return tmp.newFolder("fast_v2");}

    @Test public void damagedSegmentIsDroppedAndTheRestStaysUsable() throws Exception {
        File root=root();
        ExperienceStore.configure(root,10*GB,Runnable::run);
        File key=new File(root,"game_a");
        var store=new ExperienceStore(key,FineEncoder.EXTRAS,3,Runnable::run);
        store.open(null);
        for(int i=0;i<9;i++)store.append(step(i,0,false));
        assertEquals(9,store.normalCount());
        File[] segs=store.dir().listFiles();java.util.Arrays.sort(segs);
        assertEquals(3,segs.length);
        try(var f=new RandomAccessFile(segs[1],"rw")){f.seek(REC+5000);int v=f.read();f.seek(REC+5000);f.write(v^0xff);}
        // Sample until the damaged record is hit: only that segment goes, the others keep working.
        Random rng=new Random(1);
        for(int i=0;i<300&&store.normalCount()==9;i++)store.sample(rng,false);
        assertEquals(6,store.normalCount());
        assertFalse(segs[1].exists());assertTrue(segs[0].exists());assertTrue(segs[2].exists());
        for(int i=0;i<50;i++)assertNotNull(store.sample(rng,false));
        assertNull(store.sample(rng,true));   // nothing important stored
        store.close();
        // Reopen: a torn tail is cut to whole records, a foreign file is deleted, unknown names are left alone.
        try(var f=new RandomAccessFile(segs[2],"rw")){f.setLength(2L*REC+100);}
        File foreign=new File(store.dir(),"n_1.seg");
        try(var f=new RandomAccessFile(foreign,"rw")){f.setLength(REC);}
        File other=new File(store.dir(),"notes.txt");other.createNewFile();
        var again=new ExperienceStore(key,FineEncoder.EXTRAS,3,Runnable::run);
        again.open(null);
        assertEquals(5,again.normalCount());
        assertEquals(2L*REC,segs[2].length());
        assertFalse(foreign.exists());assertTrue(other.exists());
        for(int i=0;i<30;i++)assertNotNull(again.sample(rng,false));
        again.close();
    }

    @Test public void policyFillsTheStoreAndShrinkingKeepsTheModel() throws Exception {
        File root=root();
        ExperienceStore.configure(root,10*GB,Runnable::run);
        var policy=new ConvPolicy(new Random(3));
        var store=new ExperienceStore(new File(root,"game_b"),FineEncoder.EXTRAS,4,Runnable::run);
        // Old replay.bin content seeds an empty store.
        policy.learnDiscounted(input(100,true),1,0,input(101,true),false,0b111,.95f);
        store.open(policy.replayTransitions());
        policy.attach(store);
        assertEquals(1,store.normalCount());
        for(int i=0;i<30;i++)policy.learnDiscounted(input(i,true),i%3,i%10==9?-2:0,input(i+1,true),i%10==9,0b111,.95f);
        var copy=policy.copyForTraining(5);
        assertSame(store,copy.experience());
        copy.learnDiscounted(input(77,true),2,1.0,input(78,true),false,0b111,.95f);
        assertEquals(4,store.importantCount());     // 3 deaths + 1 score
        assertEquals(28,store.normalCount());
        var usage=ExperienceStore.usage();
        assertEquals(32L*REC,usage.used());assertEquals(32,usage.records());assertEquals(4,usage.important());
        float[] before=policy.values(input(5,true));
        long updates=policy.updates();
        // Shrink to 20 records: whole segments go, oldest normal first; the 4 important records
        // (one segment, inside the 20% reserve) stay; the model is untouched.
        ExperienceStore.configure(root,20L*REC,Runnable::run);
        usage=ExperienceStore.usage();
        assertEquals(20L*REC,usage.used());
        assertEquals(4,store.importantCount());
        assertEquals(16,store.normalCount());
        assertEquals(20,usage.records());
        assertArrayEquals(before,policy.values(input(5,true)),0f);
        assertEquals(updates,policy.updates());
        // Learning continues at the smaller limit with the same rule.
        for(int i=0;i<20;i++)policy.learnDiscounted(input(200+i,true),1,0,input(201+i,true),false,0b111,.95f);
        assertTrue(ExperienceStore.usage().used()<=20L*REC);
        assertEquals(4,store.importantCount());
        store.close();
    }

    @Test public void noDiskMeansTheOldBatch(){
        // Without a store the update is exactly the pre-1.0.21 one (same random draws, same weights).
        var a=new ConvPolicy(new Random(9));var b=new ConvPolicy(new Random(9));
        b.attach(new ConvPolicy.ExperienceSource(){
            public void append(ConvPolicy.Transition t){}
            public ConvPolicy.Transition sample(Random rng,boolean important){return null;}
            public long normalCount(){return 0;}
            public long importantCount(){return 0;}
        });
        for(int i=0;i<6;i++){
            a.learnDiscounted(input(i,true),1,i%2,input(i+1,true),false,0b11,.95f);
            b.learnDiscounted(input(i,true),1,i%2,input(i+1,true),false,0b11,.95f);
        }
        assertArrayEquals(a.values(input(3,true)),b.values(input(3,true)),0f);
    }
}
