package com.sidnamo.aiagent;

import org.junit.Test;
import java.io.*;
import java.util.ArrayList;
import java.util.List;
import static org.junit.Assert.*;

/** 1.0.12: death region template (long side 64), source choice, registration refusal, matching, storage. */
public class DeathRegionTest {
    static final int W=1080,H=2340;
    /** Gameplay background that differs per frame (scrolling stripes) plus an optional death panel. */
    static int[] window(int w,int h,int phase,boolean panel,int panelColor){
        int[] p=new int[w*h];
        for(int y=0;y<h;y++)for(int x=0;x<w;x++){
            int band=((y*8/h)+phase)%3;
            p[y*w+x]=band==0?0xff2e7d32:band==1?0xff607d8b:0xff1565c0;
        }
        if(panel){
            for(int y=(int)(h*.40);y<(int)(h*.55);y++)for(int x=(int)(w*.20);x<(int)(w*.80);x++){
                boolean border=y<(int)(h*.41)||x<(int)(w*.22)||x>=(int)(w*.78);
                boolean text=y>(int)(h*.45)&&y<(int)(h*.50)&&(x/12)%2==0&&x>(int)(w*.35)&&x<(int)(w*.65);
                p[y*w+x]=border?0xffffffff:text?0xff111111:panelColor;
            }
        }
        return p;
    }
    /** 64x64 stream grid of a window image (2x2 point samples per cell, like ProjectionCaptureService). */
    static int[] grid(int[] img,int w,int h){
        int[] g=new int[64*64];
        for(int y=0;y<64;y++)for(int x=0;x<64;x++){
            int r=0,gg=0,b=0;
            for(int j=0;j<2;j++)for(int k=0;k<2;k++){
                int px=Math.min(w-1,(int)((x+(k+.5)/2)*w/64)),py=Math.min(h-1,(int)((y+(j+.5)/2)*h/64));
                int c=img[py*w+px];r+=(c>>>16)&255;gg+=(c>>>8)&255;b+=c&255;
            }
            g[y*64+x]=0xff000000|(r/4)<<16|(gg/4)<<8|(b/4);
        }
        return g;
    }
    /** Downscaled whole-window frame (long side 256), like the screenshot reference ring. */
    static DeathRegion.Image small(int[] img,int w,int h){
        int sw=Math.round(256f*w/h),sh=256;int[] out=new int[sw*sh];
        for(int y=0;y<sh;y++)for(int x=0;x<sw;x++)out[y*sw+x]=img[(y*h/sh)*w+x*w/sw];
        return DeathRegion.Image.whole(out,sw,sh);
    }
    static final ScoreRegion.Rect PANEL=new ScoreRegion.Rect(.2f,.4f,.8f,.55f);

