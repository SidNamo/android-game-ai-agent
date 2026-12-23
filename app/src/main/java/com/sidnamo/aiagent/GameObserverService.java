package com.sidnamo.aiagent;

import android.accessibilityservice.AccessibilityService;
import android.graphics.Bitmap;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.Path;
import android.accessibilityservice.GestureDescription;
import android.os.PowerManager;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.widget.LinearLayout;
import com.google.mlkit.vision.text.Text;
import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.mlkit.vision.label.ImageLabel;
import com.google.mlkit.vision.label.ImageLabeler;
import com.google.mlkit.vision.label.ImageLabeling;
import com.google.mlkit.vision.label.defaults.ImageLabelerOptions;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import android.hardware.HardwareBuffer;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import android.view.Display;
import android.widget.Button;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.korean.KoreanTextRecognizerOptions;
import java.util.ArrayDeque;
import java.util.Locale;

public final class GameObserverService extends AccessibilityService {
    private final Handler handler=new Handler(Looper.getMainLooper());
    private final ExecutorService fastLearner=Executors.newSingleThreadExecutor();
    private final FastCredit fastCredit=new FastCredit();
    private final FastVision fastVision=new FastVision();
    private final FastImitation fastImitation=new FastImitation();
    private final ArrayDeque<FastTrain> fastQueue=new ArrayDeque<>();
    private final ExecutorService fastIo=Executors.newSingleThreadExecutor();
    private FastModelStore fastStore;
    private FineEncoder.Frame fastPreviousFine;
    private FineEncoder.Input fastInput,fastHumanBeforeInput;
    // Score sources and text-free loss detection (fast lane).
    private ScoreRegion.Rect scoreRegion;
    // 1.0.12 death region (files/death_region_v1); the old whole-screen death_v1 entries are ignored.
    private DeathRegion.Template deathRegion;
    private float deathDistance=Float.NaN;
    private int[] deathOpenGrid;
    private long deathOpenAt;
    private enum EditorPurpose { SCORE, DEATH, VIEW }
    /**
     * 1.0.15 (restored from 1.0.13): learning view for the current game/window size (learn_view_v1,
     * keyed like the score/death regions by package + window size); null = whole window.
     */
    private ScoreRegion.Rect learningView;
    private String tapBaseKey="";
    private EditorPurpose editorPurpose=EditorPurpose.SCORE;
    private String scoreProfileKey="",fastScoreLabel="",fastMode="";
    /** 1.0.21 per-game reward settings (score per point, death, wait), loaded with the score profile. */
    private RewardSettings rewardSettings=RewardSettings.DEFAULT;
    private static final String REWARD_PREFS="reward_settings_v1";
    private final ScoreAutoDetector scoreAuto=new ScoreAutoDetector();
    private final ScoreResetDeath scoreDeath=new ScoreResetDeath();
    private final DeathRegion.Watch deathWatch=new DeathRegion.Watch();
    /** Recent gameplay (not death) references: 64x64 stream grids and 256-px screenshot frames. */
    private record PlayGrid(long at,int[] grid){}
    private record PlayShot(long at,DeathRegion.Image image){}
    private final ArrayDeque<PlayGrid> playGrids=new ArrayDeque<>();
    private final ArrayDeque<PlayShot> playShots=new ArrayDeque<>();
    private long lastFastLossAt;
    /** 1.0.18: capture time of the last safety-checked gate (stop reason "마지막 확인 n초 전"); 0 = none yet. */
    private long lastGateAt;
    /** 1.0.18: until then, a missing game window is polled every WINDOW_RETRY ms (service (re)connect, new session). */
    private long quickRetryUntil;
    private boolean waitingWindow;
    private static final long WINDOW_RETRY=300, QUICK_RETRY_SPAN=5000;
    private int fastLosses;
    // 1.0.14 death-moment estimate (per package, death_timing_v1) and the 64x64 grid overlay.
    private DeathTiming deathTiming=new DeathTiming();
    private String deathTimingPkg="";
    private boolean shotLossCounted;
    private GridOverlay grid;
    private boolean gridWanted,fastInputDirty;
    private long gridHiddenAt=-1;
    private Rect lastGridBounds;
    private double[] lastGridArea;
    private Button gridButton,boardToggle;
    private android.widget.TextView boardText;
    private LinearLayout boardDelayRow;
    private boolean boardExpanded;
    private final Runnable boardLoop=new Runnable(){
        @Override public void run(){try{refreshHeat();ensureTouchWatch();refreshBoard();refreshFloat();keepOverlayOnScreen();if(overlay!=null&&launchButton==null)publishOwnRects();}catch(RuntimeException ignored){}finally{handler.postDelayed(this,500);}}
    };
    private Button scoreButton,deathButton,viewButton;
    private boolean scoreOpenRequested;
    private ScoreEditor scoreEditor;
    /** Region OCR of the frame being processed (set only while process() runs) and the last one shown. */
    private ScoreRegion.Result frameRegionResult,fastRegionResult;
    /** 1.0.16: how the region value was read (OCR candidates / pixel-font templates) and this game's templates. */
    private PixelDigits.Method frameRegionMethod,fastRegionMethod;
    private PixelDigits.Templates digitTemplates=new PixelDigits.Templates();
    /** Score-flow self labelling (v -> v+1) for unknown glyphs; provisional examples are memory only. */
    private final PixelDigits.Sequence digitSequence=new PixelDigits.Sequence();
    private ScoreRegion.Rect frameRegionRect;
    private long scoreCheckId;
    private boolean scoreCheckActive;
    private int scoreEditorWindow=-1;
    private long scoreRequestAt;
    private String fastKey="",fastGeometry="",fastCandidate="",fastGoal="";
    private int fastStable,fastActions,fastDemos;
    private VisualEncoder.Frame fastPrevVisual;
    private long fastRevision,fastLastFrame,fastLastAction,fastStatsAt,fastStatsActions;
    private boolean fastTraining;
    private FastGate fastGate;
    private FastPending fastPending;
    private FastGate fastHumanGate;
    private long fastHumanAt;
    private boolean fastHumanEnded;
    private GoalSelector fastGoals=new GoalSelector();
    private RewardModel.ProgressTracker fastTracker=new RewardModel.ProgressTracker();
    private RewardModel.Observation fastLastObservation;
    private double fastHz;
    private long gestureCompletedAt;
    private int fastProbes;
    private final ModalRecovery modalRecovery=new ModalRecovery();
    private Button markerButton;
    private boolean markerOpenRequested,markerCaptureActive,markerSaveRequested;
    private MarkerEditor markerEditor;
    private int markerEditorWindow=-1;
    private long markerRequestId,markerRequestAt,markerCaptureAt;
    private MarkerLayout markerLayout=new MarkerLayout();
    private String markerKey="";
    private final HashMap<Integer,Integer> markerStreak=new HashMap<>();
    private List<MarkerLayout.Action> markerActions=List.of();
    private record FastMove(float x,float y,float ex,float ey,Rect area,Rect second,int duration,boolean twice,boolean raw,int gap){
        FastMove(float x,float y,float ex,float ey,Rect area,Rect second,int duration,boolean twice,boolean raw){this(x,y,ex,ey,area,second,duration,twice,raw,Math.max(0,100-duration));}
        int totalDuration(){return twice?2*duration+gap:duration;}
    }
    private record FastGate(ProjectionFeed.Scope scope,Rect bounds,FastMove[] moves,int mask,long capturedAt,VisualEncoder.Frame reference,SceneHints.Hint hint,String key){}
    private record FastPending(FineEncoder.Input input,int action,int mask,long after,boolean dirty){}
    private record FastTrain(FineEncoder.Input state,int action,int mask,FineEncoder.Input next,int nextMask,Double reward,boolean terminal,float discount){
        boolean lesson(){return terminal||reward!=null&&reward<0;}
    }
    private final Runnable fastLoop=new Runnable(){
        @Override public void run(){try{fastTick();}catch(RuntimeException failure){
            android.util.Log.w("GameAIAgent","Fast control reset",failure);clearFast();
        }finally{handler.postDelayed(this,PauseRules.frameInterval(Session.paused));}}
    };
    private TextRecognizer ocr;
    private ImageLabeler labeler;
    private SemanticClient semanticClient;
    private SemanticHint.Result semanticHint;
    private SemanticTracks.Binding semanticBinding;
    private List<RegionTracker.Region> lastTracks=List.of();
    private final ControlTeaching teaching=new ControlTeaching();
    private final PixelTemplateControls templates=new PixelTemplateControls();
    private PixelTemplateControls.Frame lastPixelFrame;
    private long lastPixelAt;
    private Rect lastPixelBounds;
    private int lastPixelWindow=-1;
    private android.widget.FrameLayout pixelPicker;
    private Bitmap pickerBitmap;
    private final StrategyController strategy=new StrategyController(new java.util.Random());
    private StrategyMemory shared=new StrategyMemory();
    private boolean transferEnabled;
    private int pendingTiming=-1,executedTiming=-1;
    private long pendingTimingAt;
    private final VisualActionInference inverse=new VisualActionInference();
    private FineEncoder.Input touchState;
    private long touchAt;
    private int touchCount,touchMask,inferredDemonstrations;
    private boolean observedClick;
    private Button teachButton,pauseButton,tapButton,positiveButton,negativeButton,logButton;
    // 1.0.19 overlay: floating button (overlay), its menu and the log window, each its own small window.
    private android.widget.TextView floatButton;
    private android.graphics.drawable.GradientDrawable floatShape;
    private WindowManager.LayoutParams floatParams,menuParams,logParams;
    private LinearLayout menuPanel,logPanel;
    private boolean logVisible=true;
    private final OwnOverlays.MenuHold menuHold=new OwnOverlays.MenuHold();
    // 1.0.22 round history (per game profile) and its graph window; display only, never fed to learning.
    private EpisodeLog episodes;
    private String episodesKey="";
    private Integer episodeShown;
    private int graphVersion=-1,graphRange=500;
    private final ExecutorService episodeIo=Executors.newSingleThreadExecutor();
    private LinearLayout graphPanel;
    private WindowManager.LayoutParams graphParams;
    private EpisodeGraphView graphView;
    private Button graphButton,graphReset,graphRecent,graphAll,demoButton;
    private boolean graphVisible;
    private long graphResetArmed;
    /** 1.0.24: a learning reset of this game is running (control, learning and store reopening wait). */
    private boolean resetBusy;
    /** 1.0.25: the stream was stopped by the user's "AI 중지"; a resume restarts it. */
    private boolean streamStoppedByPause;
    /** 1.0.25: a screen-share restart waiting for the system consent answer. */
    private record ConsentWait(long epoch,long askedAt,boolean death){}
    private ConsentWait consentWait;
    /** Fixed reason while heat or a dark screen holds control and learning off; null otherwise. */
    private String holdText;
    /** 1.0.19 heat warning shown on the floating button and the 발열 row (heatKnown: a first reading exists). */
    private OwnOverlays.Heat heat=OwnOverlays.Heat.NONE;
    private boolean heatKnown;
    /** 1.0.23 last thermal status (refreshHeat, main thread) and the training batch last used (0: none yet). */
    private int thermalNow;
    private int fastBatchUsed;
    /** 1.0.23 human touch timing from a 1x1 outside-touch watcher window (see TouchWatch). */
    private final TouchWatch touchWatch=new TouchWatch();
    private android.view.View touchWatchView;
    private long humanTouches;
    private Rect lastScreen;
    private android.widget.TextView overlayStatus;
    private boolean appliedPause;
    private final TapLearning tapLearning=new TapLearning();
    private final CanvasPolicy canvas=new CanvasPolicy();
    private GameStore canvasStore;
    private Pending canvasPending;
    private long canvasAt,lastEconomyAt;
    private String canvasKey="",economySignature="",lastEconomySignature="",navigationSignature="";
    private long navigationAt;
    private GoalSelector canvasGoals=new GoalSelector();
    private RewardModel.ProgressTracker canvasTracker=new RewardModel.ProgressTracker();
    private String canvasGoal="";
    private GoalSelector tapGoals=new GoalSelector();
    private RewardModel.ProgressTracker tapTracker=new RewardModel.ProgressTracker();
    private String tapMetric="";
    private GameStore tapStore;
    private Pending tapPending;
    private long tapPendingAt;
    private long trainingRevision;
    private long semanticAt,lastSemanticRequest;
    private String semanticLayout="";
    private Map<String,Float> visualLabels=Map.of();
    private long visualLabelsAt;
    private int frameNumber;
    private long frameMs,gestureCount,gestureCancelled;
    private boolean busy,training,labelBusy,gestureActive;
    private long gestureSerial,gestureDeadline;
    private final TerminalConfirmation terminalConfirmation=new TerminalConfirmation();
    private final CapturePace pace=new CapturePace();
    private boolean evaluationMode;
    private GameEvaluation evaluation;
    private final ExecutorService learner=Executors.newSingleThreadExecutor();
    private final RegionTracker regions=new RegionTracker();
    private final TemporalCredit credit=new TemporalCredit();
    private final ArrayDeque<TrainingRequest> queuedHuman=new ArrayDeque<>();
    private final ArrayDeque<Pending> queuedHumanEvents=new ArrayDeque<>();
    private String previousNodeSignature="";
    private String previousPadSignature="";
    private int stablePadFrames;
    private Rect visualStick,approvedVisualStick;
    private int visualStickFrames;
    private long visualStickAt;
    private Button stickConfirm;
    private long planSelections;
    private final java.util.Random strategyRandom=new java.util.Random();
    private int trackedRegions;
    private long trainingMs;
    private android.view.ViewGroup overlay;
    private Button modeButton;
    private Button launchButton;
    private String launchPackage="", hiddenPackage="";
    private boolean launchArmed;
    private String previousJoystick="";
    private int lastAllowedMask;
    private Ownership ownership=new Ownership(0);
    private long ownClickUntil;
    private String previousMetric="";
    private int metricFrames;
    private VisualEncoder.Frame previousVisual;
    private int lastWindow=-1;
    private long captureStarted;
    private long lastRestart;
    private long generation;
    private String previousControlSignature="";
    private long activeEpoch=-1;
    private GameStore store;
    private String profile="";
    private String layoutProfile="";
    private GoalSelector goals=new GoalSelector();
    private Pending pending;
    private RewardModel.ProgressTracker tracker=new RewardModel.ProgressTracker();
    private FineEncoder.Input lastState;
    private RewardModel.Observation lastObservation;
    private long lastObservationAt;
    private record Pending(FineEncoder.Input state,RewardModel.Observation before,int action,boolean human,int mask) {}
    private record TrainingRequest(GameStore destination,Pending sample,Double reward,FineEncoder.Input state,boolean terminal,int mask,List<TemporalCredit.Return> returns,long epoch) {}
    private record PixelControls(PixelPad.Pad pad,PixelJoystick.Candidate stick,PixelTemplateControls.Frame frame) {}
    private final Runnable loop=new Runnable(){
        @Override public void run(){
            tick();refreshOverlay();
            long delay=waitingWindow&&SystemClock.elapsedRealtime()<quickRetryUntil?WINDOW_RETRY:pace.delay(fastEnabled());
            handler.postDelayed(this,delay);
        }
    };

    @Override protected void onServiceConnected(){
        super.onServiceConnected();
        Session.connected=true;
        // 1.0.18: right after (re)connecting the window list can arrive late; look for the game window often for a few seconds.
        quickRetryUntil=SystemClock.elapsedRealtime()+QUICK_RETRY_SPAN;
        ocr=TextRecognition.getClient(new KoreanTextRecognizerOptions.Builder().build());
        labeler=ImageLabeling.getClient(ImageLabelerOptions.DEFAULT_OPTIONS);
        semanticClient=new SemanticClient(this);
        shared=StrategyMemory.decode(getSharedPreferences("agent_common_v1",MODE_PRIVATE).getString("returns",null));
        handler.removeCallbacks(loop);handler.post(loop);handler.removeCallbacks(fastLoop);handler.post(fastLoop);
        handler.removeCallbacks(boardLoop);handler.post(boardLoop);
        // 1.0.21: disk experience capacity (shared by all games); rescans and shrinks in the background.
        ExperienceStore.configure(getFilesDir(),getSharedPreferences("agent_settings_v3",MODE_PRIVATE).getInt(ExperienceStore.PREF_GB,ExperienceRules.DEFAULT_GB));
    }

    private AccessibilityNodeInfo activeRoot(String pkg){
        if(pkg.isEmpty())return null;
        AccessibilityNodeInfo root=getRootInActiveWindow();
        if(root!=null&&root.getPackageName()!=null&&pkg.contentEquals(root.getPackageName()))return root;
        // Only fall back over our accessibility overlay, never another app.
        if(root!=null){
            var w=root.getWindow();
            if(root.getPackageName()==null||!getPackageName().contentEquals(root.getPackageName())||w==null||w.getType()!=AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY)return null;
        }
        // An interaction with our own editing overlay can temporarily make the
        // underlying game window neither active nor focused (see WindowChoice).
        boolean editing=markerOpenRequested&&markerEditor!=null||scoreOpenRequested&&scoreEditor!=null;
        int editorWindow=markerOpenRequested&&markerEditor!=null?markerEditorWindow:scoreEditorWindow;
        var views=new ArrayList<WindowChoice.View>();var roots=new HashMap<Integer,AccessibilityNodeInfo>();
        for(var w:getWindows()){
            if(w.getDisplayId()!=Display.DEFAULT_DISPLAY)continue;
            boolean active=w.isActive()||w.isFocused();
            String owner=null;
            // Read roots (a Binder call) only where the rule needs them.
            if(editing||active&&w.getType()==AccessibilityWindowInfo.TYPE_APPLICATION){
                var n=w.getRoot();
                owner=n==null||n.getPackageName()==null?"":n.getPackageName().toString();
                if(n!=null)roots.put(w.getId(),n);
            }
            views.add(new WindowChoice.View(w.getId(),w.getType(),active,owner));
        }
        int id=WindowChoice.game(views,pkg,getPackageName(),editing,editorWindow,root!=null);
        return id==WindowChoice.NONE?null:roots.get(id);
    }
    private boolean valid(String pkg,long epoch,int window){
        AccessibilityNodeInfo root=activeRoot(pkg);
        return Session.epoch==epoch&&Session.target.equals(pkg)&&root!=null&&root.getWindowId()==window;
    }

    private boolean canOperate(){
        PowerManager p=getSystemService(PowerManager.class);
        return p!=null&&p.isInteractive()&&p.getCurrentThermalStatus()<PowerManager.THERMAL_STATUS_SEVERE
            &&Session.pilot&&!Session.paused&&!editorOpen()&&!gestureActive&&pixelPicker==null&&teaching.selected()==0&&ownership.ready(SystemClock.elapsedRealtime());
    }
    private boolean editorOpen(){return markerOpenRequested||scoreOpenRequested;}
    private void clearTransition(){
        modalRecovery.clear();clearTapMode();clearCanvas();clearFast();markerStreak.clear();markerActions=List.of();
        if(store!=null)store.review.invalidate();
        cancelMarkerRequest();cancelScoreRequest();closePixelPicker();templates.clear();lastPixelFrame=null;lastPixelBounds=null;lastPixelWindow=-1;lastPixelAt=0;
        trainingRevision++;teaching.clear();refreshTeachButton();resetTouchObservation();strategy.clear();pendingTiming=-1;executedTiming=-1;
        semanticBinding=null;lastTracks=List.of();semanticHint=null;semanticLayout="";semanticAt=0;
        queuedHuman.clear();queuedHumanEvents.clear();
        if(stickConfirm!=null)stickConfirm.setVisibility(android.view.View.GONE);
        if(evaluation!=null)evaluation.interrupt();
        regions.reset();credit.clear();previousNodeSignature="";previousPadSignature="";stablePadFrames=0;visualStick=null;approvedVisualStick=null;visualStickFrames=0;visualStickAt=0;trackedRegions=0;
        terminalConfirmation.clear();tracker.interruptEvidence();
        generation++;pending=null;lastState=null;lastObservation=null;lastObservationAt=0;previousVisual=null;visualLabels=Map.of();visualLabelsAt=0;frameNumber=0;previousMetric="";metricFrames=0;previousControlSignature="";previousJoystick="";lastAllowedMask=0;lastWindow=-1;
    }
    private void flush(){
        if(semanticClient!=null)semanticClient.cancel();
        semanticHint=null;semanticLayout="";semanticAt=0;lastSemanticRequest=0;
        if(store!=null)store.save();
        inverse.clear();inferredDemonstrations=0;
        store=null;profile="";layoutProfile="";goals=new GoalSelector();tracker=new RewardModel.ProgressTracker();clearTransition();evaluation=null;pace.reset();
    }
    private void refreshOverlay(){
        // Inside the open menu the button changes the state restored when the menu closes.
        if(pauseButton!=null)pauseButton.setText((menuHold.open()?menuHold.wanted():Session.paused)?"AI 재개":"AI 중지");
        if(logButton!=null)logButton.setText(logVisible?"로그 끄기":"로그 켜기");
        if(graphButton!=null)graphButton.setText(graphVisible?"그래프 끄기":"그래프 켜기");
        refreshFloat();
        if(tapButton!=null){tapButton.setText(tapLearning.enabled()?"터치 해제":"터치 게임");tapButton.setEnabled(Session.pilot&&!evaluationMode&&!Session.paused);}
        if(teachButton!=null)teachButton.setEnabled(Session.pilot&&!evaluationMode&&!Session.paused&&!tapLearning.enabled());
        if(modeButton!=null)modeButton.setEnabled(Session.pilot&&!Session.paused);
        if(stickConfirm!=null)stickConfirm.setEnabled(!Session.paused&&!tapLearning.enabled());
        if(positiveButton!=null){positiveButton.setVisibility(tapLearning.enabled()?android.view.View.VISIBLE:android.view.View.GONE);positiveButton.setEnabled(!Session.paused&&!training);}
        if(negativeButton!=null){negativeButton.setVisibility(tapLearning.enabled()?android.view.View.VISIBLE:android.view.View.GONE);negativeButton.setEnabled(!Session.paused&&!training);}
        if(markerButton!=null){markerButton.setEnabled(Session.pilot&&!evaluationMode&&!scoreOpenRequested);markerButton.setText(markerOpenRequested?"지정 취소":"버튼 지정");}
        boolean scoreOpen=scoreOpenRequested&&editorPurpose==EditorPurpose.SCORE,deathOpen=scoreOpenRequested&&editorPurpose==EditorPurpose.DEATH,viewOpen=scoreOpenRequested&&editorPurpose==EditorPurpose.VIEW;
        if(scoreButton!=null){scoreButton.setEnabled(Session.pilot&&!evaluationMode&&!markerOpenRequested&&!deathOpen&&!viewOpen);scoreButton.setText(scoreOpen?"점수 취소":"점수 지정");}
        if(viewButton!=null){viewButton.setEnabled(Session.pilot&&!evaluationMode&&!markerOpenRequested&&!deathOpen&&!scoreOpen);viewButton.setText(viewOpen?"범위 취소":"학습 범위");}
        if(deathButton!=null){deathButton.setEnabled(Session.pilot&&!evaluationMode&&!markerOpenRequested&&!scoreOpen&&!viewOpen);
            deathButton.setText(deathOpen?"죽음 취소":deathRegion!=null?"죽음 영역":"죽음 등록");}
        if(gridButton!=null){gridButton.setText(gridWanted?"그리드 끄기":"그리드");}
        refreshBoard();
    }
    private void clearTapMode(){
        tapLearning.clear();tapPending=null;tapPendingAt=0;tapGoals=new GoalSelector();tapTracker=new RewardModel.ProgressTracker();tapMetric="";
        if(tapStore!=null)tapStore.save();tapStore=null;
    }
    private void applyPause(){
        if(appliedPause==Session.paused)return;
        appliedPause=Session.paused;generation++;trainingRevision++;interruptFast();fastQueue.clear();ProjectionFeed.clear();pending=null;tapPending=null;tapLearning.interrupt();canvasPending=null;canvas.interrupt();
        credit.clear();strategy.clear();pendingTiming=-1;queuedHuman.clear();queuedHumanEvents.clear();resetTouchObservation();
        terminalConfirmation.clear();tracker.interruptEvidence();tapTracker.interruptEvidence();lastState=null;lastObservation=null;lastAllowedMask=0;
        metricFrames=0;previousMetric="";previousVisual=null;regions.reset();lastTracks=List.of();semanticBinding=null;semanticHint=null;semanticLayout="";semanticAt=0;
        if(semanticClient!=null)semanticClient.cancel();if(store!=null){store.review.invalidate();store.save();}if(tapStore!=null)tapStore.save();if(fastStore!=null)fastStore.save();
        if(evaluation!=null)evaluation.interrupt();closePixelPicker();ownership.human(SystemClock.elapsedRealtime());
        Session.status(Session.paused?"AI 일시정지 · 학습과 조작 중단":"AI 재개 대기");refreshOverlay();
    }
    private void tick(){
        if(activeEpoch!=Session.epoch){menuHold.reset();holdText=null;quickRetryUntil=SystemClock.elapsedRealtime()+QUICK_RETRY_SPAN;lastGateAt=0;gridWanted=false;hideGrid();flush();playGrids.clear();playShots.clear();streamStoppedByPause=false;consentWait=null;lastEconomyAt=0;lastEconomySignature="";navigationAt=0;removeOverlay();activeEpoch=Session.epoch;appliedPause=Session.paused;ownership=new Ownership(SystemClock.elapsedRealtime());ownClickUntil=0;
            evaluationMode=Session.pilot&&getSharedPreferences("agent_settings_v3",MODE_PRIVATE).getBoolean("evaluate_game",false);
            transferEnabled=getSharedPreferences("agent_settings_v3",MODE_PRIVATE).getBoolean("transfer_learning",true);
            shared=StrategyMemory.decode(getSharedPreferences("agent_common_v1",MODE_PRIVATE).getString("returns",null));}
        String pkg=Session.target;
        if(pkg.isEmpty()){hideGrid();showLauncher();return;}
        applyPause();
        checkConsent();
        if(resetBusy){control("학습 초기화 중",null);Session.status("학습 초기화 중 · AI 조작·학습 멈춤");return;}
        if(pixelPicker!=null){
            PowerManager p=getSystemService(PowerManager.class);
            hideGrid();
            if(p==null||!p.isInteractive()||p.getCurrentThermalStatus()>=PowerManager.THERMAL_STATUS_SEVERE||activeRoot(pkg)==null){clearTransition();removeOverlay();}
            return;
        }
        AccessibilityNodeInfo root=activeRoot(pkg);
        waitingWindow=root==null;
        if(root==null){
            control(Session.paused?"일시정지":"게임 창 접근 대기",null);
            hideGrid();
            // Keep the paused button on transient root loss, but never over a known other app.
            if(!(Session.paused&&overlay!=null&&getRootInActiveWindow()==null))removeOverlay();
            if(semanticClient!=null)semanticClient.cancel();if(lastWindow!=-1){clearTransition();if(store!=null)store.save();}
            Session.status(Session.paused?"AI 일시정지":"게임 창 접근 대기 · 접근성 연결/실행 화면 확인");return;
        }
        PowerManager power=getSystemService(PowerManager.class);
        // 1.0.19: heat / screen off hold only control and learning; the floating button and the log stay up.
        String hold=power==null?null:OwnOverlays.holdReason(power.isInteractive(),power.getCurrentThermalStatus());
        holdText=hold;
        if(hold!=null){
            if(semanticClient!=null)semanticClient.cancel();
            ensureOverlay();
            control("발열/화면 꺼짐",hold);
            hideGrid();clearTransition();Session.status(hold);refreshFloat();return;
        }
        if(!ensureOverlay()){Session.stop();Session.status("중지 버튼을 표시할 수 없어 세션 중단");return;}
        updateGrid(root);
        if(markerOpenRequested){handleMarkerRequest(pkg,root);return;}
        if(scoreOpenRequested){handleScoreRequest(pkg,root);return;}
        if(Session.paused){control(menuHold.open()?"메뉴 열림":"일시정지",null);return;}
        // 1.0.19 Android 13: the capture is the whole display, so visible grid lines would be read as the game.
        if(!windowShots()&&grid!=null&&grid.shown()){control("그리드 표시 중 (Android 13)","그리드 표시 중 · Android 13 은 화면 전체 캡처라 선이 섞임 → 학습·조작 쉼 (그리드 끄면 재개)");return;}
        if(!streamActive())control(Session.pilot?StatusBoard.RUNNING:"자동 조작 꺼짐(관찰만)",Session.pilot?"조작 중 · 일반 모드(스크린샷)":null);
        if(gestureActive){
            if(SystemClock.elapsedRealtime()>gestureDeadline){gestureActive=false;gestureSerial++;clearTransition();pace.failure();return;}
            if(!fastEnabled())return;
        }
        if(busy){if(SystemClock.elapsedRealtime()-captureStarted>3000)Session.status("화면 캡처/OCR 지연 · 안전 대기");return;}
        if(pixelPicker!=null||(!fastEnabled()&&training)||ocr==null)return;
        long epoch=Session.epoch;int window=root.getWindowId();busy=true;
        if(lastWindow!=-1&&lastWindow!=window)clearTransition();
        lastWindow=window;
        final long capturedGeneration=generation;
        captureStarted=SystemClock.elapsedRealtime();
        // A user score region gets its own OCR from the full-resolution screenshot (1.0.11).
        final ScoreRegion.Rect regionAtCapture;
        final DeathRegion.Template deathAtCapture;
        final boolean fastAtCapture=fastEnabled();
        final Rect shotBounds=new Rect();root.getBoundsInScreen(shotBounds);loadScoreProfile(pkg,shotBounds);
        final ScoreRegion.Rect viewAtCapture=learningView;
        final String profileAtCapture=scoreProfileKey;
        if(fastAtCapture){regionAtCapture=scoreRegion;deathAtCapture=deathRegion;}
        else{regionAtCapture=null;deathAtCapture=null;}
        try{
            captureWindow(window,shotBounds,false,new Shot(){
                @Override public void done(Bitmap bitmap){
                    if(bitmap==null){busy=false;return;}
                    if(generation!=capturedGeneration||editorOpen()||pixelPicker!=null||!valid(pkg,epoch,window)){bitmap.recycle();busy=false;return;}
                    final int width=bitmap.getWidth(),height=bitmap.getHeight();
                    final VisualEncoder.Frame visual=visualFeatures(bitmap,null);
                    // The policy sees only the learning view (1.0.15); gate checks keep the whole window.
                    final VisualEncoder.Frame viewVisual=viewAtCapture==null?visual:visualFeatures(bitmap,viewAtCapture);
                    final PixelControls pixels=detectPixelControls(bitmap);
                    final PixelPad.Pad pad=pixels.pad();
                    final PixelJoystick.Candidate ring=pixels.stick();
                    // Cut the region before the full frame is downscaled (and the original recycled).
                    final ScoreRegion.Crop regionCrop=regionAtCapture==null?null:ScoreRegion.crop(regionAtCapture,width,height);
                    // Small death regions are judged on the original screenshot (1.0.12).
                    final float shotDeath=deathAtCapture!=null&&deathAtCapture.source()==DeathRegion.Source.SHOT?shotDeathDistance(bitmap,deathAtCapture):Float.NaN;
                    Bitmap regionCut=null,keyedCut=null;
                    PixelDigits.Segmentation segCut=null;
                    if(regionCrop!=null)try{regionCut=regionImage(bitmap,regionCrop);}catch(RuntimeException ignored){regionCut=null;}
                    // 1.0.16: background removal of the same crop; its clean black-on-white image is a second OCR candidate.
                    if(regionCrop!=null)try{
                        segCut=segmentRegion(bitmap,regionCrop,regionAtCapture);
                        if(!segCut.empty())keyedCut=toBitmap(PixelDigits.render(segCut,false));
                    }catch(RuntimeException ignored){segCut=null;if(keyedCut!=null)keyedCut.recycle();keyedCut=null;}
                    final Bitmap regionBitmap=regionCut,keyedBitmap=keyedCut;
                    final PixelDigits.Segmentation regionSeg=segCut;
                    final Bitmap image;
                    int ocrLimit=tapLearning.enabled()?960:1280;
                    if(Math.max(width,height)>ocrLimit){
                        float f=(float)ocrLimit/Math.max(width,height);
                        image=Bitmap.createScaledBitmap(bitmap,Math.max(1,Math.round(width*f)),Math.max(1,Math.round(height*f)),true);
                        if(image!=bitmap)bitmap.recycle();
                    }else image=bitmap;
                    try{
                        InputImage input=InputImage.fromBitmap(image,0);
                        var ocrTask=ocr.process(input);
                        Task<Text> regionTask=null,keyedTask=null;
                        if(regionBitmap!=null)try{regionTask=ocr.process(InputImage.fromBitmap(regionBitmap,0));}catch(RuntimeException ignored){regionTask=null;}
                        if(keyedBitmap!=null)try{keyedTask=ocr.process(InputImage.fromBitmap(keyedBitmap,0));}catch(RuntimeException ignored){keyedTask=null;}
                        final Task<Text> regionOcr=regionTask,keyedOcr=keyedTask;
                        // All OCRs of one frame are used together: the region result never lags a frame.
                        var waits=new ArrayList<Task<?>>();waits.add(ocrTask);
                        if(regionOcr!=null)waits.add(regionOcr);
                        if(keyedOcr!=null)waits.add(keyedOcr);
                        Task<?> frameDone=waits.size()==1?ocrTask:Tasks.whenAllComplete(waits);
                        // Optional image labels use their own small bitmap and never delay OCR/control.
                        if(labeler!=null&&!labelBusy&&frameNumber++%5==0){
                            Bitmap labelImage=null;
                            try{
                                float scale=Math.min(1f,256f/Math.max(image.getWidth(),image.getHeight()));
                                int lw=Math.max(1,Math.round(image.getWidth()*scale));
                                int lh=Math.max(1,Math.round(image.getHeight()*scale));
                                Bitmap scaled=Bitmap.createScaledBitmap(image,lw,lh,true);
                                labelImage=scaled==image?image.copy(Bitmap.Config.ARGB_8888,false):scaled;
                                labelBusy=true;
                                Bitmap requestImage=labelImage;
                                long labelStarted=SystemClock.elapsedRealtime();
                                var labelsTask=labeler.process(InputImage.fromBitmap(requestImage,0));
                                labelsTask.addOnCompleteListener(getMainExecutor(),labels->{
                                    try{
                                        if(generation==capturedGeneration&&valid(pkg,epoch,window)&&labels.isSuccessful()
                                            &&SystemClock.elapsedRealtime()-labelStarted<=10_000){
                                            Map<String,Float> values=new HashMap<>();
                                            for(ImageLabel label:labels.getResult())values.put(label.getText(),label.getConfidence());
                                            visualLabels=Map.copyOf(values);visualLabelsAt=labelStarted;
                                        }
                                    }finally{
                                        labelBusy=false;
                                        if(!requestImage.isRecycled())requestImage.recycle();
                                    }
                                });
                            }catch(RuntimeException labelFailure){
                                labelBusy=false;
                                if(labelImage!=null&&!labelImage.isRecycled())labelImage.recycle();
                            }
                        }
                        frameDone.addOnCompleteListener(getMainExecutor(),done->{
                            var task=ocrTask;
                            try{
                                if(generation==capturedGeneration&&!Session.paused&&!editorOpen()&&pixelPicker==null){
                                    frameMs=SystemClock.elapsedRealtime()-captureStarted;
                                    if(valid(pkg,epoch,window)&&task.isSuccessful()&&frameMs<=CapturePace.FRAME_LIMIT){
                                        if(regionOcr!=null||regionSeg!=null){
                                            frameRegionRect=regionAtCapture;
                                            var candidates=new ArrayList<ScoreRegion.Result>();
                                            if(keyedOcr!=null)candidates.add(keyedOcr.isSuccessful()?ScoreRegion.readLenient(scoreTokens(keyedOcr.getResult(),keyedBitmap.getWidth(),keyedBitmap.getHeight()),WHOLE):ScoreRegion.Result.failed());
                                            if(regionOcr!=null)candidates.add(regionOcr.isSuccessful()
                                                ?ScoreRegion.readLenient(regionTokens(regionOcr.getResult(),regionCrop,width,height),regionAtCapture)
                                                :ScoreRegion.Result.failed());
                                            boolean current=regionAtCapture.equals(scoreRegion)&&profileAtCapture.equals(scoreProfileKey);
                                            // The score flow only learns from frames of the current region and game.
                                            var tpl=current?digitSequence.read(regionSeg,digitTemplates):PixelDigits.read(regionSeg,digitTemplates);
                                            var decision=PixelDigits.decide(candidates,tpl);
                                            frameRegionResult=decision.result();frameRegionMethod=decision.method();
                                            if(current){
                                                if(PixelDigits.autoLearn(decision,regionSeg,tpl))learnDigits(regionSeg,String.valueOf(decision.ocrValue()),false);
                                                if(digitSequence.accept(decision,digitTemplates)>0)storeDigits(false);
                                            }
                                        }
                                        if(fastAtCapture&&fastEnabled()){
                                            if(deathAtCapture!=null&&deathAtCapture==deathRegion)observeShotDeath(shotDeath,captureStarted);
                                            rememberPlayShot(pixels.frame(),captureStarted);
                                        }
                                        if(viewAtCapture==learningView)
                                            process(pkg,window,width,height,visual,viewVisual,pad,ring,pixels.frame(),task.getResult(),image.getWidth(),image.getHeight());
                                        maybeSemantic(pkg,window,width,height,image,task.getResult().getText());
                                    }else{
                                        if(frameMs>CapturePace.FRAME_LIMIT||!task.isSuccessful())pace.failure();
                                        clearTransition();Session.status(task.isSuccessful()?"화면 처리 지연 · "+frameMs+"ms":"OCR 인식 오류 · 재시도");
                                    }
                                }
                            }finally{
                                frameRegionResult=null;frameRegionRect=null;frameRegionMethod=null;
                                image.recycle();if(regionBitmap!=null&&!regionBitmap.isRecycled())regionBitmap.recycle();
                                if(keyedBitmap!=null&&!keyedBitmap.isRecycled())keyedBitmap.recycle();busy=false;
                            }
                        });
                    }catch(RuntimeException e){
                        image.recycle();if(regionBitmap!=null&&!regionBitmap.isRecycled())regionBitmap.recycle();
                        if(keyedBitmap!=null&&!keyedBitmap.isRecycled())keyedBitmap.recycle();
                        busy=false;if(generation==capturedGeneration&&!editorOpen()&&pixelPicker==null)clearTransition();
                    }
                }
                @Override public void failed(int errorCode){
                    busy=false;
                    if(generation!=capturedGeneration||Session.epoch!=epoch)return;
                    pace.failure();clearTransition();
                    if(Session.epoch==epoch){Session.status("화면 캡처 제한 또는 오류 ("+errorCode+") — 관찰 대기");}
                }
            });
        }catch(RuntimeException e){busy=false;clearTransition();Session.status("화면 캡처 실패");}
    }

