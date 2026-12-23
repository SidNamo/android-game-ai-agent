package com.sidnamo.aiagent;

import java.util.LinkedHashSet;

/** Separate policy namespace: action indexes here are NOT the named-control action indexes. */
final class CanvasPolicy {
    static final int WAIT=0,TAP=1,DOUBLE=2,HOLD=3,UP=4,DOWN=5,LEFT=6,RIGHT=7,
        TAP_LEFT=8,TAP_RIGHT=9,TAP_LOW=10,DRAG_UP_LEFT=11,DRAG_UP_RIGHT=12,DRAG_DOWN_LEFT=13,DRAG_DOWN_RIGHT=14;
    static final int COUNT=15;
    record Move(float x,float y,float endX,float endY,int duration,boolean twice,int gap){
        Move(float x,float y,float endX,float endY,int duration,boolean twice){this(x,y,endX,endY,duration,twice,50);}
    }
    static Move move(int action){
        return switch(action){
            case TAP -> new Move(.5f,.55f,.5f,.55f,65,false);
            case DOUBLE -> new Move(.5f,.55f,.5f,.55f,55,true);
            case HOLD -> new Move(.5f,.55f,.5f,.55f,350,false);
            case UP -> new Move(.5f,.65f,.5f,.35f,240,false);
            case DOWN -> new Move(.5f,.35f,.5f,.65f,240,false);
            case LEFT -> new Move(.65f,.55f,.35f,.55f,240,false);
            case RIGHT -> new Move(.35f,.55f,.65f,.55f,240,false);
            case TAP_LEFT -> new Move(.28f,.55f,.28f,.55f,65,false);
            case TAP_RIGHT -> new Move(.72f,.55f,.72f,.55f,65,false);
            case TAP_LOW -> new Move(.5f,.72f,.5f,.72f,65,false);
            case DRAG_UP_LEFT -> new Move(.62f,.68f,.38f,.42f,300,false);
            case DRAG_UP_RIGHT -> new Move(.38f,.68f,.62f,.42f,300,false);
            case DRAG_DOWN_LEFT -> new Move(.62f,.42f,.38f,.68f,300,false);
            case DRAG_DOWN_RIGHT -> new Move(.38f,.42f,.62f,.68f,300,false);
            default -> null;
        };
    }
    private final LinkedHashSet<Long> seen=new LinkedHashSet<>();
    private int probes,quiet,frames;
    private long cooldown;
    void clear(){seen.clear();probes=quiet=frames=0;cooldown=0;}
    void interrupt(){frames=0;quiet=0;}
    boolean observe(VisualEncoder.Frame frame){
        if(frame==null)return false;
        float lo=1,hi=0;for(float v:frame.luminance()){lo=Math.min(lo,v);hi=Math.max(hi,v);}
        if(hi-lo<.12f){interrupt();return false;}
        frames=Math.min(3,frames+1);return frames>=3;
    }
    /** Novelty key: 8x8 mean luminance of the 64x64 frame, 9 levels. */
    static long key(FineEncoder.Input s){
        long hash=0xcbf29ce484222325L;
        for(float v:FineEncoder.pool(s.current(),8)){hash^=Math.round(v*8);hash*=0x100000001b3L;}
        return hash;
    }
    /** Mean absolute luminance change (0..1) between two 64x64 inputs. */
    static double change(FineEncoder.Input before,FineEncoder.Input after){
        long d=0;byte[] a=before.current().lum(),b=after.current().lum();
        for(int i=0;i<a.length;i++)d+=Math.abs((a[i]&255)-(b[i]&255));
        return d/(255.0*a.length);
    }
    /** Curiosity is an auxiliary training signal, never a score or evidence of winning. */
    double curiosity(FineEncoder.Input before,FineEncoder.Input after,int action){return curiosity(before,after,action,0);}
    /**
     * 1.0.18: background is the screen change seen while waiting (cars moving by themselves). Only the
     * change beyond it counts for a gesture, so self-moving scenes no longer make every gesture look
     * better than waiting (WAIT stays the 0 reference).
     */
    double curiosity(FineEncoder.Input before,FineEncoder.Input after,int action,double background){
        double delta=Math.max(0,change(before,after)-Math.max(0,background));
        long k=key(after);boolean novel=seen.add(k);
        if(seen.size()>2048)seen.remove(seen.iterator().next());
        if(action==WAIT)return 0;
        return novel&&delta>=.025?Math.min(.12,delta*.5):-.025;
    }
    int select(ConvPolicy policy,FineEncoder.Input state,int mask){
        // First pass tries each legal gesture before using learned values.
        for(int a=1;a<COUNT;a++)if((mask&(1<<a))!=0&&(probes&(1<<a))==0)return a;
        return policy.choose(state,mask,true);
    }
    void acted(int action){probes|=1<<action;}
    void result(double movement,long now){
        if(movement<.015){if(++quiet>=12){cooldown=now+15_000;quiet=0;probes=0;}}
        else quiet=0;
    }
    boolean ready(long now){return now>=cooldown;}
}