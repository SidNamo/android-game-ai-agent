package com.sidnamo.aiagent;

import java.util.List;

/**
 * 1.0.13: the screenshot/OCR lane sees the same 64x64 colour input as the screen-share lane
 * ({@link FineEncoder}); the 16x16 feature vector is gone. The policy input is a
 * {@link FineEncoder.Input} whose extras are the 8 fast-lane scalars, then region tracks, then
 * optional semantic roles. Colour, contrast and motion are not semantic object identities.
 */
final class VisualEncoder {
    static final int SIDE=FineEncoder.SIDE, PIXELS=FineEncoder.PIXELS, ROLES=12;
    static final int EXTRAS=FineEncoder.EXTRAS+RegionTracker.FEATURES+ROLES;
    /** luminance 0..1 per cell (gate checks, contrast), the ARGB grid, and the byte frame for the policy. */
    record Frame(float[] luminance,int[] pixels,FineEncoder.Frame fine){}
    static Frame frame(int[] pixels){return frame(pixels,0);}
    static Frame frame(int[] pixels,int blankRows){
        if(pixels==null||pixels.length!=PIXELS)throw new IllegalArgumentException("Expected 64x64 pixels");
        var fine=FineEncoder.frame(pixels,blankRows);
        float[] light=new float[PIXELS];
        for(int i=0;i<PIXELS;i++)light[i]=(fine.lum()[i]&255)/255f;
        return new Frame(light,pixels.clone(),fine);
    }
    /** Screenshot-lane policy input: 64x64 tensor plus fast extras, region tracks and roles. */
    static FineEncoder.Input encode(Frame current,Frame previous,SceneHints.Hint hint,List<RegionTracker.Region> regions,SemanticTracks.View roles){
        var base=FineEncoder.input(current.fine(),previous==null?null:previous.fine(),hint);
        float[] more=new float[RegionTracker.FEATURES+ROLES];
        System.arraycopy(RegionTracker.features(regions==null?List.of():regions),0,more,0,RegionTracker.FEATURES);
        addRoles(more,RegionTracker.FEATURES,roles);
        return FineEncoder.extend(base,more);
    }
    static FineEncoder.Input encode(Frame current,Frame previous,SceneHints.Hint hint){return encode(current,previous,hint,List.of(),null);}
    /** Role features are optional; missing roles have zero presence and values. */
    static void addRoles(float[] f,int i,SemanticTracks.View roles){
        if(roles==null)return;
        var p=roles.player();var h=roles.hazard();
        if(p!=null){f[i]=1;f[i+1]=p.x();f[i+2]=p.y();f[i+3]=p.dx();f[i+4]=p.dy();}
        if(h!=null){f[i+5]=1;f[i+6]=h.x();f[i+7]=h.y();f[i+8]=h.dx();f[i+9]=h.dy();}
        if(p!=null&&h!=null){
            f[i+10]=(float)(Math.hypot(h.x()-p.x(),h.y()-p.y())/Math.sqrt(2));
            f[i+11]=(float)(Math.hypot(h.x()+h.dx()-p.x()-p.dx(),h.y()+h.dy()-p.y()-p.dy())/Math.sqrt(2)-f[i+10]);
            f[i+11]=Math.max(-1,Math.min(1,f[i+11]));
        }
    }
    /** Index of the first role extra inside an encoded input. */
    static final int ROLE_OFFSET=FineEncoder.EXTRAS+RegionTracker.FEATURES;
    /** Coarse 4x4 mean luminance of an input (planner keys, inverse dynamics, imitation). */
    static float[] coarse(FineEncoder.Input s){return FineEncoder.pool(s.current(),4);}
    private VisualEncoder(){}
}
