package com.sidnamo.aiagent;

final class DemoGame {
    static final int COLS=5, GOAL=5;
    int x=2, y=0, tick=0, score=0;
    boolean lost, won;

    void reset() { x=2; y=0; tick=0; score=0; lost=false; won=false; }
    int hazard(int row) {
        return Math.floorMod(row*2 + tick*(row%2==0?1:-1), COLS);
    }
    String state() { return x+":"+y+":"+Math.floorMod(tick,COLS)+":"+score; }
    RewardModel.Observation observation() {
        return RewardModel.read("Score: "+score+(lost?"\nGame Over":won?"\nVictory":""));
    }
    boolean[] allowed() {
        return new boolean[]{true,y<GOAL,x>0,x<COLS-1,y>0};
    }
    void step(int action) {
        if (lost || won) return;
        switch (action) {
            case QTable.FORWARD -> y=Math.min(GOAL,y+1);
            case QTable.BACK -> y=Math.max(0,y-1);
            case QTable.LEFT -> x=Math.max(0,x-1);
            case QTable.RIGHT -> x=Math.min(COLS-1,x+1);
        }
        tick++;
        lost=y>0 && y<GOAL && x==hazard(y);
        if (!lost) score=Math.max(score,y);
        won=y==GOAL;
        if (tick>=80 && !won) lost=true;
    }
}
