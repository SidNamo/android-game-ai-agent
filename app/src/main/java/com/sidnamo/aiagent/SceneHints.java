package com.sidnamo.aiagent;

import java.util.Locale;
import java.util.Map;

/** Advisory fusion of observed text and bundled image-label predictions, not a goal oracle. */
final class SceneHints {
    enum Genre { UNKNOWN, CROSSING, IDLE, SURVIVAL, RACING }
    record Hint(Genre genre,float certainty){}
    static Hint infer(String text,Map<String,Float> labels){
        String t=text==null?"":text.toLowerCase(Locale.ROOT);
        float[] scores=new float[5];
        if(t.matches("(?s).*(\\blap\\b|\\baccelerate\\b|\\bsteer left\\b|랩|가속|좌회전).*"))scores[4]+=2;
        if(t.matches("(?s).*(\\bsurvival\\b|\\bwave\\b|\\bkills\\b|생존시간|웨이브|처치수).*"))scores[3]+=2;
        if(t.matches("(?s).*(\\bstage\\b|스테이지).*"))scores[2]+=1;
        if(t.matches("(?s).*(\\blevel\\b|레벨).*"))scores[2]+=1;
        if(t.matches("(?s).*(\\bidle rpg\\b|방치형).*"))scores[2]+=2;
        if(t.matches("(?s).*(\\bjump\\b|\\bdistance\\b|점프|거리).*"))scores[1]+=1;
        for(var e:labels.entrySet()){
            if(e.getValue()==null||!Float.isFinite(e.getValue())||e.getValue()<.6f||e.getValue()>1)continue;
            String label=e.getKey().toLowerCase(Locale.ROOT).trim();
            float v=e.getValue();
            if(label.matches("car|vehicle|race car|automobile|racing"))scores[4]+=v;
            if(label.matches("road|street|traffic|crosswalk"))scores[1]+=v;
            if(label.matches("monster|zombie|weapon|sword"))scores[3]+=v;
        }
        int best=0;float max=0,second=0;
        for(int i=1;i<scores.length;i++){if(scores[i]>max){second=max;max=scores[i];best=i;}else second=Math.max(second,scores[i]);}
        if(max<1.5f||max-second<.6f)return new Hint(Genre.UNKNOWN,0);
        return new Hint(Genre.values()[best],Math.min(1,max/3));
    }
    private SceneHints(){}
}