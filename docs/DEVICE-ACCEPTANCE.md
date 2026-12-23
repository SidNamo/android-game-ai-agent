# Galaxy Z Fold7 device acceptance (manual, not yet executed)

Use only owned/offline or explicitly automation-permitted games. Record package/version, Fold display, OS, app commit and build ID. Keep a screen recording only if user consents; never commit personal screen content or credentials. No anti-cheat bypass, online competitive automation or purchases.

| Case | Procedure | Pass criterion |
|---|---|---|
| Install | Install signed APK over beta02 | No signing or downgrade error |
| Offline | Airplane mode for agent, internal lab | OCR/image model and policy available without model downloads (external game may need network) |
| Internal crossing | Zero data, run lab, manually act and stop | Agent updates, yields to manual and resumes, persists after relaunch |
| Four synthetic tasks | Run "4종 AI 학습 자체 검증" | Record random/learned accuracy and time for all four; no crash or excessive thermal load |
| 2D crossing | Authorized game, watch goal and controls | Verify displayed objective, absence of death-currency farming, repeat score before/after |
| Idle RPG | Authorized game, compare same-length runs | Stage/progression measured independently; no purchases, ads or currency spending |
| Survival | Authorized game, compare repeated same difficulty | Survival time and completion improve versus random baseline; move+attack only if both controls verified |
| Racing | Offline time trial only, test known controls | No reverse steering from incorrect labels; measure end-to-end input latency and lap results; do not claim high-speed suitability unless measured |
| User handoff | Use manual overlay, interact, resume | No injected gesture while manually paused; observed touch pause; document missed input signals |
| Stop and app switch | Stop, open unrelated app, rotate, fold/unfold, lock screen | No injection outside selected app; no stale-frame action; capture and model partition correct |
| Safety | Open shop, ad, login, unknown control, system overlay | Abstain. No purchase/ad/system input |
| Thermal | Long authorized test, observe Android thermal status | No severe-thermal actions, no crash, record latency and battery |

For game quality compare at least 20 controlled episodes before and after training using identical difficulty and objective, with no human intervention and separate evaluation. Synthetic single-step results are not retail game scores. Device tests have not yet run; mark each pass/fail/blocked with evidence. A missing or unrecognized goal/control is unsupported, not a pass.


## RC03 extra gates
- Pixel pad: test a real four-arrow HUD and confusing arrow-shaped decorations. No input when any arrow is absent, duplicate/ambiguous, window overlaps, or goal unknown. Compare all four directions with manual input. 
- Planner: independently compare same-duration idle runs using model-based decisions vs DQN baseline; record actual stage progression, not predicted value. 
- Local VLM: import a trusted image-capable CPU/GPU .litertlm file, airplane mode, start an authorized game. Check model status, Android memory and thermal condition; confirm only existing objective candidates are used. Test no model, corrupt model, stop during request, app switch and stale response. If initialization fails or system kills :semantic, basic agent must continue. Do not count file import as semantic inference success.


## RC04 extra gates
- Install RC04 and verify update over RC02; RC03 had Kotlin compile failure and no signed APK.
- Run local model inference check after importing trusted compatible model. Record returned categories, latency, available memory and temperature; retry disabled/no-file/corrupt-model paths. Passing file import alone is not passing inference.
- Run four sequential synthetic environments. Record mean progress and wins before/after. Do not treat weak or negative improvements as success.
- For an authorized game with supported goal/controls, train first, then enable frozen evaluation mode and restart the session. Run at least 20 comparable pairs if feasible, record metric/difficulty and copy latest local report. Confirm updates do not change and human interventions are excluded. Do not compare arms when difficulty or rules differ.
- Check joystick candidate confirmation, denial, disappearance, orientation change, app switch, and false ring/knob icons. No action before explicit confirmation or after candidate invalidation. Verify safe manual stop.
- Record capture cadence, actual frame latency, gesture cancellations and battery/thermal behaviour in extended tests. Not a high-speed racing acceptance guarantee.


## RC04.1 extra gates
- Start several paired comparisons at different score/level values. A changed start metric or coarse visual/control fingerprint must discard the unmatched pair and rebase, rather than permanently blocking later comparisons. WAIT must not count toward the minimum successful controls. Verify the paired delta and confidence interval only after sufficient independent pairs.
- Manually click a recognized labelled movement/action control when no score change is visible. Verify the demonstration counter and model update increase while replay size and environment reward do not. Test unlabelled clicks, blocked screens and evaluation mode remain excluded.
- Test the optional VLM at different free-memory levels; the model-size memory threshold should reject low-memory starts without preventing a 2–4 GiB model solely because its full file size is not free RAM.

- Confirm that a missing/ambiguous goal interrupts the current evaluation round and that a newly observed metric starts a fresh comparison; VLM low-memory failures must back off rather than retry every frame.


## RC05 extra gates
- Compare paired rounds with same metric but changed starting visuals/controls; only the unmatched previous arm is discarded, and the current valid round starts a new pair. Confirm a goal disappearance interrupts an active evaluation.
- Trigger slow OCR and slow image labels independently. Image-label delay must not block control; slow OCR must increase capture interval and later recover.
- Verify labelled human click with zero and unavailable reward updates the supervised preference without fabricating a reward; unavailable reward must not add replay data. Verify negative reward does not positively reinforce the click.
- Compare CPU time and memory before/after shared pixel downsampling. Verify no stale image-label result is applied after app switch or orientation change.

- Verify image-label results older than 10 seconds are ignored and OCR failures increase capture backoff without leaving the agent in a tight retry loop.

- Confirm the confidence interval remains hidden below 20 matched pairs and appears at 20; report the sample count and do not infer significance from the synthetic benchmark.

- Rapidly perform several recognized labelled clicks while training is active. Verify bounded sequential demonstration updates, no stale update after stop/profile change, and that the queue does not grow beyond eight.

- Generate several labelled click events before the next screenshot. Verify only the latest action is retained for the same observed state; events from different observed states are bounded and processed sequentially. Verify only the latest click receives the next measured reward, older clicks are imitation-only, and all samples clear on interruption.

