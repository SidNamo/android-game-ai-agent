package com.sidnamo.aiagent;

import java.util.Locale;

/**
 * 1.0.13 learning view: a user rectangle (normalized to the game window) that is the only part the
 * policy sees. It is stretched to the 64x64 input (no letterbox: every input cell carries game pixels,
 * and the stretch is constant for a given view, which has its own model namespace). Touch positions,
 * markers, score/death judging and all safety checks keep using the whole game window.
 *
 * <p>1.0.15 (restored after 1.0.14 removed it): one view per game, stored in learn_view_v1 under
 * {@link #profile} (package + game-window size, the same key as the score/death regions). Values and
 * range models ("…_v&lt;12 digits&gt;") saved by 1.0.13 are read back unchanged.
 */
final class LearningView {
    static final float MIN_SIZE=.1f;
    static boolean valid(ScoreRegion.Rect r){
        return r!=null&&Float.isFinite(r.left())&&Float.isFinite(r.top())&&Float.isFinite(r.right())&&Float.isFinite(r.bottom())&&
            r.left()>=0&&r.top()>=0&&r.right()<=1&&r.bottom()<=1&&r.right()-r.left()>=MIN_SIZE&&r.bottom()-r.top()>=MIN_SIZE;
    }
    /** A view covering (almost) the whole window is the same as no view. */
    static boolean whole(ScoreRegion.Rect r){
        return r==null||r.left()<=.005f&&r.top()<=.005f&&r.right()>=.995f&&r.bottom()>=.995f;
    }
    static ScoreRegion.Rect normalize(ScoreRegion.Rect r){return r==null||!valid(r)||whole(r)?null:r;}
    static String encode(ScoreRegion.Rect r){return r.encode();}
    static ScoreRegion.Rect decode(String s){
        if(s==null||!s.startsWith("1:")||s.length()>80)return null;
        try{
            String[] p=s.substring(2).split(",");if(p.length!=4)return null;
            return normalize(new ScoreRegion.Rect(Float.parseFloat(p[0]),Float.parseFloat(p[1]),Float.parseFloat(p[2]),Float.parseFloat(p[3])));
        }catch(RuntimeException e){return null;}
    }
    /** Model-namespace suffix: "" for the whole window, else the rectangle in 0.1% steps. */
    static String suffix(ScoreRegion.Rect r){
        r=normalize(r);if(r==null)return "";
        return String.format(Locale.ROOT,"_v%03d%03d%03d%03d",q(r.left()),q(r.top()),q(r.right()),q(r.bottom()));
    }
    private static int q(float v){return Math.max(0,Math.min(999,Math.round(v*1000)));}
    /** "학습 범위: 전체" / "학습 범위: 지정 (12%,5% 76×90%)" */
    static String label(ScoreRegion.Rect r){
        r=normalize(r);
        if(r==null)return "학습 범위: 전체";
        return String.format(Locale.ROOT,"학습 범위: 지정 (%d%%,%d%% %d×%d%%)",Math.round(r.left()*100),Math.round(r.top()*100),
            Math.round((r.right()-r.left())*100),Math.round((r.bottom()-r.top())*100));
    }
    /** View-normalized point -> window-normalized point. */
    static float[] toWindow(ScoreRegion.Rect view,float x,float y){
        if(view==null)return new float[]{x,y};
        return new float[]{view.left()+x*(view.right()-view.left()),view.top()+y*(view.bottom()-view.top())};
    }
    /** Window-normalized point -> view-normalized point (may fall outside 0..1). */
    static float[] toView(ScoreRegion.Rect view,float x,float y){
        if(view==null)return new float[]{x,y};
        return new float[]{(x-view.left())/(view.right()-view.left()),(y-view.top())/(view.bottom()-view.top())};
    }
    /** A region tracked in view coordinates, expressed in window coordinates (semantic box binding). */
    static RegionTracker.Region toWindow(ScoreRegion.Rect view,RegionTracker.Region r){
        if(view==null||r==null)return r;
        float w=view.right()-view.left(),h=view.bottom()-view.top();
        float[] p=toWindow(view,r.x(),r.y());
        return new RegionTracker.Region(r.id(),p[0],p[1],r.size()*w*h,r.hue(),r.dx()*w,r.dy()*h);
    }
    /** Pixel box {x,y,w,h} of the view inside a window image. */
    static int[] pixelBox(ScoreRegion.Rect view,int w,int h){
        if(view==null)return new int[]{0,0,w,h};
        return DeathRegion.pixelBox(view,w,h);
    }
    /**
     * 64x64 ARGB policy grid of the view, area-averaged from a window image (stretched to fill the
     * grid). Used for tests and previews; the live lanes sample the same rectangle natively.
     */
    static int[] grid(int[] window,int w,int h,ScoreRegion.Rect view){
        var r=view==null?new ScoreRegion.Rect(0,0,1,1):view;
        int side=FineEncoder.SIDE;
        byte[] rgb=DeathRegion.sample(DeathRegion.Image.whole(window,w,h),r,side,side);
        int[] out=new int[side*side];
        for(int i=0;i<out.length;i++)out[i]=0xff000000|(rgb[3*i]&255)<<16|(rgb[3*i+1]&255)<<8|(rgb[3*i+2]&255);
        return out;
    }
    /** learn_view_v1 key: package + game-window size (same as the score/death region profile). */
    static String profile(String pkg,int width,int height){return pkg+"_"+width+"x"+height;}
    /** The view saved for this game at this window size, or null (= whole window) if none / unreadable. */
    static ScoreRegion.Rect forGame(java.util.function.Function<String,String> saved,String pkg,int width,int height){
        return decode(saved.apply(profile(pkg,width,height)));
    }
    /** Fast-lane blanked status-bar rows: only when the policy grid starts at the window top. */
    static int blankRows(ScoreRegion.Rect view){
        view=normalize(view);
        return view==null||view.top()<=0?FineEncoder.BLANK_ROWS:0;
    }
    private LearningView(){}
}