    private void maybeSemantic(String pkg,int window,int width,int height,Bitmap image,String text){
        long now=SystemClock.elapsedRealtime();
        RewardModel.Observation flags=RewardModel.read(text);
        if((flags.blocked()||flags.terminal())&&semanticClient!=null)semanticClient.cancel();
        PowerManager power=getSystemService(PowerManager.class);
        if(semanticClient==null||semanticClient.busy()||!LocalModelFile.available(this)||flags.blocked()||flags.terminal()
            ||power==null||!power.isInteractive()||power.getCurrentThermalStatus()>=PowerManager.THERMAL_STATUS_MODERATE
            ||!valid(pkg,Session.epoch,window)||(lastSemanticRequest!=0&&now-lastSemanticRequest<120_000))return;
        if(!getSharedPreferences("agent_settings_v3",MODE_PRIVATE).getBoolean("local_semantic",false))return;
        String layout=pkg+"_"+width+"x"+height;
        long epoch=Session.epoch,gen=generation;
        var view=learningView;
        List<RegionTracker.Region> snapshot=new ArrayList<>();
        for(var r:lastTracks)snapshot.add(LearningView.toWindow(view,r));
        boolean accepted=semanticClient.request(image,result->{
            if(result==null||Session.paused||Session.epoch!=epoch||generation!=gen||!valid(pkg,epoch,window)||!layout.equals(layoutProfile))return;
            semanticHint=result;semanticLayout=layout;semanticAt=SystemClock.elapsedRealtime();
            semanticBinding=SemanticTracks.bind(result,snapshot,now);
        });
        // Failed starts (e.g. memory pressure) retry after 30s, not every screenshot.
        lastSemanticRequest=now-(accepted?0:90_000);
    }
    private SemanticHint.Result freshSemantic(String layout){
        return semanticHint!=null&&layout.equals(semanticLayout)&&SystemClock.elapsedRealtime()-semanticAt<=180_000&&
            getSharedPreferences("agent_settings_v3",MODE_PRIVATE).getBoolean("local_semantic",false)?semanticHint:null;
    }
    /** Distance of the death template from the region of the full-resolution window screenshot. */
    private static float shotDeathDistance(Bitmap bitmap,DeathRegion.Template t){
        try{
            int w=bitmap.getWidth(),h=bitmap.getHeight();int[] box=DeathRegion.pixelBox(t.region(),w,h);
            int[] px=new int[box[2]*box[3]];bitmap.getPixels(px,0,box[2],box[0],box[1],box[2],box[3]);
            return t.shotDistance(new DeathRegion.Image(px,box[2],box[3],box[0],box[1],w,h));
        }catch(RuntimeException e){return Float.NaN;}
    }
    /** Gameplay screenshot references for death-region registration (never death frames). */
    private void rememberPlayShot(PixelTemplateControls.Frame f,long at){
        if(f==null||deathWatch.current()!=DeathRegion.Watch.Status.NORMAL)return;
        var image=DeathRegion.Image.whole(f.pixels(),f.width(),f.height());var last=playShots.peekLast();
        if(!DeathRegion.recordFrame(last==null?0:last.at(),last==null?null:last.image(),at,image,DeathRegion.HISTORY_SHOT_MS))return;
        if(playShots.size()>=DeathRegion.HISTORY_SHOTS)playShots.removeFirst();
        playShots.addLast(new PlayShot(at,image));
    }
    /** 1.0.17: one grid per second, and a static screen (e.g. death screen) is recorded once only. */
    private boolean recordPlayGrid(long at,int[] grid){
        var last=playGrids.peekLast();
        return DeathRegion.recordFrame(last==null?0:last.at(),last==null?null:gridImage(last.grid()),at,gridImage(grid),DeathRegion.HISTORY_GRID_MS);
    }
    private static DeathRegion.Image gridImage(int[] g){return g==null?null:DeathRegion.Image.whole(g,DeathRegion.GRID,DeathRegion.GRID);}
    private static PixelControls detectPixelControls(Bitmap source){
        float scale=256f/Math.max(source.getWidth(),source.getHeight());
        int w=Math.max(1,Math.round(source.getWidth()*scale)),h=Math.max(1,Math.round(source.getHeight()*scale));
        if(w<48||h<48)return new PixelControls(null,null,null);
        Bitmap tiny=Bitmap.createScaledBitmap(source,w,h,true);
        try{
            int[] pixels=new int[w*h];tiny.getPixels(pixels,0,w,0,0,w,h);
            PixelPad.Pad pad=PixelPad.detect(pixels,w,h);
            return new PixelControls(pad,pad==null?PixelJoystick.detect(pixels,w,h):null,new PixelTemplateControls.Frame(pixels,w,h));
        }finally{if(tiny!=source)tiny.recycle();}
    }
    /** 64x64 frame of the whole window bitmap, or of the learning view stretched to 64x64 (1.0.13/1.0.15). */
    private static VisualEncoder.Frame visualFeatures(Bitmap source,ScoreRegion.Rect view){
        Bitmap cut=null,tiny=null;
        try{
            Bitmap from=source;
            if(view!=null){
                int[] box=LearningView.pixelBox(view,source.getWidth(),source.getHeight());
                cut=Bitmap.createBitmap(source,box[0],box[1],box[2],box[3]);from=cut;
            }
            tiny=Bitmap.createScaledBitmap(from,VisualEncoder.SIDE,VisualEncoder.SIDE,true);
            int[] pixels=new int[VisualEncoder.PIXELS];
            tiny.getPixels(pixels,0,VisualEncoder.SIDE,0,0,VisualEncoder.SIDE,VisualEncoder.SIDE);
            return VisualEncoder.frame(pixels);
        }finally{
            if(tiny!=null&&tiny!=source&&tiny!=cut)tiny.recycle();
            if(cut!=null&&cut!=source)cut.recycle();
        }
    }
    /** Screenshot-lane policy input from the learning-view frame (regions are tracked in view coordinates). */
    private FineEncoder.Input state(VisualEncoder.Frame visual,SceneHints.Hint hint){
        var tracked=regions.update(visual.pixels(),VisualEncoder.SIDE);
        trackedRegions=tracked.size();lastTracks=List.copyOf(tracked);
        var roles=freshSemantic(layoutProfile)!=null?SemanticTracks.view(semanticBinding,tracked,SystemClock.elapsedRealtime()):null;
        var f=VisualEncoder.encode(visual,previousVisual,hint,tracked,roles);
        previousVisual=visual;
        return f;
    }

    /** Named movement joystick: no free-form guessing of control regions. */
    private static Rect joystick(AccessibilityNodeInfo root,String pkg,Rect bounds){
        if(!treeSafe(root,pkg))return null;
        ArrayDeque<AccessibilityNodeInfo> q=new ArrayDeque<>();q.add(root);
        Rect candidate=null;int count=0;
        while(!q.isEmpty()&&count++<100){
            AccessibilityNodeInfo node=q.removeFirst();
            String label=node.getContentDescription()!=null?node.getContentDescription().toString():
                node.getText()!=null?node.getText().toString():"";
            if(node.isVisibleToUser()&&node.isEnabled()&&
                (label.trim().toLowerCase(Locale.ROOT).matches("joystick|movement joystick|move joystick|조이스틱|이동 조이스틱")
                ||(unlabelled(node)&&ControlEvidence.joystick(node.getViewIdResourceName(),pkg)))){
                Rect r=new Rect();node.getBoundsInScreen(r);
                if(!bounds.contains(r)||r.width()<48||r.height()<48||r.width()>bounds.width()*.45f
                    ||r.height()>bounds.height()*.45f||r.top<bounds.top+bounds.height()*.15f)return null;
                if(candidate!=null)return null;
                candidate=r;
            }
            if(node.getChildCount()+q.size()>100)return null;
            for(int i=0;i<node.getChildCount();i++){AccessibilityNodeInfo c=node.getChild(i);if(c!=null)q.add(c);}
        }
        return q.isEmpty()?candidate:null;
    }

    /** OCR actions are only exact, unambiguous movement labels, with a stable position across frames. */
    private static Rect[] visibleControls(Text text,int iw,int ih,int width,int height,Rect bounds){
        Rect[] out=new Rect[NeuralPolicy.ACTIONS];
        boolean[] duplicate=new boolean[NeuralPolicy.ACTIONS];
        if(iw<=0||ih<=0||bounds.width()!=width||bounds.height()!=height)return out;
        for(Text.TextBlock block:text.getTextBlocks())for(Text.Line line:block.getLines()){
            int a=actionLabel(line.getText());
            Rect r=line.getBoundingBox();
            if(a<=0||r==null||r.isEmpty())continue;
            int x=bounds.left+Math.round(r.centerX()*width/(float)iw);
            int y=bounds.top+Math.round(r.centerY()*height/(float)ih);
            if(!bounds.contains(x,y)||x<bounds.left+16||x>=bounds.right-16||y<bounds.top+16||y>=bounds.bottom-16)continue;
            // Never click labels adjacent to the stop/control overlay or status bar region.
            if(y<bounds.top+height*.15f)continue;
            if(out[a]!=null){duplicate[a]=true;out[a]=null;}
            else if(!duplicate[a])out[a]=new Rect(x-1,y-1,x+1,y+1);
        }
        return out;
    }
    private static String signature(Rect[] nodes){
        StringBuilder s=new StringBuilder();
        for(Rect r:nodes)s.append(r==null?"-":(r.centerX()/16)+":"+(r.centerY()/16)).append(';');
        return s.toString();
    }
    /** 1.0.19: the floating button, its menu and the log window are all checked (never tap under them). */
    /**
     * 1.0.20: untouchable display areas in screen pixels: system gesture areas (home swipe, back swipes)
     * and the status bar. Null when they cannot be read; TouchZone then uses its small fallback margins.
     */
    private TouchZone.Insets touchInsets(){
        try{
            var wm=getSystemService(WindowManager.class);if(wm==null)return null;
            var metrics=wm.getCurrentWindowMetrics();var display=metrics.getBounds();var in=metrics.getWindowInsets();
            int gestures=android.view.WindowInsets.Type.systemGestures()|android.view.WindowInsets.Type.mandatorySystemGestures();
            android.graphics.Insets g=in.getInsets(gestures);
            android.graphics.Insets bar=in.getInsetsIgnoringVisibility(android.view.WindowInsets.Type.statusBars());
            try{g=android.graphics.Insets.max(g,in.getInsetsIgnoringVisibility(gestures));}catch(RuntimeException ignored){}
            g=android.graphics.Insets.max(g,bar);
            return new TouchZone.Insets(display.width(),display.height(),g.left,g.top,g.right,g.bottom);
        }catch(RuntimeException e){return null;}
    }
    private TouchZone.Range touchZone(Rect b){return TouchZone.range(b.left,b.top,b.right,b.bottom,touchInsets());}
    private boolean overlapsOverlay(Rect point){
        if(overlay==null||overlay.getWidth()<=0||overlay.getHeight()<=0)return true;
        var views=new android.view.View[]{overlay,menuPanel,logPanel,graphPanel};
        for(var v:views){
            if(v==null||!v.isAttachedToWindow())continue;
            int[] at=new int[2];v.getLocationOnScreen(at);
            Rect r=new Rect(at[0],at[1],at[0]+v.getWidth(),at[1]+v.getHeight());
            if(Rect.intersects(r,point))return true;
        }
        return false;
    }
    private boolean clearHitRegion(int window,Rect region){
        if(region==null||region.isEmpty()||overlapsOverlay(region))return false;
        AccessibilityWindowInfo own=null;
        var windows=getWindows();
        for(AccessibilityWindowInfo w:windows)if(w.getId()==window&&w.getDisplayId()==Display.DEFAULT_DISPLAY)own=w;
        if(own==null||own.getType()!=AccessibilityWindowInfo.TYPE_APPLICATION)return false;
        for(AccessibilityWindowInfo w:windows){
            if(w.getId()==window||w.getDisplayId()!=Display.DEFAULT_DISPLAY||w.getLayer()<=own.getLayer())continue;
            var foreign=w.getRoot();
            if(foreign!=null&&foreign.getPackageName()!=null&&EconomyGuard.billingPackage(foreign.getPackageName().toString()))return false;
            Rect b=new Rect();w.getBoundsInScreen(b);
            // 1.0.14: our own touch-transparent grid window is the only exception (it never takes touches).
            if(grid!=null&&GridOverlay.ownGrid(w.getType(),w.getTitle(),foreign==null?null:foreign.getContentDescription(),
                foreign==null||foreign.getPackageName()==null?null:foreign.getPackageName().toString(),getPackageName(),GridOverlay.box(b),GridOverlay.box(grid.bounds()),grid.shown()))continue;
            if(Rect.intersects(b,region))return false;
        }
        return true;
    }
    private boolean submitGesture(GestureDescription g,long duration){
        if(!canOperate())return false;
        if(gestureActive)return false;
        long now=SystemClock.elapsedRealtime(),serial=++gestureSerial,epoch=Session.epoch,gen=generation;
        ownClickUntil=now+duration+(fastEnabled()?60:180);
        gestureDeadline=now+duration+1500;gestureActive=true;
        boolean accepted;
        try{accepted=dispatchGesture(g,new GestureResultCallback(){
            @Override public void onCompleted(GestureDescription ignored){
                if(serial==gestureSerial){gestureActive=false;gestureCompletedAt=SystemClock.elapsedRealtime();}
            }
            @Override public void onCancelled(GestureDescription ignored){
                if(serial!=gestureSerial)return;
                gestureActive=false;gestureCancelled++;
                if(epoch==Session.epoch&&gen==generation){ownership.human(SystemClock.elapsedRealtime());clearTransition();}
            }
        },handler);}catch(RuntimeException failure){accepted=false;}
        if(accepted){
            gestureCount++;
            for(int i=0;i<g.getStrokeCount();i++){touchWatch.own(now+g.getStroke(i).getStartTime());}
        }else{gestureActive=false;ownClickUntil=0;}
        return accepted;
    }

    private static boolean racingControls(AccessibilityNodeInfo[] nodes){
        return nodes[QTable.FORWARD]!=null&&isAccelerator(nodes[QTable.FORWARD])&&
            ((nodes[QTable.LEFT]!=null&&isSteering(nodes[QTable.LEFT],QTable.LEFT))||
             (nodes[QTable.RIGHT]!=null&&isSteering(nodes[QTable.RIGHT],QTable.RIGHT)));
    }
    private static boolean isAccelerator(AccessibilityNodeInfo n){
        String l=labelOf(n).trim().toLowerCase(Locale.ROOT);
        return l.equals("accelerate")||l.equals("가속");
    }
    private static boolean isSteering(AccessibilityNodeInfo n,int direction){
        String l=labelOf(n).trim().toLowerCase(Locale.ROOT);
        return direction==QTable.LEFT?(l.equals("steer left")||l.equals("좌회전")):(l.equals("steer right")||l.equals("우회전"));
    }
    private static String labelOf(AccessibilityNodeInfo n){
        return n.getText()!=null?n.getText().toString():n.getContentDescription()!=null?n.getContentDescription().toString():"";
    }
    private Rect[] coordinateControls(AccessibilityNodeInfo[] nodes,Rect[] ocrPoints,Rect bounds){
        Rect[] points=new Rect[NeuralPolicy.ACTIONS];
        for(int a=1;a<8;a++){
            Rect r=null;
            if(nodes[a]!=null){
                if(teachingCandidate(nodes[a],Session.target)!=null)continue;
                Rect b=new Rect();nodes[a].getBoundsInScreen(b);
                if(!b.isEmpty()&&bounds.contains(b)&&b.width()<bounds.width()*.5&&b.height()<bounds.height()*.5){
                    int x=b.centerX(),y=b.centerY();r=new Rect(x-2,y-2,x+2,y+2);
                }
            }else if(ocrPoints!=null&&ocrPoints[a]!=null)r=new Rect(ocrPoints[a]);
            if(r!=null&&bounds.contains(r)&&!overlapsOverlay(r)&&r.top>bounds.top+bounds.height()*.15)points[a]=r;
        }
        return points;
    }
    /** Both strokes use the same bounded dispatch. No long-lived or unattended touch ownership. */
    private boolean compound(String pkg,int window,long epoch,Rect bounds,Rect[] points,Rect stick,int action){
        CompoundAction.Pair pair=CompoundAction.pair(action);
        if(pair==null||!valid(pkg,epoch,window)||!ownership.ready(SystemClock.elapsedRealtime()))return false;
        AccessibilityNodeInfo root=activeRoot(pkg);
        if(root==null||!treeSafe(root,pkg))return false;
        Rect now=new Rect();root.getBoundsInScreen(now);
        AccessibilityWindowInfo win=root.getWindow();
        if(win==null||win.getType()!=AccessibilityWindowInfo.TYPE_APPLICATION||win.getDisplayId()!=Display.DEFAULT_DISPLAY||!bounds.equals(now))return false;
        // Compound coordinate gestures require fresh accessible controls; OCR-only controls
        // can be used individually but must not create compound touch targets.
        AccessibilityNodeInfo[] current=controls(root,pkg);
        Rect[] fresh=coordinateControls(current,null,bounds);
        int a=pair.first(),b=pair.second();
        Rect second=fresh[b];
        if(second==null||points[b]==null||!second.equals(points[b])||!clearHitRegion(window,second))return false;
        Path first=new Path(),other=new Path();
        if(action<=CompoundAction.ACCEL_RIGHT){
            if(current[a]==null||current[b]==null||!isAccelerator(current[a])||!isSteering(current[b],b))return false;
            Rect p=fresh[a];
            if(p==null||points[a]==null||!p.equals(points[a])||!clearHitRegion(window,p)||Rect.intersects(p,second)||
                Math.hypot(p.centerX()-second.centerX(),p.centerY()-second.centerY())<24)return false;
            first.moveTo(p.centerX(),p.centerY());
        }else{
            if(stick==null||!stick.equals(joystick(root,pkg,bounds))||Rect.intersects(stick,second)||!clearHitRegion(window,stick))return false;
            float x=stick.exactCenterX(),y=stick.exactCenterY();
            CompoundAction.Direction direction=CompoundAction.joystickDirection(a);
            if(direction==null)return false;
            first.moveTo(x,y);
            x+=direction.x()*stick.width()*.32f;y+=direction.y()*stick.height()*.32f;
            if(!stick.contains((int)x,(int)y))return false;
            first.lineTo(x,y);
        }
        other.moveTo(second.centerX(),second.centerY());
        GestureDescription g=new GestureDescription.Builder()
            .addStroke(new GestureDescription.StrokeDescription(first,0,300))
            .addStroke(new GestureDescription.StrokeDescription(other,0,action<=CompoundAction.ACCEL_RIGHT?300:75)).build();
        return submitGesture(g,300);
    }

