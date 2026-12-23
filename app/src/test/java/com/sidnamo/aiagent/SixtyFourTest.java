package com.sidnamo.aiagent;

import org.junit.Test;
import java.io.*;
import java.util.List;
import java.util.Random;
import static org.junit.Assert.*;

/** 1.0.13: 64x64 everywhere, screenshot-lane conv model files, learning view crop and coordinates. */
public class SixtyFourTest {
    @Test public void encoderIs64WithRegionAndRoleExtras(){
        assertEquals(64,VisualEncoder.SIDE);assertEquals(4096,VisualEncoder.PIXELS);
        assertEquals(FineEncoder.EXTRAS+RegionTracker.FEATURES+VisualEncoder.ROLES,VisualEncoder.EXTRAS);
        try{VisualEncoder.frame(new int[256]);fail();}catch(IllegalArgumentException expected){}
        int[] p=Inputs.fill(0xff102030);AgentBenchmark.block(p,4,4,6,6,0xffe02020);
        var tracker=new RegionTracker();
        var regions=tracker.update(VisualEncoder.frame(p).pixels(),64);
        assertEquals(1,regions.size());
        assertEquals(5/16f,regions.get(0).x(),.02);
        // Single-cell speckles are below the minimum blob size at 64x64 (same screen fraction as before).
        int[] noisy=Inputs.fill(0xff102030);noisy[10*64+10]=0xffffffff;noisy[40*64+50]=0xffffffff;
        assertTrue(new RegionTracker().update(noisy,64).isEmpty());
        var in=VisualEncoder.encode(VisualEncoder.frame(p),null,new SceneHints.Hint(SceneHints.Genre.UNKNOWN,0),regions,null);
        assertEquals(1,in.extras()[FineEncoder.EXTRAS],0);
        assertEquals(VisualEncoder.EXTRAS,in.extras().length);
        assertEquals(4096,in.current().lum().length);
    }
    @Test public void coarseKeysUse64x64Pooling(){
        var a=Inputs.blank();var b=Inputs.block(0,0,4,4,1);
        assertNotEquals(ExperiencePlanner.key(a,3),ExperiencePlanner.key(b,3));
        assertEquals(ExperiencePlanner.key(a,3),ExperiencePlanner.key(Inputs.blank(),3));
        assertNotEquals(CanvasPolicy.key(a),CanvasPolicy.key(b));
        assertEquals(1/16.0,CanvasPolicy.change(a,b),.001);
        float[] c=VisualEncoder.coarse(b);assertEquals(1,c[0],.001);assertEquals(0,c[15],.001);
    }
    @Test public void screenshotLaneModelUsesFilesWithCheckpoint() throws IOException {
        File files=java.nio.file.Files.createTempDirectory("shot").toFile();
        var store=new FastModelStore(files,GameStore.ROOT,"game_1080x2340_score_s64",VisualEncoder.EXTRAS,Runnable::run);
        java.util.concurrent.atomic.AtomicReference<FastModelStore.Loaded> got=new java.util.concurrent.atomic.AtomicReference<>();
        store.loadAsync(got::set);store.install(got.get());
        assertTrue(store.ready());assertEquals(0,store.policy.updates());
        var s=Inputs.block(0,0,4,4,1);
        var p=store.policy.copyForTraining(1);
        for(int i=0;i<5;i++)p.learnDiscounted(s,1,1,s,false,3,.95f);
        store.policy=p;var checkpoint=p;
        store.save(checkpoint);
        File dir=new File(new File(files,"shot_v1"),"game_1080x2340_score_s64");
        assertTrue(new File(dir,FastModelStore.MODEL).isFile());assertTrue(new File(dir,FastModelStore.CHECKPOINT).isFile());
        long model=new File(dir,FastModelStore.MODEL).length();
        assertEquals(16+ConvPolicy.modelBytes(VisualEncoder.EXTRAS),model);   // store header + weights
        System.out.println("Screenshot-lane model bytes="+model+" params="+ConvPolicy.size(VisualEncoder.EXTRAS)
            +" replay bytes="+new File(dir,FastModelStore.REPLAY).length());
        var loaded=FastModelStore.read(dir,VisualEncoder.EXTRAS);
        assertEquals(5,loaded.policy().updates());assertEquals(5,loaded.replay());
        assertNotNull(loaded.checkpoint());assertEquals(5,loaded.checkpoint().updates());
        assertArrayEquals(p.values(s),loaded.policy().values(s),0f);
        // The same directory is not a screen-share model (different extras): it starts fresh instead.
        assertEquals(0,FastModelStore.read(dir).policy().updates());
        // A review checkpoint is restored only for a known reference.
        var review=new EpisodeReview();review.restoreCheckpoint(loaded.checkpoint());assertNull(review.checkpoint());
    }
    @Test public void mainThreadWorkPerFrameStaysSmall(){
        var rnd=new Random(3);int[] px=new int[VisualEncoder.PIXELS];
        for(int i=0;i<px.length;i++)px[i]=0xff000000|rnd.nextInt(0xffffff);
        for(int i=0;i<20;i++)AgentBenchmark.block(px,rnd.nextInt(15),rnd.nextInt(15),16,16,0xff000000|rnd.nextInt(0xffffff));
        var shot=Inputs.policy(1);var fast=new ConvPolicy(new Random(2));
        var tracker=new RegionTracker();var hint=new SceneHints.Hint(SceneHints.Genre.UNKNOWN,0);
        VisualEncoder.Frame prev=null;
        for(int i=0;i<30;i++){var f=VisualEncoder.frame(px);var in=VisualEncoder.encode(f,prev,hint,tracker.update(f.pixels(),64),null);shot.choose(in,-1>>>2,false);prev=f;}
        int n=100;long a=System.nanoTime();
        for(int i=0;i<n;i++){
            px[rnd.nextInt(px.length)]^=0x00ffffff;
            var f=VisualEncoder.frame(px);
            var in=VisualEncoder.encode(f,prev,hint,tracker.update(f.pixels(),64),null);
            shot.choose(in,(1<<30)-1,false);prev=f;
        }
        long b=System.nanoTime();
        FineEncoder.Frame pf=null;
        for(int i=0;i<n;i++){
            var fine=FineEncoder.frame(px,FineEncoder.BLANK_ROWS);
            fast.choose(FineEncoder.input(fine,pf,hint),(1<<30)-1,false);pf=fine;
        }
        long c=System.nanoTime();
        var s=Inputs.blank();var copy=shot.copyForTraining(1);
        for(int i=0;i<5;i++)copy.learnDiscounted(s,1,1,s,false,3,.95f);
        long d=System.nanoTime();for(int i=0;i<20;i++)copy.learnDiscounted(s,1,1,s,false,3,.95f);long e=System.nanoTime();
        double shotMs=(b-a)/1e6/n,fastMs=(c-b)/1e6/n,trainMs=(e-d)/1e6/20;
        System.out.printf(java.util.Locale.ROOT,"Main thread: screenshot lane encode+track+infer %.2fms, fast lane encode+infer %.2fms; background train step %.2fms%n",shotMs,fastMs,trainMs);
        assertTrue(shotMs<30);assertTrue(fastMs<30);
    }
}
