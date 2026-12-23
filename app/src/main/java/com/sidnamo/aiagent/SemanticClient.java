package com.sidnamo.aiagent;

import android.content.*;
import android.graphics.Bitmap;
import android.os.*;
import java.io.ByteArrayOutputStream;
import java.util.function.Consumer;

/** Single local Binder request, bounded image size, timeout and fail-closed disconnect. */
final class SemanticClient {
    private final Context context;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private ServiceConnection connection;
    private Consumer<SemanticHint.Result> callback;
    private long serial;
    private final Runnable timeout=()->finish(null);
    SemanticClient(Context c){context=c;}
    boolean busy(){return connection!=null;}
    boolean request(Bitmap source,Consumer<SemanticHint.Result> result){
        if(busy()||!LocalModelFile.available(context))return false;
        android.app.ActivityManager manager=context.getSystemService(android.app.ActivityManager.class);
        if(manager==null)return false;
        android.app.ActivityManager.MemoryInfo memory=new android.app.ActivityManager.MemoryInfo();manager.getMemoryInfo(memory);
        long modelBytes=LocalModelFile.path(context).length();
        long required=Math.max(1536L*1024*1024,Math.min(4096L*1024*1024,modelBytes/2+512L*1024*1024));
        if(memory.lowMemory||memory.availMem<required)return false;
        Bitmap scaled=null;byte[] jpeg;
        try{
            float f=Math.min(1,384f/Math.max(source.getWidth(),source.getHeight()));
            scaled=Bitmap.createScaledBitmap(source,Math.max(1,Math.round(source.getWidth()*f)),Math.max(1,Math.round(source.getHeight()*f)),true);
            ByteArrayOutputStream stream=new ByteArrayOutputStream();
            if(!scaled.compress(Bitmap.CompressFormat.JPEG,80,stream))return false;
            jpeg=stream.toByteArray();
        }catch(RuntimeException e){return false;}
        finally{if(scaled!=null&&scaled!=source)scaled.recycle();}
        if(jpeg.length==0||jpeg.length>192*1024)return false;
        long id=++serial;callback=result;
        Messenger reply=new Messenger(new Handler(Looper.getMainLooper(),msg->{
            if(id==serial&&connection!=null&&msg.what==2)finish(SemanticHint.parse(msg.getData().getString("result")));
            return true;
        }));
        ServiceConnection request=new ServiceConnection(){
            @Override public void onServiceConnected(ComponentName name,IBinder binder){
                if(connection!=this||id!=serial)return;
                try{
                    Message m=Message.obtain(null,1);Bundle b=new Bundle();b.putByteArray("image",jpeg);m.setData(b);m.replyTo=reply;
                    new Messenger(binder).send(m);
                }catch(RemoteException|RuntimeException e){finish(null);}
            }
            @Override public void onServiceDisconnected(ComponentName name){if(connection==this)finish(null);}
            @Override public void onBindingDied(ComponentName name){if(connection==this)finish(null);}
            @Override public void onNullBinding(ComponentName name){if(connection==this)finish(null);}
        };
        connection=request;
        try{
            if(!context.bindService(new Intent(context,SemanticModelService.class),request,Context.BIND_AUTO_CREATE)){
                connection=null;callback=null;return false;
            }
        }catch(RuntimeException e){connection=null;callback=null;return false;}
        handler.postDelayed(timeout,90_000);return true;
    }
    private void finish(SemanticHint.Result result){
        Consumer<SemanticHint.Result> c=callback;cancel();
        if(c!=null)c.accept(result);
    }
    void cancel(){
        serial++;handler.removeCallbacks(timeout);
        ServiceConnection old=connection;connection=null;callback=null;
        if(old!=null)try{context.unbindService(old);}catch(RuntimeException ignored){}
    }
}