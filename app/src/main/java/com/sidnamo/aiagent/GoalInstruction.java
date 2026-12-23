package com.sidnamo.aiagent;

import java.util.Locale;
import java.util.Set;
import java.util.HashSet;

/** Extract bounded, explicit objective statements, never executable text or invented rewards. */
final class GoalInstruction {
    static String read(String text){
        if(text==null||RewardModel.read(text).blocked())return "";
        Set<String> goals=new HashSet<>();
        for(String line:text.split("\\R")){
            String s=line.trim().toLowerCase(Locale.ROOT);
            if(!s.matches("^(objective|mission|goal|목표|임무)\\s*[:：].+"))continue;
            s=s.replaceFirst("^[^:：]+[:：]\\s*","");
            if(s.matches("^(survive\\b.*|stay alive\\b.*|.*생존하기|.*동안 생존)$"))goals.add("survival");
            if(s.matches("^(finish (the )?race\\b.*|complete (the )?laps?\\b.*|.*완주하기|.*랩 완료)$"))goals.add("lap");
            if(s.matches("^(clear (the )?stage\\b.*|complete (the )?stage\\b.*|.*스테이지 클리어|.*스테이지 완료)$"))goals.add("stage");
            if(s.matches("^(reach (the )?score\\b.*|score \\d+.*|.*점수 달성)$"))goals.add("score");
            if(s.matches("^(defeat \\d+ enemies\\b.*|kill \\d+ enemies\\b.*|.*적 처치)$"))goals.add("kills");
        }
        return goals.size()==1?goals.iterator().next():"";
    }
    private GoalInstruction(){}
}