    private boolean gesture(String pkg,int window,long epoch,Rect bounds,Rect point){
        AccessibilityNodeInfo root=activeRoot(pkg);
        Rect now=new Rect();
        if(root==null||!valid(pkg,epoch,window)||!ownership.ready(SystemClock.elapsedRealtime()))return false;
        String liveSafety=screenText(root,pkg,"");if(liveSafety==null||EconomyGuard.forbidden(liveSafety))return false;
        root.getBoundsInScreen(now);
        AccessibilityWindowInfo win=root.getWindow();
        if(win==null||win.getType()!=AccessibilityWindowInfo.TYPE_APPLICATION||win.getDisplayId()!=Display.DEFAULT_DISPLAY)return false;
        if(!now.equals(bounds)||!now.contains(point.centerX(),point.centerY())||!clearHitRegion(window,point))return false;
        Path path=new Path();path.moveTo(point.centerX(),point.centerY());
        GestureDescription gesture=new GestureDescription.Builder()
            .addStroke(new GestureDescription.StrokeDescription(path,0,65)).build();
        return submitGesture(gesture,65);
    }
    private boolean joystickGesture(String pkg,int window,long epoch,Rect bounds,Rect control,int action,boolean pixel){
        AccessibilityNodeInfo root=activeRoot(pkg);
        if(root==null||!valid(pkg,epoch,window)||!ownership.ready(SystemClock.elapsedRealtime()))return false;
        Rect now=new Rect();root.getBoundsInScreen(now);
        AccessibilityWindowInfo win=root.getWindow();
        if(win==null||win.getType()!=AccessibilityWindowInfo.TYPE_APPLICATION||win.getDisplayId()!=Display.DEFAULT_DISPLAY
            ||!now.equals(bounds))return false;
        if(pixel){
            if(approvedVisualStick==null||!control.equals(approvedVisualStick)||!control.equals(visualStick)||
                visualStickFrames<3||SystemClock.elapsedRealtime()-visualStickAt>2400||!treeSafe(root,pkg))return false;
        }else if(!control.equals(joystick(root,pkg,now)))return false;
        float cx=control.exactCenterX(),cy=control.exactCenterY();
        CompoundAction.Direction direction=CompoundAction.joystickDirection(action);
        if(direction==null)return false;
        int timing=evaluation!=null||store==null?1:GestureTiming.choose(action,store.strategy,strategyRandom);
        float radius=GestureTiming.RADII[timing];int duration=GestureTiming.LENGTHS[timing];
        float norm=(float)Math.max(1,Math.hypot(direction.x(),direction.y()));
        float x=cx+direction.x()*control.width()*radius/norm;
        float y=cy+direction.y()*control.height()*radius/norm;
        if(!control.contains((int)x,(int)y)||!clearHitRegion(window,control))return false;
        Path path=new Path();path.moveTo(cx,cy);path.lineTo(x,y);
        GestureDescription g=new GestureDescription.Builder()
            .addStroke(new GestureDescription.StrokeDescription(path,0,duration)).build();
        boolean accepted=submitGesture(g,duration);
        if(accepted)executedTiming=timing;
        return accepted;
    }
    private void updateVisualStick(PixelJoystick.Candidate candidate,int width,int height,Rect bounds,int window){
        Rect next=null;
        if(candidate!=null&&bounds.width()==width&&bounds.height()==height){
            int x=bounds.left+Math.round(candidate.x()*width),y=bounds.top+Math.round(candidate.y()*height);
            int rx=Math.round(candidate.radiusX()*width),ry=Math.round(candidate.radiusY()*height);
            Rect r=new Rect(x-rx,y-ry,x+rx,y+ry);
            if(bounds.contains(r)&&clearHitRegion(window,r))next=r;
        }
        if(next==null||!next.equals(visualStick)){
            approvedVisualStick=null;visualStickFrames=next==null?0:1;
        }else visualStickFrames=Math.min(3,visualStickFrames+1);
        visualStick=next;visualStickAt=SystemClock.elapsedRealtime();
        if(next!=null&&visualStickFrames>=3&&!evaluationMode)approvedVisualStick=new Rect(next);
        if(stickConfirm!=null){
            stickConfirm.setVisibility(Session.pilot&&visualStickFrames>=3?android.view.View.VISIBLE:android.view.View.GONE);
            stickConfirm.setText(approvedVisualStick==null?"좌하단 조이스틱 확인":"조이스틱 해제");
        }
    }
    private static String spatialHud(Text text){
        List<HudMetrics.Token> tokens=new java.util.ArrayList<>();
        for(Text.TextBlock block:text.getTextBlocks())for(Text.Line line:block.getLines()){
            Rect r=line.getBoundingBox();
            if(r!=null&&!r.isEmpty())tokens.add(new HudMetrics.Token(line.getText(),r.left,r.top,r.right,r.bottom));
            if(tokens.size()>128)return text.getText();
        }
        return HudMetrics.enrich(text.getText(),tokens);
    }
    private void process(String pkg,int window,int width,int height,VisualEncoder.Frame visual,VisualEncoder.Frame view,PixelPad.Pad pad,PixelJoystick.Candidate ring,PixelTemplateControls.Frame pixelFrame,Text text,int iw,int ih){
        String layout=pkg+"_"+width+"x"+height;
        if(!layout.equals(layoutProfile)){flush();layoutProfile=layout;}
        fastGate=null;
        String observedText=spatialHud(text);
        AccessibilityNodeInfo gate=activeRoot(pkg);
        if(gate==null||gate.getWindowId()!=window){
            clearTransition();Session.status("안전 대기: 접근성 화면 확인 실패");return;
        }
        Rect gateBounds=new Rect();gate.getBoundsInScreen(gateBounds);
        AccessibilityWindowInfo gateWindow=gate.getWindow();
        if(gateWindow==null||gateWindow.getType()!=AccessibilityWindowInfo.TYPE_APPLICATION||gateWindow.getDisplayId()!=Display.DEFAULT_DISPLAY||
            gateBounds.width()!=width||gateBounds.height()!=height){clearTransition();Session.status("화면 크기 불일치 · 캡처 "+width+"x"+height+" / 창 "+gateBounds.width()+"x"+gateBounds.height());return;}
        String safetyText=screenText(gate,pkg,observedText);
        if(safetyText==null||EconomyGuard.paymentScreen(safetyText)){
            modalRecovery.clear();interruptFast();economySignature="";navigationSignature="";
            canvasPending=null;tapPending=null;pending=null;credit.clear();strategy.clear();canvas.interrupt();
            Session.status("광고·결제 또는 확인 불가 화면 · 자동 조작 금지");return;
        }
        RewardModel.Observation rawFlags=RewardModel.read(observedText);
        if(!evaluationMode&&(!rawFlags.terminal()||(canvasPending==null&&pending==null&&tapPending==null&&fastCredit.size()==0&&fastPending==null))&&tryEconomy(pkg,window,gate,gateBounds,text,iw,ih,safetyText)){interruptFast();return;}
        if(EconomyGuard.forbidden(safetyText)){
            modalRecovery.clear();interruptFast();canvasPending=null;tapPending=null;pending=null;credit.clear();strategy.clear();
            Session.status("광고/실제 결제 요소 · 확인된 게임 재화 행동 외 자동 탐색 금지");return;
        }
        var screenKind=ScreenContext.classify(safetyText);
        if(screenKind!=ScreenContext.Kind.PLAY){
            interruptFast();canvasPending=null;tapPending=null;pending=null;credit.clear();strategy.clear();canvas.interrupt();
            if(!evaluationMode&&tryModalExit(pkg,window,gateBounds,gate,text,iw,ih,safetyText,screenKind))return;
            Session.status((screenKind==ScreenContext.Kind.INVENTORY?"장비 화면":screenKind==ScreenContext.Kind.SHOP?"상점 화면":"메뉴 화면")+" · 구매/장착 또는 안전한 복귀 버튼 재탐색");
            return;
        }
        modalRecovery.clear();
        if(!treeSafe(gate,pkg)||rawFlags.blocked()){
            interruptFast();
            canvasPending=null;tapPending=null;pending=null;credit.clear();strategy.clear();canvas.interrupt();
            Session.status("화면 안전성 재확인 · 목표/창 상태 검사");return;
        }
        if(!rawFlags.blocked()&&!rawFlags.terminal()&&pixelFrame!=null){
            lastPixelFrame=pixelFrame;lastPixelBounds=new Rect(gateBounds);lastPixelWindow=window;lastPixelAt=captureStarted;
        }else{lastPixelFrame=null;lastPixelBounds=null;lastPixelWindow=-1;}
        updateMarkers(pkg,gateBounds,pixelFrame);
        boolean hadTerminalCandidate=terminalConfirmation.hasCandidate();
        var terminalStatus=terminalConfirmation.observe(RewardModel.read(observedText),SystemClock.elapsedRealtime());
        if(terminalStatus==TerminalConfirmation.Status.PENDING){
            if(hadTerminalCandidate){interruptFast();canvasPending=null;tapPending=null;tapLearning.interrupt();pending=null;pendingTiming=-1;credit.clear();strategy.clear();if(evaluation!=null)evaluation.interrupt();if(store!=null)store.review.invalidate();}
            Session.status("결과 화면 재확인 중 — 조작 보류");return;
        }
        if(terminalStatus==TerminalConfirmation.Status.CONFIRMED&&rawFlags.lost()&&!fastEnabled()){
            if(!shotLossCounted){shotLossCounted=true;Session.board.loss(System.currentTimeMillis(),"결과 화면 글자 (스크린샷 경로)");loadEpisodes(markerProfile(pkg,gateBounds));episodeEnd("결과 화면 글자");}
        }else if(terminalStatus!=TerminalConfirmation.Status.CONFIRMED)shotLossCounted=false;
        if(terminalStatus==TerminalConfirmation.Status.REJECTED){
            interruptFast();canvasPending=null;tapPending=null;tapLearning.interrupt();pending=null;pendingTiming=-1;credit.clear();strategy.clear();resetTouchObservation();queuedHumanEvents.clear();
            if(evaluation!=null)evaluation.interrupt();if(store!=null)store.review.invalidate();
        }
        if(!evaluationMode&&!rawFlags.terminal()&&tryNavigation(pkg,window,gateBounds,text,iw,ih,safetyText,false)){interruptFast();return;}
        if(fastEnabled()){
            refreshFastGate(pkg,window,gateBounds,gate,visual,pixelFrame,pad,ring,text,iw,ih,observedText,safetyText,rawFlags);
            return;
        }
        if(fastStore!=null)clearFast();
        if(!evaluationMode&&Session.pilot&&(!markerActions.isEmpty()||canvasPending!=null&&canvasKey.contains("_markers_"))){
            processCanvas(pkg,window,gateBounds,view,observedText,safetyText,rawFlags,text,iw,ih,false);return;
        }
        if(tapLearning.enabled()){
            processTap(pkg,window,gateBounds,view,observedText,rawFlags);
            return;
        }
        // Complete a canvas transition before switching back to the named-control policy.
        if(canvasStore!=null&&canvasPending!=null){
            processCanvas(pkg,window,gateBounds,view,observedText,safetyText,rawFlags,text,iw,ih,true);return;
        }
        SemanticHint.Result semantic=freshSemantic(layout);
        RewardModel.Observation obs=goals.observe(observedText,SemanticHint.corroboratedGoal(semantic,observedText));
        String goal=goals.selected();
        if(goal.isEmpty()){
            if(evaluation!=null)evaluation.interrupt();
            if(!lastTracks.isEmpty()){generation++;semanticBinding=null;}
            if(lastState!=null){trainingRevision++;generation++;}
            strategy.clear();pendingTiming=-1;templates.clear();
            teaching.clear();refreshTeachButton();resetTouchObservation();inverse.clear();semanticBinding=null;lastTracks=List.of();regions.reset();previousVisual=null;
            queuedHuman.clear();queuedHumanEvents.clear();pending=null;lastState=null;lastObservation=null;lastObservationAt=0;lastAllowedMask=0;metricFrames=0;previousMetric="";
            if(!evaluationMode&&Session.pilot)processCanvas(pkg,window,gateBounds,view,observedText,safetyText,rawFlags,text,iw,ih,false);
            else Session.status("목표 없음 · 관찰 중");return;
        }
        // 1.0.13: 64x64 conv policy in files/shot_v1; a learning view has its own namespace (1.0.15 restored).
        String key=layout+"_"+goal+"_s64"+LearningView.suffix(learningView);
        if(!key.equals(profile)){
            if(store!=null)store.save();
            clearTransition();inverse.clear();inferredDemonstrations=0;tracker=new RewardModel.ProgressTracker();
            profile=key;store=newStore(key);
            evaluation=evaluationMode?new GameEvaluation(new java.util.Random()):null;
        }
        AccessibilityNodeInfo root=activeRoot(pkg);
        if(root==null||root.getWindowId()!=window){clearTransition();return;}
        Rect bounds=new Rect();root.getBoundsInScreen(bounds);
        if(obs.blocked()||obs.terminal()||obs.metric()==null){teaching.clear();refreshTeachButton();}
        else teaching.observe(teachingCandidates(root,pkg,bounds,window),SystemClock.elapsedRealtime());
        boolean pixelSafe=!obs.blocked()&&!obs.terminal()&&obs.metric()!=null&&treeSafe(root,pkg)&&bounds.width()==width&&bounds.height()==height;
        if(pixelSafe&&pixelFrame!=null){
            if(lastPixelBounds!=null&&!lastPixelBounds.equals(bounds))templates.clear();
            templates.observe(pixelFrame);lastPixelFrame=pixelFrame;lastPixelBounds=new Rect(bounds);lastPixelWindow=window;lastPixelAt=captureStarted;
        }else{templates.clear();}
        if(obs.blocked()||obs.terminal()){
            semanticBinding=null;semanticHint=null;semanticLayout="";semanticAt=0;
            lastTracks=List.of();regions.reset();previousVisual=null;generation++;
        }
        AccessibilityNodeInfo[] nodes=controls(root,pkg);
        String nodeSignature=nodeSignature(nodes);
        boolean stableNodes=nodeSignature.equals(previousNodeSignature);
        previousNodeSignature=nodeSignature;
        if(!stableNodes)for(int i=1;i<8;i++)if(nodes[i]!=null&&unlabelled(nodes[i]))nodes[i]=null;
        Rect[] points=visibleControls(text,iw,ih,width,height,bounds);
        String sig=signature(points);
        boolean stable=sig.equals(previousControlSignature);
        previousControlSignature=sig;
        Rect[] pixelPoints=new Rect[NeuralPolicy.ACTIONS];
        if(pad!=null&&bounds.width()==width&&bounds.height()==height){
            for(int i=1;i<=4;i++){
                PixelPad.Point p=pad.point(i);
                int x=bounds.left+Math.round(p.x()*width),y=bounds.top+Math.round(p.y()*height);
                Rect r=new Rect(x-2,y-2,x+2,y+2);
                if(bounds.contains(r)&&clearHitRegion(window,r))pixelPoints[i]=r;
            }
        }
        String padSig=signature(pixelPoints);
        boolean complete=true;
        for(int i=1;i<=4;i++)complete&=pixelPoints[i]!=null;
        if(!complete){stablePadFrames=0;previousPadSignature="";}
        else{stablePadFrames=padSig.equals(previousPadSignature)?Math.min(3,stablePadFrames+1):1;previousPadSignature=padSig;}
        boolean pixelStable=stablePadFrames>=3&&treeSafe(root,pkg)&&!obs.blocked()&&!obs.terminal()&&obs.metric()!=null;
        Rect stick=joystick(root,pkg,bounds);
        updateVisualStick(stick==null&&!obs.blocked()&&!obs.terminal()&&obs.metric()!=null&&treeSafe(root,pkg)?ring:null,
            width,height,bounds,window);
        boolean pixelStickReady=approvedVisualStick!=null&&visualStickFrames>=3&&visualStick!=null&&approvedVisualStick.equals(visualStick);
        String stickKey=stick==null?"":stick.flattenToString();
        boolean stickStable=stick!=null&&stickKey.equals(previousJoystick);
        previousJoystick=stickKey;
        Rect[] taughtPoints=new Rect[NeuralPolicy.ACTIONS];
        boolean[] allowed=allowed(nodes);
        if(pixelSafe)for(int a=1;a<=7;a++){
            var point=templates.point(a);if(point==null)continue;
            int x=bounds.left+Math.round(point.x()*(width-1)),y=bounds.top+Math.round(point.y()*(height-1));
            Rect hit=new Rect(x-2,y-2,x+2,y+2);
            if(bounds.contains(hit)&&clearHitRegion(window,hit)){taughtPoints[a]=hit;allowed[a]=true;}
        }
        if(stickStable||pixelStickReady)for(int a=1;a<=4;a++)allowed[a]=true;
        if(stable&&treeSafe(root,pkg))for(int a=1;a<allowed.length;a++)allowed[a]|=points[a]!=null;
        if(pixelStable)for(int a=1;a<=4;a++)allowed[a]|=pixelPoints[a]!=null;
        Map<String,Float> currentLabels=visualLabelsAt>0&&SystemClock.elapsedRealtime()-visualLabelsAt<=10_000?visualLabels:Map.of();
        SceneHints.Hint hint=SceneHints.infer(text.getText(),currentLabels);
        if(hint.genre()==SceneHints.Genre.UNKNOWN&&semantic!=null&&semantic.genre()!=SceneHints.Genre.UNKNOWN)
            hint=new SceneHints.Hint(semantic.genre(),.55f);
        PowerManager power=getSystemService(PowerManager.class);
        pace.sample(hint.genre(),Math.max(frameMs,trainingMs),power==null||power.getCurrentThermalStatus()>=PowerManager.THERMAL_STATUS_MODERATE,semanticClient!=null&&semanticClient.busy());
        Rect[] verified=coordinateControls(nodes,null,bounds);
        int coordinateMask=0;
        for(int i=1;i<8;i++)if(verified[i]!=null)coordinateMask|=1<<i;
        boolean racing=hint.genre()==SceneHints.Genre.RACING&&racingControls(nodes);
        for(int a=8;a<allowed.length;a++){
            boolean joystickAvailable=stickStable||(CompoundAction.joystickDiagonal(a)&&pixelStickReady);
            allowed[a]=CompoundAction.eligible(a,coordinateMask,racing,joystickAvailable);
        }
        if(nodes[QTable.LEFT]==null||!isSteering(nodes[QTable.LEFT],QTable.LEFT))allowed[CompoundAction.ACCEL_LEFT]=false;
        if(nodes[QTable.RIGHT]==null||!isSteering(nodes[QTable.RIGHT],QTable.RIGHT))allowed[CompoundAction.ACCEL_RIGHT]=false;
        if(!store.ready()){Session.status("모델 불러오는 중 · "+LearningView.label(learningView));return;}
        FineEncoder.Input state=state(view,hint);
        int observedMask=NeuralPolicy.mask(allowed);
        Double r=tracker.observe(pending==null?null:pending.before(),obs);
        // 1.0.21: per-game score/death scaling, plus the wait reward for an AI WAIT step.
        r=rewardSettings.observed(r,obs);
        if(r!=null&&pending!=null&&!pending.human())r=rewardSettings.step(r,pending.action(),false,null);
        if(r!=null)Session.board.reward(r,System.currentTimeMillis());
        boolean trusted=tracker.metricTrusted();
        RewardModel.Observation scored=trusted?obs:new RewardModel.Observation(null,obs.lost(),obs.won(),obs.blocked());
        if(evaluation==null&&trusted&&!obs.blocked()&&!obs.terminal()&&obs.metric()!=null){
            if(pending!=null&&!pending.human()&&pending.before().metric()!=null&&pending.mask()==observedMask)
                inverse.observe(pending.state(),pending.action(),state,observedMask);
            if(!ownership.ready(SystemClock.elapsedRealtime())&&teaching.selected()==0&&pending==null&&queuedHumanEvents.isEmpty()&&!observedClick&&
                touchState!=null&&touchCount==1&&touchMask==observedMask&&SystemClock.elapsedRealtime()-touchAt<=2500){
                int inferred=inverse.infer(touchState,state,observedMask);
                if(inferred>0&&lastObservation!=null&&!lastObservation.blocked()&&!lastObservation.terminal()&&lastObservation.metric()!=null){
                    // No measured environment reward is attributed to an inferred human action.
                    trainAsync(store,new Pending(touchState,lastObservation,inferred,true,touchMask),null,state,false,observedMask,List.of());
                    inferredDemonstrations++;
                }
            }
        }
        resetTouchObservation();
        boolean automatic=canOperate();
        if(evaluation!=null){evaluation.frame(scored,automatic,state,NeuralPolicy.mask(allowed));if(evaluation.terminal(scored,automatic))saveEvaluation(pkg,goal);}
        else store.review.observe(scored,automatic,ExperiencePlanner.key(state,observedMask));
        if(obs.blocked())trainingRevision++;
        if(obs.blocked()||obs.terminal()||evaluation!=null||(!trusted&&obs.metric()!=null)){queuedHuman.clear();queuedHumanEvents.clear();}
        Pending observedHuman=pending!=null&&pending.human()?pending:null;
        if(evaluation==null&&pending!=null&&!pending.human()&&r!=null&&!obs.blocked()){
            if(pendingTiming>=0&&(obs.terminal()||pending.mask()==observedMask)&&SystemClock.elapsedRealtime()-pendingTimingAt<=2500)
                store.strategy.add(GestureTiming.key(pending.action(),pendingTiming),r);
            if(!obs.terminal()&&!strategy.matches(StrategyController.context(hint.genre(),goal,observedMask),observedMask))strategy.clear();
            StrategyController.Completed option=strategy.observe(pending.action(),r,obs.terminal());
            if(option!=null){
                store.strategy.add(option.context()+":"+option.option(),option.reward());
                if(transferEnabled&&option.option()!=StrategyController.ALL){
                    shared.add(option.context()+":"+option.option()+":"+pkg,option.reward());
                    getSharedPreferences("agent_common_v1",MODE_PRIVATE).edit().putString("returns",shared.encode()).apply();
                }
                store.save();
            }
        }else strategy.clear();
        pendingTiming=-1;
        if(evaluation==null&&pending!=null&&(r!=null||(pending.human()&&!obs.blocked()&&!obs.terminal()&&(trusted||obs.metric()==null)))){
            Pending sample=pending;
            int mask=NeuralPolicy.mask(allowed);
            if(r!=null)store.planner.observe(ExperiencePlanner.key(sample.state(),sample.mask()),sample.action(),r,
                ExperiencePlanner.key(state,mask),mask,obs.terminal());
            List<TemporalCredit.Return> returns;
            if(sample.human()){credit.clear();returns=List.of();}
            else returns=credit.add(new TemporalCredit.Step(sample.state(),sample.action(),r,state,obs.terminal(),mask),
                TemporalCredit.horizon(hint.genre()));
            trainAsync(store,sample,r,state,obs.terminal(),mask,returns);
        }else credit.clear();
        pending=null;
        if(evaluation==null&&!obs.blocked()&&!obs.terminal()&&(trusted||obs.metric()==null)){
            while(!queuedHumanEvents.isEmpty()){
                Pending demo=queuedHumanEvents.removeFirst();
                if(demo!=observedHuman)trainAsync(store,demo,null,state,obs.terminal(),NeuralPolicy.mask(allowed),List.of());
            }
        }
        if(evaluation==null&&obs.terminal()&&!obs.blocked()){
            EpisodeReview.Decision decision=store.review.terminal(scored,automatic,store.neural());
            if(decision.restore()){store.restoreCheckpoint();credit.clear();strategy.clear();}
            if(decision.restore()||decision.checkpoint())store.save();
        }
        if(evaluation==null&&trusted&&obs.metric()!=null&&!obs.terminal()&&!obs.blocked()&&obs.metric().value()>store.best){
            store.best=obs.metric().value();store.save();
        }
        lastAllowedMask=NeuralPolicy.mask(allowed);lastState=state;lastObservation=scored;lastObservationAt=SystemClock.elapsedRealtime();
        String metric=obs.metric()==null?"목표 미확인":!trusted?"목표값 재확인 중":obs.metric().name()+" "+obs.metric().value();
        if(trusted&&obs.metric()!=null&&!obs.blocked()&&!obs.terminal()){
            String name=obs.metric().name();
            metricFrames=name.equals(previousMetric)?Math.min(3,metricFrames+1):1;
            previousMetric=name;
        }else{metricFrames=0;previousMetric="";}
        // 1.0.14: diagnostics go to Session.detail (main screen); the board keeps fixed rows.
        Session.board.speedBase("화면 처리 "+frameMs+"ms",store.neural().updates(),store.human);
        Session.board.score("["+(obs.metric()==null?"스크린샷 OCR":obs.metric().name())+"] "+metric,trusted&&obs.metric()!=null?(int)Math.max(Integer.MIN_VALUE,Math.min(Integer.MAX_VALUE,obs.metric().value())):null);
        episodeScore(pkg,bounds,trusted&&obs.metric()!=null&&!obs.blocked()&&!obs.terminal()?(int)Math.max(Integer.MIN_VALUE+1,Math.min(Integer.MAX_VALUE,obs.metric().value())):null);
        String detail=metric+" / DQN 학습 "+store.neural().updates()+" / 사람 "+store.human+" / 복구 "+store.review.restores()+"\n장르 추정 "+hint.genre()+" / 추적 영역 "+trackedRegions+" / 방향패드 "+(pixelStable?"확인":"미확인")+" / 화면 조이스틱 "+(pixelStickReady?"승인":visualStickFrames>=3?"후보":"없음")+" / 계획 "+planSelections+" / 학습 "+trainingMs+"ms / 화면 처리 "+frameMs+"ms / 제스처 "+gestureCount+" / 취소 "+gestureCancelled+"\n의미 분석 "+(semantic==null?"기본":semantic.player()+"/"+semantic.hazard());
        detail+=" / 주기 "+pace.delay()+"ms / 전략 "+strategy.label();
        if(semantic!=null)detail+="\n"+SemanticTracks.view(semanticBinding,lastTracks,SystemClock.elapsedRealtime()).summary();
        detail+="\n사용자 지정 버튼 "+teaching.approvedCount()+" / 픽셀 지정 "+templates.count()+" / 시각 시범 후보 "+inferredDemonstrations;
        if(teaching.selected()!=0)detail+=" / "+ControlTeaching.label(teaching.selected())+" 버튼을 직접 누르세요";
        if(evaluation!=null)detail+="\n"+evaluation.summary();
        Session.detail=detail;
        Session.status(teaching.selected()!=0?"스크린샷 학습 · "+ControlTeaching.label(teaching.selected())+" 버튼을 직접 누르세요":evaluation!=null?"성과 검증 중":"스크린샷 학습 · 판단 중");
        if(!canOperate()||!valid(pkg,activeEpoch,window)||SystemClock.elapsedRealtime()-captureStarted>2400){
            strategy.clear();pendingTiming=-1;
            Session.status("사람 우선 / 관찰 중");return;
        }
        if(obs.terminal()&&!obs.blocked()){
            if(SystemClock.elapsedRealtime()-lastRestart>=4000&&(restart(pkg,window)||tryNavigation(pkg,window,bounds,text,iw,ih,safetyText,true))){
                lastRestart=SystemClock.elapsedRealtime();Session.status("새 라운드 시작");
            }else Session.status("결과 화면 / 재시작 버튼 대기");
            return;
        }
        if(!obs.blocked()&&!obs.terminal()&&!evaluationMode&&Session.pilot&&obs.metric()==null){processCanvas(pkg,window,bounds,view,observedText,safetyText,rawFlags,text,iw,ih,false);return;}
        if(obs.blocked()||!trusted||obs.metric()==null||metricFrames<2){
            strategy.clear();
            Session.status("안전 대기: 목표 또는 플레이 상태 미확인");
            return;
        }
        boolean any=false;for(int i=1;i<allowed.length;i++)any|=allowed[i];
        if(!any){strategy.clear();if(evaluation!=null)evaluation.interrupt();
            if(!evaluationMode&&Session.pilot)processCanvas(pkg,window,bounds,view,observedText,safetyText,rawFlags,text,iw,ih,false);
            else Session.status("버튼 없음 · 관찰 중");return;}
        if(canvasStore!=null)clearCanvas();
        int legal=NeuralPolicy.mask(allowed);
        int decisionMask=legal;
        if(evaluation==null&&hint.genre()!=SceneHints.Genre.UNKNOWN&&hint.genre()!=SceneHints.Genre.RACING&&teaching.approvedCount()==0&&templates.count()==0){
            String context=StrategyController.context(hint.genre(),goal,legal);
            decisionMask=strategy.select(context,pkg,legal,store.strategy,shared,transferEnabled);
        }else strategy.clear();
        int action;
        // Model-based planning for slow, well-observed tasks; DQN is always the fallback.
        ExperiencePlanner.Plan plan=null;
        boolean strategicScene=hint.genre()==SceneHints.Genre.IDLE||hint.genre()==SceneHints.Genre.SURVIVAL||
            (hint.genre()==SceneHints.Genre.UNKNOWN&&("stage".equals(goal)||"level".equals(goal)));
        if(evaluation==null&&strategicScene&&strategyRandom.nextDouble()>=.20)
            plan=store.planner.choose(ExperiencePlanner.key(state,legal),decisionMask,hint.genre()==SceneHints.Genre.SURVIVAL?3:ExperiencePlanner.MAX_DEPTH);
        if(evaluation!=null)action=evaluation.action(state,legal,store.neural());
        else if(plan!=null){action=plan.action();planSelections++;Session.status("경험 모델 계획 "+plan.depth()+"단계");}
        else action=store.neural().choose(state,decisionMask,true);
        if(action==QTable.WAIT){if(evaluation!=null)evaluation.action();else{store.review.action();pending=new Pending(state,obs,action,false,lastAllowedMask);}return;}
        AccessibilityNodeInfo fresh=activeRoot(pkg);
        AccessibilityNodeInfo target=fresh==null||action>=8?null:controls(fresh,pkg)[action];
        boolean performed=false;executedTiming=-1;
        if(CompoundAction.joystickDiagonal(action)){
            boolean pixel=!stickStable&&pixelStickReady;
            Rect joystickControl=stickStable?stick:pixel?visualStick:null;
            if(joystickControl!=null)performed=joystickGesture(pkg,window,activeEpoch,bounds,joystickControl,action,pixel);
        }else if(action>=8){
            performed=compound(pkg,window,activeEpoch,bounds,verified,stickStable?stick:null,action);
        }else if(valid(pkg,activeEpoch,window)&&canOperate()&&fresh!=null&&treeSafe(fresh,pkg)&&target!=null&&target.refresh()
            &&sameControl(nodes[action],target)
            &&target.isVisibleToUser()&&target.isEnabled()
            &&target.isClickable()&&actionOf(target)==action&&sameWindowBounds(fresh,bounds)&&safeNodeBounds(target,bounds,window)&&teachingTargetSafe(target,fresh,pkg,bounds,window)
            &&pkg.contentEquals(target.getPackageName()==null?"":target.getPackageName())){
            ownClickUntil=SystemClock.elapsedRealtime()+400;
            performed=target.performAction(AccessibilityNodeInfo.ACTION_CLICK);
        }else if(stickStable&&action>=1&&action<=4&&Session.pilot){
            performed=joystickGesture(pkg,window,activeEpoch,bounds,stick,action,false);
        }else if(stable&&points[action]!=null&&Session.pilot){
            // Reject coordinate fallback if the visible node tree has any blocked text.
            if(fresh!=null&&treeSafe(fresh,pkg))performed=gesture(pkg,window,activeEpoch,bounds,points[action]);
        }else if(pixelStable&&action>=1&&action<=4&&pixelPoints[action]!=null&&fresh!=null&&treeSafe(fresh,pkg)){
            performed=gesture(pkg,window,activeEpoch,bounds,pixelPoints[action]);
        }else if(pixelStickReady&&action>=1&&action<=4&&fresh!=null&&treeSafe(fresh,pkg)){
            performed=joystickGesture(pkg,window,activeEpoch,bounds,visualStick,action,true);
        }else if(taughtPoints[action]!=null&&fresh!=null&&treeSafe(fresh,pkg)&&SystemClock.elapsedRealtime()-lastPixelAt<=2400){
            performed=gesture(pkg,window,activeEpoch,bounds,taughtPoints[action]);
        }
        if(!performed){strategy.clear();if(evaluation!=null)evaluation.human();}
        if(performed){if(evaluation!=null)evaluation.action();else{store.review.action();pending=new Pending(state,obs,action,false,lastAllowedMask);pendingTiming=executedTiming;pendingTimingAt=SystemClock.elapsedRealtime();}Session.status("게임 조작 중");}
    }

