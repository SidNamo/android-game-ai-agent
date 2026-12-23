package com.sidnamo.aiagent;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.HashMap;
import java.util.Locale;

/** Pair an explicit goal label with an adjacent isolated integer in the same HUD row. */
final class HudMetrics {
    record Token(String text,int left,int top,int right,int bottom){
        int height(){return bottom-top;}
        int width(){return right-left;}
        double centerY(){return (top+bottom)/2.0;}
    }
    private static String goal(String text){
        return switch(text.trim().toLowerCase(Locale.ROOT)){
            case "score","점수" -> "score";
            case "stage","스테이지" -> "stage";
            case "level","레벨" -> "level";
            case "wave","웨이브" -> "wave";
            case "lap","랩" -> "lap";
            case "kills","처치수","처치 수" -> "kills";
            case "survival","survival time","생존시간","생존 시간" -> "survival";
            case "distance","거리" -> "distance";
            case "progress","진행률" -> "progress";
            default -> "";
        };
    }
    private static boolean near(Token label,Token number){
        if(label.height()<=0||label.width()<=0||number.height()<=0||number.width()<=0)return false;
        int gap=number.left()-label.right();
        int h=Math.max(label.height(),number.height());
        return gap>=0&&gap<=4*h&&Math.abs(label.centerY()-number.centerY())<=.35*h&&
            number.height()>=label.height()*.5&&number.height()<=label.height()*2;
    }
    static String enrich(String raw,List<Token> tokens){
        if(raw==null)raw="";
        if(tokens.size()>128||RewardModel.read(raw).blocked()||RewardModel.read(raw).terminal())return raw;
        // OCR reading order is not geometry. Separate lines so a bare number from
        // another HUD column cannot become the preceding label's value.
        raw=String.join("\n\n",raw.split("\\R",-1));
        Map<String,RewardModel.Metric> explicit=RewardModel.metrics(raw);
        java.util.Set<String> explicitConflicts=RewardModel.conflictedMetrics(raw);
        Map<String,Integer> candidates=new HashMap<>();
        java.util.Set<String> conflicts=new java.util.HashSet<>();
        for(Token label:tokens){
            String name=goal(label.text());
            if(name.isEmpty()||explicit.containsKey(name)||explicitConflicts.contains(name))continue;
            List<Token> numbers=new ArrayList<>();
            for(Token number:tokens)if(number.text().trim().matches("(?:\\d{1,7}|\\d{1,3}(?:,\\d{3}){1,2})")&&near(label,number))numbers.add(number);
            if(numbers.size()!=1)continue;
            Token number=numbers.get(0);
            int owners=0;
            // Any other visible label, including a currency label, makes the number ambiguous.
            for(Token other:tokens)if(other!=label&&!other.text().trim().matches("(?:\\d{1,7}|\\d{1,3}(?:,\\d{3}){1,2})")&&near(other,number))owners++;
            if(owners>0)continue;
            int value=Integer.parseInt(number.text().trim().replace(",",""));
            Integer old=candidates.putIfAbsent(name,value);
            if(old!=null&&old!=value)conflicts.add(name);
        }
        StringBuilder result=new StringBuilder(raw);
        for(var e:candidates.entrySet())if(!conflicts.contains(e.getKey()))
            result.append('\n').append(e.getKey()).append(": ").append(e.getValue());
        return result.toString();
    }
    private HudMetrics(){}
}