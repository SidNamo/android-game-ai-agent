package com.sidnamo.aiagent;

import static org.junit.Assert.*;

import java.nio.ByteBuffer;
import java.util.HashMap;
import org.junit.Test;

/** 1.0.15: the learning view is back, per game, and the grid overlay draws exactly the cells the AI sees. */
public class LearningViewTest {
    private static final ScoreRegion.Rect V=new ScoreRegion.Rect(.2f,.1f,.7f,.9f);

    @Test public void cropAndCoordinatesAsIn1013(){
        assertTrue(LearningView.valid(V));
        assertFalse(LearningView.valid(new ScoreRegion.Rect(.2f,.1f,.25f,.9f)));          // under 10% wide
        assertNull(LearningView.normalize(new ScoreRegion.Rect(0,0,1,1)));                 // whole window == no view
        assertEquals("",LearningView.suffix(null));
        assertEquals("_v200100700900",LearningView.suffix(V));                              // 1.0.13 model namespace
        assertNotEquals(LearningView.suffix(V),LearningView.suffix(new ScoreRegion.Rect(.2f,.1f,.7f,.8f)));
        assertEquals("학습 범위: 전체",LearningView.label(null));
        assertEquals("학습 범위: 지정 (20%,10% 50×80%)",LearningView.label(V));
        assertEquals(V,LearningView.decode(LearningView.encode(V)));
        assertNull(LearningView.decode("1:0,0,1,1"));assertNull(LearningView.decode("x"));assertNull(LearningView.decode(null));
        float[] w=LearningView.toWindow(V,.5f,.5f);assertEquals(.45f,w[0],1e-6);assertEquals(.5f,w[1],1e-6);
        float[] back=LearningView.toView(V,w[0],w[1]);assertEquals(.5f,back[0],1e-6);assertEquals(.5f,back[1],1e-6);
        var r=LearningView.toWindow(V,new RegionTracker.Region(3,0,1,.1f,.2f,.1f,-.1f));
        assertEquals(3,r.id());assertEquals(.2f,r.x(),1e-6);assertEquals(.9f,r.y(),1e-6);assertEquals(.05f,r.dx(),1e-6);assertEquals(.1f*.5f*.8f,r.size(),1e-6);
        // A 200x100 window: left half red, right half blue; a view over the right half is all blue, stretched to 64x64.
        int W=200,H=100;int[] win=new int[W*H];
        for(int y=0;y<H;y++)for(int x=0;x<W;x++)win[y*W+x]=x<100?0xffff0000:0xff0000ff;
        int[] full=LearningView.grid(win,W,H,null),right=LearningView.grid(win,W,H,new ScoreRegion.Rect(.5f,0,1,1));
        assertEquals(4096,full.length);assertEquals(0xffff0000,full[0]);assertEquals(0xff0000ff,full[63]);
        for(int px:right)assertEquals(0xff0000ff,px);
        assertArrayEquals(new int[]{100,0,100,100},LearningView.pixelBox(new ScoreRegion.Rect(.5f,0,1,1),W,H));
        assertArrayEquals(new int[]{0,0,W,H},LearningView.pixelBox(null,W,H));
        var scope=new ProjectionFeed.Scope("g",1,1,0,0,10,10,10,10,V);
        assertTrue(scope.valid());assertNotEquals(scope,new ProjectionFeed.Scope("g",1,1,0,0,10,10,10,10));
        assertFalse(new ProjectionFeed.Scope("g",1,1,0,0,10,10,10,10,new ScoreRegion.Rect(0,0,.05f,1)).valid());
        // Blanked status-bar rows only when the view starts at the window top.
        assertEquals(FineEncoder.BLANK_ROWS,LearningView.blankRows(null));
        assertEquals(FineEncoder.BLANK_ROWS,LearningView.blankRows(new ScoreRegion.Rect(.1f,0,.9f,.8f)));
        assertEquals(0,LearningView.blankRows(V));
    }

