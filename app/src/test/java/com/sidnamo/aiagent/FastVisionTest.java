package com.sidnamo.aiagent;

import org.junit.Test;
import java.io.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import static org.junit.Assert.*;

/** 1.0.9: 64x64 fast input, conv DQN, file storage, score region/auto score and text-free loss rules. */
public class FastVisionTest {
    private static int[] scene(int blockX,int color){
        int[] p=new int[FineEncoder.PIXELS];
        java.util.Arrays.fill(p,0xff204020);
        for(int y=30;y<40;y++)for(int x=blockX;x<blockX+10;x++)p[y*64+x]=color;
        return p;
    }
    private static FineEncoder.Input input(int blockX){
        var f=FineEncoder.frame(scene(blockX,0xffe02020),FineEncoder.BLANK_ROWS);
        return FineEncoder.input(f,f,new SceneHints.Hint(SceneHints.Genre.UNKNOWN,0));
    }

    @Test public void fineEncoderKeeps64x64DetailAndCoarseCompatibility(){
        int[] p=scene(8,0xffff0000);
        var f=FineEncoder.frame(p,4);
        assertEquals(4096,f.lum().length);
        assertEquals(0,f.lum()[0]);                               // blanked top strip
        assertTrue((f.lum()[35*64+10]&255)>(f.lum()[35*64+40]&255)); // the 10px block is still there
        assertTrue(f.rb()[35*64+10]>0);                           // red block -> positive red-blue
        float[] coarse=FineEncoder.pool(f,4);                    // 4x4 mean luminance (planner keys etc.)
        assertEquals(16,coarse.length);
        for(float c:coarse)assertTrue(c>=0&&c<=1);
        assertEquals(4096,VisualEncoder.frame(p).pixels().length); // 1.0.13: no 16x16 frame anywhere
        var moved=FineEncoder.frame(scene(20,0xffff0000),4);
        float[] t=FineEncoder.tensor(FineEncoder.input(moved,f,null));
        assertEquals(FineEncoder.TENSOR,t.length);
        for(float v:t)assertTrue(v>=-1&&v<=1);
        assertTrue(t[FineEncoder.PIXELS+35*64+25]>0);              // object appeared -> positive temporal diff
        assertTrue(t[FineEncoder.PIXELS+35*64+10]<0);              // object left -> negative
        try{FineEncoder.frame(new int[256]);fail();}catch(IllegalArgumentException expected){}
    }

    @Test public void convPolicyLearnsPositionDependentActionsAndMeasuresCost(){
        var p=new ConvPolicy(new Random(5));
        var left=input(4);var right=input(48);
        int mask=0b111;
        for(int i=0;i<200;i++){
            p.learnDiscounted(left,1,1,left,true,mask,.98f);
            p.learnDiscounted(left,2,0,left,true,mask,.98f);
            p.learnDiscounted(right,2,1,right,true,mask,.98f);
            p.learnDiscounted(right,1,0,right,true,mask,.98f);
        }
        assertEquals(1,p.choose(left,0b110,false));
        assertEquals(2,p.choose(right,0b110,false));
        assertEquals(0,p.choose(left,0,true));
        // Rough JVM cost figures (the phone CPU is slower; see README 1.0.9).
        for(int i=0;i<20;i++)p.choose(left,mask,false);
        long t0=System.nanoTime();for(int i=0;i<50;i++)p.choose(left,mask,false);
        double inferMs=(System.nanoTime()-t0)/50e6;
        var copy=p.copyForTraining(1);
        long t1=System.nanoTime();for(int i=0;i<20;i++)copy.learnDiscounted(left,1,1,right,false,mask,.98f);
        double trainMs=(System.nanoTime()-t1)/20e6;
        System.out.printf(java.util.Locale.ROOT,"ConvPolicy params=%d modelBytes=%d inference=%.2fms trainStep(batch %d)=%.2fms%n",
            ConvPolicy.SIZE,ConvPolicy.modelBytes(),inferMs,ConvPolicy.BATCH,trainMs);
        assertTrue(ConvPolicy.modelBytes()<1_000_000);
        assertTrue("inference "+inferMs,inferMs<50);
        assertTrue("train "+trainMs,trainMs<500);
    }

