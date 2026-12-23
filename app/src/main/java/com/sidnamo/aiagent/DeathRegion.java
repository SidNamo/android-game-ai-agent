package com.sidnamo.aiagent;

import java.io.*;
import java.util.List;
import java.util.Locale;

/**
 * 1.0.12: a user-drawn "only visible when dead" region (result panel, retry button shape...).
 * The template is the region cut from the original window screenshot and reduced to a long side of
 * {@link #LONG} px (aspect kept). Only that region is ever compared, so a changing game background
 * elsewhere does not matter.
 *
 * Judging source:
 * <ul>
 *   <li>{@link Source#GRID}: the region covers at least {@link #GRID_MIN_LONG}x{@link #GRID_MIN_SHORT}
 *   cells of the 64x64 screen-share grid. Judged on every stream frame (~22 Hz) at grid resolution
 *   against a grid template cut from the stream frame seen when the editor opened (same sampling as
 *   the live frames). The screenshot template must agree with it, otherwise the screen changed.</li>
 *   <li>{@link Source#SHOT}: smaller regions (or no stream frame at open). Judged on each screenshot
 *   (~0.65-1 s) by cutting the original screenshot to the template size.</li>
 * </ul>
 * Registration is refused unless the region differs clearly from at least three recent gameplay
 * frames; the match threshold is derived from that margin.
 */
final class DeathRegion {
    enum Source { GRID, SHOT }
    enum Reason { OK, INVALID_REGION, BLANK, SCREEN_CHANGED, TOO_FEW_PLAY }
    static final int LONG=64, GRID=FineEncoder.SIDE;
    static final int GRID_MIN_LONG=16, GRID_MIN_SHORT=6;
    static final float FAR=.08f, MIN_THRESHOLD=.03f, MAX_THRESHOLD=.08f, GRID_AGREE=.15f, MIN_CONTRAST=.08f;
    static final int MIN_PLAY=3, VERSION=1;
    static final long GRID_GAP=1000, SHOT_GAP=2500;

    /** ARGB pixels; when cut out of a larger window image, (x,y) is its offset and (fullW,fullH) the window size. */
    record Image(int[] px,int w,int h,int x,int y,int fullW,int fullH){
        Image{
            if(px==null||w<=0||h<=0||px.length!=w*h||fullW<w+x||fullH<h+y||x<0||y<0)throw new IllegalArgumentException("image");
        }
        static Image whole(int[] px,int w,int h){return new Image(px,w,h,0,0,w,h);}
    }
    record Template(ScoreRegion.Rect region,Source source,int w,int h,byte[] rgb,int gw,int gh,byte[] grid,float threshold){
        Template{
            if(region==null||!valid(region)||w<1||h<1||w>LONG||h>LONG||rgb==null||rgb.length!=w*h*3||
                !Float.isFinite(threshold)||threshold<MIN_THRESHOLD||threshold>MAX_THRESHOLD)throw new IllegalArgumentException("template");
            if(source==Source.GRID&&(gw<1||gh<1||gw>GRID||gh>GRID||grid==null||grid.length!=gw*gh*3))throw new IllegalArgumentException("grid");
            if(source==Source.SHOT&&grid!=null)throw new IllegalArgumentException("grid");
        }
        /** Distance of the live 64x64 stream grid (GRID source only). */
        float gridDistance(int[] grid64){
            if(source!=Source.GRID||grid64==null||grid64.length!=GRID*GRID)return Float.NaN;
            return distance(grid,sample(Image.whole(grid64,GRID,GRID),region,gw,gh));
        }
        /** Distance of a window screenshot (or a cut of it containing the region) at template size. */
        float shotDistance(Image shot){return shot==null?Float.NaN:distance(rgb,sample(shot,region,w,h));}
        boolean matches(float d){return Float.isFinite(d)&&d<=threshold;}
    }
    /** playCount: gameplay references compared (1.0.17), -1 = not counted. */
    record Outcome(Template template,Reason reason,float nearestPlay,int farPlay,int playCount){
        Outcome(Template template,Reason reason,float nearestPlay,int farPlay){this(template,reason,nearestPlay,farPlay,-1);}
    }

