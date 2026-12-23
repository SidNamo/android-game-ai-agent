package com.sidnamo.aiagent;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Attribute a slower reward observation only to actions that ended before that observation.
 *
 * <p>1.0.14: settled steps are held for {@link #HOLD} ms before they are released for training, so a
 * death screen that appears later (after the death animation) can still put the loss penalty on the
 * actions just before the estimated death moment ({@link #death}). Actions after that moment stay
 * ordinary samples with their own reward; only where the penalty goes changed.
 */
final class FastCredit {
    /** state/next: 64x64 policy input before and after the action (1.0.13: no separate 16x16 features). */
    record Step(FineEncoder.Input state,int action,int mask,FineEncoder.Input next,int nextMask,long endedAt){}
    record Sample(Step step,double reward,boolean terminal,float discount){}
    static final long WINDOW=3500, HOLD=2000, PRE=1500, TOLERANCE=60;
    static final double DECAY=.6;
    private record Held(Step step,double reward){}
    private final ArrayDeque<Step> steps=new ArrayDeque<>();
    private final ArrayDeque<Held> held=new ArrayDeque<>();
    private final CanvasPolicy curiosity=new CanvasPolicy();
    /** 1.0.18: running mean of the screen change after WAIT steps (scene moving by itself). */
    private double background;
    double background(){return background;}
    int size(){return steps.size()+held.size();}
    /** Drops unsettled steps and held (settled) samples; call {@link #drain} first to keep the latter. */
    void clear(){steps.clear();held.clear();curiosity.clear();background=0;}
    /** Settled samples waiting in the hold, released now (oldest first). */
    List<Sample> drain(){
        var out=new ArrayList<Sample>();
        while(!held.isEmpty()){var h=held.removeFirst();out.add(new Sample(h.step(),h.reward(),false,.98f));}
        return out;
    }
    void add(Step s){
        if(s==null||s.state()==null||s.next()==null||s.action()<0||s.action()>=NeuralPolicy.ACTIONS||(s.mask()&(1<<s.action()))==0)return;
        if(steps.size()>=32)steps.removeFirst();
        steps.addLast(s);
    }
    /** Held samples whose action ended at least HOLD ms before now. */
    List<Sample> release(long now){
        var out=new ArrayList<Sample>();
        while(!held.isEmpty()&&now-held.peekFirst().step().endedAt()>=HOLD){var h=held.removeFirst();out.add(new Sample(h.step(),h.reward(),false,.98f));}
        return out;
    }
    /**
     * Non-terminal observation: steps that ended before capturedAt get their reward (geometric shares
     * of a measured reward, or curiosity when nothing is known) and wait in the hold. A score that was
     * read and did not change is passed as reward 0 (1.0.18): those steps are kept as 0-reward samples.
     * reward==null with known==true (score present but unreadable/ambiguous) still drops them. Terminal: the
     * reward goes to the last steps before capturedAt (see {@link #death} with death == capturedAt).
     * Returns the samples ready for training.
     */
    List<Sample> settle(long capturedAt,Double reward,boolean known,boolean terminal){
        if(terminal){
            if(reward==null||!Double.isFinite(reward)){var out=drain();clear();return out;}
            return death(capturedAt,capturedAt,reward);
        }
        List<Step> eligible=new ArrayList<>();
        while(!steps.isEmpty()&&steps.peekFirst().endedAt()<=capturedAt){
            Step s=steps.removeFirst();if(capturedAt-s.endedAt()<=WINDOW)eligible.add(s);
        }
        if(!eligible.isEmpty()&&!(reward==null&&known)&&!(reward!=null&&!Double.isFinite(reward))){
            double total=0;
            for(int i=0;i<eligible.size();i++)total+=Math.pow(.85,eligible.size()-1-i);
            for(int i=0;i<eligible.size();i++){
                Step s=eligible.get(i);
                double r;
                if(reward!=null)r=reward*Math.pow(.85,eligible.size()-1-i)/total;
                else{
                    r=curiosity.curiosity(s.state(),s.next(),s.action(),background);
                    if(s.action()==CanvasPolicy.WAIT)background=.8*background+.2*CanvasPolicy.change(s.state(),s.next());
                }
                held.addLast(new Held(s,r));
            }
        }
        return release(capturedAt);
    }
    /**
     * Loss penalty for a death estimated at deathAt whose death screen was first seen at seenAt.
     * Penalty steps: actions that ended in [deathAt-PRE, deathAt+TOLERANCE]; if none, the last action
     * before deathAt, else the first one after it. Shares decay by {@link #DECAY} going back from the
     * last penalty step, which is the terminal sample. Other recent steps (older ones and those during
     * the death animation) are released as ordinary samples with their own reward (0 if unsettled).
     * Everything older than deathAt-WINDOW is released unchanged (held) or dropped (unsettled).
     */
    List<Sample> death(long deathAt,long seenAt,double penalty){
        record Candidate(Step step,double base){}
        var out=new ArrayList<Sample>();
        var candidates=new ArrayList<Candidate>();
        for(var h:held){
            if(h.step().endedAt()<deathAt-WINDOW)out.add(new Sample(h.step(),h.reward(),false,.98f));
            else candidates.add(new Candidate(h.step(),h.reward()));
        }
        for(var s:steps)if(s.endedAt()>=deathAt-WINDOW)candidates.add(new Candidate(s,0));
        held.clear();steps.clear();
        candidates.sort(Comparator.comparingLong(c->c.step().endedAt()));
        if(candidates.isEmpty()||!Double.isFinite(penalty))return out;
        int lastPenalty=-1,firstPenalty=-1;
        for(int i=0;i<candidates.size();i++){
            long t=candidates.get(i).step().endedAt();
            if(t>=deathAt-PRE&&t<=deathAt+TOLERANCE){if(firstPenalty<0)firstPenalty=i;lastPenalty=i;}
        }
        if(lastPenalty<0){
            for(int i=0;i<candidates.size();i++)if(candidates.get(i).step().endedAt()<=deathAt+TOLERANCE)lastPenalty=i;
            if(lastPenalty<0)lastPenalty=0;
            firstPenalty=lastPenalty;
        }
        double total=0;
        for(int i=firstPenalty;i<=lastPenalty;i++)total+=Math.pow(DECAY,lastPenalty-i);
        for(int i=0;i<candidates.size();i++){
            var c=candidates.get(i);
            boolean penalized=i>=firstPenalty&&i<=lastPenalty;
            double r=c.base()+(penalized?penalty*Math.pow(DECAY,lastPenalty-i)/total:0);
            out.add(new Sample(c.step(),r,i==lastPenalty,.98f));
        }
        return out;
    }
}
