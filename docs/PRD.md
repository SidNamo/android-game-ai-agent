# Product requirements

## Goal
One Android app for user-authorized game sessions on Galaxy Z Fold7, without root, network, or off-device policy training. Support 2D, idle RPG, survival and racing eventually. Learning must not require human demonstrations. Start/stop UX; isolate game experience while sharing recognition infrastructure.

## Acceptance stages
- A: Signed APK from main; repeatable unit tests; simulator learns with zero human data; saved policy reopens; manual input takes priority.
- B: Explicit external session; package/window verified before and after capture; no raw images retained; OCR identifies labelled progress; unknown results abstain; no unrelated apps captured.
- C: Accessible movement-only pilot; explicit opt-in; no commerce/ads/menu actions; stop overlay required; game category and exact package bound; unknown controls abstain. This is not general input capture.
- D (future): validated in-game action discovery, stable touch ownership and semantic objective inference. Evaluate games separately. If non-root API cannot support reliable observation, disclose and offer explicit mode rather than simulate accuracy.
- E (future): survival and racing temporal state, continuous action policy, thermal/resource budget, validated reward versioning and rollback.

## Reward acceptance
Scores/progression increase rewards; death + money must not reward dying; no double reward for unchanged score; unknown metric, resets and unsafe screens do not train. Assess actual performance on fixed evaluation episodes, not cumulative proxy alone. Automatically inferred goals may be wrong; do not claim guaranteed user alignment.

## Non-goals
No root, anti-cheat circumvention, purchases, ad automation, account actions, arbitrary app control, remote telemetry or unsupervised blind screen clicking. Existing source replaced; normal Git history retained. Device validation and semantic generalization remain release gates.


## Final implemented scope (1.0.0)
The current architecture supports a bounded, offline, screen-observation agent with game-specific learning, optional local semantic inputs, shared option-return priors, bounded hierarchy and gesture adaptation, and explicit fallback teaching for unknown controls. General game understanding, complete raw human input observation, unlabelled objective discovery and guaranteed high-speed performance are not solved. Release acceptance requires both successful CI and device tests; no universal capability is claimed.