- With a valid goal profile but a temporarily missing metric, verify a recognized human click is recorded as imitation-only. When goal selection is lost, verify old state and legal-action mask are cleared and no later click is attached to that stale state.

- Interrupt between the two arms with a human touch, app switch, capture failure or goal loss. Both the active round and any stored unmatched round must be discarded; no pair may span the interruption.


## RC06 extra gates
- Move two similarly colored objects across each other and briefly occlude one. Verify global assignment preserves IDs where the motion evidence supports it, a two-frame gap can recover identity, and stale tracks expire after the grace period.
- Compare planner decisions on matched mean returns with different reward variance. Save/reload the planner and confirm total reward moments, including unknown destination branches, are preserved. The risk-adjusted planner should prefer the lower-variance positive action when the conservative value margin is clear; unknown or insufficient samples must abstain.
- Confirm the named and user-approved visual joystick each expose all four diagonals. Verify diagonal endpoints remain inside the validated control region, no diagonal is enabled without a stable/approved joystick, and stale approvals clear on geometry changes.
- Confirm dqn5 initializes independently, dqn4 data remains untouched, and model/replay serialization rejects malformed action indexes.
- Verify raw touch-interaction events without coordinates never create directional imitation samples.


## RC07 extra gates
- Import a compatible local VLM, check both legacy and box output. Compare player/hazard boxes with request-frame ground truth; ambiguous or malformed boxes must not bind, and expired/reset tracks must disappear. Verify that the box coordinates never grant action permission.
- On a permitted game with exposed unlabelled IDs, select a role on the overlay and manually click the intended stable control. Verify no AI action before teaching, exact ID/bounds revalidation, rejection of duplicate/commerce IDs, revocation after disappearance, long-press clear, and no compound gesture using taught controls. Confirm manual stop always works.
- Interrupt while a learner copy is running; verify its result is not published after invalidation. Multiple clicks between captures must not create a measured-reward transition. Existing dqn5 models remain loadable.

- After learning a movement-only scene, enter explicit human mode. Observe a single touch without CLICK, with stable goal/mask and three matching examples per legal action including WAIT. A sufficiently distinct visual transition may increment the visual demonstration candidate counter; no environment reward/replay is generated by that inferred label. Verify no inference on multiple observed touch starts, observed CLICK, ambiguous motion, stale state, blocked screen, unsupported mixed-action mask, or a new profile.


## Integrated 1.0.0 acceptance
- Install the latest signed APK over the prior version; verify dqn5 update counts/decisions and replay count survive the first load and save. Do not downgrade after format migration. Verify old dqn4 preferences remain separate.
- With local VLM enabled, confirm the role features appear only for live, unique bindings; missing model/ambiguous/expired roles fall back to absent features. Measure actual inference and end-to-end latency.
- Compare learning with and without common experience. Train at least two distinct source packages with the same genre/goal/legal mask and at least three completed option samples per source; a third package may receive an exploration prior. Verify no self-source, mixed mask or evaluation contamination; reset common experience without deleting individual models.
- Exercise movement/combat/wait options; ensure the chosen primitive action is legal and interrupted or unknown-reward options do not contribute data. Test rollback clears local planner/strategy.
- With confirmed joystick, record the five finite swipe variants. Ensure direction, radius and duration stay in the verified region; test cancellation, human takeover, app switch, and frozen evaluation.
- For a game with a visible supported objective but no accessible button ID, choose an action role then long-press the overlay teaching button and tap the corresponding icon in the frozen screenshot. Verify the picker does not deliver a game tap, rejects blank regions, closes on timeout, and allows control only after three matching captures. Change the HUD or open a menu; verify mapping revocation and manual stop. Do not map purchase, navigation or ad buttons.
- Inject a large one-frame OCR jump and then normal progress; no reward for the spike, ordinary progress resumes. A corroborated large jump updates the high-water without retroactive reward.
- Run the existing four toy tasks and actual-game paired evaluation, followed by an extended Fold7 offline session with thermal, memory, gesture cancellation and capture timing measurements. Unit tests do not establish retail-game competence.


## 1.0.1 audit acceptance
- Inject a one-frame false terminal, conflicting victory/loss words, and a genuine two-frame terminal. Verify no first-frame restart and no stale reward after contradiction. Check blocked tree, window geometry, overlay overlap, and cancellation/timeout paths on Fold7.
- Verify that a transient score spike does not change best score, paired evaluation, rollback baseline or imitation; ordinary score after a spike recovers. Verify grouped integers and conflicting OCR/HUD readings.
- Compare WAIT-heavy and active policies: both count observed decision steps. Interrupt between arms via missing metric/control; no stale comparison. Change scene fingerprint while initial score stays the same; no erroneous rollback.
- Confirm model/replay migration is unchanged and legacy review history requires a newly matched starting-scene baseline.


## 1.0.2 acceptance
- Start a game, tap AI 중지; the same overlay button becomes AI 재개. Verify no new captures, learning publications or gestures while paused, and the target/model are retained. Resume after 3.5s of human quiet. A submitted finite gesture may finish. Check main-screen explicit session end.
- Use a permitted buttonless tap game without OCR labels. Verify the overlay waiting reason, open 터치 게임, choose a safe location in the frozen image, and observe actual taps/WAIT after quiet time. Verify no action before approval, no reward for missing scores, 12 unscored decision cap, one-time fresh human feedback, and terminal confirmation. Test score-based reward when a supported HUD is present. Verify window/geometry changes and blocked text invalidate approval. Test folded/unfolded display and overlay touch events.


## 1.0.3 acceptance
- Start a permitted buttonless game with no OCR goal; verify autonomous tap/drag/double tap after stable frames and no user teaching. Verify bounded novelty learning, observed terminal feedback, no arbitrary numeric score, cooldown on unchanged frames, pause and foreground restrictions.
- Verify free claim, owned item, explicit coin/gold price with sufficient balance; ambiguous prices, conflicting balances, ad/video and real-money controls must not execute. Check repeated unchanged reward screen cannot repeatedly click. Verify exact start/retry OCR and no ad-supported retry.
- Test hidden in-game ad/purchase icon cases manually; this architecture cannot identify all unlabelled commercial affordances. Do not use unattended in games where such controls cannot be reliably separated.


