package com.sidnamo.aiagent;

import android.content.Context;
import android.content.SharedPreferences;
import java.util.Random;
import java.util.concurrent.Executor;
import java.util.function.Consumer;

/**
 * Screenshot/OCR-lane learning state for one game/layout (1.0.13). The 64x64 conv policy, its replay
 * and the review checkpoint are files under files/shot_v1/<key> (loaded and saved off the main thread);
 * only small planner/strategy/review text stays in "game_v3_<key>" preferences. Old "game_v2_<key>"
 * (16x16) data is neither loaded nor deleted.
 */
final class GameStore {
    static final String ROOT="shot_v1";
    private final SharedPreferences prefs;
    final FastModelStore model;
    final EpisodeReview review;
    final ExperiencePlanner planner;
    final StrategyMemory strategy;
    int best;
    long human;
    long rounds;
    private boolean discarded;

    GameStore(Context context,String key,Executor io,Consumer<Runnable> main){
        if(!key.matches("[A-Za-z0-9._-]{1,220}"))throw new IllegalArgumentException("Bad game key");
        prefs=context.getSharedPreferences("game_v3_"+key,Context.MODE_PRIVATE);
        review=EpisodeReview.decode(prefs.getString("review",null));
        planner=ExperiencePlanner.decode(prefs.getString("planner",null));
        strategy=StrategyMemory.decode(prefs.getString("strategy",null));
        best=prefs.getInt("best",0);
        human=prefs.getLong("human",0);
        rounds=prefs.getLong("rounds",0);
        model=new FastModelStore(context.getFilesDir(),ROOT,key,VisualEncoder.EXTRAS,io);
        try{model.loadAsync(loaded->main.accept(()->{
            if(model.ready())return;
            model.install(loaded);review.restoreCheckpoint(loaded.checkpoint());
        }));}catch(java.util.concurrent.RejectedExecutionException ignored){}
    }
    boolean ready(){return model.ready();}
    ConvPolicy neural(){return model.policy;}

    void restoreCheckpoint(){
        ConvPolicy c=review.checkpoint();
        if(c!=null){model.policy=c.copyForTraining(new Random().nextLong());planner.clear();strategy.clear();}
    }

    /** 1.0.24 learning reset: no further saves of preferences or model files. */
    void discard(){discarded=true;model.discard();}
    String key(){return model.key;}

    void save(){
        if(discarded)return;
        prefs.edit().putString("review",review.encode()).putString("planner",planner.encode()).putString("strategy",strategy.encode())
            .putInt("best",best).putLong("human",human).putLong("rounds",rounds).apply();
        model.save(review.checkpoint());
    }
}
