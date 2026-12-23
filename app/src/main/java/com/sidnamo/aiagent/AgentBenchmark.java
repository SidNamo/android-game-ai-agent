package com.sidnamo.aiagent;

import java.util.Arrays;
import java.util.Random;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/** Synthetic single-step visual decision tasks; not retail games or full episodes. */
final class AgentBenchmark {
    enum Task {
        CROSSING("장애물 회피","Distance: 1\nJump",new int[]{QTable.LEFT,QTable.RIGHT}),
        IDLE("방치형 RPG","Stage: 1\nLevel: 1",new int[]{QTable.WAIT,NeuralPolicy.SKILL}),
        SURVIVAL("생존","Survival: 1\nWave: 1",new int[]{QTable.LEFT,QTable.RIGHT}),
        RACING("레이싱","Lap: 1\nAccelerate\nSteer left",new int[]{CompoundAction.ACCEL_LEFT,CompoundAction.ACCEL_RIGHT});
        final String label,text;final int[] actions;
        Task(String label,String text,int[] actions){this.label=label;this.text=text;this.actions=actions;}
    }
    record Result(Task task,int randomCorrect,int learnedCorrect,int trials,long updates,long elapsedMs){}
    static int mask(Task task){return (1<<task.actions[0])|(1<<task.actions[1]);}
    /** Fill a block given in the old 16x16 layout units; each unit is 4x4 cells of the 64x64 frame. */
    static void block(int[] pixels,int x0,int y0,int x1,int y1,int color){
        int k=VisualEncoder.SIDE/16;
        for(int y=y0*k;y<Math.min(y1,16)*k;y++)for(int x=x0*k;x<Math.min(x1,16)*k;x++)pixels[y*VisualEncoder.SIDE+x]=color;
    }
    static FineEncoder.Input observation(Task task,int variant,int correct){
        int[] pixels=new int[VisualEncoder.PIXELS];
        Arrays.fill(pixels,0xff202020);
        int x=correct==0?2:10;
        // Strong visual cue plus small positional jitter; no action index in the feature vector.
        int y=2+(variant%3)*4+(variant>=3?1:0);
        int color=switch(task){
            case CROSSING -> 0xffe07020;
            case IDLE -> 0xff20b080;
            case SURVIVAL -> 0xffe03030;
            case RACING -> 0xff4080ff;
        };
        block(pixels,x,y,x+4,y+4,color);
        var hint=SceneHints.infer(task.text,Map.of());
        return VisualEncoder.encode(VisualEncoder.frame(pixels),null,hint);
    }
    static Result run(Task task,BooleanSupplier cancelled){
        long start=System.nanoTime();
        int mask=mask(task),trials=80,randomCorrect=0,learned=0;
        Random random=new Random(110+task.ordinal()),baseline=new Random(220+task.ordinal());
        ConvPolicy model=new ConvPolicy(new Random(330+task.ordinal()),VisualEncoder.EXTRAS);
        for(int i=0;i<720;i++){
            if(cancelled.getAsBoolean())return null;
            int correct=random.nextInt(2);
            var state=observation(task,random.nextInt(3),correct);
            int chosen=model.choose(state,mask,true);
            // Success/failure comes from the synthetic environment, not from image text.
            model.learnDiscounted(state,chosen,chosen==task.actions[correct]?3:-2,state,true,mask,.95f);
        }
        for(int i=0;i<trials;i++){
            if(cancelled.getAsBoolean())return null;
            int correct=i%2;
            var state=observation(task,3+i%3,correct);
            if(baseline.nextInt(2)==correct)randomCorrect++;
            if(model.choose(state,mask,false)==task.actions[correct])learned++;
        }
        return new Result(task,randomCorrect,learned,trials,model.updates(),(System.nanoTime()-start)/1_000_000);
    }
    static void runAll(BooleanSupplier cancelled,Consumer<Result> callback){
        for(Task task:Task.values()){
            if(cancelled.getAsBoolean())return;
            Result result=run(task,cancelled);
            if(result!=null)callback.accept(result);
        }
    }
}