package com.sidnamo.aiagent;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * 1.0.14: when did the player actually die? A death screen (registered region, score reset, result
 * text) appears some time after the fatal moment (the "death animation"). Given the time the death
 * screen was FIRST seen, this estimates the real death moment so the loss penalty lands on the
 * actions just before it.
 *
 * <p>Cues, per death:
 * <ul><li><b>screen response</b>: every completed action records how much the 64x64 frame changed
 * over it. Baseline = median change of the steps 3.5..12 s before the death screen. The trailing run
 * of "quiet" steps (change &lt; 40% of the baseline) that reaches the death screen marks the moment
 * the game stopped reacting; the death is the end of the last responsive step before that run.</li>
 * <li><b>last score increase</b>: the player was alive when the score last went up, so the death is
 * never placed before it.</li></ul>
 * Every response cue gives a sample "death → death screen" delay; the per-game median of the recent
 * samples (3 or more) is used instead of a single noisy cue. A manual per-game delay overrides all.
 */
final class DeathTiming {
    static final long WINDOW=3500, MAX_DELAY=3000, HISTORY=12_000, REACH=600;
    static final int KEEP=9, MIN_SAMPLES=3, BASELINE_MIN=5, QUIET_RUN=2;
    static final float QUIET=.4f, STATIC=.002f;
    enum Basis { MANUAL, LEARNED, RESPONSE, NONE }
    /** deathAt: estimated death moment; cue: this death's response cue (or -1 when none). */
    record Estimate(long deathAt,long seenAt,Basis basis,long cueDelay,boolean scoreBound){
        long delay(){return seenAt-deathAt;}
    }
    private record Step(long endedAt,float change){}
    private final ArrayDeque<Step> steps=new ArrayDeque<>();
    private final ArrayDeque<Long> samples=new ArrayDeque<>();
    private long manual=-1;
    private long lastScoreUp=Long.MIN_VALUE;
    private Estimate last;

    /** Mean absolute luminance change (0..1) between two frames, ignoring the blanked top rows. */
    static float change(FineEncoder.Frame a,FineEncoder.Frame b){
        if(a==null||b==null)return 0;
        long sum=0;int from=FineEncoder.BLANK_ROWS*FineEncoder.SIDE;
        for(int i=from;i<FineEncoder.PIXELS;i++)sum+=Math.abs((a.lum()[i]&255)-(b.lum()[i]&255));
        return sum/(255f*(FineEncoder.PIXELS-from));
    }
    /** A completed action (gameplay only, not on a confirmed death screen). */
    void step(long endedAt,float change){
        if(!Float.isFinite(change)||change<0)return;
        if(!steps.isEmpty()&&endedAt<steps.peekLast().endedAt())steps.clear();
        steps.addLast(new Step(endedAt,change));
        while(!steps.isEmpty()&&endedAt-steps.peekFirst().endedAt()>HISTORY)steps.removeFirst();
    }
    void scoreUp(long at){lastScoreUp=at;}
    /** Game/window change: recent observations no longer describe this game. Learned delays stay. */
    void clearRecent(){steps.clear();lastScoreUp=Long.MIN_VALUE;}
    /** Manual delay in ms (0..MAX_DELAY), or -1 for automatic. */
    void manual(long ms){manual=ms<0?-1:Math.min(MAX_DELAY,ms);}
    long manual(){return manual;}
    int sampleCount(){return samples.size();}
    Estimate last(){return last;}

