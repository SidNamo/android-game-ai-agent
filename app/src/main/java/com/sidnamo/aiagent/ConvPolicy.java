package com.sidnamo.aiagent;

import java.io.*;
import java.util.IdentityHashMap;
import java.util.ArrayList;
import java.util.Random;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.InflaterInputStream;

/**
 * Small convolutional DQN for the 64x64 screen-share input. Convolutions share weights across
 * positions, so a car or log is the same feature anywhere on screen; the final dense layer keeps
 * where it is. No pretrained weights. Used by both lanes since 1.0.13 (separate namespaces).
 *
 * 4x64x64 -> conv4x4/2 (8) -> 32x32 -> conv4x4/2 (16) -> 16x16 -> conv3x3/2 (16) -> 8x8
 * -> flatten 1024 + extras -> dense 64 -> 30 action values.
 *
 * 1.0.13: the number of scalar extras is per instance. The screen-share lane keeps
 * {@link FineEncoder#EXTRAS} (8, file format unchanged); the screenshot lane adds region tracks and
 * optional semantic roles ({@link VisualEncoder#EXTRAS}).
 */
final class ConvPolicy {
    static final int ACTIONS=NeuralPolicy.ACTIONS;
    static final int C0=FineEncoder.CHANNELS, S0=FineEncoder.SIDE;
    static final int C1=8, S1=32, K1=4, C2=16, S2=16, K2=4, C3=16, S3=8, K3=3, HIDDEN=64;
    static final int FLAT=C3*S3*S3, DENSE_IN=FLAT+FineEncoder.EXTRAS;
    private static final int W1=0, B1=W1+C1*C0*K1*K1, W2=B1+C1, B2=W2+C2*C1*K2*K2, W3=B2+C2, B3=W3+C3*C2*K3*K3, W4=B3+C3;
    /** Parameter count with the default {@link FineEncoder#EXTRAS}. */
    static final int SIZE=size(FineEncoder.EXTRAS);
    static int size(int extras){int dense=FLAT+extras;return W4+HIDDEN*dense+HIDDEN+ACTIONS*HIDDEN+ACTIONS;}
    final int extras, denseIn, size;
    private final int B4, W5, B5;
    static final int CAPACITY=384, PERSISTED=64, BATCH=4, TARGET_SYNC=50;
    private static final int MODEL_MAGIC=0x434e5631, REPLAY_MAGIC=0x52504c31, FORMAT=1;
    private static final float LR=3e-4f, BETA1=.9f, BETA2=.999f, EPS=1e-8f, CLIP_NORM=10f, LIMIT=64f;

    private final Random rng;
    private final float[] w, target, m, v;
    private final Transition[] replay=new Transition[CAPACITY];
    private int count, cursor;
    private long updates, adamSteps;
    /**
     * 1.0.23 experiences per update (newest + replay), set by the fast lane from the app setting
     * ({@link TrainingBatch}); not part of the model file. The gradient is the batch mean, so a larger
     * batch lowers noise without making one update larger. Default {@link #BATCH} (base lane, benchmarks).
     */
    private int batch=BATCH;
    private long lastUpdateNanos=-1;
    private double lastGradNorm=Double.NaN;
    void batch(int size){batch=Math.max(1,Math.min(TrainingBatch.OPTIONS[TrainingBatch.OPTIONS.length-1],size));}
    int batch(){return batch;}
    /** Wall time of the last TD update (forward/backward of the whole batch plus disk reads), or -1. */
    long lastUpdateMs(){return lastUpdateNanos<0?-1:Math.round(lastUpdateNanos/1e6);}
    /** L2 norm of the last (batch-mean, pre-clip) gradient; test hook. */
    double lastGradNorm(){return lastGradNorm;}
    record Transition(FineEncoder.Input state,int action,float reward,FineEncoder.Input next,boolean terminal,int mask,float discount){}
    /**
     * 1.0.21 long-term experience on disk ({@link ExperienceStore}). append must not block; sample may
     * read from disk (training thread only) and returns null when nothing usable is there.
     */
    interface ExperienceSource {
        void append(Transition t);
        Transition sample(Random rng,boolean important);
        long normalCount();
        long importantCount();
    }
    /** Not part of the model file; shared by training copies. */
    private ExperienceSource disk;
    void attach(ExperienceSource source){disk=source;}
    ExperienceSource experience(){return disk;}
    /** The RAM replay, oldest first (seeds a new disk store from an old replay.bin). */
    java.util.List<Transition> replayTransitions(){
        var out=new ArrayList<Transition>();
        for(int i=0;i<count;i++)out.add(replay[(cursor-count+i+CAPACITY)%CAPACITY]);
        return out;
    }

