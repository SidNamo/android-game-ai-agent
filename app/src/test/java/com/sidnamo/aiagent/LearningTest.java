package com.sidnamo.aiagent;

import org.junit.Test;
import java.util.Random;
import static org.junit.Assert.*;

public class LearningTest {
    @Test public void coinsAndHighScoreAreNotGoals(){
        assertNull(RewardModel.read("Coins: 500\nHigh Score: 999").metric());
        var before=RewardModel.read("Score: 7\nCoins: 0");
        assertEquals(0.0,RewardModel.reward(before,RewardModel.read("Score: 7\nCoins: 900")),0.0);
        assertEquals(-2.0,RewardModel.reward(before,RewardModel.read("Game Over\nCoins: 900")),0.0);
    }
    @Test public void progressAndUnknownAreSeparated(){
        var before=RewardModel.read("점수: 7");
        assertEquals(2.0,RewardModel.reward(before,RewardModel.read("점수: 9")),0.0);
        assertNull(RewardModel.reward(before,RewardModel.read("Score: 1")));
        assertNull(RewardModel.reward(before,RewardModel.read("Coins: 99")));
        assertNull(RewardModel.reward(before,RewardModel.read("Score: 9\nShop\nPrice: 10 coins")));
        assertTrue(RewardModel.read("Score: 9\nVictory").terminal());
    }
    @Test public void cannotFarmPreviouslyReachedScore(){
        var tracker=new RewardModel.ProgressTracker();
        var low=RewardModel.read("Score: 2");
        var high=RewardModel.read("Score: 8");
        assertNull(tracker.observe(null,low));
        assertEquals(5.0,tracker.observe(low,high),0.0);
        assertNull(tracker.observe(high,low));
        assertEquals(0.0,tracker.observe(low,high),0.0);
        assertEquals(-2.0,tracker.observe(high,RewardModel.read("Game Over\nCoins: 1000")),0.0);
        assertNull(tracker.observe(null,low));
        assertEquals(5.0,tracker.observe(low,high),0.0);
    }
    @Test public void learnsAndRestores(){
        var q=new QTable(new Random(1));
        boolean[] actions={true,true,false,false,false};
        for(int i=0;i<40;i++){
            q.learn("s",QTable.WAIT,-1,"s",true,actions);
            q.learn("s",QTable.FORWARD,2,"s",true,actions);
        }
        assertEquals(QTable.FORWARD,q.choose("s",actions,false));
        var restored=QTable.decode(q.encode(),new Random(2));
        assertEquals(80,restored.updates());
        assertEquals(QTable.FORWARD,restored.choose("s",actions,false));
        assertEquals(QTable.WAIT,restored.choose("s",new boolean[]{true,false,false,false,false},false));
        assertEquals(0,QTable.decode("broken",new Random()).updates());
    }
    @Test public void neuralLearnsAndRestores(){
        var p=Inputs.policy(12);
        var state=Inputs.block(0,0,4,4,1);
        for(int i=0;i<100;i++){
            p.learnDiscounted(state,0,-2,state,true,3,.95f);
            p.learnDiscounted(state,1,4,state,true,3,.95f);
        }
        assertEquals(1,p.choose(state,3,false));
        var restored=Inputs.reload(p);
        assertEquals(200,restored.updates());
        assertEquals(1,restored.choose(state,3,false));
        assertEquals(0,restored.choose(state,1,false));
        assertEquals(VisualEncoder.EXTRAS,restored.extras);
        // A screen-share (8 extras) file is not a screenshot-lane model and vice versa.
        try{assertNull(ConvPolicy.readModel(new java.io.ByteArrayInputStream(Inputs.model(p)),new Random(1)));}catch(java.io.IOException e){throw new AssertionError(e);}
    }
    @Test public void neuralMasksExtendedActions(){
        var p=Inputs.policy(9);
        var s=Inputs.blank();
        for(int i=0;i<30;i++)p.learnDiscounted(s,NeuralPolicy.ATTACK,4,s,true,1<<NeuralPolicy.ATTACK,.95f);
        for(int i=0;i<40;i++)assertEquals(NeuralPolicy.ATTACK,p.choose(s,1<<NeuralPolicy.ATTACK,true));
        assertEquals(NeuralPolicy.DODGE,p.choose(s,1<<NeuralPolicy.DODGE,false));
    }
    @Test public void extendedGoalLabels(){
        assertEquals("lap",RewardModel.read("Lap: 1").metric().name());
        assertEquals("distance",RewardModel.read("거리: 100").metric().name());
        assertEquals("survival",RewardModel.read("생존시간: 15").metric().name());
        assertTrue(RewardModel.read("Score: 12\nSubscribe").blocked());
    }
    @Test public void selectsChangingMetricsAndRejectsConflicts(){
        var g=new GoalSelector();
        assertNull(g.observe("Coins: 500\nScore: 1\nLevel: 3").metric());
        assertNull(g.observe("Score: 2\nLevel: 3").metric());
        assertEquals("score",g.observe("Score: 3\nLevel: 3").metric().name());
        for(int i=0;i<41;i++)g.observe("Score: 3\nLevel: "+(i+4));
        assertEquals("level",g.selected());
        assertNull(RewardModel.read("Score: 1\nScore: 99").metric());
        assertEquals(125,RewardModel.read("Survival time: 02:05").metric().value());
        assertNull(RewardModel.read("Time: 02:05\nCoins: 500").metric());
    }
    @Test public void positiveDemonstrationsCanImprovePreference(){
        var p=Inputs.policy(3);
        var s=Inputs.block(0,0,4,4,1);
        for(int i=0;i<100;i++)p.learnHuman(s,NeuralPolicy.DODGE,3,s,true,129,129);
        assertEquals(NeuralPolicy.DODGE,p.choose(s,129,false));
        assertEquals(100,p.updates());
    }
    @Test public void policyCanDistinguishDifferentStates(){
        var p=Inputs.policy(17);
        var left=Inputs.block(0,0,4,16,1);var right=Inputs.block(12,0,16,16,1);
        var rand=new Random(8);
        for(int i=0;i<400;i++){
            boolean l=rand.nextBoolean();var x=l?left:right;
            int a=rand.nextBoolean()?QTable.LEFT:QTable.RIGHT;
            p.learnDiscounted(x,a,a==(l?QTable.LEFT:QTable.RIGHT)?3:-2,x,true,12,.95f);
        }
        assertEquals(QTable.LEFT,p.choose(left,12,false));
        assertEquals(QTable.RIGHT,p.choose(right,12,false));
    }
    @Test public void syntheticBenchUsesSeparateLegalActionSets(){
        for(var task:AgentBenchmark.Task.values()){
            assertEquals(2,Integer.bitCount(AgentBenchmark.mask(task)));
            var left=AgentBenchmark.observation(task,0,0);
            var right=AgentBenchmark.observation(task,0,1);
            assertFalse(java.util.Arrays.equals(left.current().lum(),right.current().lum()));
            assertEquals(VisualEncoder.EXTRAS,left.extras().length);
        }
        assertNull(AgentBenchmark.run(AgentBenchmark.Task.RACING,()->true));
    }
    @Test public void syntheticLearningBeatsRandomOnEachTask(){
        for(var task:AgentBenchmark.Task.values()){
            var r=AgentBenchmark.run(task,()->false);
            assertNotNull(r);
            System.out.println(task+" random="+r.randomCorrect()+" learned="+r.learnedCorrect()+" trials="+r.trials());
            assertEquals(720,r.updates());
            assertTrue(task+" learned policy should beat seeded random baseline",r.learnedCorrect()>r.randomCorrect());
        }
    }
    @Test public void visualFusionAndCompoundActions(){
        int[] p=new int[VisualEncoder.PIXELS],q=new int[VisualEncoder.PIXELS];
        java.util.Arrays.fill(p,0xffff0000);java.util.Arrays.fill(q,0xff0000ff);
        var old=VisualEncoder.frame(p);var now=VisualEncoder.frame(q);
        var hint=SceneHints.infer("Lap: 2\nAccelerate",java.util.Map.of("Car",.9f));
        assertEquals(SceneHints.Genre.RACING,hint.genre());
        var in=VisualEncoder.encode(now,old,hint);
        assertEquals(VisualEncoder.EXTRAS,in.extras().length);
        float[] f=FineEncoder.tensor(in);
        assertEquals(64*64*4,f.length);
        assertTrue(f[VisualEncoder.PIXELS]<0);        // red -> blue: luminance dropped
        assertTrue(f[2*VisualEncoder.PIXELS]<0);      // blue: negative red-blue
        assertEquals(SceneHints.Genre.UNKNOWN,SceneHints.infer("",java.util.Map.of("Car",.9f)).genre());
        int mask=(1<<QTable.FORWARD)|(1<<QTable.LEFT);
        assertTrue(CompoundAction.eligible(CompoundAction.ACCEL_LEFT,mask,true,false));
        assertFalse(CompoundAction.eligible(CompoundAction.ACCEL_LEFT,mask,false,false));
        assertFalse(CompoundAction.eligible(CompoundAction.ACCEL_RIGHT,mask,true,false));
        assertTrue(CompoundAction.eligible(CompoundAction.LEFT_ATTACK,1<<NeuralPolicy.ATTACK,false,true));
        assertFalse(CompoundAction.eligible(CompoundAction.LEFT_ATTACK,1<<NeuralPolicy.ATTACK,false,false));
        assertTrue(CompoundAction.eligible(CompoundAction.JOYSTICK_UP_LEFT,0,false,true));
        assertTrue(CompoundAction.eligible(CompoundAction.JOYSTICK_DOWN_RIGHT,0,false,true));
        assertFalse(CompoundAction.eligible(CompoundAction.JOYSTICK_UP_LEFT,0,false,false));
        assertEquals(new CompoundAction.Direction(-1,-1),CompoundAction.joystickDirection(CompoundAction.JOYSTICK_UP_LEFT));
        assertEquals(new CompoundAction.Direction(0,-1),CompoundAction.joystickDirection(QTable.FORWARD));
        assertNull(CompoundAction.joystickDirection(CompoundAction.ACCEL_LEFT));
        assertEquals(18,CompoundAction.COUNT);
        assertEquals(30,NeuralPolicy.ACTIONS);
    }
    @Test public void tracksMovingRegionsAndClearsOnReset(){
        int side=16;
        int[] a=new int[side*side],b=new int[a.length];
        java.util.Arrays.fill(a,0xff202020);java.util.Arrays.fill(b,0xff202020);
        for(int y=4;y<7;y++)for(int x=3;x<6;x++){a[y*side+x]=0xffff2020;b[y*side+x+2]=0xffff2020;}
        var tracker=new RegionTracker();
        var first=tracker.update(a,side);var next=tracker.update(b,side);
        assertEquals(1,first.size());assertEquals(1,next.size());
        assertEquals(first.get(0).id(),next.get(0).id());
        assertEquals(2f/side,next.get(0).dx(),.0001f);
        assertEquals(1,RegionTracker.features(next)[0],0f);
        tracker.reset();assertEquals(0f,tracker.update(b,side).get(0).dx(),0f);
    }
    @Test public void regionTrackerKeepsIdentityAcrossShortOcclusion(){
        int side=16;int[] visible=new int[side*side],blank=new int[side*side],moved=new int[side*side];
        java.util.Arrays.fill(visible,0xff202020);java.util.Arrays.fill(blank,0xff202020);java.util.Arrays.fill(moved,0xff202020);
        for(int y=4;y<7;y++)for(int x=3;x<6;x++)visible[y*side+x]=0xffff2020;
        for(int y=4;y<7;y++)for(int x=5;x<8;x++)moved[y*side+x]=0xffff2020;
        var tracker=new RegionTracker();
        int id=tracker.update(visible,side).get(0).id();
        assertTrue(tracker.update(blank,side).isEmpty());
        var recovered=tracker.update(moved,side);
        assertEquals(1,recovered.size());assertEquals(id,recovered.get(0).id());
        assertEquals(1f/side,recovered.get(0).dx(),.0001f);
    }
    @Test public void regionTrackerPredictsMotionAcrossMissingCapture(){
        int side=16;int[] a=new int[side*side],b=new int[a.length],blank=new int[a.length],d=new int[a.length];
        for(int[] frame:new int[][]{a,b,blank,d})java.util.Arrays.fill(frame,0xff202020);
        for(int y=4;y<7;y++)for(int x=3;x<6;x++)a[y*side+x]=0xffff2020;
        for(int y=4;y<7;y++)for(int x=5;x<8;x++)b[y*side+x]=0xffff2020;
        for(int y=4;y<7;y++)for(int x=9;x<12;x++)d[y*side+x]=0xffff2020;
        var tracker=new RegionTracker();int id=tracker.update(a,side).get(0).id();
        tracker.update(b,side);assertTrue(tracker.update(blank,side).isEmpty());
        var recovered=tracker.update(d,side);
        assertEquals(id,recovered.get(0).id());assertEquals(2f/side,recovered.get(0).dx(),.0001f);
    }
    @Test public void regionTrackerExpiresStaleTracksAndBoundsFeatures(){
        int side=16;int[] visible=new int[side*side],blank=new int[side*side];
        java.util.Arrays.fill(visible,0xff202020);java.util.Arrays.fill(blank,0xff202020);
        for(int y=4;y<7;y++)for(int x=3;x<6;x++)visible[y*side+x]=0xffff2020;
        var tracker=new RegionTracker();int old=tracker.update(visible,side).get(0).id();
        tracker.update(blank,side);tracker.update(blank,side);tracker.update(blank,side);
        int[] fresh=visible.clone();for(int y=4;y<7;y++)for(int x=3;x<6;x++)fresh[y*side+x]=0xff20ff20;
        var next=tracker.update(fresh,side);
        assertEquals(1,next.size());assertNotEquals(old,next.get(0).id());
        assertEquals(RegionTracker.FEATURES,RegionTracker.features(next).length);
    }
    @Test public void unlabelledResourceIdsAreNarrowlyScoped(){
        assertEquals(QTable.LEFT,ControlEvidence.action("game.example:id/btn_move_left","game.example"));
        assertEquals(-1,ControlEvidence.action("other.app:id/btn_move_left","game.example"));
        assertEquals(-1,ControlEvidence.action("game.example:id/btn_buy","game.example"));
        assertEquals(-1,ControlEvidence.action("game.example:id/btn_left_confirm_purchase","game.example"));
        assertTrue(ControlEvidence.joystick("game.example:id/movement_joystick","game.example"));
        assertFalse(ControlEvidence.joystick("game.example:id/joystick_settings","game.example"));
    }
    @Test public void visibleMissionCanGuideOnlySupportedMetrics(){
        var g=new GoalSelector();
        String text="Mission: Survive for 60 seconds\nScore: 1\nSurvival time: 00:10";
        assertEquals("survival",GoalInstruction.read(text));
        assertNull(g.observe(text).metric());assertNull(g.observe(text).metric());
        assertEquals("survival",g.observe(text).metric().name());
        assertEquals("",GoalInstruction.read("Mission: Buy coins"));
        assertEquals("",GoalInstruction.read("Mission: Survive\nObjective: Finish race"));
        var missing=new GoalSelector();
        for(int i=0;i<5;i++)missing.observe("Mission: Survive\nCoins: 500");
        assertEquals("",missing.selected());
    }
    @Test public void delayedRewardCreditDoesNotCrossInterruptions(){
        var a=Inputs.blank();var b=Inputs.blank();var c=Inputs.blank();var d=Inputs.blank();
        var credit=new TemporalCredit();
        assertTrue(credit.add(new TemporalCredit.Step(a,1,0,b,false,3),3).isEmpty());
        assertTrue(credit.add(new TemporalCredit.Step(b,1,0,c,false,3),3).isEmpty());
        var returns=credit.add(new TemporalCredit.Step(c,1,4,d,true,3),3);
        assertEquals(2,returns.size());
        assertEquals(4*.95*.95,returns.get(0).reward(),.00001);
        assertEquals(.95*.95*.95,returns.get(0).discount(),.00001);
        assertTrue(returns.get(0).terminal());
        credit.add(new TemporalCredit.Step(a,1,1,b,false,3),3);
        assertTrue(credit.add(new TemporalCredit.Step(c,1,4,d,true,3),3).isEmpty());
        assertEquals(2,TemporalCredit.horizon(SceneHints.Genre.RACING));
        assertEquals(4,TemporalCredit.horizon(SceneHints.Genre.IDLE));
    }
    private static void arrow(int[] p,int w,int cx,int cy,int dir){
        for(int y=0;y<15;y++)for(int x=0;x<15;x++)
            if(PixelPad.template(dir,(x+.5)/15,(y+.5)/15))p[(cy-7+y)*w+cx-7+x]=0xffffffff;
    }
    @Test public void recognizesOnlyCompleteDirectionalPad(){
        int w=192,h=192;int[] p=new int[w*h];java.util.Arrays.fill(p,0xff202020);
        arrow(p,w,48,112,1);arrow(p,w,26,134,2);arrow(p,w,70,134,3);
        assertNull(PixelPad.detect(p,w,h));
        arrow(p,w,48,156,4);
        var pad=PixelPad.detect(p,w,h);assertNotNull(pad);
        assertTrue(pad.left().x()<pad.right().x());assertTrue(pad.up().y()<pad.down().y());
        assertEquals(48f/w,pad.up().x(),.02f);
    }
    @Test public void plannerFindsDelayedReturnAndPersists(){
        var p=new ExperiencePlanner();
        int both=(1<<1)|(1<<2),only=1<<1;
        for(int i=0;i<5;i++){
            p.observe(10,1,0,20,only,false);
            p.observe(10,2,1,0,0,true);
            p.observe(20,1,0,30,only,false);
            p.observe(30,1,4,0,0,true);
        }
        assertEquals(2,p.choose(10,both,1).action());
        assertEquals(1,p.choose(10,both,5).action());
        assertNull(p.choose(10,only,5));
        var restored=ExperiencePlanner.decode(p.encode());
        assertEquals(4,restored.size());assertEquals(1,restored.choose(10,both,5).action());
        assertEquals(0,ExperiencePlanner.decode("bad").size());
        assertNull(new ExperiencePlanner().choose(10,both,5));
    }
    @Test public void plannerPrefersLowerRiskWhenExpectedReturnIsClose(){
        var p=new ExperiencePlanner();int mask=(1<<1)|(1<<2);
        for(double reward:new double[]{5,5,5,-5,-5})p.observe(77,1,reward,0,0,true);
        for(int i=0;i<5;i++)p.observe(77,2,.5,0,0,true);
        var plan=p.choose(77,mask,1);
        assertNotNull(plan);assertEquals(2,plan.action());
        assertTrue(plan.value()>0);
        var restored=ExperiencePlanner.decode(p.encode());
        assertEquals(2,restored.choose(77,mask,1).action());
        assertTrue(p.encode().startsWith("3\n"));
    }
    @Test public void plannerReadsLegacyFormatAndRejectsInvalidVariance(){
        var legacy=ExperiencePlanner.decode("1\n10,1,0,0,0,1,3,3\n");
        assertEquals(1,legacy.size());
        assertEquals(1,ExperiencePlanner.decode("2\n10,1,0,0,0,1,3,3,3\n").size());
        assertEquals(0,ExperiencePlanner.decode("3\n10,1,0,0,0,1,3,3,3,999\n").size());
    }
    @Test public void plannerPreservesOverflowRewardMoments(){
        var p=new ExperiencePlanner();int mask=(1<<1)|(1<<2);
        for(int i=1;i<=5;i++)p.observe(88,1,5,i,1,false);
        for(int i=0;i<5;i++)p.observe(88,2,1,0,0,true);
        var before=p.choose(88,mask,1);
        assertNotNull(before);assertEquals(1,before.action());assertEquals(5,before.value(),0);
        var after=ExperiencePlanner.decode(p.encode()).choose(88,mask,1);
        assertNotNull(after);assertEquals(before.action(),after.action());assertEquals(before.value(),after.value(),0);
    }
    @Test public void diagonalActionsRoundTripInExpandedPolicyHead(){
        var p=Inputs.policy(71);var state=Inputs.blank();
        int action=CompoundAction.JOYSTICK_UP_LEFT;
        assertEquals(action,p.choose(state,1<<action,false));
        assertEquals(action,Inputs.reload(p).choose(state,1<<action,false));
    }
    @Test public void semanticBoxesBindOnlyUniqueVisibleTracks(){
        var hint=SemanticHint.parse("genre=survival;goal=survival;player=character;hazard=enemy;pbox=10,10,30,30;hbox=60,60,80,80");
        assertNotNull(hint);
        var p=new RegionTracker.Region(1,.2f,.2f,.02f,.2f,0,0);
        var h=new RegionTracker.Region(2,.7f,.7f,.02f,.3f,0,0);
        var binding=SemanticTracks.bind(hint,java.util.List.of(p,h),100);
        assertEquals(1,binding.player());assertEquals(2,binding.hazard());
        var moved=new RegionTracker.Region(1,.4f,.2f,.02f,.2f,.2f,0);
        assertEquals(moved,SemanticTracks.view(binding,java.util.List.of(moved,h),200).player());
        assertNull(SemanticTracks.view(binding,java.util.List.of(h),200).player());
        assertNull(SemanticTracks.view(binding,java.util.List.of(p,h),90101).player());
        var duplicate=new RegionTracker.Region(3,.25f,.25f,.01f,.2f,0,0);
        assertEquals(0,SemanticTracks.bind(hint,java.util.List.of(p,h,duplicate),100).player());
        assertNull(SemanticHint.parse("genre=survival;goal=score;player=character;hazard=enemy;pbox=30,10,10,30;hbox=unknown"));
        assertNull(SemanticHint.parse("genre=survival;goal=score;player=unknown;hazard=enemy;pbox=10,10,30,30;hbox=unknown"));
    }
    @Test public void semanticBoxesRejectOverlapAndOutOfRange(){
        var hint=SemanticHint.parse("genre=crossing;goal=distance;player=animal;hazard=traffic;pbox=10,10,40,40;hbox=15,15,35,35");
        assertNotNull(hint);
        var p=new RegionTracker.Region(1,.2f,.2f,.02f,.2f,0,0);
        var binding=SemanticTracks.bind(hint,java.util.List.of(p),0);
        assertEquals(0,binding.player());assertEquals(0,binding.hazard());
        assertNull(SemanticHint.parse("genre=crossing;goal=distance;player=animal;hazard=traffic;pbox=90,90,105,105;hbox=unknown"));
        assertNull(SemanticHint.parse("genre=crossing;goal=distance;player=animal;hazard=none;pbox=unknown;hbox=15,15,35,35"));
    }
    @Test public void unknownControlsRequireStableExplicitTeaching(){
        var t=new ControlTeaching();
        var c=new ControlTeaching.Candidate("game:id/btn_alpha",20,40,60,80);
        assertTrue(ControlTeaching.candidateId(c.id(),"game"));
        assertFalse(ControlTeaching.candidateId("game:id/btn_buy","game"));
        assertFalse(ControlTeaching.candidateId("other:id/btn_alpha","game"));
        t.observe(java.util.List.of(c),100);
        assertEquals(-1,t.action(c));assertEquals(QTable.FORWARD,t.cycle());
        assertFalse(t.teach(c,java.util.List.of(c),200));
        t.observe(java.util.List.of(c),300);
        assertFalse(t.teach(c,java.util.List.of(c,c),400));
        assertTrue(t.teach(c,java.util.List.of(c),400));
        assertEquals(0,t.selected());assertEquals(QTable.FORWARD,t.action(c));
        var moved=new ControlTeaching.Candidate(c.id(),21,40,61,80);
        assertEquals(-1,t.action(moved));t.observe(java.util.List.of(moved),500);
        assertEquals(-1,t.action(c));assertEquals(0,t.approvedCount());
        t.clear();assertEquals(0,t.selected());
    }
    @Test public void taughtControlExpiresOnLossOrStaleObservation(){
        var t=new ControlTeaching();
        var c=new ControlTeaching.Candidate("game:id/btn_beta",20,40,60,80);
        t.observe(java.util.List.of(c),100);t.observe(java.util.List.of(c),200);t.cycle();
        assertFalse(t.teach(c,java.util.List.of(c),2800));
        t.observe(java.util.List.of(c),3000);
        assertTrue(t.teach(c,java.util.List.of(c),3100));
        t.observe(java.util.List.of(),3200);
        assertEquals(-1,t.action(c));assertEquals(0,t.approvedCount());
        t.observe(java.util.List.of(c),3300);t.observe(java.util.List.of(c),3400);
        assertEquals(-1,t.action(c));
    }
    @Test public void inverseDynamicsAbstainsUntilAllLegalActionsHaveEvidence(){
        var m=new VisualActionInference();int mask=1|(1<<QTable.LEFT)|(1<<QTable.RIGHT);
        var before=Inputs.blank();var left=Inputs.block(0,0,4,16,.4f);var right=Inputs.block(12,0,16,16,.4f);
        for(int i=0;i<3;i++){m.observe(before,QTable.LEFT,left,mask);m.observe(before,QTable.RIGHT,right,mask);}
        assertEquals(-1,m.infer(before,left,mask)); // WAIT evidence is mandatory.
        for(int i=0;i<3;i++)m.observe(before,QTable.WAIT,before,mask);
        assertEquals(QTable.LEFT,m.infer(before,left,mask));
        assertEquals(QTable.RIGHT,m.infer(before,right,mask));
        assertEquals(-1,m.infer(before,before,mask));
        assertEquals(-1,m.infer(before,left,mask|(1<<NeuralPolicy.ATTACK)));
        m.clear();assertEquals(-1,m.infer(before,left,mask));
    }
    @Test public void inverseDynamicsAbstainsOnAmbiguousVisualEffects(){
        var m=new VisualActionInference();int mask=1|(1<<QTable.LEFT)|(1<<QTable.RIGHT);
        var before=Inputs.blank();var changed=Inputs.block(0,0,4,16,.4f);
        for(int i=0;i<3;i++){
            m.observe(before,QTable.WAIT,before,mask);
            m.observe(before,QTable.LEFT,changed,mask);m.observe(before,QTable.RIGHT,changed,mask);
        }
        assertEquals(-1,m.infer(before,changed,mask));
    }
    @Test public void semanticRolesAreOptionalPolicyInputs(){
        var p=new RegionTracker.Region(1,.2f,.3f,.02f,.2f,.1f,0);
        var h=new RegionTracker.Region(2,.7f,.3f,.02f,.3f,-.1f,0);
        var frame=VisualEncoder.frame(new int[VisualEncoder.PIXELS]);
        var hint=new SceneHints.Hint(SceneHints.Genre.UNKNOWN,0);
        float[] f=VisualEncoder.encode(frame,null,hint,java.util.List.of(p,h),new SemanticTracks.View(p,h)).extras();
        int i=VisualEncoder.ROLE_OFFSET;
        assertEquals(1,f[i],0);assertEquals(.2f,f[i+1],0);assertEquals(1,f[i+5],0);
        assertTrue(f[i+10]>0);assertTrue(f[i+11]<0);
        assertEquals(1,f[FineEncoder.EXTRAS],0);                       // first region track present
        float[] absent=VisualEncoder.encode(frame,null,hint,java.util.List.of(),new SemanticTracks.View(null,null)).extras();
        assertEquals(0,absent[i],0);assertEquals(0,absent[i+5],0);
    }
    @Test public void transferRequiresOtherGamesAndMatchingContext(){
        var m=new StrategyMemory();String key="SURVIVAL:kills:7";
        for(int i=0;i<3;i++){m.add(key+":0:game.a",2);m.add(key+":0:game.b",4);}
        assertEquals(3,m.transferred(key,"game.c",0),0);
        assertTrue(Double.isNaN(m.transferred(key,"game.a",0)));
        assertTrue(Double.isNaN(m.transferred("IDLE:kills:7","game.c",0)));
        assertEquals(3,StrategyMemory.decode(m.encode()).transferred(key,"game.c",0),0);
    }
    @Test public void hierarchicalOptionsAccumulateOnlyObservedReward(){
        var local=new StrategyMemory();var common=new StrategyMemory();
        var controller=new StrategyController(new Random(1));
        int legal=1|(1<<QTable.LEFT)|(1<<NeuralPolicy.ATTACK);
        String key=StrategyController.context(SceneHints.Genre.SURVIVAL,"kills",legal);
        int subset=controller.select(key,"game",legal,local,common,false);
        assertNotEquals(0,subset);assertEquals(subset,subset&legal);
        int action=Integer.numberOfTrailingZeros(subset);
        assertNull(controller.observe(action,1.0,false));
        assertNull(controller.observe(action,1.0,false));
        var result=controller.observe(action,1.0,false);
        assertNotNull(result);assertEquals(1+.95+.95*.95,result.reward(),.00001);
        controller.select(key,"game",legal,local,common,false);
        assertNull(controller.observe(action,null,false));
        assertEquals("기본",controller.label());
    }
    @Test public void gestureTimingUsesLearnedReturnAndBoundedParameters(){
        var m=new StrategyMemory();
        for(int i=0;i<3;i++)m.add(GestureTiming.key(QTable.RIGHT,4),3);
        assertEquals(4,GestureTiming.choose(QTable.RIGHT,m,new Random(1)));
        for(int i=0;i<GestureTiming.LENGTHS.length;i++){
            assertTrue(GestureTiming.LENGTHS[i]>=160&&GestureTiming.LENGTHS[i]<=400);
            assertTrue(GestureTiming.RADII[i]>0f&&GestureTiming.RADII[i]<=.40f);
        }
    }
    @Test public void pixelTemplateRequiresUserApprovalAndThreeMatchingFrames(){
        int[] p=new int[64*64];java.util.Arrays.fill(p,0xff202020);
        for(int y=38;y<=42;y++)for(int x=18;x<=22;x++)p[y*64+x]=0xffeeeeee;
        var f=new PixelTemplateControls.Frame(p,64,64);var map=new PixelTemplateControls();
        assertFalse(map.approve(QTable.LEFT,f,.8f,.8f)); // blank
        assertTrue(map.approve(QTable.LEFT,f,20f/63,40f/63));
        assertNull(map.point(QTable.LEFT));map.observe(f);map.observe(f);assertNull(map.point(QTable.LEFT));
        map.observe(f);assertNotNull(map.point(QTable.LEFT));
        var blank=new PixelTemplateControls.Frame(new int[64*64],64,64);
        map.observe(blank);assertNull(map.point(QTable.LEFT));assertEquals(0,map.count());
    }
    @Test public void hugeOcrJumpNeedsConfirmationWithoutInventingReward(){
        var p=new RewardModel.ProgressTracker();var low=RewardModel.read("Score: 10");
        p.observe(null,low);
        var spike=RewardModel.read("Score: 9000");
        assertNull(p.observe(low,spike));
        assertNull(p.observe(spike,low));
        assertEquals(1,p.observe(low,RewardModel.read("Score: 11")),0);
        assertNull(p.observe(low,spike));
        assertNull(p.observe(spike,spike));
        assertEquals(1,p.observe(spike,RewardModel.read("Score: 9001")),0);
    }
    @Test public void projectionFrameFreshnessAndScope(){
        var scope=new ProjectionFeed.Scope("game",3,1,0,0,100,200,100,200);
        var other=new ProjectionFeed.Scope("game",3,2,0,0,100,200,100,200);
        ProjectionFeed.running=true;ProjectionFeed.epoch=3;
        try{
            ProjectionFeed.request(scope);
            var frame=new ProjectionFeed.Frame(scope,100,VisualEncoder.frame(new int[VisualEncoder.PIXELS]));
            ProjectionFeed.publish(scope,frame);
            assertEquals(frame,ProjectionFeed.fresh(scope,200));assertNull(ProjectionFeed.fresh(scope,321));
            assertNull(ProjectionFeed.fresh(other,200));
            ProjectionFeed.request(other);assertNull(ProjectionFeed.fresh(scope,200));
            ProjectionFeed.publish(scope,frame);assertNull(ProjectionFeed.fresh(other,200));
        }finally{ProjectionFeed.running=false;ProjectionFeed.epoch=-1;ProjectionFeed.clear();}
    }
    @Test public void delayedFastCreditNeverCreditsFutureActions(){
        var c=new FastCredit();var a=Inputs.blank();var b=Inputs.blank();
        c.add(new FastCredit.Step(a,1,3,b,3,100));
        c.add(new FastCredit.Step(a,1,3,b,3,200));
        c.add(new FastCredit.Step(a,1,3,b,3,400));
        assertTrue(c.settle(250,4.0,true,false).isEmpty());          // 1.0.14: settled samples wait in the hold
        assertEquals(3,c.size());assertTrue(c.release(250).isEmpty());
        var got=c.release(200+FastCredit.HOLD);
        assertEquals(2,got.size());assertEquals(4,got.stream().mapToDouble(FastCredit.Sample::reward).sum(),.00001);
        assertEquals(1,c.size());
        var end=c.settle(500,-2.0,true,true);assertEquals(1,end.size());assertTrue(end.get(0).terminal());assertEquals(-2,end.get(0).reward(),0);
        assertEquals(0,c.size());
        c.add(new FastCredit.Step(a,1,3,b,3,600));
        assertTrue(c.settle(700,null,true,false).isEmpty());
    }
    @Test public void fastCreditNoInventedSuccessFromUnknownMetric(){
        var c=new FastCredit();var a=Inputs.blank();var b=Inputs.block(0,0,16,4,.5f);
        c.add(new FastCredit.Step(a,1,3,b,3,100));
        assertTrue(c.settle(150,null,false,false).isEmpty());
        var result=c.drain();
        assertEquals(1,result.size());assertTrue(result.get(0).reward()<=.12);assertFalse(result.get(0).terminal());
        c.add(new FastCredit.Step(a,1,3,b,3,200));
        assertTrue(c.settle(250,null,true,false).isEmpty());
    }
    @Test public void visualGateRejectsBlankAndChangedScenes(){
        int[] a=new int[VisualEncoder.PIXELS],b=new int[VisualEncoder.PIXELS];
        for(int i=0;i<a.length;i++){a[i]=i%2==0?0xffffffff:0xff000000;b[i]=a[i]^0x00ffffff;}
        var original=VisualEncoder.frame(a);
        assertTrue(FastVision.comparable(original,original));
        assertFalse(FastVision.comparable(original,VisualEncoder.frame(b)));
        assertFalse(FastVision.comparable(original,VisualEncoder.frame(new int[VisualEncoder.PIXELS])));
    }
    @Test public void iconCandidatesRequireThreeStableFrames(){
        int w=120,h=120;int[] pixels=new int[w*h];java.util.Arrays.fill(pixels,0xff202020);
        for(int y=0;y<h;y++)for(int x=0;x<w;x++)if(Math.abs(Math.hypot(x-92,y-82)-6)<1.5)pixels[y*w+x]=0xffffffff;
        var frame=new PixelTemplateControls.Frame(pixels,w,h);var vision=new FastVision();
        assertNotNull(FastVision.find(frame)[2]);assertNull(vision.observe(frame)[2]);assertNull(vision.observe(frame)[2]);
        assertNotNull(vision.observe(frame)[2]);vision.clear();assertNull(vision.observe(frame)[2]);
    }
    @Test public void fastInverseDynamicsAbstainsOnAmbiguousExamples(){
        var model=new FastImitation();int mask=7;var a=Inputs.blank();var l=Inputs.block(0,0,4,16,.5f);var r=Inputs.block(12,0,16,16,.5f);
        for(int i=0;i<3;i++){
            model.observe(new FastCredit.Step(a,0,mask,a,mask,i));model.observe(new FastCredit.Step(a,1,mask,l,mask,i));
        }
        assertEquals(-1,model.infer(a,l,mask));
        for(int i=0;i<3;i++)model.observe(new FastCredit.Step(a,2,mask,r,mask,i));
        assertEquals(1,model.infer(a,l,mask));assertEquals(2,model.infer(a,r,mask));assertEquals(-1,model.infer(a,a,mask));
    }
    @Test public void markerLayoutSupportsMultipleGesturesAndStableIndices(){
        int[] p=new int[120*120];java.util.Arrays.fill(p,0xff234567);
        var f=new PixelTemplateControls.Frame(p,120,120);var l=new MarkerLayout();
        assertTrue(l.add(new MarkerLayout.Marker(MarkerLayout.Kind.FOUR,.4f,.6f,.10f,MarkerLayout.patch(f,.4f,.6f))));
        assertTrue(l.add(new MarkerLayout.Marker(MarkerLayout.Kind.DOUBLE,.7f,.7f,.10f,MarkerLayout.patch(f,.7f,.7f))));
        assertEquals(5,l.slots());assertEquals(2,l.count());
        var copy=MarkerLayout.decode(l.encode());assertEquals(l.identity(),copy.identity());
        assertEquals(5,copy.actions(f,120,120).size());assertTrue(copy.actions(f,120,120).get(4).move().twice());
        assertTrue(copy.add(new MarkerLayout.Marker(MarkerLayout.Kind.EIGHT,.4f,.6f,.10f,MarkerLayout.patch(f,.4f,.6f))));
        assertTrue(copy.add(new MarkerLayout.Marker(MarkerLayout.Kind.EIGHT,.4f,.6f,.10f,MarkerLayout.patch(f,.4f,.6f))));
        assertTrue(copy.add(new MarkerLayout.Marker(MarkerLayout.Kind.EIGHT,.4f,.6f,.10f,MarkerLayout.patch(f,.4f,.6f))));
        assertEquals(29,copy.slots());
        assertFalse(copy.add(new MarkerLayout.Marker(MarkerLayout.Kind.TAP,.4f,.6f,.10f,MarkerLayout.patch(f,.4f,.6f))));
        assertEquals(29,MarkerLayout.decode(copy.encode()).actions(f,120,120).get(28).index());
        assertTrue(copy.actions(new PixelTemplateControls.Frame(new int[120*120],120,120),120,120).isEmpty());
    }
    @Test public void customMarkerSettingsPersistAndVisualSizeDoesNotResetPolicy(){
        int[] pixels=new int[120*120];java.util.Arrays.fill(pixels,0xff345678);
        var f=new PixelTemplateControls.Frame(pixels,120,120);var p=MarkerLayout.patch(f,.5f,.5f);
        var a=new MarkerLayout();var b=new MarkerLayout();
        assertTrue(a.add(new MarkerLayout.Marker(MarkerLayout.Kind.HOLD,.5f,.5f,.12f,p,65,1200,50)));
        assertTrue(b.add(new MarkerLayout.Marker(MarkerLayout.Kind.HOLD,.5f,.5f,.12f,p,30,1200,50)));
        assertEquals(a.identity(),b.identity());
        assertTrue(a.add(new MarkerLayout.Marker(MarkerLayout.Kind.DOUBLE,.7f,.7f,.12f,p,40,350,250)));
        var restored=MarkerLayout.decode(a.encode());
        assertEquals(65,restored.markers().get(0).size());
        assertEquals(1200,restored.actions(f,120,120).get(0).move().duration());
        assertEquals(250,restored.actions(f,120,120).get(1).move().gap());
        assertFalse(restored.add(new MarkerLayout.Marker(MarkerLayout.Kind.HOLD,.5f,.5f,.12f,p,44,1501,50)));
    }
    @Test public void expandedPolicyLearnsHighActionIndex(){
        var p=Inputs.policy(4);var state=Inputs.blank();
        int high=1<<29;
        assertEquals(29,p.choose(state,high,true));
        p.learnDiscounted(state,29,1,state,false,high,.95f);assertEquals(1,p.updates());assertEquals(1,p.replayCount());
        assertEquals(1,Inputs.reload(p).updates());
    }
    @Test public void equipmentComparisonRequiresMatchingSlotAndProtectsIrreversibleSales(){
        String current="Equipped item\nSlot: weapon\nItem: Old\nAttack: 10\nDefense: 5\nSelected item\nSlot: weapon\nItem: New\n";
        var better=ItemAssessment.inspect(current+"Attack: 12\nDefense: 5");
        assertEquals(ItemAssessment.Verdict.BETTER,better.verdict());assertTrue(ItemAssessment.equip("Equip",better));
        var trade=ItemAssessment.inspect(current+"Attack: 12\nDefense: 4");assertEquals(ItemAssessment.Verdict.TRADEOFF,trade.verdict());assertFalse(ItemAssessment.equip("Equip",trade));
        var worse=ItemAssessment.inspect(current+"Attack: 8\nDefense: 4\nDuplicate item");
        assertTrue(ItemAssessment.sell("Sell selected item",worse));
        assertFalse(ItemAssessment.sell("Sell selected item",ItemAssessment.inspect(current+"Attack: 8\nDefense: 4\nDuplicate item\nLocked")));
        assertFalse(ItemAssessment.sell("Sell selected item",ItemAssessment.inspect(current+"Attack: 8\nDefense: 4")));
        assertEquals(ItemAssessment.Verdict.EQUIPPED,ItemAssessment.inspect(current+"Equipped").verdict());
    }
    @Test public void gameplayHudWordsDoNotBecomeModalScreens(){
        String hud="Score: 12\n상점\n장비\n강화\nShop\nEquipment\nInventory\nShop\n장비를 장착하면 공격력이 증가합니다";
        assertEquals(ScreenContext.Kind.PLAY,ScreenContext.classify(hud));
        assertFalse(RewardModel.read(hud).blocked());assertTrue(EconomyGuard.rawAllowed(hud));
        assertFalse(ItemAssessment.inventory(hud));assertFalse(EconomyGuard.commerce(hud));
        assertTrue(EconomyGuard.restrictedTarget("Shop"));assertTrue(EconomyGuard.restrictedTarget("장비"));
        assertFalse(EconomyGuard.restrictedTarget("Attack"));
        assertEquals(ScreenContext.Kind.PLAY,ScreenContext.classify("Upgrade available\nBuy skill\nAttack: 12"));
        assertTrue(RewardModel.read(hud+"\nGoogle Play billing").blocked());
    }
    @Test public void modalScreenNeedsIndependentEvidence(){
        assertEquals(ScreenContext.Kind.SHOP,ScreenContext.classify("Shop\nPrice: 100 coins\nBuy\nClose"));
        assertEquals(ScreenContext.Kind.INVENTORY,ScreenContext.classify("장비 비교\n부위: 무기\n공격력: 12\n장착"));
        assertEquals(ScreenContext.Kind.INVENTORY,ScreenContext.classify("Equipped item\nSelected item\nAttack: 5"));
        assertEquals(ScreenContext.Kind.MENU,ScreenContext.classify("Paused\nResume game"));
        assertEquals(ScreenContext.Kind.PLAY,ScreenContext.classify("Shop\nShop\nShop\nEquipment\nEquipment"));
        assertTrue(ScreenContext.exitLabel("닫기",ScreenContext.Kind.SHOP));
        assertFalse(ScreenContext.exitLabel("Exit game",ScreenContext.Kind.SHOP));
        assertFalse(ScreenContext.exitLabel("Back",ScreenContext.Kind.SHOP));
        assertFalse(ScreenContext.exitLabel("Close",ScreenContext.Kind.PLAY));
    }
    @Test public void modalRecoveryIsBoundedAndResetsOnGameplay(){
        var r=new ModalRecovery();
        assertFalse(r.observe("shop",0));assertFalse(r.observe("shop",1500));assertTrue(r.observe("shop",3000));
        assertFalse(r.confirmTarget("close@1"));assertTrue(r.confirmTarget("close@1"));r.attempted(3000);
        assertFalse(r.observe("shop",6999));assertTrue(r.observe("shop",7000));
        assertFalse(r.confirmTarget("close@2"));assertTrue(r.confirmTarget("close@2"));r.attempted(7000);
        assertFalse(r.observe("shop",20000));assertEquals(2,r.attempts());
        assertFalse(r.observe("",20001));assertEquals(0,r.attempts());
        assertFalse(r.observe("inventory",20002));
    }
    @Test public void virtualPurchaseWordsAreNotRealBilling(){
        assertFalse(EconomyGuard.forbidden("Purchase\nUpgrade\n보석 구매"));
        assertTrue(EconomyGuard.billingPackage("com.android.vending"));assertFalse(EconomyGuard.billingPackage("game.test"));
        assertTrue(EconomyGuard.candidate("Buy skill 50 tokens","Tokens: 100\nBuy skill 50 tokens"));
        assertTrue(EconomyGuard.candidate("Purchase","Purchase\nPrice: 1,000 gems\nGems: 2,000"));
        assertTrue(EconomyGuard.candidate("스킬 습득","가격: 100 금화\n보유 금화: 200"));
        assertTrue(EconomyGuard.candidate("Claim reward","Shop\nClaim reward"));
        assertFalse(EconomyGuard.candidate("Purchase","Price: 10 gems\nGems: 30\nGoogle Play"));
        assertFalse(EconomyGuard.candidate("Purchase","Price: 10 gems\nGems: 30\n₩1000"));
        assertFalse(EconomyGuard.candidate("Buy","Price: 10 gems\nGems: 5"));
        assertFalse(EconomyGuard.candidate("Buy","Price: 10 gems\nGems: 30\n$2"));
        assertTrue(EconomyGuard.candidate("Buy skill 50 tokens","Tokens 100\nBuy skill 50 tokens\nWatch ad"));
        assertFalse(EconomyGuard.candidate("Buy","Price: 10 gems\nPrice: 20 gold\nGems: 30"));
    }
    @Test public void canvasGesturesAndCuriosityAreBounded(){
        var c=new CanvasPolicy();var a=Inputs.blank();var b=Inputs.block(0,0,16,4,.4f);
        assertTrue(c.curiosity(a,b,CanvasPolicy.TAP)>0);
        assertTrue(c.curiosity(a,b,CanvasPolicy.TAP)<=0);
        assertEquals(0,c.curiosity(a,b,CanvasPolicy.WAIT),0);
        assertTrue(CanvasPolicy.move(CanvasPolicy.DOUBLE).twice());
        assertNotEquals(CanvasPolicy.move(CanvasPolicy.LEFT).x(),CanvasPolicy.move(CanvasPolicy.LEFT).endX(),0);
        for(int i=1;i<CanvasPolicy.COUNT;i++){var move=CanvasPolicy.move(i);assertTrue(move.duration()<=350);assertTrue(move.x()>=.25&&move.x()<=.75);}
        for(int i=0;i<12;i++)c.result(0,100);assertFalse(c.ready(101));assertTrue(c.ready(15101));
    }
    @Test public void virtualEconomyDoesNotAuthorizeAdsOrCash(){
        assertTrue(EconomyGuard.candidate("Claim free reward","Claim free reward"));
        assertFalse(EconomyGuard.candidate("Claim free reward","Claim free reward\nWatch ad"));
        assertTrue(EconomyGuard.candidate("Upgrade 100 coins","Coins: 150\nUpgrade 100 coins"));
        assertTrue(EconomyGuard.candidate("Upgrade 100 coins","Coins: 150\nCoins: 150\nUpgrade 100 coins"));
        assertFalse(EconomyGuard.candidate("Upgrade 100 coins","Coins: 150\nCoins: 200\nUpgrade 100 coins"));
        assertTrue(EconomyGuard.navigation("다시 시작",true));assertFalse(EconomyGuard.navigation("Watch ad to retry",true));
        assertFalse(EconomyGuard.candidate("Upgrade 100 coins","Coins: 50\nUpgrade 100 coins"));
        // Distinct explicitly priced virtual actions are allowed in mixed shops; actual hit is separately checked.
        assertTrue(EconomyGuard.candidate("Upgrade 100 coins","Coins: 150\nUpgrade 100 coins\n$2"));
        assertFalse(EconomyGuard.candidate("Upgrade 100 coins $2","Coins: 150\nUpgrade 100 coins $2"));
        assertTrue(EconomyGuard.candidate("Upgrade 100 coins","Coins: 150\nUpgrade 100 coins\nWatch ad"));
        assertFalse(EconomyGuard.candidate("Upgrade 100 coins","Coins: 150\nGoogle Play billing\nUpgrade 100 coins"));
        assertFalse(EconomyGuard.candidate("Buy","Gold: 999\nBuy"));
        assertTrue(EconomyGuard.candidate("보상 받기","보상 받기"));
        assertTrue(EconomyGuard.rawAllowed("Shop"));assertFalse(EconomyGuard.rawAllowed("광고"));
        assertTrue(EconomyGuard.rawAllowed("Claim reward"));
        assertTrue(EconomyGuard.rawAllowed(""));
    }
    @Test public void sessionPauseRetainsTargetAndEpoch(){
        Session.start("game.test",true);long epoch=Session.epoch;
        Session.togglePause();assertTrue(Session.paused);assertTrue(Session.pilot);
        assertEquals("game.test",Session.target);assertEquals(epoch,Session.epoch);
        Session.togglePause();assertFalse(Session.paused);assertEquals(epoch,Session.epoch);
        Session.stop();assertFalse(Session.paused);assertEquals("",Session.target);
    }
    @Test public void buttonlessTapModeRequiresScopedApprovalAndFeedback(){
        var mode=new TapLearning();var scope=new TapLearning.Scope("game.test",1,0,0,100,200);
        assertFalse(mode.mayExplore());assertFalse(mode.approve(scope,.5f,.05f));
        assertTrue(mode.approve(scope,.5f,.6f));assertTrue(mode.matches(scope));
        assertTrue(mode.firstProbe());mode.started();assertFalse(mode.firstProbe());
        assertFalse(mode.matches(new TapLearning.Scope("game.test",2,0,0,100,200)));
        var state=Inputs.blank();
        for(int i=0;i<TapLearning.MAX_UNSCORED;i++)mode.record(state,QTable.FORWARD,state,100+i,null);
        assertFalse(mode.mayExplore());assertNotNull(mode.feedback(200));assertTrue(mode.mayExplore());
        assertNull(mode.feedback(201));mode.record(state,QTable.WAIT,state,300,null);mode.interrupt();assertNull(mode.feedback(301));
        mode.clear();assertFalse(mode.enabled());
    }
    @Test public void buttonlessTapDoesNotInventReward(){
        assertNull(TapLearning.terminalReward(RewardModel.read("")));
        assertNull(TapLearning.terminalReward(RewardModel.read("Coins: 1000")));
        assertEquals(-2,TapLearning.terminalReward(RewardModel.read("Game Over")),0);
        assertEquals(5,TapLearning.terminalReward(RewardModel.read("Victory")),0);
        assertNull(TapLearning.terminalReward(RewardModel.read("Victory\nShop\nPrice: 10 coins")));
    }
    @Test public void terminalEvidenceRequiresConsecutiveMatchingFrames(){
        var guard=new TerminalConfirmation();
        var loss=RewardModel.read("Game Over");var win=RewardModel.read("Victory");var play=RewardModel.read("Score: 1");
        assertEquals(TerminalConfirmation.Status.PENDING,guard.observe(loss,100));
        assertEquals(TerminalConfirmation.Status.REJECTED,guard.observe(play,200));
        assertEquals(TerminalConfirmation.Status.PENDING,guard.observe(loss,300));
        assertEquals(TerminalConfirmation.Status.PENDING,guard.observe(win,400));
        assertEquals(TerminalConfirmation.Status.CONFIRMED,guard.observe(win,500));
        assertEquals(TerminalConfirmation.Status.PENDING,guard.observe(win,8000));
        guard.clear();assertEquals(TerminalConfirmation.Status.PENDING,guard.observe(win,8100));
        var conflict=RewardModel.read("Victory\nGame Over");assertTrue(conflict.blocked());assertFalse(conflict.terminal());
        assertEquals(TerminalConfirmation.Status.NORMAL,guard.observe(conflict,8200));
        assertEquals(TerminalConfirmation.Status.PENDING,guard.observe(win,8300));
    }
    @Test public void suspiciousMetricIsNotTrustedForEvaluationOrBest(){
        var p=new RewardModel.ProgressTracker();var start=RewardModel.read("Score: 10");
        p.observe(null,start);assertTrue(p.metricTrusted());
        p.observe(start,RewardModel.read("Score: 9000"));assertFalse(p.metricTrusted());
        p.observe(start,RewardModel.read("Score: 11"));assertTrue(p.metricTrusted());
        p.observe(start,RewardModel.read("Score: 9000\nGame Over"));assertFalse(p.metricTrusted());
    }
    @Test public void policyRejectsNonfiniteStateAndInvalidMasks(){
        var p=Inputs.policy(1);var good=Inputs.blank();var bad=Inputs.withExtras(good,Float.NaN);
        float[] before=p.values(good);
        p.learnDiscounted(bad,QTable.LEFT,2,good,false,7,.95f);
        p.learnDiscounted(good,QTable.LEFT,2,good,false,-1,.95f);
        assertFalse(p.learnDemonstration(bad,QTable.LEFT,7));
        // Wrong number of extras (a screen-share input) is not a screenshot-lane state.
        var fast=FineEncoder.input(good.current(),null,null);
        p.learnDiscounted(fast,QTable.LEFT,2,fast,false,7,.95f);
        assertArrayEquals(before,p.values(good),0f);assertEquals(0,p.replayCount());assertEquals(0,p.updates());
    }
    @Test public void evaluationDiscardsUnmatchedArmOnMissingMetric(){
        var e=new GameEvaluation(new Random(7));
        e.terminal(RewardModel.read("Game Over"),true);
        evaluationRound(e,0,5,false);
        e.frame(RewardModel.read("Coins: 99"),true,EVAL_STATE,EVAL_MASK);
        assertEquals(1,e.discarded());
        evaluationRound(e,0,8,false);assertEquals(0,e.pairs());
    }
    @Test public void commonHudNumericFormatsAndConflicts(){
        assertEquals(1234567,RewardModel.read("Score: 1,234,567").metric().value());
        assertEquals("survival",RewardModel.read("생존 시간: 15").metric().name());
        assertEquals("kills",RewardModel.read("처치 수: 12").metric().name());
        assertEquals("survival",RewardModel.read("Survival time: 15").metric().name());
        assertNull(RewardModel.read("Score: 1,23").metric());
        assertNull(RewardModel.read("Coins: 1,000").metric());
        var tokens=java.util.List.of(new HudMetrics.Token("Score",0,10,30,20),new HudMetrics.Token("10",35,10,45,20));
        assertNull(RewardModel.read(HudMetrics.enrich("Score: 10\nScore: 20",tokens)).metric());
        var grouped=java.util.List.of(new HudMetrics.Token("Score",0,10,30,20),new HudMetrics.Token("1,234",35,10,70,20));
        assertEquals(1234,RewardModel.read(HudMetrics.enrich("Score\n1,234",grouped)).metric().value());
    }
    @Test public void rollbackDoesNotCompareDifferentStartingScenes(){
        var r=new EpisodeReview();var weights=Inputs.policy(2);
        r.terminal(RewardModel.read("Game Over"),true,weights);
        for(int i=0;i<3;i++)round(r,30,weights);
        assertSame(weights,r.checkpoint());
        r=EpisodeReview.decode(r.encode());
        assertNull(r.checkpoint());                       // weights live in checkpoint.bin, not in the text
        r.restoreCheckpoint(weights);assertSame(weights,r.checkpoint());
        r.terminal(RewardModel.read("Game Over"),true,weights);
        for(int i=0;i<6;i++){
            r.observe(RewardModel.read("Score: 0"),true,55);
            for(int j=0;j<3;j++)r.action();
            r.observe(RewardModel.read("Score: 2"),true,55);
            assertFalse(r.terminal(RewardModel.read("Game Over"),true,weights).restore());
        }
        assertEquals(0,r.restores());
    }
    @Test public void semanticOutputCannotInventARewardOrAction(){
        var h=SemanticHint.parse("genre=survival;goal=survival;player=character;hazard=enemy");
        assertNotNull(h);
        assertEquals("survival",SemanticHint.corroboratedGoal(h,"Survival time: 02:10"));
        assertEquals("",SemanticHint.corroboratedGoal(h,"Coins: 500"));
        assertEquals("",SemanticHint.corroboratedGoal(h,"Survival: 12\nShop\nPrice: 10 coins"));
        assertNull(SemanticHint.parse("genre=idle;goal=coins;player=character;hazard=none"));
        assertNull(SemanticHint.parse("genre=idle;goal=score;player=character;hazard=none;tap=40,50"));
        var goals=new GoalSelector();
        for(int i=0;i<3;i++)goals.observe("Score: "+i+"\nSurvival: "+i,"survival");
        assertEquals("survival",goals.selected());
    }
    @Test public void spatialHudRequiresAnUnambiguousNonCurrencyLabel(){
        var label=new HudMetrics.Token("Score",10,10,50,30);
        var number=new HudMetrics.Token("42",60,10,80,30);
        String text=HudMetrics.enrich("42\nScore",java.util.List.of(number,label));
        assertEquals(42,RewardModel.read(text).metric().value());
        var coin=new HudMetrics.Token("Coins",5,10,45,30);
        assertNull(RewardModel.read(HudMetrics.enrich("42\nScore\nCoins",java.util.List.of(label,number,coin))).metric());
        assertNull(RewardModel.read(HudMetrics.enrich("Score\n42\nCoins",java.util.List.of(label,number,coin))).metric());
        assertNull(RewardModel.read(HudMetrics.enrich("42",java.util.List.of(number))).metric());
        assertEquals(SceneHints.Genre.IDLE,SceneHints.infer("Stage: 1\nLevel: 2",java.util.Map.of()).genre());
    }
    private static final FineEncoder.Input EVAL_STATE=Inputs.blank();
    private static final int EVAL_MASK=1<<QTable.RIGHT;
    private static void evaluationRound(GameEvaluation e,int start,int end,boolean human){
        e.frame(RewardModel.read("Score: "+start),true,EVAL_STATE,EVAL_MASK);
        if(human)e.human();
        for(int i=0;i<3;i++)e.action();
        e.frame(RewardModel.read("Score: "+end),true,EVAL_STATE,EVAL_MASK);
        e.terminal(RewardModel.read("Game Over"),true);
    }
    @Test public void evaluatesOnlyComparableCompletePairs(){
        var e=new GameEvaluation(new Random(13));
        e.terminal(RewardModel.read("Game Over"),true);
        e.frame(RewardModel.read("Score: 0"),true,EVAL_STATE,EVAL_MASK);
        var first=e.arm();assertNotEquals(GameEvaluation.Arm.WARMUP,first);
        evaluationRound(e,0,first==GameEvaluation.Arm.RANDOM?4:12,false);
        assertEquals(0,e.pairs());
        evaluationRound(e,0,first==GameEvaluation.Arm.RANDOM?12:4,false);
        assertEquals(1,e.pairs());
        assertEquals(4,e.randomMean(),0);assertEquals(12,e.trainedMean(),0);
        assertEquals(8,e.meanDelta(),0);
        evaluationRound(e,1,20,false);
        assertEquals(1,e.pairs());assertEquals(1,e.initial());
        evaluationRound(e,1,25,false);
        assertEquals(2,e.pairs());assertTrue(e.summary().contains("표본 부족"));
        for(int i=0;i<18;i++){
            evaluationRound(e,1,21,false);
            evaluationRound(e,1,22,false);
        }
        assertEquals(20,e.pairs());assertTrue(e.summary().contains("95% CI"));
    }
    @Test public void evaluationRebasesWhenStartingSceneChanges(){
        var e=new GameEvaluation(new Random(17));
        e.terminal(RewardModel.read("Game Over"),true);
        e.frame(RewardModel.read("Score: 0"),true,EVAL_STATE,EVAL_MASK);
        evaluationRound(e,0,5,false);
        evaluationRound(e,1,7,false);
        assertEquals(0,e.pairs());assertEquals(1,e.initial());assertEquals(1,e.discarded());
        evaluationRound(e,1,15,false);
        assertEquals(1,e.pairs());
    }
    @Test public void evaluationDiscardsPairOnHumanIntervention(){
        var e=new GameEvaluation(new Random(23));
        e.terminal(RewardModel.read("Game Over"),true);
        e.frame(RewardModel.read("Score: 0"),true,EVAL_STATE,EVAL_MASK);
        evaluationRound(e,0,4,false);
        evaluationRound(e,0,8,true);
        assertEquals(0,e.pairs());assertEquals(2,e.discarded());
        evaluationRound(e,0,12,false);
        assertEquals(0,e.pairs());
        evaluationRound(e,0,15,false);
        assertEquals(1,e.pairs());
    }
    @Test public void evaluationNeverTrainsAndUsesLegalActions(){
        var e=new GameEvaluation(new Random(2));var p=Inputs.policy(9);
        var state=Inputs.blank();float[] before=p.values(state);
        e.terminal(RewardModel.read("Game Over"),true);
        e.frame(RewardModel.read("Score: 0"),true,state,1<<QTable.RIGHT);
        for(int i=0;i<100;i++)assertEquals(QTable.RIGHT,e.action(state,1<<QTable.RIGHT,p));
        e.interrupt();assertArrayEquals(before,p.values(state),0f);assertEquals(0,p.updates());assertEquals(GameEvaluation.Arm.WARMUP,e.arm());
    }
    @Test public void humanDemonstrationLearnsWithoutInventingReward(){
        var state=Inputs.blank();
        int mask=(1<<QTable.LEFT)|(1<<QTable.RIGHT);
        int preferred=Inputs.policy(12).choose(state,mask,false);
        int action=preferred==QTable.LEFT?QTable.RIGHT:QTable.LEFT;
        var p=Inputs.policy(12);float[] before=p.values(state);
        assertTrue(p.learnDemonstration(state,action,mask));
        assertEquals(1,p.updates());assertEquals(0,p.replayCount());assertFalse(java.util.Arrays.equals(before,p.values(state)));
        float[] learned=p.values(state);
        assertFalse(p.learnDemonstration(state,action,1<<action));
        assertArrayEquals(learned,p.values(state),0f);assertEquals(1,p.updates());
    }
    @Test public void zeroRewardHumanClickStillAddsDemonstrationPreference(){
        var state=Inputs.blank();
        int mask=(1<<QTable.LEFT)|(1<<QTable.RIGHT);
        var demonstrated=Inputs.policy(5);float[] before=demonstrated.values(state);
        assertTrue(demonstrated.learnHuman(state,QTable.LEFT,0,state,true,mask,mask));
        assertEquals(1,demonstrated.replayCount());assertEquals(1,demonstrated.updates());
        assertFalse(java.util.Arrays.equals(before,demonstrated.values(state)));
    }
    @Test public void evaluationRejectsDifferentVisualStartFingerprint(){
        var e=new GameEvaluation(new Random(18));
        e.terminal(RewardModel.read("Game Over"),true);
        var first=Inputs.blank();
        e.frame(RewardModel.read("Score: 0"),true,first,1<<QTable.RIGHT);
        evaluationRound(e,0,4,false);
        var changed=Inputs.block(0,0,4,4,1);
        e.frame(RewardModel.read("Score: 0"),true,changed,1<<QTable.RIGHT);
        assertEquals(0,e.pairs());assertEquals(1,e.discarded());
        assertEquals(0,e.initial());assertNotEquals(GameEvaluation.Arm.WARMUP,e.arm());
    }
    @Test public void capturePacingBacksOffAndRecovers(){
        var p=new CapturePace();
        p.sample(SceneHints.Genre.RACING,100,false,false);assertEquals(650,p.delay());
        p.sample(SceneHints.Genre.RACING,700,true,false);assertTrue(p.delay()>=2000);
        p.failure();assertEquals(4000,p.delay());p.reset();assertEquals(1200,p.delay());
        p.sample(SceneHints.Genre.IDLE,100,false,false);assertEquals(1800,p.delay());
    }
    @Test public void visualJoystickRequiresRingAndCore(){
        int w=192,h=192,cx=40,cy=134,r=16;
        int[] p=new int[w*h];java.util.Arrays.fill(p,0xff202020);
        for(int y=0;y<h;y++)for(int x=0;x<w;x++){
            double d=Math.hypot(x-cx,y-cy);
            if(Math.abs(d-r)<=2||d<=4)p[y*w+x]=0xffffffff;
        }
        var candidate=PixelJoystick.detect(p,w,h);
        assertNotNull(candidate);assertEquals(cx/(float)w,candidate.x(),.03);
        assertEquals(cy/(float)h,candidate.y(),.03);
        java.util.Arrays.fill(p,0xff202020);assertNull(PixelJoystick.detect(p,w,h));
    }
    @Test public void episodeEnvironmentsHaveRealSequentialTransitions(){
        var idle=new EpisodeBenchmark.Env(AgentBenchmark.Task.IDLE,11);
        assertEquals(0,idle.step(NeuralPolicy.SKILL),0);
        assertEquals(0,idle.progress);
        idle.step(QTable.WAIT);idle.step(QTable.WAIT);
        assertEquals(1,idle.step(NeuralPolicy.SKILL),0);
        assertEquals(1,idle.progress);
        for(int i=0;i<2;i++){idle.step(QTable.WAIT);idle.step(QTable.WAIT);idle.step(NeuralPolicy.SKILL);}
        assertTrue(idle.won);assertTrue(idle.terminal);
        var crossing=new EpisodeBenchmark.Env(AgentBenchmark.Task.CROSSING,1);
        while(!crossing.terminal)crossing.step(crossing.task.actions[crossing.cue]);
        assertTrue(crossing.won);assertEquals(6,crossing.progress);
        var survival=new EpisodeBenchmark.Env(AgentBenchmark.Task.SURVIVAL,1);
        while(!survival.terminal)survival.step(survival.task.actions[1-survival.cue]);
        assertFalse(survival.won);assertEquals(3,survival.steps);
        assertNull(EpisodeBenchmark.run(AgentBenchmark.Task.RACING,()->true));
    }
    @Test public void trainingCopyDoesNotMutateLivePolicy(){
        var p=Inputs.policy(3);var state=Inputs.blank();
        p.learnDiscounted(state,1,1,state,false,3,.95f);
        float[] original=p.values(state);
        var worker=p.copyForTraining(44);
        worker.learnDiscounted(state,1,3,state,false,3,.95f*.95f);
        assertArrayEquals(original,p.values(state),0f);assertEquals(1,p.updates());assertEquals(1,p.replayCount());
        assertEquals(2,worker.updates());assertEquals(2,worker.replayCount());
    }
    private static EpisodeReview.Decision round(EpisodeReview r,int gain,ConvPolicy weights){
        r.observe(RewardModel.read("Score: 0"),true);
        for(int i=0;i<3;i++)r.action();
        r.observe(RewardModel.read("Score: "+gain),true);
        return r.terminal(RewardModel.read("Game Over"),true,weights);
    }
    @Test public void detectsRepeatedComparableRegression(){
        var r=new EpisodeReview();
        var weights=Inputs.policy(4);
        r.terminal(RewardModel.read("Game Over"),true,weights);
        for(int i=0;i<2;i++)assertFalse(round(r,20,weights).checkpoint());
        assertTrue(round(r,20,weights).checkpoint());
        for(int i=0;i<5;i++)assertFalse(round(r,2,weights).restore());
        assertTrue(round(r,2,weights).restore());
        assertEquals(1,r.restores());
        assertSame(weights,r.checkpoint());
        assertEquals(1,EpisodeReview.decode(r.encode()).restores());
    }
    @Test public void excludesHumanRoundsFromReview(){
        var r=new EpisodeReview();
        r.terminal(RewardModel.read("Game Over"),true,null);
        for(int i=0;i<3;i++){
            r.observe(RewardModel.read("Score: 0"),true);r.human();
            for(int j=0;j<3;j++)r.action();
            r.observe(RewardModel.read("Score: 30"),true);
            assertFalse(r.terminal(RewardModel.read("Game Over"),true,null).checkpoint());
        }
    }
    @Test public void humanPriorityAndExplicitPause(){
        var owner=new Ownership(100);
        assertFalse(owner.ready(3599));
        assertTrue(owner.ready(3600));
        owner.human(4000);
        assertFalse(owner.ready(7499));
        owner.manual(true,8000);
        assertFalse(owner.ready(100000));
        owner.manual(false,100000);
        assertTrue(owner.ready(103500));
    }
    @Test public void demoCanLearnWithoutHuman(){
        var q=new QTable(new Random(4));
        var game=new DemoGame();
        for(int episode=0;episode<1000;episode++){
            game.reset();
            while(!game.lost&&!game.won){
                String state=game.state();
                var before=game.observation();
                int action=q.choose(state,game.allowed(),true);
                game.step(action);
                Double r=RewardModel.reward(before,game.observation());
                assertNotNull(r);
                q.learn(state,action,r,game.state(),game.lost||game.won,game.allowed());
            }
        }
        game.reset();
        while(!game.lost&&!game.won)game.step(q.choose(game.state(),game.allowed(),false));
        assertTrue("trained policy should reach the far bank in this fixed simulator",game.won);
    }

