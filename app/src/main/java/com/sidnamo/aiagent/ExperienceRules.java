package com.sidnamo.aiagent;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * 1.0.21 pure rules of the disk experience store (no files, no Android): record size, how many
 * experiences fit a capacity, the effective limit when the device is short of space, which segments
 * are deleted first (old normal ones; important ones keep a reserved share), how a training batch is
 * mixed, and the status text. Unit tested.
 */
final class ExperienceRules {
    static final long GB=1L<<30;
    static final int DEFAULT_GB=10, MIN_GB=1, MAX_GB=50;
    /** Space left free on the device whatever the chosen capacity. */
    static final long MIN_FREE=GB;
    /** Share of the limit reserved for important experiences (death, score change). */
    static final double IMPORTANT_RESERVE=.20;
    /** |reward| at or above this (or a terminal step) makes an experience important. */
    static final float IMPORTANT_REWARD=.3f;
    static final int HEADER=32, FRAME_BYTES=3*FineEncoder.PIXELS, FRAMES=4;
    static final long SEGMENT_BYTES=64L<<20;
    /**
     * 1.0.23: replay slots for a training batch of this size besides the newest transition (1.0.21 used a
     * fixed 4 with the disk store); split by {@link #batch} in the same recent/old/important ratio.
     */
    static int slots(int batch){return Math.max(1,batch-1);}

    /** Fixed record: header + quantized extras of state and next + four 64x64 frames (lum, rb, gm). */
    static int recordBytes(int extras){return HEADER+2*extras+FRAMES*FRAME_BYTES;}
    static int segmentRecords(int extras){return (int)Math.max(1,SEGMENT_BYTES/recordBytes(extras));}
    static long records(long limitBytes,int extras){return Math.max(0,limitBytes)/recordBytes(extras);}
    static long bytesOf(int gb){return Math.max(MIN_GB,Math.min(MAX_GB,gb))*GB;}
    static int clampGb(int gb){return Math.max(MIN_GB,Math.min(MAX_GB,gb));}
    static boolean important(float reward,boolean terminal){return terminal||Math.abs(reward)>=IMPORTANT_REWARD;}

    /** The chosen limit, lowered so that at least {@link #MIN_FREE} stays free (used is already on disk). */
    static long effectiveLimit(long limit,long used,long usable){
        long room=used+Math.max(0,usable)-MIN_FREE;
        return Math.max(0,Math.min(limit,room));
    }

    record Segment(String name,boolean important,long bytes,long age){}
    /**
     * Segments to delete, in order, until the total is within limit. Important segments inside their
     * reserve ({@link #IMPORTANT_RESERVE} of the limit) are deleted only when nothing else is left;
     * beyond it the oldest segment of either kind goes first. Otherwise oldest normal first.
     */
    static List<Segment> evict(List<Segment> all,long limit){
        ArrayList<Segment> normal=new ArrayList<>(),imp=new ArrayList<>();
        long total=0,impBytes=0;
        for(var s:all){total+=s.bytes();if(s.important()){imp.add(s);impBytes+=s.bytes();}else normal.add(s);}
        Comparator<Segment> byAge=Comparator.comparingLong(Segment::age).thenComparing(Segment::name);
        normal.sort(byAge);imp.sort(byAge);
        long reserve=(long)(Math.max(0,limit)*IMPORTANT_RESERVE);
        var out=new ArrayList<Segment>();
        while(total>limit&&(!normal.isEmpty()||!imp.isEmpty())){
            Segment pick;
            if(normal.isEmpty())pick=imp.get(0);
            else if(!imp.isEmpty()&&impBytes>reserve)pick=imp.get(0).age()<normal.get(0).age()?imp.get(0):normal.get(0);
            else pick=normal.get(0);
            if(pick.important()){imp.remove(0);impBytes-=pick.bytes();}else normal.remove(0);
            total-=pick.bytes();out.add(pick);
        }
        return out;
    }

    /** Replay mix: {recent (RAM), old (disk, normal), important (disk)}; ram counts the newest transition too. */
    static int[] batch(int slots,int ram,long normal,long important){
        int recent=slots/2,old=(slots-recent)/2,imp=slots-recent-old;
        if(important<=0){old+=imp;imp=0;}
        if(normal<=0){if(important>0)imp+=old;else recent+=old;old=0;}
        if(ram<=1){
            if(normal>0)old+=recent;else if(important>0)imp+=recent;
            recent=0;
        }
        return new int[]{recent,old,imp};
    }

    static String gb(long bytes){
        double g=bytes/(double)GB;
        if(g>=10||Math.abs(g-Math.rint(g))<.05)return String.format(Locale.ROOT,"%.0fGB",g);
        return String.format(Locale.ROOT,"%.1fGB",g);
    }
    /** 950 → "950", 4000 → "4천", 4500 → "4.5천", 12000 → "1.2만", 120000 → "12만". */
    static String count(long n){
        if(n<1000)return Long.toString(Math.max(0,n));
        if(n<10_000)return trim(n/1000.0)+"천";
        if(n<100_000)return trim(n/10_000.0)+"만";
        return (n/10_000)+"만";
    }
    private static String trim(double v){
        double r=Math.floor(v*10)/10;
        return r==Math.rint(r)?Long.toString((long)r):String.format(Locale.ROOT,"%.1f",r);
    }
    /** "3.2GB / 10GB · 12만 개 (중요 4천)" plus the space note when the device limit is lower. */
    static String status(long used,long limit,long effective,long records,long important){
        String s=gb(used)+" / "+gb(limit)+" · "+count(records)+" 개 (중요 "+count(important)+")";
        if(effective<limit)s+=" · 저장 공간 부족: "+gb(effective)+"까지만";
        return s;
    }
}
