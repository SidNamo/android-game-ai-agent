package com.sidnamo.aiagent;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/** Detects a complete, compact, four-arrow pad; isolated icons are never actionable. */
final class PixelPad {
    record Point(float x,float y){}
    record Pad(Point up,Point left,Point right,Point down){
        Point point(int action){
            return switch(action){case QTable.FORWARD -> up;case QTable.LEFT -> left;case QTable.RIGHT -> right;case QTable.BACK -> down;default -> null;};
        }
    }
    private record Glyph(int direction,float x,float y,float scale){}
    static Pad detect(int[] pixels,int width,int height){
        if(width<48||height<48||width>256||height>256||pixels.length!=width*height)return null;
        boolean[] bright=new boolean[pixels.length],seen=new boolean[pixels.length];
        int top=(int)(height*.40f),side=Math.min(width,height);
        for(int y=top;y<height;y++)for(int x=0;x<width;x++){
            int p=pixels[y*width+x],r=p>>>16&255,g=p>>>8&255,b=p&255;
            bright[y*width+x]=Math.min(r,Math.min(g,b))>=205&&Math.max(r,Math.max(g,b))-Math.min(r,Math.min(g,b))<=40;
        }
        List<Glyph> glyphs=new ArrayList<>();
        for(int i=top*width;i<pixels.length;i++){
            if(!bright[i]||seen[i])continue;
            ArrayDeque<Integer> q=new ArrayDeque<>();List<Integer> component=new ArrayList<>();
            q.add(i);seen[i]=true;int minX=width,maxX=0,minY=height,maxY=0;
            while(!q.isEmpty()){
                int p=q.removeFirst(),x=p%width,y=p/width;
                component.add(p);minX=Math.min(minX,x);maxX=Math.max(maxX,x);minY=Math.min(minY,y);maxY=Math.max(maxY,y);
                if(x>0)visit(p-1,bright,seen,q);
                if(x+1<width)visit(p+1,bright,seen,q);
                if(y>top)visit(p-width,bright,seen,q);
                if(y+1<height)visit(p+width,bright,seen,q);
            }
            int w=maxX-minX+1,h=maxY-minY+1;
            if(w<6||h<6||w>side*.16||h>side*.16||w/(float)h<.65||w/(float)h>1.55||
                minX<=1||maxX>=width-2||minY<=top||maxY>=height-2)continue;
            boolean[] shape=new boolean[w*h];
            for(int p:component)shape[(p/width-minY)*w+p%width-minX]=true;
            int direction=direction(shape,w,h);
            if(direction!=0)glyphs.add(new Glyph(direction,(minX+maxX+1)*.5f,(minY+maxY+1)*.5f,(w+h)*.5f));
            if(glyphs.size()>12)return null;
        }
        Pad candidate=null;
        for(Glyph u:glyphs)if(u.direction()==1)for(Glyph l:glyphs)if(l.direction()==2)
            for(Glyph r:glyphs)if(r.direction()==3)for(Glyph d:glyphs)if(d.direction()==4){
                if(!cluster(u,l,r,d,width,height))continue;
                if(candidate!=null)return null; // ambiguous pads
                candidate=new Pad(point(u,width,height),point(l,width,height),point(r,width,height),point(d,width,height));
            }
        return candidate;
    }
    private static Point point(Glyph g,int w,int h){return new Point(g.x()/w,g.y()/h);}
    private static void visit(int i,boolean[] bright,boolean[] seen,ArrayDeque<Integer> q){
        if(bright[i]&&!seen[i]){seen[i]=true;q.add(i);}
    }
    static boolean template(int direction,double x,double y){
        double u=x,v=y;
        switch(direction){
            case 2 -> {u=y;v=x;}
            case 3 -> {u=y;v=1-x;}
            case 4 -> {u=x;v=1-y;}
        }
        double half=v<.55?v/.55*.5:.17;
        return Math.abs(u-.5)<=half;
    }
    private static int direction(boolean[] shape,int w,int h){
        int best=0;double high=0,second=0;
        for(int d=1;d<=4;d++){
            int overlap=0,union=0;
            for(int y=0;y<h;y++)for(int x=0;x<w;x++){
                boolean a=shape[y*w+x],b=template(d,(x+.5)/w,(y+.5)/h);
                if(a&&b)overlap++;if(a||b)union++;
            }
            double score=union==0?0:overlap/(double)union;
            if(score>high){second=high;high=score;best=d;}else second=Math.max(second,score);
        }
        return high>=.78&&high-second>=.13?best:0;
    }
    private static boolean cluster(Glyph u,Glyph l,Glyph r,Glyph d,int w,int h){
        float cx=(l.x()+r.x())/2,cy=(u.y()+d.y())/2;
        float dx=(r.x()-l.x())/2,dy=(d.y()-u.y())/2;
        float min=Math.min(Math.min(u.scale(),d.scale()),Math.min(l.scale(),r.scale()));
        float max=Math.max(Math.max(u.scale(),d.scale()),Math.max(l.scale(),r.scale()));
        if(min<=0||max/min>1.5||dx<max*.8||dy<max*.8||dx>Math.min(w,h)*.20||dy>Math.min(w,h)*.20||dx/dy<.6||dx/dy>1.6)return false;
        return cy>h*.56f&&Math.abs(u.x()-cx)<dx*.28&&Math.abs(d.x()-cx)<dx*.28&&
            Math.abs(l.y()-cy)<dy*.28&&Math.abs(r.y()-cy)<dy*.28;
    }
    private PixelPad(){}
}