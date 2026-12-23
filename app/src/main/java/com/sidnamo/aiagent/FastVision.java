package com.sidnamo.aiagent;

import java.util.Arrays;

/** Heuristic icon candidates, not semantic proof. Stable candidates are exploratory actions only. */
final class FastVision {
    record Icon(float x,float y){}
    private final Icon[] previous=new Icon[3];
    private final int[] streak=new int[3];
    void clear(){Arrays.fill(previous,null);Arrays.fill(streak,0);}
    Icon[] observe(PixelTemplateControls.Frame f){
        Icon[] found=find(f),stable=new Icon[3];
        for(int i=0;i<3;i++){
            Icon n=found[i],old=previous[i];
            if(n!=null&&old!=null&&Math.hypot(n.x()-old.x(),n.y()-old.y())<=.025)streak[i]=Math.min(3,streak[i]+1);
            else streak[i]=n==null?0:1;
            previous[i]=n;if(streak[i]>=3)stable[i]=n;
        }
        return stable;
    }
    static Icon[] find(PixelTemplateControls.Frame f){
        Icon[] out=new Icon[3];if(f==null)return out;
        int w=f.width(),h=f.height(),side=Math.min(w,h);
        float[] l=new float[w*h];
        for(int i=0;i<l.length;i++){int p=f.pixels()[i];l[i]=((p>>>16&255)*3+(p>>>8&255)*6+(p&255))/2550f;}
        double[] best=new double[3];int r=Math.max(4,side/18);
        for(int y=Math.max(r*2,(int)(h*.58));y<Math.min(h-r*2,h*.87);y+=2)
            for(int x=Math.max(r*2,(int)(w*.09));x<Math.min(w-r*2,w*.91);x+=2){
                int slot=Math.min(2,x*3/w);
                double ring=0,outer=0,center=0;int edge=0;
                for(int k=0;k<16;k++){
                    double angle=k*Math.PI/8,cs=Math.cos(angle),sn=Math.sin(angle);
                    float a=sample(l,w,x,y,r,cs,sn),b=sample(l,w,x,y,r*1.55,cs,sn);
                    ring+=a;outer+=b;center+=sample(l,w,x,y,r*.35,cs,sn);
                    if(Math.abs(a-b)>.20)edge++;
                }
                double score=Math.abs(ring-outer)/16;
                if(edge>=12&&score>=.23&&Math.abs(ring-center)/16>=.12&&score>best[slot]){
                    best[slot]=score;out[slot]=new Icon((x+.5f)/w,(y+.5f)/h);
                }
            }
        return out;
    }
    private static float sample(float[] l,int w,int x,int y,double r,double cs,double sn){
        return l[(y+(int)Math.round(r*sn))*w+x+(int)Math.round(r*cs)];
    }
    static boolean comparable(VisualEncoder.Frame a,VisualEncoder.Frame b){
        if(a==null||b==null)return false;
        float d=0,lo=1,hi=0;int n=0;
        // Ignore the top quarter (HUD/overlay), but detect broad scene replacement and blank/secure frames.
        for(int i=VisualEncoder.PIXELS/4;i<VisualEncoder.PIXELS;i++){float v=b.luminance()[i];d+=Math.abs(a.luminance()[i]-v);lo=Math.min(lo,v);hi=Math.max(hi,v);n++;}
        return hi-lo>=.10f&&d/n<=.30f;
    }
}