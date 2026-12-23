package com.sidnamo.aiagent;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.ResolveInfo;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.widget.*;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;

public final class MainActivity extends Activity {
    private record Game(String label,String pkg) {
        @Override public String toString(){return label;}
    }
    private final ArrayList<Game> games=new ArrayList<>();
    private final Handler handler=new Handler(Looper.getMainLooper());
    private TextView status;
    private Spinner picker;
    private TextView modelStatus;
    private Button modelImport;
    private CheckBox semanticToggle;
    private Button experienceButton, batchButton;
    private TextView experienceStatus;
    private boolean importing;
    private SemanticClient selfTest;
    private final Runnable refresh=new Runnable(){
        public void run(){
            // 1.0.14: the same fixed-item board as the overlay (same rows, same order), then diagnostics.
            String detail=Session.detail==null||Session.detail.isEmpty()?"":"\n\n진단(스크린샷 경로):\n"+Session.detail;
            status.setText((Session.connected?"접근성 연결됨":"접근성 연결 필요")+"\n"+Session.board.render(System.currentTimeMillis())+detail);
            if(experienceStatus!=null)experienceStatus.setText("경험 저장: "+ExperienceStore.usageText());
            handler.postDelayed(this,500);
        }
    };

    @Override public void onCreate(Bundle b) {
        super.onCreate(b);
        ScrollView scroll=new ScrollView(this);
        LinearLayout col=new LinearLayout(this);col.setOrientation(LinearLayout.VERTICAL);col.setPadding(32,40,32,24);
        scroll.addView(col);
        TextView title=new TextView(this); title.setText("Game AI Agent");title.setTextSize(28);col.addView(title);
        TextView desc=new TextView(this);
        desc.setText("Fold7 · 비루팅 · 오프라인\n선택한 게임만 관찰합니다. 자동 조작은 버튼·아이콘·화면 제스처를 자동 탐색합니다. 화면 공유 승인 시 고속 제어를 사용합니다. 접근성에서 식별되는 사람의 라벨된 클릭은 보상이 없어도 행동 시범으로 학습합니다. Google Play 및 실제 화폐 결제와 광고는 차단합니다. 확인된 게임 내부 재화 및 장비 조작은 허용합니다.");
        col.addView(desc);
        status=new TextView(this);col.addView(status);
        button(col,"접근성 권한 설정",()->startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
        var prefs=getSharedPreferences("agent_settings_v3",MODE_PRIVATE);
        CheckBox launcher=new CheckBox(this);
        launcher.setText("게임 화면에서 바로 AI 시작 버튼 표시");
        launcher.setChecked(prefs.getBoolean("game_launcher",false));
        launcher.setOnCheckedChangeListener((v,checked)->{
            if(!checked){prefs.edit().putBoolean("game_launcher",false).apply();return;}
            new AlertDialog.Builder(this).setTitle("게임 화면 시작 버튼")
                .setMessage("Android에서 게임으로 분류한 앱에 시작 버튼만 표시합니다. 시작을 확인하기 전에는 화면을 캡처하거나 조작하지 않습니다. 자동화가 허용된 게임에서만 사용하세요.")
                .setNegativeButton("취소",(d,w)->launcher.setChecked(false))
                .setOnCancelListener(d->launcher.setChecked(false))
                .setPositiveButton("사용",(d,w)->prefs.edit().putBoolean("game_launcher",true).apply()).show();
        });
        col.addView(launcher);
        CheckBox transfer=new CheckBox(this);transfer.setText("게임 간 공통 경험 활용");transfer.setChecked(prefs.getBoolean("transfer_learning",true));
        transfer.setOnCheckedChangeListener((v,checked)->{Session.stop();prefs.edit().putBoolean("transfer_learning",checked).apply();});col.addView(transfer);
        button(col,"공통 경험 초기화",()->new AlertDialog.Builder(this).setTitle("공통 경험만 초기화")
            .setMessage("게임별 학습 모델은 유지합니다.").setNegativeButton("취소",null).setPositiveButton("초기화",(dialog,which)->{
                Session.stop();getSharedPreferences("agent_common_v1",MODE_PRIVATE).edit().clear().apply();
            }).show());
        // 1.0.21 disk experience capacity (all games together). Lowering it deletes only stored experiences, never models.
        experienceButton=new Button(this);experienceButton.setOnClickListener(v->pickExperienceLimit());col.addView(experienceButton);
        experienceStatus=new TextView(this);col.addView(experienceStatus);
        showExperienceLimit(prefs.getInt(ExperienceStore.PREF_GB,ExperienceRules.DEFAULT_GB));
        ExperienceStore.configure(getFilesDir(),prefs.getInt(ExperienceStore.PREF_GB,ExperienceRules.DEFAULT_GB));
        // 1.0.23 training batch (experiences per model update, all games); the next update uses it, no retraining.
        batchButton=new Button(this);batchButton.setOnClickListener(v->pickTrainingBatch());col.addView(batchButton);
        showTrainingBatch(TrainingBatch.load(TrainingBatch.of(prefs)));
        modelStatus=new TextView(this);col.addView(modelStatus);
        semanticToggle=new CheckBox(this);semanticToggle.setText("로컬 멀티모달 분석 (선택)");semanticToggle.setChecked(prefs.getBoolean("local_semantic",false));
        semanticToggle.setOnCheckedChangeListener((v,checked)->prefs.edit().putBoolean("local_semantic",checked).apply());col.addView(semanticToggle);
        modelImport=new Button(this);modelImport.setText("로컬 AI 모델 가져오기 (.litertlm)");modelImport.setOnClickListener(v->pickModel());col.addView(modelImport);
        button(col,"로컬 AI 모델 삭제",()->{
            if(importing||LocalModelFile.importing())return;
            new AlertDialog.Builder(this).setTitle("로컬 AI 모델 삭제").setMessage("게임별 학습 데이터는 유지합니다.")
                .setNegativeButton("취소",null).setPositiveButton("삭제",(d,w)->{Session.stop();LocalModelFile.path(this).delete();showModelStatus();}).show();
        });
        showModelStatus();
        button(col,"로컬 모델 실행 검사",this::testModel);
        CheckBox evaluation=new CheckBox(this);evaluation.setText("실제 게임 성과 검증 (학습 정지)");evaluation.setChecked(prefs.getBoolean("evaluate_game",false));
        evaluation.setOnCheckedChangeListener((v,checked)->{Session.stop();prefs.edit().putBoolean("evaluate_game",checked).apply();});col.addView(evaluation);
        button(col,"최근 게임 검증 결과",()->{
            String report=prefs.getString("last_evaluation","완료된 비교 라운드가 없습니다.");
            new AlertDialog.Builder(this).setTitle("게임 성과 검증").setMessage(report).setPositiveButton("닫기",null)
                .setNeutralButton("복사",(d,w)->{var clipboard=getSystemService(android.content.ClipboardManager.class);if(clipboard!=null)clipboard.setPrimaryClip(android.content.ClipData.newPlainText("Game AI 검증",report));}).show();
        });
        picker=new Spinner(this);col.addView(picker);
        button(col,"게임 목록 새로고침",this::loadGames);
        button(col,"게임 실행 및 관찰 시작",()->startGame(false));
        button(col,"AI 시작 (자동 학습)",()->startGame(true));
        button(col,"AI 중지 / 재개",Session::togglePause);
        button(col,"AI 세션 종료",Session::stop);
        button(col,"내장 게임 자율 학습 실험",()->{Session.stop();startActivity(new Intent(this,DemoActivity.class));});
        button(col,"4종 AI 학습 자체 검증",()->{Session.stop();startActivity(new Intent(this,BenchmarkActivity.class));});
        setContentView(scroll);loadGames();
    }

    private void showExperienceLimit(int gb){
        experienceButton.setText("학습 데이터 최대 용량: "+ExperienceRules.clampGb(gb)+"GB");
    }
    private void pickExperienceLimit(){
        var prefs=getSharedPreferences("agent_settings_v3",MODE_PRIVATE);
        int current=ExperienceRules.clampGb(prefs.getInt(ExperienceStore.PREF_GB,ExperienceRules.DEFAULT_GB));
        NumberPicker picker=new NumberPicker(this);
        picker.setMinValue(ExperienceRules.MIN_GB);picker.setMaxValue(ExperienceRules.MAX_GB);picker.setValue(current);picker.setWrapSelectorWheel(false);
        new AlertDialog.Builder(this).setTitle("학습 데이터 최대 용량 (GB)")
            .setMessage("게임 경험(화면·행동·보상)을 기기에 저장하는 최대 용량입니다. 기본 10GB. 줄이면 오래된 경험부터 바로 지우고 죽음·점수 경험은 최대한 남깁니다. 학습된 모델은 지우지 않습니다(다시 학습하지 않음). 기기 저장 공간은 최소 1GB 를 남깁니다.")
            .setView(picker).setNegativeButton("취소",null)
            .setPositiveButton("적용",(d,w)->{
                int gb=ExperienceRules.clampGb(picker.getValue());
                prefs.edit().putInt(ExperienceStore.PREF_GB,gb).apply();
                showExperienceLimit(gb);
                ExperienceStore.configure(getFilesDir(),gb);
                Toast.makeText(this,gb<current?"최대 "+gb+"GB 로 줄이는 중 (모델 유지)":"최대 "+gb+"GB 로 변경",Toast.LENGTH_SHORT).show();
            }).show();
    }
    private void showTrainingBatch(int size){
        batchButton.setText("학습 배치 (업데이트 1회 경험 수): "+TrainingBatch.normalize(size)+"개");
    }
    private void pickTrainingBatch(){
        var prefs=getSharedPreferences("agent_settings_v3",MODE_PRIVATE);
        String[] labels=new String[TrainingBatch.OPTIONS.length];
        for(int i=0;i<labels.length;i++)labels[i]=TrainingBatch.OPTIONS[i]+"개"+(TrainingBatch.OPTIONS[i]==TrainingBatch.DEFAULT?" (기본)":"");
        int current=TrainingBatch.index(TrainingBatch.load(TrainingBatch.of(prefs)));
        new AlertDialog.Builder(this).setTitle("학습 배치 크기 · 클수록 안정, 계산 늘어남 · 발열 시 자동 절반")
            .setSingleChoiceItems(labels,current,(d,which)->{
                int size=TrainingBatch.save(TrainingBatch.of(prefs),TrainingBatch.OPTIONS[which]);
                showTrainingBatch(size);d.dismiss();
                Toast.makeText(this,"다음 학습부터 배치 "+size+"개 (모델·경험 유지)",Toast.LENGTH_SHORT).show();
            })
            .setNegativeButton("취소",null).show();
    }
    private void testModel(){
        if(importing||LocalModelFile.importing()||selfTest!=null&&selfTest.busy())return;
        if(!LocalModelFile.available(this)){Toast.makeText(this,"먼저 호환 모델을 가져오세요.",Toast.LENGTH_LONG).show();return;}
        var power=getSystemService(android.os.PowerManager.class);
        if(power==null||power.getCurrentThermalStatus()>=android.os.PowerManager.THERMAL_STATUS_MODERATE){
            Toast.makeText(this,"기기 온도가 낮아진 뒤 검사하세요.",Toast.LENGTH_LONG).show();return;
        }
        Session.stop();selfTest=new SemanticClient(this);
        android.graphics.Bitmap image=android.graphics.Bitmap.createBitmap(384,240,android.graphics.Bitmap.Config.ARGB_8888);
        android.graphics.Canvas c=new android.graphics.Canvas(image);c.drawColor(0xff202020);
        android.graphics.Paint p=new android.graphics.Paint(3);p.setColor(0xffffffff);p.setTextSize(22);
        c.drawText("Lap: 1",20,30,p);c.drawText("Accelerate",20,215,p);
        p.setColor(0xff777777);c.drawRect(90,50,294,190,p);
        p.setColor(0xffeeeeee);c.drawRect(190,55,194,185,p);
        p.setColor(0xfff02020);c.drawRect(155,125,180,170,p);
        long start=android.os.SystemClock.elapsedRealtime();
        boolean requested=selfTest.request(image,result->{
            if(isDestroyed())return;
            long ms=android.os.SystemClock.elapsedRealtime()-start;
            modelStatus.setText(result==null?"로컬 추론 실패/시간 초과 · 기본 AI 사용":
                "로컬 추론 응답 확인 · "+ms+"ms · "+result.genre()+" / "+result.goal()+" / "+result.player()+" / "+result.hazard()+
                "\n검사 이미지 기대 장르: RACING (정확도 인증 아님)");
        });
        image.recycle();
        modelStatus.setText(requested?"로컬 모델 추론 검사 중 (최대 90초)":"로컬 모델 검사 요청 실패");
    }
    private void showModelStatus(){
        if(modelStatus!=null)modelStatus.setText(LocalModelFile.available(this)?
            "로컬 모델 파일 있음 · 실제 실행은 기기에서 확인":"로컬 모델 없음 · 기본 AI 사용");
    }
    private void pickModel(){
        if(importing||LocalModelFile.importing())return;
        new AlertDialog.Builder(this).setTitle("선택적 온디바이스 멀티모달 모델")
            .setMessage("공식 LiteRT-LM 이미지 지원 모델 파일을 스마트폰에 내려받은 뒤 선택하세요. 수 GB 저장공간이 필요할 수 있습니다. 앱은 외부 서버를 호출하지 않습니다. 모델이 없어도 기본 학습은 가능합니다.")
            .setNegativeButton("취소",null).setPositiveButton("파일 선택",(d,w)->{
                Session.stop();
                Intent intent=new Intent(Intent.ACTION_OPEN_DOCUMENT);intent.addCategory(Intent.CATEGORY_OPENABLE);intent.setType("*/*");
                startActivityForResult(intent,901);
            }).show();
    }
    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        if(request!=901||result!=RESULT_OK||data==null||data.getData()==null||importing)return;
        android.net.Uri uri=data.getData();importing=true;modelImport.setEnabled(false);modelStatus.setText("모델 파일 복사 중");
        new Thread(()->{
            boolean ok=false;
            try{LocalModelFile.importFile(getApplicationContext(),uri);ok=true;}catch(Exception e){android.util.Log.w("GameAIAgent","Model import failed",e);}
            boolean success=ok;
            if(success)getSharedPreferences("agent_settings_v3",MODE_PRIVATE).edit().putBoolean("local_semantic",true).apply();
            runOnUiThread(()->{importing=false;if(isDestroyed())return;modelImport.setEnabled(true);if(success)semanticToggle.setChecked(true);showModelStatus();
                Toast.makeText(this,success?"모델 복사 완료":"가져오기 실패: 파일 형식 또는 저장 공간 확인",Toast.LENGTH_LONG).show();});
        },"local-model-import").start();
    }
    private void button(LinearLayout col,String title,Runnable action) {
        Button b=new Button(this);b.setText(title);b.setOnClickListener(v->action.run());col.addView(b);
    }
    private void loadGames() {
        games.clear();
        HashSet<String> seen=new HashSet<>();
        Intent intent=new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        for(ResolveInfo r:getPackageManager().queryIntentActivities(intent,0)){
            ApplicationInfo a=r.activityInfo.applicationInfo;
            boolean game=a.category==ApplicationInfo.CATEGORY_GAME || (a.flags&ApplicationInfo.FLAG_IS_GAME)!=0;
            if(game&&!a.packageName.equals(getPackageName())&&seen.add(a.packageName)){
                games.add(new Game(r.loadLabel(getPackageManager()).toString(),a.packageName));
            }
        }
        games.sort(Comparator.comparing(Game::label));
        picker.setAdapter(new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,games));
        if(games.isEmpty()) status.setText("Android에서 게임으로 분류한 앱이 없습니다. 내장 게임을 이용하세요.");
    }
    private void startGame(boolean pilot) {
        if(!Session.connected){Toast.makeText(this,"접근성 권한을 먼저 설정하세요.",Toast.LENGTH_LONG).show();return;}
        Game g=(Game)picker.getSelectedItem();
        if(g==null){Toast.makeText(this,"감지된 게임이 없습니다.",Toast.LENGTH_SHORT).show();return;}
        Runnable launch=()->{
            Intent i=getPackageManager().getLaunchIntentForPackage(g.pkg());
            if(i==null){Toast.makeText(this,"게임 실행 실패",Toast.LENGTH_SHORT).show();return;}
            if(pilot&&!getSharedPreferences("agent_settings_v3",MODE_PRIVATE).getBoolean("evaluate_game",false)){
                startActivity(new Intent(this,ProjectionConsentActivity.class).putExtra("pkg",g.pkg()));return;
            }
            Session.start(g.pkg(),pilot);
            try{startActivity(i);}catch(RuntimeException e){Session.stop();Toast.makeText(this,"게임 실행 실패",Toast.LENGTH_SHORT).show();}
        };
        new AlertDialog.Builder(this).setTitle(g.label())
            .setMessage(pilot?"자동 플레이가 허용된 게임에서만 사용하세요. 기본 모드는 OCR 목표와 확인된 조작을 사용합니다. 버튼이나 목표가 없는 게임은 자동 화면 탐색으로 전환합니다. 광고와 실제 결제는 관측 가능한 문구 및 화면을 기준으로 차단합니다. 감지된 사람 입력 후 3.5초간 대기합니다. 관측 가능한 사람 조작은 자동 우선 및 시범 학습에 사용합니다. 일부 원시 터치는 감지할 수 없습니다. 고속 제어에는 시스템 화면 공유 승인이 필요합니다. AI 중지는 일시정지, 재개 버튼으로 이어서 학습합니다. 세션 종료는 앱에서 선택합니다.":"게임 창의 이미지와 점수 등 제한된 신호를 기기 내부에서 분석합니다. 자동 터치는 실행하지 않습니다.")
            .setNegativeButton("취소",null).setPositiveButton("시작",(d,w)->launch.run()).show();
    }
    @Override protected void onResume(){super.onResume();handler.post(refresh);}
    @Override protected void onPause(){handler.removeCallbacks(refresh);if(selfTest!=null)selfTest.cancel();super.onPause();}
    @Override protected void onDestroy(){if(selfTest!=null)selfTest.cancel();super.onDestroy();}
}
