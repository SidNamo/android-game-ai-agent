# 변경 기록

개발 중 남긴 버전별 상세 기록입니다. 프로젝트 소개는 [README](../README.md)를 보세요.


Galaxy Z Fold7 / Android 13+ (1.0.19부터; Android 14+ 권장) / non-root / offline game learning. Not a certified universal game AI.

## Start
1. Install AI Agent.apk from the latest successful Actions run and enable the accessibility service.
2. Select an Android-classified, automation-permitted game or enable the game overlay and confirm AI start.
3. Human mode / resume / stop remain available. Detected human input pauses automatic control for 3.5 seconds. Recognized labelled clicks can provide a supervised action preference when reward is zero or unavailable; no reward is fabricated. Not every physical touch can be observed on Android.
4. Internal crossing demo and four synthetic decision tasks are included for local diagnostics; they are not results for retail games.

## RC03 additions
- PixelPad: discovers a complete, compact four-arrow D-pad on a dark background using isolated bright arrow shapes, orientation, spatial arrangement and unique-match checks. Three matching captures, confirmed visible objective, safe window/tree, current geometry and clear hit region required. Isolated or ambiguous icons are ignored. It does not recognize arbitrary pixel-only controls or virtual analog sticks. Automatic pixel taps can still be misclassified; use only permitted games.
- ExperiencePlanner: learned bounded transition graph per existing game/layout/goal. Five-step expected discounted return, empirical outcome frequencies, minimum 3 samples, at least 2 reliable legal root actions, bounded search, DQN fallback and exploration. Used for slow idle/progression tasks when evidence supports it. Graph persists and is cleared on checkpoint rollback. Not a full game world model or long-horizon strategic reasoning.
- Spatial HUD: exact supported label paired with one neighboring numeric OCR token; ambiguous or currency labels excluded. Unlabelled numbers alone still do not define a reward.
- Optional real multimodal inference via LiteRT-LM 0.18.1 in a separate Android process. Import a trusted compatible image-capable .litertlm file (not bundled); importing enables the optional semantic mode. Inference is local, at most once every 120 seconds while safe/active, with bounded JPEG Binder transfer and 90s response timeout. Its strict genre/goal/player/hazard output is advisory: goal must match a stable observed metric, explicit objective text takes priority, model output cannot authorize a touch or assign numeric reward. No model file, unsupported runtime, error or timeout => existing OCR/DQN logic. No image or raw model answer is persisted by the application code.
- Existing RC02 weights/replay remain compatible; no feature or action dimension change. New planning graph is an additional field.
- App has no INTERNET permission. All game experience collection, policy training and inference happen on-device. The optional model is already pretrained; no off-device game training.

## Optional model
A compatible model candidate is Google LiteRT community Gemma 4 E2B CPU/GPU .litertlm: https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm/tree/main . Choose a standard CPU/GPU file, not Web/Tensor/NPU-specific variants. Model license and download conditions apply. Files are several GB; download separately on phone, then use the app's local model import button. The app copies to private storage (16 MiB–6 GiB limit); sufficient free space is needed for the copy and cache. File presence is not proof of compatibility. Neither model initialization nor visual quality has been tested on Fold7. Disable/delete optional model without deleting game experience.

## RC04 additions
- Fix LiteRT-LM 0.18.1 Kotlin metadata mismatch by explicitly using Kotlin Gradle plugin 2.4.0 with the existing AGP 9.5.3; preserve built-in Kotlin and existing CI.
- Optional "실제 게임 성과 검증 (학습 정지)" mode: frozen DQN vs random legal actions; compare completed paired rounds beginning at the same observed metric and coarse visual/control fingerprint. A changed starting metric or coarse visual/control fingerprint discards the previous unmatched round; the current round becomes the first arm of a new pair at its own baseline. No training, exploration updates, planner decisions or rollback in evaluation. Exclude observed human input, incomplete/invalid observations and failed control attempts. Last completed pair summary available to copy locally. Use at least 20 pairs where practical; the fingerprint is only a coarse screen match and does not guarantee identical hidden difficulty or random seeds. Report includes paired mean difference; an approximate 95% confidence interval is shown only after at least 20 matched pairs. Never use evaluation on paid, ranked, or disallowed games.
- Optional local model inference check renders a synthetic racing screenshot, sends it to the imported VLM and displays returned categories and latency, rather than treating file import as success. Memory guard is bounded by model size (1.5–4 GiB available-memory threshold), with cancellation of native inference in the dedicated semantic process.
- PixelJoystick identifies a narrow high-contrast ring/knob shape in the lower-left region. Requires three matching captures and explicit user confirmation on overlay, plus current safe window/goal geometry. Approval expires on candidate loss/change or interruption. No arbitrary pixel joystick guesses or composite gestures for this candidate; this optional confirmation is a safety trade-off.
- Adaptive capture cadence: target 650–1800ms by genre, up to 4000ms with latency/thermal/runtime backoff. Not a guaranteed frame rate or continuous high-speed controller.
- Added four sequential synthetic environments, each with 160 training episodes and 40 independent seeded evaluation episodes; compare legal random and frozen policy mean progress and wins. Runs on device, stops at severe thermal status. These are toy tasks, not commercial-game results.

## Limits and release gates
Pixel-only unlabeled HUDs, unknown buttons, raw non-root human touch observation, continuous high-speed racing, complex semantic reward discovery, general strategy learning and actual retail-game performance remain incomplete or unverified. Local VLM may be slow, use significant memory or fail; it is optional and not a per-frame controller. Android capture restrictions and game terms still apply. See docs/DEVICE-ACCEPTANCE.md. Do not equate unit tests, synthetic tasks, or a signed APK with universal autonomy.

## CI
main push → existing completed runs/artifacts cleanup → unit tests → existing fixed-key signing → release APK → signature/INTERNET permission check → AI Agent.apk.


## RC05 additions
- Real-game evaluation pairs now match both the starting metric and a coarse visual/control fingerprint. A changed baseline discards only the previous unmatched arm; the current valid round becomes the first arm of a new pair. Report includes paired mean difference and an approximate 95% interval only after at least 20 matched pairs; this is descriptive, not a guarantee of equal hidden difficulty.
- Recognized human clicks on labelled controls provide a bounded imitation preference even when the measured reward is zero or unavailable. Missing reward does not create a synthetic replay item. Negative outcomes are not reinforced as positive demonstrations.
- Optional ML Kit image labels run on a separate 256px bitmap, expire after 10 seconds and no longer delay OCR or action processing. Slow OCR backs off the capture cadence. Pixel D-pad and ring analysis share one downsample/read per screenshot.
- Missing goal evidence interrupts an active evaluation pair; failed VLM startup backs off for 30 seconds instead of retrying on every capture. VLM memory admission is bounded by model size (1.5–4 GiB available RAM threshold).


## RC06 additions
- RegionTracker uses global lowest-cost assignment, velocity prediction and a two-frame occlusion grace period. Track IDs remain local visual tracks, not semantic object identities; stale tracks expire and the policy feature width remains unchanged.
- ExperiencePlanner uses a conservative lower-confidence return (sample variance penalty) so high-variance plans are less likely to override the learned policy. Planner persistence advances to format 3 and still reads formats 1 and 2.
- Confirmed named or user-approved visual joysticks now expose four diagonal gestures in addition to the existing cardinal directions. These are discrete 8-way actions, not continuous analog control. The policy output format and game-profile namespace advance to dqn5; old dqn4 weights remain untouched and are not loaded into the expanded action head.
- Physical joystick demonstrations remain unavailable where Android exposes only touch-interaction start without coordinates. The agent does not infer a direction from that event.


## RC07 additions
- Optional VLM may return normalized player/hazard boxes, strictly parsed and associated with unique color-region tracks in the original request frame. Roles are advisory diagnostics only; no generated coordinate is used for input or reward. Associations expire after 90 seconds from capture or interruption; ambiguous regions remain unknown.
- Explicit button teaching: tap the overlay's button-teaching control to cycle through movement/attack/skill/dodge roles, then manually click a stable, exposed, unlabelled button-like resource ID in the game. The click is the user's confirmation; no blind probing. AI pauses while a role is selected. Long press clears approvals. Mapping is session-local, exact ID/bounds, revoked on disappearance or interruption, and excluded from compound gestures. Commerce-like IDs are excluded; game rules and user confirmation remain required.
- Reject in-flight training results after invalidation, and do not assign a measured reward to multiple clicks on the same observed state. Existing dqn5 policy dimensions and profile are retained.

- Experimental inverse dynamics: learn up to 12 visual transition examples per action from observed autonomous actions within the current game profile. In explicit human mode, a single observed touch with no CLICK event may produce an imitation-only directional sample when all currently legal movement actions (including WAIT) have enough near-context examples and one match is clearly separated. Ambiguous, stale, multiple observed touch/click events, and mixed-action scenes abstain; undetected physical input remains possible. This estimates an action from screen changes; it neither reads physical joystick coordinates nor measures analog strength. Examples are session-local and no environment reward is invented.


## 1.0.0 integrated release
- Semantic role features: optional player/hazard presence, location, velocity, distance and predicted distance change enter the actual policy input. Uncertain or expired role associations use zero presence. Model format 6 / replay format 5 read existing dqn5 format 5 / replay format 4 with zero-padded role features and correctly relocated bias/output weights. Earlier dqn4 data stays separate. Downgrading after saving the new format is not supported.
- Hierarchical strategy controller: MOVE, COMBAT, WAIT or unrestricted action set, up to three measured transitions, learned discounted returns, legal mask intersection, and DQN/planner fallback. Not general long-horizon task decomposition. Unknown/racing scenes and user-mapped controls use the existing policy. Interrupted options are discarded.
- On-device common experience: opt-out, bounded aggregated option return statistics keyed by genre, goal and exact legal mask, at least three examples from each of at least two other game packages, equal weight per package, only occasional exploration. No raw game frames, replay, or weights are shared; game-specific models remain separate. Reset common experience independently in settings.
- Joystick swipe duration/radius: five bounded choices (160–400 ms, 20–40% control width/height) learned from next observed reward. Diagonal endpoints are normalized. No indefinite touch, raw pressure, or analog physical input capture. Evaluation fixes the timing.
- Pixel-only control teaching: select a role with the overlay button, then long-press it to open a frozen local screenshot picker. Tap the intended movement/combat icon, not a purchase/advertisement or navigation control. The tap selects an image template and is NOT forwarded to the game. Three matching frames and clear validated hit region required; changes revoke approval. Blank/low-contrast regions rejected. Long-press with no selected role clears mappings. Picker auto-closes at 30 seconds. No arbitrary blind probes; games with missing objectives, changing icon artwork or unavailable screenshots may not work.
- Large suspicious OCR score jumps require a second corroborating observation; confirmation updates high-water without retroactive reward. Also corrected planner save/load key mismatch.
- Real-game and VLM inference accuracy, universal control discovery, unlabelled numeric goals, and high-speed continuous gameplay are not established. This is the final integrated experimental build for the current non-root architecture, not a claim of universal game competence. See docs/DEVICE-ACCEPTANCE.md.


## 1.0.1 audit fixes
- Terminal OCR needs two successive matching observations within 6.5 seconds; a contradictory or stale result invalidates pending credit. No restart on a single terminal word. Named taps and restart require validated window and unobstructed bounds; unsafe accessibility trees stop observation-driven control. No new capture while a dispatched gesture is outstanding; stale cancellation callbacks cannot invalidate a different session.
- Uncorroborated score spikes are excluded from the best record, comparison, rollback, and imitation; final-score spikes do not invalidate an independently confirmed loss/win. Comma-separated integers and Korean spaced HUD labels are accepted; conflicting raw readings cannot be resurrected by spatial pairing.
- WAIT now counts as a decision in both evaluation arms. Missing metrics/control evidence invalidates unmatched comparisons. Rollback batches match the initial visual/control fingerprint as well as score, and legacy checkpoints cannot trigger a rollback until a new matched baseline is collected.
- Invalid feature vectors/action masks cannot contaminate DQN weights/replay. Existing dqn5 model and replay formats remain unchanged. Real-device behavior remains unverified.


## 1.0.2 pause and buttonless games
- The in-game AI stop button is a pause toggle: session target and learned data remain, the overlay stays while the selected game is foreground, and no new capture, training publication or gesture is started while paused. Resume uses fresh observations; the main screen has a separate session-end action. A previously dispatched bounded gesture can finish.
- The overlay shows the waiting reason. OCR reads text; image features are separate. Normal mode requires stable labelled metrics and recognized controls. For a buttonless tap game, press **터치 게임**, then select a safe gameplay location on the frozen screenshot. This is explicit approval of a tap location, not a forwarded touch. It works without a labelled goal or a visible button, and uses a separate per-game/layout/location DQN with tap/wait actions. A supported labelled metric or confirmed win/loss can provide reward; otherwise up to 12 unscored decisions are explored and a recent unscored decision can be rated with 좋음/나쁨. No synthetic game score is generated. Stop or reselect if the game changes screens; OCR cannot certify invisible commerce/navigation controls. Approval is revoked on window/geometry changes, blocked text, cancellation or terminal result. No blind full-screen clicks or guarantee of fast-action competence.


