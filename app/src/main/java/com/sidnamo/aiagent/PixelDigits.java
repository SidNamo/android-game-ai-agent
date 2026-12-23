package com.sidnamo.aiagent;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 1.0.16 score-region background removal and per-game pixel-font digit templates. Pure Java (ARGB int
 * arrays, no Android types) so every rule is unit tested.
 *
 * <p>Background removal: the region crop is keyed for a glyph colour (bright, low-saturation "white"
 * first; plus the most outline-adjacent other colour). Keyed pixels are split into 8-connected
 * components; components touching the crop edge, centred outside the region, tiny, or wider than a
 * digit are dropped; when some components are surrounded by a dark outline only those are kept; the
 * tallest component and the ones of similar height on the same line are the glyphs.
 *
 * <p>Templates: each glyph is fitted (aspect kept) into a {@value #GW}x{@value #GH} cell grid and compared
 * with the stored examples by the fraction of differing cells. A glyph is known only when the closest
 * example is near ({@value #KNOWN}) and clearly closer than the closest example of any other digit;
 * one unknown or ambiguous glyph makes the whole template reading unusable.
 */
final class PixelDigits {
    static final int GW=16,GH=24,CELLS=GW*GH;
    static final int MAX_PER_DIGIT=6,MAX_GLYPHS=7;
    static final float KNOWN=.15f,SEPARATION=.04f,DUPLICATE=.02f,OUTLINED=.6f;

    record Image(int w,int h,int[] argb){}
    /** Glyph bounding box in crop pixels (right/bottom exclusive) and its normalized cells. */
    record Glyph(int left,int top,int right,int bottom,boolean[] cells){
        int width(){return right-left;}
        int height(){return bottom-top;}
    }
    enum Key { WHITE, COLOR, NONE }
    /**
     * Result of background removal. clean: only the glyph pixels (crop size). noise: share of keyed
     * pixels inside the region that are not glyphs. coverage: glyph box area / region area. groups:
     * number of separate digit runs on the line (more than one = several numbers).
     */
    record Segmentation(int w,int h,boolean[] clean,List<Glyph> glyphs,int groups,float noise,float coverage,Key key,int color,
                        int ix0,int iy0,int ix1,int iy1){
        boolean empty(){return glyphs.isEmpty();}
        /** The rectangle is much larger than the number (glyphs cover little of it, or much other bright stuff). */
        boolean tooLarge(){return !glyphs.isEmpty()&&(coverage<.12f||noise>.6f);}
        static Segmentation none(int w,int h){return new Segmentation(w,h,new boolean[Math.max(0,w*h)],List.of(),0,0,0,Key.NONE,0,0,0,w,h);}
    }

    private static int lum(int c){return (299*((c>>16)&255)+587*((c>>8)&255)+114*(c&255))/1000;}
    private static int spread(int c){
        int r=(c>>16)&255,g=(c>>8)&255,b=c&255;
        return Math.max(r,Math.max(g,b))-Math.min(r,Math.min(g,b));
    }
    static boolean white(int c){return lum(c)>=185&&spread(c)<=60;}
    static boolean dark(int c){return lum(c)<80;}

    /**
     * Background removal for a crop (w x h ARGB). The score region itself is [ix0,ix1) x [iy0,iy1) inside
     * the crop (the rest is the OCR margin). Tries the white key and the best outlined colour key and
     * keeps white unless the colour key finds more glyphs.
     */
    static Segmentation segment(int[] argb,int w,int h,int ix0,int iy0,int ix1,int iy1){
        if(argb==null||w<=0||h<=0||argb.length<w*h)return Segmentation.none(Math.max(0,w),Math.max(0,h));
        ix0=Math.max(0,Math.min(w,ix0));ix1=Math.max(ix0,Math.min(w,ix1));
        iy0=Math.max(0,Math.min(h,iy0));iy1=Math.max(iy0,Math.min(h,iy1));
        if(ix1-ix0<4||iy1-iy0<4)return Segmentation.none(w,h);
        boolean[] darkNear=darkNear(argb,w,h,3);
        boolean[] whiteKey=new boolean[w*h];
        for(int i=0;i<w*h;i++)whiteKey[i]=white(argb[i]);
        Segmentation best=components(whiteKey,darkNear,w,h,ix0,iy0,ix1,iy1,Key.WHITE,0xffffffff);
        int color=outlinedColor(argb,darkNear,w,h,ix0,iy0,ix1,iy1);
        if(color!=0){
            boolean[] key=new boolean[w*h];
            for(int i=0;i<w*h;i++)key[i]=near(argb[i],color,36)&&!dark(argb[i]);
            Segmentation other=components(key,darkNear,w,h,ix0,iy0,ix1,iy1,Key.COLOR,color);
            // White is the usual score colour: another colour wins only when it yields more glyphs.
            if(best.glyphs().isEmpty()?!other.glyphs().isEmpty():other.glyphs().size()>best.glyphs().size())best=other;
        }
        return best;
    }
    private static boolean near(int a,int b,int tol){
        return Math.abs(((a>>16)&255)-((b>>16)&255))<=tol&&Math.abs(((a>>8)&255)-((b>>8)&255))<=tol&&Math.abs((a&255)-(b&255))<=tol;
    }
    /** Dark pixels dilated by radius r (box), via an integral image. */
    static boolean[] darkNear(int[] argb,int w,int h,int r){
        int[] sum=new int[(w+1)*(h+1)];
        for(int y=0;y<h;y++){
            int row=0;
            for(int x=0;x<w;x++){row+=dark(argb[y*w+x])?1:0;sum[(y+1)*(w+1)+x+1]=sum[y*(w+1)+x+1]+row;}
        }
        boolean[] out=new boolean[w*h];
        for(int y=0;y<h;y++)for(int x=0;x<w;x++){
            int x0=Math.max(0,x-r),y0=Math.max(0,y-r),x1=Math.min(w,x+r+1),y1=Math.min(h,y+r+1);
            out[y*w+x]=sum[y1*(w+1)+x1]-sum[y0*(w+1)+x1]-sum[y1*(w+1)+x0]+sum[y0*(w+1)+x0]>0;
        }
        return out;
    }
    /**
     * The non-white, non-dark colour (3 bits per channel bucket, mean colour returned) whose pixels inside
     * the region lie next to dark pixels most often: the fill of outlined text in another colour. 0 if
     * no bucket is common enough or outlined enough.
     */
    static int outlinedColor(int[] argb,boolean[] darkNear,int w,int h,int ix0,int iy0,int ix1,int iy1){
        int[] count=new int[512],nearDark=new int[512];long[] r=new long[512],g=new long[512],b=new long[512];
        for(int y=iy0;y<iy1;y++)for(int x=ix0;x<ix1;x++){
            int c=argb[y*w+x];if(dark(c)||white(c))continue;
            int k=(((c>>16)&255)>>5)<<6|(((c>>8)&255)>>5)<<3|((c&255)>>5);
            count[k]++;if(darkNear[y*w+x])nearDark[k]++;
            r[k]+=(c>>16)&255;g[k]+=(c>>8)&255;b[k]+=c&255;
        }
        int min=Math.max(20,(ix1-ix0)*(iy1-iy0)/400),best=-1;double bestRatio=.3;
        for(int k=0;k<512;k++){
            if(count[k]<min)continue;
            double ratio=nearDark[k]/(double)count[k];
            if(ratio>bestRatio){bestRatio=ratio;best=k;}
        }
        if(best<0)return 0;
        int n=count[best];
        return 0xff000000|(int)(r[best]/n)<<16|(int)(g[best]/n)<<8|(int)(b[best]/n);
    }
    private record Comp(int left,int top,int right,int bottom,int area,float outline,boolean edge,int[] pixels){
        int width(){return right-left;}
        int height(){return bottom-top;}
        float cx(){return (left+right)/2f;}
        float cy(){return (top+bottom)/2f;}
    }
    private static Segmentation components(boolean[] key,boolean[] darkNear,int w,int h,int ix0,int iy0,int ix1,int iy1,Key kind,int color){
        int iw=ix1-ix0,ih=iy1-iy0;
        int keyedInside=0;
        for(int y=iy0;y<iy1;y++)for(int x=ix0;x<ix1;x++)if(key[y*w+x])keyedInside++;
        if(keyedInside==0)return Segmentation.none(w,h);
        int minArea=Math.max(6,Math.round(ih*ih*.004f));
        int minHeight=Math.max(5,Math.round(ih*.1f));
        var comps=new ArrayList<Comp>();
        boolean[] seen=new boolean[w*h];int[] stack=new int[w*h];
        for(int start=0;start<w*h;start++){
            if(!key[start]||seen[start])continue;
            int sp=0;stack[sp++]=start;seen[start]=true;
            var px=new int[64];int n=0;
            int l=w,t=h,r=-1,b=-1,boundary=0,outlined=0;boolean edge=false;
            while(sp>0){
                int p=stack[--sp];int x=p%w,y=p/w;
                if(n==px.length)px=java.util.Arrays.copyOf(px,n*2);
                px[n++]=p;
                l=Math.min(l,x);t=Math.min(t,y);r=Math.max(r,x);b=Math.max(b,y);
                if(x==0||y==0||x==w-1||y==h-1)edge=true;
                boolean border=false;
                for(int dy=-1;dy<=1;dy++)for(int dx=-1;dx<=1;dx++){
                    if(dx==0&&dy==0)continue;
                    int nx=x+dx,ny=y+dy;
                    if(nx<0||ny<0||nx>=w||ny>=h){border=true;continue;}
                    int q=ny*w+nx;
                    if(!key[q]){if(dx==0||dy==0)border=true;continue;}
                    if(!seen[q]){seen[q]=true;stack[sp++]=q;}
                }
                if(border){boundary++;if(darkNear[p])outlined++;}
            }
            if(n<minArea)continue;
            comps.add(new Comp(l,t,r+1,b+1,n,boundary==0?0:outlined/(float)boundary,edge,java.util.Arrays.copyOf(px,n)));
        }
        var kept=new ArrayList<Comp>();
        for(Comp c:comps){
            if(c.edge()||c.cx()<ix0||c.cx()>ix1||c.cy()<iy0||c.cy()>iy1)continue;
            if(c.height()<minHeight||c.height()>ih*1.2f||c.width()>c.height()*1.3f)continue;
            kept.add(c);
        }
        boolean anyOutlined=false;
        for(Comp c:kept)if(c.outline()>=OUTLINED)anyOutlined=true;
        if(anyOutlined)kept.removeIf(c->c.outline()<OUTLINED);
        if(kept.isEmpty())return new Segmentation(w,h,new boolean[w*h],List.of(),0,1f,0,kind,color,ix0,iy0,ix1,iy1);
        Comp tall=kept.get(0);
        for(Comp c:kept)if(c.height()>tall.height()||c.height()==tall.height()&&c.area()>tall.area())tall=c;
        final Comp ref=tall;
        var line=new ArrayList<Comp>();
        for(Comp c:kept)if(c.height()>=.7f*ref.height()&&Math.abs(c.cy()-ref.cy())<=.35f*ref.height())line.add(c);
        line.sort((a,b)->Integer.compare(a.left(),b.left()));
        int groups=1;
        for(int i=1;i<line.size();i++)if(line.get(i).left()-line.get(i-1).right()>1.2f*ref.height())groups++;
        boolean[] clean=new boolean[w*h];
        var glyphs=new ArrayList<Glyph>();int area=0;
        int ul=w,ut=h,ur=0,ub=0;
        for(Comp c:line){
            for(int p:c.pixels())clean[p]=true;
            area+=c.area();
            glyphs.add(new Glyph(c.left(),c.top(),c.right(),c.bottom(),null));
            ul=Math.min(ul,c.left());ut=Math.min(ut,c.top());ur=Math.max(ur,c.right());ub=Math.max(ub,c.bottom());
        }
        var normalized=new ArrayList<Glyph>();
        for(Glyph g:glyphs)normalized.add(new Glyph(g.left(),g.top(),g.right(),g.bottom(),cells(clean,w,g)));
        float noise=Math.max(0,1f-area/(float)keyedInside);
        float coverage=(ur-ul)*(float)(ub-ut)/(iw*(float)ih);
        return new Segmentation(w,h,clean,List.copyOf(normalized),groups,noise,coverage,kind,color,ix0,iy0,ix1,iy1);
    }
    /** Fits the glyph box (aspect kept, centred) into GW x GH cells; a cell is on when >= half covered. */
    static boolean[] cells(boolean[] mask,int w,Glyph g){
        boolean[] out=new boolean[CELLS];
        int gw=g.width(),gh=g.height();
        float s=Math.min(GW/(float)gw,GH/(float)gh);
        float tw=gw*s,th=gh*s,ox=(GW-tw)/2f,oy=(GH-th)/2f;
        for(int cy=0;cy<GH;cy++)for(int cx=0;cx<GW;cx++){
            float sx0=(cx-ox)/s,sy0=(cy-oy)/s,sx1=(cx+1-ox)/s,sy1=(cy+1-oy)/s;
            int x0=Math.max(0,(int)Math.floor(sx0)),y0=Math.max(0,(int)Math.floor(sy0));
            int x1=Math.min(gw,(int)Math.ceil(sx1)),y1=Math.min(gh,(int)Math.ceil(sy1));
            if(x1<=x0||y1<=y0)continue;
            int on=0,all=0;
            for(int y=y0;y<y1;y++)for(int x=x0;x<x1;x++){all++;if(mask[(g.top()+y)*w+g.left()+x])on++;}
            out[cy*GW+cx]=on*2>=all;
        }
        return out;
    }
    static float distance(boolean[] a,boolean[] b){
        int d=0;for(int i=0;i<CELLS;i++)if(a[i]!=b[i])d++;
        return d/(float)CELLS;
    }

    // ---- images handed to OCR / shown in the editor ----
    /**
     * Clean glyph mask rendered black on white (or inverted) with a wide margin: the glyph box (or the
     * region when no glyph was found) scaled so the glyphs are about 64 px high, at least 32 px each way.
     */
    static Image render(Segmentation s,boolean invert){
        int l,t,r,b;
        if(s.glyphs().isEmpty()){l=s.ix0();t=s.iy0();r=s.ix1();b=s.iy1();}
        else{
            l=s.w();t=s.h();r=0;b=0;
            for(Glyph g:s.glyphs()){l=Math.min(l,g.left());t=Math.min(t,g.top());r=Math.max(r,g.right());b=Math.max(b,g.bottom());}
        }
        int bw=Math.max(1,r-l),bh=Math.max(1,b-t);
        float scale=64f/bh;
        scale=Math.min(scale,1200f/bw);
        int pad=Math.max(16,Math.round(bh*scale*.4f));
        int ow=Math.max(32,Math.round(bw*scale)+2*pad),oh=Math.max(32,Math.round(bh*scale)+2*pad);
        int ink=invert?0xffffffff:0xff000000,paper=invert?0xff000000:0xffffffff;
        int[] px=new int[ow*oh];
        java.util.Arrays.fill(px,paper);
        int iw=Math.round(bw*scale),ih=Math.round(bh*scale);
        for(int y=0;y<ih;y++){
            int sy=t+Math.min(bh-1,(int)(y/scale));
            for(int x=0;x<iw;x++){
                int sx=l+Math.min(bw-1,(int)(x/scale));
                if(s.clean()[sy*s.w()+sx])px[(pad+y)*ow+pad+x]=ink;
            }
        }
        return new Image(ow,oh,px);
    }
    /** Small preview of the whole region after background removal (glyphs black, rest white), height ~h. */
    static Image preview(Segmentation s,int height){
        int rw=Math.max(1,s.ix1()-s.ix0()),rh=Math.max(1,s.iy1()-s.iy0());
        float scale=Math.min(height/(float)rh,240f/rw);
        int ow=Math.max(1,Math.round(rw*scale)),oh=Math.max(1,Math.round(rh*scale));
        int[] px=new int[ow*oh];
        for(int y=0;y<oh;y++){
            int sy=s.iy0()+Math.min(rh-1,(int)(y/scale));
            for(int x=0;x<ow;x++){
                int sx=s.ix0()+Math.min(rw-1,(int)(x/scale));
                px[y*ow+x]=s.clean().length>sy*s.w()+sx&&s.clean()[sy*s.w()+sx]?0xff000000:0xffffffff;
            }
        }
        return new Image(ow,oh,px);
    }

    // ---- per-game templates ----
    record Match(int digit,float distance,int second,float secondDistance){
        boolean known(){return digit>=0&&distance<=KNOWN&&(second<0||secondDistance-distance>=SEPARATION);}
        boolean ambiguous(){return digit>=0&&distance<=KNOWN&&!known();}
        /** Digits this glyph could plausibly be (best, and the runner-up when it is also near). */
        boolean allows(int d){return d==digit&&distance<=KNOWN||d==second&&secondDistance<=KNOWN;}
    }
    /** Up to {@value #MAX_PER_DIGIT} examples per digit, oldest first. Not thread safe (main thread only). */
    static final class Templates {
        private final List<List<boolean[]>> examples=new ArrayList<>();
        Templates(){for(int d=0;d<10;d++)examples.add(new ArrayList<>());}
        int count(int d){return examples.get(d).size();}
        int size(){int n=0;for(var l:examples)n+=l.size();return n;}
        boolean empty(){return size()==0;}
        /** "0:2 1:3 5:1" (digits with examples). */
        String summary(){
            StringBuilder sb=new StringBuilder();
            for(int d=0;d<10;d++)if(count(d)>0){if(sb.length()>0)sb.append(' ');sb.append(d).append(':').append(count(d));}
            return sb.length()==0?"없음":sb.toString();
        }
        Match match(boolean[] cells){
            float[] best=new float[10];java.util.Arrays.fill(best,Float.MAX_VALUE);
            for(int d=0;d<10;d++)for(boolean[] e:examples.get(d))best[d]=Math.min(best[d],distance(cells,e));
            int a=-1,b=-1;
            for(int d=0;d<10;d++){
                if(best[d]==Float.MAX_VALUE)continue;
                if(a<0||best[d]<best[a]){b=a;a=d;}
                else if(b<0||best[d]<best[b])b=d;
            }
            return new Match(a,a<0?1f:best[a],b,b<0?1f:best[b]);
        }
        record Learned(int added,int skipped,String message){boolean ok(){return message==null;}}
        /**
         * Labels the glyphs with digits (one digit per glyph, left to right). A user label replaces close
         * examples of other digits (the user is authoritative) and drops the oldest example when full; an
         * automatic label skips glyphs that conflict with another digit or whose digit is full.
         */
        Learned learn(Segmentation s,String digits,boolean user){
            if(s==null||s.glyphs().isEmpty())return new Learned(0,0,"숫자 모양을 못 찾음");
            if(digits==null||!digits.matches("\\d{1,7}"))return new Learned(0,0,"숫자를 입력하세요");
            if(s.groups()!=1)return new Learned(0,0,"숫자 묶음이 여러 개 · 사각형을 숫자에 맞추세요");
            if(digits.length()!=s.glyphs().size())
                return new Learned(0,0,"글자 수 불일치 · 화면 "+s.glyphs().size()+"글자, 입력 "+digits.length()+"글자");
            int added=0,skipped=0;
            for(int i=0;i<digits.length();i++){
                if(add(digits.charAt(i)-'0',s.glyphs().get(i).cells(),user))added++;else skipped++;
            }
            return new Learned(added,skipped,null);
        }
        /** One labelled example; false when it is a duplicate, or (automatic) conflicts or the digit is full. */
        boolean add(int d,boolean[] cells,boolean user){return add(d,cells,user,false);}
        /**
         * keepClose: a flow-confirmed example is kept even when it is close to another digit (both stay;
         * reads of such shapes then become ambiguous and are not used instead of being silently wrong).
         */
        boolean add(int d,boolean[] cells,boolean user,boolean keepClose){
            boolean conflict=false,duplicate=false;
            for(int o=0;o<10;o++)for(boolean[] e:examples.get(o)){
                float dist=distance(cells,e);
                if(o==d&&dist<=DUPLICATE)duplicate=true;
                if(o!=d&&dist<=KNOWN-SEPARATION)conflict=true;
            }
            if(duplicate||conflict&&!user&&!keepClose)return false;
            if(conflict&&user)for(int o=0;o<10;o++)if(o!=d)examples.get(o).removeIf(e->distance(cells,e)<=KNOWN-SEPARATION);
            var list=examples.get(d);
            if(list.size()>=MAX_PER_DIGIT){if(!user)return false;list.remove(0);}
            list.add(cells.clone());
            return true;
        }
        /** "d1;" + digit + 96 hex chars per example, comma separated. */
        String encode(){
            StringBuilder sb=new StringBuilder("d1;");boolean first=true;
            for(int d=0;d<10;d++)for(boolean[] e:examples.get(d)){
                if(!first)sb.append(',');first=false;
                sb.append((char)('0'+d));
                for(int i=0;i<CELLS;i+=4){
                    int v=(e[i]?8:0)|(e[i+1]?4:0)|(e[i+2]?2:0)|(e[i+3]?1:0);
                    sb.append(Character.forDigit(v,16));
                }
            }
            return sb.toString();
        }
        static Templates decode(String s){
            var t=new Templates();
            if(s==null||!s.startsWith("d1;")||s.length()>20_000)return t;
            String body=s.substring(3);
            if(body.isEmpty())return t;
            for(String item:body.split(",")){
                if(item.length()!=1+CELLS/4||item.charAt(0)<'0'||item.charAt(0)>'9')return new Templates();
                boolean[] e=new boolean[CELLS];
                for(int i=0;i<CELLS/4;i++){
                    int v=Character.digit(item.charAt(1+i),16);
                    if(v<0)return new Templates();
                    e[4*i]=(v&8)!=0;e[4*i+1]=(v&4)!=0;e[4*i+2]=(v&2)!=0;e[4*i+3]=(v&1)!=0;
                }
                var list=t.examples.get(item.charAt(0)-'0');
                if(list.size()<MAX_PER_DIGIT)list.add(e);
            }
            return t;
        }
    }

    // ---- template reading and the combined decision ----
    enum Fail { NONE, NO_TEMPLATES, NO_GLYPHS, UNKNOWN, AMBIGUOUS, SEVERAL, TOO_LONG }
    /** text: per glyph the digit, '?' unknown, '~' ambiguous. */
    record TemplateRead(ScoreRegion.Reading reading,Fail fail,String text,List<Match> matches,boolean provisional){
        TemplateRead(ScoreRegion.Reading reading,Fail fail,String text,List<Match> matches){this(reading,fail,text,matches,false);}
    }
    static TemplateRead read(Segmentation s,Templates t){
        if(s==null||s.glyphs().isEmpty())return new TemplateRead(ScoreRegion.Reading.MISSING_READING,Fail.NO_GLYPHS,"",List.of());
        if(t==null||t.empty())return new TemplateRead(ScoreRegion.Reading.MISSING_READING,Fail.NO_TEMPLATES,"",List.of());
        if(s.groups()>1)return new TemplateRead(ScoreRegion.Reading.AMBIGUOUS_READING,Fail.SEVERAL,"",List.of());
        if(s.glyphs().size()>MAX_GLYPHS)return new TemplateRead(ScoreRegion.Reading.AMBIGUOUS_READING,Fail.TOO_LONG,"",List.of());
        var matches=new ArrayList<Match>();StringBuilder text=new StringBuilder();
        boolean unknown=false,ambiguous=false;
        for(Glyph g:s.glyphs()){
            Match m=t.match(g.cells());matches.add(m);
            if(m.known())text.append((char)('0'+m.digit()));
            else if(m.ambiguous()){text.append('~');ambiguous=true;}
            else{text.append('?');unknown=true;}
        }
        if(unknown)return new TemplateRead(ScoreRegion.Reading.MISSING_READING,Fail.UNKNOWN,text.toString(),List.copyOf(matches));
        if(ambiguous)return new TemplateRead(ScoreRegion.Reading.AMBIGUOUS_READING,Fail.AMBIGUOUS,text.toString(),List.copyOf(matches));
        return new TemplateRead(new ScoreRegion.Reading(ScoreRegion.Kind.VALUE,Integer.parseInt(text.toString())),Fail.NONE,text.toString(),List.copyOf(matches));
    }
    enum Method { OCR, TEMPLATE, INFERRED, BOTH, NONE }
    /**
     * Final region reading. ocrAgreed: at least two OCR candidate images read the same value and none read
     * another value (the condition for automatic template learning).
     */
    record Decision(ScoreRegion.Result result,Method method,boolean ocrAgreed,Integer ocrValue){
        String methodLabel(){
            return switch(method){case OCR->"OCR";case TEMPLATE->"템플릿";case INFERRED->"순서 추론";case BOTH->"OCR+템플릿";case NONE->"";};
        }
    }
    /**
     * Rules: OCR candidates that read different values conflict; template and OCR values that differ are
     * MISMATCH (not used). Template value alone (OCR read nothing) is used; OCR value alone is used when the
     * template reading is unavailable (no templates / unknown glyph / no glyphs). An ambiguous template is
     * resolved only when the OCR digits fit each glyph's two nearest digits.
     */
    static Decision decide(List<ScoreRegion.Result> ocr,TemplateRead tpl){
        String raw=rawOf(ocr);
        Integer value=null;int agree=0;boolean conflict=false;
        for(ScoreRegion.Result r:ocr==null?List.<ScoreRegion.Result>of():ocr){
            if(r==null||!r.reading().present())continue;
            int v=r.reading().value();
            if(value==null){value=v;agree=1;}else if(value==v)agree++;else conflict=true;
        }
        boolean agreed=!conflict&&agree>=2;
        Integer tv=tpl!=null&&tpl.reading().present()?tpl.reading().value():null;
        if(conflict){
            if(tv!=null)for(ScoreRegion.Result r:ocr)if(r!=null&&r.reading().present()&&r.reading().value()==tv)
                return new Decision(new ScoreRegion.Result(tpl.reading(),ScoreRegion.Reason.VALUE,raw),Method.BOTH,false,null);
            return new Decision(new ScoreRegion.Result(ScoreRegion.Reading.AMBIGUOUS_READING,ScoreRegion.Reason.MISMATCH,raw),Method.NONE,false,null);
        }
        if(tv!=null&&value!=null){
            if(tv.intValue()==value.intValue())return new Decision(new ScoreRegion.Result(tpl.reading(),ScoreRegion.Reason.VALUE,raw),Method.BOTH,agreed,value);
            return new Decision(new ScoreRegion.Result(ScoreRegion.Reading.AMBIGUOUS_READING,ScoreRegion.Reason.MISMATCH,raw),Method.NONE,agreed,value);
        }
        if(tv!=null)return new Decision(new ScoreRegion.Result(tpl.reading(),ScoreRegion.Reason.VALUE,raw),tpl.provisional()?Method.INFERRED:Method.TEMPLATE,false,null);
        if(value!=null){
            if(tpl!=null&&tpl.fail()==Fail.AMBIGUOUS){
                String digits=String.valueOf(value);
                boolean fits=digits.length()==tpl.matches().size();
                for(int i=0;fits&&i<digits.length();i++)fits=tpl.matches().get(i).allows(digits.charAt(i)-'0');
                if(!fits)return new Decision(new ScoreRegion.Result(ScoreRegion.Reading.AMBIGUOUS_READING,ScoreRegion.Reason.MISMATCH,raw),Method.NONE,agreed,value);
                return new Decision(new ScoreRegion.Result(new ScoreRegion.Reading(ScoreRegion.Kind.VALUE,value),ScoreRegion.Reason.VALUE,raw),Method.BOTH,agreed,value);
            }
            if(tpl!=null&&(tpl.fail()==Fail.SEVERAL||tpl.fail()==Fail.TOO_LONG))
                return new Decision(new ScoreRegion.Result(tpl.reading(),tpl.fail()==Fail.SEVERAL?ScoreRegion.Reason.SEVERAL:ScoreRegion.Reason.TOO_LONG,raw),Method.NONE,agreed,value);
            return new Decision(new ScoreRegion.Result(new ScoreRegion.Reading(ScoreRegion.Kind.VALUE,value),ScoreRegion.Reason.VALUE,raw),Method.OCR,agreed,value);
        }
        // Nothing read: report the most informative reason.
        if(tpl!=null&&tpl.fail()==Fail.UNKNOWN)
            return new Decision(new ScoreRegion.Result(ScoreRegion.Reading.MISSING_READING,ScoreRegion.Reason.UNKNOWN_GLYPH,raw),Method.NONE,false,null);
        if(tpl!=null&&tpl.fail()==Fail.AMBIGUOUS)
            return new Decision(new ScoreRegion.Result(ScoreRegion.Reading.AMBIGUOUS_READING,ScoreRegion.Reason.UNKNOWN_GLYPH,raw),Method.NONE,false,null);
        ScoreRegion.Result firstInformative=null;
        for(ScoreRegion.Result r:ocr==null?List.<ScoreRegion.Result>of():ocr){
            if(r==null)continue;
            if(firstInformative==null||firstInformative.reason()==ScoreRegion.Reason.NO_TEXT||firstInformative.reason()==ScoreRegion.Reason.OCR_FAILED)firstInformative=r;
        }
        if(firstInformative==null)firstInformative=new ScoreRegion.Result(ScoreRegion.Reading.MISSING_READING,ScoreRegion.Reason.NO_TEXT,"");
        return new Decision(new ScoreRegion.Result(firstInformative.reading(),firstInformative.reason(),raw),Method.NONE,false,null);
    }
    /** OCR raw text of every candidate, " | " separated ("-" for nothing). */
    static String rawOf(List<ScoreRegion.Result> ocr){
        if(ocr==null||ocr.isEmpty())return "";
        StringBuilder sb=new StringBuilder();
        for(ScoreRegion.Result r:ocr){
            if(sb.length()>0)sb.append(" | ");
            String s=r==null||r.raw()==null||r.raw().isBlank()?"-":r.raw().replaceAll("[\\r\\n\\t\"|]+"," ").trim();
            sb.append(s.length()>10?s.substring(0,10)+"…":s);
        }
        return sb.toString();
    }
    /** Whether a decision should teach the templates automatically (OCR candidates agree, one digit per glyph). */
    static boolean autoLearn(Decision d,Segmentation s,TemplateRead tpl){
        if(d==null||s==null||!d.ocrAgreed()||d.ocrValue()==null||s.groups()!=1)return false;
        if(tpl!=null&&tpl.reading().present()&&tpl.reading().value()!=d.ocrValue())return false;
        if(d.result().reason()==ScoreRegion.Reason.MISMATCH)return false;
        String digits=String.valueOf(d.ocrValue());
        return digits.length()==s.glyphs().size();
    }
    /** Multi-line editor "확인" text. */
    static String checkMessage(Decision d,Segmentation s,Templates t){return checkMessage(d,s,t,null);}
    static String checkMessage(Decision d,Segmentation s,Templates t,Sequence q){
        StringBuilder sb=new StringBuilder();
        if(d.result().reason()==ScoreRegion.Reason.VALUE)
            sb.append("읽은 값: ").append(d.result().reading().value()).append(" (").append(d.methodLabel()).append(") · 맞으면 저장");
        else sb.append("확인 결과: ").append(ScoreRegion.describe(d.result()));
        sb.append("\nOCR 원문: ").append(d.result().raw()==null||d.result().raw().isEmpty()?"-":d.result().raw());
        sb.append("\n분할 글자 ").append(s==null?0:s.glyphs().size()).append("개 · 학습한 숫자 확정 ").append(t==null?"없음":t.summary());
        if(q!=null)sb.append(" · 임시 ").append(q.summary());
        if(s!=null&&s.groups()>1)sb.append("\n숫자 묶음 ").append(s.groups()).append("개 · 사각형에 점수만 넣으세요");
        if(s!=null&&s.tooLarge())sb.append(String.format(Locale.ROOT,"\n사각형이 숫자보다 너무 큼 · 숫자에 맞게 줄이세요 (숫자 %d%%, 잡음 %d%%)",
            Math.round(s.coverage()*100),Math.round(s.noise()*100)));
        if(s!=null&&s.glyphs().isEmpty())sb.append("\n숫자 모양을 못 찾음 · 사각형을 숫자에 맞추세요");
        else if(d.result().reason()!=ScoreRegion.Reason.VALUE)sb.append("\n아래에 지금 보이는 점수를 입력해 학습시키세요");
        return sb.toString();
    }

    // ---- 1.0.16 sequence inference: unknown glyphs labelled from the score flow (v -> v+1) ----
    /**
     * Self-labelling from the score sequence, region template path only. After an accepted value v, a
     * reading with exactly one kind of unknown glyph whose other glyphs fit v+1 digit by digit is read as
     * v+1 and the unknown shape becomes a provisional example of that digit. A provisional example is
     * confirmed (moved into the stored templates) when the flow continues with another +1 step from the
     * value it produced that was read without a new guess, when it is reused inside another number at a +1
     * step (e.g. "2" learned at 2, reused in 12 after 11), or when OCR reads the same value; it is dropped when the next change is not +1
     * (and not a reset to 0) or OCR contradicts it. Provisional readings are used only as v or v+1, so they
     * earn the normal +1 progress reward and never a jump. Provisional examples live in memory only.
     */
    static final class Sequence {
        static final int MAX_PENDING=10;
        static final class Pending {
            final int digit;final boolean[] cells;final int created;int support;
            Pending(int digit,boolean[] cells,int created){this.digit=digit;this.cells=cells;this.created=created;}
        }
        private final List<Pending> pending=new ArrayList<>();
        private final List<Pending> used=new ArrayList<>();
        private Integer last;
        /** The last read made a new guess (its value cannot vouch for earlier guesses). */
        private boolean fresh;
        private int confirmed,dropped;
        Integer last(){return last;}
        int pendingCount(){return pending.size();}
        int confirmedCount(){return confirmed;}
        int droppedCount(){return dropped;}
        /** "2:1 3:1" for provisional digits, "없음" when none. */
        String summary(){
            int[] n=new int[10];for(Pending p:pending)n[p.digit]++;
            StringBuilder sb=new StringBuilder();
            for(int d=0;d<10;d++)if(n[d]>0){if(sb.length()>0)sb.append(' ');sb.append(d).append(':').append(n[d]);}
            return sb.length()==0?"없음":sb.toString();
        }
        /** Death or score reset: the flow restarts at 0. Provisional examples are kept but not confirmed by it. */
        void reset(){last=0;used.clear();}
        void clear(){pending.clear();used.clear();last=null;}
        private boolean hasPending(int d){for(Pending p:pending)if(p.digit==d)return true;return false;}
        private Pending nearest(boolean[] cells){
            Pending best=null;float bd=KNOWN;
            for(Pending p:pending){float d=distance(cells,p.cells);if(d<=bd){bd=d;best=p;}}
            return best;
        }
        /** Template reading with provisional examples and the v+1 inference. Records which provisional examples it used. */
        TemplateRead read(Segmentation s,Templates t){
            used.clear();fresh=false;
            TemplateRead base=PixelDigits.read(s,t);
            if(s==null||s.glyphs().isEmpty()||s.groups()>1||s.glyphs().size()>MAX_GLYPHS)return base;
            if(base.fail()==Fail.NONE)return base;
            int n=s.glyphs().size();
            int[] digit=new int[n];List<Match> matches=base.matches();
            var unknown=new ArrayList<Integer>();var via=new ArrayList<Pending>();
            for(int i=0;i<n;i++){
                boolean[] cells=s.glyphs().get(i).cells();
                Match m=t==null||t.empty()?null:matches.isEmpty()?t.match(cells):matches.get(i);
                if(m!=null&&m.known()){digit[i]=m.digit();continue;}
                Pending p=nearest(cells);
                // A provisional example is used only where no stored digit claims the shape.
                if(p!=null&&(m==null||m.distance()>KNOWN||m.allows(p.digit))){digit[i]=p.digit;if(!via.contains(p))via.add(p);continue;}
                if(m!=null&&m.ambiguous())return base;
                digit[i]=-1;unknown.add(i);
            }
            if(unknown.isEmpty()){
                StringBuilder text=new StringBuilder();for(int d:digit)text.append((char)('0'+d));
                int value=Integer.parseInt(text.toString());
                if(last==null||(value!=last&&value!=last+1)){
                    // Inconsistent with the flow: those provisional labels are wrong.
                    if(last!=null){pending.removeAll(via);dropped+=via.size();}
                    return new TemplateRead(ScoreRegion.Reading.MISSING_READING,Fail.UNKNOWN,text.toString(),matches,true);
                }
                used.addAll(via);
                return new TemplateRead(new ScoreRegion.Reading(ScoreRegion.Kind.VALUE,value),Fail.NONE,text.toString(),matches,true);
            }
            if(last==null)return base;
            // One kind of unknown shape only.
            boolean[] first=s.glyphs().get(unknown.get(0)).cells();
            for(int i:unknown)if(distance(first,s.glyphs().get(i).cells())>KNOWN)return base;
            // The unchanged value v could also explain the shape (e.g. "0" right after a reset) when v's digit
            // there has no example yet (otherwise the shape would have matched it): do not guess.
            String same=String.valueOf(last);
            if(same.length()==n){
                boolean fits=true;
                for(int i=0;i<n&&fits;i++){
                    int want=same.charAt(i)-'0';
                    fits=digit[i]>=0?digit[i]==want:(t==null||t.count(want)==0)&&!hasPending(want);
                }
                if(fits)return base;
            }
            String next=String.valueOf(last+1);
            if(next.length()!=n)return base;
            int target=-1;
            for(int i=0;i<n;i++){
                int want=next.charAt(i)-'0';
                if(digit[i]>=0){if(digit[i]!=want)return base;continue;}
                if(target>=0&&target!=want)return base;
                target=want;
            }
            Pending fresh=new Pending(target,first.clone(),last+1);
            if(pending.size()>=MAX_PENDING){pending.remove(0);dropped++;}
            pending.add(fresh);
            used.addAll(via);used.add(fresh);this.fresh=true;
            return new TemplateRead(new ScoreRegion.Reading(ScoreRegion.Kind.VALUE,last+1),Fail.NONE,next,matches,true);
        }
        /**
         * The final decision of the frame. VALUE: advances the flow, confirms provisional examples (another +1
         * step from the value they produced, or OCR agreed) and drops those whose next change was not +1.
         * MISMATCH with a provisional reading drops the examples it used. Returns how many were confirmed.
         */
        int accept(Decision d,Templates t){
            int promoted=0;
            if(d==null)return 0;
            if(d.result().reason()==ScoreRegion.Reason.MISMATCH){pending.removeAll(used);dropped+=used.size();used.clear();return 0;}
            if(!d.result().reading().present()){used.clear();return 0;}
            int value=d.result().reading().value();
            var done=new ArrayList<Pending>();
            if(d.method()==Method.BOTH)for(Pending p:used)done.add(p);
            if(last!=null&&value!=last){
                for(Pending p:pending){
                    // +1 step: the guess made at the previous value is vouched for only by a read that guessed
                    // nothing new; a guess reused inside another number at a +1 step is vouched for directly.
                    boolean step=value==last+1&&(p.created==last&&!fresh||used.contains(p)&&p.created!=value);
                    if(step){p.support++;if(!done.contains(p))done.add(p);}
                    else if(p.created==last&&value!=0&&value!=last+1){if(!done.contains(p)){p.support=-1;}}
                }
            }
            for(Pending p:done){if(t.add(p.digit,p.cells,false,true))promoted++;}
            pending.removeAll(done);confirmed+=promoted;
            int before=pending.size();pending.removeIf(p->p.support<0);dropped+=before-pending.size();
            last=value;used.clear();fresh=false;
            return promoted;
        }
    }
    private PixelDigits(){}
}
