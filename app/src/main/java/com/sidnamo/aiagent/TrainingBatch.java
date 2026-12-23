package com.sidnamo.aiagent;

import java.util.Locale;

/**
 * 1.0.23 pure rules of the fast-lane training batch (experiences per model update): the app-wide
 * setting (default 32; 4/8/16/32/64), the heat reduction (MODERATE and up halves it, never below 4,
 * back to the setting once cooled) and the status text. Changing it never retrains or deletes anything:
 * the next update simply draws a different number of experiences. Unit tested.
 */
final class TrainingBatch {
    static final String PREF="train_batch";
    static final int DEFAULT=32, MIN=4;
    static final int[] OPTIONS={4,8,16,32,64};
    /** PowerManager.THERMAL_STATUS_MODERATE. */
    static final int MODERATE=2;

    private TrainingBatch(){}

    /** The two SharedPreferences calls used here (an in-memory map in tests). */
    interface Prefs{int getInt(String key,int fallback);void putInt(String key,int value);}
    static Prefs of(android.content.SharedPreferences p){
        return new Prefs(){
            @Override public int getInt(String key,int fallback){return p.getInt(key,fallback);}
            @Override public void putInt(String key,int value){p.edit().putInt(key,value).apply();}
        };
    }
    /** The saved setting, {@link #DEFAULT} when never set or invalid. */
    static int load(Prefs p){return normalize(p.getInt(PREF,DEFAULT));}
    /** Saves a valid size (invalid ones become the default) and returns what was saved. */
    static int save(Prefs p,int size){int n=normalize(size);p.putInt(PREF,n);return n;}

    /** A stored value, or the default when it is not one of {@link #OPTIONS} (old/damaged preference). */
    static int normalize(int stored){
        for(int o:OPTIONS)if(o==stored)return o;
        return DEFAULT;
    }
    static int index(int size){
        int n=normalize(size);
        for(int i=0;i<OPTIONS.length;i++)if(OPTIONS[i]==n)return i;
        return 0;
    }
    /** The batch actually used: half of the setting (at least {@link #MIN}) while the device is MODERATE or hotter. */
    static int effective(int chosen,int thermal){
        int c=normalize(chosen);
        return thermal>=MODERATE?Math.max(MIN,c/2):c;
    }
    static boolean reduced(int chosen,int thermal){return effective(chosen,thermal)<normalize(chosen);}
    /** Status-board part of the fast learning row: "배치 32 · 1회 41ms" / "배치 16 (발열 축소, 설정 32) · 1회 30ms". */
    static String label(int chosen,int used,long updateMs){
        String s="배치 "+used;
        if(used<normalize(chosen))s+=" (발열 축소, 설정 "+normalize(chosen)+")";
        return s+" · 1회 "+(updateMs<0?"-":String.format(Locale.ROOT,"%dms",updateMs));
    }
    /** Event when the used batch changes because of heat (null when unchanged). */
    static String event(int before,int after){
        if(before==after||before<=0)return null;
        return after<before?"발열: 학습 배치 "+before+" → "+after:"온도 회복: 학습 배치 "+before+" → "+after;
    }
}
