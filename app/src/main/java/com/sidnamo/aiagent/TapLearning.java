package com.sidnamo.aiagent;

/** Explicit, session-local tap location and bounded exploration without invented reward. */
final class TapLearning {
    static final int MASK=(1<<QTable.WAIT)|(1<<QTable.FORWARD);
    static final int MAX_UNSCORED=12;
    record Scope(String pkg,int window,int left,int top,int right,int bottom){}
    record Point(float x,float y){}
    record Decision(FineEncoder.Input before,int action,FineEncoder.Input after,long at){}
    private Scope scope;
    private Point point;
    private int unscored;
    private boolean firstProbe;
    private Decision completed;
    boolean enabled(){return point!=null;}
    boolean matches(Scope s){return enabled()&&scope.equals(s);}
    Point point(){return point;}
    void clear(){scope=null;point=null;firstProbe=false;resetCredit();}
    boolean firstProbe(){return enabled()&&firstProbe;}
    void started(){firstProbe=false;}
    void resetCredit(){completed=null;unscored=0;}
    void interrupt(){completed=null;}
    boolean approve(Scope s,float x,float y){return approve(s,x,y,null);}
    /** 1.0.20: same touch rule as markers (system gesture areas / status bar; fallback margins if unknown). */
    boolean approve(Scope s,float x,float y,TouchZone.Insets insets){
        if(s==null||s.pkg()==null||s.pkg().isEmpty()||s.right()<=s.left()||s.bottom()<=s.top()||
            !TouchZone.range(s.left(),s.top(),s.right(),s.bottom(),insets).contains(x,y))return false;
        scope=s;point=new Point(x,y);firstProbe=true;resetCredit();return true;
    }
    boolean mayExplore(){return enabled()&&unscored<MAX_UNSCORED;}
    int unscored(){return unscored;}
    void record(FineEncoder.Input before,int action,FineEncoder.Input after,long now,Double reward){
        completed=null;
        if(!enabled()||(action!=QTable.WAIT&&action!=QTable.FORWARD)||before==null||after==null)return;
        if(reward!=null&&Double.isFinite(reward)){unscored=0;return;}
        unscored=Math.min(MAX_UNSCORED,unscored+1);
        completed=new Decision(before,action,after,now);
    }
    Decision feedback(long now){
        Decision d=completed;completed=null;
        if(d==null||now<d.at()||now-d.at()>10_000)return null;
        unscored=0;return d;
    }
    static Double terminalReward(RewardModel.Observation flags){
        if(flags==null||flags.blocked())return null;
        if(flags.lost())return -2.0;
        if(flags.won())return 5.0;
        return null;
    }
}