    // ---- 1.0.17 gameplay history for registration ----
    /** Gameplay reference history: one frame per second for up to 3 minutes (grids), 40 screenshots (2 s apart). */
    static final int HISTORY_GRID_MS=1000, HISTORY_GRIDS=180, HISTORY_SHOT_MS=2000, HISTORY_SHOTS=40;
    /** Whole-frame distance under which two frames are the same screen (a static death/result screen). */
    static final float SAME_SCREEN=.02f;
    private static final ScoreRegion.Rect FULL=new ScoreRegion.Rect(0,0,1,1);
    /** Mean RGB difference of two whole frames at 16x16 (cheap; any sizes). */
    static float screenDistance(Image a,Image b){
        if(a==null||b==null)return Float.NaN;
        return distance(sample(a,FULL,16,16),sample(b,FULL,16,16));
    }
    static boolean sameScreen(Image a,Image b){float d=screenDistance(a,b);return Float.isFinite(d)&&d<SAME_SCREEN;}
    /**
     * Start of the trailing run (frames oldest -> newest) that shows the same screen as open, the
     * screen when the editor opened: the time spent on the death screen. References before it are the
     * real gameplay. open==null: no run (size).
     */
    static int dwellStart(java.util.List<Image> frames,Image open){
        int i=frames.size();
        if(open==null)return i;
        while(i>0&&sameScreen(frames.get(i-1),open))i--;
        return i;
    }
    /**
     * Whether a new reference is recorded: at most one per interval, and a frame showing the same
     * screen as the last recorded one is not (a long stay on one screen cannot push gameplay out).
     */
    static boolean recordFrame(long lastAt,Image last,long at,Image next,int intervalMs){
        if(next==null)return false;
        if(last!=null&&at-lastAt<intervalMs)return false;
        return last==null||!sameScreen(last,next);
    }