## 1.0.3 autonomous canvas and virtual economy
- Default automatic learning now falls back to a separate canvas policy if the labelled goal or recognized controls are absent. No location selection or human feedback is required for this path. It tries 14 bounded gestures plus WAIT: central/side taps, double tap, hold, four cardinal drags and four diagonal drags. The conservative central region excludes OCR text and exposed clickable controls (except full-screen canvas), overlapping windows and the overlay. Three visually nonblank frames are required. Repeated unchanged results cause a cooldown, not a requirement for user feedback. The previous explicit tap mode remains optional.
- Canvas model uses measured game progress/confirmed terminal outcome when available. If no metric is available, a small bounded visual novelty signal guides exploration; it is not game score, not proof of progress, and can still learn unhelpful behavior. Canvas models are separate from named-control models. Start/retry text is accepted only by exact allowlist and repeated evidence.
- Explicit free reward collection and owned coin/gold spending/item use are permitted if a unique visible OCR target is confirmed and no ad/payment evidence exists. Spending requires an explicit virtual price and sufficient visible balance; conflicting balances and ambiguous costs are refused. Currency acquisition is not game-success reward. Ads, cash prices, billing, subscriptions and risky screens are blocked from detectable evidence; unlabeled ads or payment affordances within a game canvas cannot be guaranteed absent. No external purchase or ad controls are intentionally selected. Actual Fold7 behavior and real-game competence still require validation.


## 1.0.4 high-speed local control
- Android screen-sharing consent starts a mediaProjection foreground service; the virtual display is downscaled to at most 640 pixels on its long edge. The latest selected game-region visual feature frame is sampled at up to ~22 Hz; frames are not saved or transmitted. Scope, epoch, geometry, active window and freshness are checked, and the app stops processing on pause/background/projection termination. The device's whole-display sharing prompt is explicit; protected content and OEM capture restrictions remain unsupported.
- A separate ~45 ms polling loop targets 80 ms decision spacing (12.5 Hz theoretical), idle 120 ms, moderate thermal 180 ms. The slower OCR/safety loop starts every ~650 ms while streaming; fast actions are independent of learner completion. Decisions use fresh frames, short finite gestures and fresh window/hit checks. Measured decision rate is shown, not promised. Racing can use simultaneous accelerator and steering pulses when controls are recognized; continuous held acceleration is not implemented. Actual device timing and performance remain unmeasured.
- Fast policy uses separate per-game/layout namespaces, bounded delayed reward allocation across eligible recent completed actions, and optional visual novelty only when no metric is observed. Worker batches train copies; current policy remains usable during training. Source weights are retained. 
- The game overlay now contains pause/resume and status only. Button/joystick/arrow pad and image-only circular icon candidates are detected automatically, as well as tap/double tap/drag fallback. Generic icon candidates are heuristics, not semantic labels; ambiguity, protected screens, menus and visible ad/payment cues stop actions. Unlabelled commercial affordances still cannot be guaranteed absent.
- Observed in-game clicks and sufficiently distinct visual inverse-dynamics gestures are imitation candidates; ambiguous/system navigation, other package/window, and synthetic input are excluded as far as platform evidence permits. Raw physical touch interception is deliberately not enabled because it would disrupt normal input. Human priority remains best-effort. No new user teaching is required. If projection is denied/stopped, the existing slower screen-observation path remains available.


### Optional control markers and equipment / virtual economy
The in-game overlay has AI pause/resume and 버튼 지정. The live editor displays independent draggable markers and a movable compact panel over the running game. Add a tap marker, select it to change its type (tap, double tap, hold, four/eight-direction, vertical/horizontal or individual directional drag), resize, move or delete it; only the panel and markers consume touches. Uncovered game areas remain interactive while automatic AI input is suspended. Drag distance, hold time and double-tap interval are shown only for relevant types. Save captures the target game window internally to bind new or moved markers; no captured image is shown. Up to 29 primitive actions per layout, plus WAIT; directional markers consume multiple slots. Coordinates and small color signatures persist per package/resolution; matching candidates need two observations and have a separate learned action identity. When no markers match, automatic control discovery remains available. There is no requirement to configure markers. The fast lane and fallback both support them. Editing action geometry, type or timing changes the layout-specific policy identity; changing only its displayed size preserves it. Existing marker profiles and neural model versions 5 and 6 migrate without discarding old action weights. Raw icon and layout recognition are heuristic.
Ordinary purchase/upgrade/gem words are no longer treated as real billing evidence. Verified free claims, explicitly priced virtual coin/gold/gem/diamond/token/credit spending, generic buy/learn-skill labels with unambiguous virtual cost, and sufficient observed balance are supported. Google Play billing packages, real-money evidence and advertising remain excluded. Generic ambiguous shop actions do not become arbitrary taps. ItemAssessment recognizes explicit currently-equipped and selected sections with same-slot comparable stats. It equips strictly Pareto-better items, and sells only an explicitly duplicate, strictly inferior, non-protected selected item using an exact sell-selected label. Conflicting/missing stats, tradeoffs, protected and equipped items are not sold. This does not recognize all item icons, stat formats, build synergies or game-specific equipment. Device verification remains required.

Mixed storefronts: an explicit virtual-currency price attached to the action label may be accepted even when a separate ad or real-money offer is visible; the action's hit region is checked against monetization text/IDs, current window and Play billing. Generic Buy/Claim labels on mixed screens still abstain because their price or method is ambiguous. Actual billing screens block all gestures.


## 1.0.5 screen recognition and marker editor fixes
Single Shop/Equipment/Upgrade/Confirm HUD labels no longer block the whole game. ScreenContext uses distinct structural evidence (price and purchase, equipped and selected sections, slot/stats and action). Target-level exclusions still protect shopping/navigation labels; ads and actual payments remain blocked. Confirmed non-monetized modals with no authorized transaction may recover through a unique, twice-confirmed close/cancel/return target after 3 seconds; at most two attempts per continuous modal. No blind back/home gesture. Unchanged economy buttons no longer monopolize observation. Marker editing uses a dedicated fresh game-window screenshot independent of OCR and the learning worker; supports paused sessions, cancellation, timeout and visible failure states. No screenshot is sent externally. Device validation remains required.


## 1.0.6 live marker editor

- Add and edit multiple markers directly over the running game, with independent game touch-through outside the controls.
- Per-marker visual size (24–80 dp), drag distance (3–20% of the shorter game dimension), hold time (100–1500 ms), and double-tap interval (40–300 ms after the first tap).
- Expanded to 29 primitive slots; existing model and marker formats are accepted. Saving is bounded and retryable; window/size changes cancel editing without replacing saved markers. Google Play billing and action-time safety checks remain in force.

## 1.0.7 marker selector stability

- Replace the separate Spinner popup with a type menu inside the existing overlay; selecting a kind no longer opens another window. Preserve the exact game root during own-overlay interactions without allowing other applications or billing windows.

## 1.0.8 audit fixes

- Screen-share consent survives fold/unfold: a recreated consent screen keeps waiting for the result instead of closing silently.
- Canvas and tap-game models are saved on the same cadence as other models (every 10 updates, terminal rounds, demonstrations, and on pause/window change) instead of after every training step, cutting storage writes.
- Canvas double taps use the same gesture builder as fast/marker mode, so the double-tap interval is consistent.
- Game-window selection rule moved to `WindowChoice` with a unit test covering foreign, billing and marker-editor cases.

## 1.0.9 64x64 시각 입력 · 점수 지정/자동 감지 · 글자 없는 죽음 감지

빠른 모드(화면 공유)에서 길 건너기처럼 점수 이름표도 "game over" 글자도 없는 게임을 학습할 수 있도록 바꿨습니다.

### 바뀐 점
- **빠른 모드 입력 64x64**: 화면 공유 프레임을 64x64(칸마다 2x2 표본)로 줄여 정책 입력으로 씁니다. 채널은 밝기·직전 프레임과의 차이·빨강-파랑·초록-자홍 4개. 맨 위 4줄(1/16, 상태 표시줄 띠)만 가립니다(예전 16x16 빠른 모드는 위 1/4을 가렸음).
- **신경망: 작은 합성곱 DQN**(`ConvPolicy`). 4x64x64 → 합성곱 4x4/2(8) → 32x32 → 4x4/2(16) → 16x16 → 3x3/2(16) → 8x8 → 1024+보조 8 → 완전연결 64 → 행동 30. 매개변수 72,966개, 모델 파일 약 292KB.
  - 완전연결만 쓰면 64x64x4=16,384 입력 × 은닉 48 ≈ 79만 개 가중치(약 3MB)가 되고, 차가 화면 왼쪽에 있을 때와 오른쪽에 있을 때를 서로 다른 입력으로 따로 배워야 합니다. 합성곱은 같은 필터를 모든 위치에 쓰므로 차·통나무·캐릭터를 위치와 상관없이 같은 특징으로 알아보고, 마지막 완전연결층이 "어디에 있는지"를 봅니다. 그래서 작고 빠르며 적은 경험으로 배웁니다.
  - JVM 단위 테스트 측정(이 개발 환경 CPU): 추론 1회 약 1.0ms, 학습 1회(새 경험 1 + 재생 3, Adam) 약 9.9ms. 폰 CPU는 이보다 느릴 수 있으며 실기기 측정은 아직 없습니다. 추론은 80ms 이상 간격의 행동 결정 때만 하고, 학습은 기존처럼 별도 백그라운드 스레드(fastLearner)의 복사본에서 돌아 45ms 프레임 주기와 메인 스레드를 막지 않습니다.
- **저장: SharedPreferences → 앱 내부 파일**. `files/fast_v2/<게임_화면크기_..._conv1>/model.bin`·`replay.bin`. 별도 저장 스레드에서 임시 파일에 쓴 뒤 원자적 이름 변경(겹친 저장 요청은 최신 것 하나만 씀). 불러오기도 백그라운드. 재생 메모리는 최근 384개 전이, 파일에는 최근 64개만 프레임을 바이트(밝기 uint8·색 int8)로, 같은 프레임은 한 번만 넣고 deflate 압축(움직이는 장면 64개 기준 약 140KB). 저장 빈도는 1.0.8과 같음(10 업데이트마다·라운드 끝·사람 시범·일시정지/창 변경).
- **점수 지정**(오버레이 `점수 지정`): 게임 위에 노란 사각형이 뜹니다. 안쪽을 끌면 이동, 오른쪽 아래 모서리를 끌면 크기 조절. 점수 숫자를 덮고 `저장`. `지정 해제`로 지웁니다. 버튼 지정과 같은 규칙: 편집 중 AI 조작 정지, 패널/사각형 터치는 게임에 전달되지 않음, 게임 창·화면 크기가 바뀌거나 결제 창이 뜨면 닫힘. 게임·화면 크기별로 저장(`score_region_v1`). 영역 안에 숫자가 정확히 하나일 때만 점수로 쓰고, 숫자가 여럿이거나 글자와 섞였거나 시계 형식이면 사용하지 않습니다.
- **점수 자동 감지**(지정 영역이 없을 때): 이름표 없는 OCR 숫자 중에서 ① 같은 자리(작은 허용 오차)에 계속 보이고(최근 관측의 75% 이상, 6회 이상) ② 작은 폭으로 2번 이상 오르고 ③ 0 근처로 돌아가는 것(라운드 재시작) 말고는 줄지 않고 큰 점프가 없으며 ④ 매 관측마다 오르는 시계 같은 숫자가 아니고 ⑤ 같은 줄 가까이에 글자·단위·기호(코인/보석 등 재화, Lv, 시간, x배수, %, /, 가격)가 없는 숫자만 후보입니다. 후보가 하나면 사용, 둘 이상이면 그중 정확히 하나만 0 근처로 리셋된 적이 있을 때(점수는 라운드마다 0으로, 재화는 그대로) 그것을 쓰고, 아니면 사용하지 않습니다(보상 없음 유지).
- **우선순위**: 지정 영역 > 이름표 있는 기존 점수(RewardModel/GoalSelector) > 자동 감지. 어느 것이든 기존 ProgressTracker 규칙(증가=보상, 큰 점프는 두 번 확인, 감소는 보상 없음)을 그대로 씁니다. 오버레이 상태 둘째 줄에 `점수[지정 영역] 12`, `점수[score] 12`, `점수[자동 12%,5%] 12`(화면 위치 %), `점수 없음 · …`이 표시됩니다.
- **죽음 감지(글자 없이)**
  1. `죽음 등록`: 죽은 화면에서 누르고 5초 안에 한 번 더 누르면 현재 화면(16x16 축소 색 이미지)을 죽음 화면으로 등록합니다. 최근 플레이 화면 3장 이상과 확실히 달라야 등록되며(아니면 거절), 일치 기준도 그 차이에서 정합니다. 이후 비슷한 화면이 연속 2회 이상(150ms 이상 이어서) 보이면 패배(-2). 등록 후 버튼이 `죽음 해제`로 바뀌어 지울 수 있습니다. 게임·화면 크기별 저장(`death_v1`). 빠른 모드에서만 등록·사용됩니다.
  2. 점수(지정 영역 또는 자동 감지)가 0보다 크다가 0이 되어 2회 연속, 또는 사라져 3회 연속 확인되면 패배(-2). 애매한 판독은 세지 않습니다.
  - 한 번의 죽음을 여러 규칙이 겹쳐 두 번 세지 않습니다(3초 안의 중복 무시). 죽음 화면으로 확인된 동안의 행동은 학습 표본으로 쓰지 않습니다. 패배 학습 표본은 직후 화면 전환·사람 터치로 버려지지 않습니다(일시정지·게임/창 변경 때는 버림).
  - 결제/광고 차단, 다른 앱 창 차단, 재시작 버튼 규칙(유일한 접근성 재시도 버튼·정확한 재시작 글자만)은 바뀌지 않았습니다. 새 죽음 감지는 보상만 정하고 재시작 버튼을 누르지 않습니다.

