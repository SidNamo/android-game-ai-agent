package com.sidnamo.aiagent;

import java.util.HashMap;
import java.util.Map;

/** User-picked pixel templates; no blind search or model-generated input coordinates. */
final class PixelTemplateControls {
    record Frame(int[] pixels,int width,int height){
        Frame{
            if(width<48||height<48||width>256||height>256||pixels.length!=width*height)
                throw new IllegalArgumentException("frame");
        }
    }
    record Point(float x,float y){}
    private static final int R=4,N=(2*R+1)*(2*R+1);
    private static final class Entry{
        final int x,y,w,h;final int[] patch;int matches;
        Entry(int x,int y,Frame f,int[] patch){this.x=x;this.y=y;w=f.width();h=f.height();this.patch=patch;}
    }
    private final Map<Integer,Entry> entries=new HashMap<>();
    void clear(){entries.clear();}
    int count(){return entries.size();}
    boolean approve(int action,Frame f,float nx,float ny){
        if(f==null||action<1||action>7||!Float.isFinite(nx)||!Float.isFinite(ny)||nx<.04||nx>.96||ny<.18||ny>.96)return false;
        int x=Math.round(nx*(f.width()-1)),y=Math.round(ny*(f.height()-1));
        int[] patch=patch(f,x,y);if(patch==null||contrast(patch)<45)return false;
        // One physical template cannot stand for two different roles.
        entries.values().removeIf(e->e.w==f.width()&&e.h==f.height()&&Math.abs(e.x-x)<=R&&Math.abs(e.y-y)<=R);
        entries.put(action,new Entry(x,y,f,patch));return true;
    }
    void observe(Frame f){
        if(f==null){clear();return;}
        entries.values().removeIf(e->{
            if(e.w!=f.width()||e.h!=f.height())return true;
            int[] current=patch(f,e.x,e.y);
            if(current==null||error(e.patch,current)>.055)return true;
            e.matches=Math.min(3,e.matches+1);return false;
        });
    }
    Point point(int action){
        Entry e=entries.get(action);return e==null||e.matches<3?null:new Point(e.x/(float)(e.w-1),e.y/(float)(e.h-1));
    }
    private static int[] patch(Frame f,int x,int y){
        if(x<R||y<R||x+R>=f.width()||y+R>=f.height())return null;
        int[] p=new int[N];int n=0;
        for(int j=-R;j<=R;j++)for(int i=-R;i<=R;i++)p[n++]=f.pixels()[(y+j)*f.width()+x+i];
        return p;
    }
    private static int contrast(int[] patch){
        int lo=255,hi=0;
        for(int p:patch){int y=((p>>>16&255)*3+(p>>>8&255)*6+(p&255))/10;lo=Math.min(lo,y);hi=Math.max(hi,y);}
        return hi-lo;
    }
    private static double error(int[] a,int[] b){
        long diff=0;
        for(int i=0;i<a.length;i++)for(int shift:new int[]{0,8,16})diff+=Math.abs((a[i]>>>shift&255)-(b[i]>>>shift&255));
        return diff/(255.0*3*a.length);
    }
}