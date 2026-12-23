package com.sidnamo.aiagent;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.zip.CRC32;

/**
 * 1.0.21 disk experience store for the 64x64 conv policy (one per game/layout key, files under
 * fast_v2/&lt;key&gt;/exp next to model.bin/replay.bin, which are unchanged).
 *
 * Transitions are fixed-size records ({@link ExperienceRules#recordBytes}) appended to ~64MB segment
 * files, normal ones to n_*.seg and important ones (death, score change) to i_*.seg. RAM holds only the
 * segment list, a few open file handles and a small write buffer. Appends never block the caller: they
 * are buffered and written on one shared background thread, which also enforces the global capacity by
 * deleting whole segments (old normal first, important keep a reserve) without touching any model.
 * Samples are read at random from disk on the training thread. A record that fails its CRC drops its
 * segment only.
 */
final class ExperienceStore implements ConvPolicy.ExperienceSource {
    static final String DIR="exp", PREF_GB="experience_limit_gb";
    private static final int MAGIC=0x45585031, PENDING=48, READERS=12;
    private static final ExecutorService IO=Executors.newSingleThreadExecutor(r->{Thread t=new Thread(r,"experience-io");t.setDaemon(true);t.setPriority(Thread.MIN_PRIORITY);return t;});

    // ---- global capacity (all games share it) ----
    private static volatile File root;
    private static volatile long limit=ExperienceRules.bytesOf(ExperienceRules.DEFAULT_GB);
    private static volatile long effective=limit;
    private static long used,records,important;
    private static boolean scanned;
    private static long usableAt,usable=Long.MAX_VALUE;
    private static volatile ExperienceStore active;
    /** Test hook: free space to assume instead of asking the file system (negative: ask). */
    static volatile long usableOverride=-1;

    /** Sets where stores live (filesDir/fast_v2) and the capacity; rescans and shrinks in the background. */
    static void configure(File filesDir,int gb){configure(new File(filesDir,FastModelStore.ROOT),ExperienceRules.bytesOf(gb),IO);}
    static void configure(File fastRoot,long limitBytes,java.util.concurrent.Executor io){
        root=fastRoot;limit=Math.max(0,limitBytes);
        io.execute(()->{usableAt=0;trim();});
    }
    static long limit(){return limit;}
    /** Board text: "3.2GB / 10GB · 12만 개 (중요 4천)". */
    static String usageText(){
        synchronized(ExperienceStore.class){
            if(!scanned)return "확인 중 · 최대 "+ExperienceRules.gb(limit);
            return ExperienceRules.status(used,limit,effective,records,important);
        }
    }
    record Usage(long used,long limit,long effective,long records,long important){}
    static synchronized Usage usage(){return new Usage(used,limit,effective,records,important);}
    /** Waits until earlier background work finished (tests, shutdown). */
    static void drain(){
        try{IO.submit(()->{}).get(30,TimeUnit.SECONDS);}catch(Exception ignored){}
    }

    // ---- instance ----
    private static final class Seg {
        final File file;final boolean important;final long age;int count;
        Seg(File file,boolean important,long age,int count){this.file=file;this.important=important;this.age=age;this.count=count;}
    }
    private final File dir;
    final int extras;
    private final int record, perSegment;
    private final java.util.concurrent.Executor io;
    private final ArrayList<Seg> normal=new ArrayList<>(), imp=new ArrayList<>();
    private final ArrayDeque<byte[]> pending=new ArrayDeque<>();
    private boolean drainQueued, ready;
    /** volatile: close() runs on the main thread and must not wait for a disk read in sample(). */
    private volatile boolean closed, discarded;
    private long lastAge;
    private int dropped;
    private RandomAccessFile writeNormal, writeImportant;
    private Seg openNormal, openImportant;
    private final LinkedHashMap<Seg,RandomAccessFile> readers=new LinkedHashMap<>(16,.75f,true){
        @Override protected boolean removeEldestEntry(Map.Entry<Seg,RandomAccessFile> e){
            if(size()<=READERS)return false;
            close(e.getValue());return true;
        }
    };

