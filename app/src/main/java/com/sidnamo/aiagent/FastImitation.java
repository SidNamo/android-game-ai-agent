package com.sidnamo.aiagent;

import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.HashMap;

/** Visual inverse dynamics. Requires evidence for every legal candidate, including WAIT. */
final class FastImitation {
    private record Example(float[] before,float[] delta,int mask){}
    private final HashMap<Integer,ArrayDeque<Example>> examples=new HashMap<>();
    void clear(){examples.clear();}
    private static float[] pool(FineEncoder.Input s){return VisualEncoder.coarse(s);}
    private static float[] delta(float[] p,float[] q){float[] d=new float[16];for(int i=0;i<16;i++)d[i]=q[i]-p[i];return d;}
    private static double dist(float[] p,float[] q){double d=0;for(int i=0;i<16;i++){double t=p[i]-q[i];d+=t*t;}return Math.sqrt(d/16);}
    void observe(FastCredit.Step s){
        var list=examples.computeIfAbsent(s.action(),a->new ArrayDeque<>());
        if(list.size()>=16)list.removeFirst();
        float[] p=pool(s.state());list.addLast(new Example(p,delta(p,pool(s.next())),s.mask()));
    }
    int infer(FineEncoder.Input before,FineEncoder.Input after,int mask){
        float[] p=pool(before),d=delta(p,pool(after));if(dist(d,new float[16])<.025)return -1;
        int best=-1;double first=Double.POSITIVE_INFINITY,second=Double.POSITIVE_INFINITY;
        for(int a=0;a<NeuralPolicy.ACTIONS;a++)if((mask&(1<<a))!=0){
            var list=examples.get(a);if(list==null)return -1;
            double[] ds=new double[list.size()];int n=0;
            for(var e:list)if(e.mask()==mask&&dist(p,e.before())<=.10)ds[n++]=dist(d,e.delta());
            if(n<3)return -1;Arrays.sort(ds,0,n);double score=(ds[0]+ds[1]+ds[2])/3;
            if(score<first){second=first;first=score;best=a;}else second=Math.min(second,score);
        }
        return best>0&&first<=.055&&second-first>=.025&&first<=second*.65?best:-1;
    }
}