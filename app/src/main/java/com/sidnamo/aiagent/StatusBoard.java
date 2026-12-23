package com.sidnamo.aiagent;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 1.0.14 fixed-item status board. The rows and their order never change; only values do. Momentary
 * messages (delays, errors, saves, refusals …) never replace a row: they are appended to the "recent
 * events" list (newest first, 5 kept, with time). Shared by the overlay and the app's main screen.
 * Pure Java (no Android types) so the text is unit tested; all methods are synchronized because the
 * main screen and the accessibility service may read it at the same time.
 */
final class StatusBoard {
    static final int EVENTS=5;
    static final long REWARD_WINDOW=60_000;
    /** Row labels, in display order. */
    static final List<String> ROWS=List.of("상태","조작","속도·학습","점수","패배","보상","죽음 연출","그리드","학습 범위","보상 설정","경험 저장","발열","판","최근 이벤트");
    record Event(long wall,String text,int count){}
    private record Reward(long wall,double value){}

    private final ZoneId zone;
    private final DateTimeFormatter clock=DateTimeFormatter.ofPattern("HH:mm:ss",Locale.ROOT);
    private String state="중지됨";
    /**
     * 1.0.22: the fast (screen share) and base (screenshot) paths train different models; each keeps its own
     * speed text, model-update count and demonstrations so one never overwrites the other.
     */
    private final Lane fast=new Lane(),base=new Lane();
    private boolean fastOn;
    private static final class Lane{String speed="-",batch="";long learned=-1,demos;}
    /** 1.0.18: why automatic control is (not) running; key is the reason without changing details. */
    private String controlKey="",control="-";
    private String score="점수 없음";
    private Integer scoreValue;
    private int losses;
    private long lastLossWall;
    private String lossEvidence="-",deathNow="";
    private Double lastReward;
    private long lastRewardWall;
    private final ArrayDeque<Reward> rewards=new ArrayDeque<>();
    private String deathDelay="표본 없음";
    private String grid="꺼짐";
    /** 1.0.15: "전체" or "지정 (x%,y% w×h%)" for the current game/window size. */
    private String view="전체";
    /** 1.0.19: device heat level (kept across sessions, it is a device state). */
    private String heat="정상";
    /** 1.0.21: disk experience usage ("3.2GB / 10GB · 12만 개 (중요 4천)"), a device state like heat. */
    private String experience="-";
    /** 1.0.21: per-game reward settings ("점수 +1.0/점 · 죽음 -2.0 · 대기 0.0 · 버튼 1↓ -1"). */
    private String rewardSettings=RewardSettings.DEFAULT.label(null);
    /** 1.0.22: this game's round history ("판 1,234 · 최근100 평균 23.4 · 최고 57 · 직전 12"). */
    private String rounds=EpisodeLog.label(null);
    private final ArrayDeque<Event> events=new ArrayDeque<>();

    StatusBoard(){this(ZoneId.systemDefault());}
    StatusBoard(ZoneId zone){this.zone=zone;}

