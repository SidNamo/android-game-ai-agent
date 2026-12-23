package com.sidnamo.aiagent;

import org.junit.Test;
import java.util.List;
import java.util.Random;
import static org.junit.Assert.*;

/** 1.0.16: background removal, glyph splitting and per-game pixel-font digit templates. */
public class PixelDigitsTest {
    /** 5x7 block digits (blocky score font). */
    private static final String[] FONT={
        "01110100011001110101110011000101110", // 0
        "00100011000010000100001000010001110", // 1
        "01110100010000100010001000100011111", // 2
        "11111000100010000010000011000101110", // 3
        "00010001100101010010111110001000010", // 4
        "11111100001111000001000011000101110", // 5
        "00110010001000011110100011000101110", // 6
        "11111000010001000100010000100001000", // 7
        "01110100011000101110100011000101110", // 8
        "01110100011000101111000010001001100", // 9
    };
    /** A plain bar "1" (the game's own 1 glyph is almost a bar). */
    private static final String BAR="01100011000110001100011000110001100";
    static final int W=420,H=160,CELL=8,OUT=3;
    /** Region inside the crop: the crop has a 15% margin around it. */
    static final int IX0=30,IY0=16,IX1=390,IY1=144;

    /** Colourful background: grass stripes, a light-green tree, a blue/white character (no outline). */
    static int[] background(long seed){
        Random r=new Random(seed);int[] px=new int[W*H];
        for(int y=0;y<H;y++)for(int x=0;x<W;x++){
            int g=(y/20)%2==0?0xff5fbf3a:0xff4ea82f;
            px[y*W+x]=g+(r.nextInt(9)<<8);
        }
        fill(px,190,40,240,110,0xff9be34b); // tree
        fill(px,200,90,235,130,0xff2f6fe0); // character body
        fill(px,205,95,230,112,0xfff4f4f4); // white character face (not outlined)
        return px;
    }
    static void fill(int[] px,int x0,int y0,int x1,int y1,int c){
        for(int y=y0;y<y1;y++)for(int x=x0;x<x1;x++)if(x>=0&&y>=0&&x<W&&y<H)px[y*W+x]=c;
    }
    /** Draws white block digits with a black outline starting at (x,y); returns the x after the text. */
    static int draw(int[] px,String text,int x,int y){
        for(char ch:text.toCharArray()){
            String g=ch=='|'?BAR:FONT[ch-'0'];
            for(int gy=0;gy<7;gy++)for(int gx=0;gx<5;gx++)if(g.charAt(gy*5+gx)=='1')
                fill(px,x+gx*CELL-OUT,y+gy*CELL-OUT,x+(gx+1)*CELL+OUT,y+(gy+1)*CELL+OUT,0xff101010);
            for(int gy=0;gy<7;gy++)for(int gx=0;gx<5;gx++)if(g.charAt(gy*5+gx)=='1')
                fill(px,x+gx*CELL,y+gy*CELL,x+(gx+1)*CELL,y+(gy+1)*CELL,0xffffffff);
            x+=6*CELL+2*OUT;
        }
        return x;
    }
    static PixelDigits.Segmentation scene(String digits,long seed){
        int[] px=background(seed);
        draw(px,digits,45,40);
        return PixelDigits.segment(px,W,H,IX0,IY0,IX1,IY1);
    }
    static ScoreRegion.Result ocr(Integer v,String raw){
        if(v==null)return new ScoreRegion.Result(ScoreRegion.Reading.MISSING_READING,ScoreRegion.Reason.NO_TEXT,raw);
        return new ScoreRegion.Result(new ScoreRegion.Reading(ScoreRegion.Kind.VALUE,v),ScoreRegion.Reason.VALUE,raw);
    }