    private boolean streamActive(){return ProjectionFeed.running&&ProjectionFeed.epoch==Session.epoch&&Session.pilot&&!evaluationMode;}
    private boolean fastEnabled(){
        var f=ProjectionFeed.latest;long now=SystemClock.elapsedRealtime();
        return streamActive()&&f!=null&&f.scope().epoch()==Session.epoch&&now>=f.at()&&now-f.at()<=1000;
    }
    private ProjectionFeed.Scope projectionScope(String pkg,int window,Rect b){
        android.graphics.Point size=new android.graphics.Point();
        var display=getSystemService(android.hardware.display.DisplayManager.class).getDisplay(Display.DEFAULT_DISPLAY);
        if(display==null)return null;display.getRealSize(size);
        // The learning view (if any) is part of the scope: the stream samples it as the policy grid.
        loadScoreProfile(pkg,b);
        var scope=new ProjectionFeed.Scope(pkg,Session.epoch,window,b.left,b.top,b.right,b.bottom,size.x,size.y,learningView);
        return scope.valid()?scope:null;
    }
    private static final String SAFETY_WAIT="안전 확인 대기";
    /** 1.0.18: the fixed 조작 row (why control is stopped); a new reason also becomes a recent event. */
    private void control(String key,String detail){gateReason=false;Session.board.control(key,detail,System.currentTimeMillis());}
    /** A reason found by a safety check; it stays shown (not replaced by the generic wait) until the next check. */
    private void gateStop(String key){control(key,null);gateReason=true;}
    private boolean gateReason;
    private void interruptFast(){
        fastRevision++;fastGate=null;fastPending=null;clearFastCredit();
        // Already-settled loss lessons are complete transitions; an interruption after the loss keeps them.
        fastQueue.removeIf(t->!t.lesson());
        fastHumanGate=null;fastHumanEnded=false;
        fastPreviousFine=null;fastInput=null;fastHumanBeforeInput=null;
        fastTracker.interruptEvidence();fastLastObservation=null;fastLastFrame=0;fastPrevVisual=null;fastHz=0;fastStatsAt=0;
    }
    private void clearFast(){
        interruptFast();fastQueue.clear();ProjectionFeed.clear();fastVision.clear();fastImitation.clear();
        if(fastStore!=null)fastStore.close();
        scoreAuto.clear();scoreDeath.clear();deathWatch.clear();fastScoreLabel="";deathDistance=Float.NaN;
        fastStore=null;fastKey="";fastGeometry="";fastCandidate="";fastStable=0;fastGoal="";
        fastGoals=new GoalSelector();fastTracker=new RewardModel.ProgressTracker();fastLastAction=0;fastActions=0;fastDemos=0;fastProbes=0;fastStatsAt=0;fastStatsActions=0;
    }
    private static boolean fastPlayAllowed(String text){
        // A lone Pause HUD label is not the same as a pause menu. Modal and commerce cues remain blocked.
        String safe=text==null?"":text.replaceAll("(?im)^\\s*(pause|일시정지)\\s*$","");
        if(safe.matches("(?is).*(\\b(paused|resume game|resume|quit game|exit game)\\b|일시정지됨|게임 재개|게임 종료).*"))return false;
        return EconomyGuard.rawAllowed(safe);
    }
    private FastMove fastPoint(Rect p,boolean raw,int duration){
        if(p==null)return null;return new FastMove(p.exactCenterX(),p.exactCenterY(),p.exactCenterX(),p.exactCenterY(),new Rect(p),null,duration,false,raw);
    }
    private FastMove fastCanvasMove(CanvasPolicy.Move m,Rect b){
        return new FastMove(b.left+m.x()*b.width(),b.top+m.y()*b.height(),b.left+m.endX()*b.width(),b.top+m.endY()*b.height(),
            canvasRegion(m,b),null,m.twice()?45:m.duration()==350?250:m.duration()==65?50:110,m.twice(),true);
    }
    private boolean fastClear(FastMove m,int window,Rect b){
        return m!=null&&b.contains(m.area())&&clearHitRegion(window,m.area())&&
            (m.second()==null||b.contains(m.second())&&clearHitRegion(window,m.second())&&!Rect.intersects(m.area(),m.second()));
    }
    private void refreshFastGate(String pkg,int window,Rect bounds,AccessibilityNodeInfo root,VisualEncoder.Frame visual,
            PixelTemplateControls.Frame pixels,PixelPad.Pad pad,PixelJoystick.Candidate ring,Text text,int iw,int ih,
            String observed,String safety,RewardModel.Observation flags){
        long now=SystemClock.elapsedRealtime();
        var scope=projectionScope(pkg,window,bounds);
        if(scope==null){interruptFast();gateStop("게임 창 범위 확인 중");return;}
        ProjectionFeed.request(scope);
        var projected=ProjectionFeed.fresh(scope,now);
        if(flags.terminal()){
            if(fastStore!=null){
                fastGoals.observe(observed);fastTracker.observe(fastLastObservation,flags);fastLastObservation=null;
                // Text loss already credited by a score/template rule moments ago is not counted twice.
                boolean duplicate=flags.lost()&&now-lastFastLossAt<3000;
                Double terminal=rewardSettings.observed(TapLearning.terminalReward(flags),flags);
                if(!duplicate&&flags.lost())creditFastLoss(captureStarted,"결과 화면 글자",terminal);
                else if(!duplicate)settleFast(captureStarted,terminal,true,true);
                else clearFastCredit();
                if(flags.lost()){lastFastLossAt=now;scoreDeath.disarm();}
                fastPending=null;fastGate=null;fastHumanGate=null;fastHumanBeforeInput=null;
            }
            if(canOperate()&&now-lastRestart>=4000&&(restart(pkg,window)||tryNavigation(pkg,window,bounds,text,iw,ih,safety,true)))lastRestart=now;
            gateStop("결과 화면");
            Session.status("고속 학습 · 결과 화면 확인");return;
        }
        if(!fastPlayAllowed(safety)||projected==null||!FastVision.comparable(visual,projected.visual())){
            interruptFast();
            gateStop(!fastPlayAllowed(safety)?"안전 문구 감지(결제/일시정지/종료 등)":projected==null?"화면 공유 프레임 없음":"화면 바뀜(비교 불가)");
            Session.status("고속 학습 · 화면 공유/안전 확인 중");return;
        }
        // Text and accessibility supplement, rather than gate, image-only gameplay.
        var nodes=controls(root,pkg);
        Rect[] named=coordinateControls(nodes,null,bounds);
        Rect[] labelled=visibleControls(text,iw,ih,bounds.width(),bounds.height(),bounds);
        for(int a=1;a<8;a++)if(named[a]==null)named[a]=labelled[a];
        if(pad!=null)for(int a=1;a<=4;a++)if(named[a]==null){
            var p=pad.point(a);int x=bounds.left+Math.round(p.x()*bounds.width()),y=bounds.top+Math.round(p.y()*bounds.height());
            named[a]=new Rect(x-4,y-4,x+4,y+4);
        }
        Rect stick=joystick(root,pkg,bounds);
        if(stick==null&&ring!=null){
            int x=bounds.left+Math.round(ring.x()*bounds.width()),y=bounds.top+Math.round(ring.y()*bounds.height());
            int rx=Math.round(ring.radiusX()*bounds.width()),ry=Math.round(ring.radiusY()*bounds.height());
            Rect candidate=new Rect(x-rx,y-ry,x+rx,y+ry);
            if(bounds.contains(candidate)&&clearHitRegion(window,candidate))stick=candidate;
        }
        int namedCount=0;for(int a=1;a<8;a++)if(named[a]!=null&&clearHitRegion(window,named[a]))namedCount++;
        SceneHints.Hint hint=SceneHints.infer(observed,visualLabelsAt>0&&now-visualLabelsAt<=10000?visualLabels:Map.of());
        if(hint.genre()==SceneHints.Genre.UNKNOWN&&semanticHint!=null&&now-semanticAt<=90000&&semanticHint.genre()!=SceneHints.Genre.UNKNOWN)
            hint=new SceneHints.Hint(semanticHint.genre(),.55f);
        boolean race=racingControls(nodes);
        boolean directional=race||stick!=null||pad!=null||namedCount>=3;
        FastMove[] moves=new FastMove[NeuralPolicy.ACTIONS];
        var icons=fastVision.observe(pixels);
        if(directional){
            for(int a=1;a<=7;a++)moves[a]=fastPoint(named[a],false,race?90:65);
            if(stick!=null)for(int a=1;a<NeuralPolicy.ACTIONS;a++){
                var d=CompoundAction.joystickDirection(a);if(d==null)continue;
                float norm=(float)Math.max(1,Math.hypot(d.x(),d.y()));
                float x=stick.exactCenterX(),y=stick.exactCenterY();
                if(moves[a]==null||CompoundAction.joystickDiagonal(a))
                    moves[a]=new FastMove(x,y,x+d.x()*stick.width()*.30f/norm,y+d.y()*stick.height()*.30f/norm,new Rect(stick),null,100,false,false);
            }
            if(race){
                for(int a:new int[]{CompoundAction.ACCEL_LEFT,CompoundAction.ACCEL_RIGHT}){
                    var pair=CompoundAction.pair(a);
                    Rect first=named[pair.first()],second=named[pair.second()];
                    if(first!=null&&second!=null&&nodes[pair.second()]!=null&&isSteering(nodes[pair.second()],pair.second()))
                        moves[a]=new FastMove(first.exactCenterX(),first.exactCenterY(),first.exactCenterX(),first.exactCenterY(),new Rect(first),new Rect(second),100,false,false);
                }
            }
            if(stick!=null&&named[NeuralPolicy.ATTACK]!=null)for(int a=CompoundAction.LEFT_ATTACK;a<=CompoundAction.BACK_ATTACK;a++){
                var pair=CompoundAction.pair(a);var mv=moves[pair.first()];
                if(mv!=null&&mv.area().equals(stick))moves[a]=new FastMove(mv.x(),mv.y(),mv.ex(),mv.ey(),mv.area(),new Rect(named[NeuralPolicy.ATTACK]),100,false,false);
            }
        }else{
            for(int a=1;a<CanvasPolicy.COUNT;a++){
                var move=CanvasPolicy.move(a);
                if(canvasHit(move,bounds,window,text,iw,ih,root))moves[a]=fastCanvasMove(move,bounds);
            }
            // Fixed left/middle/right slots accept both exposed game controls and stable visual icons.
            for(int a=1;a<=7;a++)if(named[a]!=null&&clearHitRegion(window,named[a])){
                int slot=Math.max(0,Math.min(2,(named[a].centerX()-bounds.left)*3/bounds.width()));
                if(moves[15+slot]==null)moves[15+slot]=fastPoint(named[a],false,65);
            }
            for(int i=0;i<3;i++)if(icons[i]!=null&&moves[15+i]==null){
                var icon=icons[i];var move=new CanvasPolicy.Move(icon.x(),icon.y(),icon.x(),icon.y(),65,false);
                if(canvasHit(move,bounds,window,text,iw,ih,root))moves[15+i]=fastCanvasMove(move,bounds);
            }
        }
        boolean marked=!markerActions.isEmpty();
        if(marked){
            // Marker-specific policy uses stable action IDs, not named-control indexes.
            moves=new FastMove[NeuralPolicy.ACTIONS];
            for(var action:markerActions)if(action.index()<moves.length&&markerHit(action.move(),bounds,window,text,iw,ih,root))
                moves[action.index()]=fastMarkerMove(action.move(),bounds);
        }
        int mask=1;StringBuilder geometry=new StringBuilder(marked?"markers":directional?"named":"canvas");
        for(int a=1;a<moves.length;a++){
            if(!fastClear(moves[a],window,bounds)||!fastRawClear(moves[a],root,bounds)||!playTextHit(moves[a],bounds,text,iw,ih)){moves[a]=null;continue;}
            mask|=1<<a;
            var m=moves[a];geometry.append(':').append(a).append('/').append(Math.round((m.x()-bounds.left)*32/bounds.width()))
                .append('/').append(Math.round((m.y()-bounds.top)*32/bounds.height())).append('/').append(Math.round((m.ex()-bounds.left)*32/bounds.width()))
                .append('/').append(Math.round((m.ey()-bounds.top)*32/bounds.height())).append('/').append(m.second()!=null);
        }
        String sig=geometry.toString();
        if(sig.equals(fastCandidate))fastStable=Math.min(3,fastStable+1);else{fastStable=1;fastCandidate=sig;}
        if(mask==1||fastStable<2){fastPending=null;clearFastCredit();gateStop("조작 후보 확인 중");Session.status("고속 학습 · 자동 조작 후보 확인");return;}
        StringBuilder iconsKey=new StringBuilder();
        if(!directional&&!marked)for(int i=15;i<=17;i++){var mv=moves[i];iconsKey.append(mv==null?"-":Math.round((mv.x()-bounds.left)*16/bounds.width())+":"+Math.round((mv.y()-bounds.top)*16/bounds.height())+":"+mv.raw()).append(";");}
        // 64x64 conv policy (1.0.9): new namespace and file storage; the old 16x16 "_v1" preferences are left untouched.
        String key=pkg+"_"+bounds.width()+"x"+bounds.height()+"_fast_"+(marked?"markers_"+markerLayout.identity():directional?"named":"canvas_"+Integer.toHexString(iconsKey.toString().hashCode()))+"_conv1"+LearningView.suffix(learningView);
        if(!key.equals(fastKey)){
            pending=null;canvasPending=null;tapPending=null;credit.clear();strategy.clear();queuedHuman.clear();queuedHumanEvents.clear();trainingRevision++;
            interruptFast();fastQueue.clear();fastImitation.clear();fastProbes=0;
            if(fastStore!=null)fastStore.close();
            var created=new FastModelStore(getFilesDir(),key,fastIo);
            created.experience=new ExperienceStore(created.dir(),created.extras);
            fastStore=created;fastKey=key;fastGeometry=sig;fastGoals=new GoalSelector();fastTracker=new RewardModel.ProgressTracker();fastGoal="";
            try{created.loadAsync(loaded->handler.post(()->{if(fastStore==created)created.install(loaded);}));}
            catch(java.util.concurrent.RejectedExecutionException ignored){}
        }else if(!sig.equals(fastGeometry)){
            interruptFast();fastImitation.clear();fastProbes=0;fastGeometry=sig;
        }
        var labelledObs=fastGoals.observe(observed);
        loadScoreProfile(pkg,bounds);
        var tokens=scoreTokens(text,iw,ih);
        // Region OCR of this frame when it ran for the same rectangle; else the full-frame words (strict).
        fastRegionResult=scoreRegion!=null&&frameRegionResult!=null&&scoreRegion.equals(frameRegionRect)?frameRegionResult:null;
        fastRegionMethod=fastRegionResult==null?null:frameRegionMethod;
        var regionReading=scoreRegion==null?null:fastRegionResult!=null?fastRegionResult.reading():ScoreRegion.read(tokens,scoreRegion);
        var auto=scoreRegion==null?scoreAuto.observe(tokens):null;
        var choice=ScorePriority.choose(scoreRegion,regionReading,labelledObs,fastGoals.selected(),auto);
        if(!fastGoal.equals(choice.key())){
            clearFastCredit();fastPending=null;fastGoal=choice.key();fastTracker=new RewardModel.ProgressTracker();fastLastObservation=null;scoreDeath.clear();
        }
        var obs=choice.observation();
        fastScoreLabel=scoreLabel(choice,auto,bounds);
        {var m=choice.observation().metric();
         Session.board.score(fastScoreLabel.startsWith("점수[")?fastScoreLabel.substring(2):fastScoreLabel,
             m==null?null:(int)Math.max(Integer.MIN_VALUE,Math.min(Integer.MAX_VALUE,m.value())));
         episodeScore(pkg,bounds,m==null||!fastTracker.metricTrusted()?null:(int)Math.max(Integer.MIN_VALUE+1,Math.min(Integer.MAX_VALUE,m.value())));}
        if(choice.reading()!=null&&fastStore.ready()&&scoreDeath.observe(choice.reading(),captureStarted,deathRegion==null)==ScoreResetDeath.Status.CONFIRMED){
            if(now-lastFastLossAt>=3000)creditFastLoss(scoreDeath.seen(),scoreDeath.zero()?"점수 0 리셋 ("+scoreDeath.lastPositive()+"→0)":"점수 사라짐 (마지막 "+scoreDeath.lastPositive()+")",rewardSettings.deathPenalty());
        }else{
            Double r=fastTracker.observe(fastLastObservation,obs);
            // 1.0.18: a trusted, unchanged score is a 0 reward (waiting was safe), not a dropped interval.
            if(r==null&&fastTracker.steady())r=0.0;
            r=rewardSettings.observed(r,obs);
            boolean known=!RewardModel.metrics(observed).isEmpty()||choice.source()!=ScorePriority.Source.NONE;
            fastLastObservation=fastTracker.metricTrusted()?obs:null;
            settleFast(captureStarted,r,known,false);
            if(fastTracker.metricTrusted()&&obs.metric()!=null&&obs.metric().value()>fastStore.best)fastStore.best=obs.metric().value();
        }
        fastGate=new FastGate(scope,new Rect(bounds),moves,mask,captureStarted,projected.visual(),hint,key);lastGateAt=captureStarted;
        fastMode=marked?"지정 마커":directional?"버튼/조이스틱":"화면/아이콘";
        Session.board.speedFast(String.format(Locale.ROOT,"%.1fHz",fastHz),fastStore.policy.updates(),fastDemos);
        Session.status(fastStore.ready()?"고속 조작 중 · "+fastMode:"고속 · 모델 불러오는 중");
    }
    /**
     * Loss (registered death region, score reset or result text) whose death screen was first seen at
     * seen: 1.0.14 estimates the real death moment (DeathTiming) and puts the penalty on the actions
     * just before it (FastCredit.death).
     */
    private void creditFastLoss(long seen,String evidence,Double penalty){
        digitSequence.reset(); // the next round's score flow starts again at 0
        fastTracker.observe(fastLastObservation,new RewardModel.Observation(null,true,false,false));fastLastObservation=null;
        long nowMs=SystemClock.elapsedRealtime();
        if(seen<=0||seen>nowMs)seen=nowMs;
        var estimate=deathTiming.estimate(seen);
        double p=penalty==null?rewardSettings.deathPenalty():penalty;
        for(var sample:fastCredit.death(estimate.deathAt(),seen,p))enqueueSample(sample);
        fastPending=null;scoreDeath.disarm();
        lastFastLossAt=nowMs;fastLosses++;
        long wall=System.currentTimeMillis();
        Session.board.loss(wall,evidence+String.format(Locale.ROOT," · 추정 사망 %.2fs 전",estimate.delay()/1000.0));
        episodeEnd(evidence);
        Session.board.reward(p,wall);
        saveDeathTiming();
    }
    private String deathEvidence(){
        if(deathRegion==null||!Float.isFinite(deathDistance))return "-";
        return String.format(Locale.ROOT,"%.2f (기준 %.2f, %s)",deathDistance,deathRegion.threshold(),DeathRegion.sourceLabel(deathRegion.source()));
    }
    private void loadDeathTiming(String pkg){
        if(pkg.equals(deathTimingPkg))return;
        deathTimingPkg=pkg;
        deathTiming=DeathTiming.decode(getSharedPreferences("death_timing_v1",MODE_PRIVATE).getString(pkg,null));
    }
    private void saveDeathTiming(){
        if(deathTimingPkg.isEmpty())return;
        getSharedPreferences("death_timing_v1",MODE_PRIVATE).edit().putString(deathTimingPkg,deathTiming.encode()).apply();
    }
    /** Overlay buttons: -0.1s / +0.1s from the current value, or back to automatic. */
    private void adjustDeathDelay(long deltaMs){
        if(deathTimingPkg.isEmpty())return;
        long base=deathTiming.manual()>=0?deathTiming.manual():Math.max(0,deathTiming.learned());
        if(deltaMs==0)deathTiming.manual(-1);
        else deathTiming.manual(Math.max(0,Math.min(DeathTiming.MAX_DELAY,(base/100)*100+deltaMs)));
        saveDeathTiming();
        Session.board.event(deathTiming.manual()<0?"죽음 연출 시간: 자동":String.format(Locale.ROOT,"죽음 연출 시간: 수동 %.1fs",deathTiming.manual()/1000.0),System.currentTimeMillis());
        refreshBoard();
    }
    /** Flushes settled (held) samples to training, then drops unsettled steps. */
    private void clearFastCredit(){
        for(var sample:fastCredit.drain())enqueueSample(sample);
        fastCredit.clear();
    }
    private void enqueueSample(FastCredit.Sample sample){
        var step=sample.step();
        // FastCredit holds only AI actions (human demonstrations go in as reward-less FastTrain).
        // 1.0.21: wait reward on WAIT steps; in marker mode the button's per-direction reward.
        double reward=rewardSettings.step(sample.reward(),step.action(),false,fastKey.contains("_fast_markers_")?markerLayout:null);
        if(step.state()!=null&&step.next()!=null)
            enqueueFast(new FastTrain(step.state(),step.action(),step.mask(),step.next(),step.nextMask(),reward,sample.terminal(),sample.discount()));
    }
    private static List<ScoreRegion.Token> scoreTokens(Text text,int iw,int ih){
        var out=new ArrayList<ScoreRegion.Token>();
        if(text==null||iw<=0||ih<=0)return out;
        for(Text.TextBlock block:text.getTextBlocks())for(Text.Line line:block.getLines())for(Text.Element el:line.getElements()){
            Rect r=el.getBoundingBox();
            if(r==null||r.isEmpty())continue;
            out.add(new ScoreRegion.Token(el.getText(),line.getText(),r.left/(float)iw,r.top/(float)ih,r.right/(float)iw,r.bottom/(float)ih));
            if(out.size()>=200)return out;
        }
        return out;
    }
    private static List<ScoreRegion.Token> regionTokens(Text text,ScoreRegion.Crop c,int w,int h){
        var out=new ArrayList<ScoreRegion.Token>();
        if(text==null||c==null)return out;
        for(Text.TextBlock block:text.getTextBlocks())for(Text.Line line:block.getLines())for(Text.Element el:line.getElements()){
            Rect r=el.getBoundingBox();
            if(r==null||r.isEmpty())continue;
            out.add(c.token(el.getText(),line.getText(),r.left,r.top,r.right,r.bottom,w,h));
            if(out.size()>=60)return out;
        }
        return out;
    }
    /** Cropped, upscaled, grayscale contrast-stretched copy of the score region. The caller recycles it. */
    private static Bitmap regionImage(Bitmap src,ScoreRegion.Crop c){
        Bitmap cut=null,scaled=null;
        try{
            cut=Bitmap.createBitmap(src,c.x(),c.y(),c.w(),c.h());
            scaled=Bitmap.createScaledBitmap(cut,c.outW(),c.outH(),true);
            int w=scaled.getWidth(),h=scaled.getHeight();int[] px=new int[w*h];
            scaled.getPixels(px,0,w,0,0,w,h);
            ScoreRegion.enhance(px);
            return Bitmap.createBitmap(px,w,h,Bitmap.Config.ARGB_8888);
        }finally{
            if(scaled!=null&&scaled!=src&&scaled!=cut)scaled.recycle();
            if(cut!=null&&cut!=src)cut.recycle();
        }
    }
    private static final ScoreRegion.Rect WHOLE=new ScoreRegion.Rect(0,0,1,1);
    private static String methodName(PixelDigits.Method m){
        return switch(m){case OCR->"OCR";case TEMPLATE->"템플릿";case INFERRED->"순서 추론";case BOTH->"OCR+템플릿";case NONE->"";};
    }
    /** Background removal (1.0.16) of the unscaled region crop. */
    private static PixelDigits.Segmentation segmentRegion(Bitmap src,ScoreRegion.Crop c,ScoreRegion.Rect region){
        int[] px=new int[c.w()*c.h()];
        src.getPixels(px,0,c.w(),c.x(),c.y(),c.w(),c.h());
        int[] in=c.inner(region,src.getWidth(),src.getHeight());
        return PixelDigits.segment(px,c.w(),c.h(),in[0],in[1],in[2],in[3]);
    }
    private static Bitmap toBitmap(PixelDigits.Image img){return Bitmap.createBitmap(img.argb(),img.w(),img.h(),Bitmap.Config.ARGB_8888);}
    /** Adds labelled glyphs to this game's templates and stores them; returns the learn result. */
    private PixelDigits.Templates.Learned learnDigits(PixelDigits.Segmentation seg,String digits,boolean user){
        var learned=digitTemplates.learn(seg,digits,user);
        if(learned.added()>0&&!storeDigits(user))return new PixelDigits.Templates.Learned(0,0,"저장소 오류");
        return learned;
    }
    /** Writes this game's confirmed digit templates (commit=true waits for the disk write). */
    private boolean storeDigits(boolean commit){
        if(scoreProfileKey==null||scoreProfileKey.isEmpty())return false;
        var e=getSharedPreferences("score_digits_v1",MODE_PRIVATE).edit().putString(scoreProfileKey,digitTemplates.encode());
        if(commit)return e.commit();
        e.apply();return true;
    }
    private String scoreLabel(ScorePriority.Choice c,ScoreAutoDetector.Result auto,Rect b){
        var m=c.observation().metric();String value=m==null?"-":String.valueOf(m.value());
        return switch(c.source()){
            case REGION -> "점수[지정 영역"+(fastRegionMethod==null||fastRegionMethod==PixelDigits.Method.NONE?"":"·"+methodName(fastRegionMethod))+"] "
                +(fastRegionResult!=null?ScoreRegion.describe(fastRegionResult):value)
                +(digitTemplates.empty()&&digitSequence.pendingCount()==0?"":" · 숫자 "+digitTemplates.summary()+(digitSequence.pendingCount()>0?" 임시 "+digitSequence.summary():""));
            case LABEL -> "점수["+c.key().substring(6)+"] "+value;
            case AUTO -> String.format(Locale.ROOT,"점수[자동 %d%%,%d%%] %s · 다르면 점수 지정",Math.round(auto.x()*100),Math.round(auto.y()*100),value);
            default -> "점수 없음 · 죽음 영역/결과 글자로만 판단 · "+(auto==null?"":auto.reason()+" · ")+"점수 지정 가능";
        };
    }
    private void loadScoreProfile(String pkg,Rect b){
        String key=markerProfile(pkg,b);
        if(key.equals(scoreProfileKey))return;
        scoreProfileKey=key;
        rewardSettings=RewardSettings.decode(getSharedPreferences(REWARD_PREFS,MODE_PRIVATE).getString(key,null));
        scoreRegion=ScoreRegion.Rect.decode(getSharedPreferences("score_region_v1",MODE_PRIVATE).getString(key,null));
        digitTemplates=PixelDigits.Templates.decode(getSharedPreferences("score_digits_v1",MODE_PRIVATE).getString(key,null));
        loadDeathTiming(pkg);deathTiming.clearRecent();
        deathRegion=DeathRegion.load(deathFile(key));deathDistance=Float.NaN;
        // 1.0.15: each game (package + window size) has its own learning view; none = whole window.
        var viewPrefs=getSharedPreferences("learn_view_v1",MODE_PRIVATE);
        var view=LearningView.forGame(k->viewPrefs.getString(k,null),pkg,b.width(),b.height());
        if(!java.util.Objects.equals(view,learningView))applyLearningView(view);
        scoreAuto.clear();scoreDeath.clear();deathWatch.clear();playGrids.clear();playShots.clear();
        digitSequence.clear();
    }
    private java.io.File deathFile(String profile){
        return new java.io.File(new java.io.File(getFilesDir(),"death_region_v1"),profile.replaceAll("[^A-Za-z0-9._-]","_")+".bin");
    }
    /** " · 죽음 영역 등록됨[고속] · 현재 불일치 0.31" for the overlay status line. */
    private String deathLabel(){
        if(deathRegion==null)return "";
        return " · 죽음 영역 등록됨["+DeathRegion.sourceLabel(deathRegion.source())+"] · 현재 "+DeathRegion.judge(deathRegion,deathDistance);
    }
    /** A screenshot-sourced death judgement (small regions); stream-grid regions are judged in fastTick. */
    private void observeShotDeath(float distance,long at){
        if(deathRegion==null||deathRegion.source()!=DeathRegion.Source.SHOT||!Float.isFinite(distance))return;
        deathDistance=distance;
        var status=deathWatch.observe(deathRegion.matches(distance),at,DeathRegion.SHOT_GAP);
        if(status==DeathRegion.Watch.Status.CONFIRMED){
            if(SystemClock.elapsedRealtime()-lastFastLossAt>=3000)creditFastLoss(deathWatch.seen(),"죽음 영역 일치 "+deathEvidence(),rewardSettings.deathPenalty());else clearFastCredit();
            scoreDeath.disarm();
        }
    }
    private void resetScoreState(){
        digitSequence.clear();
        scoreAuto.clear();scoreDeath.clear();deathWatch.clear();fastGoal="";fastTracker=new RewardModel.ProgressTracker();
        fastLastObservation=null;clearFastCredit();fastPending=null;
    }
    private void settleFast(long at,Double reward,boolean known,boolean terminal){
        if(reward!=null){Session.board.reward(reward,System.currentTimeMillis());if(reward>0&&!terminal)deathTiming.scoreUp(at);}
        for(var sample:fastCredit.settle(at,reward,known,terminal))enqueueSample(sample);
    }
    private void enqueueFast(FastTrain sample){
        if(fastStore==null||!fastStore.ready()||fastLearner.isShutdown()||Session.paused||sample.state()==null||sample.next()==null)return;
        if(fastQueue.size()>=96)fastQueue.removeFirst();
        fastQueue.addLast(sample);runFastTraining();
    }
    private void runFastTraining(){
        if(fastTraining||fastQueue.isEmpty()||fastStore==null||!fastStore.ready()||fastLearner.isShutdown()||Session.paused)return;
        FastModelStore destination=fastStore;ConvPolicy source=destination.policy,copy=source.copyForTraining(System.nanoTime());
        long revision=fastRevision,epoch=Session.epoch;
        // 1.0.23 app-wide batch setting, halved (min 4) while MODERATE or hotter; applies from this update on.
        int chosen=TrainingBatch.load(TrainingBatch.of(getSharedPreferences("agent_settings_v3",MODE_PRIVATE)));
        int used=TrainingBatch.effective(chosen,thermalNow);
        String change=TrainingBatch.event(fastBatchUsed,used);
        if(change!=null)Session.board.event(change,System.currentTimeMillis());
        fastBatchUsed=used;copy.batch(used);
        Session.board.batchFast(TrainingBatch.label(chosen,used,source.lastUpdateMs()));
        var batch=new java.util.ArrayList<FastTrain>();
        while(batch.size()<12&&!fastQueue.isEmpty())batch.add(fastQueue.removeFirst());
        fastTraining=true;
        try{fastLearner.execute(()->{
            int demos=0;boolean ok=false;
            try{
                for(var item:batch){
                    if(item.reward()==null){if(copy.learnDemonstration(item.state(),item.action(),item.mask()))demos++;}
                    else copy.learnDiscounted(item.state(),item.action(),item.reward(),item.next(),item.terminal(),item.nextMask(),item.discount());
                }ok=true;
            }catch(RuntimeException failure){android.util.Log.w("GameAIAgent","Fast learner failed",failure);}
            final boolean accepted=ok;final int count=demos;
            handler.post(()->{
                fastTraining=false;
                boolean lessons=batch.stream().allMatch(FastTrain::lesson);
                if(accepted)Session.board.batchFast(TrainingBatch.label(chosen,used,copy.lastUpdateMs()));
                if(accepted&&!Session.paused&&Session.epoch==epoch&&(fastRevision==revision||lessons)&&fastStore==destination&&destination.policy==source){
                    destination.policy=copy;destination.human+=count;fastDemos+=count;
                    // 1.0.8 save cadence: every 10 updates, round end, human demonstrations (plus pause/window change).
                    if(copy.updates()/10!=source.updates()/10||count>0||batch.stream().anyMatch(FastTrain::terminal))destination.save();
                }
                runFastTraining();
            });
        });}catch(java.util.concurrent.RejectedExecutionException ignored){fastTraining=false;}
    }
    private FastMove fastMarkerMove(CanvasPolicy.Move m,Rect b){
        // Explicit marker positions can target exposed icon buttons; fresh safety checks still apply.
        return new FastMove(b.left+m.x()*b.width(),b.top+m.y()*b.height(),b.left+m.endX()*b.width(),b.top+m.endY()*b.height(),canvasRegion(m,b),null,m.duration(),m.twice(),false,m.gap());
    }
    private boolean playTextHit(FastMove move,Rect bounds,Text text,int iw,int ih){
        for(Text.TextBlock block:text.getTextBlocks())for(Text.Line line:block.getLines()){
            if(!EconomyGuard.restrictedTarget(line.getText()))continue;
            Rect r=screenRect(line.getBoundingBox(),bounds,iw,ih);
            if(r!=null&&(Rect.intersects(r,move.area())||move.second()!=null&&Rect.intersects(r,move.second())))return false;
        }return true;
    }
    private boolean fastRawClear(FastMove move,AccessibilityNodeInfo root,Rect bounds){
        if(move==null)return false;
        ArrayDeque<AccessibilityNodeInfo> q=new ArrayDeque<>();q.add(root);int count=0;
        while(!q.isEmpty()&&count++<100){
            var n=q.removeFirst();
            if(n.isVisibleToUser()){
                Rect r=new Rect();n.getBoundsInScreen(r);
                boolean intersects=Rect.intersects(r,move.area())||move.second()!=null&&Rect.intersects(r,move.second());
                boolean whole=r.width()>=bounds.width()*.9&&r.height()>=bounds.height()*.9;
                if(intersects&&!whole&&(EconomyGuard.restrictedTarget(labelOf(n))||EconomyGuard.monetizedId(n.getViewIdResourceName())))return false;
                if(intersects&&move.raw()&&n.isClickable()&&!(whole&&unlabelled(n)))return false;
            }
            if(q.size()+n.getChildCount()>100)return false;
            for(int i=0;i<n.getChildCount();i++){var child=n.getChild(i);if(child!=null)q.add(child);}
        }return q.isEmpty();
    }
    private boolean dispatchFast(FastMove move){
        Path path=new Path();path.moveTo(move.x(),move.y());
        if(move.x()!=move.ex()||move.y()!=move.ey())path.lineTo(move.ex(),move.ey());
        var builder=new GestureDescription.Builder().addStroke(new GestureDescription.StrokeDescription(path,0,move.duration()));
        long duration=move.totalDuration();
        if(move.twice()){Path second=new Path();second.moveTo(move.x(),move.y());builder.addStroke(new GestureDescription.StrokeDescription(second,move.duration()+move.gap(),move.duration()));}
        if(move.second()!=null){Path second=new Path();second.moveTo(move.second().exactCenterX(),move.second().exactCenterY());builder.addStroke(new GestureDescription.StrokeDescription(second,0,move.duration()));}
        return submitGesture(builder.build(),duration);
    }
    private void fastTick(){
        if(resetBusy){ProjectionFeed.clear();if(fastGate!=null||fastPending!=null)interruptFast();return;}
        if(!streamActive()||editorOpen()||pixelPicker!=null||Session.target.isEmpty()){
            if(!Session.target.isEmpty()&&(editorOpen()||pixelPicker!=null))control("편집 화면 열림",null);
            ProjectionFeed.clear();if(fastGate!=null||fastPending!=null)interruptFast();return;
        }
        String pkg=Session.target;var root=activeRoot(pkg);
        if(root==null||activeEpoch!=Session.epoch){control("게임 창 접근 대기",null);ProjectionFeed.clear();if(fastGate!=null||fastPending!=null)interruptFast();return;}
        Rect bounds=new Rect();root.getBoundsInScreen(bounds);int window=root.getWindowId();
        // Grid follows window moves/resizes within a frame (frames under stale lines are marked dirty).
        if(gridWanted&&grid!=null&&grid.shown()&&!bounds.equals(grid.bounds()))updateGrid(root);
        var scope=projectionScope(pkg,window,bounds);
        if(scope==null){ProjectionFeed.clear();return;}
        // 1.0.17: while paused the stream keeps the latest frame (death editor, grid) but nothing below runs:
        // no gesture, learning, reward or death judgment. Recorded play frames (playGrids/playShots) are kept.
        if(!PauseRules.fastJudgeAllowed(Session.paused,editorOpen(),pixelPicker!=null)){
            control(Session.paused?(menuHold.open()?"메뉴 열림":"일시정지"):"편집 화면 열림",null);
            if(fastGate!=null||fastPending!=null)interruptFast();
            var p=getSystemService(PowerManager.class);
            if(p==null||!p.isInteractive()||p.getCurrentThermalStatus()>=PowerManager.THERMAL_STATUS_SEVERE){ProjectionFeed.clear();return;}
            ProjectionFeed.request(scope);return;
        }
        ProjectionFeed.request(scope);
        long now=SystemClock.elapsedRealtime();var gate=fastGate;
        if(fastStore==null||!fastStore.ready()){control("모델 준비 중",null);return;}
        if(gate==null){
            // A specific reason set by the screenshot path stays; the generic one shows how old the last check is.
            if(!gateReason)control(SAFETY_WAIT,FastGateRule.waiting(lastGateAt==0?-1:now-lastGateAt));
            return;
        }
        if(!gate.scope().equals(scope)||!sameWindowBounds(root,gate.bounds())){interruptFast();control("게임 창 바뀜",null);return;}
        var power=getSystemService(PowerManager.class);
        if(power==null||!power.isInteractive()||power.getCurrentThermalStatus()>=PowerManager.THERMAL_STATUS_SEVERE){
            interruptFast();ProjectionFeed.clear();
            control("발열/화면 꺼짐",power==null?null:OwnOverlays.holdReason(power.isInteractive(),power.getCurrentThermalStatus()));return;
        }
        var frame=ProjectionFeed.fresh(scope,now);
        // 1.0.18: past BASE the gate lives on (up to EXTENDED) only while fresh stream frames keep coming (scene: FastGateRule.scene).
        var verdict=FastGateRule.judge(now-gate.capturedAt(),frame!=null);
        if(verdict!=FastGateRule.Verdict.LIVE){interruptFast();control(SAFETY_WAIT,FastGateRule.waiting(now-gate.capturedAt()));return;}
        if(frame==null||frame.at()<=fastLastFrame)return;
        // A registered death region may look nothing like the last OCR reference, so check it first.
        boolean wasDead=deathWatch.dead();
        DeathRegion.Watch.Status death;
        // 1.0.14: a frame the grid overlay may have touched is never judged or learned from.
        // 1.0.19: also while our floating button / menu / log window just moved, appeared or disappeared.
        boolean dirty=frameDirty(frame);fastInputDirty=dirty;
        if(deathRegion==null)death=deathWatch.observe(null,frame.at(),DeathRegion.GRID_GAP);
        else if(dirty)death=deathWatch.current();
        else if(deathRegion.source()==DeathRegion.Source.GRID&&frame.fine()!=null){
            deathDistance=deathRegion.gridDistance(frame.fine());
            death=deathWatch.observe(deathRegion.matches(deathDistance),frame.at(),DeathRegion.GRID_GAP);
        }else death=deathWatch.current(); // small region: judged on screenshots (observeShotDeath)
        // 1.0.18: past BASE the scene may scroll; only a frame-to-frame jump or a blank frame stops control.
        var scene=FastGateRule.scene(now-gate.capturedAt(),gate.reference(),fastPrevVisual,frame.visual());
        boolean comparable=scene==FastGateRule.Scene.OK;
        boolean dying=death==DeathRegion.Watch.Status.PENDING||death==DeathRegion.Watch.Status.CONFIRMED;
        if(!comparable&&!dying){interruptFast();gateStop(FastGateRule.reason(scene));return;}
        fastLastFrame=frame.at();if(comparable)fastPrevVisual=frame.visual();
        if(frame.view()==null)return;
        // Policy input: the learning view (or whole window) as 64x64; the status-bar strip is blanked only at the window top.
        var fine=FineEncoder.frame(frame.view(),LearningView.blankRows(gate.scope().view()));
        FineEncoder.Input input=FineEncoder.input(fine,fastPreviousFine,gate.hint());fastPreviousFine=fine;fastInput=input;
        if(fastHumanBeforeInput!=null&&now-fastHumanAt>1600){fastHumanBeforeInput=null;fastHumanGate=null;fastHumanEnded=false;}
        if(fastHumanEnded&&fastHumanBeforeInput!=null&&fastHumanGate!=null&&fastHumanGate.key().equals(gate.key())&&
            fastHumanGate.scope().equals(scope)&&now-fastHumanAt<=1600&&frame.at()>fastHumanAt){
            int inferred=fastImitation.infer(fastHumanBeforeInput,input,fastHumanGate.mask());
            if(inferred>0&&!wasDead&&!dirty)enqueueFast(new FastTrain(fastHumanBeforeInput,inferred,fastHumanGate.mask(),input,gate.mask(),null,false,.98f));
            fastHumanBeforeInput=null;fastHumanGate=null;fastHumanEnded=false;
        }
        if(fastPending!=null&&!gestureActive&&frame.at()>=Math.max(fastPending.after(),gestureCompletedAt)){
            var p=fastPending;fastPending=null;
            // Actions taken on a confirmed death screen are not learning samples.
            if(!wasDead&&!dirty&&!p.dirty()){
                var step=new FastCredit.Step(p.input(),p.action(),p.mask(),input,gate.mask(),frame.at());
                fastCredit.add(step);fastImitation.observe(step);
                deathTiming.step(frame.at(),DeathTiming.change(p.input().current(),input.current()));
            }
        }
        if(death==DeathRegion.Watch.Status.CONFIRMED){
            // Text-free loss: the registered death screen on successive frames.
            if(now-lastFastLossAt>=3000)creditFastLoss(deathWatch.seen(),"죽음 영역 일치 "+deathEvidence(),rewardSettings.deathPenalty());else clearFastCredit();
            scoreDeath.disarm();
        }
        // Bookkeeping only: never act on a frame that does not match the safety-checked gate scene.
        if(!comparable)return;
        for(var sample:fastCredit.release(frame.at()))enqueueSample(sample);
        if(death==DeathRegion.Watch.Status.NORMAL&&!dirty&&frame.fine()!=null&&recordPlayGrid(frame.at(),frame.fine())){
            if(playGrids.size()>=DeathRegion.HISTORY_GRIDS)playGrids.removeFirst();
            playGrids.addLast(new PlayGrid(frame.at(),frame.fine().clone()));
        }
        if(gestureActive||fastPending!=null)return;
        if(!canOperate()){
            if(ownership.demo())control("시연 모드",TouchWatch.demoLabel(fastDemos));
            else if(!ownership.ready(now))control("사람 조작 감지",TouchWatch.label(ownership.humanAt(),now));
            else if(!Session.pilot)control("자동 조작 꺼짐",null);
            return;
        }
        long interval=power.getCurrentThermalStatus()>=PowerManager.THERMAL_STATUS_MODERATE?180:
            gate.hint().genre()==SceneHints.Genre.IDLE?120:80;
        if(now-fastLastAction<interval)return;
        String live=screenText(root,pkg,"");
        if(live==null||!fastPlayAllowed(live)||!treeSafe(root,pkg)){interruptFast();gateStop("안전 문구 감지(결제/일시정지/종료 등)");return;}
        int mask=gate.mask(),action=-1;
        // Validate only the selected action (and retry another if its hit region changed).
        for(int tries=0;tries<3;tries++){
            action=-1;
            for(int a=1;a<NeuralPolicy.ACTIONS;a++)if((mask&(1<<a))!=0&&(fastProbes&(1<<a))==0){action=a;break;}
            if(action<0)action=fastStore.policy.choose(input,mask,true);
            if(action==0||fastClear(gate.moves()[action],window,bounds)&&fastRawClear(gate.moves()[action],root,bounds))break;
            mask&=~(1<<action);action=-1;
        }
        if(action<0||mask==1||action!=0&&!dispatchFast(gate.moves()[action]))return;
        fastProbes|=1<<action;fastLastAction=now;fastActions++;control(StatusBoard.RUNNING,null);
        long duration=action==0?interval:gate.moves()[action].totalDuration();
        fastPending=new FastPending(input,action,mask,now+duration,dirty);
        if(fastStatsAt==0){fastStatsAt=now;fastStatsActions=fastActions;}
        if(now-fastStatsAt>=1000){
            fastHz=(fastActions-fastStatsActions)*1000.0/(now-fastStatsAt);
            Session.board.speedFast(String.format(Locale.ROOT,"%.1fHz",fastHz),fastStore.policy.updates(),fastDemos);
            Session.status(deathWatch.dead()?"고속 · 죽음 화면 (재시작 대기)":"고속 조작 중 · "+fastMode);
            fastStatsAt=now;fastStatsActions=fastActions;
        }
    }
    private void fastHumanEvent(AccessibilityEvent e,long now){
        int type=e.getEventType();boolean target=e.getPackageName()!=null&&Session.target.contentEquals(e.getPackageName());
        if(now<=ownClickUntil||gestureActive)return;
        var gate=fastGate;
        if(type==AccessibilityEvent.TYPE_TOUCH_INTERACTION_START){
            ownership.human(now);fastPending=null;clearFastCredit();fastQueue.removeIf(t->!t.lesson());fastRevision++;
            fastHumanBeforeInput=target&&gate!=null&&e.getWindowId()==gate.scope().window()&&fastInput!=null?fastInput:null;
            fastHumanGate=fastHumanBeforeInput==null?null:gate;fastHumanAt=now;fastHumanEnded=false;
            return;
        }
        if(type==AccessibilityEvent.TYPE_TOUCH_INTERACTION_END){
            ownership.human(now);
            if(target&&fastHumanGate!=null&&e.getWindowId()==fastHumanGate.scope().window()&&now-fastHumanAt<=1200){fastHumanEnded=true;fastHumanAt=now;}
            else{fastHumanBeforeInput=null;fastHumanGate=null;fastHumanEnded=false;}
            return;
        }
        if(!target||gate==null||e.getWindowId()!=gate.scope().window()||fastInput==null||now-gate.capturedAt()>FastGateRule.EXTENDED)return;
        FineEncoder.Input before=fastHumanBeforeInput!=null&&fastHumanGate!=null&&fastHumanGate.scope().equals(gate.scope())?fastHumanBeforeInput:fastInput;
        ownership.human(now);fastPending=null;clearFastCredit();fastHumanEnded=false;fastHumanBeforeInput=null;fastHumanGate=null;
        var source=e.getSource();
        if(source==null||!source.isVisibleToUser()||source.getPackageName()==null||!Session.target.contentEquals(source.getPackageName()))return;
        String label=labelOf(source);
        if(EconomyGuard.restrictedTarget(label))return;
        Rect hit=new Rect();source.getBoundsInScreen(hit);
        if(hit.isEmpty()||hit.width()>=gate.bounds().width()*.5||hit.height()>=gate.bounds().height()*.5||
            !gate.bounds().contains(hit)||!clearHitRegion(e.getWindowId(),hit))return;
        int matched=-1;
        for(int a=1;a<gate.moves().length;a++){
            var mv=gate.moves()[a];
            if(mv!=null&&!mv.raw()&&mv.second()==null&&!mv.twice()&&mv.x()==mv.ex()&&mv.y()==mv.ey()&&hit.contains((int)mv.x(),(int)mv.y())){
                if(matched!=-1)return;matched=a;
            }
        }
        if(matched>0&&!deathWatch.dead()&&!fastInputDirty)enqueueFast(new FastTrain(before,matched,gate.mask(),fastInput,gate.mask(),null,false,.98f));
    }
    private void clearCanvas(){
        canvasPending=null;canvas.clear();canvasKey="";canvasGoals=new GoalSelector();canvasTracker=new RewardModel.ProgressTracker();canvasGoal="";
        if(canvasStore!=null)canvasStore.save();canvasStore=null;
        economySignature="";navigationSignature="";
    }
    private static String screenText(AccessibilityNodeInfo root,String pkg,String ocrText){
        if(root==null)return null;
        StringBuilder b=new StringBuilder(ocrText==null?"":ocrText);
        ArrayDeque<AccessibilityNodeInfo> q=new ArrayDeque<>();q.add(root);int count=0;
        while(!q.isEmpty()&&count++<100){
            var n=q.removeFirst();
            if(n.isVisibleToUser()){
                if(n.getPackageName()==null||!pkg.contentEquals(n.getPackageName()))return null;
                if(n.getText()!=null)b.append('\n').append(n.getText());
                if(n.getContentDescription()!=null)b.append('\n').append(n.getContentDescription());
                String id=n.getViewIdResourceName();
                if(EconomyGuard.monetizedId(id))b.append('\n').append(id.toLowerCase(Locale.ROOT).matches(".*(?:watch_ad|rewarded_ad).*")?"Watch ad":"Real money");
            }
            if(n.getChildCount()+q.size()>100||b.length()>20000)return null;
            for(int i=0;i<n.getChildCount();i++){var c=n.getChild(i);if(c!=null)q.add(c);}
        }
        return q.isEmpty()?b.toString():null;
    }
    private Rect screenRect(Rect r,Rect bounds,int iw,int ih){
        if(r==null||iw<=0||ih<=0)return null;
        return new Rect(bounds.left+Math.round(r.left*bounds.width()/(float)iw),bounds.top+Math.round(r.top*bounds.height()/(float)ih),
            bounds.left+Math.round(r.right*bounds.width()/(float)iw),bounds.top+Math.round(r.bottom*bounds.height()/(float)ih));
    }
    private boolean tryEconomy(String pkg,int window,AccessibilityNodeInfo root,Rect bounds,Text text,int iw,int ih,String screen){
        long now=SystemClock.elapsedRealtime();
        if(!canOperate()||now-captureStarted>2400){economySignature="";return false;}
        // Only one unambiguous candidate, stable across two captures. No arbitrary shop navigation.
        var item=ItemAssessment.inspect(text.getText());
        if(item.verdict()==ItemAssessment.Verdict.UNKNOWN)item=ItemAssessment.inspect(screen);
        Rect hit=null;String label="";
        for(Text.TextBlock block:text.getTextBlocks())for(Text.Line line:block.getLines()){
            if(!EconomyGuard.candidate(line.getText(),screen)&&!ItemAssessment.equip(line.getText(),item)&&!ItemAssessment.sell(line.getText(),item))continue;
            Rect r=screenRect(line.getBoundingBox(),bounds,iw,ih);
            if(r==null||r.isEmpty()||!bounds.contains(r)||!clearHitRegion(window,r)||hit!=null)return false;
            hit=r;label=line.getText();
        }
        // Accessibility labels may expose an icon button with an explicit action description.
        ArrayDeque<AccessibilityNodeInfo> candidates=new ArrayDeque<>();candidates.add(root);int count=0;
        while(!candidates.isEmpty()&&count++<100){
            var node=candidates.removeFirst();String desc=labelOf(node);
            if(node.isVisibleToUser()&&node.isEnabled()&&node.isClickable()&&(EconomyGuard.candidate(desc,screen)||ItemAssessment.equip(desc,item)||ItemAssessment.sell(desc,item))){
                Rect rect=new Rect();node.getBoundsInScreen(rect);
                if(rect.isEmpty()||!bounds.contains(rect)||rect.width()>=bounds.width()*.5||rect.height()>=bounds.height()*.5||!clearHitRegion(window,rect))return false;
                if(hit!=null&&!rect.contains(hit.centerX(),hit.centerY()))return false;
                if(hit==null){hit=rect;label=desc;}
            }
            if(candidates.size()+node.getChildCount()>100)return false;
            for(int i=0;i<node.getChildCount();i++){var child=node.getChild(i);if(child!=null)candidates.add(child);}
        }
        if(!candidates.isEmpty())return false;
        if(hit==null){economySignature="";lastEconomySignature="";return false;}
        String signature=label+"@"+hit.flattenToString()+":"+item.name()+":"+item.verdict();
        if(signature.equals(lastEconomySignature))return false;
        if(now-lastEconomyAt<3000){Session.status("보상/재화 결과 화면 확인");return true;}
        if(!signature.equals(economySignature)){economySignature=signature;Session.status("무료 보상/게임 재화 조작 재확인");return true;}
        var fresh=activeRoot(pkg);
        if(fresh==null||!sameWindowBounds(fresh,bounds)||!valid(pkg,activeEpoch,window))return false;
        String live=screenText(fresh,pkg,screen);
        if(live==null||EconomyGuard.paymentScreen(live)||!economyHitSafe(fresh,pkg,window,bounds,hit,text,iw,ih))return false;
        var currentItem=ItemAssessment.inspect(live);
        boolean itemAction=ItemAssessment.equip(label,item)||ItemAssessment.sell(label,item);
        if(itemAction){
            if(currentItem.verdict()!=ItemAssessment.Verdict.UNKNOWN&&!currentItem.equals(item))return false;
        }else if(!EconomyGuard.candidate(label,live))return false;
        pending=null;canvasPending=null;tapPending=null;credit.clear();strategy.clear();
        if(economyGesture(pkg,window,bounds,hit)){
            lastEconomyAt=now;lastEconomySignature=signature;economySignature="";Session.status("게임 재화/장비 조작 실행 · 결과 재확인");return true;
        }
        return false;
    }
    private boolean economyHitSafe(AccessibilityNodeInfo root,String pkg,int window,Rect bounds,Rect target,Text text,int iw,int ih){
        if(target==null||!bounds.contains(target)||!clearHitRegion(window,target))return false;
        // Reject nearby monetized text within the hit target; the explicit virtual price label is separate.
        Rect expanded=new Rect(target);expanded.inset(-4,-4);
        for(Text.TextBlock block:text.getTextBlocks())for(Text.Line line:block.getLines()){
            Rect r=screenRect(line.getBoundingBox(),bounds,iw,ih);
            if(r!=null&&Rect.intersects(r,expanded)&&EconomyGuard.forbidden(line.getText()))return false;
        }
        ArrayDeque<AccessibilityNodeInfo> queue=new ArrayDeque<>();queue.add(root);int count=0;
        while(!queue.isEmpty()&&count++<100){
            var n=queue.removeFirst();
            if(n.isVisibleToUser()){
                if(n.getPackageName()==null||!pkg.contentEquals(n.getPackageName()))return false;
                Rect r=new Rect();n.getBoundsInScreen(r);
                boolean whole=r.width()>=bounds.width()*.9&&r.height()>=bounds.height()*.9;
                if(!whole&&Rect.intersects(r,expanded)&&(EconomyGuard.forbidden(labelOf(n))||EconomyGuard.monetizedId(n.getViewIdResourceName())))return false;
            }
            if(queue.size()+n.getChildCount()>100)return false;
            for(int i=0;i<n.getChildCount();i++){var child=n.getChild(i);if(child!=null)queue.add(child);}
        }return queue.isEmpty();
    }
    private boolean economyGesture(String pkg,int window,Rect bounds,Rect hit){
        var root=activeRoot(pkg);
        if(root==null||!valid(pkg,activeEpoch,window)||!sameWindowBounds(root,bounds)||!clearHitRegion(window,hit)||!canOperate())return false;
        String live=screenText(root,pkg,"");
        if(live==null||EconomyGuard.paymentScreen(live))return false;
        Path path=new Path();path.moveTo(hit.exactCenterX(),hit.exactCenterY());
        return submitGesture(new GestureDescription.Builder().addStroke(new GestureDescription.StrokeDescription(path,0,65)).build(),65);
    }
    private boolean tryModalExit(String pkg,int window,Rect bounds,AccessibilityNodeInfo root,Text text,int iw,int ih,String safety,ScreenContext.Kind kind){
        long now=SystemClock.elapsedRealtime();
        // Scope attempts to the actual window and modal kind; HUD numbers cannot reset the retry budget.
        if(!modalRecovery.observe(pkg+":"+window+":"+bounds.flattenToString()+":"+kind,now))return false;
        if(!canOperate()||now-captureStarted>2400||EconomyGuard.forbidden(safety))return false;
        Rect hit=null;String label="";
        for(Text.TextBlock block:text.getTextBlocks())for(Text.Line line:block.getLines()){
            if(!ScreenContext.exitLabel(line.getText(),kind))continue;
            Rect rect=screenRect(line.getBoundingBox(),bounds,iw,ih);
            if(rect==null||rect.isEmpty()||!bounds.contains(rect)||!clearHitRegion(window,rect)||hit!=null){
                modalRecovery.confirmTarget(null);return false;
            }
            hit=rect;label=line.getText();
        }
        ArrayDeque<AccessibilityNodeInfo> queue=new ArrayDeque<>();queue.add(root);int count=0;
        while(!queue.isEmpty()&&count++<100){
            var n=queue.removeFirst();String desc=labelOf(n);
            if(n.isVisibleToUser()&&n.isEnabled()&&n.isClickable()&&ScreenContext.exitLabel(desc,kind)){
                Rect rect=new Rect();n.getBoundsInScreen(rect);
                if(rect.isEmpty()||!bounds.contains(rect)||rect.width()>=bounds.width()*.5||rect.height()>=bounds.height()*.5||
                    !clearHitRegion(window,rect)||hit!=null&&!rect.contains(hit.centerX(),hit.centerY())){
                    modalRecovery.confirmTarget(null);return false;
                }
                if(hit==null){hit=rect;label=desc;}
            }
            if(queue.size()+n.getChildCount()>100){modalRecovery.confirmTarget(null);return false;}
            for(int j=0;j<n.getChildCount();j++){var child=n.getChild(j);if(child!=null)queue.add(child);}
        }
        if(hit==null||!queue.isEmpty()){modalRecovery.confirmTarget(null);return false;}
        if(!modalRecovery.confirmTarget(label.trim()+"@"+hit.flattenToString()))return false;
        var fresh=activeRoot(pkg);
        if(fresh==null||!valid(pkg,activeEpoch,window)||!sameWindowBounds(fresh,bounds)||
            !economyHitSafe(fresh,pkg,window,bounds,hit,text,iw,ih))return false;
        String live=screenText(fresh,pkg,safety);
        if(live==null||EconomyGuard.forbidden(live)||ScreenContext.classify(live)!=kind)return false;
        if(!economyGesture(pkg,window,bounds,hit))return false;
        modalRecovery.attempted(now);Session.status("확인된 닫기/게임 복귀 실행 · 화면 재검증");
        return true;
    }
    private boolean tryNavigation(String pkg,int window,Rect bounds,Text text,int iw,int ih,String safety,boolean terminal){
        if(!canOperate()||EconomyGuard.forbidden(safety)||ScreenContext.modal(safety)||SystemClock.elapsedRealtime()-captureStarted>2400)return false;
        Rect hit=null;String label="";
        for(Text.TextBlock block:text.getTextBlocks())for(Text.Line line:block.getLines()){
            if(!EconomyGuard.navigation(line.getText(),terminal))continue;
            Rect r=screenRect(line.getBoundingBox(),bounds,iw,ih);
            if(r==null||r.isEmpty()||!bounds.contains(r)||!clearHitRegion(window,r)||hit!=null)return false;
            hit=r;label=line.getText();
        }
        if(hit==null){navigationSignature="";return false;}
        String signature=label+"@"+hit.flattenToString();
        long now=SystemClock.elapsedRealtime();
        if(!signature.equals(navigationSignature)){navigationSignature=signature;Session.status("게임 시작/재시작 위치 확인");return !terminal;}
        if(now-navigationAt<4000)return !terminal;
        var fresh=activeRoot(pkg);if(fresh==null||!sameWindowBounds(fresh,bounds)||!treeSafe(fresh,pkg))return false;
        String live=screenText(fresh,pkg,safety);
        if(live==null||EconomyGuard.forbidden(live)||ScreenContext.modal(live))return false;
        pending=null;canvasPending=null;tapPending=null;credit.clear();strategy.clear();
        if(!gesture(pkg,window,activeEpoch,bounds,hit))return false;
        navigationAt=now;navigationSignature="";Session.status(terminal?"다시 시작":"게임 시작");return true;
    }
    private Rect canvasRegion(CanvasPolicy.Move move,Rect b){
        int x=b.left+Math.round(move.x()*b.width()),y=b.top+Math.round(move.y()*b.height());
        int ex=b.left+Math.round(move.endX()*b.width()),ey=b.top+Math.round(move.endY()*b.height());
        return new Rect(Math.min(x,ex)-8,Math.min(y,ey)-8,Math.max(x,ex)+9,Math.max(y,ey)+9);
    }
    private boolean canvasHit(CanvasPolicy.Move move,Rect bounds,int window,Text text,int iw,int ih,AccessibilityNodeInfo root){
        Rect path=canvasRegion(move,bounds);
        if(!bounds.contains(path)||!clearHitRegion(window,path))return false;
        for(Text.TextBlock block:text.getTextBlocks())for(Text.Line line:block.getLines()){
            Rect r=screenRect(line.getBoundingBox(),bounds,iw,ih);
            if(r!=null&&Rect.intersects(path,r))return false;
        }
        ArrayDeque<AccessibilityNodeInfo> q=new ArrayDeque<>();q.add(root);int n=0;
        while(!q.isEmpty()&&n++<100){
            var node=q.removeFirst();
            if(node.isVisibleToUser()&&node.isClickable()){
                Rect r=new Rect();node.getBoundsInScreen(r);
                if(Rect.intersects(path,r)&&!(r.width()>=bounds.width()*.9&&r.height()>=bounds.height()*.9&&unlabelled(node)))return false;
            }
            if(node.getChildCount()+q.size()>100)return false;
            for(int i=0;i<node.getChildCount();i++){var c=node.getChild(i);if(c!=null)q.add(c);}
        }return q.isEmpty();
    }
    private boolean canvasGesture(String pkg,int window,Rect bounds,CanvasPolicy.Move move,Text text,int iw,int ih){
        var root=activeRoot(pkg);
        if(root==null||!valid(pkg,activeEpoch,window)||!sameWindowBounds(root,bounds)||!treeSafe(root,pkg)||!canvasHit(move,bounds,window,text,iw,ih,root))return false;
        // Same gesture builder as fast/marker mode, so double-tap timing honours move.gap().
        return dispatchFast(fastMarkerMove(move,bounds));
    }
    private void processCanvas(String pkg,int window,Rect bounds,VisualEncoder.Frame visual,String observed,String safety,RewardModel.Observation flags,Text text,int iw,int ih,boolean completeOnly){
        if(evaluationMode||!Session.pilot)return;
        long now=SystemClock.elapsedRealtime();
        boolean marked=!markerActions.isEmpty()||canvasPending!=null&&canvasKey.contains("_markers_");
        String key=pkg+"_"+bounds.width()+"x"+bounds.height()+(marked?"_markers_"+markerLayout.identity()+"_s64":"_canvas_s64")+LearningView.suffix(learningView);
        if(!key.equals(canvasKey)){clearCanvas();canvasKey=key;canvasStore=newStore(key);}
        if(!canvasStore.ready()){Session.status("화면 학습 · 모델 불러오는 중");return;}
        FineEncoder.Input state=VisualEncoder.encode(visual,null,SceneHints.infer(observed,Map.of()));
        var obs=canvasGoals.observe(observed);
        var root=activeRoot(pkg);if(root==null)return;
        int mask=1;
        CanvasPolicy.Move[] candidates=new CanvasPolicy.Move[NeuralPolicy.ACTIONS];
        if(!flags.terminal()&&EconomyGuard.rawAllowed(safety)){
            if(marked){for(var a:markerActions)if(markerHit(a.move(),bounds,window,text,iw,ih,root)){candidates[a.index()]=a.move();mask|=1<<a.index();}}
            else for(int a=1;a<CanvasPolicy.COUNT;a++)if(canvasHit(CanvasPolicy.move(a),bounds,window,text,iw,ih,root)){candidates[a]=CanvasPolicy.move(a);mask|=1<<a;}
        }
        if(!canvasGoal.equals(canvasGoals.selected())){canvasGoal=canvasGoals.selected();canvasTracker=new RewardModel.ProgressTracker();canvasPending=null;}
        Double reward=rewardSettings.observed(canvasTracker.observe(canvasPending==null?null:canvasPending.before(),obs),obs);
        if(flags.terminal())reward=rewardSettings.observed(TapLearning.terminalReward(flags),flags);
        if(canvasPending!=null){
            var sample=canvasPending;canvasPending=null;
            if(now-canvasAt<=6500){
                canvas.result(CanvasPolicy.change(sample.state(),state),now);
                Double actual=reward;
                if(actual==null&&obs.metric()==null&&!flags.terminal()&&EconomyGuard.rawAllowed(safety))actual=canvas.curiosity(sample.state(),state,sample.action());
                // 1.0.21: wait reward / the button's per-direction reward (AI actions only).
                if(actual!=null)actual=rewardSettings.step(actual,sample.action(),sample.human(),canvasKey.contains("_markers_")?markerLayout:null);
                if(actual!=null)trainAsync(canvasStore,sample,actual,state,flags.terminal(),mask,List.of());
            }
        }
        if(flags.terminal()){
            canvas.interrupt();
            if(canOperate()&&now-lastRestart>=4000&&(restart(pkg,window)||tryNavigation(pkg,window,bounds,text,iw,ih,safety,true))){lastRestart=now;Session.status("결과 확인 · 자동 재시작");}
            else Session.status("결과 화면 · 재시작 버튼 확인 중");
            return;
        }
        if(completeOnly){Session.status("자동 화면 학습 "+canvasStore.neural().updates()+" / 결과 관찰");return;}
        if(!EconomyGuard.rawAllowed(safety)||!canvas.observe(visual)){Session.status("화면 학습 · 플레이 영역 확인 중");return;}
        if(!canOperate()||now-captureStarted>2400||!canvas.ready(now)){Session.status("화면 학습 · 관찰/탐색 대기");return;}
        if(mask==1){Session.status("화면 학습 · 안전한 터치 영역 없음");return;}
        int action=marked?canvasStore.neural().choose(state,mask,true):canvas.select(canvasStore.neural(),state,mask);
        if(action!=0&&!(marked?markerGesture(pkg,window,bounds,candidates[action],text,iw,ih):canvasGesture(pkg,window,bounds,candidates[action],text,iw,ih)))return;
        canvas.acted(action);canvasPending=new Pending(state,obs,action,false,mask);canvasAt=now;
        Session.status("자동 화면 학습 "+canvasStore.neural().updates()+" / 행동 "+action+" / "+(obs.metric()==null?"탐색 보조 신호":"실측 목표"));
    }
    private static TapLearning.Scope tapScope(String pkg,int window,Rect b){
        return new TapLearning.Scope(pkg,window,b.left,b.top,b.right,b.bottom);
    }
    private void processTap(String pkg,int window,Rect bounds,VisualEncoder.Frame visual,String text,RewardModel.Observation flags){
        long now=SystemClock.elapsedRealtime();
        if(!tapLearning.matches(tapScope(pkg,window,bounds))||flags.blocked()){
            clearTapMode();Session.status("터치 지정 해제 · 화면 변경 또는 차단 문구");return;
        }
        if(tapStore==null)return;
        if(!tapStore.ready()){Session.status("터치 학습 · 모델 불러오는 중");return;}
        SceneHints.Hint hint=SceneHints.infer(text,Map.of());
        FineEncoder.Input state=state(visual,hint);
        RewardModel.Observation observed=tapGoals.observe(text);
        String goal=tapGoals.selected();
        if(!goal.equals(tapMetric)){tapTracker=new RewardModel.ProgressTracker();tapMetric=goal;tapPending=null;}
        Double reward=rewardSettings.observed(tapTracker.observe(tapPending==null?null:tapPending.before(),observed),observed);
        if(flags.terminal())reward=rewardSettings.observed(TapLearning.terminalReward(flags),flags);
        if(tapPending!=null){
            if(now-tapPendingAt<=6500){
                Pending previous=tapPending;
                tapLearning.record(previous.state(),previous.action(),state,now,reward);
                if(reward!=null)trainAsync(tapStore,previous,rewardSettings.step(reward,previous.action(),previous.human(),null),state,flags.terminal(),TapLearning.MASK,List.of());
            }else tapLearning.interrupt();
            tapPending=null;
        }
        Session.status("터치 학습 "+tapStore.neural().updates()+" / 터치 "+gestureCount+" / "+(observed.metric()==null||!tapTracker.metricTrusted()?"목표 미확인":"목표 "+observed.metric().value())+" / 미평가 "+tapLearning.unscored());
        if(flags.terminal()){
            // Keep the destination alive until the queued terminal update is published.
            tapLearning.clear();Session.status("게임 결과 확인 · 직접 재시작 후 터치 게임 재지정");return;
        }
        if(!canOperate()||!valid(pkg,activeEpoch,window)||now-captureStarted>2400){Session.status(Session.status+" · 대기");return;}
        // Picker removal can lag in the accessibility window cache; verify the actual hit only on a fresh frame.
        var p=tapLearning.point();
        if(!touchZone(bounds).contains(p.x(),p.y())){Session.status("터치 위치가 시스템 제스처 영역 · 터치 재지정");return;}
        int hx=bounds.left+Math.round(p.x()*(bounds.width()-1)),hy=bounds.top+Math.round(p.y()*(bounds.height()-1));
        if(!clearHitRegion(window,new Rect(hx-2,hy-2,hx+2,hy+2))){Session.status("터치 영역 가림 · 화면 확인");return;}
        if(!tapLearning.mayExplore()){Session.status("보상 미확인 · 좋음/나쁨 평가 또는 터치 재지정");return;}
        // Ensure the first exploratory action is an actual tap, not an endless WAIT.
        int action=tapLearning.firstProbe()?QTable.FORWARD:tapStore.neural().choose(state,TapLearning.MASK,true);
        if(action==QTable.FORWARD){
            var point=tapLearning.point();
            int x=bounds.left+Math.round(point.x()*(bounds.width()-1)),y=bounds.top+Math.round(point.y()*(bounds.height()-1));
            Rect hit=new Rect(x-2,y-2,x+2,y+2);
            AccessibilityNodeInfo root=activeRoot(pkg);
            if(root==null||!treeSafe(root,pkg)||!bounds.contains(hit)||!gesture(pkg,window,activeEpoch,bounds,hit)){
                Session.status("터치 실패 · 화면/조작 영역 확인");return;
            }
        }
        tapLearning.started();tapPending=new Pending(state,observed,action,false,TapLearning.MASK);tapPendingAt=now;
        Session.status(Session.status+(action==QTable.FORWARD?" · 터치 조작 중":" · 대기 행동"));
    }
    private void rateTap(double reward){
        if(Session.paused||tapStore==null||!tapLearning.enabled()||training)return;
        var root=activeRoot(Session.target);
        if(root==null||!treeSafe(root,Session.target))return;
        Rect bounds=new Rect();root.getBoundsInScreen(bounds);
        if(!tapLearning.matches(tapScope(Session.target,root.getWindowId(),bounds)))return;
        var d=tapLearning.feedback(SystemClock.elapsedRealtime());
        if(d==null){Session.status("평가할 최근 행동이 없습니다");return;}
        tapPending=null;ownership.human(SystemClock.elapsedRealtime());generation++;
        var sample=new Pending(d.before(),new RewardModel.Observation(null,false,false,false),d.action(),false,TapLearning.MASK);
        trainAsync(tapStore,sample,reward,d.after(),false,TapLearning.MASK,List.of());
        Session.status(reward>0?"사람 평가: 좋음":"사람 평가: 나쁨");
    }
    private static boolean[] allowed(AccessibilityNodeInfo[] nodes){
        boolean[] a=new boolean[NeuralPolicy.ACTIONS];a[0]=true;
        for(int i=1;i<a.length;i++)a[i]=nodes[i]!=null;
        return a;
    }
    private static boolean treeSafe(AccessibilityNodeInfo root,String pkg){
        ArrayDeque<AccessibilityNodeInfo> q=new ArrayDeque<>();q.add(root);
        int count=0;
        while(!q.isEmpty()&&count++<100){
            AccessibilityNodeInfo n=q.removeFirst();
            if(n.isVisibleToUser()){
                if(n.getPackageName()==null||!pkg.contentEquals(n.getPackageName()))return false;
                String labels=(n.getText()==null?"":n.getText().toString())+" "+
                    (n.getContentDescription()==null?"":n.getContentDescription().toString());
                if(EconomyGuard.forbidden(labels))return false;
            }
            if(n.getChildCount()+q.size()>100)return false;
            for(int i=0;i<n.getChildCount();i++){AccessibilityNodeInfo c=n.getChild(i);if(c!=null)q.add(c);}
        }
        return q.isEmpty();
    }
    private AccessibilityNodeInfo[] controls(AccessibilityNodeInfo root,String pkg){
        AccessibilityNodeInfo[] out=new AccessibilityNodeInfo[NeuralPolicy.ACTIONS];
        boolean[] duplicate=new boolean[NeuralPolicy.ACTIONS];
        ArrayDeque<AccessibilityNodeInfo> queue=new ArrayDeque<>();queue.add(root);
        int count=0;
        while(!queue.isEmpty()&&count++<100){
            AccessibilityNodeInfo n=queue.removeFirst();
            if(n.isVisibleToUser()){
                if(n.getPackageName()==null||!pkg.contentEquals(n.getPackageName()))
                    return new AccessibilityNodeInfo[NeuralPolicy.ACTIONS];
                String labels=(n.getText()==null?"":n.getText().toString())+" "+
                    (n.getContentDescription()==null?"":n.getContentDescription().toString());
                if(EconomyGuard.forbidden(labels))return new AccessibilityNodeInfo[NeuralPolicy.ACTIONS];
            }
            if(n.isVisibleToUser()&&n.isEnabled()&&n.isClickable()){
                int a=actionOf(n);
                if(a>0){if(out[a]!=null){out[a]=null;duplicate[a]=true;}else if(!duplicate[a])out[a]=n;}
            }
            if(n.getChildCount()+queue.size()>100)return new AccessibilityNodeInfo[NeuralPolicy.ACTIONS];
            for(int i=0;i<n.getChildCount();i++){
                AccessibilityNodeInfo c=n.getChild(i);if(c!=null)queue.add(c);
            }
        }
        return queue.isEmpty()?out:new AccessibilityNodeInfo[NeuralPolicy.ACTIONS];
    }

