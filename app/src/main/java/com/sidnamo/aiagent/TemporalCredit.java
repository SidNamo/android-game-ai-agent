package com.sidnamo.aiagent;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/** Bounded multi-step credit. Never spans interruption or a goal change. */
final class TemporalCredit {
    static final float GAMMA=.95f;
    record Step(FineEncoder.Input state,int action,double reward,FineEncoder.Input next,boolean terminal,int mask){}
    record Return(FineEncoder.Input state,int action,double reward,FineEncoder.Input next,boolean terminal,int mask,float discount){}
    private final ArrayDeque<Step> queue=new ArrayDeque<>();
    void clear(){queue.clear();}
    static int horizon(SceneHints.Genre genre){
        return switch(genre){case RACING -> 2;case IDLE,SURVIVAL -> 4;default -> 3;};
    }
    List<Return> add(Step step,int horizon){
        if(horizon<2||horizon>4)throw new IllegalArgumentException("horizon");
        // Same exact observed state reference must join successive transitions.
        if(!queue.isEmpty()&&queue.peekLast().next()!=step.state())clear();
        queue.add(step);
        List<Return> out=new ArrayList<>();
        if(queue.size()>=horizon||step.terminal()){
            while(queue.size()>=2&&(step.terminal()||queue.size()>=horizon)){
                Step first=queue.peekFirst(),last=first;
                double value=0;float discount=1;int i=0;
                for(Step s:queue){value+=discount*s.reward();discount*=GAMMA;last=s;if(++i>=horizon||s.terminal())break;}
                out.add(new Return(first.state(),first.action(),value,last.next(),last.terminal(),last.mask(),discount));
                queue.removeFirst();
            }
        }
        if(step.terminal())clear();
        return out;
    }
}