package com.sidnamo.aiagent;

/** Confirm terminal OCR evidence on successive fresh observations before restarting or crediting a loss. */
final class TerminalConfirmation {
    enum Status { NORMAL, PENDING, CONFIRMED, REJECTED }
    private int previous;
    private long at;
    void clear(){previous=0;at=0;}
    boolean hasCandidate(){return previous!=0;}
    Status observe(RewardModel.Observation obs,long now){
        if(obs==null||obs.blocked()){clear();return Status.NORMAL;}
        int kind=obs.lost()?1:obs.won()?2:0;
        if(kind==0){
            boolean rejected=previous!=0;clear();
            return rejected?Status.REJECTED:Status.NORMAL;
        }
        boolean matches=previous==kind&&now>=at&&now-at<=6500;
        previous=kind;at=now;
        return matches?Status.CONFIRMED:Status.PENDING;
    }
}