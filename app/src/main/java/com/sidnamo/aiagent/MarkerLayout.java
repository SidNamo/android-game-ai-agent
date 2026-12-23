package com.sidnamo.aiagent;

import java.util.ArrayList;
import java.util.List;
import java.util.Base64;
import java.nio.ByteBuffer;

/** Stable action identities, scoped by game and screen layout by the caller. */
final class MarkerLayout {
    static final int LIMIT=29;
    static final int DEFAULT_SIZE=44, DEFAULT_HOLD=350, DEFAULT_GAP=50;
    enum Kind {
        TAP("터치",new int[][]{{0,0}},65,false),
        FOUR("사방 드래그",new int[][]{{0,-1},{0,1},{-1,0},{1,0}},140,false),
        VERTICAL("상하 드래그",new int[][]{{0,-1},{0,1}},140,false),
        HORIZONTAL("좌우 드래그",new int[][]{{-1,0},{1,0}},140,false),
        UP("위로 드래그",new int[][]{{0,-1}},140,false),
        DOWN("아래로 드래그",new int[][]{{0,1}},140,false),
        LEFT("좌 드래그",new int[][]{{-1,0}},140,false),
        RIGHT("우 드래그",new int[][]{{1,0}},140,false),
        HOLD("길게 누르기",new int[][]{{0,0}},350,false),
        DOUBLE("두 번 누르기",new int[][]{{0,0}},50,true),
        EIGHT("8방향 드래그",new int[][]{{0,-1},{0,1},{-1,0},{1,0},{-1,-1},{1,-1},{-1,1},{1,1}},140,false);
        final String label;final int[][] directions;final int duration;final boolean twice;
        Kind(String label,int[][] directions,int duration,boolean twice){this.label=label;this.directions=directions;this.duration=duration;this.twice=twice;}
    }
    /** 1.0.21 per-direction reward, in tenths: -2.0 .. +2.0 in 0.1 steps. */
    static final int REWARD_MIN=-20, REWARD_MAX=20;
    /**
     * rewards: one value per {@link Kind#directions} entry, in tenths (null = all 0). They are not part of
     * the action identity ({@link #identity}), so changing them keeps the model namespace.
     */
    record Marker(Kind kind,float x,float y,float radius,byte[] patch,int size,int hold,int gap,byte[] rewards){
        Marker(Kind kind,float x,float y,float radius,byte[] patch){this(kind,x,y,radius,patch,DEFAULT_SIZE,DEFAULT_HOLD,DEFAULT_GAP);}
        Marker(Kind kind,float x,float y,float radius,byte[] patch,int size,int hold,int gap){this(kind,x,y,radius,patch,size,hold,gap,null);}
        Marker{
            patch=patch.clone();
            int n=kind==null?0:kind.directions.length;
            byte[] r=new byte[n];
            if(rewards!=null)System.arraycopy(rewards,0,r,0,Math.min(n,rewards.length));
            for(int i=0;i<n;i++)r[i]=(byte)Math.max(REWARD_MIN,Math.min(REWARD_MAX,r[i]));
            rewards=r;
        }
        @Override public byte[] rewards(){return rewards.clone();}
        boolean defaults(){return size==DEFAULT_SIZE&&hold==DEFAULT_HOLD&&gap==DEFAULT_GAP;}
        boolean rewarded(){for(byte b:rewards)if(b!=0)return true;return false;}
        /** Reward of direction i in reward units (tenths / 10). */
        double reward(int i){return i<0||i>=rewards.length?0:rewards[i]/10.0;}
    }
    record Action(int index,CanvasPolicy.Move move,Marker marker){}
    private final ArrayList<Marker> markers=new ArrayList<>();
    List<Marker> markers(){return List.copyOf(markers);}
    int count(){return markers.size();}
    int slots(){int n=0;for(var m:markers)n+=m.kind().directions.length;return n;}
    boolean add(Marker m){return add(m,TouchZone.ANY);}
    /** Adds a marker whose centre and drag ends satisfy {@link TouchZone#allowed} for the given range. */
    boolean add(Marker m,TouchZone.Range range){
        if(!valid(m,range)||slots()+m.kind().directions.length>LIMIT)return false;
        markers.add(m);return true;
    }
    /** Structural validity (saved layouts, including those saved with the pre-1.0.20 fixed range). */
    static boolean valid(Marker m){return valid(m,TouchZone.ANY);}
    static boolean valid(Marker m,TouchZone.Range range){
        return m!=null&&m.kind()!=null&&Float.isFinite(m.x())&&Float.isFinite(m.y())&&Float.isFinite(m.radius())&&
            TouchZone.allowed(range,m.kind(),m.x(),m.y(),m.radius())&&m.radius()>=.03f&&m.radius()<=.20f&&m.patch().length==75&&m.size()>=24&&m.size()<=80&&m.hold()>=100&&m.hold()<=1500&&m.gap()>=40&&m.gap()<=300;
    }
    static byte[] patch(PixelTemplateControls.Frame f,float x,float y){
        if(f==null)return null;
        int cx=Math.round(x*(f.width()-1)),cy=Math.round(y*(f.height()-1));
        if(cx<4||cy<4||cx+4>=f.width()||cy+4>=f.height())return null;
        byte[] p=new byte[75];int n=0;
        for(int j=-4;j<=4;j+=2)for(int i=-4;i<=4;i+=2){
            int rgb=f.pixels()[(cy+j)*f.width()+cx+i];
            p[n++]=(byte)(rgb>>>16);p[n++]=(byte)(rgb>>>8);p[n++]=(byte)rgb;
        }return p;
    }
    static boolean matches(Marker m,PixelTemplateControls.Frame f){
        byte[] p=patch(f,m.x(),m.y());if(p==null)return false;
        long diff=0;for(int i=0;i<p.length;i++)diff+=Math.abs((p[i]&255)-(m.patch()[i]&255));
        return diff/(255.0*p.length)<=.16;
    }
    List<Action> actions(PixelTemplateControls.Frame f,int width,int height){
        return actions(f,TouchZone.range(0,0,width,height,null));
    }
    /** Per-frame actions; each drag end (and the centre) must lie in the current allowed range. */
    List<Action> actions(PixelTemplateControls.Frame f,TouchZone.Range range){
        var out=new ArrayList<Action>();int index=1;
        for(var m:markers){
            boolean match=matches(m,f)&&range.contains(m.x(),m.y());
            for(int[] d:m.kind().directions){
                float ex=TouchZone.endX(d,m.x(),m.radius(),range.width(),range.height());
                float ey=TouchZone.endY(d,m.y(),m.radius(),range.width(),range.height());
                if(match&&range.contains(ex,ey))
                    out.add(new Action(index,new CanvasPolicy.Move(m.x(),m.y(),ex,ey,m.kind()==Kind.HOLD?m.hold():m.kind().duration,m.kind().twice,m.gap()),m));
                index++;
            }
        }
        return out;
    }
    /**
     * 1.0.21: reward added to the step reward when the AI runs this action slot (1-based, same numbering
     * as {@link #actions}); 0 for unknown slots.
     */
    double reward(int action){
        int index=1;
        for(var m:markers){
            int n=m.kind().directions.length;
            if(action<index+n)return action<index?0:m.reward(action-index);
            index+=n;
        }
        return 0;
    }
    /** Step reward used for training: the observed reward plus the slot reward, never for human samples. */
    static double stepReward(double observed,MarkerLayout layout,int action,boolean human){
        return human||layout==null?observed:observed+layout.reward(action);
    }
    /** Direction arrow for direction i of a kind ("↓", "◎" …). */
    static String symbol(Kind kind,int i){
        return switch(kind){
            case TAP->"◎";case HOLD->"H";case DOUBLE->"2×";
            default->{int[] d=kind.directions[i];
                yield d[0]==0?(d[1]<0?"↑":"↓"):d[1]==0?(d[0]<0?"←":"→"):d[1]<0?(d[0]<0?"↖":"↗"):(d[0]<0?"↙":"↘");}
        };
    }
    /** Tenths as text: 0 → "0", -10 → "-1", 3 → "+0.3", 15 → "+1.5". */
    static String value(int tenths){
        if(tenths==0)return "0";
        String s=(tenths<0?"-":"+")+Math.abs(tenths)/10;
        return Math.abs(tenths)%10==0?s:s+"."+Math.abs(tenths)%10;
    }
    /** Board text: "1↓ -1 · 2◎ +0.3", or "없음". */
    String rewardLabel(){
        var out=new StringBuilder();
        for(int k=0;k<markers.size();k++){
            var m=markers.get(k);
            for(int i=0;i<m.kind().directions.length;i++)if(m.rewards[i]!=0){
                if(out.length()>0)out.append(" · ");
                out.append(k+1).append(symbol(m.kind(),i)).append(' ').append(value(m.rewards[i]));
            }
        }
        return out.length()==0?"없음":out.toString();
    }
    /** Same markers with new per-direction rewards (one array per marker, in order); positions unchanged. */
    MarkerLayout withRewards(List<byte[]> rewards){
        var out=new MarkerLayout();
        for(int i=0;i<markers.size();i++){
            var m=markers.get(i);
            out.markers.add(new Marker(m.kind(),m.x(),m.y(),m.radius(),m.patch(),m.size(),m.hold(),m.gap(),i<rewards.size()?rewards.get(i):m.rewards()));
        }
        return out;
    }
    String encode(){
        boolean rewarded=markers.stream().anyMatch(Marker::rewarded);
        boolean legacy=!rewarded&&markers.stream().allMatch(Marker::defaults)&&slots()<=17;
        int version=rewarded?3:legacy?1:2;
        ByteBuffer b=ByteBuffer.allocate(8+markers.size()*(legacy?91:103)+(rewarded?slots():0));b.putInt(version).putInt(markers.size());
        for(var m:markers){
            b.putInt(m.kind().ordinal()).putFloat(m.x()).putFloat(m.y()).putFloat(m.radius()).put(m.patch());
            if(!legacy)b.putInt(m.size()).putInt(m.hold()).putInt(m.gap());
            if(rewarded)b.put(m.rewards);
        }
        return Base64.getEncoder().encodeToString(b.array());
    }
    static MarkerLayout decode(String data){
        var out=new MarkerLayout();if(data==null||data.length()>4096)return out;
        try{
            var b=ByteBuffer.wrap(Base64.getDecoder().decode(data));int version=b.getInt();if(version<1||version>3)return new MarkerLayout();
            int n=b.getInt();if(n<0||n>LIMIT||(version<3&&b.remaining()!=n*(version==1?91:103))||(version==3&&b.remaining()<n*103))return new MarkerLayout();
            for(int i=0;i<n;i++){
                int k=b.getInt();float x=b.getFloat(),y=b.getFloat(),r=b.getFloat();byte[] p=new byte[75];b.get(p);
                int size=version>=2?b.getInt():DEFAULT_SIZE,hold=version>=2?b.getInt():DEFAULT_HOLD,gap=version>=2?b.getInt():DEFAULT_GAP;
                if(k<0||k>=Kind.values().length)return new MarkerLayout();
                byte[] rewards=null;
                if(version==3){
                    rewards=new byte[Kind.values()[k].directions.length];b.get(rewards);
                    for(byte v:rewards)if(v<REWARD_MIN||v>REWARD_MAX)return new MarkerLayout();
                }
                if(!out.add(new Marker(Kind.values()[k],x,y,r,p,size,hold,gap,rewards))||(version==1&&out.slots()>17))return new MarkerLayout();
            }
            if(b.remaining()!=0)return new MarkerLayout();
        }catch(RuntimeException e){return new MarkerLayout();}
        return out;
    }
    String identity(){
        var policy=new MarkerLayout();
        for(var m:markers)policy.add(new Marker(m.kind(),m.x(),m.y(),m.radius(),m.patch(),DEFAULT_SIZE,m.kind()==Kind.HOLD?m.hold():DEFAULT_HOLD,m.kind()==Kind.DOUBLE?m.gap():DEFAULT_GAP));
        return Integer.toHexString(policy.encode().hashCode());
    }
}