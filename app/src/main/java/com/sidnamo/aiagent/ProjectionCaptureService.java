package com.sidnamo.aiagent;

import android.app.*;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.graphics.PixelFormat;
import android.graphics.Point;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.media.Image;
import android.media.ImageReader;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjectionManager;
import android.os.*;
import android.view.Display;

/** Consent-bound screen stream. Sample directly from RGBA planes; no full-size bitmap per frame. */
public final class ProjectionCaptureService extends Service {
    private final Handler main=new Handler(Looper.getMainLooper());
    private HandlerThread thread;
    private Handler worker;
    private MediaProjection projection;
    private VirtualDisplay display;
    private volatile ImageReader reader;
    private volatile int sourceW,sourceH;
    private volatile long streamEpoch=-1;
    private long lastFrame;
    private boolean closing;
    private final Runnable monitor=new Runnable(){
        public void run(){
            if(streamEpoch!=Session.epoch||Session.target.isEmpty()||!Session.connected){stopSelf();return;}
            // 1.0.17: frames keep flowing while paused (death editor, grid); GameObserverService never judges them then.
            // 1.0.19: Android 13 has no onCapturedContentResize; follow fold/unfold and rotation from the display size.
            if(Build.VERSION.SDK_INT<Build.VERSION_CODES.UPSIDE_DOWN_CAKE&&display!=null&&!closing){
                try{
                    Point size=new Point();getSystemService(DisplayManager.class).getDisplay(Display.DEFAULT_DISPLAY).getRealSize(size);
                    if(size.x>0&&size.y>0&&(size.x!=sourceW||size.y!=sourceH))configure(size.x,size.y);
                }catch(RuntimeException failure){stopSelf();return;}
            }
            main.postDelayed(this,200);
        }
    };
    @Override public IBinder onBind(Intent i){return null;}
    @Override public int onStartCommand(Intent i,int flags,int id){
        if(i==null){stopSelf();return START_NOT_STICKY;}
        long epoch=i.getLongExtra("epoch",-1);
        if(epoch!=Session.epoch){stopSelf();return START_NOT_STICKY;}
        if(projection!=null)release();
        closing=false;streamEpoch=epoch;
        try{
            var nm=getSystemService(NotificationManager.class);
            nm.createNotificationChannel(new NotificationChannel("projection","게임 AI 화면 공유",NotificationManager.IMPORTANCE_LOW));
            PendingIntent open=PendingIntent.getActivity(this,0,new Intent(this,MainActivity.class),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
            var notification=new Notification.Builder(this,"projection").setSmallIcon(android.R.drawable.ic_menu_camera)
                .setContentTitle("게임 AI · 화면 공유").setContentText("선택한 게임의 로컬 고속 분석").setContentIntent(open).setOngoing(true).build();
            startForeground(37,notification,ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION);
            Intent consent=i.getParcelableExtra("data",Intent.class);
            if(consent==null)throw new IllegalArgumentException("consent");
            projection=getSystemService(MediaProjectionManager.class).getMediaProjection(i.getIntExtra("result",0),consent);
            if(projection==null)throw new IllegalStateException("projection");
            thread=new HandlerThread("game-ai-screen");thread.start();worker=new Handler(thread.getLooper());
            MediaProjection current=projection;
            projection.registerCallback(new MediaProjection.Callback(){
                @Override public void onStop(){if(projection==current)stopSelf();}
                // API 34+ only (never called on Android 13, where the stream keeps the display size it started with).
                @Override public void onCapturedContentResize(int w,int h){
                    if(projection==current&&w>0&&h>0&&(w!=sourceW||h!=sourceH)&&display!=null&&!closing){
                        try{configure(w,h);}catch(RuntimeException failure){stopSelf();}
                    }
                }
            },main);
            Point size=new Point();getSystemService(DisplayManager.class).getDisplay(Display.DEFAULT_DISPLAY).getRealSize(size);
            configure(size.x,size.y);
            ProjectionFeed.epoch=epoch;ProjectionFeed.running=true;main.removeCallbacks(monitor);main.post(monitor);
        }catch(RuntimeException failure){
            android.util.Log.w("GameAIAgent","Screen stream unavailable",failure);stopSelf();
        }
        return START_NOT_STICKY;
    }
    private void configure(int w,int h){
        ProjectionFeed.clear();sourceW=w;sourceH=h;
        int[] stream=GridGeometry.streamSize(w,h);int dw=stream[0],dh=stream[1];
        ImageReader next=ImageReader.newInstance(dw,dh,PixelFormat.RGBA_8888,3);
        next.setOnImageAvailableListener(this::onFrame,worker);
        try{
            if(display==null)display=projection.createVirtualDisplay("GameAI",dw,dh,getResources().getDisplayMetrics().densityDpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,next.getSurface(),null,main);
            else{display.setSurface(null);display.resize(dw,dh,getResources().getDisplayMetrics().densityDpi);display.setSurface(next.getSurface());}
            if(display==null)throw new IllegalStateException("display");
            ImageReader old=reader;reader=next;if(old!=null)old.close();
        }catch(RuntimeException e){next.close();throw e;}
    }
    private void onFrame(ImageReader input){
        try(Image image=input.acquireLatestImage()){
            if(image==null||input!=reader)return;
            var scope=ProjectionFeed.requested;long now=SystemClock.elapsedRealtime();
            if(!ProjectionFeed.running||scope==null||scope.epoch()!=streamEpoch||scope.displayW()!=sourceW||scope.displayH()!=sourceH||now-lastFrame<PauseRules.frameInterval(Session.paused))return;
            lastFrame=now;
            var plane=image.getPlanes()[0];var buffer=plane.getBuffer();
            int stride=plane.getRowStride(),pixel=plane.getPixelStride();
            if(pixel<4)return;
            // 64x64 grids (2x2 samples per cell): the whole game window, and the learning view (1.0.15) the
            // policy sees; the same geometry (GridGeometry.area) the grid overlay draws.
            int iw=image.getWidth(),ih=image.getHeight();
            int[] grid=GridGeometry.sample(buffer,stride,pixel,iw,ih,scope.displayW(),scope.displayH(),scope.left(),scope.top(),scope.right(),scope.bottom());
            if(grid==null)return;
            // 1.0.19: cells under our own floating button / menu / log window are painted over (never learned).
            var own=ProjectionFeed.ownRects;
            OwnOverlays.maskGrid(grid,new double[]{scope.left(),scope.top(),scope.right(),scope.bottom()},own);
            int[] view=grid;
            if(scope.view()!=null){
                double[] a=GridGeometry.area(scope);
                view=GridGeometry.sample(buffer,stride,pixel,iw,ih,scope.displayW(),scope.displayH(),a[0],a[1],a[2],a[3]);
                if(view==null)return;
                OwnOverlays.maskGrid(view,a,own);
            }
            ProjectionFeed.publish(scope,new ProjectionFeed.Frame(scope,now,VisualEncoder.frame(grid),grid,view,iw,ih));
        }catch(RuntimeException ignored){/* old reader may close during resize */}
    }
    private void release(){
        closing=true;ProjectionFeed.running=false;ProjectionFeed.epoch=-1;ProjectionFeed.clear();main.removeCallbacks(monitor);
        if(display!=null){display.release();display=null;}
        if(reader!=null){reader.close();reader=null;}
        if(projection!=null){MediaProjection old=projection;projection=null;old.stop();}
        if(thread!=null){thread.quitSafely();thread=null;worker=null;}
    }
    @Override public void onDestroy(){release();stopForeground(STOP_FOREGROUND_REMOVE);super.onDestroy();}
}