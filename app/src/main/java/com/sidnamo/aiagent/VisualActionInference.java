package com.sidnamo.aiagent;

import java.util.ArrayDeque;
import java.util.Arrays;

/** Bounded inverse-dynamics examples learned from observed autonomous actions, not raw touch data. */
final class VisualActionInference {
    private static final int CELLS=16, PER_ACTION=12, MIN_EXAMPLES=3;
    private record Example(int mask,float[] before,float[] change){}
    private final java.util.Map<Integer,ArrayDeque<Example>> examples=new java.util.HashMap<>();
    void clear(){examples.clear();}
    static boolean eligibleMask(int mask){
        if((mask&1)==0||Integer.bitCount(mask)<3)return false;
        for(int a=1;a<NeuralPolicy.ACTIONS;a++)if((mask&(1<<a))!=0&&CompoundAction.joystickDirection(a)==null)return false;
        return (mask>>>NeuralPolicy.ACTIONS)==0;
    }
    /** 4x4 mean luminance of the 64x64 input (an inverse model needs coarse change, not detail). */
    private static float[] pool(FineEncoder.Input state){
        return state==null?null:VisualEncoder.coarse(state);
    }
    private static float[] delta(float[] before,float[] after){
        float[] d=new float[CELLS];for(int i=0;i<CELLS;i++)d[i]=after[i]-before[i];return d;
    }
    private static double distance(float[] a,float[] b){
        double sum=0;for(int i=0;i<CELLS;i++){double diff=a[i]-b[i];sum+=diff*diff;}
        return Math.sqrt(sum/CELLS);
    }
    void observe(FineEncoder.Input before,int action,FineEncoder.Input after,int mask){
        if(!eligibleMask(mask)||action<0||action>=NeuralPolicy.ACTIONS||(mask&(1<<action))==0)return;
        float[] p=pool(before),q=pool(after);if(p==null||q==null)return;
        float[] change=delta(p,q);
        var list=examples.computeIfAbsent(action,a->new ArrayDeque<>());
        if(list.size()>=PER_ACTION)list.removeFirst();
        list.addLast(new Example(mask,p,change));
    }
    int infer(FineEncoder.Input before,FineEncoder.Input after,int mask){
        if(!eligibleMask(mask))return -1;
        float[] p=pool(before),q=pool(after);if(p==null||q==null)return -1;
        float[] change=delta(p,q);
        if(distance(change,new float[CELLS])<.025)return -1;
        int best=-1;double first=Double.POSITIVE_INFINITY,second=Double.POSITIVE_INFINITY;
        for(int action=0;action<NeuralPolicy.ACTIONS;action++)if((mask&(1<<action))!=0){
            var list=examples.get(action);
            if(list==null)return -1;
            double[] distances=new double[list.size()];int n=0;
            for(Example e:list)if(e.mask()==mask&&distance(p,e.before())<=.10)
                distances[n++]=distance(change,e.change());
            if(n<MIN_EXAMPLES)return -1;
            Arrays.sort(distances,0,n);
            double score=(distances[0]+distances[1]+distances[2])/3;
            if(score<first){second=first;first=score;best=action;}
            else second=Math.min(second,score);
        }
        // WAIT is a competing explanation. No synthetic action/reward on ambiguity.
        return best>0&&first<=.055&&second-first>=.025&&first<=second*.65?best:-1;
    }
}