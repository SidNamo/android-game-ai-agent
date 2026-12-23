package com.sidnamo.aiagent;

/** Only one latest, downsampled game-region frame is retained. No frame history or disk writes. */
final class ProjectionFeed {
    /** view: learning view normalized to the game window (1.0.13, restored in 1.0.15); null = the whole window. */
    record Scope(String pkg,long epoch,int window,int left,int top,int right,int bottom,int displayW,int displayH,ScoreRegion.Rect view){
        Scope(String pkg,long epoch,int window,int left,int top,int right,int bottom,int displayW,int displayH){this(pkg,epoch,window,left,top,right,bottom,displayW,displayH,null);}
        boolean valid(){return displayW>0&&displayH>0&&left>=0&&top>=0&&right>left&&bottom>top&&right<=displayW&&bottom<=displayH&&(view==null||LearningView.valid(view));}
    }
    /**
     * visual: 64x64 whole-window frame (gate checks); fine: its ARGB grid (death region, gameplay
     * references); view: 64x64 ARGB grid of the learning view, the policy input (== fine without a view).
     * Both are sampled by {@link GridGeometry#sample} ({@link GridGeometry#area}); streamW/H: stream image size (0 = unknown).
     */
    record Frame(Scope scope,long at,VisualEncoder.Frame visual,int[] fine,int[] view,int streamW,int streamH){
        Frame(Scope scope,long at,VisualEncoder.Frame visual,int[] fine,int streamW,int streamH){this(scope,at,visual,fine,fine,streamW,streamH);}
        Frame(Scope scope,long at,VisualEncoder.Frame visual,int[] fine){this(scope,at,visual,fine,fine,0,0);}
        Frame(Scope scope,long at,VisualEncoder.Frame visual){this(scope,at,visual,null,null,0,0);}
    }
    static volatile boolean running;
    /** 1.0.25 restart consent answer: epoch it belongs to, 1 granted / -1 refused / 0 none, when (elapsedRealtime). */
    static volatile long consentEpoch=-1, consentAt;
    static volatile int consent;
    static void answer(long epoch,boolean granted){consent=granted?1:-1;consentAt=android.os.SystemClock.elapsedRealtime();consentEpoch=epoch;}
    static volatile long epoch=-1;
    static volatile Scope requested;
    static volatile Frame latest;
    /**
     * 1.0.19: screen rectangles of our own windows (floating button, menu, log window) the stream may show;
     * the sampler paints the 64x64 cells they cover ({@link OwnOverlays#maskGrid}). ownChangedAt: last
     * move/show/hide (elapsedRealtime), frames within {@link OwnOverlays#SETTLE_MS} are treated as dirty.
     */
    static volatile java.util.List<int[]> ownRects=java.util.List.of();
    static volatile long ownChangedAt=-1;
    static void own(java.util.List<int[]> rects,long now){
        var next=rects==null?java.util.List.<int[]>of():java.util.List.copyOf(rects);
        if(!sameRects(ownRects,next)){ownRects=next;ownChangedAt=now;}
    }
    static boolean sameRects(java.util.List<int[]> a,java.util.List<int[]> b){
        if(a.size()!=b.size())return false;
        for(int i=0;i<a.size();i++)if(!java.util.Arrays.equals(a.get(i),b.get(i)))return false;
        return true;
    }
    /** True if our windows moved, appeared or disappeared within {@link OwnOverlays#SETTLE_MS} of the frame. */
    static boolean ownUnsettled(Frame f){long c=ownChangedAt;return f!=null&&c>=0&&Math.abs(f.at()-c)<=OwnOverlays.SETTLE_MS;}
    static void request(Scope scope){
        if(scope!=null&&!scope.valid())scope=null;
        if(java.util.Objects.equals(requested,scope))return;
        latest=null;requested=scope;
    }
    static void publish(Scope scope,Frame frame){
        if(running&&scope!=null&&scope.epoch()==epoch&&scope.equals(requested))latest=frame;
    }
    static Frame fresh(Scope scope,long now){
        Frame f=latest;return running&&scope!=null&&scope.epoch()==epoch&&f!=null&&scope.equals(f.scope())&&now>=f.at()&&now-f.at()<=220?f:null;
    }
    static void clear(){requested=null;latest=null;}
    private ProjectionFeed(){}
}