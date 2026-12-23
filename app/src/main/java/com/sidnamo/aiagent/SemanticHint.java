package com.sidnamo.aiagent;

import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Untrusted visual evidence, never an action or executable instruction. */
final class SemanticHint {
    private static final Set<String> GOALS=Set.of("score","stage","wave","level","progress","lap","kills","survival","distance","unknown");
    private static final Pattern OUTPUT=Pattern.compile(
        "^genre=(unknown|crossing|idle|survival|racing);goal=([a-z]+);player=(unknown|person|animal|vehicle|character);hazard=(unknown|traffic|enemy|obstacle|track|none)(?:;pbox=([0-9,]{7,15}|unknown);hbox=([0-9,]{7,15}|unknown))?$");
    record Box(int left,int top,int right,int bottom){
        boolean contains(float x,float y){return x*100>=left&&x*100<=right&&y*100>=top&&y*100<=bottom;}
    }
    record Result(SceneHints.Genre genre,String goal,String player,String hazard,Box playerBox,Box hazardBox){}
    static Result parse(String raw){
        if(raw==null||raw.length()>300)return null;
        Matcher m=OUTPUT.matcher(raw.trim().toLowerCase(Locale.ROOT));
        if(!m.matches()||!GOALS.contains(m.group(2)))return null;
        try{
            Box p=box(m.group(5)),h=box(m.group(6));
            if((m.group(3).equals("unknown")&&p!=null)||
                ((m.group(4).equals("unknown")||m.group(4).equals("none"))&&h!=null))return null;
            return new Result(SceneHints.Genre.valueOf(m.group(1).toUpperCase(Locale.ROOT)),
                m.group(2).equals("unknown")?"":m.group(2),m.group(3),m.group(4),p,h);
        }catch(IllegalArgumentException e){return null;}
    }
    private static Box box(String s){
        if(s==null||s.equals("unknown"))return null;
        String[] f=s.split(",",-1);if(f.length!=4)throw new IllegalArgumentException();
        int l=Integer.parseInt(f[0]),t=Integer.parseInt(f[1]),r=Integer.parseInt(f[2]),b=Integer.parseInt(f[3]);
        if(l<0||t<0||r>100||b>100||r-l<2||b-t<2||r-l>70||b-t>70)throw new IllegalArgumentException();
        return new Box(l,t,r,b);
    }
    static String corroboratedGoal(Result result,String observedText){
        if(result==null||result.goal().isEmpty()||RewardModel.read(observedText).blocked())return "";
        return RewardModel.metrics(observedText).containsKey(result.goal())?result.goal():"";
    }
    private SemanticHint(){}
}