    static boolean valid(ScoreRegion.Rect r){
        return r!=null&&Float.isFinite(r.left())&&Float.isFinite(r.top())&&Float.isFinite(r.right())&&Float.isFinite(r.bottom())&&
            r.left()>=0&&r.top()>=0&&r.right()<=1&&r.bottom()<=1&&r.right()-r.left()>=.03f&&r.bottom()-r.top()>=.02f;
    }
    /** Template size: long side {@link #LONG}, short side by the region's pixel aspect in the window. */
    static int[] templateSize(ScoreRegion.Rect r,int winW,int winH){
        double pw=(r.right()-r.left())*winW,ph=(r.bottom()-r.top())*winH;
        if(pw>=ph)return new int[]{LONG,(int)Math.max(1,Math.min(LONG,Math.round(LONG*ph/pw)))};
        return new int[]{(int)Math.max(1,Math.min(LONG,Math.round(LONG*pw/ph))),LONG};
    }
    /** Cells of the 64x64 grid covered by the region. */
    static int[] gridSize(ScoreRegion.Rect r){
        return new int[]{Math.max(1,Math.round((r.right()-r.left())*GRID)),Math.max(1,Math.round((r.bottom()-r.top())*GRID))};
    }
    static Source source(ScoreRegion.Rect r){
        int[] g=gridSize(r);
        return Math.max(g[0],g[1])>=GRID_MIN_LONG&&Math.min(g[0],g[1])>=GRID_MIN_SHORT?Source.GRID:Source.SHOT;
    }
    /** Integer pixel box {x,y,w,h} of the region in a window image (at least 1x1), for cutting a screenshot. */
    static int[] pixelBox(ScoreRegion.Rect r,int winW,int winH){
        int x0=Math.max(0,Math.min(winW-1,(int)Math.floor(r.left()*winW))),y0=Math.max(0,Math.min(winH-1,(int)Math.floor(r.top()*winH)));
        int x1=Math.max(x0+1,Math.min(winW,(int)Math.ceil(r.right()*winW))),y1=Math.max(y0+1,Math.min(winH,(int)Math.ceil(r.bottom()*winH)));
        return new int[]{x0,y0,x1-x0,y1-y0};
    }
    /**
     * Area-weighted resample of the region (window-normalized) to ow x oh RGB bytes. When the image is
     * a cut of the window, its offset is honoured. Pixels outside the image count as black.
     */
    static byte[] sample(Image img,ScoreRegion.Rect r,int ow,int oh){
        double sx0=r.left()*img.fullW()-img.x(),sy0=r.top()*img.fullH()-img.y();
        double sw=(r.right()-r.left())*img.fullW()/ow,sh=(r.bottom()-r.top())*img.fullH()/oh;
        byte[] out=new byte[ow*oh*3];
        for(int oy=0;oy<oh;oy++){
            double ya=sy0+oy*sh,yb=ya+sh;
            int ys=(int)Math.floor(ya),ye=(int)Math.ceil(yb);
            for(int ox=0;ox<ow;ox++){
                double xa=sx0+ox*sw,xb=xa+sw;
                int xs=(int)Math.floor(xa),xe=(int)Math.ceil(xb);
                double rr=0,gg=0,bb=0,area=0;
                for(int y=ys;y<ye;y++){
                    double wy=Math.min(yb,y+1)-Math.max(ya,y);if(wy<=0)continue;
                    for(int x=xs;x<xe;x++){
                        double wx=Math.min(xb,x+1)-Math.max(xa,x);if(wx<=0)continue;
                        double a=wx*wy;area+=a;
                        if(x<0||y<0||x>=img.w()||y>=img.h())continue;
                        int p=img.px()[y*img.w()+x];
                        rr+=a*((p>>>16)&255);gg+=a*((p>>>8)&255);bb+=a*(p&255);
                    }
                }
                int i=3*(oy*ow+ox);
                if(area>0){out[i]=(byte)Math.round(rr/area);out[i+1]=(byte)Math.round(gg/area);out[i+2]=(byte)Math.round(bb/area);}
            }
        }
        return out;
    }
    /** Resample RGB bytes (w x h) to ow x oh with the same area weighting. */
    static byte[] resize(byte[] rgb,int w,int h,int ow,int oh){
        int[] px=new int[w*h];
        for(int i=0;i<px.length;i++)px[i]=0xff000000|(rgb[3*i]&255)<<16|(rgb[3*i+1]&255)<<8|(rgb[3*i+2]&255);
        return sample(Image.whole(px,w,h),new ScoreRegion.Rect(0,0,1,1),ow,oh);
    }
    /** Mean absolute RGB difference in [0,1]. */
    static float distance(byte[] a,byte[] b){
        if(a==null||b==null||a.length!=b.length||a.length==0)return Float.NaN;
        long d=0;for(int i=0;i<a.length;i++)d+=Math.abs((a[i]&255)-(b[i]&255));
        return d/(255f*a.length);
    }
    static float contrast(byte[] rgb){
        float lo=1,hi=0;
        for(int i=0;i+2<rgb.length;i+=3){float l=((rgb[i]&255)*3+(rgb[i+1]&255)*6+(rgb[i+2]&255))/2550f;lo=Math.min(lo,l);hi=Math.max(hi,l);}
        return hi-lo;
    }
    /**
     * Builds a template from the death screenshot (whole window or a cut containing the region).
     * openGrid: 64x64 stream grid seen when the editor opened (null if none, then SHOT is used).
     * playGrids / playShots: recent gameplay stream grids and (downscaled) screenshots, whole window.
     */
    static Outcome create(ScoreRegion.Rect region,Image shot,int[] openGrid,List<int[]> playGrids,List<Image> playShots){
        if(!valid(region)||shot==null)return new Outcome(null,Reason.INVALID_REGION,Float.NaN,0);
        int[] size=templateSize(region,shot.fullW(),shot.fullH());
        byte[] rgb=sample(shot,region,size[0],size[1]);
        if(contrast(rgb)<MIN_CONTRAST)return new Outcome(null,Reason.BLANK,Float.NaN,0);
        Source source=source(region);
        if(openGrid==null||openGrid.length!=GRID*GRID)source=Source.SHOT;
        byte[] reference;int[] refSize;byte[] grid=null;int gw=0,gh=0;
        if(source==Source.GRID){
            int[] g=gridSize(region);gw=g[0];gh=g[1];
            grid=sample(Image.whole(openGrid,GRID,GRID),region,gw,gh);
            if(distance(resize(rgb,size[0],size[1],gw,gh),grid)>GRID_AGREE)return new Outcome(null,Reason.SCREEN_CHANGED,Float.NaN,0);
            reference=grid;refSize=g;
        }else{reference=rgb;refSize=size;}
        float nearest=Float.NaN,minFar=1;int far=0;
        if(source==Source.GRID){
            if(playGrids!=null)for(int[] p:playGrids){
                if(p==null||p.length!=GRID*GRID)continue;
                float d=distance(reference,sample(Image.whole(p,GRID,GRID),region,refSize[0],refSize[1]));
                nearest=Float.isNaN(nearest)?d:Math.min(nearest,d);
                if(d>=FAR){far++;minFar=Math.min(minFar,d);}
            }
        }else if(playShots!=null)for(Image p:playShots){
            if(p==null)continue;
            float d=distance(reference,sample(p,region,refSize[0],refSize[1]));
            nearest=Float.isNaN(nearest)?d:Math.min(nearest,d);
            if(d>=FAR){far++;minFar=Math.min(minFar,d);}
        }
        int count=source==Source.GRID?(playGrids==null?0:playGrids.size()):(playShots==null?0:playShots.size());
        if(far<MIN_PLAY)return new Outcome(null,Reason.TOO_FEW_PLAY,nearest,far,count);
        float threshold=Math.max(MIN_THRESHOLD,Math.min(MAX_THRESHOLD,.4f*minFar));
        return new Outcome(new Template(region,source,size[0],size[1],rgb,gw,gh,grid,threshold),Reason.OK,nearest,far,count);
    }
    static String refusal(Outcome o){
        return switch(o.reason()){
            case OK -> "등록 가능";
            case INVALID_REGION -> "영역이 너무 작습니다";
            case BLANK -> "영역이 단색/빈 화면입니다";
            case SCREEN_CHANGED -> "편집기를 연 뒤 화면이 바뀌었습니다 · 죽은 화면에서 다시";
            case TOO_FEW_PLAY -> String.format(Locale.ROOT,"최근 플레이 화면과 구별되지 않음 (플레이 기록 %s장 중 다른 화면 %d장, 필요 %d장, 최소 차이 %s) · 죽었을 때만 보이는 부분을 덮거나 플레이 후 다시",
                o.playCount()<0?"-":Integer.toString(o.playCount()),o.farPlay(),MIN_PLAY,Float.isNaN(o.nearestPlay())?"-":String.format(Locale.ROOT,"%.2f",o.nearestPlay()));
        };
    }
    static String sourceLabel(Source s){return s==Source.GRID?"고속":"스크린샷";}
    /** "일치 0.02" / "불일치 0.31" / "-" */
    static String judge(Template t,float d){
        if(t==null||!Float.isFinite(d))return "-";
        return String.format(Locale.ROOT,"%s %.2f",t.matches(d)?"일치":"불일치",d);
    }