### 기존 학습 데이터
- 빠른 모드 정책은 입력 형식이 바뀌어 새 이름공간(`..._conv1`, `files/fast_v2`)에서 **처음부터 다시 학습**합니다. 예전 빠른 모드 16x16 모델(`game_v2_..._fast_..._v1` 환경설정)은 불러오지 않으며 지우지도 않고 그대로 둡니다.
- 스크린샷/OCR 경로(이름 있는 버튼 DQN, 화면 터치/탭 게임, 성과 검증)는 16x16 입력과 기존 저장 데이터를 그대로 씁니다(명확히 분리). 버튼 지정(`markers_v1`)도 그대로입니다.

### 사용 순서(권장)
1. 화면 공유로 AI 시작 → 오버레이 둘째 줄에서 점수 상태 확인. `점수[자동 x%,y%]` 위치가 실제 점수면 그대로 두고, 다르거나 `점수 없음`이면 `점수 지정`으로 점수 숫자를 덮고 저장.
2. 한 판 플레이(또는 AI가 플레이)하다 죽은 화면이 나오면 `죽음 등록`을 두 번(5초 안). 거절되면 다음 죽음에서 다시.
3. 오버레이의 `패배 n` 수가 실제 죽음 수와 맞는지 확인. 틀리면 `죽음 해제`.

### 미검증
실기기(Galaxy Z Fold7)에서 64x64 샘플링 부하, 추론/학습 시간, 발열, 점수 지정 편집기 터치, 자동 감지·죽음 감지 정확도, 실제 게임 학습 성과는 확인하지 않았습니다. docs/DEVICE-ACCEPTANCE.md의 1.0.9 항목을 보세요.

## 1.0.10 편집 사각형 위치 수정
- `점수 지정` 사각형과 `버튼 지정` 편집 창이 상태 표시줄·카메라 구멍 영역 아래로만 놓여 화면 맨 위 점수를 덮을 수 없던 문제를 고쳤습니다. 편집 창을 게임·제스처와 같은 화면 좌표로 배치합니다(실기기 미검증).

## 1.0.11 지정 영역 점수 전용 인식 · 확인 버튼
- **영역 전용 OCR**: 점수 영역이 지정돼 있으면(화면 공유 고속 모드) 같은 스크린샷의 축소 전 원본에서 영역을 사방 15% 여유를 두고 잘라, 영역 높이가 약 128px(96~160px 범위면 그대로)이 되도록 확대하고 흑백·대비 늘이기 후 따로 OCR 합니다. 전체 화면 OCR 과 영역 OCR 이 둘 다 끝난 뒤 같은 프레임 결과로 함께 처리하므로 한 프레임 늦은 값은 쓰지 않습니다. 영역 OCR 이 없을 때(잘라내기 실패 등)만 예전처럼 전체 화면 글자로 읽습니다.
- **관대한 숫자 해석(지정 영역만)**: O/o/D/Q→0, l/I/|/i/!→1, Z/z→2, S/s→5, G/b→6, B→8, g/q→9 로 바꿔 전부 숫자이고 7자리 이하일 때만 점수로 씁니다. 숫자가 없는 글자(`SCORE` 등)는 무시하고, 숫자와 다른 글자가 섞이면(`1:30`, `x2`) 거부합니다. 같은 줄에서 글자 높이의 0.8배 이내로 붙은 숫자 조각은 합치고(`1 2`→12), 떨어진 숫자 둘은 `숫자 여러 개`로 거부합니다. 자동 감지/이름표 경로는 바뀌지 않았습니다.
- **상태 줄**: `점수[지정 영역] 123` 또는 `점수[지정 영역] 인식 못 함 · 이유 "영역에서 읽은 글자(최대 12자)"`. 이유는 `영역에 글자 없음`, `영역 글자 "…"`(숫자로 볼 수 없는 글자), `숫자와 글자 섞임`, `숫자 여러 개`, `숫자 7자리 초과`, `영역 OCR 오류`.
- **편집기 `확인` 버튼**: 저장 전에 지금 사각형 위치로 게임 창을 한 번 캡처(같은 창·같은 크기 검사)해 영역 OCR 을 하고 패널에 `읽은 값: 123 · 맞으면 저장` 또는 `확인 결과: 인식 못 함 · …`를 보여 줍니다. 확인 중에는 사각형·버튼이 잠기며 게임에는 아무 입력도 보내지 않습니다. 창 변경·결제 창이면 편집기가 닫힙니다.

### 미검증
실기기에서 픽셀/외곽선 글꼴 점수(길 건너기 류)가 실제로 읽히는지, 영역 OCR 추가로 늘어난 프레임 시간·발열, `확인` 버튼 동작은 확인하지 않았습니다. docs/DEVICE-ACCEPTANCE.md 의 1.0.11 항목을 보세요.

## 1.0.12 죽음 영역
`죽음 등록`이 화면 전체 16x16 축소 이미지(`death_v1`) 대신 **사용자가 지정한 영역**만 비교합니다. 판마다 배경이 달라도 죽었을 때만 나타나는 고정 요소(결과 패널, 다시 하기 버튼 모양 등)만 보므로 안정적입니다.

### 바뀐 점
- **편집기**: 오버레이 `죽음 등록`(등록 후에는 `죽음 영역`)을 누르면 `점수 지정`과 같은 사각형 편집기(빨간색)가 뜹니다. 같은 안전 규칙: 편집 중 AI 조작 정지, 패널·사각형 터치는 게임에 전달되지 않음, 게임 창·화면 크기가 바뀌거나 결제 창이 뜨면 닫힘. 버튼은 `저장`·`확인`·`죽음 해제`(등록돼 있을 때)·`취소`. 화면 공유(빠른 모드)에서만 열립니다.
- **템플릿**: `저장`을 누르면 게임 창 스크린샷(축소 전 원본)에서 영역을 잘라 **긴 변 64px**(비율 유지, 예: 60%x15% 영역 → 64x35)로 면적 평균 축소한 색 이미지를 만듭니다. 게임·화면 크기별로 `files/death_region_v1/<게임_가로x세로>.bin`에 저장(임시 파일 후 원자적 이름 변경, 약 8KB).
- **판정 방식(영역 크기에 따라 자동 선택)**
  - 영역이 64x64 고속 그리드에서 가로·세로 중 긴 쪽 16칸 이상, 짧은 쪽 6칸 이상(예: 화면 폭 25% x 높이 10%)이면 **고속 판정**: 화면 공유 프레임마다(약 22Hz) 그 영역의 그리드 칸만 비교합니다. 비교 기준은 편집기를 연 순간의 화면 공유 프레임에서 같은 영역을 잘라 둔 그리드 템플릿입니다(실시간 프레임과 같은 샘플링이라 표본 방식 차이로 생기는 오차가 없음). 저장 때 스크린샷 템플릿과 이 그리드 템플릿이 서로 크게 다르면(편집기를 연 뒤 화면이 바뀜) 등록을 거절합니다.
  - 그보다 작은 영역(작은 아이콘·버튼 등은 그리드에서 수십 칸 이하라 구별력이 낮음) 또는 편집기를 열 때 화면 공유 프레임이 없었으면 **스크린샷 판정**: 스크린샷마다(빠른 모드에서 약 0.65~1초) 원본에서 영역을 잘라 템플릿 크기로 축소해 비교합니다. 정확하지만 느리므로 연속 2회 일치 사이 허용 간격을 2.5초로 둡니다(고속 판정은 1초).
  - 이유: 고속 판정은 죽은 직후 0.1~0.2초 안에 확정돼 죽기 직전 행동에 -2가 정확히 가지만 작은 영역은 해상도가 부족합니다. 작은 영역만 스크린샷 원본을 써서 해상도를 지킵니다.
- **등록 거절 규칙**: 편집기를 열기 1.5초 전까지의 최근 플레이 화면(고속: 64x64 그리드 최대 48장, 스크린샷: 256px 축소 화면 최대 12장)의 같은 영역과 비교해 차이 0.08 이상인 화면이 3장 이상이어야 등록됩니다. 일치 기준은 그 최소 차이의 0.4배(0.03~0.08). 단색/빈 영역도 거절. 거절 이유와 최소 차이가 패널에 표시됩니다.
- **패배 규칙(기존 유지)**: 연속 2회 이상(150ms 이상 이어서) 일치하면 패배(-2). 다른 규칙(점수 0 리셋, 글자 결과 화면)과 3초 안 중복은 무시. 죽음으로 확정된 동안의 행동은 학습 표본에서 제외. 영역이 3번 연속 불일치하면 다시 플레이로 봅니다. 등록 직후 지금 보이는 죽음은 이미 본 것으로 처리(늦은 -2 없음).
- **`확인` 버튼**: 지금 화면을 한 번 캡처해 ① 등록된 템플릿이 있으면 `등록 영역 지금 일치 0.02 (기준 0.05, 스크린샷 비교)`/`불일치 0.31`, ② 사각형이 등록 영역과 다르거나 아직 없으면 `이 사각형 등록 가능 · 최근 플레이와 최소 차이 0.21 · 고속 판정` 또는 `이 사각형 등록 불가 · 이유`를 보여 줍니다. 저장하지 않으며 게임에 입력도 보내지 않습니다.
- **상태 줄**: 둘째 줄 끝에 `죽음 영역 등록됨[고속] · 현재 불일치 0.31`(또는 `[스크린샷]`, `일치 0.02`).

### 예전 데이터
- 예전 `death_v1`(화면 전체 16x16) 등록은 **무시**합니다(불러오지 않음, 지우지도 않음). 화면 전체 비교라 영역 템플릿으로 변환할 수 없으므로 죽음 영역을 새로 등록해야 합니다.
- 빠른 모드 모델(`files/fast_v2/..._conv1`), 점수 영역(`score_region_v1`), 버튼 지정(`markers_v1`)은 그대로 씁니다.

### 사용 순서
1. 화면 공유로 AI 시작 후 몇 판 플레이(등록에는 최근 플레이 화면이 필요).
2. 죽은 화면(결과 패널·다시 하기 버튼이 보이는 상태)에서 `죽음 등록` → 빨간 사각형으로 죽었을 때만 보이는 부분을 덮기 → `확인`으로 `등록 가능` 확인 → `저장`.
3. 다음 판에서 죽을 때 `패배 n`이 1씩 오르고, 플레이 중 상태 줄이 `현재 불일치 …`로 유지되는지 확인. 틀리면 `죽음 영역` → `죽음 해제` 또는 사각형을 옮겨 다시 저장.

### 미검증
실기기에서 고속/스크린샷 판정 정확도, 화면 공유 색(HDR·색공간)과 스크린샷 차이, 오버레이 버튼 띠와 겹친 영역의 판정, 편집기 동작은 확인하지 않았습니다. JVM 측정: 고속 판정 영역 비교 1회 약 0.02ms, 스크린샷 판정(1312x296 잘라 64x35로 축소·비교) 약 1.8ms(이 개발 환경 CPU). docs/DEVICE-ACCEPTANCE.md 의 1.0.12 항목을 보세요.

## 1.0.13 전부 64x64 · 학습 범위 지정
앱 전체의 시각 입력이 64x64 로 통일됐고, AI 가 볼 화면 범위를 지정할 수 있습니다.

