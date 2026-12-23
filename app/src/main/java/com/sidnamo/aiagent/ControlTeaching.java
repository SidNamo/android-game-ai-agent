package com.sidnamo.aiagent;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

/** Session-local explicit teaching of exposed controls. Unknown nodes are never probed. */
final class ControlTeaching {
    record Candidate(String id,int left,int top,int right,int bottom){}
    private final Map<String,Candidate> previous=new HashMap<>(), stable=new HashMap<>();
    private final Map<Integer,Candidate> approved=new HashMap<>();
    private long observedAt=-1;
    private int selected;
    int selected(){return selected;}
    int approvedCount(){return approved.size();}
    int cycle(){selected=(selected+1)%8;return selected;}
    void cancel(){selected=0;}
    void clear(){previous.clear();stable.clear();approved.clear();observedAt=-1;selected=0;}
    static boolean candidateId(String id,String pkg){
        String name=ControlEvidence.name(id,pkg);
        return name.matches("(btn|button|control|action)_[a-z0-9_]{1,60}")&&
            !name.matches(".*(buy|pay|purchase|shop|store|coin|gem|cash|ad_|ads|advert|confirm|login|account|setting|menu|subscribe|reward|claim|delete|exit|quit|back_to|cancel|_ad$|checkout|premium|unlock|offer).*")&&
            ControlEvidence.action(id,pkg)<0;
    }
    static Map<String,Candidate> unique(List<Candidate> input){
        Map<String,Candidate> out=new HashMap<>();HashSet<String> duplicates=new HashSet<>();
        for(Candidate c:input){
            if(c==null||c.id()==null||c.right()<=c.left()||c.bottom()<=c.top())continue;
            if(out.putIfAbsent(c.id(),c)!=null)duplicates.add(c.id());
        }
        for(String id:duplicates)out.remove(id);
        return out;
    }
    void observe(List<Candidate> input,long now){
        Map<String,Candidate> current=unique(input);
        stable.clear();
        if(observedAt>=0&&now>=observedAt&&now-observedAt<=4500){
            for(var e:current.entrySet())if(e.getValue().equals(previous.get(e.getKey())))stable.put(e.getKey(),e.getValue());
        }else approved.clear();
        approved.values().removeIf(c->!c.equals(current.get(c.id())));
        previous.clear();previous.putAll(current);observedAt=now;
    }
    boolean teach(Candidate c,List<Candidate> live,long now){
        if(selected<=0||c==null||observedAt<0||now<observedAt||now-observedAt>2500||
            !c.equals(stable.get(c.id()))||!c.equals(unique(live).get(c.id())))return false;
        approved.values().removeIf(old->old.id().equals(c.id()));
        approved.put(selected,c);selected=0;return true;
    }
    int action(Candidate c){
        if(c==null)return -1;
        for(var e:approved.entrySet())if(e.getValue().equals(c)&&c.equals(previous.get(c.id())))return e.getKey();
        return -1;
    }
    static String label(int a){
        return switch(a){
            case QTable.FORWARD -> "전진/점프";
            case QTable.LEFT -> "왼쪽";
            case QTable.RIGHT -> "오른쪽";
            case QTable.BACK -> "후진";
            case NeuralPolicy.ATTACK -> "공격";
            case NeuralPolicy.SKILL -> "스킬";
            case NeuralPolicy.DODGE -> "회피";
            default -> "버튼 지정";
        };
    }
}