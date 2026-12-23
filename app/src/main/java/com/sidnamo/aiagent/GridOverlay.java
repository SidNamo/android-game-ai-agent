package com.sidnamo.aiagent;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityWindowInfo;

/**
 * 1.0.14 "그리드" overlay: thin 1px lines on the 64x64 cell boundaries of the game window, exactly
 * where {@link GridGeometry} cuts it for the policy. The window never takes touches or focus
 * (FLAG_NOT_TOUCHABLE | FLAG_NOT_FOCUSABLE), so every touch reaches the game; it is the only window
 * exempted from the "something covers the game" checks ({@link #ownGrid}).
 */
final class GridOverlay {
    /** Window title and content description that identify our grid window. */
    static final String MARKER="AIAgent-64x64-grid";
    static final int LINE=0x8000e5ff, BLANK_LINE=0x80ff9100;

    /**
     * Pure rule: is this accessibility window our own grid? Only an accessibility-overlay window with
     * our marker, owned by us when its owner is readable, lying inside the area we drew the grid on,
     * while the grid is shown. Everything else stays subject to the normal checks.
     */
    static boolean ownGrid(int type,CharSequence title,CharSequence description,String owner,String self,int[] window,int[] grid,boolean shown){
        if(!shown||grid==null||grid.length!=4||type!=AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY)return false;
        boolean marked=title!=null&&MARKER.contentEquals(title)||description!=null&&MARKER.contentEquals(description);
        if(!marked)return false;
        if(owner!=null&&!owner.isEmpty()&&!owner.equals(self))return false;
        if(window==null||window.length!=4||window[2]<=window[0]||window[3]<=window[1])return true; // empty: covers nothing
        return window[0]>=grid[0]&&window[1]>=grid[1]&&window[2]<=grid[2]&&window[3]<=grid[3];
    }
    static int[] box(Rect r){return r==null?null:new int[]{r.left,r.top,r.right,r.bottom};}
    /** Grid lines drawn by the overlay, in window-local pixels (for tests and drawing). */
    static int[] lines(int lo,int hi){return lines(lo,hi,lo);}
    /**
     * 1.0.15: lines of the grid cut from display range [lo,hi) (the learning view, {@link GridGeometry#area}),
     * relative to the overlay window origin.
     */
    static int[] lines(double lo,double hi,int origin){
        int[] out=new int[GridGeometry.SIDE+1];
        for(int i=0;i<out.length;i++)out[i]=GridGeometry.linePixel(lo,hi,i)-origin;
        return out;
    }

    private final Context context;
    private final WindowManager wm;
    private GridView view;
    private Rect bounds;
    private boolean blankRows;
    private double[] area;

    GridOverlay(Context context){this.context=context;wm=context.getSystemService(WindowManager.class);}
    boolean shown(){return view!=null;}
    /** 1.0.19: the grid window's view (Android 13 editor captures make it transparent), or null when hidden. */
    View view(){return view;}
    /** Screen rectangle the grid is drawn over, or null when hidden. */
    Rect bounds(){return view==null?null:new Rect(bounds);}
    /** Shows or moves the grid over the game window; blankRows marks the fast lane's hidden top rows. */
    boolean show(Rect game,boolean blank){return show(game,null,blank);}
    /**
     * 1.0.15: the window still covers the game window (same bounds as before, so {@link #ownGrid} is
     * unchanged), but the 64x64 cells are drawn over area = {@link GridGeometry#area} (the learning view);
     * null = the whole window.
     */
    boolean show(Rect game,double[] cells,boolean blank){
        if(game==null||game.isEmpty())return hide();
        double[] a=cells==null?new double[]{game.left,game.top,game.right,game.bottom}:cells.clone();
        if(view!=null&&game.equals(bounds)&&blank==blankRows&&java.util.Arrays.equals(a,area))return true;
        hide();
        var v=new GridView(context,game,a,blank);
        var p=new WindowManager.LayoutParams(game.width(),game.height(),WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE|WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE|
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN|WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,PixelFormat.TRANSLUCENT);
        p.gravity=Gravity.TOP|Gravity.LEFT;p.x=game.left;p.y=game.top;
        // Same raw screen coordinates as the game bounds, gestures and the stream scope.
        p.layoutInDisplayCutoutMode=WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;p.setFitInsetsTypes(0);
        p.setTitle(MARKER);
        try{wm.addView(v,p);view=v;bounds=new Rect(game);blankRows=blank;area=a;return true;}
        catch(RuntimeException e){view=null;bounds=null;return false;}
    }
    boolean hide(){
        var old=view;view=null;bounds=null;area=null;
        if(old!=null)try{wm.removeViewImmediate(old);}catch(RuntimeException ignored){}
        return false;
    }
    private static final class GridView extends View{
        private final int[] xs,ys;
        private final boolean blank;
        private final Paint line=new Paint(),blankLine=new Paint();
        GridView(Context c,Rect game,double[] a,boolean blank){
            super(c);this.blank=blank;xs=lines(a[0],a[2],game.left);ys=lines(a[1],a[3],game.top);
            line.setAntiAlias(false);line.setColor(LINE);line.setStyle(Paint.Style.FILL);
            blankLine.setAntiAlias(false);blankLine.setColor(BLANK_LINE);blankLine.setStyle(Paint.Style.FILL);
            setContentDescription(MARKER);setFocusable(false);setClickable(false);
        }
        @Override protected void onDraw(Canvas c){
            // Lines span only the cells' area (the whole window, or the learning view inside it).
            int x0=xs[0],x1=xs[xs.length-1]+1,y0=ys[0],y1=ys[ys.length-1]+1;
            int blankEdge=blank?ys[FineEncoder.BLANK_ROWS]:-1;
            // Exactly one pixel per line, no anti-aliasing: nothing is drawn between boundaries.
            for(int i=0;i<ys.length;i++)c.drawRect(x0,ys[i],x1,ys[i]+1,blank&&i<=FineEncoder.BLANK_ROWS?blankLine:line);
            for(int x:xs){
                if(blankEdge>y0)c.drawRect(x,y0,x+1,blankEdge,blankLine);
                c.drawRect(x,Math.max(y0,blankEdge),x+1,y1,line);
            }
        }
    }
}
