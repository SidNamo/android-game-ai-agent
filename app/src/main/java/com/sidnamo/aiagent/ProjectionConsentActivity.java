package com.sidnamo.aiagent;

import android.app.Activity;
import android.content.Intent;
import android.media.projection.MediaProjectionConfig;
import android.media.projection.MediaProjectionManager;
import android.os.Bundle;

/** User consent is required once per projection session. */
public final class ProjectionConsentActivity extends Activity {
    @Override protected void onCreate(Bundle state){
        super.onCreate(state);
        if(state!=null)return; // Recreated (e.g. fold/unfold): the pending consent result is delivered here.
        String pkg=getIntent().getStringExtra("pkg");
        if(pkg==null||pkg.isEmpty()||!Session.connected){finish();return;}
        try{
            var manager=getSystemService(MediaProjectionManager.class);
            // Whole display either way; the config overload exists from Android 14 (API 34) only.
            Intent consent=android.os.Build.VERSION.SDK_INT>=android.os.Build.VERSION_CODES.UPSIDE_DOWN_CAKE
                ?manager.createScreenCaptureIntent(MediaProjectionConfig.createConfigForDefaultDisplay())
                :manager.createScreenCaptureIntent();
            startActivityForResult(consent,401);
        }catch(RuntimeException e){launch(false,null);}
    }
    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        if(request==401)launch(result==RESULT_OK&&data!=null,data);
    }
    private void launch(boolean granted,Intent data){
        String pkg=getIntent().getStringExtra("pkg");
        if(pkg==null||pkg.isEmpty()){finish();return;}
        if(getIntent().getBooleanExtra("resume",false)){resume(pkg,granted,data);return;}
        Intent game=getPackageManager().getLaunchIntentForPackage(pkg);
        if(game==null){finish();return;}
        Session.start(pkg,true);
        if(granted){
            try{
                Intent service=new Intent(this,ProjectionCaptureService.class)
                    .putExtra("result",RESULT_OK).putExtra("data",data).putExtra("epoch",Session.epoch);
                startForegroundService(service);
            }catch(RuntimeException e){Session.status("화면 공유 실패 · 기본 관찰 방식");}
        }else Session.status("화면 공유 미승인 · 기본 관찰 방식");
        try{startActivity(game);}catch(RuntimeException e){Session.stop();}
        finish();
    }
    /** 1.0.25: restart screen sharing inside the running session (no new session, game brought back). */
    private void resume(String pkg,boolean granted,Intent data){
        long epoch=getIntent().getLongExtra("epoch",-1);
        if(epoch!=Session.epoch||!pkg.equals(Session.target)){finish();return;}
        boolean started=false;
        if(granted){
            try{
                startForegroundService(new Intent(this,ProjectionCaptureService.class)
                    .putExtra("result",RESULT_OK).putExtra("data",data).putExtra("epoch",epoch));
                started=true;
            }catch(RuntimeException e){started=false;}
        }
        ProjectionFeed.answer(epoch,started);
        Intent game=getPackageManager().getLaunchIntentForPackage(pkg);
        if(game!=null)try{startActivity(game);}catch(RuntimeException ignored){}
        finish();
    }
}