    ConvPolicy(Random rng){this(rng,FineEncoder.EXTRAS);}
    ConvPolicy(Random rng,int extras){
        this(rng,extras,true);
        init(W1,C1*C0*K1*K1,C0*K1*K1);init(W2,C2*C1*K2*K2,C1*K2*K2);init(W3,C3*C2*K3*K3,C2*K3*K3);
        init(W4,HIDDEN*denseIn,denseIn);init(W5,ACTIONS*HIDDEN,HIDDEN);
        for(int i=W5;i<B5;i++)w[i]*=.1f;
        System.arraycopy(w,0,target,0,size);
    }
    private void init(int offset,int n,int fanIn){
        float scale=(float)Math.sqrt(2.0/fanIn);
        for(int i=0;i<n;i++)w[offset+i]=(float)(rng.nextGaussian()*scale);
    }
    long updates(){return updates;}
    int replayCount(){return count;}
    ConvPolicy copyForTraining(long seed){
        ConvPolicy c=new ConvPolicy(new Random(seed),extras,true);
        System.arraycopy(w,0,c.w,0,size);System.arraycopy(target,0,c.target,0,size);
        System.arraycopy(m,0,c.m,0,size);System.arraycopy(v,0,c.v,0,size);
        System.arraycopy(replay,0,c.replay,0,CAPACITY);
        c.count=count;c.cursor=cursor;c.updates=updates;c.adamSteps=adamSteps;c.disk=disk;
        c.batch=batch;c.lastUpdateNanos=lastUpdateNanos;return c;
    }
    private ConvPolicy(Random rng,int extras,boolean empty){
        if(extras<1||extras>256)throw new IllegalArgumentException("extras");
        this.rng=rng;this.extras=extras;denseIn=FLAT+extras;
        B4=W4+HIDDEN*denseIn;W5=B4+HIDDEN;B5=W5+ACTIONS*HIDDEN;size=B5+ACTIONS;
        w=new float[size];target=new float[size];m=new float[size];v=new float[size];
    }

