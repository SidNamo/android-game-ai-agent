package com.sidnamo.aiagent;

import java.util.ArrayList;
import java.util.List;

/**
 * 1.0.19 pure rules (no Android types, unit tested) for our own overlay windows: the floating button,
 * its menu, the log window, the grid and the editors.
 *
 * <ul>
 * <li>Android 13 capture: the whole display is captured, cut to the game window ({@link #crop}) and every
 * rectangle drawn by one of our windows is painted over ({@link #cropMasks}, {@link #maskPixels}) so OCR,
 * pixel digits, death templates, button registration and safety comparisons never read our own UI
 * (for example the numbers in the log window).</li>
 * <li>Screen-share stream (all versions): 64x64 cells covered by our windows are painted over
 * ({@link #coveredCells}, {@link #maskGrid}), so the policy input never contains our buttons.</li>
 * <li>Placement: a dragged window is kept on screen after a fold/unfold or rotation ({@link #clamp}).</li>
 * </ul>
 * Rectangles are {left,top,right,bottom} in screen pixels (right/bottom exclusive).
 */
final class OwnOverlays {
    /** Colour painted over our own windows (opaque black). */
    static final int MASK=0xff000000;
    /** Long press that starts dragging the floating button or the log window. */
    static final long LONG_PRESS_MS=400;
    /** A press that moves more than this (px) before the long press is neither a tap nor a drag. */
    static final int TOUCH_SLOP=24;
    /** Stream frames this close to a move/show/hide of our windows may show them at the old place. */
    static final long SETTLE_MS=300;