    @Test public void eachGameHasItsOwnViewAndSwitchesImmediately(){
        // learn_view_v1 as written by 1.0.13: key "<package>_<W>x<H>", value "1:l,t,r,b".
        var saved=new HashMap<String,String>();
        saved.put("com.game.a_2176x1812","1:0.2,0.1,0.7,0.9");
        saved.put(LearningView.profile("com.game.b",1080,2520),LearningView.encode(new ScoreRegion.Rect(0,.2f,1,.8f)));
        saved.put("com.game.c_1080x2520","garbage");
        assertEquals("com.game.a_2176x1812",LearningView.profile("com.game.a",2176,1812));
        var a=LearningView.forGame(saved::get,"com.game.a",2176,1812);
        assertEquals(V,a);assertEquals("_v200100700900",LearningView.suffix(a));                // the 1.0.13 range model is resumed
        assertEquals(new ScoreRegion.Rect(0,.2f,1,.8f),LearningView.forGame(saved::get,"com.game.b",1080,2520));
        // Same game, other window size (fold/unfold, split screen): no view there = whole window.
        assertNull(LearningView.forGame(saved::get,"com.game.a",1080,2520));
        // Another game without a view, or with an unreadable value: whole window.
        assertNull(LearningView.forGame(saved::get,"com.game.z",2176,1812));
        assertNull(LearningView.forGame(saved::get,"com.game.c",1080,2520));
        // Switching back and forth gives each game its own view and model namespace.
        String ka="com.game.a_2176x1812_fast_named_conv1"+LearningView.suffix(LearningView.forGame(saved::get,"com.game.a",2176,1812));
        String kz="com.game.z_2176x1812_fast_named_conv1"+LearningView.suffix(LearningView.forGame(saved::get,"com.game.z",2176,1812));
        assertEquals("com.game.a_2176x1812_fast_named_conv1_v200100700900",ka);
        assertEquals("com.game.z_2176x1812_fast_named_conv1",kz);
    }

    @Test public void boardShowsTheViewRow(){
        var b=new StatusBoard(java.time.ZoneOffset.UTC);
        int row=StatusBoard.ROWS.indexOf("학습 범위");
        assertTrue(row>=0);assertTrue(row<StatusBoard.ROWS.indexOf("최근 이벤트"));
        assertEquals("학습 범위: 전체",b.rows(0).get(row));
        b.view(LearningView.label(V));
        assertEquals("학습 범위: 지정 (20%,10% 50×80%)",b.rows(0).get(row));
        assertEquals(LearningView.label(V),b.rows(0).get(row));
        assertFalse(b.collapsed().contains("범위"));                                         // folded line unchanged
        b.view(LearningView.label(null));assertEquals("학습 범위: 전체",b.rows(0).get(row));
        b.view(LearningView.label(V));b.reset();assertEquals("학습 범위: 전체",b.rows(0).get(row));
    }

    @Test public void areaIsTheViewInDisplayPixels(){
        var s=new ProjectionFeed.Scope("g",1,1,100,50,1100,1050,1200,1200,V);
        assertArrayEquals(new double[]{300,150,800,950},GridGeometry.area(s),1e-3);
        assertArrayEquals(new double[]{100,50,1100,1050},GridGeometry.area(new ProjectionFeed.Scope("g",1,1,100,50,1100,1050,1200,1200)),0);
    }