## 1.0.4 acceptance
- Approve whole-display sharing, launch a permitted game, check notification and actual measured decision Hz. Test denial, stop-sharing, background switch, app relaunch, fold/unfold and rotation; confirm no stale frame or action outside active selected game. Test screen off and severe thermal stop while charging.
- Run racing with known accelerator/steering and verify simultaneous finite strokes and actual cadence. Verify frame freshness, no capture blocked by training, bounded worker queue, no duplicate/future reward credit. Measure p50/p95 frame-to-action latency, decision Hz, GPU/CPU, memory and thermal over long run.
- Test textless D-pad/joystick and ring icons, mixed controls/tap game, generic drag/double tap, free claim and virtual currency, ad/payment/menu safety. Check icon detection false positives; unknown commercial icons cannot be guaranteed safe. 
- Verify pause button persists, no manual/tap selector, human labelled click imitation and distinguishable raw-gesture visual inference; system back/home/recents must not train. Verify uncertain touch/gesture cancellation stops autonomous action when observed and never captures raw physical touch streams.


### 1.0.4 optional marker and equipment acceptance
- Open 버튼 지정; verify the live game keeps rendering without an editor screenshot. Add several markers, change each type in place, move and resize them, delete one, adjust only relevant distance/hold/double-tap settings, save and relaunch. Verify marker/panel touches do not reach the game, uncovered touches do, and AI input is suspended throughout editing. Verify two matching observations before use, max 29 primitive slots, unchanged saved signatures, no actions on a mismatched layout, and automatic discovery when no markers match. Exercise projection and fallback.
- Verify explicit virtual costs in coins/gold/gems/diamonds/tokens/credits and generic purchase or skill acquisition with a unique price and sufficient balance. Google Play, actual money and ads remain blocked; ambiguous multiple prices or missing balance abstain. Verify billing overlay never receives taps.
- Test equipped vs selected same-slot items with improved stats, mixed tradeoffs, unknown stats, and inferior duplicates with and without protection. Only strictly better equip and explicitly inferior unprotected duplicate sale targets may execute. Confirm no general destructive inventory navigation.

- On mixed storefronts, verify an explicit Buy 100 coins / sufficient balance target may execute separately from a cash offer or ad button. Generic Buy with an ambiguous payment method and any target overlapping monetization evidence must not execute; Google Play billing blocks all input.


## 1.0.5 acceptance
- Verify ordinary gameplay with Shop, Inventory, Equipment, Upgrade, Confirm HUD words continues. Actual modal purchase/compare panels retain safe action rules. Check both fast and fallback paths, and marker target exclusions. Real payment/ad screens remain blocked.
- With an actual modal and no eligible transaction, verify unique Close/Cancel/Return target is confirmed and used after the dwell interval; no system Back, no repeated endless taps. No known exit means safe wait.
- Press marker editor during gameplay, OCR delay, commerce HUD false positive, and pause. Verify immediate live overlay (after any in-flight gesture ends), no capture on entry, internal screenshot only on save, retryable save failure within eight seconds, cancel without modifying stored markers, save while paused and remain paused; no marker/panel touch reaches gameplay and no stale save after window change.

### 1.0.7 marker type menu regression
- Add at least two unsaved markers, open/close the type selector repeatedly and change each kind, including 4/8-way, hold and double tap. Confirm the original overlay and draft positions/count remain visible, the AI stays suspended, and the selected settings update. Exercise near screen edges and in landscape. Verify changing a different marker, deleting, canceling, saving and reopening, and reaching the 29-action limit. Switch to another app or Google Play billing: the editor must close and no AI action may be dispatched to the foreign window.

## 1.0.9 acceptance (미검증 — 실기기에서 확인 필요)
- 화면 공유 시작 후 고속 Hz·`학습 n`이 오르는지, 64x64 샘플링으로 프레임 간격(45ms 목표)·발열·배터리·메모리가 1.0.8 대비 얼마나 늘었는지 측정. 학습 중에도 화면·오버레이가 끊기지 않는지(메인 스레드 비차단).
- 처음 실행 시 `모델 불러오는 중`이 잠깐 보이고 곧 사라지는지. 일시정지·게임 전환·앱 재시작 후 `files/fast_v2/...`에서 학습 수가 이어지는지. 예전 빠른 모드 학습이 불러와지지 않고(처음부터) 지워지지도 않는지. 스크린샷 경로/버튼 지정 데이터가 그대로인지.
- `점수 지정`: 사각형 이동·크기 조절·저장·지정 해제·취소. 편집 중 AI 조작이 멈추고 사각형/패널 터치가 게임에 가지 않으며, 다른 앱·결제 창·회전/접기로 창 크기가 바뀌면 닫히는지. 저장 후 상태가 `점수[지정 영역] n`으로 바뀌고 점수가 오를 때 보상이 들어가는지. 영역에 숫자가 둘이면 점수가 `-`로 표시되는지.
- 자동 감지: 이름표 없는 점수 게임에서 `점수[자동 x%,y%]` 위치가 실제 점수인지, 코인/보석 숫자·타이머·레벨이 잘못 뽑히지 않는지, 점수와 코인이 둘 다 오를 때는 첫 리셋 전까지 사용하지 않는지.
- 죽음 등록: 플레이 화면에서 두 번 눌러도 거절되는지, 죽은 화면에서 두 번 누르면 등록되는지. 이후 죽을 때마다 `패배 n`이 정확히 1씩 오르는지(중복·누락), 플레이 중 오탐이 없는지, 등록 해제.
- 점수 0 리셋 패배: 점수가 0으로 돌아가거나 사라질 때 1번만 패배로 세는지, OCR이 한 번 놓친 정도로는 패배가 되지 않는지.
- 결제/광고 화면·다른 앱 창에서 자동 조작이 계속 막히는지, 재시작은 기존 규칙(유일한 재시도 버튼·정확한 재시작 글자)으로만 누르고 새 죽음 감지로는 아무 버튼도 누르지 않는지.
- 4500판 이상 학습 후 실제로 차/물에 덜 죽는지(평균 점수·생존 시간)는 아직 근거 없음.