    @Test public void backgroundRemovalKeepsOnlyOutlinedDigits(){
        var s=scene("128",1);
        assertEquals(PixelDigits.Key.WHITE,s.key());
        assertEquals(3,s.glyphs().size());
        assertEquals(1,s.groups());
        // The white character face (no outline) is not a glyph and not in the clean mask.
        assertFalse(s.clean()[100*W+215]);
        for(var g:s.glyphs())assertEquals(56,g.height());
        assertTrue(s.glyphs().get(0).left()<s.glyphs().get(1).left());
        var img=PixelDigits.render(s,false);
        assertTrue(img.h()>=64&&img.w()>=32);
        assertEquals(0xffffffff,img.argb()[0]);
        var inv=PixelDigits.render(s,true);
        assertEquals(0xff000000,inv.argb()[0]);
        var pre=PixelDigits.preview(s,48);
        assertTrue(pre.h()<=48&&pre.w()<=240);
    }
    @Test public void learnsAndReadsDigits(){
        var t=new PixelDigits.Templates();
        assertTrue(t.learn(scene("01234",2),"01234",true).ok());
        assertTrue(t.learn(scene("56789",3),"56789",true).ok());
        assertEquals(10,t.size());
        var r=PixelDigits.read(scene("907",4),t);
        assertEquals(PixelDigits.Fail.NONE,r.fail());
        assertEquals(new ScoreRegion.Reading(ScoreRegion.Kind.VALUE,907),r.reading());
        // Same shape learned twice is a duplicate, not a new example.
        var again=t.learn(scene("12",5),"12",true);
        assertEquals(0,again.added());assertEquals(2,again.skipped());
        // Round trip through the stored text.
        var copy=PixelDigits.Templates.decode(t.encode());
        assertEquals(10,copy.size());
        assertEquals(907,PixelDigits.read(scene("907",6),copy).reading().value());
        assertTrue(PixelDigits.Templates.decode("junk").empty());
        assertTrue(PixelDigits.Templates.decode("d1;5zz").empty());
    }
    @Test public void unknownGlyphIsNotRead(){
        var t=new PixelDigits.Templates();
        t.learn(scene("12",7),"12",true);
        var r=PixelDigits.read(scene("13",8),t);
        assertEquals(PixelDigits.Fail.UNKNOWN,r.fail());
        assertFalse(r.reading().present());
        assertEquals("1?",r.text());
        assertEquals(PixelDigits.Fail.NO_TEMPLATES,PixelDigits.read(scene("13",8),new PixelDigits.Templates()).fail());
    }
    @Test public void labelCountMustMatchGlyphs(){
        var t=new PixelDigits.Templates();
        var l=t.learn(scene("128",9),"12",true);
        assertFalse(l.ok());assertTrue(l.message().contains("글자 수 불일치"));
        assertTrue(t.empty());
        assertFalse(t.learn(scene("128",9),"",true).ok());
    }
    @Test public void barOneIsLearnedLikeAnyGlyph(){
        var t=new PixelDigits.Templates();
        t.learn(scene("|",10),"1",true);
        var r=PixelDigits.read(scene("|",11),t);
        assertEquals(1,r.reading().value());
    }
    @Test public void oversizedRectangleIsReported(){
        // One small digit in the large region (the reported device case).
        var s=scene("|",12);
        assertEquals(1,s.glyphs().size());
        assertTrue(s.tooLarge());
        assertFalse(scene("1234",12).tooLarge());
        var msg=PixelDigits.checkMessage(PixelDigits.decide(List.of(ocr(null,"")),PixelDigits.read(s,new PixelDigits.Templates())),s,new PixelDigits.Templates());
        assertTrue(msg,msg.contains("숫자에 맞게 줄이세요"));
        assertTrue(msg,msg.contains("분할 글자 1개"));
    }
    @Test public void decisionRules(){
        var t=new PixelDigits.Templates();
        t.learn(scene("01234",2),"01234",true);t.learn(scene("56789",3),"56789",true);
        var s=scene("12",13);var tpl=PixelDigits.read(s,t);
        // Template alone (OCR saw nothing): used.
        var d=PixelDigits.decide(List.of(ocr(null,""),ocr(null,"")),tpl);
        assertEquals(PixelDigits.Method.TEMPLATE,d.method());assertEquals(12,d.result().reading().value());
        // Template and OCR agree.
        d=PixelDigits.decide(List.of(ocr(12,"12"),ocr(null,"")),tpl);
        assertEquals(PixelDigits.Method.BOTH,d.method());
        // Template and OCR disagree: not used.
        d=PixelDigits.decide(List.of(ocr(13,"13"),ocr(null,"")),tpl);
        assertEquals(ScoreRegion.Reason.MISMATCH,d.result().reason());assertFalse(d.result().reading().present());
        // OCR candidates disagree with each other and no template: not used.
        d=PixelDigits.decide(List.of(ocr(12,"12"),ocr(72,"72")),PixelDigits.read(s,new PixelDigits.Templates()));
        assertEquals(ScoreRegion.Reason.MISMATCH,d.result().reason());
        // OCR alone (no templates): used, and two agreeing candidates allow automatic learning.
        var none=PixelDigits.read(s,new PixelDigits.Templates());
        d=PixelDigits.decide(List.of(ocr(12,"12"),ocr(12,"l2")),none);
        assertEquals(PixelDigits.Method.OCR,d.method());assertTrue(d.ocrAgreed());
        assertTrue(PixelDigits.autoLearn(d,s,none));
        // One candidate only: not sure enough to learn.
        d=PixelDigits.decide(List.of(ocr(12,"12"),ocr(null,"")),none);
        assertFalse(PixelDigits.autoLearn(d,s,none));
        // Digit count different from glyph count: never learned.
        d=PixelDigits.decide(List.of(ocr(120,"120"),ocr(120,"120")),none);
        assertFalse(PixelDigits.autoLearn(d,s,none));
        // Unknown glyph and OCR blind: reported as needing learning.
        var partial=new PixelDigits.Templates();partial.learn(scene("12",7),"12",true);
        d=PixelDigits.decide(List.of(ocr(null,"")),PixelDigits.read(scene("13",8),partial));
        assertEquals(ScoreRegion.Reason.UNKNOWN_GLYPH,d.result().reason());
        assertTrue(ScoreRegion.describe(d.result()).contains("학습"));
    }
    @Test public void automaticLabelsDoNotOverrideOtherDigits(){
        var t=new PixelDigits.Templates();
        t.learn(scene("7",14),"7",true);
        var auto=t.learn(scene("7",15),"1",false);
        assertEquals(0,auto.added());assertEquals(0,t.count(1));
        var user=t.learn(scene("7",15),"1",true);
        assertEquals(1,user.added());assertEquals(0,t.count(7));assertEquals(1,t.count(1));
    }
    @Test public void severalNumbersAreAmbiguous(){
        int[] px=background(16);
        draw(px,"1",40,40);draw(px,"2",200,40);
        var s=PixelDigits.segment(px,W,H,IX0,IY0,IX1,IY1);
        assertEquals(2,s.groups());
        var t=new PixelDigits.Templates();
        assertFalse(t.learn(s,"12",true).ok());
    }
    @Test public void colouredOutlinedDigitsAreKeyed(){
        int[] px=background(17);
        draw(px,"45",45,40);
        for(int i=0;i<px.length;i++)if(px[i]==0xffffffff)px[i]=0xffffd21f; // yellow digits
        var s=PixelDigits.segment(px,W,H,IX0,IY0,IX1,IY1);
        assertEquals(PixelDigits.Key.COLOR,s.key());
        assertEquals(2,s.glyphs().size());
    }
}