    /** Death moment from the screen response before the death screen first seen at seen, or -1. */
    long responseCue(long seen){
        var list=new ArrayList<Step>();
        for(var s:steps)if(s.endedAt()<=seen&&seen-s.endedAt()<=HISTORY)list.add(s);
        if(list.isEmpty()||seen-list.get(list.size()-1).endedAt()>REACH)return -1;
        var base=new ArrayList<Float>();
        for(var s:list)if(seen-s.endedAt()>WINDOW)base.add(s.change());
        if(base.size()<BASELINE_MIN)return -1;
        float[] b=new float[base.size()];for(int i=0;i<b.length;i++)b[i]=base.get(i);
        float baseline=median(b);
        if(baseline<=STATIC)return -1; // a static screen gives no response cue
        int i=list.size()-1,run=0;
        while(i>=0&&list.get(i).change()<QUIET*baseline&&seen-list.get(i).endedAt()<=WINDOW){run++;i--;}
        if(run<QUIET_RUN||i<0)return -1;
        long at=list.get(i).endedAt();
        return seen-at<=MAX_DELAY?at:-1;
    }
    /** Estimates the death moment for a death screen first seen at seen, and learns from the cue. */
    Estimate estimate(long seen){
        long cue=responseCue(seen);
        long cueDelay=cue<0?-1:seen-cue;
        long death;Basis basis;
        if(manual>=0){death=seen-manual;basis=Basis.MANUAL;}
        else if(samples.size()>=MIN_SAMPLES){death=seen-learned();basis=Basis.LEARNED;}
        else if(cue>=0){death=cue;basis=Basis.RESPONSE;}
        else{death=seen;basis=Basis.NONE;}
        if(cueDelay>=0){if(samples.size()>=KEEP)samples.removeFirst();samples.addLast(cueDelay);}
        boolean bound=false;
        if(lastScoreUp!=Long.MIN_VALUE&&lastScoreUp<=seen&&seen-lastScoreUp<=WINDOW&&lastScoreUp>death){death=lastScoreUp;bound=true;}
        death=Math.max(seen-MAX_DELAY,Math.min(seen,death));
        steps.clear();
        last=new Estimate(death,seen,basis,cueDelay,bound);
        return last;
    }
    /** Median of the learned delays (ms), or -1 without samples. */
    long learned(){
        if(samples.isEmpty())return -1;
        long[] v=new long[samples.size()];int n=0;for(long s:samples)v[n++]=s;
        Arrays.sort(v);
        return v.length%2==1?v[v.length/2]:(v[v.length/2-1]+v[v.length/2])/2;
    }
    private static float median(float[] v){
        Arrays.sort(v);return v.length%2==1?v[v.length/2]:(v[v.length/2-1]+v[v.length/2])/2;
    }
    private static String sec(long ms){return String.format(Locale.ROOT,"%.2fs",ms/1000.0);}
    /** Board row text, e.g. "자동 0.80s (죽음 5회 중앙값) · 마지막 화면 반응 0.75s". */
    String label(){
        String head;
        if(manual>=0)head="수동 "+sec(manual)+(samples.isEmpty()?"":" (자동 추정 "+sec(learned())+", "+samples.size()+"회)");
        else if(samples.size()>=MIN_SAMPLES)head="자동 "+sec(learned())+" (죽음 "+samples.size()+"회 중앙값)";
        else if(!samples.isEmpty())head="추정 중 · 표본 "+samples.size()+"/"+MIN_SAMPLES+" (중앙값 "+sec(learned())+")";
        else head="표본 없음 · 죽음 화면 시각 기준";
        if(last!=null)head+=" · 마지막 "+switch(last.basis()){
            case MANUAL -> "수동";case LEARNED -> "학습값";case RESPONSE -> "화면 반응";case NONE -> "단서 없음";
        }+" "+sec(last.delay())+(last.scoreBound()?"(점수 증가로 제한)":"");
        return head;
    }
    /** Persistence: "m=1200;s=800,650" (manual -1 when automatic). */
    String encode(){
        StringBuilder b=new StringBuilder("m=").append(manual).append(";s=");
        boolean first=true;for(long s:samples){if(!first)b.append(',');b.append(s);first=false;}
        return b.toString();
    }
    static DeathTiming decode(String text){
        var t=new DeathTiming();
        if(text==null||text.length()>400)return t;
        try{
            for(String part:text.split(";")){
                if(part.startsWith("m="))t.manual(Long.parseLong(part.substring(2)));
                else if(part.startsWith("s=")&&part.length()>2)for(String v:part.substring(2).split(",")){
                    long ms=Long.parseLong(v);
                    if(ms>=0&&ms<=MAX_DELAY){if(t.samples.size()>=KEEP)t.samples.removeFirst();t.samples.addLast(ms);}
                }
            }
        }catch(RuntimeException e){return new DeathTiming();}
        return t;
    }
    List<Long> samples(){return List.copyOf(samples);}
}
