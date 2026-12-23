package com.sidnamo.aiagent;

import java.util.Random;

/** Three-transition options selected above the existing legal-action DQN/planner. */
final class StrategyController {
    static final int MOVE=0,COMBAT=1,WAIT=2,ALL=3;
    private int active=-1,steps,mask;
    private double total;
    private String context="";
    private boolean activeTransfer;
    private final Random random;
    record Completed(String context,int option,double reward){}
    StrategyController(Random random){this.random=random;}
    void clear(){active=-1;steps=0;total=0;mask=0;context="";activeTransfer=false;}
    static int group(int a){
        if(a==QTable.WAIT)return WAIT;
        if(a==NeuralPolicy.ATTACK||a==NeuralPolicy.SKILL||(a>=CompoundAction.LEFT_ATTACK&&a<=CompoundAction.BACK_ATTACK))return COMBAT;
        return MOVE;
    }
    static int maskFor(int legal,int option){
        if(option==ALL)return legal;
        int out=0;for(int a=0;a<NeuralPolicy.ACTIONS;a++)if((legal&(1<<a))!=0&&group(a)==option)out|=1<<a;
        return out;
    }
    static String context(SceneHints.Genre genre,String goal,int legal){
        return genre.name()+":"+goal+":"+Integer.toHexString(legal);
    }
    int select(String key,String pkg,int legal,StrategyMemory local,StrategyMemory shared,boolean transfer){
        if(active>=0&&context.equals(key)&&mask==legal&&maskFor(legal,active)!=0)return maskFor(legal,active);
        clear();context=key;mask=legal;
        int best=-1,known=0;double highest=Double.NEGATIVE_INFINITY;
        for(int o=0;o<ALL;o++)if(maskFor(legal,o)!=0){
            double v=local.mean(key+":"+o,3);
            if(Double.isFinite(v)){known++;if(v>highest){highest=v;best=o;}}
        }
        // Prefer local experience. Shared returns only guide occasional exploration.
        double chance=random.nextDouble();
        if(known>=2&&highest>0&&chance<.65)active=best;
        else if(transfer&&chance<.20){
            highest=0;
            for(int o=0;o<ALL;o++)if(maskFor(legal,o)!=0){
                double v=shared.transferred(key,pkg,o);
                if(Double.isFinite(v)&&v>highest){highest=v;active=o;}
            }
            activeTransfer=active>=0;
        }
        if(active<0){
            int choices=1;for(int o=0;o<ALL;o++)if(maskFor(legal,o)!=0)choices++;
            int pick=random.nextInt(choices);active=ALL;
            for(int o=0;o<ALL;o++)if(maskFor(legal,o)!=0&&pick--==0){active=o;break;}
        }
        return maskFor(legal,active);
    }
    boolean matches(String key,int legal){return active>=0&&context.equals(key)&&mask==legal;}
    Completed observe(int action,Double reward,boolean terminal){
        if(active<0||reward==null||!Double.isFinite(reward)||(maskFor(mask,active)&(1<<action))==0){clear();return null;}
        total+=Math.pow(.95,steps)*reward;steps++;
        if(steps<3&&!terminal)return null;
        Completed c=new Completed(context,active,total);clear();return c;
    }
    String label(){return active<0?"기본":(activeTransfer?"전이/":"")+(switch(active){case MOVE->"이동";case COMBAT->"전투";case WAIT->"대기";default->"전체";});}
}