### 전부 64x64
- **스크린샷/OCR 경로**(이름 있는 버튼 DQN, `터치 게임`, 버튼 없는 화면 학습·지정 마커 화면 학습, 성과 검증)도 화면 공유 고속 경로와 같은 64x64 입력(밝기·직전 프레임 차이·빨강-파랑·초록-자홍 4채널)을 씁니다. 16x16 특징 벡터(`VisualEncoder` 16x16, 702개 값)는 없어졌습니다.
- **정책: 합성곱 DQN(`ConvPolicy`) 재사용**. 고속 경로와 같은 합성곱 3층·완전연결 64 구조이고, 추가 입력만 다릅니다: 고속 8개(장르·움직임·대비 등, 파일 형식 그대로) / 스크린샷 62개(같은 8개 + 추적 영역 6개x7 + 선택 사항인 의미 역할 12). 매개변수 76,422개, 모델 약 306KB. 행동 수(30)·마스크·안전 규칙은 그대로.
- **저장: 파일**. `files/shot_v1/<게임_화면크기_목표_s64[_범위]>/model.bin`·`replay.bin`·`checkpoint.bin`(회귀 복구용 최고 성적 모델). 백그라운드 스레드에서 불러오고 임시 파일 후 원자적 이름 변경으로 저장(고속 경로와 같은 방식). 환경설정(`game_v3_…`)에는 계획·전략·복구 통계 같은 작은 글자만 남고 모델 문자열은 저장하지 않습니다. 모델을 불러오는 동안 해당 경로는 조작·학습하지 않습니다(`모델 불러오는 중`).
- **바꾼 곳(grep 기준)**: `VisualEncoder`(64x64, `FineEncoder.Input` 반환), `NeuralPolicy`(16x16 DQN 삭제, 행동 상수만), `GameStore`(파일 모델), 터치 게임 `TapLearning`, `CanvasPolicy`(새로움 키 8x8, 변화량 64x64), `GameEvaluation`(시작 화면 지문), `ExperiencePlanner` 키(64x64 를 4x4 평균), `VisualActionInference`·`FastImitation`(64x64 를 4x4 평균), `TemporalCredit`·`FastCredit`(64x64 입력 보관), `RegionTracker`(64x64 격자, 최소 덩어리 = 예전 16x16 의 2칸과 같은 화면 비율), `SemanticTracks`(64 추적 영역 사용), `ProjectionFeed`·`FastVision.comparable`(64x64 프레임, 위 1/4 무시는 그대로), 데모 벤치마크 `AgentBenchmark`·`EpisodeBenchmark`(64x64 그림 + 합성곱 정책, 4개 과제 모두 80/80 정답).
- **바꾸지 않은 곳과 이유**
  - `PixelTemplateControls`·`MarkerLayout` 패치, `PixelPad`·`PixelJoystick`·`FastVision.find`: 16x16 이 아니라 스크린샷을 긴 변 256px 로 줄인 화면에서 동작합니다. 64 로 낮추면 오히려 해상도가 떨어지므로 그대로 둡니다. 그래서 **`버튼 지정`(markers_v1)은 그대로 유효**합니다(다시 할 필요 없음).
  - `ExperiencePlanner`·`VisualActionInference`·`FastImitation`·`CanvasPolicy` 의 4x4/8x8 요약: 정책 입력이 아니라 "같은 장면인지" 묶는 의도적으로 거친 키/역동학 요약입니다. 원본은 64x64 에서 계산합니다.
  - 실험실 데모(`DemoActivity`): 그림이 아니라 기호 상태(x:y:tick:score)를 쓰는 Q-표라 시각 입력이 없습니다. 기존 저장값 그대로.
- **측정(JVM, 이 개발 환경 CPU)**: 메인 스레드 프레임당 처리 — 스크린샷 경로(64x64 인코딩+영역 추적+추론) 약 1.4ms, 고속 경로(인코딩+추론) 약 1.1ms. 학습 1회(새 경험 1 + 재생 3, Adam)는 약 8.8ms 로 백그라운드 스레드에서만 실행. 스크린샷을 64x64 로 줄이는 `Bitmap` 축소는 안드로이드 네이티브라 JVM 에서 측정하지 못했습니다(예전 16x16 축소와 같은 호출, 실기기 확인 필요).

### 학습 범위 지정
- 오버레이 둘째 줄의 `학습 범위` → 초록 사각형 편집기(점수/죽음 편집기와 같은 안전 규칙: 편집 중 AI 정지, 패널·사각형 터치는 게임에 전달 안 됨, 창 변경·결제 창이면 닫힘). `저장`·`확인`·`지정 해제`·`취소`.
- `확인`: 지금 화면을 한 번 캡처해 **AI 가 실제로 볼 64x64 그림**을 패널에 미리 보여 주고 `원본 1310x880px 를 늘려 맞춤` 처럼 크기를 알려 줍니다(저장·게임 입력 없음).
- 지정하면 그 영역만 잘라 64x64 정책 입력으로 씁니다(고속 경로: 화면 공유 프레임에서 그 영역을 직접 64x64 로 표본 추출 / 스크린샷 경로: 원본 스크린샷에서 잘라 64x64 로 축소). **비율은 늘이기**(여백 없음): 64x64 칸이 모두 게임 화면을 담고, 범위마다 모델이 따로라 늘이는 비율이 항상 같아 학습에 문제가 없습니다. 여백을 넣으면 그만큼 입력 칸이 낭비됩니다. 지정하지 않으면(또는 화면 전체를 덮으면) 지금처럼 게임 창 전체.
- 게임·화면 크기별 저장(`learn_view_v1`). 범위가 바뀌면 입력 의미가 바뀌므로 **범위별 새 모델 이름공간**(`…_v<왼위오아래 0.1% 단위>`, 예: `_v200100700900`)으로 학습하고 예전 범위·전체 모델은 지우지 않습니다. 같은 범위로 되돌리면 그 범위 모델을 이어서 씁니다. 범위를 바꾸면 진행 중인 학습 전이는 버립니다.
- 학습 범위는 **보는 입력만** 바꿉니다. 터치 가능한 위치·버튼/마커·점수 영역 OCR·죽음 영역 판정·결제/광고/다른 창 안전 검사·게임 화면 일치 검사(`FastVision.comparable`)는 지금처럼 게임 창 전체 기준입니다. 의미 분석(선택 기능)의 상자는 창 좌표라 추적 영역을 창 좌표로 바꿔 연결합니다.
- 상태 줄 맨 위에 `학습 범위: 전체` 또는 `학습 범위: 지정 (20%,10% 50×80%)`.

### 기존 데이터와 다시 해야 할 일
- 스크린샷/OCR 경로 학습(이름 있는 버튼 DQN·터치 게임·화면 학습)은 새 이름공간(`game_v3_…` + `files/shot_v1`)에서 **처음부터 다시 학습**합니다. 예전 16x16 데이터(`game_v2_…` 환경설정)는 불러오지 않고 지우지도 않습니다. 화면 상태의 학습 수·사람 시범 수·복구 수도 0 부터 다시 셉니다.
- 화면 공유 고속 경로는 학습 범위를 지정하지 않으면 1.0.9~1.0.12 모델(`files/fast_v2/…_conv1`)을 그대로 이어서 씁니다. 범위를 지정하면 그 범위의 새 모델로 시작합니다.
- 다시 할 필요 없음: `버튼 지정`(markers_v1, 256px 패치라 해상도 변화 없음), `점수 지정`(score_region_v1), `죽음 영역`(death_region_v1). `터치 게임` 위치는 원래 세션마다 다시 지정합니다.

### 사용 순서
1. AI 시작 후 오버레이 맨 위 `학습 범위: 전체` 확인.
2. 길 건너기처럼 아래쪽 광고 띠·위쪽 점수판이 학습에 방해되면 `학습 범위` → 초록 사각형으로 플레이 영역만 덮기 → `확인`으로 64x64 미리보기 확인 → `저장`. 상태가 `학습 범위: 지정 (…)`으로 바뀌고 새 모델로 학습을 시작합니다.
3. 되돌리려면 `학습 범위` → `지정 해제`(전체 모델로 돌아감).

### 미검증
실기기에서 64x64 스크린샷 축소·합성곱 추론 시간과 발열, 스크린샷 경로 합성곱 정책의 실제 학습 성과, 학습 범위 미리보기/편집기 동작, 범위 지정 후 고속 경로 표본 추출(두 번째 격자) 부하는 확인하지 않았습니다. docs/DEVICE-ACCEPTANCE.md 의 1.0.13 항목을 보세요.

## 1.0.14 학습 범위 제거 · 그리드 보기 · 고정 상태판 · 죽음 벌점 개선

### 학습 범위 지정 기능 제거
- 1.0.13 의 `학습 범위` 버튼·편집기·범위별 모델 이름공간·화면 공유 두 번째 격자 표본 추출을 없앴습니다. AI 는 항상 **게임 창 전체**를 64x64 로 봅니다.
- 이미 저장된 `learn_view_v1` 값과 범위 모델(`…_v<숫자>` 폴더)은 **읽지 않지만 지우지도 않습니다**. 전체 기준 모델(`files/fast_v2/…_conv1`, `files/shot_v1/…_s64`)은 그대로 이어서 씁니다.

### 그리드 보기 (오버레이 `그리드`, 기본 꺼짐)
- 켜면 AI 가 실제로 64x64 로 나눠 보는 칸 경계에 1px 반투명 선을 그립니다. 선 위치는 정책 입력 표본 추출과 같은 함수(`GridGeometry`)로 계산합니다.
  - 고속(화면 공유): 게임 창 전체의 화면 공유 표본 칸(칸마다 2x2 점). 정책 입력에서 가리는 맨 위 4줄은 **주황 선**, 나머지는 하늘색.
  - 스크린샷 경로: 같은 칸 경계(게임 창 전체를 64x64 로 축소, 가리는 줄 없음). 이 경로는 게임 창만 캡처하므로 선이 학습에 들어가지 않습니다.
- **터치 방해 없음**: 그리드 창은 터치·포커스를 받지 않습니다(FLAG_NOT_TOUCHABLE|NOT_FOCUSABLE). "게임 위를 덮는 창" 검사에서는 **우리 그리드 창만** 예외(접근성 오버레이 종류 + 표식 + 우리 앱 + 그리드 영역 안 + 표시 중일 때만). 결제 앱 창 검사는 예외보다 먼저 그대로 하고, 다른 창 검사·광고/결제 차단은 바뀌지 않았습니다.
- **학습 방해 없음**: 화면 공유에는 오버레이가 찍히므로 표본 점이 선에서 충분히 떨어져 있는지(축소된 화면 공유 해상도에서 0.5px 여유, 면적 평균·쌍선형 축소 모두 고려) 프레임마다 확인합니다. 합성 프레임 단위 테스트에서 Fold7 내부 화면(전체·반 분할·여백 있는 창)은 선이 있어도 인코딩 결과가 완전히 같습니다.
  - 보장 못 하는 경우(커버 화면처럼 칸이 좁은 화면, 창이 움직여 선이 옛 위치에 있는 순간)는 **그리드 표시 중 그 프레임을 학습·고속 죽음 영역 판정·플레이 참고 화면·죽음 편집기 템플릿에 쓰지 않습니다**. 상태판 `그리드:` 줄에 `칸이 좁아 … 건너뜀`으로 표시됩니다. 커버 화면에서 학습하려면 그리드를 끄세요.
  - 점수 영역 OCR, 스크린샷 판정 죽음 영역은 게임 창만 찍는 스크린샷을 쓰므로 영향이 없습니다.
- 일시정지·편집용 픽셀 선택·게임 창 없음일 때 숨기고, 창 크기/위치가 바뀌면 따라갑니다. 새 세션은 꺼진 상태로 시작합니다.

### 고정 항목 상태판
- 항목과 순서가 항상 같습니다: `상태` / `속도·학습`(속도·학습 수·시범 수) / `점수`(출처·값·인식 실패 이유와 원문) / `패배`(횟수·마지막 시각·근거: 죽음 영역 일치 값과 기준, 점수 0 리셋 등 · 현재 일치/불일치 값) / `보상`(마지막·최근 1분 +합·-합) / `죽음 연출`(아래) / `그리드` / `최근 이벤트` 5개(시각 포함, 같은 메시지는 `(x3)`으로 합침).
- 지연·오류·저장·취소 같은 순간 메시지는 `상태` 줄을 덮지 않고 최근 이벤트에 쌓입니다. 약 2Hz 로 갱신.
- 오버레이는 기본 **접힘**: `패배 n · 점수 n · 학습 n` 한 줄과 `펼치기`. 펼치면 전체 상태판과 죽음 연출 시간 버튼이 보입니다. 상태판이 커진 만큼 그 영역에는 AI 제스처를 보내지 않으므로 평소에는 접어 두세요.
- 앱 메인 화면도 같은 항목·같은 형식으로 보여 주고, 그 아래에 스크린샷 경로 진단 정보(예전 상태 줄의 세부 내용)를 따로 붙입니다.
- 패배 수에 이제 결과 글자(game over 등)로 감지된 패배도 포함됩니다(고속·스크린샷 경로 모두, 같은 패배 중복 없이).

### 죽음 벌점 개선
- 죽음 화면(죽음 영역 일치·점수 0 리셋/사라짐·결과 글자)이 **처음 보인 시각**에서 **실제 죽은 순간**을 추정합니다(`DeathTiming`, 게임별 저장 `death_timing_v1`).
  1. 수동 설정이 있으면 `처음 보인 시각 - 수동 연출 시간`.
  2. 없으면 이 게임에서 배운 "죽은 순간→죽음 화면" 시간의 중앙값(최근 9번 중, 3번 이상 모였을 때).
  3. 그것도 없으면 이번 죽음의 **화면 반응 단서**: 행동마다 화면(64x64)이 얼마나 바뀌었는지 기록해, 3.5~12초 전 평소 변화량의 중앙값 대비 40% 미만인 "반응 없는" 행동이 2번 이상 이어져 죽음 화면까지 닿으면, 그 직전 마지막으로 반응한 행동의 끝을 죽은 순간으로 봅니다. 이 단서는 매번 학습 표본으로 쌓입니다.
  4. 단서가 없으면 죽음 화면이 처음 보인 시각.
  - 어떤 경우든 **마지막 점수 증가 시각보다 앞으로 가지 않습니다**(점수가 오를 때는 살아 있었음). 최대 3초 전.
