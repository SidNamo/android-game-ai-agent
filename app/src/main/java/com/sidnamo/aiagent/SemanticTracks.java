package com.sidnamo.aiagent;

import java.util.List;

/** Associate a VLM box with a unique local track from the exact request frame. */
final class SemanticTracks {
    record Binding(int player,int hazard,long capturedAt){}
    record View(RegionTracker.Region player,RegionTracker.Region hazard){
        String summary(){
            if(player==null&&hazard==null)return "역할 추적 미확인";
            String p=player==null?"?":Integer.toString(player.id());
            String h=hazard==null?"?":Integer.toString(hazard.id());
            String distance=player==null||hazard==null?"":String.format(java.util.Locale.ROOT," / 화면 거리 %.2f",
                Math.hypot(player.x()-hazard.x(),player.y()-hazard.y()));
            return "플레이어 #"+p+" / 위험 #"+h+distance;
        }
    }
    static Binding bind(SemanticHint.Result result,List<RegionTracker.Region> snapshot,long capturedAt){
        if(result==null)return new Binding(0,0,capturedAt);
        int p=unique(result.playerBox(),snapshot),h=unique(result.hazardBox(),snapshot);
        if(p!=0&&p==h){p=0;h=0;}
        return new Binding(p,h,capturedAt);
    }
    private static int unique(SemanticHint.Box box,List<RegionTracker.Region> tracks){
        if(box==null)return 0;
        int id=0;
        for(var r:tracks)if(box.contains(r.x(),r.y())){
            if(id!=0)return 0;
            id=r.id();
        }
        return id;
    }
    static View view(Binding binding,List<RegionTracker.Region> visible,long now){
        if(binding==null||now<binding.capturedAt()||now-binding.capturedAt()>90_000)return new View(null,null);
        RegionTracker.Region p=null,h=null;
        for(var r:visible){if(r.id()==binding.player())p=r;if(r.id()==binding.hazard())h=r;}
        return new View(p,h);
    }
    private SemanticTracks(){}
}