    private void saveEvaluation(String pkg,String goal){
        if(evaluation==null||store==null)return;
        String report=pkg+" / "+layoutProfile+" / "+goal+"\n고정 DQN 업데이트 "+store.neural().updates()+"\n"+evaluation.summary()+"\n시작값 일치 비교이며 난이도/랜덤성 동일 보장은 없음";
        getSharedPreferences("agent_settings_v3",MODE_PRIVATE).edit().putString("last_evaluation",report).apply();
    }
    private GameStore newStore(String key){return new GameStore(this,key,fastIo,handler::post);}
    private void trainAsync(GameStore destination,Pending sample,Double reward,FineEncoder.Input state,boolean terminal,int mask,List<TemporalCredit.Return> returns){
        if(learner.isShutdown()||(!sample.human()&&reward==null)||destination==null||!destination.ready()||sample.state()==null||state==null)return;
        if(training){
            if(sample.human()){
                if(queuedHuman.size()>=8)queuedHuman.removeFirst();
                queuedHuman.addLast(new TrainingRequest(destination,sample,reward,state,terminal,mask,returns,Session.epoch));
            }
            return;
        }
        ConvPolicy source=destination.neural();
        ConvPolicy copy=source.copyForTraining(System.nanoTime());
        long epoch=Session.epoch,revision=trainingRevision;
        training=true;
        try{learner.execute(()->{
            long start=System.nanoTime();boolean ok=false;
            try{
                if(sample.human()){
                    if(reward==null)copy.learnDemonstration(sample.state(),sample.action(),sample.mask());
                    else copy.learnHuman(sample.state(),sample.action(),reward,state,terminal,sample.mask(),mask);
                }else copy.learnDiscounted(sample.state(),sample.action(),reward,state,terminal,mask,.95f);
                for(var ret:returns)copy.learnDiscounted(ret.state(),ret.action(),ret.reward(),ret.next(),ret.terminal(),ret.mask(),ret.discount());
                ok=true;
            }catch(RuntimeException failed){android.util.Log.w("GameAIAgent","Local training failed",failed);}
            finally{
                boolean trained=ok;long elapsed=(System.nanoTime()-start)/1_000_000;
                handler.post(()->{
                    training=false;
                    if(trained&&!Session.paused&&(store==destination||tapStore==destination||canvasStore==destination)&&Session.epoch==epoch&&trainingRevision==revision&&destination.model.policy==source){
                        destination.model.policy=copy;trainingMs=elapsed;
                        if(sample.human())destination.human++;
                        if(terminal)destination.rounds++;
                        if(sample.human()||copy.updates()/10!=source.updates()/10||terminal)destination.save();
                    }
                    if(!queuedHuman.isEmpty()){
                        TrainingRequest next=queuedHuman.removeFirst();
                        if(store==next.destination()&&Session.epoch==next.epoch())
                            trainAsync(next.destination(),next.sample(),next.reward(),next.state(),next.terminal(),next.mask(),next.returns());
                    }
                });
            }
        });}catch(java.util.concurrent.RejectedExecutionException stopped){training=false;}
    }
    private static boolean sameControl(AccessibilityNodeInfo observed,AccessibilityNodeInfo current){
        if(observed==null||current==null)return false;
        Rect a=new Rect(),b=new Rect();observed.getBoundsInScreen(a);current.getBoundsInScreen(b);
        if(a.isEmpty()||!a.equals(b))return false;
        if(unlabelled(observed)||unlabelled(current))
            return unlabelled(observed)&&unlabelled(current)&&java.util.Objects.equals(observed.getViewIdResourceName(),current.getViewIdResourceName());
        return labelOf(observed).equals(labelOf(current));
    }
    private static boolean unlabelled(AccessibilityNodeInfo n){
        return (n.getText()==null||n.getText().toString().isBlank())&&(n.getContentDescription()==null||n.getContentDescription().toString().isBlank());
    }
    private static String nodeSignature(AccessibilityNodeInfo[] nodes){
        StringBuilder b=new StringBuilder();
        for(int a=1;a<8;a++){
            AccessibilityNodeInfo n=nodes[a];
            if(n==null){b.append("-;");continue;}
            Rect r=new Rect();n.getBoundsInScreen(r);
            b.append(n.getViewIdResourceName()).append(':').append(r.flattenToString()).append(';');
        }
        return b.toString();
    }
    private int actionOf(AccessibilityNodeInfo n){
        if(n==null)return -1;
        String label=n.getText()!=null&&!n.getText().toString().isBlank()?n.getText().toString():n.getContentDescription()!=null?n.getContentDescription().toString():"";
        if(unlabelled(n)){
            String pkg=n.getPackageName()==null?"":n.getPackageName().toString();
            int known=ControlEvidence.action(n.getViewIdResourceName(),pkg);
            return known>0?known:teaching.action(teachingCandidate(n,pkg));
        }
        return actionLabel(label);
    }
    private static ControlTeaching.Candidate teachingCandidate(AccessibilityNodeInfo n,String pkg){
        if(n==null||!n.isVisibleToUser()||!n.isEnabled()||!n.isClickable()||n.getChildCount()!=0||
            n.getPackageName()==null||!pkg.contentEquals(n.getPackageName())||!unlabelled(n)||
            !ControlTeaching.candidateId(n.getViewIdResourceName(),pkg))return null;
        Rect r=new Rect();n.getBoundsInScreen(r);
        return r.isEmpty()?null:new ControlTeaching.Candidate(n.getViewIdResourceName(),r.left,r.top,r.right,r.bottom);
    }
    private List<ControlTeaching.Candidate> teachingCandidates(AccessibilityNodeInfo root,String pkg,Rect bounds,int window){
        if(!treeSafe(root,pkg))return List.of();
        ArrayDeque<AccessibilityNodeInfo> q=new ArrayDeque<>();q.add(root);
        List<ControlTeaching.Candidate> out=new java.util.ArrayList<>();
        java.util.HashSet<String> ids=new java.util.HashSet<>(),duplicates=new java.util.HashSet<>();
        int count=0;
        while(!q.isEmpty()&&count++<100){
            AccessibilityNodeInfo n=q.removeFirst();
            String id=n.getViewIdResourceName();
            if(n.isVisibleToUser()&&id!=null&&!ids.add(id))duplicates.add(id);
            var c=teachingCandidate(n,pkg);
            if(c!=null){
                Rect r=new Rect(c.left(),c.top(),c.right(),c.bottom());
                if(bounds.contains(r)&&r.width()>=24&&r.height()>=24&&r.width()<bounds.width()*.4&&r.height()<bounds.height()*.4&&
                    r.top>bounds.top+bounds.height()*.15&&clearHitRegion(window,r))out.add(c);
            }
            if(n.getChildCount()+q.size()>100)return List.of();
            for(int i=0;i<n.getChildCount();i++){var child=n.getChild(i);if(child!=null)q.add(child);}
        }
        if(!q.isEmpty()||out.size()>24)return List.of();
        out.removeIf(c->duplicates.contains(c.id()));return out;
    }
    private static boolean sameWindowBounds(AccessibilityNodeInfo root,Rect bounds){
        if(root==null)return false;
        Rect current=new Rect();root.getBoundsInScreen(current);
        var win=root.getWindow();return current.equals(bounds)&&win!=null&&win.getType()==AccessibilityWindowInfo.TYPE_APPLICATION&&win.getDisplayId()==Display.DEFAULT_DISPLAY;
    }
    private boolean safeNodeBounds(AccessibilityNodeInfo target,Rect bounds,int window){
        Rect hit=new Rect();target.getBoundsInScreen(hit);
        return !hit.isEmpty()&&bounds.contains(hit)&&hit.width()<bounds.width()*.5&&hit.height()<bounds.height()*.5&&clearHitRegion(window,hit);
    }
    private boolean teachingTargetSafe(AccessibilityNodeInfo n,AccessibilityNodeInfo root,String pkg,Rect bounds,int window){
        var c=teachingCandidate(n,pkg);
        if(c==null)return true;
        return teaching.action(c)>0&&c.equals(ControlTeaching.unique(teachingCandidates(root,pkg,bounds,window)).get(c.id()));
    }
    private void refreshTeachButton(){
        if(teachButton!=null)teachButton.setText(ControlTeaching.label(teaching.selected()));
    }
    private static int actionLabel(String label){
        return switch(label.trim().toLowerCase(Locale.ROOT)){
            case "jump","move forward","move up","점프","앞으로 이동","위로 이동","accelerate","가속" -> QTable.FORWARD;
            case "move left","왼쪽 이동","steer left","좌회전" -> QTable.LEFT;
            case "move right","오른쪽 이동","steer right","우회전" -> QTable.RIGHT;
            case "move down","move backward","아래로 이동","뒤로 이동","brake","브레이크" -> QTable.BACK;
            case "attack","공격" -> NeuralPolicy.ATTACK;
            case "skill","스킬" -> NeuralPolicy.SKILL;
            case "dodge","회피" -> NeuralPolicy.DODGE;
            default -> -1;
        };
    }

    private static boolean retryLabel(AccessibilityNodeInfo n){
        String label=n.getText()!=null?n.getText().toString():n.getContentDescription()!=null?n.getContentDescription().toString():"";
        return switch(label.trim().toLowerCase(Locale.ROOT)){
            case "retry","try again","play again","restart","다시 시도","다시 하기","재시작" -> true;
            default -> false;
        };
    }
    private boolean restart(String pkg,int window){
        AccessibilityNodeInfo root=activeRoot(pkg);
        if(root==null||!valid(pkg,activeEpoch,window)||!treeSafe(root,pkg)||!ownership.ready(SystemClock.elapsedRealtime()))return false;
        ArrayDeque<AccessibilityNodeInfo> q=new ArrayDeque<>();q.add(root);
        AccessibilityNodeInfo candidate=null;
        int count=0;
        while(!q.isEmpty()&&count++<100){
            AccessibilityNodeInfo n=q.removeFirst();
            if(n.isVisibleToUser()&&n.isEnabled()&&n.isClickable()&&retryLabel(n)){
                if(candidate!=null)return false;
                candidate=n;
            }
            if(n.getChildCount()+q.size()>100)return false;
            for(int i=0;i<n.getChildCount();i++){AccessibilityNodeInfo c=n.getChild(i);if(c!=null)q.add(c);}
        }
        if(!q.isEmpty()||candidate==null||!candidate.refresh()||!candidate.isClickable()||!candidate.isEnabled()
            ||!candidate.isVisibleToUser()||!retryLabel(candidate)||!valid(pkg,activeEpoch,window)
            ||candidate.getPackageName()==null||!pkg.contentEquals(candidate.getPackageName()))return false;
        Rect bounds=new Rect();root.getBoundsInScreen(bounds);
        if(!canOperate()||!safeNodeBounds(candidate,bounds,window))return false;
        ownClickUntil=SystemClock.elapsedRealtime()+400;
        return candidate.performAction(AccessibilityNodeInfo.ACTION_CLICK);
    }

