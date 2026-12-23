package com.sidnamo.aiagent;

import static org.junit.Assert.*;
import org.junit.Test;

/** 1.0.20: one touch rule for marker editor drag, saving, per-frame actions and tap mode. */
public class TouchZoneTest {
    private static final byte[] PATCH=new byte[75];
    // Phone 1080x2400, gesture navigation: 24dp side back areas (~63 px), 48 px home bar, 110 px status bar.
    private static final TouchZone.Insets PHONE=new TouchZone.Insets(1080,2400,63,110,63,48);

    @Test public void fullscreenGameReachesBelowTheOldEightPercentLimit(){
        var r=TouchZone.range(0,0,1080,2400,PHONE);
        assertTrue(r.contains(.5f,.95f));          // old limit: y<=.92
        assertTrue(r.contains(.07f,.5f));          // old limit: x>=.08
        assertTrue(r.contains(.5f,.10f));          // old limit: y>=.18
        assertFalse(r.contains(.5f,.99f));         // home gesture bar (bottom 48 px = 2%)
        assertFalse(r.contains(.02f,.5f));         // back gesture area
        assertFalse(r.contains(.5f,.03f));         // status bar
        assertEquals(1-48/2400f,r.maxY(),1e-6);
    }
    @Test public void windowAwayFromGestureAreasReachesItsOwnEdge(){
        // A floating/windowed game in the middle of the display: only the patch margin applies.
        var r=TouchZone.range(200,600,880,1600,PHONE);
        float edgeY=TouchZone.PATCH_HALF*1000/(TouchZone.PATCH_FRAME*1000);
        assertEquals(1-edgeY,r.maxY(),1e-6);assertEquals(edgeY,r.minY(),1e-6);
        assertTrue(r.contains(.5f,.97f));assertTrue(r.contains(.05f,.03f));
        assertFalse(r.contains(.5f,1f));
    }
    @Test public void windowOverlappingGestureAreasIsLimitedInScreenPixels(){
        // Window extends below the display's home bar: limit is the bar, not a fraction of the window.
        var r=TouchZone.range(0,1200,1080,2400,PHONE);
        assertEquals((2400-48-1200)/1200f,r.maxY(),1e-6);
        assertEquals(63/1080f,r.minX(),1e-6);
    }
    @Test public void unknownGestureAreasUseSmallFallbackMargins(){
        var none=TouchZone.range(0,0,1000,2000,null);
        assertEquals(1-TouchZone.FALLBACK_BOTTOM,none.maxY(),1e-6);
        assertEquals(TouchZone.FALLBACK_TOP,none.minY(),1e-6);
        // Sideways the colour-patch margin of a tall window (5*2000/(256*1000)) is the larger one.
        float edgeX=TouchZone.PATCH_HALF*2000/(TouchZone.PATCH_FRAME*1000);
        assertEquals(Math.max(TouchZone.FALLBACK_LEFT,edgeX),none.minX(),1e-6);
        assertEquals(1-Math.max(TouchZone.FALLBACK_RIGHT,edgeX),none.maxX(),1e-6);
        // All-zero or broken insets count as unknown, with the display size kept.
        var zero=TouchZone.range(0,0,1000,2000,new TouchZone.Insets(1000,2000,0,0,0,0));
        assertEquals(none,zero);
        assertFalse(new TouchZone.Insets(1000,2000,600,0,600,0).known());
        assertTrue(TouchZone.range(0,0,0,100,PHONE).empty());
    }
    @Test public void oldRangeMarkersStayValid(){
        var old=new MarkerLayout.Marker(MarkerLayout.Kind.TAP,.08f,.92f,.20f,PATCH);
        var oldTop=new MarkerLayout.Marker(MarkerLayout.Kind.HOLD,.92f,.18f,.03f,PATCH);
        assertTrue(MarkerLayout.valid(old));assertTrue(MarkerLayout.valid(oldTop));
        var l=new MarkerLayout();assertTrue(l.add(old));assertTrue(l.add(oldTop));
        assertEquals(2,MarkerLayout.decode(l.encode()).count());
        for(var r:new TouchZone.Range[]{TouchZone.range(0,0,1080,2400,PHONE),TouchZone.range(0,0,1080,2400,null),
                TouchZone.range(0,0,2400,1080,new TouchZone.Insets(2400,1080,63,80,63,48))}){
            assertTrue(MarkerLayout.valid(old,r));assertTrue(MarkerLayout.valid(oldTop,r));
        }
    }
    @Test public void dragEndsMustStayOutOfGestureAreas(){
        var r=TouchZone.range(0,0,1080,2400,PHONE);
        var down=new MarkerLayout.Marker(MarkerLayout.Kind.DOWN,.5f,.95f,.10f,PATCH);
        var tap=new MarkerLayout.Marker(MarkerLayout.Kind.TAP,.5f,.95f,.10f,PATCH);
        var up=new MarkerLayout.Marker(MarkerLayout.Kind.UP,.5f,.95f,.10f,PATCH);
        assertFalse(MarkerLayout.valid(down,r));     // end 0.95+0.045 goes into the home bar
        assertTrue(MarkerLayout.valid(tap,r));assertTrue(MarkerLayout.valid(up,r));
        // Editor clamp: nearest allowed centre keeps the end above the bar.
        float[] c=TouchZone.clamp(r,MarkerLayout.Kind.DOWN,.5f,.99f,.10f);
        assertTrue(TouchZone.allowed(r,MarkerLayout.Kind.DOWN,c[0],c[1],.10f));
        assertEquals(r.maxY()-.10f*1080/2400,c[1],1e-4);
        float[] t=TouchZone.clamp(r,MarkerLayout.Kind.TAP,.5f,.99f,.10f);
        assertEquals(r.maxY(),t[1],1e-4);
        float[] e=TouchZone.clamp(r,MarkerLayout.Kind.EIGHT,0,0,.10f);
        assertTrue(TouchZone.allowed(r,MarkerLayout.Kind.EIGHT,e[0],e[1],.10f));
    }
    @Test public void perFrameActionsDropDragEndsInGestureAreas(){
        int[] px=new int[64*120];for(int i=0;i<px.length;i++)px[i]=(i*2654435761L&0xffffff)==0?1:(int)(i*2654435761L);
        var f=new PixelTemplateControls.Frame(px,64,120);
        var l=new MarkerLayout();
        assertTrue(l.add(new MarkerLayout.Marker(MarkerLayout.Kind.VERTICAL,.5f,.94f,.10f,MarkerLayout.patch(f,.5f,.94f))));
        var actions=l.actions(f,TouchZone.range(0,0,1080,2400,PHONE));
        assertEquals(1,actions.size());assertEquals(1,actions.get(0).index()); // only the upward drag
        assertTrue(l.actions(f,TouchZone.NONE).isEmpty());
    }
    @Test public void tapModeUsesTheSameRule(){
        var mode=new TapLearning();var scope=new TapLearning.Scope("game.test",1,0,0,1080,2400);
        assertTrue(mode.approve(scope,.5f,.95f,PHONE));     // old limit y<=.95 inclusive, now further
        assertTrue(mode.approve(scope,.5f,.97f,PHONE));
        assertFalse(mode.approve(scope,.5f,.995f,PHONE));
        assertTrue(mode.approve(scope,.5f,.10f,PHONE));     // old limit y>=.18
        assertFalse(mode.approve(scope,.5f,.02f,PHONE));
        assertFalse(mode.approve(scope,.5f,.02f,null));
        assertFalse(mode.approve(scope,Float.NaN,.5f,PHONE));
    }
}
