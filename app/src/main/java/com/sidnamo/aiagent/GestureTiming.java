package com.sidnamo.aiagent;

import java.util.Random;

/** Learns bounded swipe lengths and radii from real next-frame rewards. Never extends a live touch. */
final class GestureTiming {
    static final int[] LENGTHS={160,240,400,240,400};
    static final float[] RADII={.32f,.32f,.32f,.20f,.40f};
    static String key(int direction,int choice){return "hold:"+direction+":"+choice;}
    static int choose(int direction,StrategyMemory memory,Random rng){
        if(CompoundAction.joystickDirection(direction)==null)return 1;
        if(rng.nextDouble()<.25)return rng.nextInt(LENGTHS.length);
        int best=1;double value=Double.NEGATIVE_INFINITY;
        for(int i=0;i<LENGTHS.length;i++){
            double mean=memory.mean(key(direction,i),3);
            if(Double.isFinite(mean)&&mean>value){value=mean;best=i;}
        }
        return best;
    }
    private GestureTiming(){}
}