    private void resetTouchObservation(){touchState=null;touchCount=0;touchMask=0;touchAt=0;observedClick=false;}
    @Override public void onAccessibilityEvent(AccessibilityEvent e){
        if(Session.target.isEmpty()||activeEpoch!=Session.epoch||Session.paused||pixelPicker!=null||editorOpen())return;
        if(e.getPackageName()!=null&&getPackageName().contentEquals(e.getPackageName()))return;
        if(activeRoot(Session.target)==null){clearTransition();return;}
        int type=e.getEventType();
        if(type==AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED&&e.getPackageName()!=null&&!Session.target.contentEquals(e.getPackageName())){clearTransition();return;}
        if(type==AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED&&fastHumanBeforeInput!=null){fastHumanBeforeInput=null;fastHumanGate=null;fastHumanEnded=false;clearFastCredit();fastPending=null;}
        long now=SystemClock.elapsedRealtime();
        if(fastEnabled()&&(type==AccessibilityEvent.TYPE_TOUCH_INTERACTION_START||type==AccessibilityEvent.TYPE_TOUCH_INTERACTION_END||type==AccessibilityEvent.TYPE_VIEW_CLICKED)){
            fastHumanEvent(e,now);return;
        }
        if(type==AccessibilityEvent.TYPE_TOUCH_INTERACTION_START){
            if(now>ownClickUntil){
                touchCount++;
                if(evaluation==null&&teaching.selected()==0&&lastState!=null&&lastObservation!=null&&
                    !lastObservation.blocked()&&!lastObservation.terminal()&&lastObservation.metric()!=null&&now-lastObservationAt<=2500){
                    touchState=lastState;touchAt=now;touchMask=lastAllowedMask;
                }else touchState=null;
                canvasPending=null;canvas.interrupt();tapPending=null;strategy.clear();pendingTiming=-1;
                if(evaluation!=null)evaluation.human();credit.clear();ownership.human(now);if(store!=null)store.review.human();pending=null;generation++;
            }
            return;
        }
        if(type!=AccessibilityEvent.TYPE_VIEW_CLICKED||e.getPackageName()==null
            ||!Session.target.contentEquals(e.getPackageName())||now<=ownClickUntil)return;
        canvasPending=null;canvas.interrupt();
        if(tapLearning.enabled()){tapPending=null;tapLearning.interrupt();ownership.human(now);generation++;return;}
        boolean earlierClick=observedClick;observedClick=true;strategy.clear();pendingTiming=-1;
        if(evaluation!=null)evaluation.human();credit.clear();ownership.human(now);
        if(store!=null)store.review.human();
        pending=null;generation++;
        if(evaluation!=null)return;
        if(lastState==null||lastObservation==null||lastObservation.blocked()||lastObservation.terminal()
            ||now-lastObservationAt>2500)return;
        AccessibilityNodeInfo source=e.getSource();
        if(teaching.selected()!=0){
            AccessibilityNodeInfo root=activeRoot(Session.target);
            if(root!=null&&root.getWindowId()==e.getWindowId()&&lastObservation.metric()!=null){
                Rect bounds=new Rect();root.getBoundsInScreen(bounds);
                if(teaching.teach(teachingCandidate(source,Session.target),teachingCandidates(root,Session.target,bounds,e.getWindowId()),now)){
                    previousNodeSignature="";trainingRevision++;queuedHuman.clear();queuedHumanEvents.clear();
                    refreshTeachButton();Session.status("버튼 지정 완료 / 다음 안전 화면에서 사용");
                }
            }
            return;
        }
        int action=actionOf(source);
        if(action>0&&(lastAllowedMask&(1<<action))!=0){
            Pending demo=new Pending(lastState,lastObservation,action,true,lastAllowedMask);
            boolean sameState=!queuedHumanEvents.isEmpty()&&queuedHumanEvents.peekLast().state()==lastState;
            boolean ambiguous=earlierClick||sameState||touchCount>1;
            if(sameState)queuedHumanEvents.removeLast();
            if(queuedHumanEvents.size()>=8)queuedHumanEvents.removeFirst();
            queuedHumanEvents.addLast(demo);pending=ambiguous?null:demo;
        }
    }

