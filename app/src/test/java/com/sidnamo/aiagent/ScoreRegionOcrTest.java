package com.sidnamo.aiagent;

import org.junit.Test;
import java.util.List;
import static org.junit.Assert.*;

/** 1.0.11: dedicated score-region OCR crop, lenient digit reading and user-facing status text. */
public class ScoreRegionOcrTest {
    private static final ScoreRegion.Rect R=new ScoreRegion.Rect(.30f,.02f,.70f,.10f);
    /** Word of width w centred at (x,y), height .04. */
    private static ScoreRegion.Token tok(String text,float x,float y,float w){
        return new ScoreRegion.Token(text,text,x-w/2,y-.02f,x+w/2,y+.02f);
    }
    private static ScoreRegion.Result read(ScoreRegion.Token... t){return ScoreRegion.readLenient(List.of(t),R);}

    @Test public void confusableLettersBecomeDigits(){
        assertEquals("10",ScoreRegion.digits("lO"));
        assertEquals("102",ScoreRegion.digits("1O2"));
        assertEquals("125890",ScoreRegion.digits("IZSBgO"));
        assertEquals("6",ScoreRegion.digits("G"));
        assertEquals("1234",ScoreRegion.digits("1,234"));
        assertEquals("",ScoreRegion.digits("SCORE"));
        assertNull(ScoreRegion.digits("1:30"));
        assertNull(ScoreRegion.digits("x2"));
        var r=read(tok("1O2",.5f,.06f,.1f));
        assertEquals(ScoreRegion.Reason.VALUE,r.reason());
        assertEquals(new ScoreRegion.Reading(ScoreRegion.Kind.VALUE,102),r.reading());
        assertEquals(0,read(tok("O",.5f,.06f,.03f)).reading().value());
    }
    @Test public void mixedTextIsRejected(){
        var r=read(tok("1:30",.5f,.06f,.1f));
        assertEquals(ScoreRegion.Kind.AMBIGUOUS,r.reading().kind());
        assertEquals(ScoreRegion.Reason.MIXED,r.reason());
        assertEquals(ScoreRegion.Reason.MIXED,read(tok("12a",.5f,.06f,.1f)).reason());
        // A label word without digits is ignored, the number beside it is read.
        assertEquals(40,read(tok("SCORE",.38f,.06f,.12f),tok("40",.6f,.06f,.06f)).reading().value());
        var words=read(tok("PAUSE",.5f,.06f,.1f));
        assertEquals(ScoreRegion.Reason.NOT_NUMBER,words.reason());
        assertFalse(words.reading().present());
        assertEquals(ScoreRegion.Reason.TOO_LONG,read(tok("12345678",.5f,.06f,.3f)).reason());
    }
    @Test public void splitPiecesJoinButSeparateNumbersAreAmbiguous(){
        // "1 2": gap .005 < .8 * height .04 -> one number.
        var joined=read(tok("1",.47f,.06f,.02f),tok("2",.495f,.06f,.02f));
        assertEquals(12,joined.reading().value());
        assertEquals("1 2",joined.raw());
        // "12 5": gap far larger than a digit height -> two numbers.
        var two=read(tok("12",.35f,.06f,.04f),tok("5",.65f,.06f,.02f));
        assertEquals(ScoreRegion.Kind.AMBIGUOUS,two.reading().kind());
        assertEquals(ScoreRegion.Reason.SEVERAL,two.reason());
        // Pieces on different lines are never joined.
        var lines=ScoreRegion.readLenient(List.of(new ScoreRegion.Token("1","1",.48f,.02f,.50f,.05f),new ScoreRegion.Token("2","2",.50f,.06f,.52f,.09f)),R);
        assertEquals(ScoreRegion.Reason.SEVERAL,lines.reason());
        // Words outside the rectangle do not count.
        assertEquals(7,read(tok("7",.5f,.06f,.02f),tok("99",.9f,.5f,.04f)).reading().value());
    }
    @Test public void emptyRegion(){
        var r=read(tok("99",.9f,.5f,.04f));
        assertEquals(ScoreRegion.Reason.NO_TEXT,r.reason());
        assertEquals(ScoreRegion.Kind.MISSING,r.reading().kind());
        assertEquals(ScoreRegion.Reason.NO_TEXT,ScoreRegion.readLenient(null,R).reason());
    }
    @Test public void statusTextShowsValueReasonAndClippedRaw(){
        assertEquals("123",ScoreRegion.describe(read(tok("123",.5f,.06f,.1f))));
        assertEquals("인식 못 함 · 영역 글자 \"PAUSE\"",ScoreRegion.describe(read(tok("PAUSE",.5f,.06f,.1f))));
        assertEquals("인식 못 함 · 숫자 여러 개 \"12 5\"",ScoreRegion.describe(read(tok("12",.35f,.06f,.04f),tok("5",.65f,.06f,.02f))));
        assertEquals("인식 못 함 · 영역에 글자 없음",ScoreRegion.describe(read()));
        assertEquals("인식 못 함 · 영역 OCR 오류",ScoreRegion.describe(ScoreRegion.Result.failed()));
        assertEquals("ABCDEFGHIJKL…",ScoreRegion.clip("ABCDEFGHIJKLMNOP"));
        assertEquals("a b",ScoreRegion.clip("a\n\"b"));
        assertEquals("읽은 값: 7 · 맞으면 저장",ScoreRegion.checkMessage(read(tok("7",.5f,.06f,.02f))));
        assertTrue(ScoreRegion.checkMessage(read()).startsWith("확인 결과: 인식 못 함 · 영역에 글자 없음"));
    }
    @Test public void cropAddsMarginAndUpscalesSmallDigits(){
        // 1080x2400 window, region 432x192 px -> already in 96..160? no (192 > 160): scaled to 128.
        var c=ScoreRegion.crop(R,1080,2400);
        assertNotNull(c);
        assertTrue(c.x()<324&&c.x()>=324-65&&c.y()<48&&c.y()>=48-30);
        assertEquals(128f/192f,c.scale(),1e-4);
        // Tiny region (40 px high) is enlarged to ~128 px.
        var small=new ScoreRegion.Rect(.4f,.02f,.6f,.0367f);
        var s=ScoreRegion.crop(small,1080,2400);
        assertTrue(s.scale()>3f);
        assertTrue(s.outH()>=128&&s.outW()<=ScoreRegion.MAX_WIDTH);
        // Mapping a box in the scaled image back to window coordinates.
        var t=s.token("5","5",0,0,s.outW(),s.outH(),1080,2400);
        assertEquals(s.x()/1080f,t.left(),1e-4);
        assertEquals((s.x()+s.w())/1080f,t.right(),1e-3);
        assertNull(ScoreRegion.crop(null,1080,2400));
    }
    @Test public void enhanceStretchesToFullRangeGray(){
        int[] px=new int[100];
        for(int i=0;i<100;i++)px[i]=i<50?0xff606060:0xff808080;
        ScoreRegion.enhance(px);
        assertEquals(0xff000000,px[0]);
        assertEquals(0xffffffff,px[99]);
        int[] flat={0xff123456,0xff123456};
        ScoreRegion.enhance(flat);
        int g=flat[0]&255;assertEquals(g,(flat[0]>>8)&255);assertEquals(g,(flat[0]>>16)&255);
    }
}
