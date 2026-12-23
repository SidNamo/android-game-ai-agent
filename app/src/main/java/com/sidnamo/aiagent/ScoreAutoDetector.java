package com.sidnamo.aiagent;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Finds an unlabelled on-screen score from OCR numbers alone. A candidate must stay at one place,
 * be visible in most observations, rise in small steps, never fall except a reset to ~0, and be the
 * only such number on screen. Numbers next to any word (currency, level, time, best, price, ...),
 * clock/fraction/multiplier formats and numbers that rise on every observation (clock-like) are not
 * used. Two qualifying numbers abstain unless exactly one of them has shown a reset to ~0 (a score
 * restarts with the round; a wallet does not). Abstaining means no reward, as before.
 */
final class ScoreAutoDetector {
    record Result(boolean accepted,Integer value,float x,float y,int candidates,String reason){
        static Result none(int candidates,String reason){return new Result(false,null,0,0,candidates,reason);}
    }
    private static final Pattern NUMBER=Pattern.compile(ScoreRegion.NUMBER);
    private static final Pattern WORDY=Pattern.compile(".*[\\p{L}$€¥₩%/:×xX+*#].*");
    static final int WINDOW=20, MIN_OBSERVATIONS=6, MIN_INCREASES=2, DROP_AFTER=6, DROP_ACCEPTED_AFTER=10;
    private static final class Track {
        final int id;float x,y,h;
        final ArrayDeque<Integer> ring=new ArrayDeque<>();
        int missing,resets,lifetime;Integer last;
        Track(int id,ScoreRegion.Token t){this.id=id;x=t.cx();y=t.cy();h=t.height();}
        void push(Integer v){
            ring.addLast(v==null?Integer.MIN_VALUE:v);if(ring.size()>WINDOW)ring.removeFirst();lifetime++;
            if(v==null){missing++;return;}
            missing=0;
            if(last!=null&&v<last&&resetLike(v,last))resets++;
            last=v;
        }
    }
    static boolean resetLike(int value,int previous){return value<previous&&(value<=2||value<=previous/10&&value<=10);}
    private final List<Track> tracks=new ArrayList<>();
    private int nextId=1,accepted=-1;
    void clear(){tracks.clear();accepted=-1;}
    int acceptedId(){return accepted;}

    /** True for a standalone integer with no word, unit or symbol beside it on the same row. */
    static boolean candidate(ScoreRegion.Token t,List<ScoreRegion.Token> all){
        if(t==null||t.text()==null||t.line()==null)return false;
        String s=t.text().trim();
        if(!NUMBER.matcher(s).matches()||!t.line().trim().equals(s)||t.height()<.01f)return false;
        float h=Math.max(t.height(),.01f);
        for(var o:all){
            if(o==t||o==null||o.text()==null)continue;
            boolean row=Math.abs(o.cy()-t.cy())<=.6f*h;
            float gap=Math.max(o.left()-t.right(),t.left()-o.right());
            if(row&&gap<=4*h&&(WORDY.matcher(o.text()).matches()||!o.text().trim().matches("\\d[\\d,]*")))return false;
            // A number stacked directly under/over a label (e.g. "BEST" above "52") is labelled too.
            boolean column=Math.abs(o.cx()-t.cx())<=1.5f*h&&Math.abs(o.cy()-t.cy())<=1.6f*h;
            if(column&&WORDY.matcher(o.text()).matches())return false;
        }
        return true;
    }
    private record Stats(int seen,int small,int big,int down,int increases,int compared){}
    private static Stats stats(Track t){
        int seen=0,small=0,big=0,down=0,inc=0,compared=0;Integer prev=null;
        for(int raw:t.ring){
            if(raw==Integer.MIN_VALUE)continue;
            seen++;
            if(prev!=null){
                compared++;
                if(raw>prev){inc++;if(raw-prev<=Math.max(25,prev/4))small++;else big++;}
                else if(raw<prev&&!resetLike(raw,prev))down++;
            }
            prev=raw;
        }
        return new Stats(seen,small,big,down,inc,compared);
    }
    private static boolean stable(Stats s){return s.big()==0&&s.down()==0;}
    private static boolean clockLike(Stats s){return s.compared()>=7&&s.increases()>=s.compared()*.9;}
    private static boolean eligible(Track t){
        Stats s=stats(t);
        return t.ring.size()>=MIN_OBSERVATIONS&&s.seen()>=t.ring.size()*.75&&s.small()>=MIN_INCREASES&&stable(s)&&!clockLike(s);
    }
    Result observe(List<ScoreRegion.Token> tokens){
        List<ScoreRegion.Token> numbers=new ArrayList<>();
        if(tokens!=null)for(var t:tokens)if(candidate(t,tokens))numbers.add(t);
        if(numbers.size()>12)numbers=numbers.subList(0,12);
        boolean[] used=new boolean[numbers.size()];
        for(Track tr:tracks){
            int best=-1;float bestD=Float.MAX_VALUE;
            for(int i=0;i<numbers.size();i++){
                if(used[i])continue;var n=numbers.get(i);
                float dx=Math.abs(n.cx()-tr.x),dy=Math.abs(n.cy()-tr.y);
                if(dx<=Math.max(.04f,2.5f*tr.h)&&dy<=Math.max(.02f,.6f*tr.h)&&n.height()>=tr.h*.6f&&n.height()<=tr.h*1.6f&&dx+dy<bestD){best=i;bestD=dx+dy;}
            }
            if(best<0){tr.push(null);continue;}
            used[best]=true;var n=numbers.get(best);
            tr.x=n.cx();tr.y=n.cy();tr.h=n.height();
            tr.push(Integer.parseInt(n.text().trim().replace(",","")));
        }
        tracks.removeIf(t->t.missing>(t.id==accepted?DROP_ACCEPTED_AFTER:DROP_AFTER));
        if(tracks.stream().noneMatch(t->t.id==accepted))accepted=-1;
        for(int i=0;i<numbers.size()&&tracks.size()<16;i++)if(!used[i]){
            Track t=new Track(nextId++,numbers.get(i));t.push(Integer.parseInt(numbers.get(i).text().trim().replace(",","")));tracks.add(t);
        }
        List<Track> ok=new ArrayList<>();
        for(Track t:tracks)if(eligible(t))ok.add(t);
        Track chosen=null;
        Track current=null;for(Track t:tracks)if(t.id==accepted)current=t;
        if(current!=null){Stats cs=stats(current);if(!stable(cs)||clockLike(cs)){accepted=-1;current=null;}}
        List<Track> rivals=new ArrayList<>();
        for(Track t:ok)if(current==null||t.id!=current.id)rivals.add(t);
        if(current!=null&&rivals.isEmpty())chosen=current;
        else{
            List<Track> pool=new ArrayList<>(rivals);if(current!=null)pool.add(current);
            if(pool.size()==1)chosen=pool.get(0);
            else if(pool.size()>1){
                Track reset=null;int withReset=0;
                for(Track t:pool)if(t.resets>0){withReset++;reset=t;}
                if(withReset==1)chosen=reset;
                else{accepted=-1;return Result.none(pool.size(),"점수 후보 "+pool.size()+"개 · 사용 안 함");}
            }
        }
        if(chosen==null){accepted=-1;return Result.none(0,tracks.isEmpty()?"숫자 없음":"점수 후보 확인 중");}
        accepted=chosen.id;
        int raw=chosen.ring.peekLast();
        return new Result(true,raw==Integer.MIN_VALUE?null:raw,chosen.x,chosen.y,1,"자동 점수");
    }
}
