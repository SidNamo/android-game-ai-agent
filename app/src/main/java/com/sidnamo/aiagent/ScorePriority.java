package com.sidnamo.aiagent;

/** User-drawn region > labelled OCR metric (RewardModel/GoalSelector) > automatic unlabelled score. */
final class ScorePriority {
    enum Source { REGION, LABEL, AUTO, NONE }
    /** reading is the region/auto reading used for zero-reset loss detection; null for LABEL/NONE. */
    record Choice(Source source,RewardModel.Observation observation,ScoreRegion.Reading reading,String key){}
    static Choice choose(ScoreRegion.Rect region,ScoreRegion.Reading regionReading,RewardModel.Observation labelled,String labelledGoal,ScoreAutoDetector.Result auto){
        if(region!=null){
            ScoreRegion.Reading r=regionReading==null?ScoreRegion.Reading.MISSING_READING:regionReading;
            return new Choice(Source.REGION,metric("region",r.present()?r.value():null),r,"region");
        }
        if(labelled!=null&&(labelled.metric()!=null||labelledGoal!=null&&!labelledGoal.isEmpty()))
            return new Choice(Source.LABEL,labelled,null,"label:"+labelledGoal);
        if(auto!=null&&auto.accepted()){
            ScoreRegion.Reading r=auto.value()==null?ScoreRegion.Reading.MISSING_READING:new ScoreRegion.Reading(ScoreRegion.Kind.VALUE,auto.value());
            return new Choice(Source.AUTO,metric("auto",auto.value()),r,"auto");
        }
        return new Choice(Source.NONE,labelled==null?new RewardModel.Observation(null,false,false,false):labelled,null,"none");
    }
    private static RewardModel.Observation metric(String name,Integer value){
        return new RewardModel.Observation(value==null?null:new RewardModel.Metric(name,value),false,false,false);
    }
    private ScorePriority(){}
}