    /**
     * Momentary messages go to the event list instead of the 상태 row: delays, errors, failures,
     * refusals, cancellations, saves/registrations and one-shot results.
     */
    static boolean momentary(String text){
        if(text==null)return false;
        for(String k:new String[]{"지연","오류","실패","제한","불가","불일치","취소","종료","저장","해제","등록","승인","재시도","금지","거절","완료","평가","변경","없습니다","시간 초과","실행","자동 재시작","새 라운드","다시 시작"})
            if(text.contains(k))return true;
        return false;
    }
    /** First line, trimmed, at most 60 characters. */
    static String firstLine(String text){
        if(text==null)return "";
        String s=text.strip();int nl=s.indexOf('\n');if(nl>=0)s=s.substring(0,nl).strip();
        return s.length()>60?s.substring(0,59)+"…":s;
    }
    /** Any status message: a steady state replaces the 상태 row, a momentary one becomes an event. */
    synchronized void post(String text,long wall){
        String line=firstLine(text);
        if(line.isEmpty())return;
        if(momentary(line))event(line,wall);
        else state=line;
    }
    synchronized void event(String text,long wall){
        String line=firstLine(text);
        if(line.isEmpty())return;
        var last=events.peekFirst();
        if(last!=null&&last.text().equals(line)){events.removeFirst();events.addFirst(new Event(wall,line,last.count()+1));return;}
        events.addFirst(new Event(wall,line,1));
        while(events.size()>EVENTS)events.removeLast();
    }
    /**
     * 1.0.18 fixed 조작 row: "조작 중" or "조작 멈춤: reason". key identifies the reason (details such as
     * "3.2초 전" may change without a new event); a different key also adds a recent event.
     */
    synchronized void control(String key,String detail,long wall){
        String k=key==null?"":key.strip(),d=detail==null||detail.isBlank()?k:detail.strip();
        if(k.isEmpty())return;
        boolean running=RUNNING.equals(k);
        String text=running?d:"조작 멈춤: "+d;
        if(!k.equals(controlKey)){
            boolean was=!controlKey.isEmpty();
            controlKey=k;
            if(running){if(was)event("조작 재개",wall);}
            else event("조작 멈춤: "+k,wall);
        }
        control=text;
    }
    static final String RUNNING="조작 중";
    synchronized String controlKey(){return controlKey;}
    /** Fast (screen share, 64x64 policy) path: speed text, model updates, demonstrations. */
    synchronized void speedFast(String value,long learnedCount,long demonstrations){set(fast,value,learnedCount,demonstrations);fastOn=true;}
    /** 1.0.23 fast path training batch and last update time ("배치 32 · 1회 41ms"); empty hides it. */
    synchronized void batchFast(String text){fast.batch=text==null?"":text;}
    /** Base (screenshot) path. */
    synchronized void speedBase(String value,long learnedCount,long demonstrations){set(base,value,learnedCount,demonstrations);}
    /** Whether the fast path is currently on; off keeps its last values, marked "(꺼짐)". */
    synchronized void fastOn(boolean on){fastOn=on;}
    private static void set(Lane l,String value,long learnedCount,long demonstrations){l.speed=value==null?"-":value;l.learned=learnedCount;l.demos=demonstrations;}
    private static String count(long n){return n<0?"-":String.format(Locale.ROOT,"%,d회",n);}
    private static String lane(Lane l){return l.speed+" · 모델 학습 "+count(l.learned)+(l.batch.isEmpty()?"":" · "+l.batch)+" · 시범 "+l.demos;}
    /** label: "[지정 영역] 123" / "[자동 12%,5%] 7" / "인식 못 함 · 숫자 여러 개 \"1 2\"" …; value may be null. */
    synchronized void score(String label,Integer value){score=label==null||label.isEmpty()?"점수 없음":label;scoreValue=value;}
    synchronized void loss(long wall,String evidence){
        losses++;lastLossWall=wall;lossEvidence=evidence==null||evidence.isEmpty()?"-":evidence;
        event("패배 "+losses+" · "+lossEvidence,wall);
    }
    /** Current death-region reading shown with the loss row ("현재 불일치 0.31 (기준 0.05)"). */
    synchronized void deathNow(String text){deathNow=text==null?"":text;}
    synchronized void reward(double value,long wall){
        if(!Double.isFinite(value)||value==0)return;
        lastReward=value;lastRewardWall=wall;rewards.addLast(new Reward(wall,value));
        while(rewards.size()>2000)rewards.removeFirst();
    }
    synchronized void deathDelay(String text){deathDelay=text==null||text.isEmpty()?"표본 없음":text;}
    synchronized void grid(String text){grid=text==null||text.isEmpty()?"꺼짐":text;}
    /** Accepts the value ("전체") or the full {@link LearningView#label} ("학습 범위: 전체"). */
    synchronized void view(String text){
        String v=text==null?"":text.strip();
        if(v.startsWith("학습 범위:"))v=v.substring("학습 범위:".length()).strip();
        view=v.isEmpty()?"전체":v;
    }
    synchronized void rewardSettings(String text){rewardSettings=text==null||text.isEmpty()?RewardSettings.DEFAULT.label(null):text;}
    synchronized void experience(String text){experience=text==null||text.isEmpty()?"-":text;}
    synchronized void rounds(String text){rounds=text==null||text.isEmpty()?EpisodeLog.label(null):text;}
    synchronized void heat(String text){heat=text==null||text.isEmpty()?"정상":text;}
    synchronized int losses(){return losses;}
    /** Called when a new session starts: counters restart, events are kept. */
    synchronized void reset(){
        state="게임 화면 대기 중";set(fast,"-",-1,0);fast.batch="";set(base,"-",-1,0);fastOn=false;controlKey="";control="-";score="점수 없음";scoreValue=null;losses=0;lastLossWall=0;lossEvidence="-";deathNow="";
        lastReward=null;lastRewardWall=0;rewards.clear();deathDelay="표본 없음";grid="꺼짐";view="전체";
    }
    synchronized List<Event> events(){return List.copyOf(events);}