    // ---- forward / backward ----
    private static final class Pass {
        float[] x,a1,a2,a3,dense,h,q;
    }
    private static int lo(int k,int stride,int pad){int v=pad-k;return v<=0?0:(v+stride-1)/stride;}
    private static int hi(int k,int stride,int pad,int si,int so){return Math.min(so-1,Math.floorDiv(si-1+pad-k,stride));}
    /** Weight-stationary loops with precomputed valid ranges (no per-tap bounds checks). Applies ReLU. */
    private static void conv(float[] w,int wo,int bo,float[] in,int ci,int si,float[] out,int co,int so,int k,int stride,int pad){
        int plane=so*so;
        for(int o=0;o<co;o++){
            java.util.Arrays.fill(out,o*plane,(o+1)*plane,w[bo+o]);
            for(int c=0;c<ci;c++){
                int ib=c*si*si,wb=wo+((o*ci+c)*k)*k;
                for(int ky=0;ky<k;ky++){
                    int y0=lo(ky,stride,pad),y1=hi(ky,stride,pad,si,so);
                    for(int kx=0;kx<k;kx++){
                        float wv=w[wb+ky*k+kx];if(wv==0)continue;
                        int x0=lo(kx,stride,pad),x1=hi(kx,stride,pad,si,so);
                        for(int y=y0;y<=y1;y++){
                            int rowIn=ib+(y*stride-pad+ky)*si-pad+kx,rowOut=o*plane+y*so;
                            for(int x=x0;x<=x1;x++)out[rowOut+x]+=wv*in[rowIn+x*stride];
                        }
                    }
                }
            }
        }
        for(int i=0;i<co*plane;i++)if(out[i]<0)out[i]=0;
    }
    /** dOut must already be masked by the ReLU derivative. dIn may be null for the input layer. */
    private static void convBack(float[] w,int wo,int bo,float[] g,float[] in,int ci,int si,float[] dOut,int co,int so,int k,int stride,int pad,float[] dIn){
        int plane=so*so;
        for(int o=0;o<co;o++){
            float bias=0;boolean any=false;
            for(int i=o*plane;i<(o+1)*plane;i++){bias+=dOut[i];any|=dOut[i]!=0;}
            if(!any)continue;
            g[bo+o]+=bias;
            for(int c=0;c<ci;c++){
                int ib=c*si*si,wb=wo+((o*ci+c)*k)*k;
                for(int ky=0;ky<k;ky++){
                    int y0=lo(ky,stride,pad),y1=hi(ky,stride,pad,si,so);
                    for(int kx=0;kx<k;kx++){
                        int x0=lo(kx,stride,pad),x1=hi(kx,stride,pad,si,so),wi=wb+ky*k+kx;
                        float wv=w[wi],acc=0;
                        for(int y=y0;y<=y1;y++){
                            int rowIn=ib+(y*stride-pad+ky)*si-pad+kx,rowOut=o*plane+y*so;
                            if(dIn==null)for(int x=x0;x<=x1;x++)acc+=dOut[rowOut+x]*in[rowIn+x*stride];
                            else for(int x=x0;x<=x1;x++){float d=dOut[rowOut+x];acc+=d*in[rowIn+x*stride];dIn[rowIn+x*stride]+=d*wv;}
                        }
                        g[wi]+=acc;
                    }
                }
            }
        }
    }
    private Pass forward(float[] w,FineEncoder.Input in){
        Pass p=new Pass();
        p.x=FineEncoder.tensor(in);
        p.a1=new float[C1*S1*S1];conv(w,W1,B1,p.x,C0,S0,p.a1,C1,S1,K1,2,1);
        p.a2=new float[C2*S2*S2];conv(w,W2,B2,p.a1,C1,S1,p.a2,C2,S2,K2,2,1);
        p.a3=new float[C3*S3*S3];conv(w,W3,B3,p.a2,C2,S2,p.a3,C3,S3,K3,2,1);
        p.dense=new float[denseIn];System.arraycopy(p.a3,0,p.dense,0,FLAT);
        for(int i=0;i<extras;i++)p.dense[FLAT+i]=in.extras()[i];
        p.h=new float[HIDDEN];
        for(int j=0;j<HIDDEN;j++){
            float z=w[B4+j];int r=W4+j*denseIn;
            for(int i=0;i<denseIn;i++)z+=w[r+i]*p.dense[i];
            p.h[j]=z>0?z:0;
        }
        p.q=new float[ACTIONS];
        for(int a=0;a<ACTIONS;a++){
            float z=w[B5+a];int r=W5+a*HIDDEN;
            for(int j=0;j<HIDDEN;j++)z+=w[r+j]*p.h[j];
            p.q[a]=z;
        }
        return p;
    }
    /** Accumulate gradient of 0.5*(q[action]-y)^2 (dq already Huber-clipped). */
    private void backward(float[] w,Pass p,int action,float dq,float[] g){
        float[] dh=new float[HIDDEN];
        int r5=W5+action*HIDDEN;
        g[B5+action]+=dq;
        for(int j=0;j<HIDDEN;j++){g[r5+j]+=dq*p.h[j];dh[j]=p.h[j]>0?dq*w[r5+j]:0;}
        float[] dDense=new float[FLAT];
        for(int j=0;j<HIDDEN;j++){
            float d=dh[j];if(d==0)continue;
            g[B4+j]+=d;int r=W4+j*denseIn;
            for(int i=0;i<denseIn;i++)g[r+i]+=d*p.dense[i];
            for(int i=0;i<FLAT;i++)dDense[i]+=d*w[r+i];
        }
        for(int i=0;i<FLAT;i++)if(p.a3[i]<=0)dDense[i]=0;
        float[] d2=new float[C2*S2*S2];
        convBack(w,W3,B3,g,p.a2,C2,S2,dDense,C3,S3,K3,2,1,d2);
        for(int i=0;i<d2.length;i++)if(p.a2[i]<=0)d2[i]=0;
        float[] d1=new float[C1*S1*S1];
        convBack(w,W2,B2,g,p.a1,C1,S1,d2,C2,S2,K2,2,1,d1);
        for(int i=0;i<d1.length;i++)if(p.a1[i]<=0)d1[i]=0;
        convBack(w,W1,B1,g,p.x,C0,S0,d1,C1,S1,K1,2,1,null);
    }
    float[] values(FineEncoder.Input s){return forward(w,s).q.clone();}
    /** Test hooks: layer offsets, d q[action] / d weights, and q under a perturbed weight. */
    int[] layerOffsets(){return new int[]{W1,B1,W2,B2,W3,B3,W4,B4,W5,B5};}
    float[] gradient(FineEncoder.Input s,int action){float[] g=new float[size];backward(w,forward(w,s),action,1f,g);return g;}
    float perturbed(FineEncoder.Input s,int action,int index,float delta){
        float[] copy=w.clone();copy[index]+=delta;return forward(copy,s).q[action];
    }
    private static int greedy(float[] q,int mask,Random rng){
        int best=0,ties=0;float max=-Float.MAX_VALUE;
        for(int a=0;a<ACTIONS;a++)if((mask&(1<<a))!=0){
            if(q[a]>max){max=q[a];best=a;ties=1;}
            else if(q[a]==max&&rng.nextInt(++ties)==0)best=a;
        }
        return best;
    }
    int choose(FineEncoder.Input s,int mask,boolean explore){
        if(mask==0||s==null)return 0;
        if(explore&&rng.nextDouble()<Math.max(.08,.7/(1.0+updates/500.0))){
            int n=rng.nextInt(Integer.bitCount(mask));
            for(int a=0;a<ACTIONS;a++)if((mask&(1<<a))!=0&&n--==0)return a;
        }
        return greedy(forward(w,s).q,mask,rng);
    }
    private static boolean validMask(int mask){return mask>=0&&mask<(1<<ACTIONS);}
    private boolean validInput(FineEncoder.Input s){
        if(s==null||s.extras().length!=extras)return false;
        for(float e:s.extras())if(!Float.isFinite(e)||e<-1||e>1)return false;
        return true;
    }
    void learnDiscounted(FineEncoder.Input state,int action,double reward,FineEncoder.Input next,boolean terminal,int mask,float discount){
        if(!validInput(state)||!validInput(next)||!validMask(mask)||action<0||action>=ACTIONS||!Double.isFinite(reward)||
            !Float.isFinite(discount)||discount<0||discount>1)return;
        long started=System.nanoTime();
        Transition t=new Transition(state,action,(float)Math.max(-5,Math.min(5,reward)),next,terminal,mask,discount);
        replay[cursor]=t;cursor=(cursor+1)%CAPACITY;count=Math.min(count+1,CAPACITY);
        float[] g=new float[size];
        int n=1;accumulate(t,g);
        ExperienceSource d=disk;
        long stored=0,important=0;
        if(d!=null){d.append(t);stored=d.normalCount();important=d.importantCount();}
        if(stored+important==0){
            for(int i=1;i<batch&&count>1;i++){accumulate(replay[rng.nextInt(count)],g);n++;}
        }else{
            // 1.0.21 mix: recent (RAM) + old (disk) + important (death / score change, disk); 1.0.23 size from the setting.
            int[] plan=ExperienceRules.batch(ExperienceRules.slots(batch),count,stored,important);
            for(int i=0;i<plan[0]&&count>1;i++){accumulate(replay[rng.nextInt(count)],g);n++;}
            for(int k=1;k<=2;k++)for(int i=0;i<plan[k];i++){
                Transition s=null;
                try{s=d.sample(rng,k==2);}catch(RuntimeException ignored){}
                if(s!=null&&s.state().extras().length==extras&&s.next().extras().length==extras){accumulate(s,g);n++;}
            }
        }
        step(g,n);
        updates++;
        if(updates%TARGET_SYNC==0)System.arraycopy(w,0,target,0,size);
        lastUpdateNanos=System.nanoTime()-started;
    }
    /** Test hook: one update on exactly these transitions (mean gradient, same clip and Adam step). */
    void trainOn(java.util.List<Transition> items){
        if(items.isEmpty())return;
        float[] g=new float[size];
        for(var t:items)accumulate(t,g);
        step(g,items.size());
    }
    private void accumulate(Transition t,float[] g){
        Pass p=forward(w,t.state());
        float future=0;
        if(!t.terminal()&&t.mask()!=0){
            float[] q=forward(target,t.next()).q;
            future=-Float.MAX_VALUE;
            for(int a=0;a<ACTIONS;a++)if((t.mask()&(1<<a))!=0)future=Math.max(future,q[a]);
        }
        float dq=p.q[t.action()]-(t.reward()+t.discount()*future);
        dq=Math.max(-1,Math.min(1,dq));
        backward(w,p,t.action(),dq,g);
    }
    private void step(float[] g,int n){
        double norm=0;
        for(int i=0;i<size;i++){g[i]/=n;norm+=g[i]*g[i];}
        norm=Math.sqrt(norm);
        lastGradNorm=norm;
        if(!Double.isFinite(norm))return;
        float scale=norm>CLIP_NORM?(float)(CLIP_NORM/norm):1f;
        adamSteps++;
        float c1=(float)(1-Math.pow(BETA1,adamSteps)),c2=(float)(1-Math.pow(BETA2,adamSteps));
        for(int i=0;i<size;i++){
            float gi=g[i]*scale;
            m[i]=BETA1*m[i]+(1-BETA1)*gi;
            v[i]=BETA2*v[i]+(1-BETA2)*gi*gi;
            float next=w[i]-LR*(m[i]/c1)/((float)Math.sqrt(v[i]/c2)+EPS);
            w[i]=Math.max(-LIMIT,Math.min(LIMIT,next));
        }
    }
    /** Bounded large-margin preference on the action head; never an invented environment reward. */
    boolean learnDemonstration(FineEncoder.Input state,int action,int beforeMask){return demonstrate(state,action,beforeMask,true);}
    /** Human action with an observed reward: a normal TD update, plus a demonstration nudge when not negative. */
    boolean learnHuman(FineEncoder.Input state,int action,double reward,FineEncoder.Input next,boolean terminal,int beforeMask,int nextMask){
        learnDiscounted(state,action,reward,next,terminal,nextMask,.95f);
        return reward>=0&&demonstrate(state,action,beforeMask,false);
    }
    private boolean demonstrate(FineEncoder.Input state,int action,int beforeMask,boolean countUpdate){
        if(!validInput(state)||!validMask(beforeMask)||action<0||action>=ACTIONS||(beforeMask&(1<<action))==0)return false;
        int alternatives=beforeMask&~(1<<action);
        if(alternatives==0)return false;
        Pass p=forward(w,state);
        int other=greedy(p.q,alternatives,rng);
        if(p.q[action]>=p.q[other]+.25f)return false;
        int chosen=W5+action*HIDDEN,rival=W5+other*HIDDEN;
        float hn=1e-3f;for(float h:p.h)hn+=h*h;
        float rate=Math.min(.05f,.01f/hn);
        for(int j=0;j<HIDDEN;j++){
            w[chosen+j]=Math.max(-LIMIT,Math.min(LIMIT,w[chosen+j]+rate*p.h[j]));
            w[rival+j]=Math.max(-LIMIT,Math.min(LIMIT,w[rival+j]-rate*p.h[j]));
        }
        w[B5+action]+=.002f;w[B5+other]-=.002f;
        if(!countUpdate)return true;
        updates++;
        if(updates%TARGET_SYNC==0)System.arraycopy(w,0,target,0,size);
        return true;
    }

