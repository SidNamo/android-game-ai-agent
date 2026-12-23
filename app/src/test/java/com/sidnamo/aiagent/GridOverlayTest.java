package com.sidnamo.aiagent;

import static org.junit.Assert.*;

import android.view.accessibility.AccessibilityWindowInfo;
import java.nio.ByteBuffer;
import java.util.Random;
import org.junit.Test;

/** 1.0.14: the grid overlay draws exactly the policy cells and never changes what the policy reads. */
public class GridOverlayTest {
    /** The pre-1.0.14 sampler of ProjectionCaptureService, kept verbatim as the reference. */
    private static int[] legacySample(ByteBuffer buffer,int stride,int pixel,int iw,int ih,int displayW,int displayH,double left,double top,double right,double bottom){
        int side=FineEncoder.SIDE;int[] grid=new int[FineEncoder.PIXELS];
        double cellW=(right-left)/side,cellH=(bottom-top)/side;
        double fx=iw/(double)displayW,fy=ih/(double)displayH;
        int limit=buffer.limit();
        for(int y=0;y<side;y++)for(int x=0;x<side;x++){
            int rr=0,gg=0,bb=0;
            for(int j=0;j<2;j++)for(int k=0;k<2;k++){
                double sx=left+(x+(k+.5)/2)*cellW,sy=top+(y+(j+.5)/2)*cellH;
                int px=Math.min(iw-1,(int)(sx*fx)),py=Math.min(ih-1,(int)(sy*fy));
                int offset=py*stride+px*pixel;
                if(offset<0||offset+2>=limit)return null;
                rr+=buffer.get(offset)&255;gg+=buffer.get(offset+1)&255;bb+=buffer.get(offset+2)&255;
            }
            grid[y*side+x]=0xff000000|(rr/4)<<16|(gg/4)<<8|(bb/4);
        }
        return grid;
    }
    /** Display-size test picture: random coloured blocks and gradients. */
    static int[] picture(int w,int h,long seed){
        var rnd=new Random(seed);int[] px=new int[w*h];
        for(int y=0;y<h;y++)for(int x=0;x<w;x++)px[y*w+x]=0xff000000|((x*255/w)<<16)|((y*255/h)<<8)|((x+y)&255);
        for(int b=0;b<60;b++){
            int bw=10+rnd.nextInt(w/6),bh=10+rnd.nextInt(h/6),bx=rnd.nextInt(w-bw),by=rnd.nextInt(h-bh),c=0xff000000|rnd.nextInt(0xffffff);
            for(int y=by;y<by+bh;y++)for(int x=bx;x<bx+bw;x++)px[y*w+x]=c;
        }
        return px;
    }
    static int blend(int under,int over){
        int a=over>>>24;
        int r=(((over>>16)&255)*a+((under>>16)&255)*(255-a))/255,g=(((over>>8)&255)*a+((under>>8)&255)*(255-a))/255,b=((over&255)*a+(under&255)*(255-a))/255;
        return 0xff000000|r<<16|g<<8|b;
    }
    /** Draws the overlay exactly like GridOverlay.GridView (1px lines on GridGeometry.linePixel). */
    private static int[] withGrid(int[] display,int dw,int dh,int left,int top,int right,int bottom,boolean blankRows){
        int[] out=display.clone();
        int[] xs=GridOverlay.lines(left,right),ys=GridOverlay.lines(top,bottom);
        int edge=blankRows?ys[FineEncoder.BLANK_ROWS]:-1;
        for(int i=0;i<ys.length;i++){int y=top+ys[i];int c=blankRows&&i<=FineEncoder.BLANK_ROWS?GridOverlay.BLANK_LINE:GridOverlay.LINE;
            for(int x=left;x<right;x++)out[y*dw+x]=blend(out[y*dw+x],c);}
        for(int xr:xs){int x=left+xr;
            for(int y=top;y<bottom;y++)out[y*dw+x]=blend(out[y*dw+x],y-top<edge?GridOverlay.BLANK_LINE:GridOverlay.LINE);}
        return out;
    }
    /** Area-averaging downscale (exact pixel coverage). */
    static int[] area(int[] src,int sw,int sh,int dw,int dh){
        int[] out=new int[dw*dh];double fx=sw/(double)dw,fy=sh/(double)dh;
        for(int y=0;y<dh;y++)for(int x=0;x<dw;x++){
            double x0=x*fx,x1=(x+1)*fx,y0=y*fy,y1=(y+1)*fy,r=0,g=0,b=0,wsum=0;
            for(int sy=(int)Math.floor(y0);sy<Math.min(sh,(int)Math.ceil(y1));sy++){
                double wy=Math.min(y1,sy+1)-Math.max(y0,sy);
                for(int sx=(int)Math.floor(x0);sx<Math.min(sw,(int)Math.ceil(x1));sx++){
                    double w=wy*(Math.min(x1,sx+1)-Math.max(x0,sx));int p=src[sy*sw+sx];
                    r+=w*((p>>16)&255);g+=w*((p>>8)&255);b+=w*(p&255);wsum+=w;
                }
            }
            out[y*dw+x]=0xff000000|(int)Math.round(r/wsum)<<16|(int)Math.round(g/wsum)<<8|(int)Math.round(b/wsum);
        }
        return out;
    }
    /** Bilinear downscale (GPU-style: one 2x2 tap at each destination centre). */
    static int[] bilinear(int[] src,int sw,int sh,int dw,int dh){
        int[] out=new int[dw*dh];
        for(int y=0;y<dh;y++)for(int x=0;x<dw;x++){
            double sx=(x+.5)*sw/dw-.5,sy=(y+.5)*sh/dh-.5;
            int x0=Math.max(0,(int)Math.floor(sx)),y0=Math.max(0,(int)Math.floor(sy)),x1=Math.min(sw-1,x0+1),y1=Math.min(sh-1,y0+1);
            double ax=Math.max(0,Math.min(1,sx-x0)),ay=Math.max(0,Math.min(1,sy-y0));
            int c=0xff000000;
            for(int sh2=16;sh2>=0;sh2-=8){
                double v=(1-ay)*((1-ax)*((src[y0*sw+x0]>>sh2)&255)+ax*((src[y0*sw+x1]>>sh2)&255))+ay*((1-ax)*((src[y1*sw+x0]>>sh2)&255)+ax*((src[y1*sw+x1]>>sh2)&255));
                c|=((int)Math.round(v)&255)<<sh2;
            }
            out[y*dw+x]=c;
        }
        return out;
    }
    static ByteBuffer rgba(int[] px,int w,int h,int stride){
        ByteBuffer b=ByteBuffer.allocate(stride*h);
        for(int y=0;y<h;y++)for(int x=0;x<w;x++){int p=px[y*w+x],o=y*stride+x*4;b.put(o,(byte)(p>>16));b.put(o+1,(byte)(p>>8));b.put(o+2,(byte)p);b.put(o+3,(byte)255);}
        return b;
    }
    private static boolean sameEncoding(int dw,int dh,int left,int top,int right,int bottom,boolean bilinear,long seed){
        int[] stream=GridGeometry.streamSize(dw,dh);int iw=stream[0],ih=stream[1],stride=iw*4+16;
        int[] display=picture(dw,dh,seed);
        int[] lined=withGrid(display,dw,dh,left,top,right,bottom,true);
        int[] a=bilinear?bilinear(display,dw,dh,iw,ih):area(display,dw,dh,iw,ih);
        int[] b=bilinear?bilinear(lined,dw,dh,iw,ih):area(lined,dw,dh,iw,ih);
        int[] plain=GridGeometry.sample(rgba(a,iw,ih,stride),stride,4,iw,ih,dw,dh,left,top,right,bottom);
        int[] grid=GridGeometry.sample(rgba(b,iw,ih,stride),stride,4,iw,ih,dw,dh,left,top,right,bottom);
        boolean same=java.util.Arrays.equals(plain,grid);
        if(same){
            var fa=FineEncoder.frame(plain,FineEncoder.BLANK_ROWS);var fb=FineEncoder.frame(grid,FineEncoder.BLANK_ROWS);
            assertArrayEquals(fa.lum(),fb.lum());assertArrayEquals(fa.rb(),fb.rb());assertArrayEquals(fa.gm(),fb.gm());
        }
        return same;
    }

