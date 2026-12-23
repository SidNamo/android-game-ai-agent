package com.sidnamo.aiagent;

import static org.junit.Assert.*;
import static com.sidnamo.aiagent.DeathRegionTest.*;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

/** 1.0.17: a long stay on the death screen no longer hides the gameplay registration compares with. */
public class DeathHistoryTest {
    static final int w=W/8,h=H/8;
    static DeathRegion.Image playGrid(int phase){return DeathRegion.Image.whole(grid(window(w,h,phase,false,0),w,h),64,64);}
    static DeathRegion.Image deadGrid(){return DeathRegion.Image.whole(grid(window(w,h,1,true,0xffc62828),w,h),64,64);}

    @Test public void staticScreenRecordedOnce(){
        var dead=deadGrid();
        assertTrue(DeathRegion.recordFrame(0,null,0,dead,DeathRegion.HISTORY_GRID_MS));
        // Same screen a second later: not recorded again (a long death-screen stay cannot evict gameplay).
        assertFalse(DeathRegion.recordFrame(0,dead,5000,deadGrid(),DeathRegion.HISTORY_GRID_MS));
        // A different (gameplay) screen is recorded, but at most once per interval.
        assertTrue(DeathRegion.recordFrame(0,dead,5000,playGrid(0),DeathRegion.HISTORY_GRID_MS));
        assertFalse(DeathRegion.recordFrame(4500,dead,5000,playGrid(0),DeathRegion.HISTORY_GRID_MS));
        assertFalse(DeathRegion.recordFrame(0,dead,5000,null,DeathRegion.HISTORY_GRID_MS));
    }
    @Test public void dwellOnOpenScreenIsDropped(){
        var frames=new ArrayList<DeathRegion.Image>();
        for(int i=0;i<5;i++)frames.add(playGrid(i));
        for(int i=0;i<4;i++)frames.add(deadGrid());
        assertEquals(5,DeathRegion.dwellStart(frames,deadGrid()));
        assertEquals(frames.size(),DeathRegion.dwellStart(frames,null));
        assertEquals(5,DeathRegion.dwellStart(frames.subList(0,5),deadGrid()));
        assertEquals(0,DeathRegion.dwellStart(frames.subList(5,9),deadGrid()));
    }
    @Test public void historyCoversMinutesWithBoundedMemory(){
        assertTrue((long)DeathRegion.HISTORY_GRIDS*DeathRegion.HISTORY_GRID_MS>=60_000);
        assertTrue((long)DeathRegion.HISTORY_SHOTS*DeathRegion.HISTORY_SHOT_MS>=60_000);
        assertTrue(DeathRegion.HISTORY_GRIDS<=240&&DeathRegion.HISTORY_SHOTS<=60);
    }
    @Test public void registrationAfterLongDeathStayUsesEarlierGameplay(){
        int[] deadPx=window(w,h,1,true,0xffc62828);
        var shot=DeathRegion.Image.whole(deadPx,w,h);int[] open=grid(deadPx,w,h);
        // Old behaviour: the buffer is full of death-screen frames -> refused, with counts in the message.
        var onlyDead=new ArrayList<int[]>();for(int i=0;i<48;i++)onlyDead.add(open.clone());
        var refused=DeathRegion.create(PANEL,shot,open,onlyDead,List.of());
        assertEquals(DeathRegion.Reason.TOO_FEW_PLAY,refused.reason());
        assertEquals(48,refused.playCount());
        assertTrue(DeathRegion.refusal(refused).contains("플레이 기록 48장 중 다른 화면 0장"));
        // New: gameplay before the stay is kept and the stay is dropped -> accepted.
        var frames=new ArrayList<DeathRegion.Image>();
        for(int i=0;i<6;i++)frames.add(playGrid(i));
        for(int i=0;i<3;i++)frames.add(DeathRegion.Image.whole(open.clone(),64,64));
        frames.subList(DeathRegion.dwellStart(frames,DeathRegion.Image.whole(open,64,64)),frames.size()).clear();
        var grids=new ArrayList<int[]>();for(var f:frames)grids.add(f.px());
        var ok=DeathRegion.create(PANEL,shot,open,grids,List.of());
        assertEquals(DeathRegion.Reason.OK,ok.reason());
        assertEquals(6,ok.playCount());
    }
}