    @Test public void windowChoiceNeverPicksForeignOrBillingWindows(){
        int app=android.view.accessibility.AccessibilityWindowInfo.TYPE_APPLICATION;
        int overlay=android.view.accessibility.AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY;
        String game="com.example.game",self="com.sidnamo.aiagent";
        var gameActive=new WindowChoice.View(1,app,true,game);
        var gameIdle=new WindowChoice.View(1,app,false,game);
        var ownOverlay=new WindowChoice.View(2,overlay,true,self);
        // Normal: one active game window.
        assertEquals(1,WindowChoice.game(java.util.List.of(gameActive),game,self,false,-1,false));
        // Another app active, or two active app windows: none.
        assertEquals(WindowChoice.NONE,WindowChoice.game(java.util.List.of(new WindowChoice.View(3,app,true,"com.other")),game,self,false,-1,false));
        assertEquals(WindowChoice.NONE,WindowChoice.game(java.util.List.of(gameActive,new WindowChoice.View(3,app,true,game)),game,self,false,-1,false));
        // Game not active and editor closed: none.
        assertEquals(WindowChoice.NONE,WindowChoice.game(java.util.List.of(gameIdle,ownOverlay),game,self,false,1,false));
        // Editor open over our own overlay: keep the exact original game window only.
        assertEquals(1,WindowChoice.game(java.util.List.of(gameIdle,ownOverlay),game,self,true,1,false));
        assertEquals(WindowChoice.NONE,WindowChoice.game(java.util.List.of(gameIdle,ownOverlay),game,self,true,9,false));
        assertEquals(WindowChoice.NONE,WindowChoice.game(java.util.List.of(gameIdle),game,self,true,1,false));
        // Any billing window, or a foreign active window, ends it.
        assertEquals(WindowChoice.NONE,WindowChoice.game(java.util.List.of(gameIdle,ownOverlay,new WindowChoice.View(5,app,false,"com.android.vending")),game,self,true,1,false));
        assertEquals(WindowChoice.NONE,WindowChoice.game(java.util.List.of(gameIdle,ownOverlay,new WindowChoice.View(6,2,true,"com.android.systemui")),game,self,true,1,false));
    }
}