    private String time(long wall){return clock.format(Instant.ofEpochMilli(wall).atZone(zone));}
    private static String signed(double v){return String.format(Locale.ROOT,"%+.2f",v);}

    /** The fourteen rows, always in {@link #ROWS} order; the last row is followed by exactly 5 event lines. */
    synchronized List<String> rows(long wall){
        while(!rewards.isEmpty()&&wall-rewards.peekFirst().wall()>REWARD_WINDOW)rewards.removeFirst();
        double plus=0,minus=0;
        for(var r:rewards)if(wall-r.wall()>=0){if(r.value()>0)plus+=r.value();else minus+=r.value();}
        var out=new ArrayList<String>();
        out.add("상태: "+state);
        out.add("조작: "+control);
        // Model updates (학습 n회) are not rounds (판 row): different counters.
        out.add("속도·학습: 고속 "+(fast.learned<0&&fast.speed.equals("-")?"-":lane(fast)+(fastOn?"":" (꺼짐)"))+" | 기본 "+(base.learned<0&&base.speed.equals("-")?"-":lane(base)));
        out.add("점수: "+score);
        out.add("패배: "+losses+"회 · 마지막 "+(lastLossWall==0?"-":time(lastLossWall))+" · 근거 "+lossEvidence+(deathNow.isEmpty()?"":" · "+deathNow));
        out.add("보상: 마지막 "+(lastReward==null?"-":signed(lastReward)+" ("+time(lastRewardWall)+")")
            +String.format(Locale.ROOT," · 최근 1분 +합 %.2f · -합 %.2f",plus,minus));
        out.add("죽음 연출: "+deathDelay);
        out.add("그리드: "+grid);
        out.add("학습 범위: "+view);
        out.add("보상 설정: "+rewardSettings);
        out.add("경험 저장: "+experience);
        out.add("발열: "+heat);
        out.add("판: "+rounds);
        out.add("최근 이벤트:");
        var list=new ArrayList<>(events);
        for(int i=0;i<EVENTS;i++){
            if(i<list.size()){var e=list.get(i);out.add(" "+time(e.wall())+" "+e.text()+(e.count()>1?" (x"+e.count()+")":""));}
            else out.add(" -");
        }
        return out;
    }
    synchronized String render(long wall){return String.join("\n",rows(wall));}
    /** Folded one-liner: "패배 n · 점수 n · 학습 n". */
    synchronized String collapsed(){
        return "패배 "+losses+" · 점수 "+(scoreValue==null?"-":scoreValue.toString())+" · 학습 "+(fastOn||base.learned<0?(fast.learned<0?"-":Long.toString(fast.learned)):Long.toString(base.learned));
    }
}
