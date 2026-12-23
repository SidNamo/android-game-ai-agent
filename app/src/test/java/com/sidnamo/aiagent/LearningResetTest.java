package com.sidnamo.aiagent;

import static org.junit.Assert.*;

import java.io.File;
import java.io.IOException;
import java.util.ArrayDeque;
import java.util.List;
import java.util.Random;
import java.util.concurrent.Executor;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

/** 1.0.24 "이 게임 학습 초기화": which files go, which stay, and no save resurrects deleted files. */
public class LearningResetTest {
    @Rule public TemporaryFolder tmp=new TemporaryFolder();
    private static final String P="com.game.run_1080x2400";
    private static final String V="_v100050900950";

    @Before public void roomy(){ExperienceStore.usableOverride=1000*ExperienceRules.GB;}
    @After public void reset(){ExperienceStore.usableOverride=-1;}

    private static File touch(File f,int bytes) throws IOException {
        f.getParentFile().mkdirs();
        java.nio.file.Files.write(f.toPath(),new byte[bytes]);
        return f;
    }

    @Test public void ownsOnlyThisProfilesModelKeys(){
        assertTrue(LearningReset.owns(P,P+"_fast_markers_abc_conv1",null));
        assertTrue(LearningReset.owns(P,P+"_fast_named_conv1"+V,null));
        assertTrue(LearningReset.owns(P,P+"_score_s64",null));
        assertTrue(LearningReset.owns(P,P+"_canvas_s64"+V,null));
        assertTrue(LearningReset.owns(P,P+"_tap_50_40_s64",null));
        assertTrue(LearningReset.owns(P,P+"_markers_x1_s64",null));
        // other window size / other package / prefix-collision package
        assertFalse(LearningReset.owns(P,"com.game.run_1080x2399_fast_named_conv1",null));
        assertFalse(LearningReset.owns(P,"com.game.runner_1080x2400_fast_named_conv1",null));
        assertFalse(LearningReset.owns(P,"com.game_1080x2400_fast_named_conv1",null));
        assertFalse(LearningReset.owns(P,P+"_1080x2400_fast_named_conv1",null));
        // not a model key
        assertFalse(LearningReset.owns(P,P,null));
        assertFalse(LearningReset.owns(P,P+"_markers",null));
        assertFalse(LearningReset.owns(P,P+"_fast_named_conv1_extra",null));
        assertFalse(LearningReset.owns("bad/profile",P+"_canvas_s64",null));
        assertFalse(LearningReset.owns(null,P+"_canvas_s64",null));
        // view filter
        assertTrue(LearningReset.owns(P,P+"_canvas_s64","" ));
        assertFalse(LearningReset.owns(P,P+"_canvas_s64"+V,""));
        assertTrue(LearningReset.owns(P,P+"_canvas_s64"+V,V));
        assertFalse(LearningReset.owns(P,P+"_canvas_s64",V));
        assertEquals("",LearningReset.viewSuffix(P+"_fast_named_conv1"));
        assertEquals(V,LearningReset.viewSuffix(P+"_fast_named_conv1"+V));
        assertNull(LearningReset.viewSuffix("x_y"));
        assertEquals(V,LearningView.suffix(new ScoreRegion.Rect(.1f,.05f,.9f,.95f)));
    }

