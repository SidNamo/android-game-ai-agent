package com.sidnamo.aiagent;
import java.util.Random;

/** Compare frozen DQN with legal random actions in matched complete rounds. */
final class GameEvaluation {
    enum Arm { WARMUP, RANDOM, TRAINED }
    private final Random rng;
    private boolean ready,running,eligible,firstRandom,hasFirst;
    private Arm arm=Arm.WARMUP;
    private int initial=-1,high,actions,pairs,discarded,randomWins,trainedWins;
    private long firstState;
    private double firstGain,randomSum,trainedSum,deltaSum,deltaSquares;
    private boolean firstWin;
    GameEvaluation(Random rng){this.rng=rng;firstRandom=rng.nextBoolean();}
    Arm arm(){return running?arm:Arm.WARMUP;}
    int pairs(){return pairs;}
    int discarded(){return discarded;}
    int initial(){return initial;}
    double randomMean(){return pairs==0?0:randomSum/pairs;}
    double trainedMean(){return pairs==0?0:trainedSum/pairs;}
    double meanDelta(){return pairs==0?0:deltaSum/pairs;}
    double deltaError95(){
        if(pairs<2)return 0;
        double variance=Math.max(0,(deltaSquares-deltaSum*deltaSum/pairs)/(pairs-1));
        return 1.96*Math.sqrt(variance/pairs);
    }
    int randomWins(){return randomWins;}
    int trainedWins(){return trainedWins;}
    void interrupt(){
        if(running)discarded++;
        if(hasFirst){discarded++;hasFirst=false;}
        running=false;eligible=false;ready=false;actions=0;arm=Arm.WARMUP;
    }
    void human(){
        if(hasFirst){discarded++;hasFirst=false;}
        if(running)eligible=false;else ready=false;
    }
    void action(){if(running)actions++;}
    void frame(RewardModel.Observation obs,boolean automatic,FineEncoder.Input state,int mask){
        if(obs.blocked()){interrupt();return;}
        if(obs.terminal())return;
        if(obs.metric()==null){interrupt();return;}
        if(state==null||mask==0){interrupt();return;}
        int value=obs.metric().value();
        if(!running&&ready&&!automatic){
            ready=false;
            if(hasFirst){discarded++;hasFirst=false;}
            return;
        }
        if(!running&&ready&&automatic){
            ready=false;
            long fingerprint=ExperiencePlanner.key(state,mask);
            if(!hasFirst){
                initial=value;firstState=fingerprint;
                arm=firstRandom?Arm.RANDOM:Arm.TRAINED;
            }else if(value!=initial||fingerprint!=firstState){
                // The old first round no longer has a comparable partner. Use this
                // observed round as the first arm of a new pair at its own start state.
                discarded++;hasFirst=false;initial=value;firstState=fingerprint;
                arm=firstRandom?Arm.RANDOM:Arm.TRAINED;
            }else arm=firstRandom?Arm.TRAINED:Arm.RANDOM;
            running=true;eligible=true;high=value;actions=0;
        }
        if(running){high=Math.max(high,value);eligible&=automatic;}
    }
    boolean terminal(RewardModel.Observation obs,boolean automatic){
        if(!obs.terminal()||obs.blocked())return false;
        boolean completed=false;
        if(running){
            if(eligible&&automatic&&actions>=3){
                if(obs.metric()!=null)high=Math.max(high,obs.metric().value());
                double gain=Math.max(0,high-initial);
                if(!hasFirst){firstGain=gain;firstWin=obs.won();hasFirst=true;}
                else{
                    double randomGain=arm==Arm.RANDOM?gain:firstGain;
                    double trainedGain=arm==Arm.TRAINED?gain:firstGain;
                    randomSum+=randomGain;trainedSum+=trainedGain;
                    double delta=trainedGain-randomGain;deltaSum+=delta;deltaSquares+=delta*delta;
                    boolean randomWon=arm==Arm.RANDOM?obs.won():firstWin;
                    boolean trainedWon=arm==Arm.TRAINED?obs.won():firstWin;
                    if(randomWon)randomWins++;
                    if(trainedWon)trainedWins++;
                    pairs++;hasFirst=false;firstRandom=rng.nextBoolean();completed=true;
                }
            }else discarded++;
        }
        running=false;eligible=false;actions=0;arm=Arm.WARMUP;ready=true;
        return completed;
    }
    int action(FineEncoder.Input state,int legal,ConvPolicy frozen){
        if(arm()!=Arm.RANDOM)return frozen.choose(state,legal,false);
        int n=Integer.bitCount(legal);
        if(n==0)return 0;
        int pick=rng.nextInt(n);
        for(int a=0;a<NeuralPolicy.ACTIONS;a++)if((legal&(1<<a))!=0&&pick--==0)return a;
        return 0;
    }
    String summary(){
        String interval=pairs<20?"표본 부족 (20쌍 권장)":"차이 95% CI ±"+String.format(java.util.Locale.ROOT,"%.2f",deltaError95());
        return String.format(java.util.Locale.ROOT,
            "검증 %s · 시작값 %d · %d쌍 · 제외 %d\n무작위 평균 증가 %.2f / 승리 %d\n학습 평균 증가 %.2f / 승리 %d\n학습-무작위 차이 %+.2f · %s",
            arm(),initial,pairs,discarded,randomMean(),randomWins,trainedMean(),trainedWins,meanDelta(),interval);
    }
}