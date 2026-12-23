package com.sidnamo.aiagent;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Tracks small color-connected regions with bounded motion prediction and occlusion tolerance. */
final class RegionTracker {
    static final int MAX=6, WIDTH=7, FEATURES=MAX*WIDTH;
    private static final int MAX_TRACKS=12, MAX_MISSES=2;
    private static final float MAX_DISTANCE=.27f;
    record Region(int id,float x,float y,float size,float hue,float dx,float dy){}
    private record Blob(float x,float y,float size,float hue){}
    private static final class Track {
        final int id;
        float x,y,size,hue,dx,dy;
        int misses;
        Track(int id,Blob b){this.id=id;x=b.x();y=b.y();size=b.size();hue=b.hue();}
    }
    private record Match(int blob,int track,float cost){}
    private final List<Track> tracks=new ArrayList<>();
    private int nextId=1;

    void reset(){tracks.clear();nextId=1;}
    List<Region> update(int[] pixels,int side){
        if(side<4||side>64||pixels.length!=side*side)throw new IllegalArgumentException("grid");
        int n=pixels.length;
        int[] groups=new int[n],counts=new int[7];
        for(int i=0;i<n;i++){
            int p=pixels[i],r=p>>>16&255,g=p>>>8&255,b=p&255;
            int max=Math.max(r,Math.max(g,b)),min=Math.min(r,Math.min(g,b));
            int c=max-min<35?(max>180?4:max<65?5:6):r>=g&&r>=b?1:g>=b?2:3;
            groups[i]=c;counts[c]++;
        }
        int background=1;
        for(int i=2;i<counts.length;i++)if(counts[i]>counts[background])background=i;
        boolean[] seen=new boolean[n];List<Blob> blobs=new ArrayList<>();
        for(int i=0;i<n;i++){
            if(seen[i]||groups[i]==background)continue;
            int c=groups[i],area=0,sx=0,sy=0;
            ArrayDeque<Integer> q=new ArrayDeque<>();q.add(i);seen[i]=true;
            while(!q.isEmpty()){
                int p=q.removeFirst(),x=p%side,y=p/side;
                area++;sx+=x;sy+=y;
                if(x>0)visit(p-1,c,groups,seen,q);
                if(x+1<side)visit(p+1,c,groups,seen,q);
                if(y>0)visit(p-side,c,groups,seen,q);
                if(y+1<side)visit(p+side,c,groups,seen,q);
            }
            // 1.0.13: the minimum blob is the same screen fraction as 2 cells of the old 16x16 grid.
            if(area>=Math.max(2,n/128)&&area<=n/3)
                blobs.add(new Blob((sx/(float)area+.5f)/side,(sy/(float)area+.5f)/side,area/(float)n,c/6f));
        }
        blobs.sort(Comparator.comparingDouble((Blob b)->-b.size()).thenComparingDouble(Blob::x).thenComparingDouble(Blob::y));
        List<Match> candidates=new ArrayList<>();
        for(int bi=0;bi<blobs.size();bi++)for(int ti=0;ti<tracks.size();ti++){
            Track t=tracks.get(ti);
            if(t.misses>MAX_MISSES||Math.abs(t.hue-blobs.get(bi).hue())>.01f||
                Math.abs(t.size-blobs.get(bi).size())>.12f)continue;
            float elapsed=t.misses+1;
            float px=clamp(t.x+t.dx*elapsed,0,1),py=clamp(t.y+t.dy*elapsed,0,1);
            float distance=(float)Math.hypot(px-blobs.get(bi).x(),py-blobs.get(bi).y());
            float gate=Math.min(.36f,MAX_DISTANCE+.045f*t.misses);
            if(distance<gate){
                float cost=distance+.35f*Math.abs(t.size-blobs.get(bi).size());
                candidates.add(new Match(bi,ti,cost));
            }
        }
        candidates.sort(Comparator.comparingDouble(Match::cost));
        boolean[] usedBlobs=new boolean[blobs.size()],usedTracks=new boolean[tracks.size()];
        List<Region> current=new ArrayList<>();
        for(Match m:candidates){
            if(usedBlobs[m.blob()]||usedTracks[m.track()])continue;
            Blob b=blobs.get(m.blob());Track t=tracks.get(m.track());
            float elapsed=t.misses+1;
            float measuredX=(b.x()-t.x)/elapsed,measuredY=(b.y()-t.y)/elapsed;
            t.dx=clamp(measuredX,-.25f,.25f);
            t.dy=clamp(measuredY,-.25f,.25f);
            t.x=b.x();t.y=b.y();t.size=b.size();t.hue=b.hue();t.misses=0;
            usedBlobs[m.blob()]=true;usedTracks[m.track()]=true;
            current.add(region(t));
        }
        for(int i=0;i<tracks.size();i++)if(!usedTracks[i]){
            Track t=tracks.get(i);t.misses++;t.dx*=.75f;t.dy*=.75f;
        }
        tracks.removeIf(t->t.misses>MAX_MISSES);
        for(int i=0;i<blobs.size()&&tracks.size()<MAX_TRACKS;i++)if(!usedBlobs[i]){
            Track t=new Track(nextId++,blobs.get(i));tracks.add(t);current.add(region(t));
        }
        current.sort(Comparator.comparingDouble((Region r)->-r.size()).thenComparingInt(Region::id));
        if(current.size()>MAX)current=new ArrayList<>(current.subList(0,MAX));
        current.sort(Comparator.comparingInt(Region::id));
        return List.copyOf(current);
    }
    private static Region region(Track t){return new Region(t.id,t.x,t.y,t.size,t.hue,t.dx,t.dy);}
    private static float clamp(float v,float lo,float hi){return Math.max(lo,Math.min(hi,v));}
    private static void visit(int i,int c,int[] groups,boolean[] seen,ArrayDeque<Integer> q){
        if(!seen[i]&&groups[i]==c){seen[i]=true;q.add(i);}
    }
    static float[] features(List<Region> regions){
        float[] out=new float[FEATURES];
        for(int i=0;i<Math.min(MAX,regions.size());i++){
            Region r=regions.get(i);int p=i*WIDTH;
            out[p]=1;out[p+1]=r.x();out[p+2]=r.y();out[p+3]=r.size();
            out[p+4]=r.hue();out[p+5]=r.dx();out[p+6]=r.dy();
        }
        return out;
    }
}