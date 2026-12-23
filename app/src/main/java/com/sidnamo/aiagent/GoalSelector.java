package com.sidnamo.aiagent;

import java.util.HashMap;
import java.util.Map;

/** Per-layout objective selection using only explicit, non-currency metrics. */
final class GoalSelector {
    private static final int STABLE=3, MISSING=4, STALLED=40;
    private static final class Evidence {
        int streak, increases, high, stagnant;
        boolean seen;
        void update(int n){
            if(!seen){seen=true;high=n;streak=1;stagnant=0;increases=0;return;}
            streak++;
            if(n>high){high=n;increases++;stagnant=0;}else stagnant++;
        }
        void missing(){seen=false;streak=0;increases=0;stagnant=0;}
    }
    private final Map<String,Evidence> evidence=new HashMap<>();
    private String selected="";
    private String instruction="", candidateInstruction="";
    private int instructionStreak, instructionAge;
    private int absent;
    private boolean terminal;
    String selected(){return selected;}
    RewardModel.Observation observe(String text){return observe(text,"");}
    RewardModel.Observation observe(String text,String semanticGoal){
        RewardModel.Observation flags=RewardModel.read(text);
        if(flags.blocked())return new RewardModel.Observation(null,flags.lost(),flags.won(),true);
        String explicit=GoalInstruction.read(text);
        if(!explicit.isEmpty()){
            instructionStreak=explicit.equals(candidateInstruction)?instructionStreak+1:1;
            candidateInstruction=explicit;
            if(!instruction.isEmpty()&&!instruction.equals(explicit))instruction="";
            if(instructionStreak>=2){instruction=explicit;instructionAge=0;}
        }else{candidateInstruction="";instructionStreak=0;if(++instructionAge>=120)instruction="";}
        Map<String,RewardModel.Metric> metrics=RewardModel.metrics(text);
        if(flags.terminal()){
            terminal=true;
            return new RewardModel.Observation(metrics.get(selected),flags.lost(),flags.won(),false);
        }
        if(terminal){evidence.clear();absent=0;terminal=false;}
        for(var e:evidence.entrySet())if(!metrics.containsKey(e.getKey()))e.getValue().missing();
        for(var e:metrics.entrySet())evidence.computeIfAbsent(e.getKey(),k->new Evidence()).update(e.getValue().value());
        Evidence active=evidence.get(selected);
        if(!selected.isEmpty()){
            absent=metrics.containsKey(selected)?0:absent+1;
            if(absent>=MISSING){selected="";absent=0;}
            else if(!selected.equals(instruction)&&active!=null&&active.seen&&active.stagnant>=STALLED){
                String alternate=best(true,selected);
                if(!alternate.isEmpty()){selected=alternate;absent=0;}
            }
        }
        Evidence guided=evidence.get(instruction);
        if(guided!=null&&guided.streak>=STABLE&&!selected.equals(instruction)){selected=instruction;absent=0;}
        Evidence semantic=evidence.get(semanticGoal);
        if(instruction.isEmpty()&&semantic!=null&&semantic.streak>=STABLE&&metrics.containsKey(semanticGoal)
            &&(selected.isEmpty()||(active!=null&&active.stagnant>=STALLED&&semantic.increases>=3))){
            selected=semanticGoal;absent=0;
        }
        if(selected.isEmpty())selected=best(false,"");
        RewardModel.Metric metric=metrics.get(selected);
        Evidence current=evidence.get(selected);
        if(current==null||current.streak<STABLE)metric=null;
        return new RewardModel.Observation(metric,false,false,false);
    }
    private String best(boolean movingOnly,String excluded){
        String best="";
        for(var e:evidence.entrySet()){
            String name=e.getKey();Evidence v=e.getValue();
            if(name.equals(excluded)||v.streak<STABLE||(movingOnly&&v.increases<3))continue;
            if(best.isEmpty()){best=name;continue;}
            Evidence old=evidence.get(best);
            boolean moving=v.increases>0,oldMoving=old.increases>0;
            if(moving!=oldMoving){if(moving)best=name;continue;}
            int p=RewardModel.priority(name),q=RewardModel.priority(best);
            if(p<q||(p==q&&name.compareTo(best)<0))best=name;
        }
        return best;
    }
}