    // ---- persistence (files, not preferences) ----
    void writeModel(OutputStream raw) throws IOException {
        DataOutputStream out=new DataOutputStream(new BufferedOutputStream(raw));
        out.writeInt(MODEL_MAGIC);out.writeInt(FORMAT);out.writeInt(size);out.writeLong(updates);
        for(float f:w)out.writeFloat(f);
        out.flush();
    }
    /** Returns null for a foreign, truncated or out-of-range file; callers then start fresh. */
    static ConvPolicy readModel(InputStream raw,Random rng) throws IOException {return readModel(raw,rng,FineEncoder.EXTRAS);}
    static ConvPolicy readModel(InputStream raw,Random rng,int extras) throws IOException {
        DataInputStream in=new DataInputStream(new BufferedInputStream(raw));
        int size=size(extras);
        if(in.readInt()!=MODEL_MAGIC||in.readInt()!=FORMAT||in.readInt()!=size)return null;
        long n=in.readLong();if(n<0)return null;
        ConvPolicy p=new ConvPolicy(rng,extras,true);
        for(int i=0;i<size;i++){float f=in.readFloat();if(!Float.isFinite(f)||Math.abs(f)>LIMIT)return null;p.w[i]=f;}
        if(in.read()!=-1)return null;
        System.arraycopy(p.w,0,p.target,0,size);p.updates=n;return p;
    }
    static int modelBytes(){return modelBytes(FineEncoder.EXTRAS);}
    static int modelBytes(int extras){return 20+size(extras)*4;}
    /** Last {@value #PERSISTED} transitions, frames stored once as int8/uint8 bytes, deflated. */
    void writeReplay(OutputStream raw) throws IOException {
        int n=Math.min(count,PERSISTED);
        ArrayList<Transition> list=new ArrayList<>();
        for(int i=0;i<n;i++)list.add(replay[(cursor-n+i+CAPACITY)%CAPACITY]);
        IdentityHashMap<FineEncoder.Frame,Integer> ids=new IdentityHashMap<>();ArrayList<FineEncoder.Frame> frames=new ArrayList<>();
        for(var t:list)for(var f:new FineEncoder.Frame[]{t.state().current(),t.state().previous(),t.next().current(),t.next().previous()})
            if(f!=null&&!ids.containsKey(f)){ids.put(f,frames.size());frames.add(f);}
        DeflaterOutputStream z=new DeflaterOutputStream(new BufferedOutputStream(raw));
        DataOutputStream out=new DataOutputStream(z);
        out.writeInt(REPLAY_MAGIC);out.writeInt(FORMAT);out.writeInt(frames.size());out.writeInt(n);
        for(var f:frames){out.write(f.lum());out.write(f.rb());out.write(f.gm());}
        for(var t:list){
            writeInput(out,t.state(),ids);writeInput(out,t.next(),ids);
            out.writeByte(t.action());out.writeFloat(t.reward());out.writeByte(t.terminal()?1:0);out.writeInt(t.mask());out.writeFloat(t.discount());
        }
        out.flush();z.finish();z.flush();
    }
    private static void writeInput(DataOutputStream out,FineEncoder.Input in,IdentityHashMap<FineEncoder.Frame,Integer> ids) throws IOException {
        out.writeShort(ids.get(in.current()));out.writeShort(in.previous()==null?-1:ids.get(in.previous()));
        for(float e:in.extras())out.writeByte(Math.round(127*Math.max(-1,Math.min(1,e))));
    }
    /** Replaces the replay with the stored sample; returns the number loaded (0 on any error). */
    int readReplay(InputStream raw){
        try{
            DataInputStream in=new DataInputStream(new InflaterInputStream(new BufferedInputStream(raw)));
            if(in.readInt()!=REPLAY_MAGIC||in.readInt()!=FORMAT)return 0;
            int frames=in.readInt(),n=in.readInt();
            if(n<0||n>PERSISTED||frames<0||frames>4*PERSISTED)return 0;
            FineEncoder.Frame[] table=new FineEncoder.Frame[frames];
            for(int i=0;i<frames;i++){
                byte[] l=new byte[FineEncoder.PIXELS],r=new byte[FineEncoder.PIXELS],g=new byte[FineEncoder.PIXELS];
                in.readFully(l);in.readFully(r);in.readFully(g);table[i]=new FineEncoder.Frame(l,r,g);
            }
            Transition[] temp=new Transition[n];
            for(int i=0;i<n;i++){
                var s=readInput(in,table,extras);var next=readInput(in,table,extras);
                int a=in.readUnsignedByte();float reward=in.readFloat();int term=in.readUnsignedByte();int mask=in.readInt();float discount=in.readFloat();
                if(s==null||next==null||a>=ACTIONS||!Float.isFinite(reward)||Math.abs(reward)>5||term>1||!validMask(mask)||!Float.isFinite(discount)||discount<0||discount>1)return 0;
                temp[i]=new Transition(s,a,reward,next,term==1,mask,discount);
            }
            if(in.read()!=-1)return 0;
            java.util.Arrays.fill(replay,null);
            System.arraycopy(temp,0,replay,0,n);count=n;cursor=n%CAPACITY;return n;
        }catch(IOException|RuntimeException e){return 0;}
    }
    private static FineEncoder.Input readInput(DataInputStream in,FineEncoder.Frame[] table,int extras) throws IOException {
        int c=in.readShort(),p=in.readShort();
        if(c<0||c>=table.length||p<-1||p>=table.length)return null;
        float[] e=new float[extras];
        for(int i=0;i<e.length;i++)e[i]=Math.max(-1f,in.readByte()/127f);
        return new FineEncoder.Input(table[c],p<0?null:table[p],e);
    }
}
