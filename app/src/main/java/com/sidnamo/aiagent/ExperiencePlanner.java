package com.sidnamo.aiagent;

import java.util.LinkedHashMap;
import java.util.HashMap;
import java.util.Map;

/** Bounded empirical transition model with conservative, short-horizon expected-return search. */
final class ExperiencePlanner {
    static final int LIMIT=384, BRANCHES=4, MIN_SAMPLES=3, MAX_DEPTH=5;
    private static final int ALL=(1<<NeuralPolicy.ACTIONS)-1;
    private static final double RISK_Z=1.28;
    private record Edge(long state,int action){}
    private record Destination(long state,int mask,boolean terminal){}
    private record SearchKey(long state,int mask,int depth){}
    private static final class Outcome {int n;double sum;}
    private static final class Stats {
        final LinkedHashMap<Destination,Outcome> outcomes=new LinkedHashMap<>();
        int total,unknown;
        double sum,sumSquares;
    }
    record Plan(int action,double value,int depth){}
    private final LinkedHashMap<Edge,Stats> graph=new LinkedHashMap<>(16,.75f,true);
    void clear(){graph.clear();}
    int size(){return graph.size();}
    /** Coarse 4x4 x 4-level luminance fingerprint of the 64x64 input (intentionally coarse: a planner key). */
    static long key(FineEncoder.Input state,int mask){
        long h=0xcbf29ce484222325L;
        float[] cells=VisualEncoder.coarse(state);
        for(float c:cells){
            int q=Math.max(0,Math.min(3,(int)(c*4)));
            h=(h^q)*0x100000001b3L;
        }
        return (h^(mask&ALL))*0x100000001b3L;
    }
    void observe(long state,int action,double reward,long next,int mask,boolean terminal){
        if(action<0||action>=NeuralPolicy.ACTIONS||!Double.isFinite(reward)||Math.abs(reward)>5||(mask&~ALL)!=0)return;
        Edge edge=new Edge(state,action);
        Stats stats=graph.get(edge);
        if(stats==null){
            if(graph.size()>=LIMIT)graph.remove(graph.keySet().iterator().next());
            stats=new Stats();graph.put(edge,stats);
        }
        if(stats.total>=10000)return;
        stats.total++;stats.sum+=reward;stats.sumSquares+=reward*reward;
        Destination d=new Destination(terminal?0:next,terminal?0:mask,terminal);
        Outcome outcome=stats.outcomes.get(d);
        if(outcome==null){
            if(stats.outcomes.size()>=BRANCHES){stats.unknown++;return;}
            outcome=new Outcome();stats.outcomes.put(d,outcome);
        }
        outcome.n++;outcome.sum+=reward;
    }
    private static boolean reliable(Stats s){return s!=null&&s.total>=MIN_SAMPLES&&s.unknown*4<=s.total;}
    private double expected(Stats stats,int depth,Map<SearchKey,Double> memo,int[] budget){
        double continuation=0;
        for(var e:stats.outcomes.entrySet()){
            Destination d=e.getKey();Outcome o=e.getValue();
            if(!d.terminal()&&depth>1)
                continuation+=o.n*.95*value(d.state(),d.mask(),depth-1,memo,budget);
        }
        double mean=stats.sum/stats.total;
        double variance=Math.max(0,(stats.sumSquares-stats.sum*stats.sum/stats.total)/(stats.total-1));
        double uncertainty=RISK_Z*Math.sqrt(variance/stats.total);
        // A lower-confidence estimate discourages plans supported by volatile outcomes.
        return mean+continuation/stats.total-uncertainty;
    }
    private double value(long state,int mask,int depth,Map<SearchKey,Double> memo,int[] budget){
        if(depth<=0)return 0;
        SearchKey key=new SearchKey(state,mask,depth);
        Double cached=memo.get(key);if(cached!=null)return cached;
        if(budget[0]--<=0)return 0;
        double best=Double.NEGATIVE_INFINITY;
        for(int a=0;a<NeuralPolicy.ACTIONS;a++)if((mask&(1<<a))!=0){
            Stats s=graph.get(new Edge(state,a));
            if(reliable(s))best=Math.max(best,expected(s,depth,memo,budget));
        }
        if(best==Double.NEGATIVE_INFINITY)best=0;
        memo.put(key,best);return best;
    }
    Plan choose(long state,int mask,int depth){
        depth=Math.max(1,Math.min(MAX_DEPTH,depth));
        int best=-1,known=0;double value=Double.NEGATIVE_INFINITY,second=Double.NEGATIVE_INFINITY;
        Map<SearchKey,Double> memo=new HashMap<>();int[] budget={256};
        for(int a=0;a<NeuralPolicy.ACTIONS;a++)if((mask&(1<<a))!=0){
            Stats s=graph.get(new Edge(state,a));if(!reliable(s))continue;
            known++;double v=expected(s,depth,memo,budget);
            if(v>value){second=value;value=v;best=a;}else second=Math.max(second,v);
        }
        if(budget[0]<0||known<2||best<0||value-second<.15||value<=0)return null;
        return new Plan(best,value,depth);
    }
    String encode(){
        StringBuilder b=new StringBuilder("3\n");
        for(var e:graph.entrySet()){
            Edge k=e.getKey();Stats s=e.getValue();
            for(var branch:s.outcomes.entrySet()){
                Destination d=branch.getKey();Outcome o=branch.getValue();
                b.append(k.state()).append(',').append(k.action()).append(',').append(s.unknown).append(',')
                 .append(d.state()).append(',').append(d.mask()).append(',').append(d.terminal()?1:0).append(',')
                 .append(o.n).append(',').append(o.sum).append(',').append(s.sum).append(',').append(s.sumSquares).append('\n');
            }
        }
        return b.toString();
    }
    static ExperiencePlanner decode(String text){
        ExperiencePlanner p=new ExperiencePlanner();
        if(text==null||text.length()>200000)return p;
        try{
            String[] lines=text.split("\n");
            if(lines.length==0||(!lines[0].equals("1")&&!lines[0].equals("2")&&!lines[0].equals("3"))||lines.length>LIMIT*BRANCHES+1)return p;
            boolean version2=lines[0].equals("2"),version3=lines[0].equals("3");
            for(int i=1;i<lines.length;i++){
                String[] f=lines[i].split(",");
                if(f.length!=(version3?10:version2?9:8))return new ExperiencePlanner();
                long state=Long.parseLong(f[0]),next=Long.parseLong(f[3]);
                int a=Integer.parseInt(f[1]),unknown=Integer.parseInt(f[2]),mask=Integer.parseInt(f[4]);
                int terminal=Integer.parseInt(f[5]),count=Integer.parseInt(f[6]);
                double sum=Double.parseDouble(f[7]);
                double totalSum=version3?Double.parseDouble(f[8]):sum;
                double squares=version2?Double.parseDouble(f[8]):version3?Double.parseDouble(f[9]):0;
                if(a<0||a>=NeuralPolicy.ACTIONS||unknown<0||unknown>10000||mask<0||(mask&~ALL)!=0||
                    terminal<0||terminal>1||count<1||count>10000||!Double.isFinite(sum)||Math.abs(sum)>5.0*count+1e-6||
                    (version3&&(!Double.isFinite(totalSum)||Math.abs(totalSum)>5.0*10000))||
                    ((version2||version3)&&(!Double.isFinite(squares)||squares<0||squares>25.0*10000)))return new ExperiencePlanner();
                Stats s=p.graph.computeIfAbsent(new Edge(state,a),k->{Stats t=new Stats();t.unknown=unknown;t.total=unknown;return t;});
                if(p.graph.size()>LIMIT||s.unknown!=unknown||s.outcomes.size()>=BRANCHES||s.total+count>10000)return new ExperiencePlanner();
                if((version2||version3)&&s.outcomes.size()>0&&Math.abs(s.sumSquares-squares)>1e-7)return new ExperiencePlanner();
                if(version3&&s.outcomes.size()>0&&Math.abs(s.sum-totalSum)>1e-7)return new ExperiencePlanner();
                Destination d=new Destination(next,mask,terminal==1);
                Outcome o=new Outcome();o.n=count;o.sum=sum;
                if(s.outcomes.putIfAbsent(d,o)!=null)return new ExperiencePlanner();
                s.total+=count;
                if(version3){s.sum=totalSum;s.sumSquares=squares;}
                else{
                    s.sum+=sum;
                    if(version2)s.sumSquares=squares;
                    else s.sumSquares+=sum*sum/count;
                }
            }
            for(Stats s:p.graph.values()){
                if(s.total<=0||Math.abs(s.sum)>5.0*s.total+1e-6||
                    s.sumSquares+1e-6<s.sum*s.sum/s.total||s.sumSquares>25.0*s.total+1e-6)
                    return new ExperiencePlanner();
            }
        }catch(RuntimeException e){return new ExperiencePlanner();}
        return p;
    }
}