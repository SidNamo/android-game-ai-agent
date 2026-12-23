package com.sidnamo.aiagent;

import java.util.Map;
import java.util.HashMap;
import java.util.Locale;
import java.util.regex.Pattern;
import java.util.regex.Matcher;

/** Conservative, explicit same-slot equipment comparison; never values rarity/color alone. */
final class ItemAssessment {
    enum Verdict { UNKNOWN, BETTER, WORSE, EQUAL, TRADEOFF, EQUIPPED }
    record Result(Verdict verdict,boolean duplicate,boolean protectedItem,String slot,String name){}
    private static final Pattern STAT=Pattern.compile("(?i)^(attack|defense|health|hp|speed|critical|crit|공격력|방어력|체력|이동속도|이동 속도|치명타)\\s*[:：]\\s*(\\d{1,7})(%)?$");
    private static final Pattern PROTECTED=Pattern.compile("(?i)\\b(locked|favorite|legendary|mythic|unique|quest|set item|bound|rare|epic)\\b|잠금|즐겨찾기|전설|신화|유일|퀘스트|세트|귀속|희귀|영웅");
    private static final Pattern SLOT=Pattern.compile("(?i)^(?:slot|부위)\\s*[:：]\\s*(weapon|armor|helmet|boots|ring|shield|gloves|무기|갑옷|투구|신발|반지|방패|장갑)$");
    private static final Pattern NAME=Pattern.compile("(?i)^(?:item|name|아이템|이름)\\s*[:：]\\s*(.{1,80})$");
    private static final class Part{String slot="",name="";Map<String,Integer> stats=new HashMap<>();boolean duplicate,protectedItem,bad;}
    static Result inspect(String text){
        Part current=new Part(),selected=new Part(),p=null;
        if(text==null||EconomyGuard.forbidden(text))return unknown();
        boolean worn=false;
        for(String raw:text.split("\\R")){
            String line=raw.trim().replaceAll("\\s+"," ");
            if(line.matches("(?i)^(equipped item|currently equipped|current equipment|현재 장착|장착 중인 아이템|현재 장비)$")){p=current;continue;}
            if(line.matches("(?i)^(selected item|candidate item|비교 아이템|선택 아이템|선택한 아이템)$")){p=selected;continue;}
            if(p==null)continue;
            if(p==selected&&line.matches("(?i)^(equipped|장착 중|장착됨)$"))worn=true;
            if(p==selected&&line.matches("(?i)^(duplicate|duplicate item|중복 아이템|중복 보유)$"))p.duplicate=true;
            if(PROTECTED.matcher(line).find())p.protectedItem=true;
            Matcher slot=SLOT.matcher(line),name=NAME.matcher(line),stat=STAT.matcher(line);
            if(slot.matches()){String v=slot.group(1).toLowerCase(Locale.ROOT);if(!p.slot.isEmpty()&&!p.slot.equals(v))p.bad=true;p.slot=v;}
            if(name.matches()){String v=name.group(1);if(!p.name.isEmpty()&&!p.name.equals(v))p.bad=true;p.name=v;}
            if(stat.matches()){
                String k=stat.group(1).toLowerCase(Locale.ROOT)+(stat.group(3)==null?"":"%");
                int v=Integer.parseInt(stat.group(2));Integer old=p.stats.putIfAbsent(k,v);if(old!=null&&old!=v)p.bad=true;
            }
        }
        if(worn)return new Result(Verdict.EQUIPPED,false,true,selected.slot,selected.name);
        if(current.bad||selected.bad||current.slot.isEmpty()||!current.slot.equals(selected.slot)||selected.name.isEmpty()||
            current.stats.isEmpty()||!current.stats.keySet().equals(selected.stats.keySet()))return unknown();
        boolean higher=false,lower=false;
        for(String key:current.stats.keySet()){int a=current.stats.get(key),b=selected.stats.get(key);higher|=b>a;lower|=b<a;}
        Verdict verdict=higher&&lower?Verdict.TRADEOFF:higher?Verdict.BETTER:lower?Verdict.WORSE:Verdict.EQUAL;
        return new Result(verdict,selected.duplicate,selected.protectedItem,selected.slot,selected.name);
    }
    private static Result unknown(){return new Result(Verdict.UNKNOWN,false,true,"","");}
    static boolean equip(String label,Result result){
        return result.verdict()==Verdict.BETTER&&label!=null&&label.trim().matches("(?i)^(equip|equip selected item|장착|선택 아이템 장착)$");
    }
    static boolean sell(String label,Result result){
        // Irreversible sale is allowed only for explicitly duplicate, inferior, non-protected selection.
        return result.verdict()==Verdict.WORSE&&result.duplicate()&&!result.protectedItem()&&label!=null&&
            label.trim().matches("(?i)^(sell selected item|선택 아이템 판매)$");
    }
    static boolean inventory(String text){
        return ScreenContext.classify(text)==ScreenContext.Kind.INVENTORY;
    }
}