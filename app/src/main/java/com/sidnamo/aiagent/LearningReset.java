package com.sidnamo.aiagent;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 1.0.24 "이 게임 학습 초기화": which files belong to the learning state of one game profile
 * (package + game-window size, {@link LearningView#profile}).
 *
 * <p>Deleted (this profile only): fast_v2/&lt;key&gt; (fast model, checkpoint, replay and the 1.0.21
 * disk experience under exp/), shot_v1/&lt;key&gt; (screenshot-lane model/checkpoint/replay of the base,
 * canvas and tap policies) and the game_v3_&lt;key&gt; preferences (planner, strategy memory, review,
 * best/rounds); optionally episodes_v1/&lt;profile&gt;.bin (round history / graph).
 *
 * <p>Kept: markers, score region and digit templates, death region, learning view, reward settings,
 * app settings (agent_settings_v3, batch, capacity), the cross-game memory (agent_common_v1) and every
 * other game. Those live in other preference files / directories and are never listed here.
 *
 * <p>Every model key starts with the profile followed by "_" and ends with "_conv1" (fast lane) or
 * "_s64" (screenshot lane), optionally followed by the learning-view suffix "_v" + 12 digits.
 */
final class LearningReset {
    static final String PREFS_PREFIX="game_v3_", EPISODES="episodes_v1";
    private static final Pattern KEY=Pattern.compile("[A-Za-z0-9._-]{1,220}");
    private static final Pattern MODEL=Pattern.compile(".*(?:_conv1|_s64)(_v\\d{12})?");
    private static final Pattern PROFILE=Pattern.compile("[A-Za-z0-9._]+_\\d+x\\d+");

    static boolean validProfile(String profile){return profile!=null&&profile.length()<=200&&PROFILE.matcher(profile).matches();}

    /** "" (whole window) or "_v…" of a model key; null when the key is not a model key. */
    static String viewSuffix(String key){
        if(key==null)return null;
        Matcher m=MODEL.matcher(key);
        if(!m.matches())return null;
        return m.group(1)==null?"":m.group(1);
    }
    /**
     * Whether a model key belongs to this profile. view: null = every learning view of the game,
     * otherwise only keys of that view suffix ("" = whole window).
     */
    static boolean owns(String profile,String key,String view){
        if(!validProfile(profile)||key==null||!KEY.matcher(key).matches()||!key.startsWith(profile+"_"))return false;
        String rest=key.substring(profile.length()+1);
        if(rest.isEmpty()||Character.isDigit(rest.charAt(0))&&rest.matches("\\d+x\\d+_.*"))return false; // a longer window size is another profile
        String suffix=viewSuffix(key);
        if(suffix==null)return false;
        return view==null||view.equals(suffix);
    }

    /** What one reset removes. dirs: model directories; prefs: preference names (without .xml); files: plain files. */
    record Plan(List<File> dirs,List<String> prefs,List<File> files){
        int models(){return dirs.size()+prefs.size();}
    }
    static Plan plan(File filesDir,File prefsDir,String profile,String view,boolean graph){
        var dirs=new ArrayList<File>();var prefs=new ArrayList<String>();var files=new ArrayList<File>();
        if(!validProfile(profile))return new Plan(dirs,prefs,files);
        for(String root:new String[]{FastModelStore.ROOT,GameStore.ROOT}){
            File[] keys=new File(filesDir,root).listFiles();
            if(keys!=null)for(File k:keys)if(k.isDirectory()&&owns(profile,k.getName(),view))dirs.add(k);
        }
        File[] xml=prefsDir==null?null:prefsDir.listFiles();
        if(xml!=null)for(File f:xml){
            String n=f.getName();
            if(!n.startsWith(PREFS_PREFIX)||!n.endsWith(".xml"))continue;
            String name=n.substring(0,n.length()-4);
            if(owns(profile,name.substring(PREFS_PREFIX.length()),view))prefs.add(name);
        }
        if(graph){
            File e=episodeFile(filesDir,profile);
            files.add(e);files.add(new File(e.getPath()+".tmp"));
        }
        dirs.sort(null);prefs.sort(null);
        return new Plan(dirs,prefs,files);
    }
    static File episodeFile(File filesDir,String profile){
        return new File(new File(filesDir,EPISODES),profile.replaceAll("[^A-Za-z0-9._-]","_")+".bin");
    }
    /** Learning views (suffixes) that have stored models for this profile, sorted; "" = whole window. */
    static List<String> views(File filesDir,File prefsDir,String profile){
        var p=plan(filesDir,prefsDir,profile,null,false);
        var out=new java.util.TreeSet<String>();
        for(var d:p.dirs())out.add(viewSuffix(d.getName()));
        for(var n:p.prefs())out.add(viewSuffix(n.substring(PREFS_PREFIX.length())));
        return new ArrayList<>(out);
    }
    static long bytes(Plan p,File prefsDir){
        long n=0;
        for(var d:p.dirs())n+=size(d);
        for(var f:p.files())n+=size(f);
        if(prefsDir!=null)for(var s:p.prefs()){n+=size(new File(prefsDir,s+".xml"));n+=size(new File(prefsDir,s+".bak"));}
        return n;
    }
    static long size(File f){
        if(f==null||!f.exists())return 0;
        if(f.isFile())return f.length();
        long n=0;File[] c=f.listFiles();
        if(c!=null)for(var x:c)n+=size(x);
        return n;
    }
    /** Deletes the directories and files of a plan (preferences are cleared by the caller); bytes removed. */
    static long delete(Plan p){
        long n=0;
        for(var d:p.dirs())n+=deleteTree(d);
        for(var f:p.files())n+=deleteTree(f);
        return n;
    }
    static long deleteTree(File f){
        if(f==null||!f.exists())return 0;
        long n=0;
        if(f.isDirectory()){File[] c=f.listFiles();if(c!=null)for(var x:c)n+=deleteTree(x);}
        long len=f.isFile()?f.length():0;
        if(f.delete())n+=len;
        return n;
    }
    static String gb(long bytes){return String.format(Locale.ROOT,"%.2f GB",Math.max(0,bytes)/(double)(1L<<30));}
    /** Board event: "학습 초기화 완료 · 모델/경험 1.23 GB 삭제". */
    static String done(long bytes){return "학습 초기화 완료 · 모델/경험 "+gb(bytes)+" 삭제";}
    /** Confirmation text: what goes and what stays. */
    static String explanation(){
        return "지우는 것 (이 게임만): 고속 학습 모델·체크포인트·리플레이, 디스크 경험 저장소, 스크린샷 경로 학습 모델·전략 기억·탭 학습, 최고점/판 수 기록\n"
            +"남는 것: 버튼(마커) 지정, 점수 영역·숫자 템플릿, 죽음 영역, 학습 범위, 보상 설정, 앱 전체 설정(배치·저장 용량 등), 게임 간 공통 경험, 다른 게임 데이터";
    }
    private LearningReset(){}
}
