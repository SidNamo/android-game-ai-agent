package com.sidnamo.aiagent;

import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 1.0.22 per-game (profile) round history: one record per finished round (판) with its final score (the
 * best score seen in that round, or {@link #NONE}), the wall time it ended and the death cause; plus
 * "marks" (reward settings / buttons / learning view changed) drawn as dotted lines on the graph.
 * Pure Java (no Android types, unit tested). Only display: it never feeds learning, rewards or models.
 *
 * <p>Round boundaries: {@link #end} counts a round only once. After an end the log is disarmed and arms
 * again when a new round is visibly playing: a score reading that differs from the stale one shown on the
 * death/result screen, or {@link #REARM_MS} without any reading (games without a score). Score readings
 * equal to the stale value while disarmed are ignored, so the old score does not leak into the next round.
 *
 * <p>File format (append only): records {@code 1,int score,long wall,UTF cause} (round),
 * {@code 2,long wall,long round,UTF label} (mark), {@code 0,long base} (first round number, written when the
 * file is compacted). A truncated last record (crash while writing) is ignored.
 */
final class EpisodeLog {
    static final int NONE=Integer.MIN_VALUE;
    static final int MAX=100_000;
    static final int AVG=100;
    static final long REARM_MS=10_000;
    static final int CAUSE_MAX=40;
    record Episode(long number,int score,long wall,String cause){}
    record Mark(long round,long wall,String label){}

    /** Number of the first kept round (1-based); older rounds were dropped. */
    private long base=1;
    private final ArrayList<Episode> episodes=new ArrayList<>();
    private final ArrayList<Mark> marks=new ArrayList<>();
    private int roundBest=NONE;
    private boolean armed=true;
    private Integer stale;
    private long endedAt;
    private int version;
    /** Round records in the file (dropped ones included), to know when to compact it. */
    private long fileRounds;
    synchronized long fileRounds(){return fileRounds;}
    synchronized void fileRounds(long n){fileRounds=n;}

    synchronized int size(){return episodes.size();}
    synchronized long total(){return base-1+episodes.size();}
    synchronized int version(){return version;}
    synchronized List<Episode> episodes(){return List.copyOf(episodes);}
    synchronized List<Mark> marks(){return List.copyOf(marks);}
    synchronized int roundBest(){return roundBest;}

    /** A trusted score reading of the current round (null = none this frame). */
    synchronized void score(Integer value,long wall){
        if(!armed){
            if(value==null){if(endedAt>0&&wall-endedAt>=REARM_MS)arm();return;}
            if(stale!=null&&value.intValue()==stale.intValue()){
                if(endedAt>0&&wall-endedAt>=REARM_MS)arm(); // the next round really shows the old value
                else return;
            }else arm();
        }
        if(value!=null&&(roundBest==NONE||value>roundBest))roundBest=value;
    }
    /** Time passes without readings: games with no score arm again after REARM_MS. */
    synchronized void tick(long wall){if(!armed&&endedAt>0&&wall-endedAt>=REARM_MS)arm();}
    private void arm(){armed=true;stale=null;}
    synchronized boolean armed(){return armed;}
    /**
     * Round ended (death confirmed, result text, score reset). Returns the new record, or null when this
     * round was already counted (duplicate loss signals of one death).
     */
    synchronized Episode end(long wall,String cause,Integer shown){
        if(!armed)return null;
        var e=new Episode(total()+1,roundBest,wall,cause(cause));
        episodes.add(e);
        roundBest=NONE;armed=false;endedAt=wall;stale=shown;
        trim();version++;
        return e;
    }
    synchronized Mark mark(long wall,String label){
        var m=new Mark(total(),wall,cause(label));
        marks.add(m);version++;return m;
    }
    static String cause(String s){
        String c=s==null?"":s.replace('\n',' ').strip();
        return c.length()>CAUSE_MAX?c.substring(0,CAUSE_MAX):c;
    }
    private void trim(){
        int over=episodes.size()-MAX;
        if(over<=0)return;
        episodes.subList(0,over).clear();base+=over;
        marks.removeIf(m->m.round()<base-1);
    }
    /** Clears everything (the 기록 초기화 button). */
    synchronized void clear(){fileRounds=0;episodes.clear();marks.clear();base=1;roundBest=NONE;armed=true;stale=null;endedAt=0;version++;}

    // ---- statistics ----
    record Summary(long rounds,double recentAvg,int recentCount,int best,int last){}
    synchronized Summary summary(){
        int best=NONE,last=NONE;double sum=0;int n=0;
        for(var e:episodes)if(e.score()!=NONE&&(best==NONE||e.score()>best))best=e.score();
        for(int i=episodes.size()-1;i>=0&&i>=episodes.size()-AVG;i--){int s=episodes.get(i).score();if(s!=NONE){sum+=s;n++;}}
        if(!episodes.isEmpty())last=episodes.get(episodes.size()-1).score();
        return new Summary(total(),n==0?Double.NaN:sum/n,n,best,last);
    }
    /** "판 1,234 · 최근100 평균 23.4 · 최고 57 · 직전 12". */
    static String label(Summary s){
        if(s==null||s.rounds()==0)return "판 0 · 기록 없음";
        return String.format(Locale.ROOT,"판 %,d · 최근%d 평균 %s · 최고 %s · 직전 %s",s.rounds(),AVG,
            Double.isNaN(s.recentAvg())?"-":String.format(Locale.ROOT,"%.1f",s.recentAvg()),num(s.best()),num(s.last()));
    }
    static String num(int v){return v==NONE?"없음":Integer.toString(v);}

    /**
     * Trailing moving average of the last {@code window} rounds with a score (rounds without a score are
     * skipped); NaN until the first scored round.
     */
    static double[] movingAverage(int[] scores,int window){
        double[] out=new double[scores.length];
        if(window<=0)window=1;
        double sum=0;int n=0;int[] ring=new int[window];int head=0;
        for(int i=0;i<scores.length;i++){
            if(scores[i]!=NONE){
                if(n==window){sum-=ring[head];}else n++;
                ring[head]=scores[i];sum+=scores[i];head=(head+1)%window;
            }
            out[i]=n==0?Double.NaN:sum/n;
        }
        return out;
    }
    /** Best score so far at each round (NONE until the first scored round). */
    static int[] runningBest(int[] scores){
        int[] out=new int[scores.length];int best=NONE;
        for(int i=0;i<scores.length;i++){if(scores[i]!=NONE&&(best==NONE||scores[i]>best))best=scores[i];out[i]=best;}
        return out;
    }
    /** One graph column: rounds [from,to) (indices into the drawn range), score mean/min/max and the lines. */
    record Bucket(int from,int to,double mean,int min,int max,double avg,int best){}
    /**
     * Shrinks n rounds to at most maxPoints columns (equal index ranges): mean of the scored rounds, their
     * min/max, the moving average and running best at the bucket's last round. Fewer rounds than maxPoints
     * give one bucket per round.
     */
    static List<Bucket> buckets(int[] scores,double[] avg,int[] best,int maxPoints){
        var out=new ArrayList<Bucket>();
        int n=scores.length;
        if(n==0||maxPoints<=0)return out;
        int k=Math.min(n,maxPoints);
        for(int b=0;b<k;b++){
            int from=(int)((long)b*n/k),to=(int)((long)(b+1)*n/k);
            if(to<=from)continue;
            double sum=0;int c=0,min=NONE,max=NONE;
            for(int i=from;i<to;i++){int s=scores[i];if(s==NONE)continue;sum+=s;c++;if(min==NONE||s<min)min=s;if(max==NONE||s>max)max=s;}
            out.add(new Bucket(from,to,c==0?Double.NaN:sum/c,min,max,avg[to-1],best[to-1]));
        }
        return out;
    }
    /** Scores of the last {@code count} rounds (all when count<=0), with the first round's number. */
    record Range(long first,int[] scores,double[] avg,int[] best){}
    synchronized Range range(int count){
        int n=episodes.size();
        int[] all=new int[n];for(int i=0;i<n;i++)all[i]=episodes.get(i).score();
        // Averages and best come from the whole kept history, so a cut range still shows the true lines.
        double[] avg=movingAverage(all,AVG);int[] best=runningBest(all);
        int from=count<=0?0:Math.max(0,n-count);
        return new Range(base+from,java.util.Arrays.copyOfRange(all,from,n),java.util.Arrays.copyOfRange(avg,from,n),java.util.Arrays.copyOfRange(best,from,n));
    }

    // ---- persistence ----
    static byte[] encode(Episode e){
        try{var b=new ByteArrayOutputStream();var o=new DataOutputStream(b);o.writeByte(1);o.writeInt(e.score());o.writeLong(e.wall());o.writeUTF(e.cause());o.flush();return b.toByteArray();}
        catch(IOException x){throw new IllegalStateException(x);}
    }
    static byte[] encode(Mark m){
        try{var b=new ByteArrayOutputStream();var o=new DataOutputStream(b);o.writeByte(2);o.writeLong(m.wall());o.writeLong(m.round());o.writeUTF(m.label());o.flush();return b.toByteArray();}
        catch(IOException x){throw new IllegalStateException(x);}
    }
    /** Whole file content (compaction): base record, rounds, marks. */
    synchronized byte[] encodeAll(){
        try{
            var b=new ByteArrayOutputStream();var o=new DataOutputStream(b);
            o.writeByte(0);o.writeLong(base);o.flush();
            for(var e:episodes)b.write(encode(e));
            for(var m:marks)b.write(encode(m));
            return b.toByteArray();
        }catch(IOException x){throw new IllegalStateException(x);}
    }
    /** Reads a file written by encode/encodeAll; a damaged or truncated tail is ignored. */
    static EpisodeLog read(InputStream in){
        var log=new EpisodeLog();
        if(in==null)return log;
        var d=new DataInputStream(new java.io.BufferedInputStream(in));
        try{
            while(true){
                int type=d.read();
                if(type<0)break;
                if(type==0){long b=d.readLong();if(log.episodes.isEmpty()&&b>=1)log.base=b;else break;}
                else if(type==1){int s=d.readInt();long w=d.readLong();String c=d.readUTF();log.episodes.add(new Episode(log.total()+1,s,w,c));log.fileRounds++;log.trim();}
                else if(type==2){long w=d.readLong();long r=d.readLong();String l=d.readUTF();if(r>=0)log.marks.add(new Mark(r,w,l));}
                else break;
            }
        }catch(EOFException ignored){}
        catch(IOException ignored){}
        log.marks.sort(java.util.Comparator.comparingLong(Mark::round));
        log.marks.removeIf(m->m.round()<log.base-1||m.round()>log.total());
        return log;
    }
    /** True when the append-only file should be rewritten (dropped rounds still in it). */
    static boolean needsCompaction(long fileRounds){return fileRounds>MAX+MAX/10;}
}
