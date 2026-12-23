package com.sidnamo.aiagent;

import static org.junit.Assert.*;

import java.util.List;
import org.junit.Test;

public class OwnOverlaysTest {
    @Test public void cropClipsWindowToShot(){
        assertArrayEquals(new int[]{0,0,1080,2400},OwnOverlays.crop(1080,2400,0,0,1080,2400));
        assertArrayEquals(new int[]{100,200,500,600},OwnOverlays.crop(1080,2400,100,200,600,800));
        // Partly off screen: clipped, and no longer the whole window.
        int[] c=OwnOverlays.crop(1080,2400,-10,2300,500,2500);
        assertArrayEquals(new int[]{0,2300,500,100},c);
        assertFalse(OwnOverlays.whole(c,-10,2300,500,2500));
        assertTrue(OwnOverlays.whole(OwnOverlays.crop(1080,2400,100,200,600,800),100,200,600,800));
        assertNull(OwnOverlays.crop(1080,2400,2000,0,2100,10));
        assertNull(OwnOverlays.crop(0,0,0,0,10,10));
    }
    @Test public void masksMoveIntoCropAndClip(){
        int[] crop={100,200,500,600};
        var m=OwnOverlays.cropMasks(crop,List.of(new int[]{50,150,150,250},new int[]{900,900,1000,1000},new int[]{300,400,310,410}));
        assertEquals(2,m.size());
        assertArrayEquals(new int[]{0,0,50,50},m.get(0));
        assertArrayEquals(new int[]{200,200,210,210},m.get(1));
        assertTrue(OwnOverlays.cropMasks(null,List.of(new int[]{0,0,1,1})).isEmpty());
        assertTrue(OwnOverlays.cropMasks(crop,List.of(new int[]{5,5,5,9})).isEmpty());
    }
    @Test public void maskPixelsPaintsOnlyInside(){
        int w=10,h=8;int[] px=new int[w*h];java.util.Arrays.fill(px,0xffffffff);
        int n=OwnOverlays.maskPixels(px,w,h,List.of(new int[]{8,6,20,20}));
        assertEquals(4,n);
        assertEquals(OwnOverlays.MASK,px[6*w+8]);assertEquals(OwnOverlays.MASK,px[7*w+9]);
        assertEquals(0xffffffff,px[5*w+8]);assertEquals(0xffffffff,px[6*w+7]);
    }
    /** The digits of the log window over the score area never reach the score reader. */
    @Test public void logWindowOverScoreIsMasked(){
        // Game window 0..1000 x 0..2000; log window drawn at 600..1000 x 0..300 (screen).
        int[] crop=OwnOverlays.crop(1000,2000,0,0,1000,2000);
        int w=crop[2],h=crop[3];int[] px=new int[w*h];java.util.Arrays.fill(px,0xff123456);
        OwnOverlays.maskPixels(px,w,h,OwnOverlays.cropMasks(crop,List.of(new int[]{600,0,1000,300})));
        for(int y=0;y<300;y++)for(int x=600;x<1000;x++)assertEquals(OwnOverlays.MASK,px[y*w+x]);
        assertEquals(0xff123456,px[299*w+599]);assertEquals(0xff123456,px[300*w+600]);
    }
    @Test public void coveredCellsFollowTheArea(){
        double[] area={0,0,640,640}; // 10 px cells
        boolean[] c=OwnOverlays.coveredCells(area,List.of(new int[]{100,100,120,120}));
        int n=0;for(boolean b:c)if(b)n++;
        // 1px margin: 99..121 -> cells 9..12 in both axes.
        assertEquals(16,n);
        assertTrue(c[9*64+9]);assertTrue(c[12*64+12]);assertFalse(c[13*64+12]);assertFalse(c[8*64+9]);
        // Outside the area: nothing.
        c=OwnOverlays.coveredCells(area,List.of(new int[]{700,700,800,800}));
        for(boolean b:c)assertFalse(b);
        // Learning view offset: area 100..420 (5 px cells).
        c=OwnOverlays.coveredCells(new double[]{100,100,420,420},List.of(new int[]{0,0,106,106}));
        n=0;for(boolean b:c)if(b)n++;
        assertEquals(4,n);assertTrue(c[0]);assertTrue(c[65]);
        int[] grid=new int[64*64];
        assertEquals(4,OwnOverlays.maskGrid(grid,new double[]{100,100,420,420},List.of(new int[]{0,0,106,106})));
        assertEquals(OwnOverlays.MASK,grid[65]);
        assertEquals(0,OwnOverlays.maskGrid(grid,area,List.of()));
    }
    @Test public void clampKeepsWindowOnScreen(){
        assertArrayEquals(new int[]{900,2200},OwnOverlays.clamp(2000,3000,180,200,1080,2400));
        assertArrayEquals(new int[]{0,0},OwnOverlays.clamp(-50,-5,180,200,1080,2400));
        assertArrayEquals(new int[]{300,400},OwnOverlays.clamp(300,400,180,200,1080,2400));
        // Folded (unfolded position 1700 on a 2200 wide screen -> narrow 900 screen).
        assertArrayEquals(new int[]{760,400},OwnOverlays.clamp(1700,400,140,140,900,2000));
        // Too large to fit: top-left.
        assertArrayEquals(new int[]{0,0},OwnOverlays.clamp(50,50,2000,3000,1080,2400));
    }
    @Test public void menuOpensBesideTheButton(){
        // Button on the right edge: menu to its left.
        assertArrayEquals(new int[]{580,100},OwnOverlays.menuPosition(940,100,140,140,360,500,1080,2400));
        // Button on the left: menu to its right.
        assertArrayEquals(new int[]{140,100},OwnOverlays.menuPosition(0,100,140,140,360,500,1080,2400));
        // Near the bottom: pushed up to stay on screen.
        assertArrayEquals(new int[]{140,1900},OwnOverlays.menuPosition(0,2300,140,140,360,500,1080,2400));
    }
    @Test public void menuHoldRestoresPreviousPause(){
        var m=new OwnOverlays.MenuHold();
        m.open(false);assertTrue(m.open());assertFalse(m.close(true));
        m.open(true);assertTrue(m.close(true));
        // Pausing from the menu keeps it paused after closing, and the reverse.
        m.open(false);m.toggleWanted();assertTrue(m.wanted());assertTrue(m.close(true));
        m.open(true);m.toggleWanted();assertFalse(m.close(true));
        // Reopening while open does not overwrite the remembered choice.
        m.open(false);m.open(true);assertFalse(m.close(true));
        // Not open: the current state stays.
        assertTrue(m.close(true));assertFalse(m.close(false));
        m.open(true);m.reset();assertFalse(m.open());
    }
    @Test public void holdReasonNamesTheThermalStage(){
        assertNull(OwnOverlays.holdReason(true,0));
        assertNull(OwnOverlays.holdReason(true,2));
        assertTrue(OwnOverlays.holdReason(true,3).contains("발열로 일시 중지 (온도 단계: 심각)"));
        assertTrue(OwnOverlays.holdReason(false,4).contains("위험"));
        assertTrue(OwnOverlays.holdReason(false,1).startsWith("화면 꺼짐"));
        assertEquals("알 수 없음(9)",OwnOverlays.thermalLabel(9));
    }
    /** 1.0.19 heat warning: thermal stage -> floating button icon/colour, board row and change events. */
    @Test public void heatStageDrivesIconRowAndEvents(){
        assertEquals(OwnOverlays.Heat.NONE,OwnOverlays.heat(0));
        assertEquals(OwnOverlays.Heat.NONE,OwnOverlays.heat(1));
        assertEquals(OwnOverlays.Heat.WARN,OwnOverlays.heat(2));
        for(int t=3;t<=6;t++)assertEquals(OwnOverlays.Heat.HOLD,OwnOverlays.heat(t));
        assertNull(OwnOverlays.heatIcon(OwnOverlays.Heat.NONE));
        assertEquals("⚠",OwnOverlays.heatIcon(OwnOverlays.Heat.WARN));
        assertEquals("⚠",OwnOverlays.heatIcon(OwnOverlays.Heat.HOLD));
        assertEquals(0,OwnOverlays.heatColor(OwnOverlays.Heat.NONE));
        assertEquals(0xddef6c00,OwnOverlays.heatColor(OwnOverlays.Heat.WARN));
        assertEquals(0xddd32f2f,OwnOverlays.heatColor(OwnOverlays.Heat.HOLD));
        assertEquals("정상",OwnOverlays.heatRow(0));
        assertEquals("정상 (온도 단계: 가벼움)",OwnOverlays.heatRow(1));
        assertTrue(OwnOverlays.heatRow(2).startsWith("경고 (온도 단계: 보통)"));
        assertTrue(OwnOverlays.heatRow(4).startsWith("심각 (온도 단계: 위험)"));
        var N=OwnOverlays.Heat.NONE;var W=OwnOverlays.Heat.WARN;var H=OwnOverlays.Heat.HOLD;
        assertNull(OwnOverlays.heatEvent(N,N));assertNull(OwnOverlays.heatEvent(H,H));
        assertEquals("발열 경고: 속도 낮춤",OwnOverlays.heatEvent(N,W));
        assertEquals("발열 심각: 학습 일시 중지",OwnOverlays.heatEvent(W,H));
        assertEquals("발열 심각: 학습 일시 중지",OwnOverlays.heatEvent(N,H));
        assertEquals("발열 경고: 속도 낮춤",OwnOverlays.heatEvent(H,W));
        assertEquals("발열 해제 · 재개",OwnOverlays.heatEvent(H,N));
        assertEquals("발열 해제 · 재개",OwnOverlays.heatEvent(W,N));
        var b=new StatusBoard(java.time.ZoneOffset.UTC);
        b.heat(OwnOverlays.heatRow(3));b.reset();
        assertTrue(b.rows(0).get(StatusBoard.ROWS.indexOf("발열")).startsWith("발열: 심각"));
    }
}