    @Test public void convGradientMatchesFiniteDifferences(){
        var p=new ConvPolicy(new Random(11));
        var rnd=new Random(4);int[] px=new int[FineEncoder.PIXELS];
        for(int i=0;i<px.length;i++)px[i]=0xff000000|rnd.nextInt(0xffffff);
        int[] prev=px.clone();for(int i=0;i<500;i++)prev[rnd.nextInt(prev.length)]=0xff000000|rnd.nextInt(0xffffff);
        var s=FineEncoder.input(FineEncoder.frame(px),FineEncoder.frame(prev),new SceneHints.Hint(SceneHints.Genre.RACING,.7f));
        int action=3;float[] g=p.gradient(s,action);
        int[] off=p.layerOffsets();int checked=0,ok=0;
        for(int layer=0;layer<off.length;layer++){
            int start=off[layer],end=layer+1<off.length?off[layer+1]:ConvPolicy.SIZE;
            for(int k=0;k<6;k++){
                int i=start+rnd.nextInt(end-start);float eps=2e-3f;
                double num=(p.perturbed(s,action,i,eps)-p.perturbed(s,action,i,-eps))/(2.0*eps);
                checked++;
                if(Math.abs(num-g[i])<=2e-3+.05*Math.max(Math.abs(num),Math.abs(g[i])))ok++;
            }
        }
        // ReLU kinks can upset an occasional sample; the analytic gradient must match nearly all.
        assertTrue(ok+"/"+checked,ok>=checked-2);
    }
    @Test public void convDemonstrationIsBoundedPreference(){
        var p=new ConvPolicy(new Random(2));var s=input(10);
        boolean changed=false;
        for(int i=0;i<200&&p.choose(s,0b1110,false)!=3;i++)changed|=p.learnDemonstration(s,3,0b1110);
        assertTrue(changed);
        assertEquals(3,p.choose(s,0b1110,false));
        assertFalse(p.learnDemonstration(s,3,1<<3)); // no alternative
        assertFalse(p.learnDemonstration(s,5,0b1110)); // illegal action
    }

    @Test public void convModelAndReplayRoundTripThroughFiles() throws IOException {
        var p=new ConvPolicy(new Random(3));
        var a=input(4);var b=input(30);
        for(int i=0;i<70;i++)p.learnDiscounted(a,1,i%3==0?1:0,b,i%10==0,0b11,.98f);
        File dir=java.nio.file.Files.createTempDirectory("fast").toFile();
        FastModelStore.write(dir,p,17,4);
        assertFalse(new File(dir,FastModelStore.MODEL+".tmp").exists());
        assertFalse(new File(dir,FastModelStore.REPLAY+".tmp").exists());
        long replayBytes=new File(dir,FastModelStore.REPLAY).length();
        System.out.println("Replay file bytes for "+ConvPolicy.PERSISTED+" transitions: "+replayBytes);
        assertTrue(replayBytes<2_000_000);
        // Realistic size: a moving scene with distinct consecutive frames (frames shared between s/next).
        var q=new ConvPolicy(new Random(8));var rnd=new Random(1);
        FineEncoder.Frame prev=null;FineEncoder.Input last=null;
        for(int i=0;i<80;i++){
            int[] px=scene((i*3)%54,0xffe02020);for(int k=0;k<300;k++)px[rnd.nextInt(px.length)]=0xff000000|rnd.nextInt(0xffffff);
            var f=FineEncoder.frame(px,FineEncoder.BLANK_ROWS);var in=FineEncoder.input(f,prev,null);
            if(last!=null)q.learnDiscounted(last,1,0,in,false,0b11,.98f);
            prev=f;last=in;
        }
        var buf=new ByteArrayOutputStream();q.writeReplay(buf);
        System.out.println("Replay bytes for 64 distinct moving frames: "+buf.size());
        assertTrue(buf.size()<4_000_000);
        var r=new ConvPolicy(new Random(9));assertEquals(64,r.readReplay(new ByteArrayInputStream(buf.toByteArray())));
        var loaded=FastModelStore.read(dir);
        assertEquals(17,loaded.best());assertEquals(4,loaded.human());
        assertEquals(ConvPolicy.PERSISTED,loaded.replay());
        assertEquals(p.updates(),loaded.policy().updates());
        assertArrayEquals(p.values(a),loaded.policy().values(a),1e-6f);
        // Truncated / foreign files start fresh instead of crashing.
        try(var out=new FileOutputStream(new File(dir,FastModelStore.MODEL))){out.write(new byte[]{1,2,3});}
        try(var out=new FileOutputStream(new File(dir,FastModelStore.REPLAY))){out.write(new byte[]{9,9});}
        var fresh=FastModelStore.read(dir);
        assertEquals(0,fresh.policy().updates());assertEquals(0,fresh.replay());assertEquals(0,fresh.best());
        var bytes=new ByteArrayOutputStream();p.writeModel(bytes);
        byte[] bad=bytes.toByteArray();bad[28]=(byte)0x7f;bad[29]=(byte)0xc0; // NaN-ish weight
        assertNull(ConvPolicy.readModel(new ByteArrayInputStream(bad),new Random()));
        assertNull(ConvPolicy.readModel(new ByteArrayInputStream(new byte[12]),new Random()));
    }

