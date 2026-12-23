package com.sidnamo.aiagent;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Random;

/** Bounded measured-return statistics; never creates rewards. */
final class StrategyMemory {
    private static final int LIMIT=512;
    private record Stat(int count,double sum){}
    private final LinkedHashMap<String,Stat> data=new LinkedHashMap<>();
    void clear(){data.clear();}
    void add(String key,double reward){
        if(!key.matches("[A-Za-z0-9._:-]{1,200}")||!Double.isFinite(reward)||Math.abs(reward)>15)return;
        Stat old=data.remove(key);
        if(data.size()>=LIMIT)data.remove(data.keySet().iterator().next());
        int n=old==null?0:old.count();double s=old==null?0:old.sum();
        if(n>=1000){n=500;s*=.5;}
        data.put(key,new Stat(n+1,s+reward));
    }
    double mean(String key,int minimum){
        Stat s=data.get(key);return s==null||s.count()<minimum?Double.NaN:s.sum()/s.count();
    }
    /** Equal weight per other game, not per play count. Require two independent source packages. */
    double transferred(String context,String pkg,int option){
        String prefix=context+":"+option+":";
        double sum=0;int n=0;
        for(var e:data.entrySet())if(e.getKey().startsWith(prefix)&&!e.getKey().substring(prefix.length()).equals(pkg)&&e.getValue().count()>=3){
            sum+=e.getValue().sum()/e.getValue().count();n++;
        }
        return n<2?Double.NaN:sum/n;
    }
    String encode(){
        StringBuilder b=new StringBuilder("1\n");
        for(var e:data.entrySet())b.append(e.getKey()).append(',').append(e.getValue().count()).append(',').append(e.getValue().sum()).append('\n');
        return b.toString();
    }
    static StrategyMemory decode(String raw){
        StrategyMemory m=new StrategyMemory();
        if(raw==null||raw.length()>150000)return m;
        try{
            String[] lines=raw.split("\n");if(lines.length>LIMIT+1||!lines[0].equals("1"))return m;
            for(int i=1;i<lines.length;i++){
                String[] f=lines[i].split(",",-1);
                if(f.length!=3||!f[0].matches("[A-Za-z0-9._:-]{1,200}"))return new StrategyMemory();
                int n=Integer.parseInt(f[1]);double s=Double.parseDouble(f[2]);
                if(n<1||n>1000||!Double.isFinite(s)||Math.abs(s)>15*n||m.data.putIfAbsent(f[0],new Stat(n,s))!=null)return new StrategyMemory();
            }
        }catch(RuntimeException e){return new StrategyMemory();}
        return m;
    }
}