    /**
     * Part of a full-display screenshot (shotW x shotH) that holds the game window: {x,y,w,h} in shot
     * pixels, the window bounds clipped to the shot; null when nothing of the window is inside.
     */
    static int[] crop(int shotW,int shotH,int left,int top,int right,int bottom){
        if(shotW<=0||shotH<=0)return null;
        int l=Math.max(0,left),t=Math.max(0,top),r=Math.min(shotW,right),b=Math.min(shotH,bottom);
        if(r<=l||b<=t)return null;
        return new int[]{l,t,r-l,b-t};
    }
    /** True when the crop is the whole window (same size as the window bounds). */
    static boolean whole(int[] crop,int left,int top,int right,int bottom){
        return crop!=null&&crop[0]==left&&crop[1]==top&&crop[2]==right-left&&crop[3]==bottom-top;
    }
    /**
     * Our window rectangles (screen pixels) moved into crop coordinates and clipped to the crop;
     * rectangles that miss the crop (or are empty / malformed) are dropped.
     */
    static List<int[]> cropMasks(int[] crop,List<int[]> screenRects){
        var out=new ArrayList<int[]>();
        if(crop==null||crop.length!=4||screenRects==null)return out;
        for(int[] r:screenRects){
            if(r==null||r.length!=4)continue;
            int l=Math.max(0,r[0]-crop[0]),t=Math.max(0,r[1]-crop[1]),rr=Math.min(crop[2],r[2]-crop[0]),b=Math.min(crop[3],r[3]-crop[1]);
            if(rr>l&&b>t)out.add(new int[]{l,t,rr,b});
        }
        return out;
    }
    /** Paints the rectangles (image coordinates, clipped) with {@link #MASK}; returns the pixels painted. */
    static int maskPixels(int[] px,int w,int h,List<int[]> rects){
        if(px==null||w<=0||h<=0||px.length<w*h||rects==null)return 0;
        int n=0;
        for(int[] r:rects){
            if(r==null||r.length!=4)continue;
            int l=Math.max(0,r[0]),t=Math.max(0,r[1]),rr=Math.min(w,r[2]),b=Math.min(h,r[3]);
            for(int y=t;y<b;y++)for(int x=l;x<rr;x++){px[y*w+x]=MASK;n++;}
        }
        return n;
    }
    /**
     * Cells of the 64x64 grid cut from display area {l,t,r,b} ({@link GridGeometry#area}) that touch any
     * rectangle (with one extra display pixel around it for the stream's downscale filter).
     */
    static boolean[] coveredCells(double[] area,List<int[]> rects){
        int side=GridGeometry.SIDE;boolean[] out=new boolean[side*side];
        if(area==null||area.length!=4||rects==null||!(area[2]>area[0])||!(area[3]>area[1]))return out;
        double cw=(area[2]-area[0])/side,ch=(area[3]-area[1])/side;
        for(int[] r:rects){
            if(r==null||r.length!=4||r[2]<=r[0]||r[3]<=r[1])continue;
            double l=r[0]-1,t=r[1]-1,rr=r[2]+1,b=r[3]+1;
            int x0=(int)Math.floor((l-area[0])/cw),x1=(int)Math.ceil((rr-area[0])/cw)-1;
            int y0=(int)Math.floor((t-area[1])/ch),y1=(int)Math.ceil((b-area[1])/ch)-1;
            x0=Math.max(0,x0);y0=Math.max(0,y0);x1=Math.min(side-1,x1);y1=Math.min(side-1,y1);
            for(int y=y0;y<=y1;y++)for(int x=x0;x<=x1;x++)out[y*side+x]=true;
        }
        return out;
    }
    /** Paints the covered cells of a 64x64 ARGB grid with {@link #MASK}; returns the number of cells painted. */
    static int maskGrid(int[] grid,double[] area,List<int[]> rects){
        if(grid==null||grid.length!=GridGeometry.SIDE*GridGeometry.SIDE||rects==null||rects.isEmpty())return 0;
        boolean[] c=coveredCells(area,rects);int n=0;
        for(int i=0;i<c.length;i++)if(c[i]){grid[i]=MASK;n++;}
        return n;
    }
    /** Top-left position {x,y} that keeps a w x h window fully on a screenW x screenH screen (top-left if it cannot fit). */
    static int[] clamp(int x,int y,int w,int h,int screenW,int screenH){
        int cx=Math.max(0,Math.min(Math.max(0,screenW-Math.max(0,w)),x));
        int cy=Math.max(0,Math.min(Math.max(0,screenH-Math.max(0,h)),y));
        return new int[]{cx,cy};
    }
    /**
     * Where the menu panel (mw x mh) opens next to the floating button at {bx,by,bw,bh}: to the left of
     * the button when it sits on the right half of the screen, otherwise to its right; top aligned with
     * the button and kept on screen.
     */
    static int[] menuPosition(int bx,int by,int bw,int bh,int mw,int mh,int screenW,int screenH){
        boolean right=bx+bw/2>screenW/2;
        int x=right?bx-mw:bx+bw;
        if(x<0||x+mw>screenW)x=right?0:screenW-mw;
        return clamp(x,by,mw,mh,screenW,screenH);
    }
    /** Korean name of a PowerManager thermal status (0..6). */
    static String thermalLabel(int status){
        return switch(status){
            case 0 -> "정상";
            case 1 -> "가벼움";
            case 2 -> "보통";
            case 3 -> "심각";
            case 4 -> "위험";
            case 5 -> "비상";
            case 6 -> "종료 직전";
            default -> "알 수 없음("+status+")";
        };
    }
    /**
     * Fixed status text while control and learning are held off for heat or a screen that is off; null
     * when neither applies. The thresholds are the ones used before 1.0.19 (SEVERE = 3).
     */
    static String holdReason(boolean interactive,int thermal){
        if(thermal>=3)return "발열로 일시 중지 (온도 단계: "+thermalLabel(thermal)+") · 식으면 자동 재개";
        if(!interactive)return "화면 꺼짐으로 일시 중지 · 화면이 켜지면 자동 재개";
        return null;
    }
    /** Heat warning level shown on the floating button: MODERATE (2) slows down, SEVERE (3) and up hold learning. */
    enum Heat{NONE,WARN,HOLD}
    static Heat heat(int thermal){return thermal>=3?Heat.HOLD:thermal==2?Heat.WARN:Heat.NONE;}
    /** Floating button icon: the warning sign while hot, null = the normal icon. */
    static String heatIcon(Heat h){return h==null||h==Heat.NONE?null:"⚠";}
    /** Floating button colour while hot (orange = slowed, red = learning held); 0 = normal colours. */
    static int heatColor(Heat h){return h==Heat.HOLD?0xddd32f2f:h==Heat.WARN?0xddef6c00:0;}
    /** Fixed 발열 row of the status board. */
    static String heatRow(int thermal){
        return switch(heat(thermal)){
            case HOLD -> "심각 (온도 단계: "+thermalLabel(thermal)+") · 학습·조작 일시 중지";
            case WARN -> "경고 (온도 단계: "+thermalLabel(thermal)+") · 조작·캡처 속도 낮춤";
            default -> thermal<=0?"정상":"정상 (온도 단계: "+thermalLabel(thermal)+")";
        };
    }
    /** Recent-event text when the level changes; null when it did not. */
    static String heatEvent(Heat from,Heat to){
        if(from==to||to==null)return null;
        return switch(to){
            case WARN -> "발열 경고: 속도 낮춤";
            case HOLD -> "발열 심각: 학습 일시 중지";
            default -> "발열 해제 · 재개";
        };
    }
    /**
     * Pause held while the floating menu is open. Opening remembers the user's pause choice and pauses;
     * the menu's pause button changes only that remembered choice; closing returns it (the state to restore).
     */
    static final class MenuHold {
        private boolean open,wanted,before;
        boolean open(){return open;}
        /** 1.0.25: the pause state when the menu opened. */
        boolean before(){return before;}
        /** The pause the user wants once the menu closes. */
        boolean wanted(){return wanted;}
        /** Opens (no-op if open); the session must be paused while open. */
        void open(boolean pausedNow){if(!open){open=true;wanted=pausedNow;before=pausedNow;}}
        void toggleWanted(){if(open)wanted=!wanted;}
        /** Closes and returns the pause state to restore (pausedNow when it was not open). */
        boolean close(boolean pausedNow){if(!open)return pausedNow;open=false;return wanted;}
        /** A new session or a removed overlay: forget without restoring. */
        void reset(){open=false;wanted=false;before=false;}
    }
    private OwnOverlays(){}
}
