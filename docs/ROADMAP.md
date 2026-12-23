# Integrated 1.0.5 — release status and acceptance

The final implementation for the current non-root architecture is an experimental offline learning agent, not a certified universal AI. CI verification and device acceptance are separate.

| Capability | Implementation status |
|---|---|
| Offline DQN, replay, multi-step reward, game-specific persistence and rollback | Implemented |
| OCR objective selection, currency exclusion, high-water and spike guard | Implemented for supported observed metrics |
| Human click imitation and visual inverse dynamics | Implemented; observed events only, inferred direction experimental |
| Pixel pad, named/confirmed joystick, bounded compound actions | Implemented within verified controls |
| Unknown exposed and pixel-only buttons | Explicit session-local teaching; no blind probes |
| Local VLM semantic role inputs | Optional runtime and policy integration; compatible imported model required |
| Hierarchical options and risk-adjusted empirical planner | Implemented; bounded three-transition options / five-step search |
| Common experience transfer | Aggregate return priors; separate game weights/replay; opt-out |
| Adaptive joystick swipe radius/duration | Five bounded configurations; no indefinite analog input |
| Existing dqn5 model migration | Format 5 weights and format 4 replay migrate; older dqn4 preserved separately |
| Actual-game comparison and toy benchmark | Implemented; real results not yet measured |
| Complete raw touch observation | Standard non-root Android API limitation |
| Unlabelled arbitrary objective/control inference and universal long-horizon strategy | Not established; unknown screens abstain |
| High-speed racing, real commercial-game competence, Fold7 endurance | Device acceptance required |

The 1.0.1 audit adds terminal confirmation, trusted-metric propagation, gesture lifecycle checks, HUD conflict handling and comparable rollback fingerprints. No additional version is required to start the consolidated device acceptance plan. See DEVICE-ACCEPTANCE.md. Build status is authoritative in GitHub Actions; source implementation does not imply unit tests passed.


1.0.2: pause/resume retains the session and overlay; explicit buttonless tap/wait mode bypasses the labelled metric gate, with bounded unscored exploration and optional human feedback. Device validation remains required.


1.0.3: automatic canvas fallback (tap, double tap, hold and drags), auxiliary visual exploration, explicit free reward and virtual currency actions, observable ad/payment blocking. Not universal semantic understanding or a guarantee against unlabelled advertisements.


1.0.4: MediaProjection fast lane, independent batch learning, delayed reward, automatic icon candidates, automatic human imitation and pause-only overlay. Continuous acceleration, all icon semantics, exact human touch trajectories and real racing performance are not established. Fold7 measurement required.


1.0.4 additions: optional draggable multi-gesture markers, separate marker learning identities, explicit same-slot equipment comparison and guarded game-currency purchases. User may leave markers unconfigured. Real device accuracy and timing are pending.

1.0.5: eliminate broad commerce HUD false positives, bounded modal recovery, dedicated marker screenshot path with explicit error/cancel states.
