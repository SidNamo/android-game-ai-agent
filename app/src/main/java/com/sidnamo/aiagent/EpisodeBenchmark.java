package com.sidnamo.aiagent;

import java.util.Arrays;
import java.util.Map;
import java.util.Random;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/** Small sequential environments, not copies of commercial games. */
final class EpisodeBenchmark {
    static final int TRAIN_ROUNDS=160, TEST_ROUNDS=40;
    record Result(AgentBenchmark.Task task,double randomProgress,double learnedProgress,int randomWins,int learnedWins,long updates,long elapsedMs){}
    static final class Env {
        final AgentBenchmark.Task task;
        final Random random;
        int progress,steps,energy,health=3,cue;
        boolean terminal,won;
        Env(AgentBenchmark.Task task,long seed){this.task=task;random=new Random(seed);cue=random.nextInt(2);}
        int mask(){return AgentBenchmark.mask(task);}
        int goal(){return switch(task){case CROSSING -> 6;case IDLE -> 3;case SURVIVAL,RACING -> 8;};}
        double step(int action){
            if(terminal||action<0||action>=NeuralPolicy.ACTIONS||(mask()&(1<<action))==0)
                throw new IllegalArgumentException("Invalid action");
            steps++;int before=progress;
            switch(task){
                case CROSSING -> {
                    if(action!=task.actions[cue])terminal=true;else progress++;
                }
                case IDLE -> {
                    if(action==QTable.WAIT)energy=Math.min(3,energy+1);
                    else if(energy>=2){energy-=2;progress++;}
                }
                case SURVIVAL -> {
                    progress++;if(action!=task.actions[cue])health--;
                    if(health<=0)terminal=true;
                }
                case RACING -> {
                    if(action==task.actions[cue])progress++;
                }
            }
            int limit=switch(task){case CROSSING -> 6;case IDLE -> 12;case SURVIVAL -> 8;case RACING -> 14;};
            if(progress>=goal()&&!terminal){terminal=true;won=true;}
            if(steps>=limit)terminal=true;
            cue=random.nextInt(2);
            if(terminal)return won?4:-2;
            return task==AgentBenchmark.Task.SURVIVAL?.1:progress-before;
        }
        FineEncoder.Input state(){
            int[] p=new int[VisualEncoder.PIXELS];Arrays.fill(p,0xff202020);
            int color=switch(task){case CROSSING -> 0xffe07020;case IDLE -> 0xff20b080;case SURVIVAL -> 0xffe03030;case RACING -> 0xff4080ff;};
            if(task==AgentBenchmark.Task.IDLE){
                if(energy>0)AgentBenchmark.block(p,2,4,2+energy*4,10,color);
            }else{
                int x=cue==0?2:10;
                AgentBenchmark.block(p,x,5,x+4,11,color);
            }
            int bar=Math.min(16,Math.round(16f*progress/goal()));
            if(bar>0)AgentBenchmark.block(p,0,0,bar,1,0xffeeeeee);
            if(task==AgentBenchmark.Task.SURVIVAL&&health>0)AgentBenchmark.block(p,0,15,health*3,16,0xffee3333);
            return VisualEncoder.encode(VisualEncoder.frame(p),null,SceneHints.infer(task.text,Map.of()));
        }
    }
    static Result run(AgentBenchmark.Task task,BooleanSupplier cancelled){
        long start=System.nanoTime();
        ConvPolicy p=new ConvPolicy(new Random(100+task.ordinal()),VisualEncoder.EXTRAS);
        Random seeds=new Random(200+task.ordinal()), baseline=new Random(300+task.ordinal());
        for(int round=0;round<TRAIN_ROUNDS;round++){
            Env env=new Env(task,seeds.nextLong());
            var state=env.state();
            TemporalCredit credit=new TemporalCredit();
            while(!env.terminal){
                if(cancelled.getAsBoolean())return null;
                int action=p.choose(state,env.mask(),true);
                double reward=env.step(action);var next=env.state();
                p.learnDiscounted(state,action,reward,next,env.terminal,env.mask(),.95f);
                for(var ret:credit.add(new TemporalCredit.Step(state,action,reward,next,env.terminal,env.mask()),3))
                    p.learnDiscounted(ret.state(),ret.action(),ret.reward(),ret.next(),ret.terminal(),ret.mask(),ret.discount());
                state=next;
            }
        }
        double random=0,learned=0;int rw=0,lw=0;
        for(int round=0;round<TEST_ROUNDS;round++){
            long seed=0x1EAF1234L+round*31L;
            Env first=new Env(task,seed),second=new Env(task,seed);
            while(!first.terminal){if(cancelled.getAsBoolean())return null;first.step(task.actions[baseline.nextInt(2)]);}
            while(!second.terminal){if(cancelled.getAsBoolean())return null;second.step(p.choose(second.state(),second.mask(),false));}
            random+=first.progress;learned+=second.progress;if(first.won)rw++;if(second.won)lw++;
        }
        return new Result(task,random/TEST_ROUNDS,learned/TEST_ROUNDS,rw,lw,p.updates(),(System.nanoTime()-start)/1_000_000);
    }
    static void runAll(BooleanSupplier cancelled,Consumer<Result> callback){
        for(var task:AgentBenchmark.Task.values()){
            if(cancelled.getAsBoolean())return;
            Result result=run(task,cancelled);if(result!=null)callback.accept(result);
        }
    }
}