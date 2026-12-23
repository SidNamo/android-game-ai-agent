package com.sidnamo.aiagent;

/**
 * 1.0.21 per-game reward settings (same unit as the marker/score profile: package + window size).
 * Values are tenths. Defaults reproduce the earlier rewards exactly: score +1.0 per point (the
 * RewardModel delta, its cap of 5 and the jump checks are unchanged, only multiplied), death -2.0 on
 * every death path, wait 0. A win stays +5. Per-direction button rewards live in {@link MarkerLayout}.
 * None of these is part of a model key, so changing them keeps learning the same model.
 */
record RewardSettings(int score,int death,int waiting) {
    static final int SCORE_MIN=0, SCORE_MAX=30, DEATH_MIN=-50, DEATH_MAX=0, WAIT_MIN=-10, WAIT_MAX=10;
    static final RewardSettings DEFAULT=new RewardSettings(10,-20,0);
    RewardSettings{
        score=Math.max(SCORE_MIN,Math.min(SCORE_MAX,score));
        death=Math.max(DEATH_MIN,Math.min(DEATH_MAX,death));
        waiting=Math.max(WAIT_MIN,Math.min(WAIT_MAX,waiting));
    }
    double scorePerPoint(){return score/10.0;}
    /** The death penalty used by every death path (death region, score reset, result text). */
    double deathPenalty(){return death/10.0;}
    double waitReward(){return waiting/10.0;}
    boolean defaults(){return equals(DEFAULT);}

    /**
     * Observed reward (RewardModel / ProgressTracker / TapLearning.terminalReward) for the observation
     * it came from: a loss becomes the death penalty, a win stays, a score gain is multiplied.
     */
    Double observed(Double reward,RewardModel.Observation after){
        if(reward==null||!Double.isFinite(reward))return reward;
        if(after!=null&&after.lost())return deathPenalty();
        if(after!=null&&after.won())return reward;
        return score==10?reward:reward*scorePerPoint();
    }
    /**
     * Reward of one AI step: the observed reward plus the wait reward (action 0) or the button's
     * per-direction reward (markers, may be null). Human demonstrations/imitation get nothing added.
     */
    double step(double observed,int action,boolean human,MarkerLayout markers){
        if(human)return observed;
        if(action==0)return observed+waitReward();
        return MarkerLayout.stepReward(observed,markers,action,false);
    }

    String encode(){return score+","+death+","+waiting;}
    /** Saved text, or the defaults when missing/unreadable. */
    static RewardSettings decode(String text){
        if(text==null)return DEFAULT;
        String[] p=text.split(",");
        if(p.length!=3)return DEFAULT;
        try{return new RewardSettings(Integer.parseInt(p[0].trim()),Integer.parseInt(p[1].trim()),Integer.parseInt(p[2].trim()));}
        catch(NumberFormatException e){return DEFAULT;}
    }
    /** Tenths with one decimal and a sign: 10 → "+1.0", -20 → "-2.0", 0 → "0.0". */
    static String tenths(int v){
        String s=Math.abs(v)/10+"."+Math.abs(v)%10;
        return v>0?"+"+s:v<0?"-"+s:s;
    }
    /** Board row value: "점수 +1.0/점 · 죽음 -2.0 · 대기 0.0 · 버튼 1↓ -0.3". */
    String label(MarkerLayout markers){
        String buttons=markers==null||markers.count()==0?"없음":markers.rewardLabel();
        return "점수 "+tenths(score)+"/점 · 죽음 "+tenths(death)+" · 대기 "+tenths(waiting)+" · 버튼 "+buttons;
    }
}
