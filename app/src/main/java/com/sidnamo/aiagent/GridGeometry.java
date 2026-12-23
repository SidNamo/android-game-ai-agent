package com.sidnamo.aiagent;

import java.nio.ByteBuffer;

/**
 * 1.0.14: the single definition of how the screen-share lane cuts the game window into the 64x64
 * policy grid. {@link ProjectionCaptureService} samples with {@link #sample}; the on-screen grid
 * overlay draws its lines with {@link #linePixel}; {@link #safe} checks that no sample point can read
 * a stream pixel the 1px overlay lines may reach through the capture downscale (area or bilinear).
 *
 * <p>Cell x of a range [lo,hi) covers [lo+x*w, lo+(x+1)*w) with w=(hi-lo)/64. Each cell is read at
 * SUB x SUB points at (x+(k+.5)/SUB)*w, i.e. a quarter cell away from the cell boundary.
 */
final class GridGeometry {
    static final int SIDE=FineEncoder.SIDE, SUB=2;
    /**
     * Clearance, in stream pixels, kept between a sampled stream pixel [c,c+1) and the stream footprint
     * [l*f,(l+1)*f) of a 1px line at display pixel l. Area averaging only mixes pixels that overlap the
     * line; bilinear filtering (the compositor's downscale, no mipmaps) reads within one display pixel
     * (&lt;= one stream pixel when downscaling) of a stream pixel's centre, i.e. within [c-0.5,c+1.5].
     */
    static final double MARGIN=.5;
    /** Display coordinate of sample k (0..SUB-1) inside cell c of [lo,hi). */
    static double samplePoint(double lo,double hi,int cell,int k){
        return lo+(cell+(k+.5)/SUB)*((hi-lo)/SIDE);
    }
    /** Exact display coordinate of boundary i (0..SIDE) of [lo,hi). */
    static double boundary(double lo,double hi,int i){return lo+i*((hi-lo)/SIDE);}
    /** Integer display pixel column/row on which line i is drawn (1px wide), kept inside [lo,hi). */
    static int linePixel(double lo,double hi,int i){
        int p=(int)Math.floor(boundary(lo,hi,i));
        return Math.max((int)Math.ceil(lo),Math.min((int)Math.ceil(hi)-1,p));
    }
    /** Capture pixel that the stream sampler reads for a display coordinate (same arithmetic as {@link #sample}). */
    static int capturePixel(double display,double factor,int size){return Math.min(size-1,(int)(display*factor));}

