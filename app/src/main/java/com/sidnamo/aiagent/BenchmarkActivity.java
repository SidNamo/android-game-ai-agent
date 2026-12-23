package com.sidnamo.aiagent;

import android.app.Activity;
import android.os.Bundle;
import android.widget.*;
import java.util.concurrent.atomic.AtomicBoolean;

public final class BenchmarkActivity extends Activity {
    private final AtomicBoolean cancelled=new AtomicBoolean();
    private Thread worker;
    private TextView output;
    private Button run,episodes;
    private long thermalChecked;
    private boolean thermalStop;
    @Override public void onCreate(Bundle b){
        super.onCreate(b);
        LinearLayout col=new LinearLayout(this);col.setOrientation(LinearLayout.VERTICAL);col.setPadding(32,48,32,24);
        TextView title=new TextView(this);title.setTextSize(22);title.setText("4종 학습 자체 검증");col.addView(title);
        TextView note=new TextView(this);
        note.setText("합성 화면의 단일 행동 또는 다단계 게임 환경 검증입니다. 상용 게임 성과는 아닙니다. 매 실행마다 모델을 초기화합니다. 다단계 검증은 발열 시 중단합니다.");col.addView(note);
        run=new Button(this);run.setText("기기에서 검증 시작");run.setOnClickListener(v->start(false));col.addView(run);
        episodes=new Button(this);episodes.setText("4종 다단계 학습 검증");episodes.setOnClickListener(v->start(true));col.addView(episodes);
        Button stop=new Button(this);stop.setText("검증 중지");stop.setOnClickListener(v->cancelled.set(true));col.addView(stop);
        ScrollView scroll=new ScrollView(this);output=new TextView(this);scroll.addView(output);
        col.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));setContentView(col);
    }
    private boolean shouldStop(){
        if(cancelled.get())return true;
        long now=android.os.SystemClock.elapsedRealtime();
        if(now-thermalChecked>=1000){
            thermalChecked=now;var p=getSystemService(android.os.PowerManager.class);
            thermalStop=p!=null&&p.getCurrentThermalStatus()>=android.os.PowerManager.THERMAL_STATUS_SEVERE;
        }
        return thermalStop;
    }
    private void start(boolean multi){
        if(worker!=null&&worker.isAlive())return;
        cancelled.set(false);thermalStop=false;thermalChecked=0;run.setEnabled(false);episodes.setEnabled(false);output.setText("훈련 및 평가 중\n");
        worker=new Thread(()->{
            try{
                if(multi)EpisodeBenchmark.runAll(this::shouldStop,r->runOnUiThread(()->{
                    if(isDestroyed())return;
                    output.append("\n"+r.task().label+" (다단계)\n무작위 평균 진행: "+r.randomProgress()+" · 학습 평균 진행: "+r.learnedProgress()+
                        "\n무작위 승리: "+r.randomWins()+"/40 · 학습 승리: "+r.learnedWins()+"/40"+
                        "\n업데이트 "+r.updates()+" · "+r.elapsedMs()+"ms\n");
                }));
                else AgentBenchmark.runAll(this::shouldStop,r->runOnUiThread(()->{
                    if(isDestroyed())return;
                    output.append("\n"+r.task().label+"\n무작위: "+r.randomCorrect()+"/"+r.trials()+
                        " · 학습: "+r.learnedCorrect()+"/"+r.trials()+
                        "\n업데이트 "+r.updates()+" · "+r.elapsedMs()+"ms\n");
                }));
            }finally{runOnUiThread(()->{if(!isDestroyed()){output.append(thermalStop?"\n발열로 중지":cancelled.get()?"\n중지됨":"\n검증 종료");run.setEnabled(true);episodes.setEnabled(true);}});}
        },"local-agent-benchmark");
        worker.start();
    }
    @Override protected void onPause(){cancelled.set(true);super.onPause();}
    @Override protected void onDestroy(){cancelled.set(true);super.onDestroy();}
}