    private static ScoreRegion.Token tok(String text,float x,float y){return tok(text,text,x,y);}
    private static ScoreRegion.Token tok(String text,String line,float x,float y){
        return new ScoreRegion.Token(text,line,x-.02f,y-.015f,x+.02f,y+.015f);
    }
    @Test public void scoreRegionReadsOnlyOneUnambiguousNumber(){
        var r=new ScoreRegion.Rect(.05f,.02f,.30f,.10f);
        assertEquals(new ScoreRegion.Reading(ScoreRegion.Kind.VALUE,123),ScoreRegion.read(List.of(tok("123",.1f,.05f),tok("9",.8f,.05f)),r));
        assertEquals(1234,ScoreRegion.read(List.of(tok("SCORE","SCORE 1,234",.08f,.05f),tok("1,234","SCORE 1,234",.2f,.05f)),r).value());
        assertEquals(ScoreRegion.Kind.AMBIGUOUS,ScoreRegion.read(List.of(tok("12",.1f,.05f),tok("40",.2f,.05f)),r).kind());
        assertEquals(ScoreRegion.Kind.AMBIGUOUS,ScoreRegion.read(List.of(tok("1O2",.1f,.05f)),r).kind());
        assertEquals(ScoreRegion.Kind.AMBIGUOUS,ScoreRegion.read(List.of(tok("1:30",.1f,.05f)),r).kind());
        assertEquals(ScoreRegion.Kind.MISSING,ScoreRegion.read(List.of(tok("77",.5f,.5f)),r).kind());
        assertEquals(r,ScoreRegion.Rect.decode(r.encode()));
        assertNull(ScoreRegion.Rect.decode("1:0.5,0.5,0.51,0.505"));
        assertNull(ScoreRegion.Rect.decode("garbage"));
    }