    @Test public void samplerIsTheSameAsBefore(){
        int dw=2176,dh=1812,iw=640,ih=533,stride=iw*4;
        var rnd=new Random(4);int[] img=new int[iw*ih];for(int i=0;i<img.length;i++)img[i]=0xff000000|rnd.nextInt(0xffffff);
        var buf=rgba(img,iw,ih,stride);
        for(int[] r:new int[][]{{0,0,dw,dh},{100,200,1100,1700},{1088,0,2176,1812},{3,7,1999,1805}})
            assertArrayEquals(legacySample(buf,stride,4,iw,ih,dw,dh,r[0],r[1],r[2],r[3]),GridGeometry.sample(buf,stride,4,iw,ih,dw,dh,r[0],r[1],r[2],r[3]));
        assertArrayEquals(new int[]{640,533},GridGeometry.streamSize(dw,dh));
    }
    @Test public void linesAreTheCellBoundariesBetweenSamplePoints(){
        for(int[] r:new int[][]{{0,2176},{100,1100},{37,1811},{0,1080}}){
            int[] lines=GridOverlay.lines(r[0],r[1]);
            assertEquals(65,lines.length);assertEquals(0,lines[0]);assertEquals(r[1]-r[0]-1,lines[64]);
            for(int i=0;i<=64;i++){
                assertEquals(GridGeometry.linePixel(r[0],r[1],i)-r[0],lines[i]);
                assertTrue(Math.abs(r[0]+lines[i]-GridGeometry.boundary(r[0],r[1],i))<1.0001);
                // Every line lies strictly between the last sample of cell i-1 and the first sample of cell i.
                if(i>0)assertTrue(GridGeometry.samplePoint(r[0],r[1],i-1,1)<r[0]+lines[i]);
                if(i<64)assertTrue(GridGeometry.samplePoint(r[0],r[1],i,0)>r[0]+lines[i]+1||i==0&&GridGeometry.samplePoint(r[0],r[1],0,0)>=r[0]);
            }
        }
    }
    @Test public void gridLinesNeverChangeThePolicyInputOnTypicalScreens(){
        // Fold7 inner screen (whole window, split half, offset window) at the 640px stream size.
        int[][] cases={{2176,1812,0,0,2176,1812},{2176,1812,0,0,1088,1812},{2176,1812,1088,0,2176,1812},{2176,1812,120,96,2056,1716},{1812,2176,0,0,1812,2176}};
        for(int[] c:cases){
            int[] stream=GridGeometry.streamSize(c[0],c[1]);
            assertTrue(java.util.Arrays.toString(c),GridGeometry.safe(c[2],c[3],c[4],c[5],c[0],c[1],stream[0],stream[1]));
            for(boolean bil:new boolean[]{false,true})
                assertTrue("lines leaked into samples "+java.util.Arrays.toString(c)+" bilinear="+bil,sameEncoding(c[0],c[1],c[2],c[3],c[4],c[5],bil,c[4]*7L+c[5]));
        }
    }
    @Test public void tooNarrowCellsAreReportedUnsafe(){
        // Cover screen portrait 1080x2520: cells ~4 stream px wide, samples sit next to the lines.
        int[] s=GridGeometry.streamSize(1080,2520);
        assertFalse(GridGeometry.safe(0,0,1080,2520,1080,2520,s[0],s[1]));
        // A small window: even fewer stream pixels per cell.
        int[] f=GridGeometry.streamSize(2176,1812);
        assertFalse(GridGeometry.safe(0,0,500,400,2176,1812,f[0],f[1]));
        // Where it is unsafe the lines really can reach a sample (the check is not vacuous).
        assertFalse(sameEncoding(1080,2520,0,0,1080,2520,true,5)&&sameEncoding(1080,2520,0,0,1080,2520,false,5));
        // Unknown stream size is never assumed safe.
        assertFalse(GridGeometry.safe(0,0,10,10,10,10,0,0));
    }
    @Test public void onlyOurGridWindowIsExempt(){
        int overlay=AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY;
        int[] grid={0,0,2176,1812};
        assertTrue(GridOverlay.ownGrid(overlay,GridOverlay.MARKER,null,"me","me",new int[]{0,0,2176,1812},grid,true));
        assertTrue(GridOverlay.ownGrid(overlay,null,GridOverlay.MARKER,null,"me",new int[]{0,0,0,0},grid,true));          // untouchable: empty bounds
        assertFalse(GridOverlay.ownGrid(overlay,GridOverlay.MARKER,null,"me","me",new int[]{0,0,2176,1812},grid,false));  // grid hidden
        assertFalse(GridOverlay.ownGrid(overlay,GridOverlay.MARKER,null,"other.app","me",null,grid,true));                 // someone else's window
        assertFalse(GridOverlay.ownGrid(overlay,"Bar",null,"me","me",new int[]{1800,30,2176,300},grid,true));              // our control bar is not exempt
        assertFalse(GridOverlay.ownGrid(overlay,GridOverlay.MARKER,null,"me","me",new int[]{0,0,2200,1812},grid,true));    // larger than the grid
        assertFalse(GridOverlay.ownGrid(AccessibilityWindowInfo.TYPE_APPLICATION,GridOverlay.MARKER,null,"me","me",null,grid,true));
        assertFalse(GridOverlay.ownGrid(AccessibilityWindowInfo.TYPE_SYSTEM,GridOverlay.MARKER,null,null,"me",null,grid,true));
        assertFalse(GridOverlay.ownGrid(overlay,GridOverlay.MARKER,null,"me","me",null,null,true));
    }
}
