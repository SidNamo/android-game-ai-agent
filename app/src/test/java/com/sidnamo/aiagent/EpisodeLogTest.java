package com.sidnamo.aiagent;

import static org.junit.Assert.*;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import org.junit.Test;

/** 1.0.22 round history: one record per round, moving average, shrinking for the graph, file round trip. */
public class EpisodeLogTest {
    private static final int N=EpisodeLog.NONE;
    private static final long T=1_700_000_000_000L;

    @Test public void movingAverageSkipsRoundsWithoutScore(){
        double[] a=EpisodeLog.movingAverage(new int[]{N,10,20,N,30,40},2);
        assertTrue(Double.isNaN(a[0]));
        assertEquals(10,a[1],1e-9);assertEquals(15,a[2],1e-9);assertEquals(15,a[3],1e-9);
        assertEquals(25,a[4],1e-9);assertEquals(35,a[5],1e-9);
        int[] s=new int[250];for(int i=0;i<s.length;i++)s[i]=i;
        double[] m=EpisodeLog.movingAverage(s,100);
        assertEquals(49.5,m[99],1e-9);assertEquals(199.5,m[249],1e-9);
        assertArrayEquals(new int[]{N,5,5,9},EpisodeLog.runningBest(new int[]{N,5,3,9}));
    }
    @Test public void bucketsShrinkToAtMostMaxPoints(){
        int[] s=new int[1000];for(int i=0;i<s.length;i++)s[i]=i%10==0?N:i;
        var avg=EpisodeLog.movingAverage(s,100);var best=EpisodeLog.runningBest(s);
        var b=EpisodeLog.buckets(s,avg,best,100);
        assertEquals(100,b.size());
        assertEquals(0,b.get(0).from());assertEquals(10,b.get(0).to());
        assertEquals(1,b.get(0).min());assertEquals(9,b.get(0).max());assertEquals(5.0,b.get(0).mean(),1e-9);
        assertEquals(999,b.get(99).best());assertEquals(avg[999],b.get(99).avg(),1e-9);
        int covered=0;for(var x:b)covered+=x.to()-x.from();
        assertEquals(1000,covered);
        // Fewer rounds than points: one bucket per round; empty input: nothing.
        assertEquals(3,EpisodeLog.buckets(new int[]{1,2,3},new double[3],new int[3],100).size());
        assertTrue(EpisodeLog.buckets(new int[0],new double[0],new int[0],100).isEmpty());
        assertTrue(Double.isNaN(EpisodeLog.buckets(new int[]{N},new double[]{Double.NaN},new int[]{N},5).get(0).mean()));
    }
    @Test public void oneRecordPerRoundEvenWithRepeatedLossSignals(){
        var log=new EpisodeLog();
        log.score(0,T);log.score(12,T+1000);log.score(7,T+1500); // round best 12
        assertNotNull(log.end(T+2000,"죽음 영역",7));
        assertNull(log.end(T+2100,"결과 화면 글자",7));          // same death, second detector
        assertNull(log.end(T+5000,"점수 사라짐",7));
        log.score(7,T+6000);                                      // stale score on the death screen: ignored
        assertNull(log.end(T+6500,"죽음 영역",7));
        log.score(0,T+8000);log.score(3,T+9000);                  // next round visibly started
        var e=log.end(T+9500,"죽음 영역",3);
        assertNotNull(e);assertEquals(2,e.number());assertEquals(3,e.score());
        assertEquals(12,log.episodes().get(0).score());assertEquals(2,log.size());
        // Games without a score arm again after REARM_MS of no readings.
        log.tick(T+9500+EpisodeLog.REARM_MS-1);assertFalse(log.armed());
        log.tick(T+9500+EpisodeLog.REARM_MS);assertTrue(log.armed());
        var none=log.end(T+30_000,"결과 화면 글자",null);
        assertEquals(N,none.score());
        var s=log.summary();
        assertEquals(3,s.rounds());assertEquals(7.5,s.recentAvg(),1e-9);assertEquals(2,s.recentCount());assertEquals(12,s.best());assertEquals(N,s.last());
        assertEquals("판 3 · 최근100 평균 7.5 · 최고 12 · 직전 없음",EpisodeLog.label(s));
        assertEquals("판 0 · 기록 없음",EpisodeLog.label(new EpisodeLog().summary()));
    }
    @Test public void staleScoreArmsAfterTimeoutForGamesThatRestartAtTheSameValue(){
        var log=new EpisodeLog();
        log.score(0,T);
        assertNotNull(log.end(T+100,"점수 0 리셋",0));
        log.score(0,T+1000);assertFalse(log.armed());
        log.score(0,T+100+EpisodeLog.REARM_MS);assertTrue(log.armed());
        assertEquals(0,log.end(T+20_000,"점수 0 리셋",0).score());
    }
    @Test public void saveAndLoadKeepRoundsMarksAndSurviveATruncatedTail()throws Exception{
        var log=new EpisodeLog();var file=new ByteArrayOutputStream();
        for(int i=0;i<5;i++){
            log.score(i*10,T+i*20_000);
            file.write(EpisodeLog.encode(log.end(T+i*20_000+1,"죽음 "+i,null)));
            if(i==2)file.write(EpisodeLog.encode(log.mark(T+i*20_000+2,"보상")));
            log.tick(T+i*20_000+1+EpisodeLog.REARM_MS);
        }
        byte[] bytes=file.toByteArray();
        var back=EpisodeLog.read(new ByteArrayInputStream(bytes));
        assertEquals(5,back.size());assertEquals(5,back.fileRounds());
        assertEquals(40,back.episodes().get(4).score());assertEquals("죽음 3",back.episodes().get(3).cause());
        assertEquals(1,back.marks().size());assertEquals(3,back.marks().get(0).round());assertEquals("보상",back.marks().get(0).label());
        var cut=EpisodeLog.read(new ByteArrayInputStream(java.util.Arrays.copyOf(bytes,bytes.length-3)));
        assertEquals(4,cut.size());                                // half-written last round dropped
        assertEquals(0,EpisodeLog.read(null).size());
        // Compacted file keeps the round numbers.
        var whole=EpisodeLog.read(new ByteArrayInputStream(back.encodeAll()));
        assertEquals(5,whole.total());assertEquals(1,whole.marks().size());
        var r=whole.range(2);
        assertEquals(4,r.first());assertArrayEquals(new int[]{30,40},r.scores());
        assertEquals(20.0,r.avg()[1],1e-9);                         // average over the whole history
        assertEquals(EpisodeLog.CAUSE_MAX,EpisodeLog.cause("x".repeat(100)).length());
    }
    @Test public void oldestRoundsAreDroppedBeyondTheLimit(){
        var log=new EpisodeLog();
        var file=new ByteArrayOutputStream();
        for(int i=0;i<EpisodeLog.MAX+5;i++){
            log.score(i,T+i*20_000L);
            var e=log.end(T+i*20_000L+1,"",null);
            file.writeBytes(EpisodeLog.encode(e));
            log.tick(T+i*20_000L+1+EpisodeLog.REARM_MS);
        }
        assertEquals(EpisodeLog.MAX,log.size());assertEquals(EpisodeLog.MAX+5,log.total());
        assertEquals(6,log.episodes().get(0).number());
        var back=EpisodeLog.read(new ByteArrayInputStream(file.toByteArray()));
        assertEquals(EpisodeLog.MAX,back.size());assertEquals(EpisodeLog.MAX+5,back.total());
        assertFalse(EpisodeLog.needsCompaction(back.fileRounds()));
        assertTrue(EpisodeLog.needsCompaction(EpisodeLog.MAX+EpisodeLog.MAX/10+1));
        log.clear();assertEquals(0,log.total());assertTrue(log.marks().isEmpty());
    }
}