    ExperienceStore(File keyDir,int extras){this(keyDir,extras,ExperienceRules.segmentRecords(extras),IO);}
    ExperienceStore(File keyDir,int extras,int perSegment,java.util.concurrent.Executor io){
        this.dir=new File(keyDir,DIR);this.extras=extras;this.io=io;
        record=ExperienceRules.recordBytes(extras);this.perSegment=Math.max(1,perSegment);
    }
    File dir(){return dir;}
    /** Reads the segment list in the background; seed (e.g. the old replay.bin sample) is written when the store is empty. */
    void open(List<ConvPolicy.Transition> seed){
        active=this;
        io.execute(()->{
            load();
            if(seed!=null&&size()==0)for(var t:seed){byte[] b=encode(t,extras,nextAge());if(b!=null)write(b);}
            trim();
        });
    }
    /** Flushes buffered records in the background and stops accepting new ones. */
    void close(){
        closed=true;
        if(active==this)active=null;
        io.execute(()->{flush();synchronized(this){close(writeNormal);close(writeImportant);writeNormal=writeImportant=null;openNormal=openImportant=null;
            for(var r:readers.values())close(r);readers.clear();}});
    }
    /** 1.0.24 learning reset: drops buffered records and closes the files without writing anything more. */
    void discard(){
        synchronized(this){closed=discarded=true;pending.clear();}
        if(active==this)active=null;
        io.execute(()->{synchronized(this){close(writeNormal);close(writeImportant);writeNormal=writeImportant=null;openNormal=openImportant=null;
            for(var r:readers.values())close(r);readers.clear();normal.clear();imp.clear();}});
    }
    /** Recounts the global usage after files were removed outside the stores (background). */
    static void rescan(){IO.execute(()->{usableAt=0;trim();});}
    synchronized boolean ready(){return ready;}
    synchronized long size(){return total(normal)+total(imp);}
    @Override public synchronized long normalCount(){return total(normal);}
    @Override public synchronized long importantCount(){return total(imp);}
    synchronized int dropped(){return dropped;}
    private static long total(List<Seg> list){long n=0;for(var s:list)n+=s.count;return n;}

    @Override public void append(ConvPolicy.Transition t){
        byte[] b=encode(t,extras,nextAge());
        if(b==null)return;
        boolean schedule;
        synchronized(this){
            if(closed)return;
            if(pending.size()>=PENDING){pending.removeFirst();dropped++;} // never slow the training loop
            pending.addLast(b);
            schedule=!drainQueued;drainQueued=true;
        }
        if(schedule)try{io.execute(this::flushAndTrim);}catch(java.util.concurrent.RejectedExecutionException e){synchronized(this){drainQueued=false;}}
    }
    private synchronized long nextAge(){lastAge=Math.max(lastAge+1,System.currentTimeMillis()*1000);return lastAge;}
    private void flushAndTrim(){
        if(flush()>0&&overLimit())trim();
    }
    private int flush(){
        int n=0;
        while(true){
            byte[] b;
            synchronized(this){b=pending.pollFirst();if(b==null){drainQueued=false;return n;}}
            if(write(b))n++;
        }
    }
    private boolean write(byte[] b){
        boolean isImportant=(b[17]&2)!=0;
        try{
            Seg seg;RandomAccessFile out;
            synchronized(this){
                if(discarded)return false;
                if(!ready)load();
                seg=isImportant?openImportant:openNormal;out=isImportant?writeImportant:writeNormal;
                if(seg==null||out==null||seg.count>=perSegment||!seg.file.exists()){
                    close(out);
                    if(!dir.isDirectory()&&!dir.mkdirs())return false;
                    long age=nextAge();
                    seg=new Seg(new File(dir,(isImportant?"i_":"n_")+Long.toHexString(age)+".seg"),isImportant,age,0);
                    out=new RandomAccessFile(seg.file,"rw");out.setLength(0);
                    (isImportant?imp:normal).add(seg);
                    if(isImportant){openImportant=seg;writeImportant=out;}else{openNormal=seg;writeNormal=out;}
                }
            }
            out.seek((long)seg.count*record);out.write(b);
            synchronized(this){seg.count++;}
            synchronized(ExperienceStore.class){used+=record;records++;if(isImportant)important++;}
            return true;
        }catch(IOException e){
            synchronized(this){
                if(isImportant){close(writeImportant);writeImportant=null;openImportant=null;}else{close(writeNormal);writeNormal=null;openNormal=null;}
            }
            return false;
        }
    }
    /** Builds the segment list: whole records only; a segment whose first record is not ours is dropped. */
    private synchronized void load(){
        if(ready)return;
        ready=true;
        File[] files=dir.listFiles();
        if(files==null)return;
        java.util.Arrays.sort(files);
        for(File f:files){
            var meta=parse(f.getName());
            if(meta==null)continue;
            long len=f.length();int count=(int)Math.min(perSegment,len/record);
            boolean ok=count>0;
            if(ok)try(RandomAccessFile in=new RandomAccessFile(f,"rw")){
                if(len!=(long)count*record)in.setLength((long)count*record); // cut a torn tail
                in.seek(0);ok=in.readInt()==MAGIC;
            }catch(IOException e){ok=false;}
            if(!ok){f.delete();continue;}
            (meta.important()?imp:normal).add(new Seg(f,meta.important(),meta.age(),count));
            lastAge=Math.max(lastAge,meta.age());
        }
    }
    record Name(boolean important,long age){}
    static Name parse(String name){
        if(name==null||name.length()<7||!name.endsWith(".seg")||name.charAt(1)!='_')return null;
        char k=name.charAt(0);
        if(k!='n'&&k!='i')return null;
        try{return new Name(k=='i',Long.parseLong(name.substring(2,name.length()-4),16));}catch(NumberFormatException e){return null;}
    }