- **-2 배분 규칙**: 추정 죽은 순간 직전 1.5초 안에 끝난 행동들(없으면 그 직전 마지막 행동, 그것도 없으면 직후 첫 행동)에만 나눕니다. 죽은 순간에 가장 가까운 행동이 가장 크고 거슬러 올라갈 때마다 0.6배(예: 5개면 약 -0.87, -0.52, -0.31, -0.19, -0.11). 가장 가까운 그 행동이 종료(terminal) 표본입니다.
- 이를 위해 점수 보상으로 정산된 행동은 2초 동안 보류했다가 학습에 넘깁니다(죽음 화면이 늦게 떠도 직전 행동에 닿도록).
- **추정 죽은 순간 이후(연출 중) 행동은 학습에서 빼지 않습니다**: 지금처럼 학습 표본으로 남고 벌점만 받지 않습니다(자기 보상, 미정산이면 0). 기존 "죽음으로 확정된 동안의 행동 제외" 규칙은 그대로입니다.
- 상태판 `죽음 연출:` 줄에 `자동 0.80s (죽음 5회 중앙값) · 마지막 화면 반응 0.75s` / `추정 중 · 표본 1/3` / `수동 1.20s` 등이 표시되고, 패배 근거에 `추정 사망 n.nns 전`이 붙습니다.
- **수동 설정**: 상태판 `펼치기` → `연출 -0.1s` / `연출 +0.1s`(현재 값에서 조절, 0~3초) / `연출 자동`. 게임(패키지)별로 저장됩니다.

### 사용법
1. 화면 공유로 AI 시작 → 오버레이 아래 한 줄로 패배·점수·학습 확인, 자세한 것은 `펼치기`.
2. 칸을 보고 싶으면 `그리드`. 상태판 `그리드:` 줄이 `학습·판정 정상`인지 확인(커버 화면이면 학습을 건너뛰니 확인 후 끄기).
3. 몇 번 죽은 뒤 `죽음 연출:` 값이 실제 연출과 다르면 `연출 ±0.1s`로 맞추기.

### 미검증
실기기에서 그리드 창이 터치·제스처를 막지 않는지, 접근성 창 목록에서 그리드 창이 어떻게 보고되는지, 화면 공유 축소 방식(선이 정말 표본에 안 섞이는지), 상태판 크기·가독성, 죽음 순간 추정의 정확도와 학습 효과는 확인하지 않았습니다. docs/DEVICE-ACCEPTANCE.md 의 1.0.14 항목을 보세요.

## 1.0.15 학습 범위 복원 (게임마다 다르게) · 그리드/상태판과 통합

### 학습 범위 다시 사용
- 1.0.14 에서 없앴던 `학습 범위`를 1.0.13 동작 그대로 되살렸습니다(오버레이 둘째 줄 `점수 지정 · 죽음 등록 · 학습 범위 · 그리드`).
  - 초록 사각형 편집기: `저장`·`확인`·`지정 해제`·`취소`. 점수/죽음 편집기와 같은 안전 규칙(편집 중 AI 정지, 패널·사각형 터치는 게임에 안 감, 게임 창이 바뀌거나 결제 창이면 닫힘).
  - `확인`: 지금 화면을 한 번 찍어 **AI 가 실제로 볼 64x64 그림**을 패널에 보여 줍니다(저장·게임 입력 없음).
  - 지정 안 하면(또는 화면 전체를 덮으면) 게임 창 전체, 지정하면 그 영역만 잘라 64x64 로 늘여 입력합니다.
  - 범위는 **보는 입력만** 바꿉니다. 터치 위치·버튼/마커·점수 영역 OCR·죽음 영역 판정·결제/광고/다른 창 안전 검사·재시작 규칙은 그대로 게임 창 전체 기준입니다.

### 게임마다 다른 범위
- 범위는 **게임(패키지) + 게임 창 크기**별로 저장됩니다(`learn_view_v1`, 점수·죽음 영역과 같은 키 `패키지_가로x세로`). 그래서 게임마다 다른 범위를 쓸 수 있고, 범위를 지정하지 않은 게임은 전체 화면입니다.
- 다른 게임으로 바꾸면 그 게임의 범위(없으면 전체)로 **즉시** 바뀝니다. 범위가 바뀌면 진행 중인 학습 전이는 버리고 그 범위의 모델(`…_v<숫자>`)을 열어 이어서 학습합니다.
- **화면 크기가 바뀌면(접기/펼치기, 분할 화면, 회전)** 다른 키로 봅니다. 그 크기에 저장된 범위가 있으면 그것을, 없으면 **전체**를 씁니다. 예: 펼친 화면(2176x1812)에서만 범위를 지정했다면 접은 커버 화면에서는 전체 화면으로 학습하고, 다시 펼치면 지정한 범위로 돌아갑니다. 크기마다 따로 지정할 수 있습니다. (모델도 원래 화면 크기별이라 크기마다 따로 학습됩니다.)
- 상태판 펼친 화면에 고정 항목 `학습 범위: 전체` / `학습 범위: 지정 (20%,10% 50×80%)`이 추가됐습니다(그리드 아래, 최근 이벤트 위). 접힌 한 줄은 그대로입니다.

### 1.0.13/1.0.14 데이터
- 1.0.13 에서 저장한 `learn_view_v1` 값과 범위 모델(`files/fast_v2/…_conv1_v…`, `files/shot_v1/…_s64_v…`)을 **그대로 다시 읽어 이어서** 씁니다(키·형식 변경 없음).
- 주의: 1.0.13 에서 범위를 지정했던 게임은 1.0.15 에서 다시 **그 범위 모델**로 학습합니다. 1.0.14 동안 쌓인 학습은 전체 화면 모델에 있으므로, 그 학습을 이어 쓰려면 `학습 범위` → `지정 해제`를 누르세요(전체 모델로 돌아감, 범위 모델은 지워지지 않음).

### 그리드 보기와 함께
- 범위가 지정되면 `그리드`는 **AI 가 실제로 보는 범위 안의 64x64 칸**을 그립니다(선은 범위 안에만). 칸 계산은 화면 공유 표본 추출·스크린샷 경로와 같은 함수(`GridGeometry.area`)를 씁니다. 고속 경로에서 맨 위 4줄 가림(주황)은 범위가 창 맨 위에서 시작할 때만 있습니다(1.0.13 과 같음).
- 1.0.14 의 보장 규칙을 그대로 적용합니다: 화면 공유 프레임에서 학습·판정에 읽는 모든 표본 점이 그리드 선에서 충분히 떨어져 있는지 프레임마다 확인하고, 보장 못 하면 **그리드 표시 중 그 프레임은 학습·고속 죽음 판정·플레이 참고 화면에 쓰지 않습니다**. 범위가 있으면 (1) 범위 격자 표본(정책 입력)과 (2) 창 전체 격자 표본(죽음 영역 판정용) 둘 다 범위 선과 떨어져야 합니다.
  - 상태판 `그리드:` 줄에 이유를 표시합니다: `범위 칸이 좁아 …` 또는 `범위 선이 창 전체 표본(죽음 판정용)에 닿을 수 있음 → 표시 중 고속 학습·고속 죽음 판정 건너뜀`.
  - 계산해 보면 범위를 지정한 상태에서는 Fold7 내부 화면에서도 대부분 이 조건을 만족하지 못합니다(두 격자 칸 간격이 달라 선이 창 전체 표본 근처를 지나감). 즉 **범위 + 그리드 표시 중에는 고속 학습이 대부분 멈춥니다**. 칸을 확인한 뒤 그리드를 끄면 정상 학습합니다. 스크린샷 경로는 게임 창만 찍으므로 영향이 없습니다.

### 사용법
1. 게임에서 AI 시작 → 상태판 `펼치기`로 `학습 범위: 전체` 확인.
2. `학습 범위` → 초록 사각형으로 플레이 영역만 덮기 → `확인`으로 64x64 미리보기 → `저장`. 상태판이 `학습 범위: 지정 (…)`로 바뀝니다.
3. 칸을 보고 싶으면 `그리드`(범위 안 칸이 보임) → 확인 후 `그리드 끄기`.
4. 되돌리려면 `학습 범위` → `지정 해제`. 다른 게임은 각자 따로 지정합니다.

### 미검증
실기기에서 범위 편집기·미리보기, 게임 전환·접기/펼치기 때 범위가 즉시 바뀌는지, 범위 그리드 선 위치가 실제 화면과 맞는지, 범위 지정 시 고속 Hz(두 번째 격자 표본 추출 부하)는 확인하지 않았습니다. docs/DEVICE-ACCEPTANCE.md 의 1.0.15 항목을 보세요.

## 1.0.16 점수 배경 제거 · 게임별 픽셀 글꼴 숫자 학습

증상: 길 건너기류 게임의 흰색 굵은 블록 픽셀 숫자(검은 외곽선)를 점수 영역 OCR 이 하나도 못 읽음(`영역에 글자 없음`). 사각형이 숫자보다 훨씬 커서 캐릭터·나무·풀이 섞인 것도 원인.

### 배경 제거 (`PixelDigits.segment`)
- 지정 영역(+15% 여유)을 **원래 해상도**로 잘라 글자색을 키잉합니다. 1순위 흰색(밝고 채도 낮음). 2순위: 검은 픽셀 옆에 가장 자주 붙어 있는 다른 색(외곽선 있는 노란 숫자 등) — 흰색보다 글자를 **더 많이** 찾을 때만 씁니다.
- 키잉된 픽셀을 연결 요소로 나눈 뒤: 잘라낸 가장자리에 닿거나, 중심이 영역 밖이거나, 너무 작거나(잡티), 너무 낮거나, 글자보다 넓은 덩어리는 버립니다. **검은 외곽선으로 둘러싸인 덩어리가 하나라도 있으면 그것만** 남깁니다(외곽선 없는 흰 캐릭터 얼굴 등 제거). 가장 큰 덩어리와 높이가 비슷하고 같은 줄에 있는 것만 글자로 봅니다(아래 작은 `톱 43` 제외). 글자 사이 간격이 글자 높이의 1.2배보다 크면 숫자 묶음이 여러 개(=여러 숫자)로 봅니다.
- 남은 글자만 검은 글자/흰 바탕으로 다시 그려(글자 높이 약 64px, 넉넉한 흰 여백) OCR 후보로 씁니다.

### OCR 후보와 신뢰 규칙
- 실행 중(프레임마다): 후보 2개 = 배경 제거 이미지, 1.0.11 흑백 대비 이미지. `확인` 버튼: 후보 3개(배경 제거, 그 반전, 흑백 대비).
- 후보끼리 **서로 다른 값**을 읽으면 사용 안 함(`OCR/템플릿 값 다름`). 템플릿 값이 그중 하나와 같으면 그 값 사용.
- 후보 2개 이상이 **같은 값**을 읽고 다른 값이 없으면 "확실" → 글자 수가 분할된 글자 수와 같을 때 그 글자들을 자동으로 템플릿에 학습(다른 숫자로 저장된 모양과 겹치면 자동 학습은 건너뜀).

### 게임별 픽셀 글꼴 숫자 템플릿
- 분할된 글자마다 비율을 유지해 16x24 칸에 맞춰 넣고, 저장된 예시와 다른 칸 비율로 비교합니다. 가장 가까운 예시가 15% 이내이고 **다른 숫자의 가장 가까운 예시보다 4%p 이상** 가까워야 그 숫자로 인정. 한 글자라도 모르는 모양이면 MISSING(`모르는 숫자 모양 (학습 필요)`), 애매하면 AMBIGUOUS — 그 템플릿 판독은 쓰지 않습니다.
- 숫자당 예시 최대 6개(같은 숫자 여러 모양 허용). 게임·화면 크기(점수 영역과 같은 키)별로 `score_digits_v1` 환경설정에 저장. `지정 해제` 하면 그 게임의 템플릿도 지웁니다.
- 학습 방법: (a) 위의 OCR 자동 라벨, (b) 점수 편집기 아래 **숫자 키패드**로 지금 보이는 점수를 입력하고 `숫자 학습`. 화면을 한 번 찍어 현재 사각형의 글자들을 왼쪽부터 그 숫자로 저장합니다. 분할 글자 수와 입력 글자 수가 다르면 저장하지 않습니다. 사용자 입력은 다른 숫자로 저장된 비슷한 모양을 대체합니다. 키패드는 일반 버튼이라 패널이 포커스를 가져가지 않고, 터치는 게임에 가지 않습니다.

