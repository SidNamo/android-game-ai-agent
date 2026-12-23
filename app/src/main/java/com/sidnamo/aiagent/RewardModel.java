package com.sidnamo.aiagent;

import java.util.Locale;
import java.util.LinkedHashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Conservative objective inference from visible, labelled metrics; not a semantic world model. */
public final class RewardModel {
    public record Metric(String name, int value) {}
    public record Observation(Metric metric, boolean lost, boolean won, boolean blocked) {
        public boolean terminal() { return lost || won; }
    }

    private static final Pattern METRIC = Pattern.compile(
        "(?im)^\\s*(score|점수|stage|스테이지|wave|웨이브|level|레벨|progress|진행률|lap|랩|kills|처치[ \\t]*수|survival(?: time)?|생존[ \\t]*시간|distance|거리)[ \\t]*[:：]?[ \\t]*(?:\\r?\\n[ \\t]*)?(\\d{1,7}|\\d{1,3}(?:,\\d{3}){1,2})[ \\t]*%?[ \\t]*$");
    private static final Pattern LOSS = Pattern.compile("(?i)\\b(game\\s*over|you died|defeat|failed)\\b|게임\\s*오버|사망|패배|실패");
    private static final Pattern WIN = Pattern.compile("(?i)\\b(victory|stage clear|you win)\\b|승리|스테이지\\s*클리어");
    private static final Pattern TIMER=Pattern.compile(
        "(?im)^\\s*(?:survival(?: time)?|생존\\s*시간)\\s*[:：]?[ \\t]*(\\d{1,3}):([0-5]\\d)[ \\t]*$");
    private record MetricScan(Map<String,Metric> found,HashSet<String> conflicts){}
    public static Map<String,Metric> metrics(String text){return scan(text).found();}
    static java.util.Set<String> conflictedMetrics(String text){return scan(text).conflicts();}
    private static MetricScan scan(String text) {
        if(text==null)text="";
        Map<String,Metric> found=new LinkedHashMap<>();
        HashSet<String> conflicts=new HashSet<>();
        Matcher m=METRIC.matcher(text);
        while(m.find()){
            String label=m.group(1).toLowerCase(Locale.ROOT);
            if(label.startsWith("생존"))label="생존시간";
            if(label.startsWith("처치"))label="처치수";
            String name=switch(label){
                case "점수" -> "score";
                case "스테이지" -> "stage";
                case "웨이브" -> "wave";
                case "레벨" -> "level";
                case "진행률" -> "progress";
                case "랩" -> "lap";
                case "처치수" -> "kills";
                case "생존시간" -> "survival";
                case "survival time" -> "survival";
                case "거리" -> "distance";
                default -> m.group(1).toLowerCase(Locale.ROOT);
            };
            add(found,conflicts,new Metric(name,Integer.parseInt(m.group(2).replace(",",""))));
        }
        Matcher timer=TIMER.matcher(text);
        while(timer.find())add(found,conflicts,new Metric("survival",60*Integer.parseInt(timer.group(1))+Integer.parseInt(timer.group(2))));
        for(String conflict:conflicts)found.remove(conflict);
        return new MetricScan(found,conflicts);
    }
    private static void add(Map<String,Metric> map,HashSet<String> conflicts,Metric m){
        Metric old=map.putIfAbsent(m.name(),m);
        if(old!=null&&old.value()!=m.value())conflicts.add(m.name());
    }
    public static Observation read(String text) {
        if(text==null)text="";
        Metric best=null;
        for(Metric m:metrics(text).values())
            if(best==null||priority(m.name())<priority(best.name()))best=m;
        boolean lost=LOSS.matcher(text).find(),won=WIN.matcher(text).find();
        return new Observation(best,lost&&!won,won&&!lost,EconomyGuard.forbidden(text)||ScreenContext.modal(text)||(lost&&won));
    }

    static int priority(String name) {
        return switch (name) {
            case "score" -> 0;
            case "stage" -> 1;
            case "wave" -> 2;
            case "progress", "lap", "distance", "survival", "kills" -> 3;
            default -> 4;
        };
    }

    /** Null means insufficient evidence: do not train. Coins are never inferred as progress. */
    public static Double reward(Observation before, Observation after) {
        if (before == null || after == null || before.metric() == null ||
            before.terminal() || before.blocked() || after.blocked()) return null;
        if (after.lost()) return -2.0;
        if (after.won()) return 5.0;
        if (after.metric() == null || !before.metric().name().equals(after.metric().name())) return null;
        int delta = after.metric().value() - before.metric().value();
        if (delta < 0) return null; // reset or OCR ambiguity; never invent a negative label
        return (double) Math.min(5, delta);
    }
    /** Track the highest observed metric in an episode, including passive observations. */
    public static final class ProgressTracker {
        private String metric;
        private int high;
        private boolean ended;
        private int suspect=-1;
        private boolean trusted,steady;
        public boolean metricTrusted(){return trusted;}
        /**
         * 1.0.18: the last observation was a trusted reading equal to the episode's best so far (the score
         * simply did not change). Callers learn such intervals with reward 0 instead of dropping them, so
         * "waiting was safe" is learned as well as "moving scored".
         */
        public boolean steady(){return steady;}
        public void interruptEvidence(){suspect=-1;trusted=false;steady=false;}
        public Double observe(Observation before, Observation after) {
            trusted=false;steady=false;
            if (after == null || after.blocked()) {suspect=-1;return null;}
            if (after.terminal()) {
                if (ended) return null;
                ended = true;suspect=-1;
                // The final score itself may be an OCR spike. Terminal reward remains independent.
                trusted=after.metric()!=null&&metric!=null&&metric.equals(after.metric().name())&&
                    (long)after.metric().value()-high<=Math.max(100,high/2);
                return reward(before, after);
            }
            if (after.metric() == null) {suspect=-1;return null;}
            if (metric == null || ended) {
                metric = after.metric().name();
                high = after.metric().value();
                ended = false;suspect=-1;trusted=true;
                return null;
            }
            if (!metric.equals(after.metric().name())) return null;
            int value=after.metric().value();
            // Large OCR jumps must be corroborated; never assign delayed confirmation to a new action.
            if((long)value-high>Math.max(100,high/2)){
                if(suspect>=0&&Math.abs((long)value-suspect)<=Math.max(5,suspect/20)){high=Math.max(high,value);suspect=-1;trusted=true;}
                else suspect=value;
                return null;
            }
            suspect=-1;trusted=true;steady=value==high;
            int gain = Math.max(0, value - high);
            high = Math.max(high, after.metric().value());
            Double r = reward(before, after);
            return r == null ? null : Math.min(r, gain);
        }
    }
    private RewardModel() {}
}