    /**
     * One random stored experience, or null (empty, or the record was damaged: its segment is then
     * deleted and the rest stays usable). Runs on the training thread.
     */
    @Override public synchronized ConvPolicy.Transition sample(Random rng,boolean wantImportant){
        var list=wantImportant?imp:normal;
        long n=total(list);
        if(n<=0)return null;
        long pick=(long)(rng.nextDouble()*n);
        Seg seg=null;int index=0;
        for(var s:list){if(pick<s.count){seg=s;index=(int)pick;break;}pick-=s.count;}
        if(seg==null)return null;
        byte[] b=new byte[record];
        try{
            RandomAccessFile in=readers.get(seg);
            if(in==null){in=new RandomAccessFile(seg.file,"r");readers.put(seg,in);}
            in.seek((long)index*record);in.readFully(b);
        }catch(IOException e){
            if(!seg.file.exists()){forget(seg);return null;}
            drop(seg);return null;
        }
        var t=decode(b,extras);
        if(t==null)drop(seg);
        return t;
    }
    private void drop(Seg seg){
        forget(seg);seg.file.delete();
        synchronized(ExperienceStore.class){used-=(long)seg.count*record;records-=seg.count;if(seg.important)important-=seg.count;}
    }
    /** Removes a segment from the index (it was deleted or is being deleted). */
    private synchronized void forget(Seg seg){
        normal.remove(seg);imp.remove(seg);
        close(readers.remove(seg));
        if(seg==openNormal){close(writeNormal);writeNormal=null;openNormal=null;}
        if(seg==openImportant){close(writeImportant);writeImportant=null;openImportant=null;}
    }
    private synchronized void forget(File f){
        for(var list:List.of(normal,imp))for(var s:new ArrayList<>(list))if(s.file.equals(f))forget(s);
    }
    private static void close(java.io.Closeable c){if(c!=null)try{c.close();}catch(IOException ignored){}}

    // ---- capacity ----
    private static boolean overLimit(){
        synchronized(ExperienceStore.class){return used>effectiveNow();}
    }
    private static long effectiveNow(){
        File r=root;
        long now=System.currentTimeMillis();
        if(r!=null&&now-usableAt>5000){usableAt=now;File probe=r.isDirectory()?r:r.getParentFile();usable=probe==null?Long.MAX_VALUE:probe.getUsableSpace();}
        if(usableOverride>=0)usable=usableOverride;
        effective=ExperienceRules.effectiveLimit(limit,used,usable);
        return effective;
    }
    /** Rescans every store under the root and deletes segments until the total fits (background thread). */
    static void trim(){
        File r=root;
        if(r==null)return;
        var all=new ArrayList<ExperienceRules.Segment>();var files=new java.util.HashMap<String,File>();
        long u=0,n=0,i=0;
        File[] keys=r.listFiles();
        if(keys!=null)for(File k:keys){
            File[] segs=new File(k,DIR).listFiles();
            if(segs==null)continue;
            for(File f:segs){
                var meta=parse(f.getName());if(meta==null)continue;
                long len=f.length();String id=f.getAbsolutePath();
                all.add(new ExperienceRules.Segment(id,meta.important(),len,meta.age()));files.put(id,f);
                long c=len/ExperienceRules.recordBytes(FineEncoder.EXTRAS);u+=len;n+=c;if(meta.important())i+=c;
            }
        }
        long lim;
        synchronized(ExperienceStore.class){used=u;usableAt=0;lim=effectiveNow();}
        for(var s:ExperienceRules.evict(all,lim)){
            File f=files.get(s.name());
            var a=active;if(a!=null)a.forget(f);
            if(f.delete()||!f.exists()){
                long c=s.bytes()/ExperienceRules.recordBytes(FineEncoder.EXTRAS);
                u-=s.bytes();n-=c;if(s.important())i-=c;
            }
        }
        synchronized(ExperienceStore.class){used=u;records=n;important=i;scanned=true;effectiveNow();}
    }