    private boolean isGame(String pkg){
        if(pkg==null||pkg.isEmpty()||pkg.equals(getPackageName()))return false;
        try{
            ApplicationInfo a=getPackageManager().getApplicationInfo(pkg,0);
            return a.category==ApplicationInfo.CATEGORY_GAME||(a.flags&ApplicationInfo.FLAG_IS_GAME)!=0;
        }catch(PackageManager.NameNotFoundException e){return false;}
    }
    private void showLauncher(){
        if(!getSharedPreferences("agent_settings_v3",MODE_PRIVATE).getBoolean("game_launcher",false)){
            removeOverlay();return;
        }
        AccessibilityNodeInfo root=getRootInActiveWindow();
        String pkg=root==null||root.getPackageName()==null?"":root.getPackageName().toString();
        if(!pkg.equals(hiddenPackage))hiddenPackage="";
        if(!isGame(pkg)||pkg.equals(hiddenPackage)){removeOverlay();return;}
        if(launchButton!=null&&pkg.equals(launchPackage))return;
        removeOverlay();
        LinearLayout bar=new LinearLayout(this);
        Button start=new Button(this);start.setText("AI 시작");start.setTextSize(12);
        Button dismiss=new Button(this);dismiss.setText("×");dismiss.setTextSize(12);
        launchPackage=pkg;launchArmed=false;
        start.setOnClickListener(v->{
            if(activeRoot(pkg)==null){removeOverlay();return;}
            if(!launchArmed){launchArmed=true;start.setText("허용 게임 · 방향키 자동 터치 확인");return;}
            removeOverlay();
            if(getSharedPreferences("agent_settings_v3",MODE_PRIVATE).getBoolean("evaluate_game",false))Session.start(pkg,true);
            else try{startActivity(new android.content.Intent(this,ProjectionConsentActivity.class).putExtra("pkg",pkg).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK));}
            catch(RuntimeException failure){Session.start(pkg,true);}
        });
        dismiss.setOnClickListener(v->{hiddenPackage=pkg;removeOverlay();});
        bar.addView(start);bar.addView(dismiss);
        WindowManager.LayoutParams p=new WindowManager.LayoutParams(-2,-2,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,PixelFormat.TRANSLUCENT);
        p.gravity=Gravity.TOP|Gravity.END;p.y=32;
        try{getSystemService(WindowManager.class).addView(bar,p);overlay=bar;launchButton=start;}
        catch(RuntimeException ignored){launchPackage="";launchArmed=false;}
    }
    /** Marker profiles are scoped to the target package and game resolution. */
    private String markerProfile(String pkg,Rect b){return LearningView.profile(pkg,b.width(),b.height());}
    private void loadMarkers(String pkg,Rect b){
        String key=markerProfile(pkg,b);
        if(!key.equals(markerKey)){
            markerKey=key;markerLayout=MarkerLayout.decode(getSharedPreferences("markers_v1",MODE_PRIVATE).getString(key,null));
            markerStreak.clear();markerActions=List.of();
        }
    }
    private void updateMarkers(String pkg,Rect b,PixelTemplateControls.Frame frame){
        loadMarkers(pkg,b);
        var accepted=new java.util.ArrayList<MarkerLayout.Action>();var seen=new java.util.HashSet<Integer>();
        for(var a:markerLayout.actions(frame,touchZone(b))){
            seen.add(a.index());int count=Math.min(3,markerStreak.getOrDefault(a.index(),0)+1);markerStreak.put(a.index(),count);
            if(count>=2)accepted.add(a);
        }
        markerStreak.keySet().removeIf(i->!seen.contains(i));markerActions=List.copyOf(accepted);
    }
    private boolean markerHit(CanvasPolicy.Move m,Rect b,int window,Text text,int iw,int ih,AccessibilityNodeInfo root){
        if(m==null||root==null)return false;
        Rect path=canvasRegion(m,b);if(!b.contains(path)||!clearHitRegion(window,path))return false;
        // Explicit controls may overlap ordinary labels, but never observed monetization or navigation labels.
        for(Text.TextBlock block:text.getTextBlocks())for(Text.Line line:block.getLines()){
            String label=line.getText();Rect r=screenRect(line.getBoundingBox(),b,iw,ih);
            if(r!=null&&Rect.intersects(path,r)&&(EconomyGuard.restrictedTarget(label)))return false;
        }
        String live=screenText(root,Session.target,"");
        return live!=null&&fastPlayAllowed(live)&&treeSafe(root,Session.target);
    }
    private boolean markerGesture(String pkg,int window,Rect b,CanvasPolicy.Move move,Text text,int iw,int ih){
        var root=activeRoot(pkg);var zone=touchZone(b);
        // Same rule as the editor and save check, re-read right before the gesture (insets can change).
        if(move==null||!zone.contains(move.x(),move.y())||!zone.contains(move.endX(),move.endY()))return false;
        return root!=null&&valid(pkg,activeEpoch,window)&&sameWindowBounds(root,b)&&markerHit(move,b,window,text,iw,ih,root)&&fastRawClear(fastMarkerMove(move,b),root,b)&&dispatchFast(fastMarkerMove(move,b));
    }
    private void cancelMarkerRequest(){
        markerOpenRequested=false;markerCaptureActive=false;markerSaveRequested=false;markerRequestId++;
        var editor=markerEditor;markerEditor=null;markerEditorWindow=-1;
        if(editor!=null)editor.close();
    }
    private void finishMarkerSaveFailure(String message){
        markerSaveRequested=false;markerCaptureActive=false;markerRequestId++;
        if(markerEditor!=null)markerEditor.saving(false,message);
        Session.status(message);refreshOverlay();
    }
    private boolean markerWindowSafe(String pkg,AccessibilityNodeInfo root,Rect bounds){
        if(!sameWindowBounds(root,bounds)||bounds.isEmpty())return false;
        String live=screenText(root,pkg,"");
        if(live==null||EconomyGuard.paymentScreen(live))return false;
        for(var w:getWindows()){
            if(w.getDisplayId()!=Display.DEFAULT_DISPLAY)continue;
            var n=w.getRoot();
            if(n!=null&&n.getPackageName()!=null&&EconomyGuard.billingPackage(n.getPackageName().toString()))return false;
        }
        return true;
    }
    private void requestMarkerSave(){
        if(markerEditor==null||markerSaveRequested)return;
        markerSaveRequested=true;markerRequestAt=SystemClock.elapsedRealtime();markerCaptureAt=0;markerRequestId++;
        markerEditor.saving(true,"저장 · 게임 화면 인식 중");Session.status("버튼 저장 · 화면 인식 중");refreshOverlay();
        var root=activeRoot(Session.target);if(root!=null)handleMarkerRequest(Session.target,root);
    }
    private void handleMarkerRequest(String pkg,AccessibilityNodeInfo root){
        long now=SystemClock.elapsedRealtime();
        int window=root.getWindowId();long epoch=Session.epoch;
        Rect bounds=new Rect();root.getBoundsInScreen(bounds);
        if(!markerWindowSafe(pkg,root,bounds)||markerEditor!=null&&(window!=markerEditorWindow||!markerEditor.sameBounds(bounds))){
            cancelMarkerRequest();Session.status("버튼 지정 종료 · 게임 창/화면 크기/결제 상태 변경");refreshOverlay();return;
        }
        if(markerEditor==null){
            if(now-markerRequestAt>8000){cancelMarkerRequest();Session.status("버튼 지정 실패 · 제스처 종료 시간 초과");refreshOverlay();return;}
            if(gestureActive){Session.status("버튼 지정 · 현재 제스처 종료 대기");if(now>gestureDeadline){gestureActive=false;gestureSerial++;}return;}
            if(evaluationMode||!Session.pilot||pixelPicker!=null){cancelMarkerRequest();Session.status("버튼 지정 불가");refreshOverlay();return;}
            loadMarkers(pkg,bounds);
            try{
                markerEditor=new MarkerEditor(this,bounds,touchZone(bounds),markerLayout,this::requestMarkerSave,()->{
                    cancelMarkerRequest();ownership.human(SystemClock.elapsedRealtime());Session.status("버튼 지정 취소");refreshOverlay();
                });
                markerEditorWindow=window;Session.status("실시간 버튼 지정 · AI 자동 조작 중지");refreshOverlay();
            }catch(RuntimeException failure){cancelMarkerRequest();Session.status("버튼 지정 실패 · 오버레이 표시 오류");refreshOverlay();}
            return;
        }
        if(!markerSaveRequested)return;
        if(now-markerRequestAt>8000){finishMarkerSaveFailure("저장 실패 · 화면 인식 시간 초과 · 다시 저장");return;}
        if(markerCaptureActive||now-markerCaptureAt<650)return;
        final long request=markerRequestId;
        markerCaptureActive=true;markerCaptureAt=now;
        try{captureWindow(window,bounds,true,new Shot(){
            @Override public void done(Bitmap shot){
                Bitmap bitmap=shot;
                try{
                    if(request!=markerRequestId||!markerSaveRequested||markerEditor==null)return;
                    var current=activeRoot(pkg);
                    if(!valid(pkg,epoch,window)||!markerWindowSafe(pkg,current,bounds)){finishMarkerSaveFailure("저장 실패 · 게임 창 변경");return;}
                    if(bitmap==null||bitmap.getWidth()!=bounds.width()||bitmap.getHeight()!=bounds.height())return;
                    var frame=detectPixelControls(bitmap).frame();
                    if(frame==null)return;
                    var layout=markerEditor.result(frame);
                    if(layout==null){finishMarkerSaveFailure("저장 실패 · 마커 위치 확인");return;}
                    String key=markerProfile(pkg,bounds);
                    if(!getSharedPreferences("markers_v1",MODE_PRIVATE).edit().putString(key,layout.encode()).commit()){
                        finishMarkerSaveFailure("저장 실패 · 저장소 오류");return;
                    }
                    episodeMark(key,"버튼");
                    markerLayout=layout;markerKey=key;markerStreak.clear();markerActions=List.of();clearCanvas();clearFast();
                    cancelMarkerRequest();ownership.human(SystemClock.elapsedRealtime());
                    Session.status("버튼 "+layout.count()+"개 저장 · "+(Session.paused?"일시정지 유지":"자동 학습 재개"));
                }catch(RuntimeException failure){if(request==markerRequestId)finishMarkerSaveFailure("저장 실패 · 화면 처리 오류");}
                finally{if(bitmap!=null)bitmap.recycle();if(request==markerRequestId)markerCaptureActive=false;refreshOverlay();}
            }
            @Override public void failed(int code){if(request==markerRequestId){markerCaptureActive=false;Session.status("버튼 저장 · 화면 인식 재시도 ("+code+")");refreshOverlay();}}
        });}catch(RuntimeException failure){markerCaptureActive=false;Session.status("버튼 저장 · 화면 인식 요청 오류");refreshOverlay();}
    }
    // ---- region editors: score (1.0.9) and death region (1.0.12); same safety model as the marker editor ----
    private static String editorName(EditorPurpose p){return switch(p){case DEATH -> "죽음 영역";case VIEW -> "학습 범위";default -> "점수 지정";};}
    private String editorName(){return editorName(editorPurpose);}
    private void cancelScoreRequest(){
        scoreOpenRequested=false;scoreCheckId++;scoreCheckActive=false;deathOpenGrid=null;
        var editor=scoreEditor;scoreEditor=null;scoreEditorWindow=-1;
        if(editor!=null)editor.close();
    }
    private void openRegionEditor(EditorPurpose purpose){
        long now=SystemClock.elapsedRealtime();
        if(scoreOpenRequested){
            if(editorPurpose==purpose){cancelScoreRequest();ownership.human(now);Session.status(editorName()+" 취소");}
            else notice(editorName()+" 편집 중 · 먼저 저장/취소");
            refreshOverlay();return;
        }
        String name=editorName(purpose);
        if(evaluationMode){notice(name+" 불가 · 평가 모드");refreshOverlay();return;}
        if(!Session.pilot){notice(name+" 불가 · 학습 세션이 아님");refreshOverlay();return;}
        if(markerOpenRequested||pixelPicker!=null){notice(name+" 불가 · 다른 편집 중");refreshOverlay();return;}
        if(purpose==EditorPurpose.DEATH&&streamEligible()&&!streamRunning()){
            // 1.0.25: the stream was stopped (AI 중지): ask for screen sharing, open the editor once it runs; stay paused.
            if(consentWait!=null){notice("죽음 등록 · 화면공유 동의 대기 중");refreshOverlay();return;}
            notice("죽음 등록 · 화면공유가 꺼져 있어 다시 켭니다 (동의창에서 허용하면 편집기가 열림, AI 정지 유지)");
            requestStream(true);refreshOverlay();return;
        }
        if(purpose==EditorPurpose.DEATH){
            // 1.0.17: allowed while paused; the stream keeps running then (frames kept, never judged).
            String refusal=PauseRules.deathEditorRefusal(ProjectionFeed.running,ProjectionFeed.epoch==Session.epoch,Session.pilot,evaluationMode,Session.paused);
            if(refusal!=null){notice(refusal);refreshOverlay();return;}
        }
        deathOpenGrid=null;deathOpenAt=now;
        if(purpose==EditorPurpose.DEATH){
            // The stream frame seen now, before the editor rectangle covers the game, is the grid template source.
            var root=activeRoot(Session.target);
            if(root!=null){
                Rect b=new Rect();root.getBoundsInScreen(b);
                var scope=projectionScope(Session.target,root.getWindowId(),b);
                var f=scope==null?null:ProjectionFeed.fresh(scope,now);
                if(f!=null&&f.fine()!=null&&!frameDirty(f)){deathOpenGrid=f.fine().clone();deathOpenAt=f.at();}
            }
        }
        editorPurpose=purpose;scoreOpenRequested=true;scoreRequestAt=now;
        generation++;trainingRevision++;interruptFast();pending=null;canvasPending=null;tapPending=null;credit.clear();strategy.clear();queuedHuman.clear();queuedHumanEvents.clear();
        resetTouchObservation();ownership.human(now);Session.status(name+" · 준비");refreshOverlay();
        var root=activeRoot(Session.target);if(root!=null)handleScoreRequest(Session.target,root);
    }
    private void handleScoreRequest(String pkg,AccessibilityNodeInfo root){
        long now=SystemClock.elapsedRealtime();
        int window=root.getWindowId();
        Rect bounds=new Rect();root.getBoundsInScreen(bounds);
        if(!markerWindowSafe(pkg,root,bounds)||scoreEditor!=null&&(window!=scoreEditorWindow||!scoreEditor.sameBounds(bounds))){
            cancelScoreRequest();notice(editorName()+" 종료 · 게임 창/화면 크기/결제 상태 변경");refreshOverlay();return;
        }
        if(scoreEditor!=null)return;
        if(now-scoreRequestAt>8000){cancelScoreRequest();notice(editorName()+" 실패 · 제스처 종료 시간 초과");refreshOverlay();return;}
        if(gestureActive){Session.status(editorName()+" · 현재 제스처 종료 대기");if(now>gestureDeadline){gestureActive=false;gestureSerial++;}return;}
        if(evaluationMode||!Session.pilot||pixelPicker!=null||markerOpenRequested){cancelScoreRequest();notice(editorName()+" 불가");refreshOverlay();return;}
        loadScoreProfile(pkg,bounds);
        long epoch=Session.epoch;
        Runnable cancel=()->{cancelScoreRequest();ownership.human(SystemClock.elapsedRealtime());Session.status(editorName()+" 취소");refreshOverlay();};
        try{
            if(editorPurpose==EditorPurpose.VIEW){
                scoreEditor=new ScoreEditor(this,ScoreEditor.Style.VIEW,bounds,learningView,
                    region->saveLearningView(pkg,epoch,window,bounds,region),
                    ()->saveLearningView(pkg,epoch,window,bounds,null),
                    region->deathShot(pkg,epoch,window,bounds,false,bitmap->previewLearningView(region,bitmap)),cancel);
                scoreEditorWindow=window;Session.status("AI 가 볼 화면 범위를 사각형으로 · AI 자동 조작 중지");
            }else if(editorPurpose==EditorPurpose.DEATH){
                scoreEditor=new ScoreEditor(this,ScoreEditor.Style.DEATH,bounds,deathRegion==null?null:deathRegion.region(),
                    region->deathShot(pkg,epoch,window,bounds,true,bitmap->saveDeathRegion(pkg,bounds,region,bitmap)),
                    ()->clearDeathRegion(pkg,epoch,window,bounds),
                    region->deathShot(pkg,epoch,window,bounds,false,bitmap->checkDeathRegion(region,bitmap)),cancel);
                scoreEditorWindow=window;Session.status("죽었을 때만 보이는 부분 위에 사각형 · AI 자동 조작 중지");
            }else{
                scoreEditor=new ScoreEditor(this,bounds,scoreRegion,region->saveScoreRegion(pkg,epoch,window,bounds,region),
                    ()->saveScoreRegion(pkg,epoch,window,bounds,null),
                    region->checkScoreRegion(pkg,epoch,window,bounds,region),
                    (region,digits)->learnScoreDigits(pkg,epoch,window,bounds,region,digits),cancel);
                scoreEditorWindow=window;Session.status("점수 숫자 위에 사각형 · AI 자동 조작 중지");
            }
            refreshOverlay();
        }catch(RuntimeException failure){cancelScoreRequest();notice(editorName()+" 실패 · 오버레이 표시 오류");refreshOverlay();}
    }
    /** region==null clears the stored region. Validates the original game window before writing. */
    private void saveScoreRegion(String pkg,long epoch,int window,Rect bounds,ScoreRegion.Rect region){
        if(scoreEditor==null)return;
        var root=activeRoot(pkg);
        if(root==null||!valid(pkg,epoch,window)||!markerWindowSafe(pkg,root,bounds)){
            cancelScoreRequest();Session.status("점수 지정 종료 · 게임 창 변경");refreshOverlay();return;
        }
        if(region!=null&&!region.valid()){scoreEditor.saving(false,"영역이 너무 작거나 큽니다");return;}
        String key=markerProfile(pkg,bounds);
        var prefs=getSharedPreferences("score_region_v1",MODE_PRIVATE).edit();
        if(!(region==null?prefs.remove(key):prefs.putString(key,region.encode())).commit()){scoreEditor.saving(false,"저장 실패 · 저장소 오류");return;}
        // Clearing the region also forgets this game's learned digit shapes (1.0.16).
        if(region==null)getSharedPreferences("score_digits_v1",MODE_PRIVATE).edit().remove(key).commit();
        scoreProfileKey="";loadScoreProfile(pkg,bounds);resetScoreState();
        cancelScoreRequest();ownership.human(SystemClock.elapsedRealtime());
        Session.status((region==null?"점수 영역 해제 · 이름표/자동 감지 사용":"점수 영역 저장")+" · "+(Session.paused?"일시정지 유지":"자동 학습 재개"));refreshOverlay();
    }
    /**
     * Editor "확인": one screenshot of the same game window (same size), region OCR of the current
     * rectangle, result shown in the panel. Nothing is saved and the game receives no input.
     */
    private void checkScoreRegion(String pkg,long epoch,int window,Rect bounds,ScoreRegion.Rect region){
        var editor=scoreEditor;
        if(editor==null||scoreCheckActive)return;
        if(ocr==null){editor.checked("확인 불가 · 글자 인식 준비 안 됨");return;}
        if(region==null||!region.valid()){editor.checked("영역이 너무 작거나 큽니다");return;}
        var root=activeRoot(pkg);
        if(root==null||!valid(pkg,epoch,window)||!markerWindowSafe(pkg,root,bounds)){
            cancelScoreRequest();Session.status("점수 지정 종료 · 게임 창 변경");refreshOverlay();return;
        }
        final long request=++scoreCheckId;
        scoreCheckActive=true;editor.checking("확인 중 · 화면 읽는 중");
        try{captureWindow(window,bounds,true,new Shot(){
            @Override public void done(Bitmap shot){
                Bitmap bitmap=shot,crop=null;boolean handed=false;
                try{
                    if(request!=scoreCheckId||scoreEditor!=editor)return;
                    var current=activeRoot(pkg);
                    if(!valid(pkg,epoch,window)||!markerWindowSafe(pkg,current,bounds)){
                        cancelScoreRequest();Session.status("점수 지정 종료 · 게임 창 변경");return;
                    }
                    if(bitmap==null){editor.checked("확인 실패 · 화면 캡처 오류");return;}
                    if(bitmap.getWidth()!=bounds.width()||bitmap.getHeight()!=bounds.height()){
                        editor.checked("확인 실패 · 화면 크기 불일치");return;
                    }
                    final int w=bitmap.getWidth(),h=bitmap.getHeight();
                    final var c=ScoreRegion.crop(region,w,h);
                    if(c==null){editor.checked("영역이 너무 작습니다");return;}
                    // 1.0.16: candidates = background-removed (black on white), its inverse, and the 1.0.11 contrast image.
                    final var seg=segmentRegion(bitmap,c,region);
                    var images=new ArrayList<Bitmap>();
                    if(!seg.empty()){images.add(toBitmap(PixelDigits.render(seg,false)));images.add(toBitmap(PixelDigits.render(seg,true)));}
                    final int keyed=images.size();
                    images.add(regionImage(bitmap,c));
                    crop=null;
                    final List<Bitmap> shots=images;
                    var tasks=new ArrayList<Task<Text>>();
                    try{for(Bitmap b:shots)tasks.add(ocr.process(InputImage.fromBitmap(b,0)));}
                    catch(RuntimeException e){for(Bitmap b:shots)b.recycle();throw e;}
                    handed=true;
                    Tasks.whenAllComplete(tasks).addOnCompleteListener(getMainExecutor(),all->{
                        try{
                            if(request!=scoreCheckId||scoreEditor!=editor)return;
                            if(!valid(pkg,epoch,window)){cancelScoreRequest();Session.status("점수 지정 종료 · 게임 창 변경");return;}
                            var results=new ArrayList<ScoreRegion.Result>();
                            for(int i=0;i<tasks.size();i++){
                                var t=tasks.get(i);
                                if(!t.isSuccessful()){results.add(ScoreRegion.Result.failed());continue;}
                                results.add(i<keyed
                                    ?ScoreRegion.readLenient(scoreTokens(t.getResult(),shots.get(i).getWidth(),shots.get(i).getHeight()),WHOLE)
                                    :ScoreRegion.readLenient(regionTokens(t.getResult(),c,w,h),region));
                            }
                            var tpl=PixelDigits.read(seg,digitTemplates);
                            var decision=PixelDigits.decide(results,tpl);
                            Bitmap preview=null;
                            try{preview=toBitmap(PixelDigits.preview(seg,48));}catch(RuntimeException ignored){preview=null;}
                            editor.checked(PixelDigits.checkMessage(decision,seg,digitTemplates,digitSequence),preview);
                        }finally{
                            for(Bitmap b:shots)if(!b.isRecycled())b.recycle();
                            if(request==scoreCheckId)scoreCheckActive=false;
                            refreshOverlay();
                        }
                    });
                }catch(RuntimeException failure){
                    if(request==scoreCheckId&&scoreEditor==editor)editor.checked("확인 실패 · 화면 처리 오류");
                }finally{
                    if(bitmap!=null)bitmap.recycle();
                    if(!handed){
                        if(crop!=null&&!crop.isRecycled())crop.recycle();
                        if(request==scoreCheckId){scoreCheckActive=false;if(scoreEditor==editor)editor.checking(null);}
                    }
                    refreshOverlay();
                }
            }
            @Override public void failed(int code){
                if(request!=scoreCheckId)return;
                scoreCheckActive=false;
                if(scoreEditor==editor)editor.checked("확인 실패 · 화면 캡처 제한 ("+code+")");
            }
        });}catch(RuntimeException failure){scoreCheckActive=false;editor.checked("확인 실패 · 캡처 요청 오류");}
    }
    /**
     * Editor "숫자 학습" (1.0.16): one screenshot of the same game window, background removal of the current
     * rectangle, and the glyphs labelled with the digits the user typed (left to right). The game
     * receives no input; only this game's digit templates are written.
     */
    private void learnScoreDigits(String pkg,long epoch,int window,Rect bounds,ScoreRegion.Rect region,String digits){
        var editor=scoreEditor;
        if(editor==null||scoreCheckActive)return;
        if(region==null||!region.valid()){editor.checked("영역이 너무 작거나 큽니다");return;}
        if(digits==null||!digits.matches("\\d{1,7}")){editor.checked("숫자를 입력하세요");return;}
        loadScoreProfile(pkg,bounds);
        final String profile=scoreProfileKey;
        deathShot(pkg,epoch,window,bounds,false,bitmap->{
            if(!profile.equals(scoreProfileKey))return "학습 실패 · 게임 화면 변경";
            var c=ScoreRegion.crop(region,bitmap.getWidth(),bitmap.getHeight());
            if(c==null)return "영역이 너무 작습니다";
            var seg=segmentRegion(bitmap,c,region);
            var learned=learnDigits(seg,digits,true);
            if(!learned.ok())return "학습 안 함 · "+learned.message();
            var check=PixelDigits.read(seg,digitTemplates);
            String msg="학습 저장 · "+learned.added()+"글자 추가"+(learned.skipped()>0?", "+learned.skipped()+"글자는 이미 있음":"")
                +"\n숫자별 예시 "+digitTemplates.summary()+" · 템플릿으로 읽은 값 "+(check.reading().present()?check.reading().value():"-")
                +(seg.tooLarge()?"\n사각형이 숫자보다 너무 큼 · 숫자에 맞게 줄이세요":"");
            var current=scoreEditor;
            if(current!=null)current.learned(msg);
            return msg;
        });
    }
    /**
     * One screenshot of the same game window (same size) for the death-region editor. use() returns the
     * panel message, or null when it closed the editor (saved). The game receives no input.
     */
    private void deathShot(String pkg,long epoch,int window,Rect bounds,boolean save,java.util.function.Function<Bitmap,String> use){
        var editor=scoreEditor;
        if(editor==null||scoreCheckActive)return;
        var root=activeRoot(pkg);
        if(root==null||!valid(pkg,epoch,window)||!markerWindowSafe(pkg,root,bounds)){
            cancelScoreRequest();Session.status(editorName()+" 종료 · 게임 창 변경");refreshOverlay();return;
        }
        final long request=++scoreCheckId;
        scoreCheckActive=true;
        if(save)editor.saving(true,"저장 · 화면 확인 중");else editor.checking("확인 중 · 화면 읽는 중");
        java.util.function.Consumer<String> finish=message->{if(save)editor.saving(false,message);else editor.checked(message);};
        try{captureWindow(window,bounds,true,new Shot(){
            @Override public void done(Bitmap shot){
                Bitmap bitmap=shot;String message="화면 캡처 오류";
                try{
                    if(request!=scoreCheckId||scoreEditor!=editor)return;
                    var current=activeRoot(pkg);
                    if(!valid(pkg,epoch,window)||!markerWindowSafe(pkg,current,bounds)){
                        cancelScoreRequest();Session.status(editorName()+" 종료 · 게임 창 변경");return;
                    }
                    if(bitmap==null)return;
                    if(bitmap.getWidth()!=bounds.width()||bitmap.getHeight()!=bounds.height()){message="화면 크기 불일치";return;}
                    message=use.apply(bitmap);
                }catch(RuntimeException failure){message="화면 처리 오류";}
                finally{
                    if(bitmap!=null)bitmap.recycle();
                    if(request==scoreCheckId){scoreCheckActive=false;if(scoreEditor==editor)finish.accept(message);}
                    refreshOverlay();
                }
            }
            @Override public void failed(int code){
                if(request!=scoreCheckId)return;
                scoreCheckActive=false;
                if(scoreEditor==editor)finish.accept("화면 캡처 제한 ("+code+")");
            }
        });}catch(RuntimeException failure){scoreCheckActive=false;finish.accept("캡처 요청 오류");}
    }
    // ---- learning view (1.0.13, restored in 1.0.15) ----
    /** region==null (or the whole window) clears the view. A new view starts (or resumes) its own model namespace. */
    private void saveLearningView(String pkg,long epoch,int window,Rect bounds,ScoreRegion.Rect region){
        if(scoreEditor==null)return;
        var root=activeRoot(pkg);
        if(root==null||!valid(pkg,epoch,window)||!markerWindowSafe(pkg,root,bounds)){
            cancelScoreRequest();Session.status("학습 범위 종료 · 게임 창 변경");refreshOverlay();return;
        }
        if(region!=null&&!LearningView.valid(region)){scoreEditor.saving(false,"범위가 너무 작습니다 (가로·세로 10% 이상)");return;}
        var view=LearningView.normalize(region);
        String key=markerProfile(pkg,bounds);
        var prefs=getSharedPreferences("learn_view_v1",MODE_PRIVATE).edit();
        if(!(view==null?prefs.remove(key):prefs.putString(key,LearningView.encode(view))).commit()){scoreEditor.saving(false,"저장 실패 · 저장소 오류");return;}
        episodeMark(key,"범위");
        applyLearningView(view);
        cancelScoreRequest();ownership.human(SystemClock.elapsedRealtime());
        Session.status((view==null?"학습 범위 해제 · 전체":LearningView.label(view)+" 저장")+" · 범위별 모델로 학습 (다른 범위 모델은 보존) · "+(Session.paused?"일시정지 유지":"자동 학습 재개"));
        updateGrid(activeRoot(pkg));refreshOverlay();
    }
    /** Input meaning changed: drop in-flight transitions; stores reopen under the new namespace. */
    private void applyLearningView(ScoreRegion.Rect view){
        learningView=view;
        if(store!=null)store.save();
        store=null;profile="";
        clearTransition();
        if(tapStore!=null&&!tapBaseKey.isEmpty()){tapStore.save();tapStore=newStore(tapBaseKey+LearningView.suffix(view));}
        Session.board.view(LearningView.label(view));
    }
    /** Editor "확인": shows the 64x64 the AI would see for this rectangle (stretched), nothing is saved. */
    private String previewLearningView(ScoreRegion.Rect region,Bitmap bitmap){
        if(region!=null&&!LearningView.valid(region))return "범위가 너무 작습니다 (가로·세로 10% 이상)";
        var view=LearningView.normalize(region);
        var frame=visualFeatures(bitmap,view);
        var image=Bitmap.createBitmap(frame.pixels(),VisualEncoder.SIDE,VisualEncoder.SIDE,Bitmap.Config.ARGB_8888);
        if(scoreEditor!=null)scoreEditor.preview(image);else image.recycle();
        int[] box=LearningView.pixelBox(view,bitmap.getWidth(),bitmap.getHeight());
        return String.format(Locale.ROOT,"AI 입력 미리보기 64x64 (원본 %dx%dpx 를 늘려 맞춤) · %s · 맞으면 저장",box[2],box[3],LearningView.label(view));
    }
    private static DeathRegion.Image regionCut(Bitmap bitmap,ScoreRegion.Rect region){
        int w=bitmap.getWidth(),h=bitmap.getHeight();int[] box=DeathRegion.pixelBox(region,w,h);
        int[] px=new int[box[2]*box[3]];bitmap.getPixels(px,0,box[2],box[0],box[1],box[2],box[3]);
        return new DeathRegion.Image(px,box[2],box[3],box[0],box[1],w,h);
    }
    /** Template from the current rectangle; gameplay references end 1.5 s before the editor opened. */
    private DeathRegion.Outcome deathOutcome(ScoreRegion.Rect region,Bitmap bitmap){
        if(!DeathRegion.valid(region))return new DeathRegion.Outcome(null,DeathRegion.Reason.INVALID_REGION,Float.NaN,0);
        long cutoff=deathOpenAt-1500;
        var gridImages=new ArrayList<DeathRegion.Image>();for(var g:playGrids)if(g.at()<=cutoff)gridImages.add(gridImage(g.grid()));
        var shots=new ArrayList<DeathRegion.Image>();for(var p:playShots)if(p.at()<=cutoff)shots.add(p.image());
        // 1.0.17: frames of the screen shown when the editor opened (time spent on the death screen) are not gameplay.
        DeathRegion.Image open=screenImage(bitmap);
        DeathRegion.Image openGrid=deathOpenGrid!=null?gridImage(deathOpenGrid):open;
        gridImages.subList(DeathRegion.dwellStart(gridImages,openGrid),gridImages.size()).clear();
        shots.subList(DeathRegion.dwellStart(shots,open),shots.size()).clear();
        var grids=new ArrayList<int[]>();for(var g:gridImages)grids.add(g.px());
        return DeathRegion.create(region,regionCut(bitmap,region),deathOpenGrid,grids,shots);
    }
    /** Small whole-window copy of the editor screenshot (only for same-screen checks). */
    private static DeathRegion.Image screenImage(Bitmap bitmap){
        try{
            int w=64,h=Math.max(1,Math.round(64f*bitmap.getHeight()/bitmap.getWidth()));
            Bitmap small=Bitmap.createScaledBitmap(bitmap,w,h,true);
            int[] px=new int[w*h];small.getPixels(px,0,w,0,0,w,h);if(small!=bitmap)small.recycle();
            return DeathRegion.Image.whole(px,w,h);
        }catch(RuntimeException e){return null;}
    }
    private String saveDeathRegion(String pkg,Rect bounds,ScoreRegion.Rect region,Bitmap bitmap){
        var o=deathOutcome(region,bitmap);
        if(o.template()==null)return "등록 거절 · "+DeathRegion.refusal(o);
        try{DeathRegion.save(deathFile(markerProfile(pkg,bounds)),o.template());}
        catch(java.io.IOException|RuntimeException failure){return "저장 실패 · 저장소 오류";}
        var t=o.template();
        // The current death was not credited; mark it as already seen so it is not credited late.
        deathRegion=t;deathDistance=Float.NaN;deathWatch.clear();deathWatch.markDead();clearFastCredit();fastPending=null;scoreDeath.disarm();
        cancelScoreRequest();ownership.human(SystemClock.elapsedRealtime());
        Session.status(String.format(Locale.ROOT,"죽음 영역 등록[%s 판정, 기준 %.2f] · 연속 2회 일치 시 패배(-2) · %s",
            DeathRegion.sourceLabel(t.source()),t.threshold(),Session.paused?"일시정지 유지":"자동 학습 재개"));
        return null;
    }
    private String checkDeathRegion(ScoreRegion.Rect region,Bitmap bitmap){
        StringBuilder m=new StringBuilder();
        var t=deathRegion;
        if(t!=null){
            float d=shotDeathDistance(bitmap,t);
            m.append(String.format(Locale.ROOT,"등록 영역 지금 %s (기준 %.2f, 스크린샷 비교)",DeathRegion.judge(t,d),t.threshold()));
        }
        if(t==null||!t.region().equals(region)){
            var o=deathOutcome(region,bitmap);
            if(m.length()>0)m.append(" · ");
            if(o.template()!=null)m.append(String.format(Locale.ROOT,"이 사각형 등록 가능 · 최근 플레이와 최소 차이 %.2f · %s 판정 · 맞으면 저장",
                o.nearestPlay(),DeathRegion.sourceLabel(o.template().source())));
            else m.append("이 사각형 등록 불가 · ").append(DeathRegion.refusal(o));
        }
        return m.toString();
    }
    private void clearDeathRegion(String pkg,long epoch,int window,Rect bounds){
        if(scoreEditor==null)return;
        var root=activeRoot(pkg);
        if(root==null||!valid(pkg,epoch,window)||!markerWindowSafe(pkg,root,bounds)){
            cancelScoreRequest();Session.status(editorName()+" 종료 · 게임 창 변경");refreshOverlay();return;
        }
        var file=deathFile(markerProfile(pkg,bounds));
        if(file.exists()&&!file.delete()){scoreEditor.saving(false,"죽음 해제 실패 · 저장소 오류");return;}
        deathRegion=null;deathDistance=Float.NaN;deathWatch.clear();
        cancelScoreRequest();ownership.human(SystemClock.elapsedRealtime());
        Session.status("죽음 영역 해제");refreshOverlay();
    }
    private void showPixelPicker(){showPixelPicker(false);}
    private void showPixelPicker(boolean rawTap){
        int role=teaching.selected();long epoch=Session.epoch;
        String pkg=Session.target;int window=lastPixelWindow;
        if((!rawTap&&role==0)||evaluationMode||Session.paused||!Session.pilot||pixelPicker!=null||lastPixelFrame==null||lastPixelBounds==null||
            SystemClock.elapsedRealtime()-lastPixelAt>2400||!valid(pkg,epoch,window)){
            Session.status(rawTap?"최근 안전 화면 없음 · 게임 플레이 화면에서 다시 선택":"최근 안전 화면이 없습니다. 버튼 역할 선택 후 다시 길게 누르세요.");return;
        }
        var frame=lastPixelFrame;Rect bounds=new Rect(lastPixelBounds);
        android.widget.FrameLayout panel=new android.widget.FrameLayout(this);
        panel.setBackgroundColor(0xff202020);
        android.widget.ImageView image=new android.widget.ImageView(this);
        pickerBitmap=Bitmap.createBitmap(frame.pixels(),frame.width(),frame.height(),Bitmap.Config.ARGB_8888);
        image.setImageBitmap(pickerBitmap);image.setScaleType(android.widget.ImageView.ScaleType.FIT_CENTER);
        panel.addView(image,new android.widget.FrameLayout.LayoutParams(-1,-1));
        Button cancel=new Button(this);cancel.setText(rawTap?"취소 · 게임에서 터치해도 되는 지점 선택":"취소 · "+ControlTeaching.label(role)+" 아이콘을 화면에서 선택");
        var top=new android.widget.FrameLayout.LayoutParams(-1,-2,Gravity.TOP);panel.addView(cancel,top);
        cancel.setOnClickListener(v->{closePixelPicker();ownership.human(SystemClock.elapsedRealtime());});
        image.setOnTouchListener((view,event)->{
            if(event.getAction()!=android.view.MotionEvent.ACTION_UP)return true;
            float scale=Math.min(image.getWidth()/(float)frame.width(),image.getHeight()/(float)frame.height());
            if(scale<=0)return true;
            float x=(event.getX()-(image.getWidth()-frame.width()*scale)/2)/(frame.width()*scale);
            float y=(event.getY()-(image.getHeight()-frame.height()*scale)/2)/(frame.height()*scale);
            closePixelPicker();
            AccessibilityNodeInfo root=activeRoot(pkg);
            if(root==null||!valid(pkg,epoch,window)||!treeSafe(root,pkg))return true;
            Rect now=new Rect();root.getBoundsInScreen(now);
            int px=bounds.left+Math.round(x*(bounds.width()-1)),py=bounds.top+Math.round(y*(bounds.height()-1));
            Rect hit=new Rect(px-2,py-2,px+2,py+2);
            if(rawTap){
                if(now.equals(bounds)&&bounds.contains(hit)&&!overlapsOverlay(hit)&&tapLearning.approve(tapScope(pkg,window,bounds),x,y,touchInsets())){
                    teaching.cancel();refreshTeachButton();pending=null;credit.clear();strategy.clear();
                    if(tapStore!=null)tapStore.save();
                    tapGoals=new GoalSelector();tapTracker=new RewardModel.ProgressTracker();tapMetric="";tapPending=null;
                    tapBaseKey=pkg+"_"+bounds.width()+"x"+bounds.height()+"_tap_"+Math.round(x*100)+"_"+Math.round(y*100)+"_s64";
                    tapStore=newStore(tapBaseKey+LearningView.suffix(learningView));
                    Session.status("터치 게임 승인 · 잠시 후 자동 탐색");
                }else Session.status("터치 위치 등록 실패 · 다시 지정");
                ownership.human(SystemClock.elapsedRealtime());refreshOverlay();return true;
            }
            if(now.equals(bounds)&&bounds.contains(hit)&&clearHitRegion(window,hit)&&templates.approve(role,frame,x,y)){
                // Remove the selected teaching role without resetting existing ID approvals.
                teaching.cancel();refreshTeachButton();strategy.clear();pending=null;pendingTiming=-1;
                Session.status("픽셀 후보 등록 · 동일 패턴 3회 확인 후 사용");
            }else Session.status("픽셀 후보 불확실 또는 화면 변경 — 등록하지 않음");
            ownership.human(SystemClock.elapsedRealtime());return true;
        });
        var params=new WindowManager.LayoutParams(-1,-1,WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,PixelFormat.OPAQUE);
        try{
            pixelPicker=panel;getSystemService(WindowManager.class).addView(panel,params);
            handler.postDelayed(()->{if(pixelPicker==panel){closePixelPicker();ownership.human(SystemClock.elapsedRealtime());}},30_000);
            pending=null;credit.clear();queuedHuman.clear();queuedHumanEvents.clear();trainingRevision++;strategy.clear();pendingTiming=-1;generation++;
            resetTouchObservation();ownership.human(SystemClock.elapsedRealtime());
        }catch(RuntimeException e){closePixelPicker();}
    }
    private void closePixelPicker(){
        var old=pixelPicker;pixelPicker=null;
        if(old!=null)try{getSystemService(WindowManager.class).removeViewImmediate(old);}catch(RuntimeException ignored){}
        if(pickerBitmap!=null){pickerBitmap.recycle();pickerBitmap=null;}
    }
    // ---- 1.0.14 grid overlay and fixed status board ----
    /** Shows, moves or hides the grid with the game window (hidden while paused, picking or off). */
    private void updateGrid(AccessibilityNodeInfo root){
        if(!PauseRules.gridVisible(gridWanted,Session.paused,pixelPicker!=null,root!=null,!Session.target.isEmpty())){hideGrid();return;}
        Rect b=new Rect();root.getBoundsInScreen(b);
        loadScoreProfile(Session.target,b);
        if(grid==null)grid=new GridOverlay(this);
        // 1.0.15: with a learning view the grid draws the cells the AI actually sees (GridGeometry.area).
        var view=learningView;
        double[] cells=GridGeometry.area(b.left,b.top,b.right,b.bottom,view);
        if(grid.show(b,cells,fastEnabled()&&LearningView.blankRows(view)>0)){lastGridBounds=new Rect(b);lastGridArea=cells;}
        else{hideGrid();notice("그리드 표시 실패 · 오버레이 오류");}
    }
    /** 1.0.17: a refusal/failure the user must see: status line, board event and a short Toast. */
    private void notice(String message){
        Session.status(message);Session.board.event(message,System.currentTimeMillis());
        try{android.widget.Toast.makeText(this,message,android.widget.Toast.LENGTH_SHORT).show();}catch(RuntimeException ignored){}
    }
    private void hideGrid(){
        if(grid!=null&&grid.shown()){grid.hide();gridHiddenAt=SystemClock.elapsedRealtime();}
    }
    /**
     * True if the grid lines may be in this stream frame at a sampled pixel: the grid is (or was within
     * the last 300 ms) on screen and either drawn over other bounds than the frame's scope, or the stream
     * resolution is too low to keep every sample point clear of the lines (GridGeometry.safe).
     */
    private boolean gridDirty(ProjectionFeed.Frame f){
        boolean visible=grid!=null&&grid.shown();
        if(!visible&&(gridHiddenAt<0||f.at()-gridHiddenAt>300))return false;
        var sc=f.scope();Rect g=visible?grid.bounds():lastGridBounds;
        if(g==null||g.left!=sc.left()||g.top!=sc.top()||g.right!=sc.right()||g.bottom!=sc.bottom())return true;
        // 1.0.15: lines drawn for another learning view than the frame was sampled with.
        if(lastGridArea==null||!java.util.Arrays.equals(lastGridArea,GridGeometry.area(sc)))return true;
        return f.streamW()<=0||!GridGeometry.safe(sc,f.streamW(),f.streamH());
    }
    /** Grid lines or a moving own window may be in the frame (cells under a settled own window are already painted over). */
    private boolean frameDirty(ProjectionFeed.Frame f){return gridDirty(f)||ProjectionFeed.ownUnsettled(f);}
    private String gridLabel(){
        if(!gridWanted)return "꺼짐";
        if(grid==null||!grid.shown())return "켜짐 · 숨김("+(pixelPicker!=null?"픽셀 선택 중":"게임 창 대기")+")";
        String cells=learningView==null?"게임 창 전체":"학습 범위 안";
        if(!fastEnabled())return "켜짐 · 스크린샷 경로: "+cells+"을 64x64 로 축소한 칸(가림 없음) · 게임 창만 캡처라 선은 학습에 안 들어감";
        var f=ProjectionFeed.latest;
        boolean dirty=f!=null&&gridDirty(f);
        String why="칸이 좁아 선이 표본에 섞일 수 있음";
        if(dirty&&f.scope().view()!=null&&f.streamW()>0){
            boolean v=GridGeometry.viewSafe(f.scope(),f.streamW(),f.streamH()),w=GridGeometry.wholeSafe(f.scope(),f.streamW(),f.streamH());
            if(v&&!w)why="범위 선이 창 전체 표본(죽음 판정용)에 닿을 수 있음";
            else if(!v)why="범위 칸이 좁아 선이 표본에 섞일 수 있음";
        }
        int blank=LearningView.blankRows(learningView);
        return "켜짐 · 고속: "+cells+" 화면 공유 표본 칸(칸마다 2x2 점)"+(blank>0?" · 위 "+blank+"줄 가림=주황":"")+" · "
            +(f==null?"프레임 대기":dirty?why+" → 표시 중 고속 학습·고속 죽음 판정 건너뜀":"선과 표본점 분리 확인 → 학습·판정 정상");
    }
    private void refreshBoard(){
        var board=Session.board;
        board.grid(gridLabel());
        board.experience(ExperienceStore.usageText());
        board.rewardSettings(rewardSettings.label(markerLayout));
        board.view(Session.target.isEmpty()?"전체":LearningView.label(learningView));
        board.deathDelay(deathTimingPkg.isEmpty()?"게임 대기":deathTiming.label());
        board.fastOn(fastEnabled());
        if(episodes!=null){episodes.tick(System.currentTimeMillis());board.rounds(EpisodeLog.label(episodes.summary()));}
        else board.rounds(null);
        refreshGraph(false);
        board.deathNow(deathRegion==null?"":"현재 "+DeathRegion.judge(deathRegion,deathDistance)+String.format(Locale.ROOT," (기준 %.2f)",deathRegion.threshold()));
        if(boardText!=null){
            // 1.0.19: a heat / screen-off hold stays on top of the log, folded or not.
            String head=holdText==null?"":holdText+"\n";
            boardText.setText(head+(boardExpanded?board.render(System.currentTimeMillis()):board.collapsed()));
            if(boardToggle!=null)boardToggle.setText(boardExpanded?"접기":"펼치기");
            if(boardDelayRow!=null)boardDelayRow.setVisibility(boardExpanded?android.view.View.VISIBLE:android.view.View.GONE);
        }
    }
    private Button small(String label,android.view.View.OnClickListener click){
        Button b=new Button(this);b.setText(label);b.setTextSize(11);b.setMinWidth(0);b.setMinimumWidth(0);b.setMinHeight(0);b.setMinimumHeight(0);
        b.setPadding(12,4,12,4);b.setOnClickListener(click);return b;
    }
    // ---- 1.0.19 overlay: one floating button, its menu (every former overlay button) and a movable log window ----
    private static final String OVERLAY_PREFS="overlay_v1";
    private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private WindowManager.LayoutParams overlayParams(int x,int y){
        var p=new WindowManager.LayoutParams(-2,-2,WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE|WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,PixelFormat.TRANSLUCENT);
        // Raw screen coordinates (same as the game bounds, gestures and the stream scope).
        p.gravity=Gravity.TOP|Gravity.LEFT;p.x=x;p.y=y;
        p.layoutInDisplayCutoutMode=WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;p.setFitInsetsTypes(0);
        return p;
    }
    /** Whole display in raw pixels (current rotation / fold state), the space our windows are placed in. */
    private Rect screenBounds(){
        android.graphics.Point size=new android.graphics.Point();
        var display=getSystemService(android.hardware.display.DisplayManager.class).getDisplay(Display.DEFAULT_DISPLAY);
        if(display!=null)display.getRealSize(size);
        if(size.x<=0||size.y<=0){var m=getResources().getDisplayMetrics();size.set(m.widthPixels,m.heightPixels);}
        return new Rect(0,0,size.x,size.y);
    }
    private boolean ensureOverlay(){
        if(overlay!=null&&launchButton==null)return true;
        if(overlay!=null)removeOverlay();
        var prefs=getSharedPreferences(OVERLAY_PREFS,MODE_PRIVATE);
        Rect screen=screenBounds();
        int size=dp(46);
        floatButton=new android.widget.TextView(this);floatButton.setText("AI");floatButton.setTextSize(13);floatButton.setTextColor(0xffffffff);
        floatButton.setGravity(Gravity.CENTER);floatButton.setContentDescription("게임 AI 메뉴 (길게 눌러 이동)");
        floatShape=new android.graphics.drawable.GradientDrawable();floatShape.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        floatShape.setStroke(dp(2),0xccffffff);floatButton.setBackground(floatShape);
        var frame=new android.widget.FrameLayout(this);
        frame.addView(floatButton,new android.widget.FrameLayout.LayoutParams(size,size));
        int[] at=OwnOverlays.clamp(prefs.getInt("float_x",screen.width()-size-dp(4)),prefs.getInt("float_y",dp(96)),size,size,screen.width(),screen.height());
        floatParams=overlayParams(at[0],at[1]);
        dragOnLongPress(floatButton,frame,floatParams,"float_x","float_y",this::toggleMenu);
        try{getSystemService(WindowManager.class).addView(frame,floatParams);overlay=frame;}
        catch(RuntimeException e){floatButton=null;floatShape=null;return false;}
        logVisible=prefs.getBoolean("log_visible",true);
        if(logVisible)showLog();
        graphVisible=prefs.getBoolean("graph_visible",false);graphRange=prefs.getInt("graph_range",500);
        if(graphVisible)showGraph();
        lastScreen=new Rect(screen);
        refreshOverlay();publishOwnRects();
        return true;
    }
    /** The fixed-item board (folded to one line by default); long press anywhere on its text moves it. */
    private void showLog(){
        if(logPanel!=null||overlay==null)return;
        var prefs=getSharedPreferences(OVERLAY_PREFS,MODE_PRIVATE);
        var panel=new LinearLayout(this);panel.setOrientation(LinearLayout.VERTICAL);
        var head=new LinearLayout(this);head.setBackgroundColor(0xcc202020);
        boardText=new android.widget.TextView(this);boardText.setTextSize(10);boardText.setTextColor(0xffffffff);boardText.setMaxWidth(dp(300));
        boardText.setPadding(8,4,8,4);
        boardToggle=small("펼치기",v->{boardExpanded=!boardExpanded;refreshBoard();publishOwnRectsSoon();});
        head.addView(boardToggle);head.addView(boardText);
        boardDelayRow=new LinearLayout(this);boardDelayRow.setBackgroundColor(0xcc202020);
        boardDelayRow.addView(small("연출 -0.1s",v->adjustDeathDelay(-100)));
        boardDelayRow.addView(small("연출 +0.1s",v->adjustDeathDelay(100)));
        boardDelayRow.addView(small("연출 자동",v->adjustDeathDelay(0)));
        boardDelayRow.setVisibility(android.view.View.GONE);
        panel.addView(head);panel.addView(boardDelayRow);
        Rect screen=screenBounds();
        logParams=overlayParams(Math.max(0,prefs.getInt("log_x",0)),Math.max(0,prefs.getInt("log_y",dp(32))));
        int[] at=OwnOverlays.clamp(logParams.x,logParams.y,dp(120),dp(30),screen.width(),screen.height());logParams.x=at[0];logParams.y=at[1];
        // Short tap on the text folds/unfolds, long press drags the window.
        dragOnLongPress(boardText,panel,logParams,"log_x","log_y",()->{boardExpanded=!boardExpanded;refreshBoard();publishOwnRectsSoon();});
        try{getSystemService(WindowManager.class).addView(panel,logParams);logPanel=panel;}
        catch(RuntimeException e){boardText=null;boardToggle=null;boardDelayRow=null;return;}
        refreshBoard();publishOwnRectsSoon();
    }
    private void hideLog(){
        var old=logPanel;logPanel=null;boardText=null;boardToggle=null;boardDelayRow=null;logParams=null;
        if(old!=null)try{getSystemService(WindowManager.class).removeView(old);}catch(RuntimeException ignored){}
        publishOwnRectsSoon();
    }
    private void setLogVisible(boolean visible){
        logVisible=visible;getSharedPreferences(OVERLAY_PREFS,MODE_PRIVATE).edit().putBoolean("log_visible",visible).apply();
        if(visible)showLog();else hideLog();
        // Hidden or shown, the board keeps recording (Session.board); showing it again shows everything kept.
        Session.board.event(visible?"로그 켬":"로그 끔",System.currentTimeMillis());
        refreshOverlay();
    }
    /**
     * Long press (OwnOverlays.LONG_PRESS_MS) on handle starts dragging window; a short tap that did not move
     * runs tap. The position is clamped to the screen and saved (x/y keys in overlay_v1).
     */
    @android.annotation.SuppressLint("ClickableViewAccessibility")
    private void dragOnLongPress(android.view.View handle,android.view.View window,WindowManager.LayoutParams p,String keyX,String keyY,Runnable tap){
        handle.setOnTouchListener(new android.view.View.OnTouchListener(){
            float downX,downY;int startX,startY;boolean dragging,moved;
            final Runnable lift=()->{dragging=true;handle.setAlpha(.6f);};
            @Override public boolean onTouch(android.view.View v,android.view.MotionEvent e){
                switch(e.getActionMasked()){
                    case android.view.MotionEvent.ACTION_DOWN:
                        downX=e.getRawX();downY=e.getRawY();startX=p.x;startY=p.y;dragging=false;moved=false;
                        handler.postDelayed(lift,OwnOverlays.LONG_PRESS_MS);return true;
                    case android.view.MotionEvent.ACTION_MOVE:
                        if(!dragging){
                            if(Math.abs(e.getRawX()-downX)>OwnOverlays.TOUCH_SLOP||Math.abs(e.getRawY()-downY)>OwnOverlays.TOUCH_SLOP){moved=true;handler.removeCallbacks(lift);}
                            return true;
                        }
                        Rect screen=screenBounds();
                        int[] at=OwnOverlays.clamp(startX+Math.round(e.getRawX()-downX),startY+Math.round(e.getRawY()-downY),window.getWidth(),window.getHeight(),screen.width(),screen.height());
                        p.x=at[0];p.y=at[1];
                        try{getSystemService(WindowManager.class).updateViewLayout(window,p);}catch(RuntimeException ignored){}
                        if(window==overlay&&menuPanel!=null)placeMenu();
                        ProjectionFeed.ownChangedAt=SystemClock.elapsedRealtime();
                        return true;
                    case android.view.MotionEvent.ACTION_UP:
                        handler.removeCallbacks(lift);handle.setAlpha(1f);
                        if(dragging){
                            getSharedPreferences(OVERLAY_PREFS,MODE_PRIVATE).edit().putInt(keyX,p.x).putInt(keyY,p.y).apply();
                            publishOwnRectsSoon();
                        }else if(!moved&&e.getEventTime()-e.getDownTime()<OwnOverlays.LONG_PRESS_MS){v.performClick();tap.run();}
                        dragging=false;return true;
                    case android.view.MotionEvent.ACTION_CANCEL:
                        handler.removeCallbacks(lift);handle.setAlpha(1f);
                        if(dragging){getSharedPreferences(OVERLAY_PREFS,MODE_PRIVATE).edit().putInt(keyX,p.x).putInt(keyY,p.y).apply();publishOwnRectsSoon();}
                        dragging=false;return true;
                    default:return true;
                }
            }
        });
    }
    // ---- 1.0.22 round history: one record per finished round, per game profile, kept in files/episodes_v1 ----
    private java.io.File episodeFile(String key){
        return new java.io.File(new java.io.File(getFilesDir(),"episodes_v1"),key.replaceAll("[^A-Za-z0-9._-]","_")+".bin");
    }
    /** Switches the round history to this game profile (reads its file once). */
    private void loadEpisodes(String key){
        if(key==null||key.isEmpty()||key.equals(episodesKey))return;
        EpisodeLog log;
        var file=episodeFile(key);
        try(var in=file.exists()?new java.io.FileInputStream(file):null){log=EpisodeLog.read(in);}
        catch(java.io.IOException|RuntimeException e){log=new EpisodeLog();}
        episodes=log;episodesKey=key;episodeShown=null;graphVersion=-1;
        refreshGraph(true);
    }
    private void episodeScore(String pkg,Rect bounds,Integer value){
        if(pkg==null||bounds==null||bounds.isEmpty())return;
        loadEpisodes(markerProfile(pkg,bounds));
        if(episodes==null)return;
        episodes.score(value,System.currentTimeMillis());
        if(value!=null)episodeShown=value;
    }
    /** A round ended (any confirmed loss); duplicates of one death are dropped by EpisodeLog. */
    private void episodeEnd(String cause){
        var log=episodes;String key=episodesKey;
        if(log==null||key.isEmpty())return;
        var e=log.end(System.currentTimeMillis(),cause,episodeShown);
        if(e==null)return;
        log.fileRounds(log.fileRounds()+1);
        boolean compact=EpisodeLog.needsCompaction(log.fileRounds());
        byte[] data=compact?log.encodeAll():EpisodeLog.encode(e);
        if(compact)log.fileRounds(log.size());
        writeEpisodes(key,data,!compact);
        Session.board.rounds(EpisodeLog.label(log.summary()));
        refreshGraph(false);
    }
    private void episodeMark(String key,String label){
        if(key==null||key.isEmpty())return;
        loadEpisodes(key);
        var log=episodes;
        if(log==null||!key.equals(episodesKey))return;
        writeEpisodes(key,EpisodeLog.encode(log.mark(System.currentTimeMillis(),label)),true);
        refreshGraph(false);
    }
    private void writeEpisodes(String key,byte[] data,boolean append){
        var file=episodeFile(key);
        try{episodeIo.execute(()->{
            try{
                var dir=file.getParentFile();if(dir!=null&&!dir.isDirectory()&&!dir.mkdirs())return;
                if(append){try(var out=new java.io.FileOutputStream(file,true)){out.write(data);}}
                else{
                    var tmp=new java.io.File(file.getPath()+".tmp");
                    try(var out=new java.io.FileOutputStream(tmp)){out.write(data);out.getFD().sync();}
                    if(!tmp.renameTo(file)){tmp.delete();}
                }
            }catch(java.io.IOException|RuntimeException ignored){}
        });}catch(RuntimeException ignored){}
    }
    /** 기록 초기화: round history and marks of this game only; models and experience are untouched. */
    private void clearEpisodes(){
        var log=episodes;String key=episodesKey;
        if(log==null||key.isEmpty()){notice("그래프 · 게임 화면 확인 후 다시");return;}
        log.clear();episodeShown=null;
        var file=episodeFile(key);
        try{episodeIo.execute(()->{try{file.delete();}catch(RuntimeException ignored){}});}catch(RuntimeException ignored){}
        Session.board.rounds(EpisodeLog.label(log.summary()));
        Session.board.event("판 기록 초기화",System.currentTimeMillis());
        refreshGraph(true);
    }
    private void setGraphVisible(boolean visible){
        graphVisible=visible;getSharedPreferences(OVERLAY_PREFS,MODE_PRIVATE).edit().putBoolean("graph_visible",visible).apply();
        if(visible)showGraph();else hideGraph();
        Session.board.event(visible?"그래프 켬":"그래프 끔",System.currentTimeMillis());
        refreshOverlay();
    }
    /** Movable graph window (long press on the graph drags it); AI keeps playing and learning while it is open. */
    private void showGraph(){
        if(graphPanel!=null||overlay==null)return;
        var prefs=getSharedPreferences(OVERLAY_PREFS,MODE_PRIVATE);
        var panel=new LinearLayout(this);panel.setOrientation(LinearLayout.VERTICAL);
        var head=new LinearLayout(this);head.setBackgroundColor(0xcc202020);
        graphRecent=small("최근500",v->setGraphRange(500));
        graphAll=small("전체",v->setGraphRange(0));
        graphReset=small("초기화",v->{
            long now=SystemClock.elapsedRealtime();
            if(graphResetArmed>0&&now-graphResetArmed<=4000){graphResetArmed=0;graphReset.setText("초기화");clearEpisodes();return;}
            graphResetArmed=now;graphReset.setText("정말 초기화?");
            final var b=graphReset;handler.postDelayed(()->{if(graphReset==b&&graphResetArmed==now){graphResetArmed=0;b.setText("초기화");}},4000);
        });
        var close=small("닫기",v->setGraphVisible(false));
        for(var b:new Button[]{graphRecent,graphAll,graphReset,close})head.addView(b);
        graphView=new EpisodeGraphView(this);
        panel.addView(head);panel.addView(graphView,new LinearLayout.LayoutParams(dp(280),dp(150)));
        Rect screen=screenBounds();
        graphParams=overlayParams(prefs.getInt("graph_x",0),prefs.getInt("graph_y",screen.height()/2));
        int[] at=OwnOverlays.clamp(graphParams.x,graphParams.y,dp(280),dp(180),screen.width(),screen.height());graphParams.x=at[0];graphParams.y=at[1];
        dragOnLongPress(graphView,panel,graphParams,"graph_x","graph_y",()->{});
        try{getSystemService(WindowManager.class).addView(panel,graphParams);graphPanel=panel;}
        catch(RuntimeException e){graphView=null;graphReset=null;graphRecent=null;graphAll=null;graphParams=null;return;}
        refreshGraph(true);publishOwnRectsSoon();
    }
    private void hideGraph(){
        var old=graphPanel;graphPanel=null;graphView=null;graphReset=null;graphRecent=null;graphAll=null;graphParams=null;graphResetArmed=0;
        if(old!=null)try{getSystemService(WindowManager.class).removeView(old);}catch(RuntimeException ignored){}
        publishOwnRectsSoon();
    }
    private void setGraphRange(int count){
        graphRange=count;getSharedPreferences(OVERLAY_PREFS,MODE_PRIVATE).edit().putInt("graph_range",count).apply();
        refreshGraph(true);
    }
    /** Redraws the graph when the history changed (or force). */
    private void refreshGraph(boolean force){
        var view=graphView;
        if(view==null)return;
        var log=episodes;
        int v=log==null?-2:log.version();
        if(!force&&v==graphVersion)return;
        graphVersion=v;
        if(graphRecent!=null)graphRecent.setEnabled(graphRange!=500);
        if(graphAll!=null)graphAll.setEnabled(graphRange!=0);
        if(log==null){view.show(null,List.of(),"판 기록 · 게임 화면 대기");return;}
        view.show(log.range(graphRange),log.marks(),EpisodeLog.label(log.summary())+(graphRange>0?" · 최근 "+graphRange+"판":" · 전체"));
    }
    private void toggleMenu(){if(resetBusy)return;if(menuPanel!=null)closeMenu();else openMenu();}
    /** Opens the menu: AI control and learning stop while it is open (OwnOverlays.MenuHold remembers the user's pause). */
    /**
     * 1.0.23 "직접 플레이(시연)": the AI stops operating (ownership never ready) and keeps observing; human
     * touches become demonstrations through the before/after frames (fast imitation) and clicked buttons.
     * Turning it off resumes after the usual quiet time. Session-scoped (a new session starts without it).
     */
    private void setDemo(boolean on){
        long now=SystemClock.elapsedRealtime();
        ownership.demo(on,now);
        if(on){fastPending=null;clearFastCredit();pending=null;generation++;control("시연 모드",TouchWatch.demoLabel(fastDemos));}
        Session.board.event(on?"시연 모드 켬 · AI 조작 안 함":"시연 모드 끔 · "+String.format(Locale.ROOT,"%.1f초 후 AI 재개",Ownership.QUIET_MS/1000.0),System.currentTimeMillis());
        Session.status(on?"시연 모드 · 직접 플레이하면 학습":"AI 재개 대기");
    }
    /** 1x1 transparent watcher in the top-left corner; NOT_TOUCH_MODAL so every touch elsewhere goes to the game. */
    private void ensureTouchWatch(){
        boolean wanted=!Session.target.isEmpty();
        if(!wanted){removeTouchWatch();return;}
        if(touchWatchView!=null)return;
        var v=new android.view.View(this);
        v.setOnTouchListener((view,ev)->{
            // Our own windows report real coordinates (other apps report 0,0): a touch on our button/menu/log is not game play.
            if(ev.getActionMasked()==android.view.MotionEvent.ACTION_OUTSIDE&&!TouchWatch.onOwn(ev.getRawX(),ev.getRawY(),ownRects()))
                humanTouchCandidate(SystemClock.elapsedRealtime());
            return false;
        });
        var p=new WindowManager.LayoutParams(1,1,WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE|WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL|WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH
                |WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,PixelFormat.TRANSLUCENT);
        p.gravity=Gravity.TOP|Gravity.START;p.x=0;p.y=0;p.setTitle("GameAI touch watch");
        try{getSystemService(WindowManager.class).addView(v,p);touchWatchView=v;}catch(RuntimeException ignored){touchWatchView=null;}
    }
    private void removeTouchWatch(){
        var v=touchWatchView;touchWatchView=null;touchWatch.clear();
        if(v!=null)try{getSystemService(WindowManager.class).removeViewImmediate(v);}catch(RuntimeException ignored){}
    }
    /** An outside touch: ours (a stroke we just dispatched) or a human one, which takes control right away. */
    private void humanTouchCandidate(long now){
        if(!touchWatch.human(now))return;
        if(Session.target.isEmpty()||activeEpoch!=Session.epoch||Session.paused||pixelPicker!=null||editorOpen()||menuPanel!=null)return;
        humanTouches++;
        ownership.human(now);
        if(fastEnabled()){
            fastPending=null;clearFastCredit();fastQueue.removeIf(t->!t.lesson());fastRevision++;
            // Fast imitation: the frame now is "before"; a frame after the assumed release is "after".
            var gate=fastGate;
            if(gate!=null&&fastInput!=null&&now-gate.capturedAt()<=FastGateRule.EXTENDED){
                fastHumanBeforeInput=fastInput;fastHumanGate=gate;fastHumanAt=now+TouchWatch.RELEASE;fastHumanEnded=true;
            }
        }else{
            canvasPending=null;canvas.interrupt();tapPending=null;strategy.clear();pendingTiming=-1;
            if(evaluation!=null)evaluation.human();credit.clear();if(store!=null)store.review.human();pending=null;generation++;
        }
        if(ownership.demo())control("시연 모드",TouchWatch.demoLabel(fastDemos));
        else control("사람 조작 감지",TouchWatch.label(now,now));
    }
    private void openMenu(){
        if(menuPanel!=null||overlay==null||Session.target.isEmpty())return;
        menuHold.open(Session.paused);
        if(!Session.paused){Session.paused=true;applyPause();}
        var panel=new LinearLayout(this);panel.setOrientation(LinearLayout.VERTICAL);panel.setBackgroundColor(0xe6202020);panel.setPadding(dp(4),dp(4),dp(4),dp(4));
        var title=new android.widget.TextView(this);title.setTextSize(11);title.setTextColor(0xffffffff);title.setPadding(dp(4),0,dp(4),dp(2));
        title.setText("메뉴 열림 · AI 잠시 멈춤 (닫으면 이전 상태로) · "+StreamPause.label(streamRunning()));
        panel.addView(title);
        pauseButton=menuButton("AI 중지",v->{menuHold.toggleWanted();closeMenu();});
        markerButton=menuButton("버튼 지정",v->{closeMenu();toggleMarkerEditor();});
        scoreButton=menuButton("점수 지정",v->{closeMenu();openRegionEditor(EditorPurpose.SCORE);});
        deathButton=menuButton("죽음 등록",v->{closeMenu();openRegionEditor(EditorPurpose.DEATH);});
        viewButton=menuButton("학습 범위",v->{closeMenu();openRegionEditor(EditorPurpose.VIEW);});
        gridButton=menuButton("그리드",v->toggleGrid());
        logButton=menuButton("로그 끄기",v->setLogVisible(!logVisible));
        var close=menuButton("닫기",v->closeMenu());
        graphButton=menuButton(graphVisible?"그래프 끄기":"그래프 켜기",v->setGraphVisible(!graphVisible));
        var rewards=menuButton("보상 설정",v->showRewardSettings());
        demoButton=menuButton(ownership.demo()?"시연 끝내기":"직접 플레이(시연)",v->{setDemo(!ownership.demo());closeMenu();});
        var reset=menuButton("이 게임 학습 초기화",v->showLearningReset());
        var row1=new LinearLayout(this);row1.addView(pauseButton);row1.addView(markerButton);
        var row2=new LinearLayout(this);row2.addView(scoreButton);row2.addView(deathButton);
        var row3=new LinearLayout(this);row3.addView(viewButton);row3.addView(gridButton);
        var row4=new LinearLayout(this);row4.addView(rewards);row4.addView(logButton);
        var row5=new LinearLayout(this);row5.addView(graphButton);row5.addView(demoButton);
        var row6=new LinearLayout(this);row6.addView(reset);row6.addView(close);
        for(var r:new LinearLayout[]{row1,row2,row3,row4,row5,row6})panel.addView(r);
        if(streamEligible()&&!streamRunning()&&consentWait==null){
            var row7=new LinearLayout(this);
            row7.addView(menuButton("화면공유 켜기",v->{closeMenu();requestStream(false);}));
            panel.addView(row7);
        }
        menuParams=overlayParams(0,0);
        try{getSystemService(WindowManager.class).addView(panel,menuParams);menuPanel=panel;}
        catch(RuntimeException e){menuPanel=null;closeMenu();notice("메뉴 표시 실패 · 오버레이 오류");return;}
        panel.post(this::placeMenu);
        Session.status("메뉴 열림 · AI 잠시 멈춤");Session.board.event("메뉴 열림 · AI 잠시 멈춤",System.currentTimeMillis());
        refreshOverlay();publishOwnRectsSoon();
    }
    /**
     * 1.0.21 reward settings of this game, shown in the menu window (AI stays paused as with the menu):
     * score per point, death penalty, wait reward and every button direction, each with -/+ 0.1.
     * Saving changes only rewards (no model key changes, learning continues with the same model).
     */
    private void showRewardSettings(){
        var panel=menuPanel;
        if(panel==null)return;
        final String profile=scoreProfileKey;
        if(profile==null||profile.isEmpty()){notice("보상 설정 · 게임 화면 확인 후 다시 여세요");return;}
        final int[] values={rewardSettings.score(),rewardSettings.death(),rewardSettings.waiting()};
        final MarkerLayout markers=profile.equals(markerKey)?markerLayout:new MarkerLayout();
        final var buttons=new java.util.ArrayList<byte[]>();
        for(var m:markers.markers())buttons.add(m.rewards());
        panel.removeAllViews();
        var title=new android.widget.TextView(this);title.setTextSize(12);title.setTextColor(0xffffffff);title.setPadding(dp(4),0,dp(4),dp(2));
        title.setText("보상 설정 · 이 게임만 · AI 잠시 멈춤");panel.addView(title);
        var list=new LinearLayout(this);list.setOrientation(LinearLayout.VERTICAL);
        rewardRow(list,"점수 1점당",()->values[0],v->values[0]=v,RewardSettings.SCORE_MIN,RewardSettings.SCORE_MAX);
        rewardRow(list,"죽음 벌점",()->values[1],v->values[1]=v,RewardSettings.DEATH_MIN,RewardSettings.DEATH_MAX);
        rewardRow(list,"대기",()->values[2],v->values[2]=v,RewardSettings.WAIT_MIN,RewardSettings.WAIT_MAX);
        var ms=markers.markers();
        if(ms.isEmpty()){
            var none=new android.widget.TextView(this);none.setTextSize(11);none.setTextColor(0xffbbbbbb);none.setPadding(dp(4),dp(2),dp(4),dp(2));
            none.setText("버튼 없음 · 버튼 지정에서 추가");list.addView(none);
        }
        for(int k=0;k<ms.size();k++){
            final int marker=k;var kind=ms.get(k).kind();
            for(int i=0;i<kind.directions.length;i++){
                final int dir=i;
                rewardRow(list,"버튼 "+(k+1)+MarkerLayout.symbol(kind,i),()->buttons.get(marker)[dir],
                    v->buttons.get(marker)[dir]=(byte)(int)v,MarkerLayout.REWARD_MIN,MarkerLayout.REWARD_MAX);
            }
        }
        var scroll=new android.widget.ScrollView(this);scroll.addView(list);
        Rect screen=screenBounds();
        panel.addView(scroll,new LinearLayout.LayoutParams(dp(260),Math.min(dp(44)*(3+Math.max(1,markers.slots())),Math.max(dp(140),screen.height()/2))));
        var actions=new LinearLayout(this);
        var save=menuButton("저장",v->{
            var next=new RewardSettings(values[0],values[1],values[2]);
            getSharedPreferences(REWARD_PREFS,MODE_PRIVATE).edit().putString(profile,next.encode()).apply();
            if(profile.equals(scoreProfileKey))rewardSettings=next;
            if(markers.count()>0&&profile.equals(markerKey)&&markerLayout==markers){
                var updated=markers.withRewards(buttons);
                if(getSharedPreferences("markers_v1",MODE_PRIVATE).edit().putString(profile,updated.encode()).commit())markerLayout=updated;
            }
            Session.board.event("보상 설정 저장 · "+rewardSettings.label(markerLayout),System.currentTimeMillis());
            episodeMark(profile,"보상");
            refreshBoard();closeMenu();
        });
        var cancel=menuButton("취소",v->closeMenu());
        actions.addView(save);actions.addView(cancel);panel.addView(actions);
        panel.post(this::placeMenu);
    }
    /**
     * 1.0.24 "이 게임 학습 초기화" (in the menu window, AI stays paused): states what is deleted and what is
     * kept, lets the user keep the graph history and choose all learning views or only the current one,
     * and needs a second press within 4 seconds.
     */
    private void showLearningReset(){
        var panel=menuPanel;
        if(panel==null||resetBusy)return;
        final String target=scoreProfileKey;
        if(!LearningReset.validProfile(target)){notice("학습 초기화 · 게임 화면 확인 후 다시 여세요");return;}
        final String current=LearningView.suffix(learningView);
        var views=LearningReset.views(getFilesDir(),new java.io.File(getDataDir(),"shared_prefs"),target);
        panel.removeAllViews();
        var title=new android.widget.TextView(this);title.setTextSize(12);title.setTextColor(0xffffffff);title.setPadding(dp(4),0,dp(4),dp(2));
        title.setText("이 게임 학습 초기화 · AI 잠시 멈춤");panel.addView(title);
        var list=new LinearLayout(this);list.setOrientation(LinearLayout.VERTICAL);
        var body=new android.widget.TextView(this);body.setTextSize(11);body.setTextColor(0xffdddddd);body.setPadding(dp(4),0,dp(4),dp(4));
        body.setText(LearningReset.explanation()+"\n되돌릴 수 없습니다. 끝나면 메뉴를 열기 전 상태로 돌아갑니다.");list.addView(body);
        var graph=new android.widget.CheckBox(this);graph.setText("그래프 기록(판 기록)도 지우기");graph.setTextColor(0xffffffff);graph.setTextSize(12);graph.setChecked(true);
        list.addView(graph);
        var all=new android.widget.RadioButton(this);all.setText("이 게임의 모든 학습 범위 모델");
        var only=new android.widget.RadioButton(this);only.setText("현재 범위만 · "+LearningView.label(learningView));
        var scope=new android.widget.RadioGroup(this);
        for(var r:new android.widget.RadioButton[]{all,only}){r.setTextColor(0xffffffff);r.setTextSize(12);r.setId(android.view.View.generateViewId());scope.addView(r);}
        scope.check(all.getId());
        boolean others=false;for(var v:views)if(!v.equals(current))others=true;
        if(others||!current.isEmpty())list.addView(scope);
        var scroll=new android.widget.ScrollView(this);scroll.addView(list);
        Rect screen=screenBounds();
        panel.addView(scroll,new LinearLayout.LayoutParams(dp(280),Math.max(dp(160),Math.min(dp(300),screen.height()/2))));
        var actions=new LinearLayout(this);
        final long[] armed={0};
        final Button[] go=new Button[1];
        go[0]=menuButton("초기화",v->{
            long now=SystemClock.elapsedRealtime();
            if(armed[0]>0&&now-armed[0]<=4000){
                armed[0]=0;runLearningReset(target,only.isChecked()?current:null,graph.isChecked());return;
            }
            armed[0]=now;go[0].setText("정말 초기화? 다시 누르기");
            handler.postDelayed(()->{if(armed[0]==now){armed[0]=0;go[0].setText("초기화");}},4000);
        });
        var cancel=menuButton("취소",v->closeMenu());
        actions.addView(go[0]);actions.addView(cancel);panel.addView(actions);
        panel.post(this::placeMenu);
    }
    /**
     * Stops control and learning, discards the open stores of this game without saving, then deletes the
     * files on the model io thread: every save queued before the discard runs first on that thread, and
     * nothing is reopened (tick/fastTick wait on resetBusy) until the deletion is done.
     */
    private void runLearningReset(String target,String view,boolean graph){
        if(resetBusy||!LearningReset.validProfile(target))return;
        resetBusy=true;
        var panel=menuPanel;
        if(panel!=null){
            panel.removeAllViews();
            var t=new android.widget.TextView(this);t.setTextSize(12);t.setTextColor(0xffffffff);t.setPadding(dp(8),dp(8),dp(8),dp(8));
            t.setText("학습 초기화 중 · AI 조작·학습 멈춤");panel.addView(t);panel.post(this::placeMenu);
        }
        generation++;trainingRevision++;
        if(store!=null&&LearningReset.owns(target,store.key(),view)){store.discard();store=null;profile="";}
        if(canvasStore!=null&&LearningReset.owns(target,canvasStore.key(),view)){canvasStore.discard();canvasStore=null;}
        if(tapStore!=null&&LearningReset.owns(target,tapStore.key(),view)){tapStore.discard();tapStore=null;}
        if(fastStore!=null&&LearningReset.owns(target,fastStore.key,view)){fastStore.discard();fastStore=null;fastKey="";}
        flush();
        queuedHuman.clear();queuedHumanEvents.clear();
        if(graph&&target.equals(episodesKey)&&episodes!=null){
            episodes.clear();episodeShown=null;Session.board.rounds(EpisodeLog.label(episodes.summary()));refreshGraph(true);
        }
        Session.status("학습 초기화 중 · AI 조작·학습 멈춤");
        Session.board.event("학습 초기화 시작"+(view==null?" · 모든 범위":" · 현재 범위만")+(graph?" · 그래프 기록 포함":""),System.currentTimeMillis());
        final java.io.File filesDir=getFilesDir(),prefsDir=new java.io.File(getDataDir(),"shared_prefs");
        try{fastIo.execute(()->{
            long bytes=0;String error=null;
            try{
                ExperienceStore.drain(); // discarded experience stores have closed their files
                var plan=LearningReset.plan(filesDir,prefsDir,target,view,false);
                for(var name:plan.prefs()){
                    bytes+=LearningReset.size(new java.io.File(prefsDir,name+".xml"));
                    getSharedPreferences(name,MODE_PRIVATE).edit().clear().commit();
                    deleteSharedPreferences(name);
                }
                bytes+=LearningReset.delete(plan);
                for(var d:plan.dirs())if(d.exists())error="일부 파일 삭제 실패";
                if(graph){
                    var files=LearningReset.plan(filesDir,prefsDir,target,view,true).files();
                    bytes+=episodeIo.submit(()->LearningReset.delete(new LearningReset.Plan(List.of(),List.of(),files))).get(30,java.util.concurrent.TimeUnit.SECONDS);
                }
            }catch(Exception e){error="저장소 오류";android.util.Log.w("GameAIAgent","Learning reset failed",e);}
            try{ExperienceStore.rescan();}catch(RuntimeException ignored){}
            final long removed=bytes;final String failure=error;
            handler.post(()->finishLearningReset(target,graph,removed,failure));
        });}catch(java.util.concurrent.RejectedExecutionException stopped){resetBusy=false;}
    }
    private void finishLearningReset(String target,boolean graph,long bytes,String error){
        resetBusy=false;
        String message=LearningReset.done(bytes)+(error==null?"":" · "+error);
        Session.board.event(message,System.currentTimeMillis());
        if(!graph)episodeMark(target,"초기화");
        else if(target.equals(episodesKey)&&episodes!=null){Session.board.rounds(EpisodeLog.label(episodes.summary()));refreshGraph(true);}
        closeMenu();
        Session.status(message);
        if(error!=null)notice(message);
    }
    // ---- 1.0.25 screen sharing follows the user's AI stop/resume ----
    private boolean streamRunning(){return ProjectionFeed.running&&ProjectionFeed.epoch==Session.epoch;}
    private boolean streamEligible(){return Session.pilot&&!evaluationMode&&!Session.target.isEmpty();}
    private void stopStream(){
        try{stopService(new android.content.Intent(this,ProjectionCaptureService.class));}catch(RuntimeException ignored){}
        ProjectionFeed.running=false;ProjectionFeed.epoch=-1;ProjectionFeed.clear();
        streamStoppedByPause=true;
        interruptFast();
        Session.board.event("화면공유 중지(AI 중지)",System.currentTimeMillis());
        Session.status("AI 일시정지 · 화면공유 중지");
    }
    /** Asks the system for a new screen-share consent inside this session (the AI is not restarted). */
    private void requestStream(boolean death){
        if(!streamEligible()||streamRunning())return;
        if(consentWait!=null&&consentWait.epoch()==Session.epoch){
            if(death&&!consentWait.death())consentWait=new ConsentWait(consentWait.epoch(),consentWait.askedAt(),true);
            return;
        }
        streamStoppedByPause=false;
        ProjectionFeed.consent=0;ProjectionFeed.consentEpoch=-1;
        consentWait=new ConsentWait(Session.epoch,SystemClock.elapsedRealtime(),death);
        try{
            startActivity(new android.content.Intent(this,ProjectionConsentActivity.class).putExtra("pkg",Session.target).putExtra("resume",true)
                .putExtra("epoch",Session.epoch).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK));
            Session.board.event("화면공유 재시작 요청 · 동의창",System.currentTimeMillis());
        }catch(RuntimeException e){
            consentWait=null;notice(StreamPause.consentMessage(false,death));
        }
    }
    /** Follows a pending restart: started, refused (slow mode), failed or expired. */
    private void checkConsent(){
        var w=consentWait;
        if(w==null)return;
        if(w.epoch()!=Session.epoch){consentWait=null;return;}
        long now=SystemClock.elapsedRealtime();
        int answer=ProjectionFeed.consentEpoch==w.epoch()?ProjectionFeed.consent:0;
        var state=StreamPause.wait(streamRunning(),answer,now-w.askedAt(),now-ProjectionFeed.consentAt);
        switch(state){
            case STARTED -> {
                // The death editor needs a first frame of the new stream (fastTick requests it while paused).
                if(w.death()&&ProjectionFeed.latest==null&&now-w.askedAt()<StreamPause.ANSWER_TIMEOUT_MS&&now-ProjectionFeed.consentAt<3000)return;
                consentWait=null;
                Session.board.event(StreamPause.consentMessage(true,w.death()),System.currentTimeMillis());
                if(w.death())openRegionEditor(EditorPurpose.DEATH);
                refreshOverlay();
            }
            case REFUSED -> {consentWait=null;notice(StreamPause.consentMessage(false,w.death()));refreshOverlay();}
            case FAILED -> {consentWait=null;notice("화면공유 시작 실패 · 느린 모드 (메뉴 > 화면공유 켜기로 다시)");refreshOverlay();}
            case EXPIRED -> consentWait=null;
            default -> {}
        }
    }
    private void rewardRow(LinearLayout list,String name,java.util.function.IntSupplier get,java.util.function.IntConsumer set,int min,int max){
        var row=new LinearLayout(this);row.setGravity(Gravity.CENTER_VERTICAL);
        var label=new android.widget.TextView(this);label.setTextSize(13);label.setTextColor(0xffffffff);label.setPadding(dp(4),0,dp(4),0);
        Button minus=new Button(this),plus=new Button(this);
        Runnable show=()->{int v=get.getAsInt();label.setText(name+"  "+RewardSettings.tenths(v));minus.setEnabled(v>min);plus.setEnabled(v<max);};
        for(var b:new Button[]{minus,plus}){b.setTextSize(14);b.setMinWidth(dp(44));b.setMinimumWidth(dp(44));}
        minus.setText("−");plus.setText("+");
        minus.setOnClickListener(v->{set.accept(Math.max(min,get.getAsInt()-1));show.run();});
        plus.setOnClickListener(v->{set.accept(Math.min(max,get.getAsInt()+1));show.run();});
        row.addView(label,new LinearLayout.LayoutParams(0,-2,1));row.addView(minus);row.addView(plus);
        show.run();list.addView(row);
    }
    private Button menuButton(String label,android.view.View.OnClickListener click){
        Button b=new Button(this);b.setText(label);b.setTextSize(12);b.setMinWidth(dp(96));b.setMinimumWidth(dp(96));b.setOnClickListener(click);return b;
    }
    private void placeMenu(){
        var panel=menuPanel;
        if(panel==null||floatParams==null||overlay==null)return;
        Rect screen=screenBounds();
        int[] at=OwnOverlays.menuPosition(floatParams.x,floatParams.y,overlay.getWidth(),overlay.getHeight(),panel.getWidth(),panel.getHeight(),screen.width(),screen.height());
        menuParams.x=at[0];menuParams.y=at[1];
        try{getSystemService(WindowManager.class).updateViewLayout(panel,menuParams);}catch(RuntimeException ignored){}
        publishOwnRectsSoon();
    }
    /** Closes the menu and restores the pause state from before it opened (or the one chosen in the menu). */
    private void closeMenu(){
        var old=menuPanel;menuPanel=null;menuParams=null;
        pauseButton=null;markerButton=null;scoreButton=null;deathButton=null;viewButton=null;gridButton=null;logButton=null;graphButton=null;
        if(old!=null)try{getSystemService(WindowManager.class).removeView(old);}catch(RuntimeException ignored){}
        if(menuHold.open()){
            boolean before=menuHold.before();
            boolean restore=menuHold.close(Session.paused);
            Session.board.event("메뉴 닫힘 · "+(restore?"일시정지 유지":"AI 재개"),System.currentTimeMillis());
            if(Session.paused!=restore&&!Session.target.isEmpty()){Session.paused=restore;applyPause();}
            else if(restore)Session.status("AI 일시정지 · 학습과 조작 중단");
            // 1.0.25: only the user's own "AI 중지"/"AI 재개" (not the menu's temporary pause) stops/restarts the stream.
            if(!Session.target.isEmpty())switch(StreamPause.onMenuClose(before,restore,streamRunning(),streamStoppedByPause,streamEligible())){
                case STOP -> stopStream();
                case RESTART -> requestStream(false);
                default -> {}
            }
        }
        refreshOverlay();publishOwnRectsSoon();
    }
    private void toggleMarkerEditor(){
        if(markerOpenRequested){cancelMarkerRequest();ownership.human(SystemClock.elapsedRealtime());Session.status("버튼 지정 취소");refreshOverlay();return;}
        if(scoreOpenRequested){Session.status("점수 지정 중 · 먼저 저장/취소");refreshOverlay();return;}
        markerOpenRequested=true;markerSaveRequested=false;markerRequestAt=SystemClock.elapsedRealtime();markerCaptureAt=0;markerRequestId++;
        generation++;trainingRevision++;interruptFast();pending=null;canvasPending=null;tapPending=null;credit.clear();strategy.clear();queuedHuman.clear();queuedHumanEvents.clear();
        resetTouchObservation();ownership.human(markerRequestAt);Session.status("실시간 버튼 지정 · 준비");refreshOverlay();
        var root=activeRoot(Session.target);if(root!=null)handleMarkerRequest(Session.target,root);
    }
    private void toggleGrid(){
        gridWanted=!gridWanted;
        Session.board.event(gridWanted?"그리드 켬":"그리드 끔",System.currentTimeMillis());
        var gridRoot=Session.target.isEmpty()?null:activeRoot(Session.target);
        updateGrid(gridRoot);
        if(gridWanted&&(grid==null||!grid.shown())){
            String why=PauseRules.gridHiddenReason(pixelPicker!=null,gridRoot!=null,!Session.target.isEmpty());
            if(why!=null)notice("그리드 켬 · 숨김: "+why);
        }
        if(gridWanted&&!windowShots())notice("Android 13: 그리드가 보이는 동안 스크린샷 학습은 쉼 (화면 전체 캡처라 선이 섞임)");
        refreshOverlay();
    }
    /** Reads the thermal status: 발열 row always, a recent event when the warning level changes. */
    private void refreshHeat(){
        var p=getSystemService(PowerManager.class);
        int thermal=p==null?0:p.getCurrentThermalStatus();
        thermalNow=thermal;
        var level=OwnOverlays.heat(thermal);
        Session.board.heat(OwnOverlays.heatRow(thermal));
        if(heatKnown){String e=OwnOverlays.heatEvent(heat,level);if(e!=null)Session.board.event(e,System.currentTimeMillis());}
        heat=level;heatKnown=true;
    }
    /**
     * Floating button: while hot the icon itself is the warning sign (orange = slowed, red = learning held);
     * otherwise green = AI playing, amber = paused/menu/editor, red = held (screen off), grey = waiting.
     */
    private void refreshFloat(){
        if(floatShape==null||floatButton==null)return;
        int color;String label="AI";
        String icon=OwnOverlays.heatIcon(heat);
        if(icon!=null){color=OwnOverlays.heatColor(heat);label=icon;}
        else if(holdText!=null){color=0xddd32f2f;label="II";}
        else if(menuPanel!=null||Session.paused||editorOpen()||pixelPicker!=null){color=0xddf9a825;label=menuPanel!=null?"✕":"II";}
        else if(StatusBoard.RUNNING.equals(Session.board.controlKey())){color=0xdd2e7d32;}
        else color=0xdd455a64;
        floatShape.setColor(color);floatButton.setText(label);
    }
    /** Screen rectangles {l,t,r,b} of our floating button, menu and log window (attached and drawn). */
    private List<int[]> ownRects(){
        var out=new ArrayList<int[]>();
        for(var v:new android.view.View[]{overlay,menuPanel,logPanel,graphPanel})addRect(out,v);
        return out;
    }
    private static void addRect(List<int[]> out,android.view.View v){
        if(v==null||!v.isAttachedToWindow()||v.getVisibility()!=android.view.View.VISIBLE||v.getAlpha()<=0||v.getWidth()<=0||v.getHeight()<=0)return;
        int[] at=new int[2];v.getLocationOnScreen(at);
        out.add(new int[]{at[0],at[1],at[0]+v.getWidth(),at[1]+v.getHeight()});
    }
    /** Hands the current rectangles to the stream sampler (cells under them are painted over). */
    private void publishOwnRects(){ProjectionFeed.own(ownRects(),SystemClock.elapsedRealtime());}
    /** After a layout pass (new size/position known). */
    private void publishOwnRectsSoon(){ProjectionFeed.ownChangedAt=SystemClock.elapsedRealtime();handler.post(this::publishOwnRects);handler.postDelayed(this::publishOwnRects,120);}
    /** Fold/unfold or rotation: keep the floating button, its menu and the log window on screen. */
    private void keepOverlayOnScreen(){
        if(overlay==null||launchButton!=null)return;
        Rect screen=screenBounds();
        if(screen.equals(lastScreen))return;
        lastScreen=new Rect(screen);
        var wm=getSystemService(WindowManager.class);
        if(floatParams!=null){
            int[] at=OwnOverlays.clamp(floatParams.x,floatParams.y,overlay.getWidth(),overlay.getHeight(),screen.width(),screen.height());
            floatParams.x=at[0];floatParams.y=at[1];try{wm.updateViewLayout(overlay,floatParams);}catch(RuntimeException ignored){}
        }
        if(logPanel!=null&&logParams!=null){
            int[] at=OwnOverlays.clamp(logParams.x,logParams.y,logPanel.getWidth(),logPanel.getHeight(),screen.width(),screen.height());
            logParams.x=at[0];logParams.y=at[1];try{wm.updateViewLayout(logPanel,logParams);}catch(RuntimeException ignored){}
        }
        if(graphPanel!=null&&graphParams!=null){
            int[] at=OwnOverlays.clamp(graphParams.x,graphParams.y,graphPanel.getWidth(),graphPanel.getHeight(),screen.width(),screen.height());
            graphParams.x=at[0];graphParams.y=at[1];try{wm.updateViewLayout(graphPanel,graphParams);}catch(RuntimeException ignored){}
        }
        if(menuPanel!=null)placeMenu();
        publishOwnRectsSoon();
    }
    @Override public void onConfigurationChanged(android.content.res.Configuration config){
        super.onConfigurationChanged(config);
        handler.post(this::keepOverlayOnScreen);handler.postDelayed(this::keepOverlayOnScreen,400);
    }
    private void removeOverlay(){
        cancelMarkerRequest();cancelScoreRequest();closePixelPicker();hideGrid();
        // A menu removed with the overlay (game window lost) still restores the user's pause choice.
        if(menuPanel!=null||menuHold.open())closeMenu();
        hideLog();hideGraph();
        if(overlay!=null){
            try{getSystemService(WindowManager.class).removeView(overlay);}catch(RuntimeException ignored){}
            overlay=null;floatButton=null;floatShape=null;floatParams=null;markerButton=null;scoreButton=null;deathButton=null;viewButton=null;modeButton=null;stickConfirm=null;teachButton=null;pauseButton=null;tapButton=null;positiveButton=null;negativeButton=null;overlayStatus=null;gridButton=null;logButton=null;graphButton=null;boardToggle=null;boardText=null;boardDelayRow=null;launchButton=null;launchPackage="";launchArmed=false;
        }
        ProjectionFeed.own(List.of(),SystemClock.elapsedRealtime());
    }
    // ---- 1.0.19 window capture: Android 14+ window screenshot; Android 13 display screenshot cut to the window ----
    interface Shot{
        /** Software ARGB_8888 image of the game window, or null; the receiver recycles it. */
        void done(Bitmap bitmap);
        void failed(int code);
    }
    private static final long HIDE_SETTLE_MS=120;
    private int ownHidden;
    /** takeScreenshotOfWindow (API 34) captures only the game window; Android 13 captures the whole display. */
    static boolean windowShots(){return android.os.Build.VERSION.SDK_INT>=android.os.Build.VERSION_CODES.UPSIDE_DOWN_CAKE;}
    private static Bitmap softwareCopy(ScreenshotResult result){
        try(HardwareBuffer buffer=result.getHardwareBuffer()){
            Bitmap hardware=Bitmap.wrapHardwareBuffer(buffer,result.getColorSpace());
            if(hardware==null)return null;
            try{return hardware.copy(Bitmap.Config.ARGB_8888,false);}finally{hardware.recycle();}
        }
    }
    /**
     * One image of the game window (bounds) for every screenshot user (play frames, score OCR and check,
     * digit learning, death/view editors, button registration). Android 14+: the window itself. Android 13:
     * the display, cut to bounds, with every rectangle drawn by our windows or by any window above the game
     * painted over (OwnOverlays). hideOwn (editors, Android 13 only): our windows are made transparent for
     * the capture because the editor rectangle lies over exactly what is read.
     */
    private void captureWindow(int window,Rect bounds,boolean hideOwn,Shot shot){
        if(android.os.Build.VERSION.SDK_INT>=android.os.Build.VERSION_CODES.UPSIDE_DOWN_CAKE){
            takeScreenshotOfWindow(window,getMainExecutor(),new TakeScreenshotCallback(){
                @Override public void onSuccess(ScreenshotResult result){
                    Bitmap b;
                    try{b=softwareCopy(result);}catch(RuntimeException e){shot.failed(-1);return;}
                    shot.done(b);
                }
                @Override public void onFailure(int code){shot.failed(code);}
            });
            return;
        }
        final Rect target=new Rect(bounds);
        final boolean hide=hideOwn;
        if(hide)hideOwnWindows(true);
        Runnable take=()->{
            final List<int[]> before=maskRects(window);
            try{
                takeScreenshot(Display.DEFAULT_DISPLAY,getMainExecutor(),new TakeScreenshotCallback(){
                    @Override public void onSuccess(ScreenshotResult result){
                        Bitmap cut=null;
                        try{
                            var masks=new ArrayList<>(before);masks.addAll(maskRects(window));
                            Bitmap full=softwareCopy(result);
                            if(full!=null)try{cut=cutWindow(full,target,masks);}finally{full.recycle();}
                        }catch(RuntimeException e){if(hide)hideOwnWindows(false);if(cut!=null)cut.recycle();shot.failed(-1);return;}
                        if(hide)hideOwnWindows(false);
                        shot.done(cut);
                    }
                    @Override public void onFailure(int code){if(hide)hideOwnWindows(false);shot.failed(code);}
                });
            }catch(RuntimeException e){if(hide)hideOwnWindows(false);shot.failed(-1);}
        };
        if(hide)handler.postDelayed(take,HIDE_SETTLE_MS);else take.run();
    }
    private static Bitmap cutWindow(Bitmap full,Rect target,List<int[]> masks){
        int[] c=OwnOverlays.crop(full.getWidth(),full.getHeight(),target.left,target.top,target.right,target.bottom);
        if(c==null)return null;
        int[] px=new int[c[2]*c[3]];full.getPixels(px,0,c[2],c[0],c[1],c[2],c[3]);
        OwnOverlays.maskPixels(px,c[2],c[3],OwnOverlays.cropMasks(c,masks));
        return Bitmap.createBitmap(px,c[2],c[3],Bitmap.Config.ARGB_8888);
    }
    /**
     * Android 13 masks: our visible windows (except the see-through grid, handled by the caller) and every
     * other window drawn above the game window (system bars, other overlays).
     */
    private List<int[]> maskRects(int window){
        var out=new ArrayList<int[]>();
        for(var v:ownViews(false))addRect(out,v);
        try{
            var windows=getWindows();AccessibilityWindowInfo game=null;
            for(var w:windows)if(w.getId()==window&&w.getDisplayId()==Display.DEFAULT_DISPLAY)game=w;
            if(game!=null)for(var w:windows){
                if(w.getId()==window||w.getDisplayId()!=Display.DEFAULT_DISPLAY||w.getLayer()<=game.getLayer())continue;
                if(w.getType()==AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY){
                    var n=w.getRoot();
                    if(n!=null&&n.getPackageName()!=null&&getPackageName().contentEquals(n.getPackageName()))continue; // ours: by view above
                }
                Rect b=new Rect();w.getBoundsInScreen(b);
                if(!b.isEmpty())out.add(new int[]{b.left,b.top,b.right,b.bottom});
            }
        }catch(RuntimeException ignored){}
        return out;
    }
    /** Our window root views; withGrid adds the grid (only for hiding). */
    private List<android.view.View> ownViews(boolean withGrid){
        var out=new ArrayList<android.view.View>();
        for(var v:new android.view.View[]{overlay,menuPanel,logPanel,graphPanel,pixelPicker})if(v!=null)out.add(v);
        if(scoreEditor!=null)out.addAll(scoreEditor.views());
        if(markerEditor!=null)out.addAll(markerEditor.views());
        if(withGrid&&grid!=null&&grid.view()!=null)out.add(grid.view());
        return out;
    }
    private void hideOwnWindows(boolean hide){
        ownHidden=Math.max(0,ownHidden+(hide?1:-1));
        float alpha=ownHidden>0?0f:1f;
        for(var v:ownViews(true))v.setAlpha(alpha);
    }
    @Override public void onInterrupt(){Session.stop();flush();removeOverlay();removeTouchWatch();}
    @Override public void onDestroy(){
        handler.removeCallbacks(loop);handler.removeCallbacks(fastLoop);handler.removeCallbacks(boardLoop);learner.shutdownNow();fastLearner.shutdownNow();ProjectionFeed.clear();Session.stop();Session.connected=false;
        flush();removeOverlay();removeTouchWatch();fastIo.shutdown();episodeIo.shutdown();if(ocr!=null){ocr.close();ocr=null;}if(labeler!=null){labeler.close();labeler=null;}if(semanticClient!=null){semanticClient.cancel();semanticClient=null;}super.onDestroy();
    }
}
