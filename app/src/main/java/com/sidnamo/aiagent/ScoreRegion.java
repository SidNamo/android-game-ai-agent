package com.sidnamo.aiagent;

import java.util.List;
import java.util.Locale;

/** A user-drawn rectangle (normalized to the game window) whose OCR digits are read as the score. */
final class ScoreRegion {
    /** OCR word with its line text; coordinates normalized to the game window (0..1). */
    record Token(String text,String line,float left,float top,float right,float bottom){
        float cx(){return (left+right)/2;}
        float cy(){return (top+bottom)/2;}
        float height(){return bottom-top;}
    }
    enum Kind { VALUE, MISSING, AMBIGUOUS }
    record Reading(Kind kind,int value){
        static final Reading MISSING_READING=new Reading(Kind.MISSING,0);
        static final Reading AMBIGUOUS_READING=new Reading(Kind.AMBIGUOUS,0);
        boolean present(){return kind==Kind.VALUE;}
    }
    record Rect(float left,float top,float right,float bottom){
        boolean valid(){
            return Float.isFinite(left)&&Float.isFinite(top)&&Float.isFinite(right)&&Float.isFinite(bottom)&&
                left>=0&&top>=0&&right<=1&&bottom<=1&&right-left>=.02f&&bottom-top>=.015f&&right-left<=.8f&&bottom-top<=.5f;
        }
        boolean contains(float x,float y){return x>=left&&x<=right&&y>=top&&y<=bottom;}
        String encode(){return String.format(Locale.ROOT,"1:%.4f,%.4f,%.4f,%.4f",left,top,right,bottom);}
        static Rect decode(String s){
            if(s==null||!s.startsWith("1:")||s.length()>80)return null;
            try{
                String[] p=s.substring(2).split(",");if(p.length!=4)return null;
                Rect r=new Rect(Float.parseFloat(p[0]),Float.parseFloat(p[1]),Float.parseFloat(p[2]),Float.parseFloat(p[3]));
                return r.valid()?r:null;
            }catch(RuntimeException e){return null;}
        }
    }
    static final String NUMBER="(?:\\d{1,7}|\\d{1,3}(?:,\\d{3}){1,2})";
    /**
     * Exactly one integer token whose centre lies inside the rectangle; otherwise MISSING (none) or
     * AMBIGUOUS (several numbers, mixed digit/letter tokens, or clock-like values).
     */
    static Reading read(List<Token> tokens,Rect region){
        if(region==null||tokens==null)return Reading.MISSING_READING;
        Integer value=null;
        for(Token t:tokens){
            if(t==null||t.text()==null||!region.contains(t.cx(),t.cy()))continue;
            String s=t.text().trim();
            if(!s.matches(".*\\d.*"))continue;
            if(!s.matches(NUMBER))return Reading.AMBIGUOUS_READING;
            if(value!=null)return Reading.AMBIGUOUS_READING;
            value=Integer.parseInt(s.replace(",",""));
        }
        return value==null?Reading.MISSING_READING:new Reading(Kind.VALUE,value);
    }