## 1.0.11 acceptance (미검증 — 실기기에서 확인 필요)
- 길 건너기 류 게임에서 `점수 지정`으로 맨 위 점수를 덮고 `확인`: `읽은 값: n`이 화면 점수와 같은지. 사각형을 빈 곳으로 옮기고 `확인` → `영역에 글자 없음`, 숫자 두 개를 덮고 `확인` → `숫자 여러 개 "…"`가 나오는지.
- `확인` 중 사각형/버튼이 잠기고, 패널·사각형 터치가 게임에 가지 않으며 AI 가 조작하지 않는지. 확인 중 다른 앱·결제 창 전환·회전/접기 시 편집기가 닫히고 늦게 온 결과가 표시되지 않는지.
- 저장 후 상태 둘째 줄이 `점수[지정 영역] n`으로 점수 변화에 따라 바뀌는지. 못 읽을 때 이유와 원문(최대 12자)이 보이는지. 점수 0 이 `O`로 읽혀도 0 으로 인식되는지.
- 영역 OCR 추가 후 고속 Hz·프레임 시간(`화면 처리 지연` 빈도)·발열이 1.0.10 대비 크게 나빠지지 않는지. 장시간 실행 시 메모리 증가(비트맵 누수) 없는지.
- 점수 리셋 패배 감지가 관대 해석 때문에 플레이 중 오탐(예: 점수가 잠깐 다른 숫자로 읽힘)으로 늘지 않는지.
- 결제/광고·다른 앱 차단, 재시작 규칙이 그대로인지.

## 1.0.12 acceptance (미검증 — 실기기에서 확인 필요)
- 몇 판 플레이 후 죽은 화면에서 `죽음 등록` → 사각형으로 결과 패널(또는 다시 하기 버튼)을 덮고 `확인`: `이 사각형 등록 가능 · … 고속 판정`이 나오는지. 플레이 중(죽기 전) 화면에서 같은 위치를 `확인`하면 `등록 불가`가 나오는지. 단색 배경만 덮으면 `단색/빈 화면` 거절.
- 편집기 중 AI 조작이 멈추고 사각형/패널 터치가 게임에 가지 않는지, 다른 앱·결제 창·회전/접기 시 닫히는지, 늦게 온 캡처 결과가 표시되지 않는지.
- 저장 후 상태 줄 `죽음 영역 등록됨[고속] · 현재 일치 …`(죽은 화면) → 다음 판 플레이 중 `현재 불일치 0.xx`로 바뀌는지. 이후 죽을 때마다 `패배 n`이 정확히 1씩(중복·누락 없이) 오르는지, 배경이 다른 판에서도 같은지, 플레이 중 오탐이 없는지.
- 작은 영역(예: 다시 하기 아이콘만)으로 등록 → `[스크린샷]`으로 표시되고 죽음이 1초 안팎 늦게라도 한 번씩 잡히는지.
- 영역이 오른쪽 위 오버레이 버튼 띠와 겹칠 때 고속 판정이 계속 `불일치`가 되는지(겹치지 않게 지정하도록 안내 필요 여부).
- `죽음 영역` → `죽음 해제` 후 `files/death_region_v1`의 파일이 지워지고 패배 감지가 멈추는지. 예전 `death_v1` 등록이 더 이상 쓰이지 않는지.
- 결제/광고·다른 앱 차단, 재시작 규칙이 그대로이고 죽음 영역은 어떤 버튼도 누르지 않는지.

## 1.0.13 acceptance (미검증 — 실기기에서 확인 필요)
- 화면 공유 없이(스크린샷 경로) 이름 있는 버튼 게임: 처음 `모델 불러오는 중`이 잠깐 보인 뒤 `DQN 학습 n`이 오르는지, 화면 처리 시간(`화면 처리 …ms`)·주기·발열이 1.0.12 대비 크게 늘지 않는지. 앱 재시작 후 `files/shot_v1/…`에서 학습 수가 이어지는지, 예전 `game_v2_…` 학습이 불러와지지 않고 지워지지도 않는지.
- `터치 게임`, 버튼 없는 화면 학습, 지정 마커 화면 학습, 성과 검증 모드가 64x64 입력으로 동작하고 오류·멈춤이 없는지.
- `버튼 지정` 마커가 다시 지정하지 않아도 그대로 인식·동작하는지(markers_v1 유지).
- `학습 범위`: 사각형 이동·크기 조절·`확인` 미리보기(64x64 그림이 지정 영역과 같은지)·저장·지정 해제·취소. 편집 중 AI 정지, 패널/사각형 터치가 게임에 가지 않음, 다른 앱·결제 창·회전/접기 시 닫힘.
- 범위 저장 후 상태 맨 위가 `학습 범위: 지정 (…)`로 바뀌고 고속/스크린샷 경로 모두 새 모델(학습 0)로 시작하는지, `지정 해제` 시 전체 모델의 학습 수가 이어지는지. 범위 밖(예: 아래 광고 띠)의 버튼·마커 터치, 점수 OCR, 죽음 영역 판정, 결제/광고 차단이 그대로 동작하는지.
- 범위 지정 상태에서 화면 공유 고속 Hz 가 1.0.12 대비 떨어지지 않는지(두 번째 격자 표본 추출 부하).
- 결제/광고·다른 앱 차단, 재시작 규칙이 그대로인지.