    @Test public void templateIsLongSide64WithAspectAndSourceDependsOnGridCoverage(){
        int[] s=DeathRegion.templateSize(PANEL,W,H);
        // 0.6*1080=648 px wide, 0.15*2340=351 px high -> 64 x 35
        assertEquals(64,s[0]);assertEquals(35,s[1]);
        int[] tall=DeathRegion.templateSize(new ScoreRegion.Rect(.1f,.1f,.15f,.5f),W,H);
        assertEquals(64,tall[1]);assertTrue(tall[0]<64);
        assertEquals(DeathRegion.Source.GRID,DeathRegion.source(PANEL));                          // 38 x 10 cells
        assertEquals(DeathRegion.Source.SHOT,DeathRegion.source(new ScoreRegion.Rect(.4f,.6f,.6f,.66f))); // 13 x 4 cells
        assertFalse(DeathRegion.valid(new ScoreRegion.Rect(.1f,.1f,.11f,.5f)));
    }
    @Test public void areaSampleAveragesAndHonoursCutOffset(){
        int[] img=new int[4*2];for(int i=0;i<8;i++)img[i]=(i%2==0)?0xff000000:0xffffffff;
        byte[] one=DeathRegion.sample(DeathRegion.Image.whole(img,4,2),new ScoreRegion.Rect(0,0,1,1),1,1);
        assertEquals(128,one[0]&255,1);
        int[] full=window(200,400,0,true,0xffc62828);
        int[] box=DeathRegion.pixelBox(PANEL,200,400);
        int[] cut=new int[box[2]*box[3]];
        for(int y=0;y<box[3];y++)System.arraycopy(full,(box[1]+y)*200+box[0],cut,y*box[2],box[2]);
        byte[] a=DeathRegion.sample(DeathRegion.Image.whole(full,200,400),PANEL,64,20);
        byte[] b=DeathRegion.sample(new DeathRegion.Image(cut,box[2],box[3],box[0],box[1],200,400),PANEL,64,20);
        assertArrayEquals(a,b);
    }
    private static List<int[]> playGrids(){
        var out=new ArrayList<int[]>();for(int i=0;i<5;i++)out.add(grid(window(W/4,H/4,i,false,0),W/4,H/4));return out;
    }
    private static List<DeathRegion.Image> playShots(){
        var out=new ArrayList<DeathRegion.Image>();for(int i=0;i<5;i++)out.add(small(window(W/4,H/4,i,false,0),W/4,H/4));return out;
    }
    @Test public void registrationRefusedUnlessRegionDiffersFromRecentPlay(){
        int w=W/4,h=H/4;
        int[] dead=window(w,h,1,true,0xffc62828);
        var shot=DeathRegion.Image.whole(dead,w,h);
        // Same region as (static) gameplay, no panel -> refused.
        int[] still=window(w,h,1,false,0);
        var plain=DeathRegion.create(PANEL,DeathRegion.Image.whole(still,w,h),grid(still,w,h),List.of(grid(still,w,h),grid(still,w,h),grid(still,w,h),grid(still,w,h)),List.of());
        assertNull(plain.template());assertEquals(DeathRegion.Reason.TOO_FEW_PLAY,plain.reason());
        // Too little gameplay evidence.
        assertEquals(DeathRegion.Reason.TOO_FEW_PLAY,DeathRegion.create(PANEL,shot,grid(dead,w,h),playGrids().subList(0,2),List.of()).reason());
        // Blank region.
        int[] black=new int[w*h];java.util.Arrays.fill(black,0xff000000);
        assertEquals(DeathRegion.Reason.BLANK,DeathRegion.create(PANEL,DeathRegion.Image.whole(black,w,h),null,playGrids(),playShots()).reason());
        // Screen changed between opening the editor (grid) and saving (screenshot).
        assertEquals(DeathRegion.Reason.SCREEN_CHANGED,DeathRegion.create(PANEL,shot,grid(window(w,h,2,true,0xff2e7d32),w,h),playGrids(),playShots()).reason());
        var ok=DeathRegion.create(PANEL,shot,grid(dead,w,h),playGrids(),playShots());
        assertEquals(DeathRegion.Reason.OK,ok.reason());
        var t=ok.template();
        assertEquals(DeathRegion.Source.GRID,t.source());
        assertEquals(64,t.w());assertEquals(35,t.h());assertEquals(64*35*3,t.rgb().length);
        assertTrue(t.threshold()>=DeathRegion.MIN_THRESHOLD&&t.threshold()<=DeathRegion.MAX_THRESHOLD);
        assertTrue(DeathRegion.refusal(plain).contains("구별되지 않음"));
        // No stream frame when the editor opened -> screenshot judging with screenshot references.
        var shotOnly=DeathRegion.create(PANEL,shot,null,List.of(),playShots());
        assertEquals(DeathRegion.Source.SHOT,shotOnly.template().source());
    }
    @Test public void matchingUsesOnlyTheRegionAndSurvivesBackgroundChange(){
        int w=W/4,h=H/4;
        int[] dead=window(w,h,1,true,0xffc62828);
        var t=DeathRegion.create(PANEL,DeathRegion.Image.whole(dead,w,h),grid(dead,w,h),playGrids(),playShots()).template();
        // Same death panel over a different background: grid and screenshot both match.
        int[] dead2=window(w,h,2,true,0xffc62828);
        assertTrue(t.matches(t.gridDistance(grid(dead2,w,h))));
        assertTrue(t.matches(t.shotDistance(DeathRegion.Image.whole(dead2,w,h))));
        // Gameplay does not.
        for(int i=0;i<3;i++){
            int[] play=window(w,h,i,false,0);
            assertFalse(t.matches(t.gridDistance(grid(play,w,h))));
            assertFalse(t.matches(t.shotDistance(DeathRegion.Image.whole(play,w,h))));
        }
        // A different panel colour is not the registered death screen.
        assertFalse(t.matches(t.gridDistance(grid(window(w,h,1,true,0xff1b5e20),w,h))));
        assertTrue(DeathRegion.judge(t,.31f).startsWith("불일치 0.31"));
        assertTrue(DeathRegion.judge(t,.01f).startsWith("일치"));
        // A small region is judged on screenshots.
        var small=new ScoreRegion.Rect(.3f,.44f,.5f,.5f);
        var s=DeathRegion.create(small,DeathRegion.Image.whole(dead,w,h),grid(dead,w,h),playGrids(),playShots()).template();
        assertNotNull(s);assertEquals(DeathRegion.Source.SHOT,s.source());
        assertTrue(Float.isNaN(s.gridDistance(grid(dead,w,h))));
        assertTrue(s.matches(s.shotDistance(DeathRegion.Image.whole(dead2,w,h))));
        assertFalse(s.matches(s.shotDistance(DeathRegion.Image.whole(window(w,h,0,false,0),w,h))));
    }
    @Test public void storageRoundTripAndRejectsCorruptFiles() throws IOException {
        int w=W/4,h=H/4;int[] dead=window(w,h,1,true,0xffc62828);
        var t=DeathRegion.create(PANEL,DeathRegion.Image.whole(dead,w,h),grid(dead,w,h),playGrids(),playShots()).template();
        File dir=java.nio.file.Files.createTempDirectory("death").toFile();
        File f=new File(new File(dir,"death_region_v1"),"pkg_1080x2340.bin");
        DeathRegion.save(f,t);
        assertFalse(new File(f.getParentFile(),f.getName()+".tmp").exists());
        var back=DeathRegion.load(f);
        assertNotNull(back);assertEquals(t.region(),back.region());assertEquals(t.source(),back.source());
        assertArrayEquals(t.rgb(),back.rgb());assertArrayEquals(t.grid(),back.grid());assertEquals(t.threshold(),back.threshold(),0f);
        System.out.println("Death region file bytes: "+f.length());
        try(var out=new FileOutputStream(f)){out.write(new byte[]{1,2,3,4,5,6,7,8});}
        assertNull(DeathRegion.load(f));
        assertNull(DeathRegion.load(new File(dir,"missing.bin")));
        var buf=new ByteArrayOutputStream();DeathRegion.write(buf,t);buf.write(0);
        assertNull(DeathRegion.read(new ByteArrayInputStream(buf.toByteArray())));   // trailing garbage
    }
    @Test public void watchNeedsSuccessiveMatchesAndStaysDeadUntilLeaving(){
        var w=new DeathRegion.Watch();long gap=DeathRegion.GRID_GAP;
        assertEquals(DeathRegion.Watch.Status.NORMAL,w.observe(false,0,gap));
        assertEquals(DeathRegion.Watch.Status.PENDING,w.observe(true,100,gap));
        assertEquals(DeathRegion.Watch.Status.NORMAL,w.observe(false,160,gap));   // interrupted
        assertEquals(DeathRegion.Watch.Status.PENDING,w.observe(true,200,gap));
        assertEquals(DeathRegion.Watch.Status.PENDING,w.observe(true,260,gap));   // < 150 ms span
        assertEquals(DeathRegion.Watch.Status.CONFIRMED,w.observe(true,400,gap));
        assertEquals(DeathRegion.Watch.Status.DEAD,w.observe(true,450,gap));
        assertEquals(DeathRegion.Watch.Status.DEAD,w.observe(false,500,gap));
        assertEquals(DeathRegion.Watch.Status.DEAD,w.observe(false,550,gap));
        assertEquals(DeathRegion.Watch.Status.NORMAL,w.observe(false,600,gap));
        assertFalse(w.dead());
        assertEquals(DeathRegion.Watch.Status.NORMAL,w.observe(null,700,gap));
        // Screenshot cadence: matches 0.9 s apart confirm with the screenshot gap, not with the grid gap.
        var g=new DeathRegion.Watch();
        g.observe(true,1000,gap);assertEquals(DeathRegion.Watch.Status.PENDING,g.observe(true,2100,gap));
        var s=new DeathRegion.Watch();
        s.observe(true,1000,DeathRegion.SHOT_GAP);assertEquals(DeathRegion.Watch.Status.CONFIRMED,s.observe(true,1900,DeathRegion.SHOT_GAP));
        var m=new DeathRegion.Watch();m.markDead();assertEquals(DeathRegion.Watch.Status.DEAD,m.current());
    }
    @Test public void comparisonCostIsSmall(){
        // Galaxy Z Fold7-like inner window; the panel region is 60% x 15% of it.
        int w=2184,h=1968;int[] dead=window(w,h,1,true,0xffc62828);
        var t=DeathRegion.create(PANEL,DeathRegion.Image.whole(dead,w,h),grid(dead,w,h),playGrids(),playShots()).template();
        int[] g=grid(dead,w,h);int[] box=DeathRegion.pixelBox(PANEL,w,h);int[] cut=new int[box[2]*box[3]];
        for(int y=0;y<box[3];y++)System.arraycopy(dead,(box[1]+y)*w+box[0],cut,y*box[2],box[2]);
        var img=new DeathRegion.Image(cut,box[2],box[3],box[0],box[1],w,h);
        for(int i=0;i<50;i++){t.gridDistance(g);t.shotDistance(img);}
        long a=System.nanoTime();for(int i=0;i<200;i++)t.gridDistance(g);
        long b=System.nanoTime();for(int i=0;i<20;i++)t.shotDistance(img);
        long c=System.nanoTime();
        double gridMs=(b-a)/200/1e6,shotMs=(c-b)/20/1e6;
        System.out.printf(java.util.Locale.ROOT,"Death region compare: grid %.3fms, screenshot cut %dx%d %.2fms%n",gridMs,box[2],box[3],shotMs);
        assertTrue(gridMs<5);assertTrue(shotMs<100);
    }
}