    // ---- record codec ----
    static int recordBytes(int extras){return ExperienceRules.recordBytes(extras);}
    /** Fixed-size record with a CRC over everything after it; null for an input this store cannot hold. */
    static byte[] encode(ConvPolicy.Transition t,int extras,long age){
        if(t==null||t.state()==null||t.next()==null||t.state().extras().length!=extras||t.next().extras().length!=extras)return null;
        if(t.action()<0||t.action()>=ConvPolicy.ACTIONS||t.action()>255)return null;
        ByteBuffer b=ByteBuffer.allocate(recordBytes(extras));
        int flags=(t.terminal()?1:0)|(ExperienceRules.important(t.reward(),t.terminal())?2:0)
            |(t.state().previous()!=null?4:0)|(t.next().previous()!=null?8:0);
        b.putInt(MAGIC).putInt(0).putLong(age);
        b.put((byte)t.action()).put((byte)flags).put((byte)extras).put((byte)0);
        b.putInt(t.mask()).putFloat(t.reward()).putFloat(t.discount());
        for(float e:t.state().extras())b.put((byte)Math.round(127*Math.max(-1,Math.min(1,e))));
        for(float e:t.next().extras())b.put((byte)Math.round(127*Math.max(-1,Math.min(1,e))));
        for(var f:new FineEncoder.Frame[]{t.state().current(),t.state().previous(),t.next().current(),t.next().previous()}){
            if(f==null)b.position(b.position()+ExperienceRules.FRAME_BYTES);
            else b.put(f.lum()).put(f.rb()).put(f.gm());
        }
        byte[] out=b.array();
        CRC32 crc=new CRC32();crc.update(out,8,out.length-8);
        ByteBuffer.wrap(out).putInt(4,(int)crc.getValue());
        return out;
    }
    static boolean isImportant(byte[] record){return record!=null&&record.length>17&&(record[17]&2)!=0;}
    /** Null when the record is damaged or foreign. */
    static ConvPolicy.Transition decode(byte[] r,int extras){
        if(r==null||r.length!=recordBytes(extras))return null;
        ByteBuffer b=ByteBuffer.wrap(r);
        if(b.getInt()!=MAGIC)return null;
        int stored=b.getInt();
        CRC32 crc=new CRC32();crc.update(r,8,r.length-8);
        if(stored!=(int)crc.getValue())return null;
        b.getLong();
        int action=b.get()&255,flags=b.get()&255,ex=b.get()&255;b.get();
        int mask=b.getInt();float reward=b.getFloat(),discount=b.getFloat();
        if(ex!=extras||action>=ConvPolicy.ACTIONS||mask<0||mask>=(1<<ConvPolicy.ACTIONS)||!Float.isFinite(reward)||Math.abs(reward)>5
            ||!Float.isFinite(discount)||discount<0||discount>1)return null;
        float[] se=new float[extras],ne=new float[extras];
        for(int i=0;i<extras;i++)se[i]=Math.max(-1f,b.get()/127f);
        for(int i=0;i<extras;i++)ne[i]=Math.max(-1f,b.get()/127f);
        FineEncoder.Frame[] fr=new FineEncoder.Frame[4];
        for(int k=0;k<4;k++){
            byte[] l=new byte[FineEncoder.PIXELS],rb=new byte[FineEncoder.PIXELS],gm=new byte[FineEncoder.PIXELS];
            b.get(l);b.get(rb);b.get(gm);fr[k]=new FineEncoder.Frame(l,rb,gm);
        }
        var state=new FineEncoder.Input(fr[0],(flags&4)!=0?fr[1]:null,se);
        var next=new FineEncoder.Input(fr[2],(flags&8)!=0?fr[3]:null,ne);
        return new ConvPolicy.Transition(state,action,reward,next,(flags&1)!=0,mask,discount);
    }
}