### 점수 흐름으로 스스로 학습 (순서 추론)
- 사용자가 한 번(예: `1`) 입력하거나 OCR 이 한 번 읽어 점수 v 가 정해진 뒤, 판독에 **모르는 모양이 한 종류만** 있고 나머지 아는 글자가 v+1 의 같은 자리와 맞으면(자리 올림 포함: 9→10, 19→20) 그 값을 **v+1** 로 읽고 모르는 모양을 그 숫자의 **임시 예시**로 둡니다. 상태판 방법 표시는 `순서 추론`.
- **보상**: 임시 라벨 판독은 v 또는 v+1 일 때만 값으로 씁니다. v+1 이면 평소 증가 보상(+)이 바로 들어가고, 큰 점프·감소는 원래 규칙대로입니다.
- **확정**(저장되는 템플릿으로 이동): ① 그 값에서 다음 +1 이 **새 추측 없이** 읽힘(예: 10 의 `0` 은 11 이 아는 글자로 읽힐 때), ② 그 모양이 다른 숫자 안에서 +1 단계로 다시 쓰임(예: 2 에서 배운 `2` 가 11→12 에서), ③ OCR 이 같은 값을 읽음.
- **폐기**: 그 값 다음 변화가 +1 이 아니고 0(리셋)도 아님, 그 모양으로 읽은 값이 v·v+1 이 아님, OCR 이 다른 값을 읽음. 이미 준 보상은 되돌리지 않고 이후 그 라벨로는 보상하지 않습니다.
- 추측하지 않는 경우: 아직 v 가 없음, 모르는 모양이 두 종류 이상, 자리 수가 v+1 과 다름, 바뀌지 않은 v 로도 설명될 수 있음(예: 리셋 직후 아직 모르는 `0`). 패배 판정 직후 v=0 으로 다시 시작.
- 확정 예시는 게임별 `score_digits_v1` 에 저장, 임시 예시는 메모리에만 둡니다(앱 재시작 시 사라짐). 숫자당 예시가 여러 개 쌓일수록 가장 가까운 예시로 비교하므로 모양 변형에 강해집니다. 흐름으로 확정된 예시는 다른 숫자와 비슷해도 같이 보관하고, 그런 모양은 애매(사용 안 함)로 처리됩니다.
- 표시: 상태판 점수 줄 끝 `· 숫자 0:1 1:2 … 임시 3:1`, `확인` 에 `학습한 숫자 확정 … · 임시 …`.
- 한계: 캡처 사이에 점수가 2 이상 뛰면(1→3) `3` 을 2 로 잘못 추측할 수 있습니다. 다음 흐름이 어긋나면 버려지지만, 어긋남이 드러나지 않으면 잘못 확정될 수 있으니 이상하면 키패드로 올바른 숫자를 학습시키세요(사용자 입력이 비슷한 잘못된 예시를 대체).

### 최종 판정 규칙(지정 영역 점수)
| 템플릿 | OCR | 결과 |
|---|---|---|
| 값 | 같은 값 | 사용(`OCR+템플릿`) |
| 값 | 다른 값 | **사용 안 함**(값 다름) |
| 값 | 못 읽음 | 사용(`템플릿`) |
| 애매 | 값 | OCR 숫자가 각 글자의 가까운 두 후보 안이면 사용, 아니면 사용 안 함 |
| 없음/모르는 모양 | 값 | 사용(`OCR`, 1.0.11 과 같음) |
| 순서 추론(v+1) | 못 읽음 | 사용(`순서 추론`) |
| 순서 추론 | 다른 값 | 사용 안 함, 임시 라벨 폐기 |
| 모르는 모양 | 못 읽음 | 인식 못 함(학습 필요) |

ProgressTracker 규칙(증가=보상, 큰 점프 2회 확인, 감소 보상 없음), 점수 0 리셋 죽음 판정, 자동 감지·이름표 경로는 바뀌지 않았습니다. 변경은 지정 영역 경로뿐입니다.

### 확인 표시
- 편집기 `확인`: 읽은 값과 방법, OCR 원문(후보별 `|` 구분), 분할 글자 수, 숫자별 예시 수, **배경 제거 미리보기**(지정 영역 전체에서 남은 글자만 검게), 숫자 묶음이 여러 개면 경고.
- 사각형이 숫자보다 너무 크면(글자 상자 면적이 영역의 12% 미만이거나, 키잉된 밝은 픽셀 중 글자가 아닌 것이 60% 초과) `숫자에 맞게 줄이세요` 안내.
- 상태판 점수 줄: `점수[지정 영역·템플릿] 12` / `·OCR` / `·OCR+템플릿`.

### 사용법
1. `점수 지정` → 사각형을 점수 숫자에 가깝게(숫자보다 조금 크게) 맞추고 `확인`. 미리보기에 숫자만 검게 보이는지 확인.
2. `인식 못 함`이면 키패드로 지금 화면의 점수(예: `1`)를 입력 → `숫자 학습`. 점수가 바뀔 때마다(새 숫자 모양이 나올 때) 몇 번 더 학습하면 0~9 가 채워집니다. OCR 이 확실히 읽는 게임은 플레이 중 자동으로 채워집니다.
3. `저장`.

### 미검증
실기기에서 실제 길 건너기 게임 화면의 키잉·분할(캐릭터·나무·차량이 겹칠 때), ML Kit 이 배경 제거 이미지를 읽는지, 프레임당 OCR 1회 추가와 분할 계산의 지연, 키패드 패널 크기(작은 화면에서 넘침)를 확인하지 않았습니다. docs/DEVICE-ACCEPTANCE.md 의 1.0.16 항목을 보세요.

## 1.0.17 일시정지 중 그리드·죽음 등록 · 거절 이유 표시

증상(실기기 보고): `그리드` 를 눌러도 안 보이고, `죽음 등록` 을 눌러도 반응이 없음.

원인과 수정:
1. 그리드가 AI 일시정지 중에는 항상 숨겨졌다 → 일시정지 중에도 게임 창 위에 표시. (일시정지 중엔 조작·학습이 없고, 재개 뒤 선이 닿은 프레임은 기존처럼 학습·판정에서 제외.)
2. 일시정지하면 화면 공유 프레임을 버려서 `죽음 등록` 이 "빠른 모드에서만 가능" 으로 거절됐다 → 일시정지 중에도 화면 공유 프레임을 받되(빈도만 약 7Hz 로 낮춤) 조작·학습·보상·죽음 판정은 하지 않음. 일시정지 전까지 기록한 플레이 화면은 보존되어 죽음 화면 등록 시 비교 기준으로 쓰임.
3. 거절·실패 이유가 상태줄에만 잠깐 나와 보이지 않았다 → `그리드`·`죽음 등록`·`점수 지정`·`학습 범위` 의 거절/실패 이유를 짧은 알림(Toast)과 상태판 이벤트로도 표시. 그리드를 켰는데 숨김이면 이유(게임 창 대기 등)를 알림.
4. 화면 공유가 꺼져 있을 때 `죽음 등록` → "화면 공유를 먼저 켜세요" 안내.
5. 죽은 뒤에만 뜨는 버튼에 영역을 그려도 "최근 플레이 화면과 구별되지 않음" 으로 거절됐다. 비교용 플레이 기록이 약 12초(1.0.16)뿐이었고, 죽음 화면에 머무는 동안 그 화면이 '플레이' 로 계속 쌓였으며, 정지 화면에서 화면 공유 프레임이 끊기면 기록이 지워졌다 → 기록을 1초에 1장 최대 3분(스크린샷은 2초에 1장 최대 40장)으로 늘리고, 같은 화면이 이어지면 한 장만 기록, 편집기를 연 시점의 화면과 같은 마지막 구간(죽음 화면에 머문 시간)은 비교에서 제외. 일시정지·편집기·빠른 모드 재설정으로는 지워지지 않고 게임/창 크기가 바뀔 때만 지움. 거절 메시지에 "플레이 기록 N장 중 다른 화면 M장" 표시.

### 사용 순서 (죽음 영역)
1. 화면 공유(빠른 모드)를 켜고 잠시 플레이(정상 화면 기록).
2. 죽어서 결과 버튼·문구가 뜨면 `AI 중지`(일시정지) → `죽음 등록` → 죽었을 때만 보이는 부분에 사각형 → `저장`.

### 미검증
실기기(Galaxy Z Fold7)에서 일시정지 중 그리드 표시, 일시정지 중 죽음 등록 전체 흐름, 알림 표시, 일시정지 중 화면 공유 유지에 따른 발열·배터리, 실제 게임 죽음 화면에서 '같은 화면' 판정(차이 0.02 미만)이 맞는지, 늘어난 기록의 메모리 사용은 확인하지 않았습니다.

## 1.0.18 기다리기 학습 · 조작 멈춤 이유 표시 · 점수 없음 처리

증상(실기기 보고, 길 건너기류 게임, 화면 공유 고속 모드): 가만히 있어도 되는 장면에서도 계속 움직임 / 가끔 멈췄다가 갑자기 다시 움직임 / 점수 칸에 점수가 없을 수 있음.

원인과 수정:
1. 기다림이 학습되지 않았다 — 점수를 읽었지만 그 직전 판독이 없었던 구간(점수 깜빡임·조작 멈춤 직후)은 "점수 그대로" 인데도 버려졌고, 점수를 못 읽을 때의 호기심 보상은 차가 지나가는 등 저절로 바뀌는 화면까지 움직임의 공으로 쳤다. → 점수가 신뢰 상태로 읽혔고 이 판 최고점과 같으면(변화 없음) 그 구간 행동을 보상 0 으로 학습에 넣음. 호기심 보상은 '대기' 중 화면 변화량(배경 움직임)을 빼고 계산해 대기(보상 0 기준)와 공정하게 비교. 점수 증가 보상·죽음 패널티 배분은 그대로, 시간 경과 감점 없음.
2. 안전 확인 스크린샷이 2초를 넘기면(캡처+OCR 최대 2.4초 + 주기) 조작이 끊겼다 → 화면 공유 프레임이 계속 들어오는 동안 최대 6초까지 조작 유지. 2초 이후에는 확인 당시 화면과 비교하지 않고(길이 계속 스크롤되면 점점 달라지므로) 연속한 두 프레임 사이의 장면 급변(광고·팝업·메뉴 전환)과 빈/보안 화면만 막음. 새 프레임이 끊기거나 급변하면 즉시 멈춤. 결제·다른 앱·창 위치/크기·접근성 트리 검사는 매 조작 전 그대로. 고속 모드의 스크린샷 주기는 650ms 고정(최대 간격 3.05초 < 6초).
   상태판에 고정 항목 `조작` 추가: "조작 중" 또는 "조작 멈춤: 안전 확인 대기(마지막 확인 3.2초 전) / 게임 창 접근 대기 / 발열/화면 꺼짐 / 화면 바뀜(비교 불가) / 장면 급변(확인 대기) / 빈/보안 화면 / 일시정지 / 안전 문구 감지 / 사람 조작 감지 …". 이유가 바뀌면 최근 이벤트에 "조작 멈춤: …" / "조작 재개" 기록.
   껐다 켠 직후 버튼이 늦게 생김: 게임 창을 못 찾는 동안 다음 확인이 캡처 주기(최대 4초)만큼 늦었다 → 접근성 연결 직후와 새 세션 시작 후 5초간은 0.3초마다 게임 창을 다시 찾음.
3. 점수가 잠깐 가려지거나 깜빡이거나 원래 없는 경우 "점수 사라짐" 이 죽음(-2)으로 처리될 수 있었다 → 사라짐=죽음은 죽음 영역이 등록되지 않았을 때만, 그리고 이 판에서 점수가 사라지기 직전 3회 연속 읽힌 뒤에만 적용. 0 으로 리셋은 기존대로 죽음. 점수가 없는 게임은 상태판 점수 칸에 "점수 없음 · 죽음 영역/결과 글자로만 판단" 표시, 보상은 1 의 호기심 규칙.

### 미검증
실기기에서 기다림 행동이 실제로 늘어나는지, 6초 연장 중 멈춤 빈도, 조작 항목 이유 표시와 이벤트 빈도, 재연결 직후 버튼 표시 시간, 점수 없는 게임에서 거짓 죽음이 없는지 확인하지 않았습니다.

## 1.0.19 플로팅 버튼·메뉴 · Android 13 지원 · 발열 경고 표시