## 1.0.14 acceptance (미검증 — 실기기에서 확인 필요)
- `학습 범위` 버튼이 없어졌고, 1.0.13 에서 범위를 지정했던 게임도 전체 화면 모델(`files/fast_v2/…_conv1`, `files/shot_v1/…_s64`)의 학습 수가 이어지는지. `learn_view_v1`·범위 모델 파일이 지워지지 않았는지.
- `그리드`: 켜면 게임 창 위에 64x64 칸 선(하늘색, 고속이면 위 4줄 주황)이 보이고 `그리드 끄기`로 사라지는지. 선이 있어도 사람 터치·AI 제스처가 그대로 게임에 가는지(버튼 지정/점수 지정 편집기 포함), AI 조작이 `터치 영역 가림` 등으로 멈추지 않는지.
- 그리드 표시 중 상태판 `그리드:` 줄이 내부 화면에서 `선과 표본점 분리 확인 → 학습·판정 정상`, 커버 화면에서 `칸이 좁아 … 건너뜀`인지. 커버 화면에서 그리드 표시 중 학습 수가 오르지 않고, 끄면 다시 오르는지.
- 일시정지 시 그리드가 숨고 재개 시 다시 나타나는지, 창 크기 변경(분할·회전·접기)과 게임 전환 때 따라가거나 사라지는지. 새 세션에서는 기본 꺼짐인지.
- 그리드를 켠 상태와 끈 상태에서 점수 지정 OCR(`확인`), 죽음 영역 `확인` 값이 같은지(스크린샷에 선이 안 찍히는지).
- 상태판: 접힌 한 줄 `패배 n · 점수 n · 학습 n`, `펼치기`로 8개 항목이 항상 같은 순서로 보이고 값만 바뀌는지, 지연·오류·저장 메시지가 `최근 이벤트`(시각 포함, 5개)에 쌓이는지. 앱 메인 화면에도 같은 항목이 보이는지. 펼친 상태에서 상태판 아래 영역의 AI 제스처가 막히는 범위가 수용 가능한지.
- 죽음 연출: 몇 번 죽은 뒤 `죽음 연출: 자동 0.xxs (죽음 n회 중앙값)`이 실제 연출 시간과 비슷한지, `연출 +0.1s/-0.1s/자동`이 저장·적용되는지. 패배 줄 근거에 `추정 사망 n.nns 전`이 보이는지.
- 결제/광고·다른 앱 차단, 재시작 규칙이 그대로인지.

## 1.0.15 acceptance (미검증 — 실기기에서 확인 필요)
- 오버레이 둘째 줄에 `학습 범위`가 다시 보이고, 편집기(초록 사각형)의 이동·크기 조절·`확인` 64x64 미리보기·`저장`·`지정 해제`·`취소`가 동작하는지. 편집 중 AI 정지, 패널·사각형 터치가 게임에 가지 않음, 다른 앱·결제 창·회전/접기 시 편집기가 닫히는지. 점수/죽음 편집기가 열려 있으면 `학습 범위` 버튼이 비활성인지(그 반대도).
- 1.0.13 에서 범위를 지정했던 게임: 1.0.15 설치 후 상태판 `학습 범위: 지정 (…)`이 바로 보이고 그 범위 모델의 학습 수가 1.0.13 때 값에서 이어지는지. `지정 해제` 하면 1.0.14 동안 학습한 전체 모델 학습 수로 이어지는지. `learn_view_v1`·모델 파일이 지워지지 않는지.
- 게임마다 다르게: 게임 A 에 범위 지정, 게임 B 는 미지정 → A 로 시작하면 `지정 (…)`, B 로 바꾸면 즉시 `전체`, 다시 A 로 가면 A 의 범위인지. 같은 게임에서 접기/펼치기(창 크기 변경) 시 범위가 없는 크기에서는 `전체`, 돌아오면 원래 범위인지.
- 범위 지정 + `그리드`: 선이 범위 안에만 64x64 로 그려지고 `확인` 미리보기 그림의 칸과 같은 위치인지(범위가 창 맨 위에서 시작하면 위 4줄 주황). 상태판 `그리드:` 줄이 `… 건너뜀` 이유를 보여 주고 그동안 학습 수가 오르지 않는지, 그리드를 끄면 다시 오르는지. 범위 없는 게임에서는 1.0.14 와 같은지.
- 범위 밖(예: 아래 광고 띠)의 버튼·마커 터치, 점수 OCR, 죽음 영역 판정·패배 수, 결제/광고·다른 앱 차단, 재시작 규칙이 범위와 상관없이 그대로인지.
- 범위 지정 상태에서 화면 공유 고속 Hz 가 범위 없을 때보다 크게 떨어지지 않는지.

## 1.0.16 acceptance (미검증 — 실기기에서 확인 필요)
- 길 건너기 게임: 사각형을 크게(가로 35%·세로 10%) 잡고 `확인` → `사각형이 숫자보다 너무 큼 · 숫자에 맞게 줄이세요`가 나오는지. 숫자에 맞게 줄인 뒤 `확인` 미리보기에 점수 숫자만 검게 남는지(캐릭터·나무·`톱 43`·코인은 사라지는지), `분할 글자 n개`가 실제 자릿수와 같은지.
- OCR 원문(후보 3개)에 배경 제거 후보가 숫자를 읽는지. 못 읽으면 키패드로 `1` 입력 → `숫자 학습` → `학습 저장 · 1글자 추가`, 다시 `확인` 시 `읽은 값: 1 (템플릿)`.
- 플레이하면서 점수가 오를 때 상태판 `점수[지정 영역·템플릿]`/`·OCR+템플릿` 값이 따라가는지, 처음 보는 숫자에서는 `모르는 숫자 모양 (학습 필요)`이 되고 보상이 생기지 않는지. 몇 번 학습 후 0~9 가 읽히는지, 앱 재시작 후에도 유지되는지, `지정 해제` 시 지워지는지.
- 잘못 학습(다른 숫자 입력) 시 `OCR/템플릿 값 다름`으로 사용 안 함이 되는지, 올바른 숫자로 다시 학습하면 바로잡히는지.
- 흰색이 아닌 외곽선 숫자 게임, 외곽선 없는 숫자 게임에서 1.0.11 대비 인식이 나빠지지 않는지(OCR 후보끼리 값이 다르면 사용 안 함으로 바뀐 점 주의).
- 편집기 키패드: 패널이 화면 안에 들어가는지, 키패드·`숫자 학습` 터치가 게임에 가지 않는지, 편집 중 AI 정지, 창 변경·결제 창이면 닫힘.
- 프레임 처리 시간(`화면 처리 …ms`)이 1.0.14 대비 크게 늘지 않는지. 결제/광고·다른 앱 차단, 점수 0 리셋 죽음 판정이 그대로인지.
- 순서 추론: 키패드로 `1` 만 학습시킨 뒤 플레이 → 점수 2,3,… 에서 상태판 `점수[지정 영역·순서 추론]` 값이 실제와 같고 보상이 +로 들어가는지, `· 숫자 … 임시 …` 가 12~19 를 지나며 확정으로 옮겨가는지, 앱 재시작 후 확정 숫자가 유지되는지. 캡처 사이 점수가 2 이상 뛴 경우 잘못 확정되는지(이상하면 키패드로 바로잡기), 죽고 0 부터 다시 시작할 때 `0` 을 1 로 추측하지 않는지.