    /**
     * With a view, the overlay lines are the boundaries of the cells the stream sampler reads: every
     * sample of view cell i lies strictly between overlay lines i and i+1, and a picture coloured per
     * view cell is read back cell for cell by the same sampling call ProjectionCaptureService makes.
     */
    @Test public void gridDrawsTheSampledViewCells(){
        int dw=640,dh=533;                                   // display == stream: no downscale, exact pixels
        var scope=new ProjectionFeed.Scope("g",1,1,0,0,dw,dh,dw,dh,new ScoreRegion.Rect(.25f,.2f,.95f,.9f));
        double[] a=GridGeometry.area(scope);
        int[] xs=GridOverlay.lines(a[0],a[2],scope.left()),ys=GridOverlay.lines(a[1],a[3],scope.top());
        for(int i=0;i<GridGeometry.SIDE;i++)for(int k=0;k<GridGeometry.SUB;k++){
            double sx=GridGeometry.samplePoint(a[0],a[2],i,k),sy=GridGeometry.samplePoint(a[1],a[3],i,k);
            assertTrue(scope.left()+xs[i]+1<=Math.floor(sx)||i==0&&Math.floor(sx)>=Math.ceil(a[0]));
            assertTrue(Math.floor(sx)<scope.left()+xs[i+1]);
            assertTrue(scope.top()+ys[i]+1<=Math.floor(sy)||i==0&&Math.floor(sy)>=Math.ceil(a[1]));
            assertTrue(Math.floor(sy)<scope.top()+ys[i+1]);
        }
        // Colour each display pixel by the view cell it belongs to (outside the view: grey).
        int[] px=new int[dw*dh];
        for(int y=0;y<dh;y++)for(int x=0;x<dw;x++){
            int cx=cell(x,a[0],a[2]),cy=cell(y,a[1],a[3]);
            px[y*dw+x]=cx<0||cy<0?0xff808080:0xff000000|cx<<16|cy<<8|((cx+cy)&255);
        }
        ByteBuffer buf=GridOverlayTest.rgba(px,dw,dh,dw*4);
        int[] view=GridGeometry.sample(buf,dw*4,4,dw,dh,dw,dh,a[0],a[1],a[2],a[3]);
        for(int y=0;y<64;y++)for(int x=0;x<64;x++)assertEquals("cell "+x+","+y,0xff000000|x<<16|y<<8|((x+y)&255),view[y*64+x]);
        // The policy input is exactly that grid (status rows blanked only at the window top).
        var fine=FineEncoder.frame(view,LearningView.blankRows(scope.view()));
        assertEquals(4096,fine.lum().length);
    }
    private static int cell(int p,double lo,double hi){
        double c=(p+.5-lo)/((hi-lo)/64);
        return c<0||c>=64?-1:(int)Math.floor(c);
    }