1. 플로팅 버튼 + 메뉴: 게임 위 버튼 줄 대신 작은 원형 버튼 하나만 표시. 짧게 누르면 메뉴(`AI 중지/재개`, `버튼 지정`, `점수 지정`, `죽음 등록`, `학습 범위`, `그리드`, `로그 끄기/켜기`, `닫기`)가 열림. 이전 오버레이의 버튼은 모두 메뉴로 옮겼고(연출 ±0.1s/자동은 로그 창 펼치기 안에 그대로) 기능은 같음.
   - 메뉴가 열려 있는 동안 AI 조작·학습은 멈춤(일시정지와 같은 처리라 메뉴 터치·사람 터치가 학습 표본/시범으로 들어가지 않음). 닫으면 열기 전 상태로 돌아감(일시정지해 두었으면 그대로 일시정지). 메뉴의 `AI 중지/재개` 는 닫힌 뒤의 상태를 바꾸고 메뉴를 닫음. 편집기(점수/죽음/버튼/학습 범위)를 누르면 메뉴가 닫히고 기존 편집기 흐름으로 이어짐.
   - 버튼 색: 초록=조작 중, 노랑(II/✕)=일시정지·메뉴·편집 중, 빨강(II)=화면 꺼짐으로 쉼, 회색=대기, ⚠=발열(3 참고).
   - 로그(상태판)는 메뉴에서 켜기/끄기. 꺼도 기록은 계속 쌓이고 다시 켜면 그대로 보임. 로그 글자를 짧게 누르면 펼치기/접기.
   - 플로팅 버튼과 로그 창은 0.4초 길게 누른 뒤 끌어서 이동. 위치는 저장되고(overlay_v1), 접기/펴기·회전으로 화면 크기가 바뀌면 화면 안으로 보정.
   - 안전: 플로팅·메뉴·로그 창 아래는 AI 가 탭하지 않음(기존 겹침 검사가 세 창 모두에 적용). 화면 공유 프레임에서 이 창들이 덮은 64x64 칸은 검게 칠해 입력에서 빼고, 창이 움직이거나 나타나고/사라진 뒤 0.3초 안의 프레임은 그리드처럼 학습·판정에서 건너뜀.
2. Android 13 지원(minSdk 33): 창 스크린샷(API 34)이 없는 13 에서는 화면 전체를 찍어 게임 창 영역만 잘라 같은 형태로 넘김(플레이 화면, 점수 OCR·확인, 숫자 학습, 죽음 등록/확인, 학습 범위 미리보기, 버튼 등록 모두 같은 함수). 잘라낸 이미지에서 우리 창(플로팅·메뉴·로그·편집기 패널)과 게임 위의 다른 창이 덮은 부분은 검게 가려 로그의 숫자 등을 점수로 읽지 않음. 편집기 캡처 때는 사각형이 읽을 부분 위에 있으므로 우리 창을 0.12초 투명하게 했다가 찍음(잠깐 깜빡임). 13 에서 그리드가 보이는 동안에는 선이 캡처에 섞이므로 스크린샷 학습·조작을 쉬고 상태판에 이유 표시. 화면 공유 허락 창은 13 에서 기본 요청(전체 화면), 접기/펴기·회전은 화면 크기를 0.2초마다 확인해 따라감.
3. 발열 경고: 온도 단계 '보통'(속도 낮춤)부터 플로팅 버튼 아이콘 자체가 ⚠ 로 바뀜(보통=주황, '심각' 이상=빨강), 식으면 원래 아이콘으로. 로그에 고정 항목 `발열: 정상 / 경고 (온도 단계: 보통) · 조작·캡처 속도 낮춤 / 심각 (…) · 학습·조작 일시 중지`, 단계가 바뀔 때 최근 이벤트 "발열 경고: 속도 낮춤" / "발열 심각: 학습 일시 중지" / "발열 해제 · 재개". Toast 없음.
   발열('심각' 이상)·화면 꺼짐 중에도 플로팅 버튼과 로그를 띄움. 학습·조작만 멈추고 로그 맨 위와 상태 항목에 "발열로 일시 중지 (온도 단계: …) · 식으면 자동 재개" 고정 표시, 식으면 자동 재개(기준은 이전과 같음).
학습 모델 파일 형식, 입력(64x64), 보상 규칙은 바뀌지 않음.

### 미검증
실기기에서 플로팅 버튼/메뉴/로그 창 이동과 위치 보정(Fold 접기·펴기, 회전), 메뉴 열림 동안 실제로 학습 표본이 생기지 않는지, 발열 경고 아이콘·이벤트, 발열 중 버튼 표시, Android 13 실기기·블루스택에서의 화면 전체 캡처·가림·점수 읽기·편집기 투명 처리, 13 의 화면 공유 회전 대응은 확인하지 않았습니다.

## 1.0.20 버튼 지정 범위: 화면 맨 아래·위·가장자리까지

1. 버튼(마커) 위치를 게임 창 비율(가로 8~92%, 세로 18~92%)로 막던 고정 제한을 없앰. 대신 실제 위험 구역만 피함: 시스템 제스처 영역(아래 홈 제스처, 좌우 뒤로 가기, `WindowInsets` 의 systemGestures·mandatorySystemGestures)과 상태바(위)를 화면 좌표로 구해, 마커 중심이 그 밖이면 허용. 게임 창이 이 영역과 겹치지 않으면 창 끝까지(마커 색 표본을 읽을 몇 픽셀만 안쪽) 허용.
   - 제스처 영역을 읽지 못하면 작은 기본 여백(화면의 아래 4%, 위 6%, 좌우 3%)으로 대체.
   - 편집기 드래그 제한, 저장 검증(`MarkerLayout.valid`), 매 프레임 행동 목록과 실제 탭/스와이프 직전 검사가 같은 규칙(`TouchZone`) 하나를 씀. 1.0.19 까지의 범위로 저장된 마커는 그대로 불러와지고 유효.
   - 드래그·8방향 등 끌림형 마커는 끌림 끝점(기존 드래그 거리 계산)도 제스처 영역 밖이어야 함. 편집기에서 마커를 끌거나 드래그 거리·종류를 바꾸면 끝점이 영역에 들어가지 않는 가장 가까운 위치로 맞춰짐. 매 프레임 끝점이 영역에 들어가는 방향만 빠짐.
2. 터치 게임 모드(버튼 없는 게임의 터치 위치 지정)도 같은 규칙으로 맞춤(이전 가로 5~95%, 세로 18~95% 고정 제한). 터치 직전에도 다시 확인.
학습 모델 파일 형식, 입력(64x64), 보상 규칙, 서명은 바뀌지 않음.

### 미검증
실기기(Galaxy Z Fold7 제스처 내비게이션·3버튼 내비게이션, 가로/세로, 접기/펴기, 창 모드)에서 화면 맨 아래 게임 버튼까지 마커를 끌 수 있는지, 홈 제스처 영역에는 들어가지 않는지, 접근성 서비스에서 제스처 영역 값이 실제로 읽히는지(못 읽으면 기본 여백으로 동작)는 확인하지 않았습니다.

## 1.0.21 학습 데이터(경험) 디스크 저장: 최대 용량 설정, 기본 10GB

1. 고속 학습(화면 공유, 64x64 합성곱 정책)의 경험을 메모리(384개, 약 1~2분)뿐 아니라 기기 디스크에 오래 저장. 길 건너기처럼 장면이 계속 바뀌는 게임에서 드문 죽음 장면이 금방 밀려나 잊히던 문제를 줄임.
   - 저장 위치: 게임/레이아웃별 `files/fast_v2/<키>/exp/` (기존 `model.bin`·`replay.bin`·`checkpoint.bin` 옆, 형식 변경 없음).
   - 경험 1개 = 고정 크기 레코드 49,200바이트(헤더 32 + 보조값 16 + 64x64 화면 4장(상태·이전, 다음·이전) × 밝기/색 3채널). CRC32 로 손상 검사. 약 64MB(1,364개) 단위 세그먼트 파일에 이어 씀. 일반 경험은 `n_*.seg`, 중요 경험(죽음·끝, |보상| ≥ 0.3 = 점수 변화)은 `i_*.seg`.
   - 10GB = 약 21.8만 개, 5GB = 약 10.9만 개, 50GB = 약 109만 개.
   - RAM: 세그먼트 목록, 열린 파일 핸들 몇 개(최대 12), 쓰기 버퍼(최대 48개 ≈ 2.4MB)만. 쓰기는 별도 저우선 백그라운드 스레드에서 하므로 고속 루프가 디스크 I/O 를 기다리지 않음(버퍼가 차면 가장 오래된 대기분을 버림).
2. 설정: 앱 첫 화면 `학습 데이터 최대 용량: 10GB` 버튼 → 1~50GB 선택(기본 10GB, 모든 게임 합계). 아래에 현재 사용량·경험 수 표시. 기기 여유 공간은 항상 1GB 이상 남기고, 그 때문에 상한보다 적게 쓰면 `저장 공간 부족: xGB까지만` 표시.
3. 줄이기: 상한을 낮추면 즉시 백그라운드에서 세그먼트 파일 단위로 지움(빠름). 모델 가중치·학습 결과는 그대로(다시 학습하지 않음). 순서: 오래된 일반 경험부터. 중요 경험은 상한의 20% 까지 보존(일반 경험이 남아 있는 한 지우지 않음), 20% 를 넘는 부분은 일반 경험과 같이 오래된 순서로. 가득 찬 상태에서 계속 학습할 때도 같은 규칙으로 오래된 것부터 교체.
4. 학습 배치: 디스크에 경험이 있으면 새 전이 1 + 최근(메모리) 2 + 오래된 일반(디스크) 1 + 중요(디스크) 1 = 5개(이전 4개). 중요 경험이 있으면 최소 1개 보장, 없으면 그 자리를 오래된 일반 경험으로. 학습 빈도는 그대로. 디스크 읽기는 학습 스레드에서만(UI 스레드 아님).
5. 이어짐: 기존 `replay.bin`(최근 64개)·모델 파일은 그대로 읽히고, 그 게임의 디스크 저장소가 비어 있으면 replay.bin 경험으로 시작. 깨진 레코드가 나오면 그 세그먼트만 지우고 계속, 중간에 끊긴 꼬리는 잘라냄.
6. 로그(상태판)에 고정 항목 `경험 저장: 3.2GB / 10GB · 12만 개 (중요 4천)` (발열 바로 위).
7. 디버그 APK 서명 고정(디버그 전용): 고정된 디버그 키로 서명. 어느 빌드 환경에서 만든 디버그 APK 든 덮어 설치 가능(학습 데이터 유지). 다른 키로 서명된 앱이 설치돼 있으면 처음 한 번만 삭제 후 설치 필요. 릴리스 서명·CI 는 그대로.
8. 버튼(마커) 방향별 보상: `버튼 지정` 편집기에서 마커를 고르면 `방향 ▸`(눌러서 방향 바꾸기)·`보상 값`·`−`/`+`(0.1씩) 줄이 나옴. 범위 -2.0 ~ +2.0, 0.1 단위, 기본 0. 예: 사방 드래그의 ↓(뒤로)만 -1. 0 이 아니면 마커 아래에 작게 `↓-1` 표시, 로그(상태판) `보상 설정` 줄에 `버튼 1↓ -1 · 2◎ -0.3`.
   - AI 가 그 행동을 하면 그 step 의 보상에 이 값을 더함(고속 화면 공유 경로와 일반(스크린샷) 마커 경로 모두). 점수 증가 보상·죽음 패널티는 그대로 함께 더해짐. 사람 조작 시범/모방 표본에는 더하지 않음. 일반 경로에서 보상을 측정하지 못한 행동(표본이 버려지는 경우)은 그대로 버려짐.
   - 저장: 기존 마커 저장(`markers_v1`)에 방향별 값 추가(형식 3, 보상이 있을 때만). 예전 저장은 0 으로 읽힘, 보상이 모두 0 이면 예전 형식 그대로 저장. 보상 값은 행동 구성(모델 이름)에 포함되지 않으므로 값만 바꿔도 같은 모델로 이어서 학습. 마커 종류를 방향 수가 다른 종류로 바꾸면 그 마커의 보상은 0 으로 초기화.
   - 권장: 점수 오르는 방향(앞으로)은 이미 점수 +1 이 있으므로 0, 뒤로 -1 정도.
9. 게임별 보상 설정: 플로팅 메뉴 `보상 설정` → 이 게임(패키지+창 크기, 버튼·점수 지정과 같은 단위)의 `점수 1점당`(기본 +1.0, 0.0~+3.0), `죽음 벌점`(기본 -2.0, -5.0~0.0), `대기`(기본 0.0, -1.0~+1.0), 버튼 방향별 보상 목록을 한 화면에서 `−`/`+`(0.1씩)로 바꾸고 `저장`. 열려 있는 동안 AI 는 메뉴와 같이 잠시 멈춤.
   - 점수: 기존 규칙(한 번에 최대 5점, 큰 점프 확인, 감소는 보상 없음)은 그대로 두고 값에 배율만 곱함(상한도 같은 배율). 승리(+5)는 그대로.
   - 죽음: 죽음 영역, 점수 0 리셋/사라짐, 결과 화면 글자, 일반 경로의 패배 글자 등 모든 죽음 판정에 같은 값.
   - 대기: AI 가 대기(행동 0)를 고른 step 에 더함. 버튼 보상과 같이 사람 시범/모방 표본에는 더하지 않음.
   - 저장 `reward_settings_v1`(게임별), 버튼 값은 기존 마커 저장에. 보상 값은 모델 이름에 들어가지 않으므로 바꿔도 같은 모델로 이어서 학습. 기본값이면 이전과 완전히 같은 보상(단위 테스트로 고정).
   - 로그(상태판) 고정 항목 `보상 설정: 점수 +1.0/점 · 죽음 -2.0 · 대기 0.0 · 버튼 1↓ -1` (버튼 값은 이 줄에 함께 표시).
