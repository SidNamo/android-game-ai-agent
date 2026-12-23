package com.sidnamo.aiagent;

/** Heuristic regression detector; compares batches only for the same initial objective value. */
final class EpisodeReview {
    private static final int BATCH=3;
    private boolean waitingForReset, running, eligible;
    private int start, high, actions;
    private long startFingerprint,referenceFingerprint;
    private boolean referenceFingerprintKnown;
    private int referenceStart=-1, batchCount, badBatches;
    private double batchSum, reference=-1;
    /** Published (never mutated) policy kept as the best-batch checkpoint; persisted by GameStore as a file. */
    private ConvPolicy checkpoint;
    private long restores;
    record Decision(boolean checkpoint,boolean restore){}
    EpisodeReview(){}
    void invalidate(){running=false;eligible=false;waitingForReset=false;}
    void human(){eligible=false;}
    void action(){if(running)actions++;}
    void observe(RewardModel.Observation obs,boolean automatic){observe(obs,automatic,0);}
    void observe(RewardModel.Observation obs,boolean automatic,long fingerprint){
        if(obs.blocked()){invalidate();return;}
        if(obs.terminal())return;
        if(obs.metric()==null){if(running)eligible=false;return;}
        int n=obs.metric().value();
        if(!running&&waitingForReset){
            running=true;eligible=automatic;waitingForReset=false;start=n;high=n;actions=0;startFingerprint=fingerprint;
        }
        if(running){high=Math.max(high,n);eligible&=automatic;}
    }
    Decision terminal(RewardModel.Observation obs,boolean automatic,ConvPolicy weights){
        if(!obs.terminal()||obs.blocked())return new Decision(false,false);
        boolean count=running&&eligible&&automatic&&actions>=3;
        if(count&&obs.metric()!=null)high=Math.max(high,obs.metric().value());
        int initial=start;
        double outcome=Math.max(0,high-start)+(obs.won()?5:0);
        running=false;eligible=false;waitingForReset=true;
        if(!count)return new Decision(false,false);
        if(referenceStart!=initial||!referenceFingerprintKnown||referenceFingerprint!=startFingerprint){
            referenceStart=initial;referenceFingerprint=startFingerprint;referenceFingerprintKnown=true;batchCount=0;batchSum=0;badBatches=0;reference=-1;checkpoint=null;
        }
        batchSum+=outcome;
        if(++batchCount<BATCH)return new Decision(false,false);
        double avg=batchSum/BATCH;
        batchCount=0;batchSum=0;
        if(reference<0||avg>reference){
            reference=avg;checkpoint=weights;badBatches=0;
            return new Decision(true,false);
        }
        if(reference>=2&&avg<reference*.5)badBatches++;else badBatches=0;
        if(badBatches>=2&&checkpoint!=null){
            badBatches=0;restores++;
            return new Decision(false,true);
        }
        return new Decision(false,false);
    }
    ConvPolicy checkpoint(){return checkpoint;}
    /** Restored from the checkpoint file after the store loaded it (only with a known reference). */
    void restoreCheckpoint(ConvPolicy p){if(p!=null&&reference>=0)checkpoint=p;}
    long restores(){return restores;}
    /** Small text for preferences; the checkpoint weights live in a file (1.0.13). */
    String encode(){return "3;"+referenceStart+";"+reference+";"+badBatches+";"+restores+";"+referenceFingerprintKnown+";"+referenceFingerprint;}
    static EpisodeReview decode(String text){
        EpisodeReview r=new EpisodeReview();
        if(text==null||text.length()>256||!text.startsWith("3;"))return r;
        try{
            String[] a=text.split(";",-1);
            if(a.length!=7)return r;
            int initial=Integer.parseInt(a[1]);
            double baseline=Double.parseDouble(a[2]);
            int bad=Integer.parseInt(a[3]);long restored=Long.parseLong(a[4]);
            if(initial<-1||!Double.isFinite(baseline)||baseline<-1||bad<0||bad>1||restored<0)return r;
            if(!a[5].equals("true")&&!a[5].equals("false"))return r;
            r.referenceFingerprintKnown=Boolean.parseBoolean(a[5]);r.referenceFingerprint=Long.parseLong(a[6]);
            r.referenceStart=initial;r.reference=baseline;r.badBatches=bad;r.restores=restored;
        }catch(RuntimeException ignored){}
        return r;
    }
}