    /** Draws the overlay like GridOverlay.GridView: 1px lines on the view's cell boundaries, spanning only the view. */
    private static int[] withViewGrid(int[] display,int dw,ProjectionFeed.Scope s,boolean blank){
        int[] out=display.clone();double[] a=GridGeometry.area(s);
        int[] xs=GridOverlay.lines(a[0],a[2],s.left()),ys=GridOverlay.lines(a[1],a[3],s.top());
        int x0=s.left()+xs[0],x1=s.left()+xs[64]+1,y0=s.top()+ys[0],y1=s.top()+ys[64]+1;
        int edge=blank?s.top()+ys[FineEncoder.BLANK_ROWS]:-1;
        for(int i=0;i<ys.length;i++){int y=s.top()+ys[i];int c=blank&&i<=FineEncoder.BLANK_ROWS?GridOverlay.BLANK_LINE:GridOverlay.LINE;
            for(int x=x0;x<x1;x++)out[y*dw+x]=GridOverlayTest.blend(out[y*dw+x],c);}
        for(int xr:xs){int x=s.left()+xr;
            for(int y=y0;y<y1;y++)out[y*dw+x]=GridOverlayTest.blend(out[y*dw+x],y<edge?GridOverlay.BLANK_LINE:GridOverlay.LINE);}
        return out;
    }
    /** Do the drawn view lines leave the view grid (policy) and the whole-window grid (judging) unchanged? */
    private static boolean[] unchanged(int dw,int dh,ProjectionFeed.Scope s,boolean bilinear,long seed){
        int[] stream=GridGeometry.streamSize(dw,dh);int iw=stream[0],ih=stream[1],stride=iw*4;
        int[] display=GridOverlayTest.picture(dw,dh,seed);
        int[] lined=withViewGrid(display,dw,s,LearningView.blankRows(s.view())>0);
        int[] p=bilinear?GridOverlayTest.bilinear(display,dw,dh,iw,ih):GridOverlayTest.area(display,dw,dh,iw,ih);
        int[] q=bilinear?GridOverlayTest.bilinear(lined,dw,dh,iw,ih):GridOverlayTest.area(lined,dw,dh,iw,ih);
        var bp=GridOverlayTest.rgba(p,iw,ih,stride);var bq=GridOverlayTest.rgba(q,iw,ih,stride);
        double[] a=GridGeometry.area(s);
        boolean view=java.util.Arrays.equals(GridGeometry.sample(bp,stride,4,iw,ih,dw,dh,a[0],a[1],a[2],a[3]),GridGeometry.sample(bq,stride,4,iw,ih,dw,dh,a[0],a[1],a[2],a[3]));
        boolean whole=java.util.Arrays.equals(GridGeometry.sample(bp,stride,4,iw,ih,dw,dh,s.left(),s.top(),s.right(),s.bottom()),GridGeometry.sample(bq,stride,4,iw,ih,dw,dh,s.left(),s.top(),s.right(),s.bottom()));
        return new boolean[]{view,whole};
    }
    /** Whenever the check says safe, the lines really are absent from what is learned/judged; the check is not vacuous. */
    @Test public void viewGridSafetyRuleHolds(){
        int dw=2176,dh=1812;int[] st=GridGeometry.streamSize(dw,dh);
        int safeView=0,unsafeView=0;
        ScoreRegion.Rect[] views={new ScoreRegion.Rect(0,0,.5f,1),new ScoreRegion.Rect(.1f,.1f,.9f,.9f),new ScoreRegion.Rect(.2f,.1f,.7f,.9f),
            new ScoreRegion.Rect(0,.25f,1,.75f),new ScoreRegion.Rect(.3f,.3f,.45f,.45f),new ScoreRegion.Rect(.05f,.5f,.95f,1)};
        for(var v:views){
            var s=new ProjectionFeed.Scope("g",1,1,0,0,dw,dh,dw,dh,v);
            boolean vs=GridGeometry.viewSafe(s,st[0],st[1]),ws=GridGeometry.wholeSafe(s,st[0],st[1]);
            assertEquals(vs&&ws,GridGeometry.safe(s,st[0],st[1]));
            for(boolean bil:new boolean[]{false,true}){
                boolean[] same=unchanged(dw,dh,s,bil,v.hashCode());
                if(vs)assertTrue("view lines leaked into view samples "+v+" bilinear="+bil,same[0]);
                if(ws)assertTrue("view lines leaked into whole-window samples "+v+" bilinear="+bil,same[1]);
            }
            if(vs)safeView++;else unsafeView++;
        }
        assertTrue("some typical views keep the policy samples clear",safeView>0);
        // A small view has narrow cells: reported unsafe, and the lines really can reach its samples.
        var small=new ProjectionFeed.Scope("g",1,1,0,0,dw,dh,dw,dh,new ScoreRegion.Rect(.3f,.3f,.45f,.45f));
        assertFalse(GridGeometry.viewSafe(small,st[0],st[1]));
        boolean[] a=unchanged(dw,dh,small,false,3),b=unchanged(dw,dh,small,true,3);
        assertFalse(a[0]&&b[0]);
        assertTrue(unsafeView>0);
        // Unknown stream size is never assumed safe; without a view the 1.0.14 rule is unchanged.
        assertFalse(GridGeometry.safe(new ProjectionFeed.Scope("g",1,1,0,0,dw,dh,dw,dh,V),0,0));
        var whole=new ProjectionFeed.Scope("g",1,1,0,0,dw,dh,dw,dh);
        assertEquals(GridGeometry.safe(0,0,dw,dh,dw,dh,st[0],st[1]),GridGeometry.safe(whole,st[0],st[1]));
        assertEquals(GridGeometry.safe(whole,st[0],st[1]),GridGeometry.wholeSafe(whole,st[0],st[1]));
    }
    /** Without a view the overlay draws the same lines as 1.0.14. */
    @Test public void wholeWindowGridUnchanged(){
        for(int[] r:new int[][]{{0,2176},{100,1100},{37,1811}})
            assertArrayEquals(GridOverlay.lines(r[0],r[1]),GridOverlay.lines((double)r[0],(double)r[1],r[0]));
        double[] a=GridGeometry.area(0,0,2176,1812,null);
        assertArrayEquals(new double[]{0,0,2176,1812},a,0);
    }
}