## 1.0.19 acceptance (미검증 — 실기기에서 확인 필요)
- 게임 시작 후 화면에 작은 원형 `AI` 버튼과 로그 한 줄만 보이는지(이전 버튼 줄 없음). 버튼을 짧게 누르면 메뉴가 열리고 `AI 중지/재개`·`버튼 지정`·`점수 지정`·`죽음 등록`·`학습 범위`·`그리드`·`로그 끄기`·`닫기` 가 모두 동작하는지. 로그 펼치기 안의 `연출 -0.1s/+0.1s/자동` 이 그대로 있는지.
- 메뉴가 열려 있는 동안 상태판 `조작: 조작 멈춤: 메뉴 열림`, AI 터치 없음, 학습 수가 늘지 않는지. 메뉴 열고 게임을 직접 만져도 시범으로 기록되지 않는지. 닫으면 열기 전 상태(실행 중→재개, 일시정지→유지)로 돌아가는지. 메뉴에서 `AI 중지` 를 누르면 메뉴가 닫히고 일시정지되는지.
- 메뉴에서 편집기를 누르면 메뉴가 닫히고 편집기가 열리는지, 저장/취소 후 정상 복귀.
- `로그 끄기` → 로그 창 사라짐, 플레이 후 `로그 켜기` → 그 사이 이벤트·패배 수가 남아 있는지. 로그 글자를 짧게 누르면 펼치기/접기.
- 플로팅 버튼과 로그 창을 0.4초 길게 누른 뒤 끌어 옮기기, 짧게 누르기와 구분되는지. 앱 재시작 후 위치 유지. Fold 접기/펴기·회전 후 두 창이 화면 안에 있는지.
- 플로팅·로그·메뉴 창 아래 위치의 게임 버튼을 AI 가 누르지 않는지(창을 게임 버튼 위로 옮겨 확인). 화면 공유 고속 모드에서 창을 옮기는 동안 학습이 이상해지지 않는지.
- 발열 경고: 온도 단계 '보통'에서 플로팅 버튼이 주황 ⚠ 로 바뀌고 로그 `발열: 경고 …` + 이벤트 `발열 경고: 속도 낮춤`, '심각' 이상에서 빨강 ⚠ + `발열 심각: 학습 일시 중지`, 식으면 원래 아이콘 + `발열 해제 · 재개`. 로그를 꺼 둬도 아이콘으로 보이는지. Toast 는 뜨지 않음.
- 발열('심각' 이상)·화면 끄기에서 버튼과 로그가 계속 보이고, 로그 맨 위에 `발열로 일시 중지 (온도 단계: …)`. 식으면/화면을 켜면 자동 재개. 껐다 켠 직후 버튼이 바로 뜨는지.
- Android 13 실기기 또는 블루스택(Android 13): 설치·접근성 연결, 일반 모드(스크린샷) 학습이 동작하는지, 상태판 점수가 로그 창의 숫자를 읽지 않는지(로그 창을 점수 위에 옮겨서 확인), 점수 `확인`·`숫자 학습`·죽음 등록·학습 범위 미리보기·버튼 저장이 되는지(캡처 때 편집기가 잠깐 사라졌다 나타남), 그리드 켜면 상태판에 `그리드 표시 중 (Android 13)` 으로 쉬는지, 화면 공유(전체 화면) 승인·고속 모드·회전 시 따라가는지.

## 1.0.20 acceptance (미검증 — 실기기에서 확인 필요)
- `버튼 지정` 에서 마커를 화면 맨 아래 게임 버튼(아래 8% 안)까지 끌 수 있는지, 홈 제스처 막대 위치까지는 내려가지 않는지(제스처 내비게이션). 3버튼 내비게이션에서는 내비게이션 막대 위에서 멈추는지.
- 위쪽은 상태바 바로 아래까지, 좌우는 뒤로 가기 제스처 영역 바로 안쪽까지 가는지. 가로 화면·Fold 펼침·창 모드(게임 창이 제스처 영역과 겹치지 않을 때 창 끝까지)에서도 같은지.
- 아래 끝에 둔 `아래로 드래그`·`상하 드래그`·`8방향` 마커: 끌거나 드래그 거리를 늘리면 끝점이 홈 제스처에 들어가지 않도록 마커가 위로 맞춰지는지. 저장 후 AI 스와이프가 홈 화면으로 나가거나 최근 앱을 열지 않는지, 뒤로 가기가 일어나지 않는지.
- 아래 끝 `터치`·`두 번 누르기`·`길게 누르기` 마커 저장 → AI 가 실제로 그 버튼을 누르는지.
- 1.0.19 에서 저장한 버튼이 업데이트 후 그대로 보이고 동작하는지.
- 터치 게임 모드: 화면 아래 끝 지점(이전엔 등록 실패)이 등록되고 터치되는지, 상태바 위 지점은 `터치 위치 등록 실패` 인지.