    // ---- 1.0.11: dedicated region OCR (crop + upscale + contrast) and lenient digit reading ----
    /** Why a region reading has (or has no) value; shown to the user. */
    enum Reason { VALUE, NO_TEXT, NOT_NUMBER, MIXED, SEVERAL, TOO_LONG, OCR_FAILED, MISMATCH, UNKNOWN_GLYPH }
    /** Lenient region result: the reading, the reason, and the raw text OCR saw inside the region. */
    record Result(Reading reading,Reason reason,String raw){
        static Result failed(){return new Result(Reading.MISSING_READING,Reason.OCR_FAILED,"");}
    }
    /** Pixel crop of the window screenshot plus the upscale factor used for the region OCR image. */
    record Crop(int x,int y,int w,int h,float scale){
        int outW(){return Math.max(1,Math.round(w*scale));}
        int outH(){return Math.max(1,Math.round(h*scale));}
        /** Maps a box in the scaled crop image back to window-normalized coordinates. */
        Token token(String text,String line,float l,float t,float r,float b,int winW,int winH){
            return new Token(text,line,(x+l/scale)/winW,(y+t/scale)/winH,(x+r/scale)/winW,(y+b/scale)/winH);
        }
        /** The region itself inside the (unscaled) crop, in crop pixels: {x0,y0,x1,y1}. */
        int[] inner(Rect region,int winW,int winH){
            int x0=Math.round(region.left()*winW)-x,y0=Math.round(region.top()*winH)-y;
            int x1=Math.round(region.right()*winW)-x,y1=Math.round(region.bottom()*winH)-y;
            return new int[]{Math.max(0,Math.min(w,x0)),Math.max(0,Math.min(h,y0)),Math.max(0,Math.min(w,x1)),Math.max(0,Math.min(h,y1))};
        }
    }
    static final float MARGIN=.15f;
    static final int TARGET_HEIGHT=128,MIN_HEIGHT=96,MAX_HEIGHT=160,MAX_WIDTH=1600;
    /**
     * Region plus {@link #MARGIN} on each side, clipped to the window; scaled so the region itself is
     * {@link #TARGET_HEIGHT} px high (kept between MIN_HEIGHT and MAX_HEIGHT when already in range).
     */
    static Crop crop(Rect region,int winW,int winH){
        if(region==null||!region.valid()||winW<=0||winH<=0)return null;
        float mw=(region.right()-region.left())*MARGIN,mh=(region.bottom()-region.top())*MARGIN;
        int x0=Math.max(0,(int)Math.floor((region.left()-mw)*winW)),y0=Math.max(0,(int)Math.floor((region.top()-mh)*winH));
        int x1=Math.min(winW,(int)Math.ceil((region.right()+mw)*winW)),y1=Math.min(winH,(int)Math.ceil((region.bottom()+mh)*winH));
        if(x1-x0<4||y1-y0<4)return null;
        float regionH=Math.max(1f,(region.bottom()-region.top())*winH);
        float scale=regionH<MIN_HEIGHT||regionH>MAX_HEIGHT?TARGET_HEIGHT/regionH:1f;
        scale=Math.min(scale,(float)MAX_WIDTH/(x1-x0));
        // ML Kit needs at least 32 px in each dimension.
        scale=Math.max(scale,32f/Math.min(x1-x0,y1-y0));
        return new Crop(x0,y0,x1-x0,y1-y0,scale);
    }
    /** Grayscale and stretch contrast (2nd..98th percentile to 0..255) in place. */
    static void enhance(int[] argb){
        if(argb==null||argb.length==0)return;
        int[] hist=new int[256];int[] lum=new int[argb.length];
        for(int i=0;i<argb.length;i++){
            int c=argb[i];int y=(299*((c>>16)&255)+587*((c>>8)&255)+114*(c&255))/1000;
            lum[i]=y;hist[y]++;
        }
        int cut=argb.length/50,lo=0,hi=255,acc=0;
        for(int v=0;v<256;v++){acc+=hist[v];if(acc>cut){lo=v;break;}}
        acc=0;for(int v=255;v>=0;v--){acc+=hist[v];if(acc>cut){hi=v;break;}}
        int span=hi-lo;
        for(int i=0;i<argb.length;i++){
            int y=span<8?lum[i]:Math.max(0,Math.min(255,(lum[i]-lo)*255/span));
            argb[i]=0xff000000|(y<<16)|(y<<8)|y;
        }
    }
    /** Common OCR confusions in blocky/outlined score fonts; -1 when the character is not digit-like. */
    static int digitOf(char c){
        if(c>='0'&&c<='9')return c-'0';
        return switch(c){
            case 'O','o','D','Q' -> 0;
            case 'l','I','|','i','!' -> 1;
            case 'Z','z' -> 2;
            case 'S','s' -> 5;
            case 'G','b' -> 6;
            case 'B' -> 8;
            case 'g','q' -> 9;
            default -> -1;
        };
    }
    /** Mapped digits of a token, "" for a non-number word, null for digits mixed with other characters. */
    static String digits(String token){
        String s=token==null?"":token.trim();
        if(s.matches("\\d{1,3}(?:,\\d{3})+"))s=s.replace(",","");
        boolean real=false,word=false;StringBuilder out=new StringBuilder();
        for(int i=0;i<s.length();i++){
            char c=s.charAt(i);int d=digitOf(c);
            if(c>='0'&&c<='9')real=true;
            if(d<0)word=true;else out.append((char)('0'+d));
        }
        if(word)return real?null:"";
        return out.toString();
    }
    /**
     * Lenient reading of OCR words inside the region (region OCR only; the automatic and label paths keep
     * the strict rules). Each word is mapped with {@link #digitOf}; words with no digit and other letters
     * (e.g. "SCORE") are ignored, digits mixed with other characters are rejected. Adjacent number pieces
     * on one line closer than ~0.8 digit height are joined ("1 2" -> 12); separate numbers are AMBIGUOUS.
     */
    static Result readLenient(List<Token> tokens,Rect region){
        if(region==null||tokens==null)return new Result(Reading.MISSING_READING,Reason.NO_TEXT,"");
        var inside=new java.util.ArrayList<Token>();
        for(Token t:tokens)if(t!=null&&t.text()!=null&&!t.text().isBlank()&&region.contains(t.cx(),t.cy()))inside.add(t);
        StringBuilder rawText=new StringBuilder();
        for(Token t:inside){if(rawText.length()>0)rawText.append(' ');rawText.append(t.text().trim());}
        String raw=rawText.toString();
        if(inside.isEmpty())return new Result(Reading.MISSING_READING,Reason.NO_TEXT,"");
        var numbers=new java.util.ArrayList<StringBuilder>();
        Token prev=null;StringBuilder current=null;boolean wordOnly=true;
        for(Token t:inside){
            String d=digits(t.text());
            if(d==null)return new Result(Reading.AMBIGUOUS_READING,Reason.MIXED,raw);
            if(d.isEmpty()){prev=null;current=null;continue;}
            wordOnly=false;
            boolean join=prev!=null&&current!=null&&sameLine(prev,t)&&t.left()-prev.right()<=.8f*Math.max(prev.height(),t.height());
            if(join)current.append(d);else{current=new StringBuilder(d);numbers.add(current);}
            prev=t;
        }
        if(wordOnly)return new Result(Reading.MISSING_READING,Reason.NOT_NUMBER,raw);
        if(numbers.size()>1)return new Result(Reading.AMBIGUOUS_READING,Reason.SEVERAL,raw);
        String n=numbers.get(0).toString();
        if(n.length()>7)return new Result(Reading.AMBIGUOUS_READING,Reason.TOO_LONG,raw);
        return new Result(new Reading(Kind.VALUE,Integer.parseInt(n)),Reason.VALUE,raw);
    }
    private static boolean sameLine(Token a,Token b){
        float overlap=Math.min(a.bottom(),b.bottom())-Math.max(a.top(),b.top());
        return b.left()>=a.left()&&overlap>=.5f*Math.min(a.height(),b.height());
    }
    static final int RAW_MAX=12;
    /** Raw OCR text for display: one line, quotes removed, at most {@link #RAW_MAX} characters. */
    static String clip(String raw){
        String s=raw==null?"":raw.replaceAll("[\\r\\n\\t\"]+"," ").trim();
        return s.length()<=RAW_MAX?s:s.substring(0,RAW_MAX)+"…";
    }
    /** "123" or "인식 못 함 · reason" for the overlay status and the editor check. */
    static String describe(Result r){
        if(r==null)return "-";
        String q=" \""+clip(r.raw())+"\"";
        return switch(r.reason()){
            case VALUE -> String.valueOf(r.reading().value());
            case NO_TEXT -> "인식 못 함 · 영역에 글자 없음";
            case NOT_NUMBER -> "인식 못 함 · 영역 글자"+q;
            case MIXED -> "인식 못 함 · 숫자와 글자 섞임"+q;
            case SEVERAL -> "인식 못 함 · 숫자 여러 개"+q;
            case TOO_LONG -> "인식 못 함 · 숫자 7자리 초과"+q;
            case OCR_FAILED -> "인식 못 함 · 영역 OCR 오류";
            case MISMATCH -> "사용 안 함 · OCR/템플릿 값 다름"+q;
            case UNKNOWN_GLYPH -> "인식 못 함 · 모르는 숫자 모양 (학습 필요)";
        };
    }
    /** Editor "확인" panel text. */
    static String checkMessage(Result r){
        if(r!=null&&r.reason()==Reason.VALUE)return "읽은 값: "+r.reading().value()+" · 맞으면 저장";
        return "확인 결과: "+describe(r)+" · 사각형을 숫자에 맞춰 다시 확인";
    }
    private ScoreRegion(){}
}
