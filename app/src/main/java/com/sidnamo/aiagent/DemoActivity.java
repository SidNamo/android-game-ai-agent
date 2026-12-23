package com.sidnamo.aiagent;

import android.app.Activity;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.graphics.Typeface;
import android.widget.*;
import android.view.Gravity;
import android.view.ViewGroup;

public final class DemoActivity extends Activity {
    private final DemoGame game=new DemoGame();
    private final Handler handler=new Handler(Looper.getMainLooper());
    /**
     * The demo learns a symbolic grid state with a Q-table (no image input), so it is not part of the
     * 64x64 change; it keeps its own preferences ("game_v2_demo_crossing_v1", unchanged).
     */
    private static final class DemoStore {
        private final android.content.SharedPreferences prefs;
        final QTable policy;int best;long human,rounds;
        DemoStore(android.content.Context c){
            prefs=c.getSharedPreferences("game_v2_demo_crossing_v1",MODE_PRIVATE);
            policy=QTable.decode(prefs.getString("q",""),new java.util.Random());
            best=prefs.getInt("best",0);human=prefs.getLong("human",0);rounds=prefs.getLong("rounds",0);
        }
        void save(){prefs.edit().putString("q",policy.encode()).putInt("best",best).putLong("human",human).putLong("rounds",rounds).apply();}
    }
    private DemoStore store;
    private TextView board, stats;
    private CheckBox auto;
    private long humanAt;
    private int steps;
    private final Runnable loop=new Runnable() {
        public void run() {
            if (auto.isChecked() && SystemClock.elapsedRealtime()-humanAt>=2500) {
                if (game.lost || game.won) game.reset();
                else play(store.policy.choose(game.state(),game.allowed(),true),false);
                render();
            }
            handler.postDelayed(this,200);
        }
    };

    @Override public void onCreate(Bundle b) {
        super.onCreate(b);
        store=new DemoStore(this);
        LinearLayout col=new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL); col.setPadding(24,28,24,24);
        TextView title=new TextView(this);
        title.setText("온디바이스 학습 실험실\n직접 조작하거나 멈추면 AI가 학습합니다.");
        title.setTextSize(18); col.addView(title);
        stats=new TextView(this); col.addView(stats);
        board=new TextView(this); board.setGravity(Gravity.CENTER);
        board.setTypeface(Typeface.MONOSPACE); board.setTextSize(24);
        col.addView(board,new LinearLayout.LayoutParams(-1,0,1));
        auto=new CheckBox(this); auto.setText("2.5초 미조작 시 자동 학습"); auto.setChecked(true); col.addView(auto);
        LinearLayout controls=new LinearLayout(this);
        add(controls,"←",QTable.LEFT); add(controls,"↑",QTable.FORWARD);
        add(controls,"→",QTable.RIGHT); add(controls,"↓",QTable.BACK); add(controls,"대기",QTable.WAIT);
        col.addView(controls);
        Button reset=new Button(this); reset.setText("새 라운드"); reset.setOnClickListener(v->{humanAt=SystemClock.elapsedRealtime();game.reset();render();}); col.addView(reset);
        Button back=new Button(this); back.setText("돌아가기"); back.setOnClickListener(v->finish()); col.addView(back);
        setContentView(col); render();
    }

    private void add(LinearLayout row,String label,int action) {
        Button b=new Button(this); b.setText(label); b.setMinWidth(0);
        b.setOnClickListener(v->{humanAt=SystemClock.elapsedRealtime();
            if (game.lost || game.won) game.reset();
            else play(action,true);
            render();
        });
        row.addView(b,new LinearLayout.LayoutParams(0,ViewGroup.LayoutParams.WRAP_CONTENT,1));
    }

    private void play(int action,boolean human) {
        if (!game.allowed()[action]) return;
        String state=game.state();
        RewardModel.Observation before=game.observation();
        game.step(action);
        Double reward=RewardModel.reward(before,game.observation());
        if (reward!=null) store.policy.learn(state,action,reward,game.state(),game.lost||game.won,game.allowed());
        if (human) store.human++;
        store.best=Math.max(store.best,game.score);
        if (game.lost||game.won) store.rounds++;
        if (++steps%20==0 || game.lost || game.won) store.save();
    }

    private void render() {
        StringBuilder s=new StringBuilder();
        for (int y=DemoGame.GOAL;y>=0;y--) {
            for (int x=0;x<DemoGame.COLS;x++) {
                s.append(x==game.x&&y==game.y?(game.lost?"X":"@"):y==DemoGame.GOAL?"=":y>0&&x==game.hazard(y)?"#":".").append("  ");
            }
            s.append('\n');
        }
        board.setText(s);
        stats.setText("점수 "+game.score+" / 최고 "+store.best+" | 학습 "+store.policy.updates()+" | 사람 "+store.human+" | 라운드 "+store.rounds+
            (game.lost?"\n실패":game.won?"\n완주":""));
    }
    @Override protected void onResume() { super.onResume(); humanAt=SystemClock.elapsedRealtime();handler.post(loop); }
    @Override protected void onPause() { handler.removeCallbacks(loop);if(store!=null)store.save();super.onPause(); }
}