## 1.0.21 acceptance (미검증 — 실기기에서 확인 필요)
- 앱 첫 화면에 `학습 데이터 최대 용량: 10GB` 버튼(새 설치·업데이트 모두 기본 10GB)과 `경험 저장: …` 줄이 보이는지. 버튼 → 1~50GB 선택 → 적용 후 버튼 글자가 바뀌고 앱 재시작 후에도 유지되는지.
- 고속 학습(화면 공유)으로 플레이하면 상태판 `경험 저장: xGB / 10GB · n 개 (중요 m)` 의 개수가 늘고, 죽을 때 `중요` 가 늘어나는지. `files/fast_v2/<키>/exp/` 에 `n_*.seg`·`i_*.seg` 가 약 64MB 단위로 생기는지.
- 1.0.20 에서 학습한 게임: 업데이트 후 학습 수가 이어지고(모델 유지), 경험 저장이 64개 근처(replay.bin)부터 시작하는지.
- 고속 Hz·`화면 처리 …ms`·학습 수 증가 속도가 1.0.20 대비 크게 나빠지지 않는지, 30분 이상 플레이 시 발열 단계가 1.0.20 보다 빨리 오르지 않는지.
- 용량을 1GB 로 줄여 놓고 1GB 넘게 플레이: 사용량이 1GB 근처에서 더 늘지 않는지, `중요` 개수는 크게 줄지 않는지.
- 많이 채운 뒤(예: 3GB 이상) 상한을 1~2GB 로 줄이기: 몇 초 안에 사용량이 상한 아래로 내려가는지, 그동안 앱·게임이 멈추지 않는지, 학습 수·플레이 실력이 그대로인지(다시 학습 없음).
- 기기 여유 공간이 적을 때(1GB 근처) 더 쓰지 않고 `저장 공간 부족: …까지만` 이 보이는지.
- `exp` 폴더의 세그먼트 하나를 일부러 손상(adb 로 바이트 수정)해도 앱이 죽지 않고 그 파일만 사라지는지.
- 버튼 보상: `버튼 지정` → 사방 드래그 마커 선택 → `방향 ▸` 로 ↓ 선택 → `−` 10번 → `보상 -1`, 마커 아래 `↓-1` 표시. `+`/`−` 가 0.1씩 바뀌고 -2/+2 에서 멈추는지, 패널이 화면 안에 들어가는지. 저장 후 로그 `보상 설정: … · 버튼 1↓ -1`, 앱 재시작 후 유지.
- 보상만 바꿔 저장했을 때 학습 수가 0 으로 돌아가지 않는지(같은 모델로 이어짐). 1.0.20 에서 저장한 버튼은 보상 0 으로 그대로 보이는지.
- 길 건너기: ↓ -1 로 몇 분 플레이 후 뒤로 가는 횟수가 줄어드는지(효과 확인, 보장 아님). 사람이 직접 ↓ 로 조작한 시범에는 벌점이 붙지 않는지는 로그로 직접 보이지 않음.
- 보상 설정: 메뉴 → `보상 설정` → 점수/죽음/대기/버튼 목록이 한 화면에 보이고 −/+ 가 0.1씩, 범위 끝에서 멈추는지. 목록이 길면 스크롤, 화면 안에 들어가는지(Fold 접기·펴기, 가로). 열린 동안 AI 조작·학습 멈춤, `저장`/`취소` 후 메뉴 열기 전 상태로 돌아가는지.
- 저장 후 로그 `보상 설정: 점수 +x/점 · 죽음 -y · 대기 z · 버튼 …`, 다른 게임(또는 창 크기)은 기본값 그대로, 앱 재시작 후 유지. 값만 바꿔도 학습 수가 이어지는지(모델 유지).
- 죽음 벌점 -3.0 으로 바꾼 뒤 죽음 영역·점수 0 리셋·결과 글자 각각에서 로그 `보상: 마지막 -3.00` 인지. 점수 1점당 +2.0 에서 점수 1 오를 때 보상 합이 +2 근처인지. 승리 화면은 +5 그대로.
- 보상 설정 화면에서 바꾼 버튼 값이 `버튼 지정` 편집기에도 같게 보이는지(반대 방향도).

## 1.0.22 acceptance (미검증 — 실기기에서 확인 필요)
- 로그(상태판)를 펼치면 `판: 판 n · 최근100 평균 x · 최고 y · 직전 z` 줄이 발열 아래에 보이는지. 새 게임은 `판 0 · 기록 없음`.
- 길 건너기 등에서 20판 이상 플레이: `판` 수가 실제 죽은 횟수와 같은지(한 죽음에 2판 이상 늘지 않는지, 빠지는 판이 없는지). 죽음 영역·점수 0 리셋·결과 화면 글자 각각 확인. `직전` 이 그 판의 최고 점수인지(죽음 화면에 남은 점수가 다음 판으로 넘어가지 않는지).
- 앱 재시작·APK 업데이트 후에도 판 수·평균·최고가 이어지는지. 다른 게임(또는 창 크기)은 따로 세는지.
- 메뉴 → `그래프 켜기`: 그래프 창이 뜨고 메뉴를 닫아도 남는지. 그래프 창이 열린 동안 AI 조작·학습이 멈추지 않는지(학습 수 증가). 길게 눌러 끌어 이동, 앱 재시작 후 같은 위치, Fold 접기·펴기/회전 후 화면 안에 있는지.
- 그래프: 흐린 점(판 점수), 주황 선(최근 100판 평균), 초록 선(최고), 보상 설정 저장·버튼 지정 저장·학습 범위 저장 직후 세로 점선이 생기는지. `최근500`/`전체` 전환. 500판 넘게 쌓인 뒤 전체 보기에서 축약돼 그려지고 끊김이 없는지.
- 그래프 창 위치의 화면이 학습 입력(그리드 켜고 확인)과 OCR 에 섞이지 않는지, AI 가 그래프 창 위를 탭하지 않는지.
- `초기화` 한 번 → `정말 초기화?`, 4초 안에 한 번 더 → 기록 0, 로그 이벤트 `판 기록 초기화`. 학습 수·경험 저장은 그대로인지.
- 로그 `속도·학습` 줄이 `고속 … · 모델 학습 n회 · 시범 m | 기본 …` 으로 나뉘어, 플레이 중 고속 학습 횟수가 줄었다 늘었다 하지 않는지(단조 증가). 화면 공유를 끄면 고속 쪽에 `(꺼짐)`.