    // ---- persistence (small file per game/screen size; written atomically) ----
    static void write(OutputStream raw,Template t) throws IOException {
        DataOutputStream out=new DataOutputStream(raw);
        out.writeInt(0x44524731);out.writeInt(VERSION);
        out.writeFloat(t.region().left());out.writeFloat(t.region().top());out.writeFloat(t.region().right());out.writeFloat(t.region().bottom());
        out.writeByte(t.source().ordinal());out.writeFloat(t.threshold());
        out.writeShort(t.w());out.writeShort(t.h());out.write(t.rgb());
        out.writeShort(t.gw());out.writeShort(t.gh());if(t.grid()!=null)out.write(t.grid());
        out.flush();
    }
    static Template read(InputStream raw){
        try{
            DataInputStream in=new DataInputStream(raw);
            if(in.readInt()!=0x44524731||in.readInt()!=VERSION)return null;
            var region=new ScoreRegion.Rect(in.readFloat(),in.readFloat(),in.readFloat(),in.readFloat());
            int s=in.readByte();if(s<0||s>=Source.values().length)return null;
            float th=in.readFloat();
            int w=in.readShort(),h=in.readShort();if(w<1||h<1||w>LONG||h>LONG)return null;
            byte[] rgb=new byte[w*h*3];in.readFully(rgb);
            int gw=in.readShort(),gh=in.readShort();byte[] grid=null;
            if(Source.values()[s]==Source.GRID){if(gw<1||gh<1||gw>GRID||gh>GRID)return null;grid=new byte[gw*gh*3];in.readFully(grid);}
            if(in.read()!=-1)return null;
            return new Template(region,Source.values()[s],w,h,rgb,gw,gh,grid,th);
        }catch(IOException|RuntimeException e){return null;}
    }
    static Template load(File file){
        if(file==null||!file.isFile()||file.length()>64*1024)return null;
        try(InputStream in=new BufferedInputStream(new FileInputStream(file))){return read(in);}catch(IOException e){return null;}
    }
    static void save(File file,Template t) throws IOException {
        File dir=file.getParentFile();if(dir!=null&&!dir.isDirectory()&&!dir.mkdirs())throw new IOException("mkdirs");
        File tmp=new File(dir,file.getName()+".tmp");
        try(FileOutputStream out=new FileOutputStream(tmp)){write(out,t);out.getFD().sync();}
        java.nio.file.Files.move(tmp.toPath(),file.toPath(),java.nio.file.StandardCopyOption.REPLACE_EXISTING,java.nio.file.StandardCopyOption.ATOMIC_MOVE);
    }