    /**
     * True if, along one axis, every sampled stream pixel keeps {@link #MARGIN} stream pixels of
     * clearance from the stream footprint of every 1px grid line. factor = stream size / display size.
     */
    static boolean axisSafe(double lo,double hi,double factor,int size){
        if(!(hi>lo)||!(factor>0)||size<1)return false;
        int lines=SIDE+1;double[] from=new double[lines],to=new double[lines];
        for(int i=0;i<lines;i++){int l=linePixel(lo,hi,i);from[i]=l*factor;to[i]=(l+1)*factor;}
        for(int c=0;c<SIDE;c++)for(int k=0;k<SUB;k++){
            int px=capturePixel(samplePoint(lo,hi,c,k),factor,size);
            // Lines c and c+1 bound the cell; the neighbours are checked too for very small cells.
            for(int i=Math.max(0,c-1);i<=Math.min(SIDE,c+2);i++)if(px-MARGIN<to[i]&&px+1+MARGIN>from[i])return false;
        }
        return true;
    }
    /** Both axes of a scope (display window rectangle, stream image iw x ih for a display dw x dh). */
    static boolean safe(int left,int top,int right,int bottom,int dw,int dh,int iw,int ih){
        if(dw<=0||dh<=0||iw<=0||ih<=0)return false;
        return axisSafe(left,right,iw/(double)dw,iw)&&axisSafe(top,bottom,ih/(double)dh,ih);
    }
    /**
     * 1.0.15: the display rectangle {left,top,right,bottom} the policy grid is cut from: the game window,
     * or the learning view inside it. The stream sampler, the grid overlay and the safety check all use
     * this one function, so the drawn cells are the sampled cells.
     */
    static double[] area(double left,double top,double right,double bottom,ScoreRegion.Rect view){
        if(view==null)return new double[]{left,top,right,bottom};
        double w=right-left,h=bottom-top;
        return new double[]{left+view.left()*w,top+view.top()*h,left+view.right()*w,top+view.bottom()*h};
    }
    static double[] area(ProjectionFeed.Scope s){return area(s.left(),s.top(),s.right(),s.bottom(),s.view());}
    /**
     * Every stream pixel read for learning or judging stays clear of the drawn lines. Without a view this
     * is the 1.0.14 rule. With a learning view the overlay draws the view's cells, so (1) the view grid's
     * own samples ({@link #viewSafe}) and (2) the whole-window grid's samples (death region, gameplay
     * references) must both keep {@link #MARGIN} from the view lines ({@link #crossSafe}).
     */
    static boolean safe(ProjectionFeed.Scope s,int iw,int ih){
        if(s==null)return false;
        if(s.view()==null)return safe(s.left(),s.top(),s.right(),s.bottom(),s.displayW(),s.displayH(),iw,ih);
        return viewSafe(s,iw,ih)&&wholeSafe(s,iw,ih);
    }
    /** The policy (view) grid's samples against its own lines. */
    static boolean viewSafe(ProjectionFeed.Scope s,int iw,int ih){
        if(s==null||s.displayW()<=0||s.displayH()<=0||iw<=0||ih<=0)return false;
        double[] a=area(s);
        return axisSafe(a[0],a[2],iw/(double)s.displayW(),iw)&&axisSafe(a[1],a[3],ih/(double)s.displayH(),ih);
    }
    /** The whole-window grid's samples against the lines drawn for the scope (its own, or the view's). */
    static boolean wholeSafe(ProjectionFeed.Scope s,int iw,int ih){
        if(s==null||s.displayW()<=0||s.displayH()<=0||iw<=0||ih<=0)return false;
        if(s.view()==null)return safe(s.left(),s.top(),s.right(),s.bottom(),s.displayW(),s.displayH(),iw,ih);
        double[] a=area(s);
        return crossSafe(new double[]{s.left(),s.top(),s.right(),s.bottom()},a,iw/(double)s.displayW(),ih/(double)s.displayH(),iw,ih);
    }
    /**
     * True if no sample of the grid cut from display rectangle samples={l,t,r,b} reads a stream pixel
     * within {@link #MARGIN} of a 1px line of the grid cut from lines={l,t,r,b}. Lines span only their
     * grid (vertical lines from line row 0 to row 64, horizontal from column 0 to 64), so a sample is hit
     * only if it is near a vertical line in x while inside the lines' y extent, or vice versa.
     */
    static boolean crossSafe(double[] samples,double[] lines,double fx,double fy,int iw,int ih){
        if(!(fx>0)||!(fy>0)||iw<1||ih<1)return false;
        boolean[][] x=axisHits(samples[0],samples[2],lines[0],lines[2],fx,iw),y=axisHits(samples[1],samples[3],lines[1],lines[3],fy,ih);
        // x[0]: some x sample near a vertical line; x[1]: some x sample inside the horizontal lines' x extent.
        return !(x[0][0]&&y[1][0])&&!(y[0][0]&&x[1][0]);
    }
    private static boolean[][] axisHits(double sLo,double sHi,double lLo,double lHi,double factor,int size){
        int lines=SIDE+1;double[] from=new double[lines],to=new double[lines];
        for(int i=0;i<lines;i++){int l=linePixel(lLo,lHi,i);from[i]=l*factor;to[i]=(l+1)*factor;}
        double extentFrom=from[0],extentTo=to[SIDE];
        boolean near=false,inside=false;
        for(int c=0;c<SIDE;c++)for(int k=0;k<SUB;k++){
            int px=capturePixel(samplePoint(sLo,sHi,c,k),factor,size);
            if(px-MARGIN<extentTo&&px+1+MARGIN>extentFrom)inside=true;
            if(!near)for(int i=0;i<lines;i++)if(px-MARGIN<to[i]&&px+1+MARGIN>from[i]){near=true;break;}
        }
        return new boolean[][]{{near},{inside}};
    }
    /** Stream image size for a display, as {@link ProjectionCaptureService} configures it (longest side 640). */
    static int[] streamSize(int dw,int dh){
        double scale=Math.min(1,640.0/Math.max(dw,dh));
        return new int[]{Math.max(16,(int)Math.round(dw*scale)),Math.max(16,(int)Math.round(dh*scale))};
    }

    /**
     * 64x64 ARGB grid of the display rectangle [left,right)x[top,bottom) from an RGBA stream buffer
     * (iw x ih, row stride, pixel stride &gt;= 4); null if the buffer is shorter than expected.
     */
    static int[] sample(ByteBuffer buffer,int stride,int pixel,int iw,int ih,int displayW,int displayH,double left,double top,double right,double bottom){
        int[] grid=new int[SIDE*SIDE];
        double fx=iw/(double)displayW,fy=ih/(double)displayH;
        int limit=buffer.limit();
        int[] xs=new int[SIDE*SUB],ys=new int[SIDE*SUB];
        for(int c=0;c<SIDE;c++)for(int k=0;k<SUB;k++){
            xs[c*SUB+k]=capturePixel(samplePoint(left,right,c,k),fx,iw);
            ys[c*SUB+k]=capturePixel(samplePoint(top,bottom,c,k),fy,ih);
        }
        for(int y=0;y<SIDE;y++)for(int x=0;x<SIDE;x++){
            int rr=0,gg=0,bb=0;
            for(int j=0;j<SUB;j++)for(int k=0;k<SUB;k++){
                int offset=ys[y*SUB+j]*stride+xs[x*SUB+k]*pixel;
                if(offset<0||offset+2>=limit)return null;
                rr+=buffer.get(offset)&255;gg+=buffer.get(offset+1)&255;bb+=buffer.get(offset+2)&255;
            }
            int n=SUB*SUB;
            grid[y*SIDE+x]=0xff000000|(rr/n)<<16|(gg/n)<<8|(bb/n);
        }
        return grid;
    }
    private GridGeometry(){}
}