## 1.0.23 acceptance (미검증 — 실기기에서 확인 필요)
- 메인 화면 `학습 배치` 버튼이 처음 설치/업데이트 후 `32개`, 4/8/16/32/64 선택 후 앱 재시작해도 유지되는지. 바꿔도 `모델 학습 n회`·경험 저장 용량이 초기화되지 않는지.
- 고속 학습 중 로그 `속도·학습` 줄에 `배치 32 · 1회 xxms` 가 보이고, 설정을 바꾸면 다음 업데이트부터 숫자가 바뀌는지. 배치 4/32/64 각각의 `1회` ms 와 고속 Hz 기록(Hz 가 배치 4 대비 눈에 띄게 떨어지면 실패).
- 긴 플레이로 발열 `경고(보통)` 에 도달하면 `배치 16 (발열 축소, 설정 32)` + 이벤트 `발열: 학습 배치 32 → 16`, 식으면 `온도 회복: 학습 배치 16 → 32` 인지. 배치 32 가 배치 4 보다 발열 단계에 더 빨리 도달하는지 기록.
- 디스크 경험이 쌓인 뒤(수천 개 이상) 배치 32 에서 조작이 끊기지 않는지(디스크 읽기는 학습 스레드만).
- 사람 조작 인식: AI 가 조작 중일 때 직접 화면을 터치(탭·스와이프·버튼 누르고 있기) → 곧바로 AI 조작이 멈추고 로그 `조작 멈춤: 사람 조작 감지: 방금 · 3.x초 후 AI 재개`, 손을 뗀 뒤 3.5초 후 재개되는지. Unity 게임 포함 2개 이상에서.
- 반대로 아무도 화면을 안 만질 때 AI 가 자기 조작 때문에 `사람 조작 감지` 로 멈추지 않는지(고속 Hz 가 1.0.22 와 비슷한지). 두 번 탭·두 손가락 동작 마커 포함.
- 왼쪽 위 모서리(1px) 근처 게임 버튼이 정상 동작하는지. 플로팅 버튼·로그 창을 누르는 것은 사람 조작으로 세지 않는지.
- 메뉴 `직접 플레이(시연)` → AI 가 전혀 조작하지 않고 로그에 `시연 모드 · 시연 N개`. 직접 플레이하면 N 이 늘어나는지(AI 가 먼저 각 행동을 몇 번 해 본 게임에서). `시연 끝내기` 후 3.5초 뒤 AI 재개.

## 1.0.24 acceptance (미검증 — 실기기에서 확인 필요)
- 메뉴 → `이 게임 학습 초기화`: 지우는 것/남는 것 문구, `그래프 기록(판 기록)도 지우기`(기본 체크)가 보이는지. 학습 범위를 지정한 적이 있으면 `이 게임의 모든 학습 범위 모델`(기본)/`현재 범위만` 선택이 보이는지. 패널이 화면 안에 들어가는지(Fold 접기·펴기, 가로).
- `초기화` 한 번 → `정말 초기화? 다시 누르기`, 4초 지나면 원래대로. 4초 안에 다시 → `학습 초기화 중` 동안 AI 가 조작하지 않고, 끝나면 로그 `학습 초기화 완료 · 모델/경험 N GB 삭제`. N 이 상태판의 경험 저장 사용량 감소와 대략 맞는지, 저장 사용량이 몇 초 안에 줄어드는지.
- 초기화 후 `모델 학습 n회` 가 0 부터 다시 시작하는지(고속·기본 모두), 앱을 완전히 종료·재시작해도 옛 모델이 되살아나지 않는지(학습 수 0 근처 유지).
- 버튼 지정·점수 영역·죽음 영역·학습 범위·보상 설정·배치 크기·저장 용량이 그대로인지. 다른 게임(또는 다른 창 크기)의 학습 수·판 기록이 그대로인지.
- 메뉴를 열기 전 AI 가 실행 중이었으면 초기화 후 재개, 일시정지였으면 일시정지 유지인지.
- 그래프 체크를 끄고 초기화: 판 기록은 남고 그래프에 `초기화` 세로 점선이 생기는지. 체크하면 판 기록 0.
- `현재 범위만` 선택 시 다른 학습 범위로 바꿨을 때 그 범위 모델의 학습 수가 남아 있는지.
- 고속 학습 중(배치 학습 진행 중)·디스크 경험이 많이 쌓인 상태(수 GB)에서 초기화해도 앱이 멈추거나 죽지 않는지.

## 1.0.25 acceptance (미검증 — 실기기에서 확인 필요)
- 빠른 모드로 플레이 중 메뉴 → `AI 중지` → 메뉴 닫힘: 화면공유 알림(상태바 녹화 표시)이 사라지고 로그 `화면공유 중지(AI 중지)`. 메뉴를 다시 열면 제목에 `화면공유 꺼짐`, `화면공유 켜기` 버튼.
- 메뉴를 열었다 그냥 닫기(AI 실행 중) / 편집기 열기 / 발열 정지 / 학습 초기화: 화면공유가 유지되고 동의창이 뜨지 않는지.
- 중지 상태에서 메뉴 → `AI 재개`: 동의창이 뜨고, 허용하면 게임으로 돌아와 빠른 모드(고속 Hz 표시), 로그 `화면공유 재시작`. 취소하면 AI 가 스크린샷 경로로 계속하고 로그 `화면공유 꺼짐 · 느린 모드`. 이후 `화면공유 켜기` 로 다시 허용 가능.
- Android 13 기기(가능하면)와 Android 14+ 모두에서 재시작 후 Fold 접기·펴기 시 스트림이 따라가는지.
- 중지 상태에서 `죽음 등록`: 안내 → 동의창 → 허용 시 편집기가 열리고 AI 는 계속 정지. 중지 전 플레이에서 모인 화면으로 등록이 되는지. 취소 시 `화면공유 미승인 · 죽음 등록 취소`.
- 동의창이 떠 있는 동안 AI 가 게임 밖(동의창)을 탭하지 않는지.
