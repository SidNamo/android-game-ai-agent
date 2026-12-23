package com.sidnamo.aiagent;

/** Bounded exit attempts for a repeatedly observed, non-monetized modal. */
final class ModalRecovery {
    private String screen="",target="";
    private long since,lastAttempt;
    private int frames,attempts,targetFrames;
    void clear(){screen="";target="";since=lastAttempt=0;frames=attempts=targetFrames=0;}
    boolean observe(String signature,long now){
        if(signature==null||signature.isEmpty()){clear();return false;}
        if(!signature.equals(screen)){clear();screen=signature;since=now;}
        frames=Math.min(3,frames+1);
        return frames>=3&&now-since>=3000&&attempts<2&&(attempts==0||now-lastAttempt>=4000);
    }
    boolean confirmTarget(String signature){
        if(signature==null||signature.isEmpty()){target="";targetFrames=0;return false;}
        if(!signature.equals(target)){target=signature;targetFrames=1;return false;}
        targetFrames=Math.min(2,targetFrames+1);return targetFrames>=2;
    }
    void attempted(long now){attempts++;lastAttempt=now;target="";targetFrames=0;}
    int attempts(){return attempts;}
}