    /** Successive-match confirmation; after a confirmed death it stays DEAD until the region leaves. */
    static final class Watch {
        enum Status { NORMAL, PENDING, CONFIRMED, DEAD }
        static final int CONFIRM=2, LEAVE=3;
        static final long MIN_SPAN=150;
        private int streak,away;
        private long first,last,seen;
        private boolean dead;
        /** 1.0.14: first matching frame of the last confirmed death (death screen first seen). */
        long seen(){return seen;}
        void clear(){streak=0;away=0;dead=false;first=last=0;}
        boolean dead(){return dead;}
        /** The user registered the template while already on the death screen. */
        void markDead(){dead=true;streak=0;away=0;}
        Status current(){return dead?Status.DEAD:streak>0?Status.PENDING:Status.NORMAL;}
        /** match==null: no template (resets). maxGap: longest allowed time between two matches. */
        Status observe(Boolean match,long now,long maxGap){
            if(match==null){clear();return Status.NORMAL;}
            if(dead){
                if(match){away=0;return Status.DEAD;}
                if(++away>=LEAVE){dead=false;away=0;streak=0;return Status.NORMAL;}
                return Status.DEAD;
            }
            if(!match||now<last||now-last>maxGap&&streak>0){streak=0;if(!match)return Status.NORMAL;}
            if(streak==0)first=now;
            streak++;last=now;
            if(streak>=CONFIRM&&now-first>=MIN_SPAN){dead=true;streak=0;away=0;seen=first;return Status.CONFIRMED;}
            return Status.PENDING;
        }
    }
    private DeathRegion(){}
}