학습 입력(64x64), 모델 파일 형식, 릴리스 서명은 바뀌지 않음. 점수·죽음 보상은 기본값일 때 이전과 같음. 스크린샷(일반) 경로 모델은 디스크 경험을 쓰지 않음.

### 미검증
실기기(Galaxy Z Fold7)에서 디스크 쓰기·무작위 읽기가 고속 Hz·학습 속도를 떨어뜨리지 않는지, 발열이 늘지 않는지(배치 4→5), 10GB 를 실제로 채웠을 때의 동작과 상한을 5GB 로 줄였을 때 지우는 시간, 저장 공간이 부족한 기기에서의 표시, 버튼 보상 편집 줄과 `보상 설정` 화면(−/+ 버튼, 목록 스크롤)이 작은 화면·Fold 에서 화면 안에 들어가는지와 보상 값이 실제 학습에 미치는 영향은 확인하지 않았습니다.

## 1.0.22 판 기록·평균 점수 로그와 그래프 창

학습이 되고 있는지 보기 위한 표시 기능. 학습 입력·보상·모델 형식·서명은 바뀌지 않음(기록은 표시 전용).

1. 판 기록: 게임별(패키지+창 크기, 버튼·점수 지정과 같은 단위)로 판이 끝날 때마다(기존 패배 판정 그대로: 죽음 영역, 점수 0 리셋/사라짐, 결과 화면 글자) 그 판의 최종 점수(그 판에서 본 최고 점수, 점수 없는 게임은 `없음`), 끝난 시각, 사망 원인을 저장.
   - 저장: `files/episodes_v1/<게임>.bin` 에 판마다 몇십 바이트씩 이어 씀(앱 재시작·업데이트 후 유지). 최대 10만 판(오래된 판부터 삭제, 판 번호는 유지). 경험 저장소 용량과 별개.
   - 한 판에 한 번만: 판이 끝나면 기록이 잠기고, 새 판이 실제로 시작된 것이 보일 때(죽음 화면에 남은 이전 점수와 다른 점수가 읽힘, 또는 10초 경과) 다시 열림. 같은 죽음을 여러 판정이 동시에 잡아도 1판.
2. 로그(상태판) 고정 항목 `판: 판 1,234 · 최근100 평균 23.4 · 최고 57 · 직전 12` (발열 아래). 평균은 점수가 있는 최근 100판.
3. 그래프 창: 플로팅 메뉴 `그래프 켜기/끄기`. 로그 창처럼 우리 오버레이 창(길게 눌러 끌어 이동, 위치 저장, 접기·펴기/회전 시 화면 안으로 보정). 학습 입력 마스크·탭 금지 영역에 포함(1.0.19 규칙). 그래프 창이 열려 있어도 AI 는 계속 플레이·학습(메뉴와 다름).
   - x = 판 번호, y = 점수. 흐린 점 = 각 판 점수(판이 많으면 구간 평균 점 + 최소~최대 막대로 축약), 주황 선 = 최근 100판 이동 평균, 초록 선 = 그때까지 최고 점수. 보상 설정 저장·버튼 지정 저장·학습 범위 변경 시점은 세로 점선.
   - `최근500` / `전체` 범위 버튼, `초기화`(두 번 눌러 확인) = 이 게임의 판 기록만 삭제(모델·경험 데이터는 그대로), `닫기`.

### 미검증
실기기에서 판 수가 실제 죽음 횟수와 맞는지(중복·누락), 그래프 창 표시·이동·위치 저장, 창이 학습 화면/OCR 에 섞이지 않는지는 확인하지 않았습니다.

### 1.0.22 수정: 로그의 학습 횟수가 왔다 갔다 하던 문제
고속(화면 공유) 경로와 기본(스크린샷) 경로가 서로 다른 모델의 학습 횟수를 같은 칸에 번갈아 덮어써서 `학습 4천…` ↔ `300…` 으로 바뀌어 보였음. 이제 `속도·학습: 고속 12.0Hz · 모델 학습 4,123회 · 시범 6 | 기본 화면 처리 80ms · 모델 학습 312회 · 시범 0` 처럼 따로 표시. 화면 공유가 꺼지면 고속 값은 마지막 값 유지 + `(꺼짐)`. `모델 학습 n회`(모델 업데이트 수)는 `판`(끝난 게임 수)과 다른 숫자.

## 1.0.23 학습 배치 32 · 앱에서 설정

고속(화면 공유) 경로 모델이 업데이트 1회에 쓰는 경험 수(배치)를 4 → 기본 32 로 늘리고 설정할 수 있게 함. 학습 입력(64x64)·보상·모델 파일 형식·서명은 바뀌지 않음.

1. 설정: 메인 화면 `학습 배치 (업데이트 1회 경험 수)` → 4 / 8 / 16 / 32(기본) / 64. 앱 전체(모든 게임) 설정 `train_batch`. 바꾸면 다음 업데이트부터 적용, 모델·경험 데이터는 그대로(다시 학습하지 않음).
2. 배치 구성: 가장 새 경험 1개 + 나머지(배치−1)를 1.0.21 혼합 규칙 그대로(최근 RAM 절반, 나머지를 디스크 오래된/중요 경험 반반) 뽑음. 배치 32 = 새 1 + 최근 15 + 오래된 8 + 중요 8. 디스크 경험이 아직 없으면 RAM replay 에서.
3. 업데이트 크기: 그라디언트는 배치 평균(합 아님)이라 배치를 키워도 1회 업데이트 크기는 같고 노이즈만 줄어듦. CLIP_NORM 10, 학습률 그대로(단위 테스트: 같은 경험 1개 × 1/4/…/64 배치가 같은 업데이트).
4. 성능: 학습은 별도 학습 스레드에서만 돌고 플레이 루프는 기다리지 않음(밀린 학습 표본은 기존처럼 최대 96개, 오래된 것부터 버림). 디스크 경험 읽기도 학습 스레드에서만. 발열 `보통(MODERATE)` 이상이면 배치를 절반(최소 4)으로 자동 축소, 식으면 설정값으로 복귀, 로그 이벤트 `발열: 학습 배치 32 → 16` / `온도 회복: 학습 배치 16 → 32`.
5. 로그(상태판): `속도·학습: 고속 12.0Hz · 모델 학습 4,123회 · 배치 32 · 1회 41ms · 시범 6 | …` (발열 축소 중이면 `배치 16 (발열 축소, 설정 32)`). `1회` 는 최근 업데이트 1회(배치 전체 계산 + 디스크 읽기) 소요 시간.
스크린샷(일반) 경로 모델과 자체 검증(벤치마크)은 기존 배치 4 그대로.

### 1.0.23 수정: 사람이 조작해도 AI 가 계속 움직이던 문제
- 원인(추정): 사람 터치 감지가 `TOUCH_INTERACTION` 이벤트(터치 탐색 모드에서만 옴)와 `VIEW_CLICKED`(Unity 등 게임은 안 보냄)에만 의존. 또 AI 제스처 중에 온 사람 이벤트는 버림.
- 터치 감시 창: 세션 중 화면 왼쪽 위 1x1 투명 오버레이(`FLAG_WATCH_OUTSIDE_TOUCH`, `NOT_TOUCH_MODAL`, `NOT_FOCUSABLE`)가 다른 창의 터치마다 `ACTION_OUTSIDE` 를 받아 시점만 앎(좌표 없음). 게임 터치는 가로채지 않음. 우리 `dispatchGesture` 획도 같은 이벤트를 만들기 때문에 보낸 획의 시작 시각(-40ms~+250ms)에 맞는 것은 우리 것으로 빼고 나머지는 사람으로 판단 — AI 제스처가 진행 중이어도 사람 터치를 잡음. 우리 버튼·메뉴·로그 창 터치는 제외.
- 사람 터치 감지 즉시: AI 조작 중단, 대기 중 행동·보상 연결 취소, 마지막 사람 터치 후 3.5초 지나면 재개(기존 규칙). 진행 중인 AI 제스처는 API 로 취소할 수 없어 끝날 때까지 둠(대개 수십~수백 ms, Android 가 사람 터치 시 취소하면 기존 처리).
- 고속 경로: 터치 순간 프레임 = 전, 150ms 뒤 프레임 = 후로 기존 시각 역모델(fastImitation)이 행동을 추정하면 시연 표본으로 학습. 역모델은 AI 가 직접 해 본 행동별 예시(각 3개 이상)가 있어야 추정하므로 처음부터 시연만 하면 추정이 안 될 수 있음. 클릭 이벤트를 보내는 버튼은 기존대로 바로 시연.
- 플로팅 메뉴 `직접 플레이(시연)` / `시연 끝내기`: 켜면 AI 는 조작하지 않고 관찰·학습만, 끄면 3.5초 뒤 재개. 세션마다 꺼진 상태로 시작.
- 로그 `조작` 줄: `조작 멈춤: 사람 조작 감지: 방금 · 3.5초 후 AI 재개` (초 단위 갱신), 시연 모드는 `조작 멈춤: 시연 모드 · 시연 N개 (AI 조작 안 함)`.

### 미검증
실기기(Galaxy Z Fold7)에서 터치 감시 창이 게임에서 사람 터치를 실제로 잡는지(기기·Android 버전에 따라 `ACTION_OUTSIDE` 가 안 올 수 있음), AI 자신의 획을 사람으로 잘못 보지 않는지(AI 가 혼자 멈추면 실패), 왼쪽 위 1px 가 게임 조작을 막지 않는지, 시연 모드의 행동 추정 비율은 확인하지 않았습니다. 배치 32/64 의 업데이트 1회 시간, 학습 횟수 증가 속도, 고속 Hz 가 유지되는지, 발열이 늘어나는지와 발열 시 자동 축소·복귀는 확인하지 않았습니다.

## 1.0.24 이 게임 학습 초기화
플로팅 메뉴 → `이 게임 학습 초기화`. 확인 화면에 지우는 것/남는 것이 표시되고, `초기화` 를 4초 안에 두 번 눌러야 실행됩니다. 실행 중에는 AI 조작·학습이 멈추고, 끝나면 메뉴를 열기 전 상태(일시정지 여부)로 돌아갑니다.
- 지우는 것 (현재 게임 = 패키지 + 게임 창 크기만): 고속 학습 모델·체크포인트·리플레이(`fast_v2/<게임 키>`), 1.0.21 디스크 경험 저장소(`exp`), 스크린샷 경로 학습 모델(기본·화면·터치 게임, `shot_v1/<게임 키>`)과 전략 기억·계획·최고점/판 수(`game_v3_<게임 키>` 설정). `그래프 기록(판 기록)도 지우기`(기본 켜짐)를 선택하면 1.0.22 판 기록도.
- 학습 범위별 모델이 있으면 `이 게임의 모든 학습 범위 모델`(기본) 또는 `현재 범위만` 선택.
- 남는 것: 버튼(마커) 지정, 점수 영역·숫자 템플릿, 죽음 영역·죽음 연출 시간, 학습 범위, 보상 설정, 앱 전체 설정(배치 크기·저장 용량 등), 게임 간 공통 경험, 다른 게임 데이터.
- 열린 모델은 저장하지 않고 닫은 뒤, 모델 저장과 같은 백그라운드 스레드에서 지우므로 앞서 대기 중이던 저장이 지운 파일을 되살리지 않습니다. 완료 시 로그 `학습 초기화 완료 · 모델/경험 N GB 삭제`, 그래프 기록을 남긴 경우 그래프에 `초기화` 세로선.
- 터치 게임으로 지정해 두었다면 초기화 후 다시 지정해야 합니다.

## 1.0.25 AI 중지 시 화면공유도 중지
- 플로팅 메뉴의 `AI 중지` 를 눌러 멈추면 화면공유(MediaProjection)를 정상 종료합니다(알림도 사라짐). 메뉴를 여는 동안의 임시 정지, 편집기, 발열·화면 꺼짐 정지, 학습 초기화 중에는 화면공유를 끄지 않습니다(메뉴를 열 때마다 동의창이 뜨지 않음). 메인 화면의 `AI 중지 / 재개` 버튼은 그대로(화면공유 유지).
- `AI 재개` 하면 화면공유를 다시 시작합니다. 화면공유 권한은 재사용할 수 없어 시스템 동의창이 다시 뜹니다(Android 13·14+ 모두). 허용하면 빠른 모드, 취소하면 AI 는 스크린샷(느린) 경로로 재개하고 로그에 `화면공유 꺼짐 · 느린 모드`. 메뉴의 `화면공유 켜기` 로 언제든 다시 시도할 수 있습니다.
- 메뉴 제목에 `화면공유 켜짐/꺼짐` 표시, 로그 이벤트 `화면공유 중지(AI 중지)` / `화면공유 재시작`.
- 중지 상태에서 `죽음 등록`: 화면공유를 다시 켠다는 안내 후 동의창 → 허용하면 편집기가 열리고 AI 는 정지 그대로. 중지 전 플레이 기록(죽음 등록용 화면)은 보존됩니다.
