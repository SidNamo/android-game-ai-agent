package com.sidnamo.aiagent;

/**
 * 1.0.20: where explicit touches (markers, tap mode) may land, as one pure rule.
 * Instead of fixed window fractions, only the real danger zones are avoided: the system gesture
 * areas (home swipe at the bottom, back swipes at the sides) and the status bar at the top, in
 * screen pixels. Where the game window does not overlap them, the window edge itself is the limit
 * (minus the few pixels the marker's colour patch needs). Without known gesture areas a small
 * fixed fallback margin of the display is used.
 */
final class TouchZone {
    /** Fallback margins (fraction of the display) when gesture areas are unknown. */
    static final float FALLBACK_LEFT=.03f, FALLBACK_TOP=.06f, FALLBACK_RIGHT=.03f, FALLBACK_BOTTOM=.04f;
    /** MarkerLayout.patch samples +-4 px on a frame whose long side is about 256 px; keep one px spare. */
    static final float PATCH_FRAME=256f, PATCH_HALF=5f;
    private TouchZone(){}

    /** Untouchable display insets in screen pixels; display is (0,0)-(displayW,displayH). */
    record Insets(int displayW,int displayH,int left,int top,int right,int bottom){
        boolean known(){
            return displayW>0&&displayH>0&&left>=0&&top>=0&&right>=0&&bottom>=0&&left+right<displayW&&top+bottom<displayH
                &&(left|top|right|bottom)!=0;
        }
        static Insets fallback(int displayW,int displayH){
            return new Insets(displayW,displayH,Math.round(displayW*FALLBACK_LEFT),Math.round(displayH*FALLBACK_TOP),
                Math.round(displayW*FALLBACK_RIGHT),Math.round(displayH*FALLBACK_BOTTOM));
        }
    }

    /** Allowed area in window-normalized coordinates; width/height give the window aspect for drag reach. */
    record Range(float minX,float minY,float maxX,float maxY,float width,float height){
        boolean contains(float x,float y){
            return Float.isFinite(x)&&Float.isFinite(y)&&x>=minX&&x<=maxX&&y>=minY&&y<=maxY;
        }
        boolean empty(){return !(minX<=maxX&&minY<=maxY);}
    }
    /** Structural check only (inside the window), for decoding saved layouts without screen context. */
    static final Range ANY=new Range(0,0,1,1,1,1);
    static final Range NONE=new Range(1,1,0,0,1,1);

    /** The allowed range for a game window (screen pixels) given the display insets (null = unknown). */
    static Range range(int left,int top,int right,int bottom,Insets insets){
        int w=right-left,h=bottom-top;
        if(w<=0||h<=0)return NONE;
        Insets z;
        if(insets!=null&&insets.known())z=insets;
        else if(insets!=null&&insets.displayW()>=right&&insets.displayH()>=bottom)z=Insets.fallback(insets.displayW(),insets.displayH());
        else z=Insets.fallback(right,bottom); // display unknown: assume the window reaches its edges
        float longSide=Math.max(w,h);
        float edgeX=PATCH_HALF*longSide/(PATCH_FRAME*w),edgeY=PATCH_HALF*longSide/(PATCH_FRAME*h);
        float minX=Math.max(edgeX,(z.left()-left)/(float)w);
        float maxX=Math.min(1-edgeX,(z.displayW()-z.right()-left)/(float)w);
        float minY=Math.max(edgeY,(z.top()-top)/(float)h);
        float maxY=Math.min(1-edgeY,(z.displayH()-z.bottom()-top)/(float)h);
        return new Range(minX,minY,maxX,maxY,w,h);
    }

    /** End point of one drag direction, with the existing radius scaling (radius of the shorter side). */
    static float endX(int[] d,float x,float radius,float width,float height){
        return x+d[0]*radius*Math.min(width,height)/width/scale(d);
    }
    static float endY(int[] d,float y,float radius,float width,float height){
        return y+d[1]*radius*Math.min(width,height)/height/scale(d);
    }
    private static float scale(int[] d){return (float)Math.max(1,Math.hypot(d[0],d[1]));}

    /** The one rule: the marker centre and every drag end point lie in the allowed range. */
    static boolean allowed(Range r,MarkerLayout.Kind kind,float x,float y,float radius){
        if(r==null||kind==null||!r.contains(x,y))return false;
        if(r==ANY)return true; // saved layouts: drag ends are filtered per frame against the real range
        for(int[] d:kind.directions)
            if(!r.contains(endX(d,x,radius,r.width(),r.height()),endY(d,y,radius,r.width(),r.height())))return false;
        return true;
    }

    /** Nearest allowed centre (for the editor drag); returns {x,y}. */
    static float[] clamp(Range r,MarkerLayout.Kind kind,float x,float y,float radius){
        float left=0,right=0,up=0,down=0;
        for(int[] d:kind.directions){
            float dx=endX(d,0,radius,r.width(),r.height()),dy=endY(d,0,radius,r.width(),r.height());
            left=Math.max(left,-dx);right=Math.max(right,dx);up=Math.max(up,-dy);down=Math.max(down,dy);
        }
        // A hair inside, so float rounding of the end point does not fail allowed() on the boundary.
        final float e=1e-5f;
        float lo=r.minX()+left+e,hi=r.maxX()-right-e,top=r.minY()+up+e,bottom=r.maxY()-down-e;
        float nx=lo>hi?(lo+hi)/2:Math.max(lo,Math.min(hi,x));
        float ny=top>bottom?(top+bottom)/2:Math.max(top,Math.min(bottom,y));
        return new float[]{nx,ny};
    }
}
