package com.sidnamo.aiagent;

/** Narrow visual candidate detector. A ring is not proof of an actual joystick. */
final class PixelJoystick {
    record Candidate(float x,float y,float radiusX,float radiusY){}
    static Candidate detect(int[] pixels,int w,int h){
        if(w<48||h<48||w>256||h>256||pixels.length!=w*h)return null;
        int side=Math.min(w,h);
        float[] l=new float[pixels.length];
        for(int i=0;i<pixels.length;i++){
            int p=pixels[i];l[i]=((p>>>16&255)*.299f+(p>>>8&255)*.587f+(p&255)*.114f)/255f;
        }
        int minR=Math.max(8,side/22),maxR=Math.min(25,side/7);
        int bestX=0,bestY=0,bestR=0;double best=0;
        for(int r=minR;r<=maxR;r+=2)for(int y=Math.max(r+2,(int)(h*.57));y<h-r-2;y+=2)
            for(int x=r+2;x<Math.min(w-r-2,w*.43);x+=2){
                double score=score(l,w,x,y,r);
                if(score<.19)continue;
                if(bestR!=0&&Math.hypot(x-bestX,y-bestY)>Math.max(r,bestR)*.8)return null;
                if(score>best){best=score;bestX=x;bestY=y;bestR=r;}
            }
        if(bestR==0)return null;
        return new Candidate(bestX/(float)w,bestY/(float)h,bestR/(float)w,bestR/(float)h);
    }
    private static double score(float[] l,int w,int x,int y,int r){
        double ring=0,middle=0,core=0;int hits=0;
        for(int a=0;a<24;a++){
            double theta=a*Math.PI/12,cs=Math.cos(theta),sn=Math.sin(theta);
            float outer=sample(l,w,x,y,r,cs,sn),inside=sample(l,w,x,y,r*.65,cs,sn);
            ring+=outer;middle+=inside;core+=sample(l,w,x,y,r*.18,cs,sn);
            if(outer-inside>.14)hits++;
        }
        if(hits<20)return 0;
        ring/=24;middle/=24;core/=24;
        if(ring<.55||core-middle<.16)return 0;
        return Math.min(ring-middle,core-middle);
    }
    private static float sample(float[] l,int w,int x,int y,double r,double cs,double sn){
        return l[(y+(int)Math.round(r*sn))*w+x+(int)Math.round(r*cs)];
    }
    private PixelJoystick(){}
}