    @Test public void planListsLearningFilesAndLeavesSettingsAndOtherGames() throws IOException {
        File files=tmp.newFolder("files"),prefs=tmp.newFolder("shared_prefs");
        // this game, two learning views
        File fastAll=touch(new File(files,"fast_v2/"+P+"_fast_named_conv1/model.bin"),100).getParentFile();
        touch(new File(fastAll,"replay.bin"),50);touch(new File(fastAll,"checkpoint.bin"),20);
        touch(new File(fastAll,"exp/n_10.seg"),1000);touch(new File(fastAll,"exp/i_11.seg"),500);
        File fastView=touch(new File(files,"fast_v2/"+P+"_fast_named_conv1"+V+"/model.bin"),100).getParentFile();
        File shot=touch(new File(files,"shot_v1/"+P+"_score_s64/model.bin"),80).getParentFile();
        File tap=touch(new File(files,"shot_v1/"+P+"_tap_5_6_s64"+V+"/model.bin"),10).getParentFile();
        touch(new File(prefs,"game_v3_"+P+"_score_s64.xml"),7);
        touch(new File(prefs,"game_v3_"+P+"_canvas_s64"+V+".xml"),3);
        File episodes=touch(new File(files,"episodes_v1/"+P+".bin"),40);
        // kept: other game, settings, regions, markers, rewards, view, death, common, app settings
        File other=touch(new File(files,"fast_v2/com.other_1080x2400_fast_named_conv1/model.bin"),100).getParentFile();
        File otherSize=touch(new File(files,"shot_v1/com.game.run_1080x2399_score_s64/model.bin"),100).getParentFile();
        File otherEpisodes=touch(new File(files,"episodes_v1/com.other_1080x2400.bin"),40);
        File death=touch(new File(files,"death_region_v1/"+P+".bin"),40);
        File semantic=touch(new File(files,"semantic.litertlm"),40);
        String[] keptPrefs={"agent_settings_v3","agent_common_v1","markers_v1","score_region_v1","score_digits_v1","learn_view_v1",
            "reward_settings_v1","death_timing_v1","game_v3_com.other_1080x2400_score_s64","game_v2_"+P+"_score"};
        for(var k:keptPrefs)touch(new File(prefs,k+".xml"),5);

        var all=LearningReset.plan(files,prefs,P,null,true);
        assertEquals(List.of(fastAll,fastView,shot,tap).stream().sorted().toList(),all.dirs());
        assertEquals(List.of("game_v3_"+P+"_canvas_s64"+V,"game_v3_"+P+"_score_s64"),all.prefs());
        assertTrue(all.files().contains(episodes));
        assertEquals(1000+500+100+50+20+100+80+10+7+3+40,LearningReset.bytes(all,prefs));
        assertEquals(List.of("",V),LearningReset.views(files,prefs,P));

        var current=LearningReset.plan(files,prefs,P,V,false);
        assertEquals(List.of(fastView,tap).stream().sorted().toList(),current.dirs());
        assertEquals(List.of("game_v3_"+P+"_canvas_s64"+V),current.prefs());
        assertTrue(current.files().isEmpty());

        long removed=LearningReset.delete(all);
        assertEquals(1000+500+100+50+20+100+80+10+40,removed);
        for(var f:new File[]{fastAll,fastView,shot,tap,episodes})assertFalse(f.getPath(),f.exists());
        for(var f:new File[]{other,otherSize,otherEpisodes,death,semantic})assertTrue(f.getPath(),f.exists());
        for(var k:keptPrefs)assertTrue(k,new File(prefs,k+".xml").exists());
        assertTrue(new File(files,"fast_v2").isDirectory());
        assertEquals("학습 초기화 완료 · 모델/경험 1.50 GB 삭제",LearningReset.done(3L<<29));
        assertTrue(LearningReset.explanation().contains("남는 것"));
        // nothing for an invalid profile
        assertEquals(0,LearningReset.plan(files,prefs,"",null,true).models());
    }

    /** Executor that runs tasks only when asked, in order (like the single fastIo thread). */
    private static final class Queue implements Executor {
        final ArrayDeque<Runnable> tasks=new ArrayDeque<>();
        @Override public void execute(Runnable r){tasks.add(r);}
        void runAll(){while(!tasks.isEmpty())tasks.poll().run();}
    }

    @Test public void discardedStoreNeverWritesAfterDeletion() throws IOException {
        File files=tmp.newFolder("files");
        var io=new Queue();
        var store=new FastModelStore(files,FastModelStore.ROOT,P+"_fast_named_conv1",FineEncoder.EXTRAS,io);
        store.experience=new ExperienceStore(store.dir(),store.extras,3,io);
        store.install(new FastModelStore.Loaded(new ConvPolicy(new Random(1),FineEncoder.EXTRAS),5,0,0,null));
        io.runAll();
        store.save();io.runAll();
        assertTrue(new File(store.dir(),FastModelStore.MODEL).isFile());
        // A save and an experience append are queued, then the reset discards the store and queues the deletion.
        store.best=9;store.save();
        int[] px=new int[FineEncoder.PIXELS];
        var in=FineEncoder.input(FineEncoder.frame(px),null,null);
        store.experience.append(new ConvPolicy.Transition(in,1,1f,in,false,3,.95f));
        store.discard();
        assertTrue(store.discarded());
        var plan=new Object(){LearningReset.Plan p;};
        io.execute(()->{plan.p=LearningReset.plan(files,null,P,null,false);LearningReset.delete(plan.p);});
        // Later calls on the discarded store (late training result, close from a mode switch) do nothing.
        store.save();store.close();store.experience.append(new ConvPolicy.Transition(in,1,1f,in,false,3,.95f));
        io.runAll();
        assertEquals(1,plan.p.dirs().size());
        assertFalse(store.dir().exists());
        assertFalse(new File(store.dir(),ExperienceStore.DIR).exists());
    }

    @Test public void discardedGameStoreSkipsSaves(){
        // GameStore needs Android preferences; FastModelStore underneath is what writes files.
        var io=new Queue();
        var store=new FastModelStore(tmp.getRoot(),GameStore.ROOT,P+"_score_s64",VisualEncoder.EXTRAS,io);
        store.install(new FastModelStore.Loaded(new ConvPolicy(new Random(2),VisualEncoder.EXTRAS),0,0,0,null));
        store.discard();store.save(store.policy);io.runAll();
        assertFalse(store.dir().exists());
    }
}