    private static ScoreAutoDetector.Result feed(ScoreAutoDetector d,List<ScoreRegion.Token> t){return d.observe(t);}
    @Test public void autoScoreAcceptsSteadilyRisingStandaloneNumber(){
        var d=new ScoreAutoDetector();ScoreAutoDetector.Result r=null;
        int[] values={0,0,1,1,2,3,3,4};
        for(int v:values)r=feed(d,List.of(tok(String.valueOf(v),.1f,.05f),tok("PAUSE",.9f,.05f)));
        assertTrue(r.accepted());assertEquals(Integer.valueOf(4),r.value());
        assertEquals(.1f,r.x(),.001f);
        // Missing for a frame keeps the source but gives no value.
        r=feed(d,List.of());assertTrue(r.accepted());assertNull(r.value());
        // Reset to 0 on a new round stays accepted.
        r=feed(d,List.of(tok("0",.1f,.05f)));assertTrue(r.accepted());assertEquals(Integer.valueOf(0),r.value());
    }
    @Test public void autoScoreExcludesCurrencyClockAndLabelledNumbers(){
        var d=new ScoreAutoDetector();ScoreAutoDetector.Result r=null;
        for(int v=0;v<10;v++)r=feed(d,List.of(
            tok("coins",.80f,.05f),tok(String.valueOf(v/2),.86f,.05f),        // number beside a currency word
            tok("x"+v,.5f,.5f),tok("0:"+(10+v),.5f,.6f),                        // multiplier and clock
            tok(String.valueOf(v),"Lv "+v,.3f,.3f)));                           // number inside a labelled line
        assertFalse(r.accepted());
        assertFalse(ScoreAutoDetector.candidate(tok("12","12 coins",.1f,.1f),List.of()));
        assertTrue(ScoreAutoDetector.candidate(tok("12",.1f,.1f),List.of()));
    }
    @Test public void autoScoreRefusesTwoCandidatesUnlessOnlyOneResets(){
        var d=new ScoreAutoDetector();ScoreAutoDetector.Result r=null;
        int[] score={0,1,2,2,3,4,5,6},coins={10,10,11,12,12,13,14,15};
        for(int i=0;i<score.length;i++)r=feed(d,List.of(tok(""+score[i],.1f,.05f),tok(""+coins[i],.85f,.05f)));
        assertFalse(r.accepted());assertEquals(2,r.candidates());
        // A round restart: the score resets to 0, the wallet does not -> the resetting number is the score.
        int[] s2={0,1,1,2,3},c2={15,16,16,17,17};
        for(int i=0;i<s2.length;i++)r=feed(d,List.of(tok(""+s2[i],.1f,.05f),tok(""+c2[i],.85f,.05f)));
        assertTrue(r.accepted());assertEquals(.1f,r.x(),.001f);assertEquals(Integer.valueOf(3),r.value());
    }
    @Test public void autoScoreRejectsUnstableOrClockLikeNumbers(){
        var d=new ScoreAutoDetector();ScoreAutoDetector.Result r=null;
        int[] jumpy={1,2,3,9,4,5,6,7,8};                 // falls without a reset -> unstable
        for(int v:jumpy)r=feed(d,List.of(tok(""+v,.1f,.05f)));
        assertFalse(r.accepted());
        var d2=new ScoreAutoDetector();
        int[] big={1,2,3,400,401,402,403,404};          // large jump -> unstable
        for(int v:big)r=feed(d2,List.of(tok(""+v,.1f,.05f)));
        assertFalse(r.accepted());
        var d3=new ScoreAutoDetector();
        for(int v=0;v<12;v++)r=feed(d3,List.of(tok(""+v,.1f,.05f))); // rises on every observation -> clock-like
        assertFalse(r.accepted());
        var d4=new ScoreAutoDetector();                 // accepted, then becomes unstable -> dropped
        for(int v:new int[]{0,1,1,2,3,3,4,4})r=feed(d4,List.of(tok(""+v,.1f,.05f)));
        assertTrue(r.accepted());
        r=feed(d4,List.of(tok("3",.1f,.05f)));assertFalse(r.accepted()); // falls, but not to ~0
    }
    @Test public void scoreResetToZeroNeedsSuccessiveConfirmation(){
        var z=new ScoreResetDeath();
        var zero=new ScoreRegion.Reading(ScoreRegion.Kind.VALUE,0);
        var five=new ScoreRegion.Reading(ScoreRegion.Kind.VALUE,5);
        assertEquals(ScoreResetDeath.Status.NORMAL,z.observe(zero,0));          // not armed before a positive score
        assertEquals(ScoreResetDeath.Status.NORMAL,z.observe(five,100));
        assertEquals(ScoreResetDeath.Status.PENDING,z.observe(zero,700));
        assertEquals(ScoreResetDeath.Status.NORMAL,z.observe(five,1400));       // one glitch is not a loss
        assertEquals(ScoreResetDeath.Status.PENDING,z.observe(zero,2100));
        assertEquals(ScoreResetDeath.Status.CONFIRMED,z.observe(zero,2800));
        assertEquals(ScoreResetDeath.Status.NORMAL,z.observe(zero,3500));       // disarmed until positive again
        z.observe(five,3800);z.observe(five,3900);z.observe(five,4000); // 1.0.18: read steadily before it vanishes
        var missing=ScoreRegion.Reading.MISSING_READING;
        assertEquals(ScoreResetDeath.Status.PENDING,z.observe(missing,4100));
        assertEquals(ScoreResetDeath.Status.PENDING,z.observe(missing,4800));
        assertEquals(ScoreResetDeath.Status.NORMAL,z.observe(ScoreRegion.Reading.AMBIGUOUS_READING,5000));
        z.observe(five,4900);z.observe(five,4950);z.observe(five,5000);
        z.observe(missing,5100);z.observe(missing,5800);
        assertEquals(ScoreResetDeath.Status.CONFIRMED,z.observe(missing,6500));
        z.observe(five,7000);z.disarm();
        assertEquals(ScoreResetDeath.Status.NORMAL,z.observe(zero,7100));
    }
    @Test public void scorePriorityRegionThenLabelThenAuto(){
        var labelled=new RewardModel.Observation(new RewardModel.Metric("score",7),false,false,false);
        var auto=new ScoreAutoDetector.Result(true,9,.1f,.1f,1,"자동 점수");
        var region=new ScoreRegion.Rect(.1f,.1f,.3f,.2f);
        var c=ScorePriority.choose(region,new ScoreRegion.Reading(ScoreRegion.Kind.VALUE,3),labelled,"score",auto);
        assertEquals(ScorePriority.Source.REGION,c.source());assertEquals(3,c.observation().metric().value());
        c=ScorePriority.choose(region,ScoreRegion.Reading.AMBIGUOUS_READING,labelled,"score",auto);
        assertEquals(ScorePriority.Source.REGION,c.source());assertNull(c.observation().metric()); // no fallback while a region is set
        c=ScorePriority.choose(null,null,labelled,"score",auto);
        assertEquals(ScorePriority.Source.LABEL,c.source());assertNull(c.reading());
        var none=new RewardModel.Observation(null,false,false,false);
        c=ScorePriority.choose(null,null,none,"",auto);
        assertEquals(ScorePriority.Source.AUTO,c.source());assertEquals(9,c.observation().metric().value());
        c=ScorePriority.choose(null,null,none,"",ScoreAutoDetector.Result.none(2,"x"));
        assertEquals(ScorePriority.Source.NONE,c.source());assertNull(c.observation().metric());
        // Text-free score metrics still follow ProgressTracker: increase rewarded, decrease not.
        var tracker=new RewardModel.ProgressTracker();
        var o1=new RewardModel.Observation(new RewardModel.Metric("auto",1),false,false,false);
        var o3=new RewardModel.Observation(new RewardModel.Metric("auto",3),false,false,false);
        assertNull(tracker.observe(null,o1));
        assertEquals(2.0,tracker.observe(o1,o3),0);
        assertNull(tracker.observe(o3,o1));
    }
    @Test public void projectionFrameCarriesFineGrid(){
        var scope=new ProjectionFeed.Scope("g",1,1,0,0,10,10,10,10);
        int[] grid=new int[FineEncoder.PIXELS];
        var f=new ProjectionFeed.Frame(scope,5,VisualEncoder.frame(grid),grid);
        assertSame(grid,f.fine());                                           // 1.0.14: the policy always sees the whole-window grid
        assertNull(new ProjectionFeed.Frame(scope,5,VisualEncoder.frame(new int[FineEncoder.PIXELS])).fine());
    }
}
