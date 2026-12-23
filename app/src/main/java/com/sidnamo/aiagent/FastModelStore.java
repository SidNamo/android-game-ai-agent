package com.sidnamo.aiagent;

import java.io.*;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.Random;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicReference;

/**
 * File-backed store for a 64x64 conv policy (one directory per game/layout key under filesDir/<root>:
 * fast_v2 for the screen-share lane, shot_v1 for the screenshot/OCR lane since 1.0.13).
 * Loading and saving run on a background executor; writes go to a temporary file followed by an
 * atomic rename. The published policy is never mutated after publication (training works on copies),
 * so a save can serialize it off the main thread.
 */
final class FastModelStore {
    static final String ROOT="fast_v2", MODEL="model.bin", REPLAY="replay.bin", CHECKPOINT="checkpoint.bin";
    private record Snapshot(ConvPolicy policy,int best,long human,ConvPolicy checkpoint){}
    private final File dir;
    private final Executor io;
    private final AtomicReference<Snapshot> queued=new AtomicReference<>();
    private volatile boolean closed, discarded;
    final String key;
    final int extras;
    private ConvPolicy writtenCheckpoint;
    ConvPolicy policy;
    /** 1.0.21 long-term disk experience of this key (fast lane only); attached to the policy on install. */
    ExperienceStore experience;
    int best;
    long human;
    private boolean ready;

    FastModelStore(File filesDir,String key,Executor io){this(filesDir,ROOT,key,FineEncoder.EXTRAS,io);}
    FastModelStore(File filesDir,String root,String key,int extras,Executor io){
        if(key==null||!key.matches("[A-Za-z0-9._-]{1,220}")||root==null||!root.matches("[a-z0-9_]{1,20}"))throw new IllegalArgumentException("Bad model key");
        this.key=key;this.io=io;this.extras=extras;dir=new File(new File(filesDir,root),key);
        policy=new ConvPolicy(new Random(),extras);
    }
    File dir(){return dir;}
    boolean ready(){return ready;}
    /** Reads files in the background; onLoaded runs with the result (still off the main thread). */
    void loadAsync(java.util.function.Consumer<Loaded> onLoaded){
        io.execute(()->onLoaded.accept(read(dir,extras)));
    }
    record Loaded(ConvPolicy policy,int best,long human,int replay,ConvPolicy checkpoint){}
    static Loaded read(File dir){return read(dir,FineEncoder.EXTRAS);}
    static Loaded read(File dir,int extras){
        ConvPolicy p=null;int best=0;long human=0;int replay=0;
        File model=new File(dir,MODEL);
        if(model.isFile()&&model.length()<=ConvPolicy.modelBytes(extras)+64){
            try(DataInputStream in=new DataInputStream(new BufferedInputStream(new FileInputStream(model)))){
                if(in.readInt()==0x46535431){
                    best=Math.max(0,in.readInt());human=Math.max(0,in.readLong());
                    p=ConvPolicy.readModel(in,new Random(),extras);
                }
            }catch(IOException|RuntimeException e){p=null;}
        }
        if(p==null){p=new ConvPolicy(new Random(),extras);best=0;human=0;}
        File r=new File(dir,REPLAY);
        if(r.isFile()&&r.length()<=8L<<20)try(InputStream in=new FileInputStream(r)){replay=p.readReplay(in);}catch(IOException|RuntimeException ignored){}
        ConvPolicy checkpoint=null;File c=new File(dir,CHECKPOINT);
        if(c.isFile()&&c.length()<=ConvPolicy.modelBytes(extras)+64)
            try(InputStream in=new FileInputStream(c)){checkpoint=ConvPolicy.readModel(in,new Random(),extras);}catch(IOException|RuntimeException ignored){}
        return new Loaded(p,best,human,replay,checkpoint);
    }
    /** Called on the main thread with a loaded result. Ignored once the store was replaced. */
    void install(Loaded l){
        if(closed||ready)return;
        policy=l.policy();best=Math.max(best,l.best());human+=l.human();ready=true;
        // The old replay.bin sample (already in RAM) seeds an empty disk store; the model file is unchanged.
        if(experience!=null){policy.attach(experience);experience.open(policy.replayTransitions());}
    }
    /** Queue a coalesced background save of the current snapshot. Cheap on the calling thread. */
    void save(){save(null);}
    /** checkpoint: an immutable published policy to keep as checkpoint.bin (written only when it changes). */
    void save(ConvPolicy checkpoint){
        if(!ready||discarded)return;
        ConvPolicy cp=checkpoint!=null&&checkpoint!=writtenCheckpoint?checkpoint:null;
        if(cp!=null)writtenCheckpoint=cp;
        Snapshot next=new Snapshot(policy,best,human,cp);
        Snapshot old=queued.getAndSet(next);
        // A coalesced older snapshot may carry a checkpoint the newer one does not.
        if(old!=null&&cp==null&&old.checkpoint()!=null)queued.compareAndSet(next,new Snapshot(policy,best,human,old.checkpoint()));
        if(old==null)io.execute(()->{
            Snapshot s=queued.getAndSet(null);
            if(s!=null&&!discarded)try{write(dir,s.policy(),s.best(),s.human());if(s.checkpoint()!=null)writeCheckpoint(dir,s.checkpoint());}catch(IOException|RuntimeException e){
                android.util.Log.w("GameAIAgent","Fast model save failed",e);
            }
        });
    }
    void close(){save();closed=true;if(experience!=null)experience.close();}
    /**
     * 1.0.24 learning reset: closes without saving. A queued save is dropped (and one already running
     * on the io executor finishes before any task submitted after this call, e.g. the file deletion).
     */
    void discard(){discarded=true;closed=true;queued.set(null);if(experience!=null)experience.discard();}
    boolean discarded(){return discarded;}
    static void write(File dir,ConvPolicy policy,int best,long human) throws IOException {
        if(!dir.isDirectory()&&!dir.mkdirs())throw new IOException("mkdirs");
        atomic(new File(dir,MODEL),out->{
            DataOutputStream d=new DataOutputStream(out);
            d.writeInt(0x46535431);d.writeInt(best);d.writeLong(human);d.flush();
            policy.writeModel(out);
        });
        atomic(new File(dir,REPLAY),policy::writeReplay);
    }
    static void writeCheckpoint(File dir,ConvPolicy checkpoint) throws IOException {
        if(!dir.isDirectory()&&!dir.mkdirs())throw new IOException("mkdirs");
        atomic(new File(dir,CHECKPOINT),checkpoint::writeModel);
    }
    private interface Writer{void write(OutputStream out) throws IOException;}
    private static void atomic(File target,Writer writer) throws IOException {
        File tmp=new File(target.getParentFile(),target.getName()+".tmp");
        try(FileOutputStream out=new FileOutputStream(tmp)){
            writer.write(out);out.flush();out.getFD().sync();
        }
        Files.move(tmp.toPath(),target.toPath(),StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE);
    }
}
