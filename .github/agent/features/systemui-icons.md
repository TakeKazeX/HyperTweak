# SystemUI status-bar icons

Part of the [feature reference](../features.md). Search by feature or class name and read only the matching section.

## Layers

Status-bar icons are layered: settings → shared host hooks → state hubs → pure plan → mask applier and renderers → handover. `SystemUiSettingsHost` owns icon/AOD/header/notification live-setting effects; process generations and DEX sessions belong to `HookEntry` collaborators.

- **Settings**: `IconConfigDecoder` is the single decoder for hooks, UI, preview and debug (`Preferences.iconConfig()` at runtime). Retired keys are read only through `IconConfigMigration` (an explicitly stored current key wins) and never written; the object is deleted after `LAST_MIGRATING_VERSION` (1.9.4), enforced by `IconConfigMigrationTest`. Slot modes come from `SlotsIconConfig.slotModes`, never a raw read. `IconConfigReload.domains` diffs two configs per section to choose live refresh, scoped reload or the full transaction; signal-style changes refresh the renderer and never retire Wi-Fi, battery or shared adapters.
- **Shared host hooks**: renderers never hook icon host methods directly; they `observe` through `IconHostHooks` (one hook per executable, fan-out by `hostCallbackOrder`). A renderer reload closes only its subscriptions, so host hook order cannot change. Panel targets resolve on the worker; the host stays native until publication.
- **State hubs** (`MobileSignalHub`, `NetworkHub`, `PanelHub`): one producer each, outlive consumer generations, replay the current value on subscribe. Consumers read the hub and never keep a pushed copy. Publishing goes through `IconMainThread` and never blocks a host thread. Hot reload rebinds Wi-Fi at `HostRecoveryPhase.SOURCES`; until then Duo stays native. `PanelHub.prepare(next)` hands `beforeMotion` subscribers the pending state; no feature hooks the panel callbacks itself.
- **Plan**: `presentation/icon/IconLayoutPlan` is pure. Renderers submit `Claim`s; user hiding wins, then ready claims by priority, and a whole-`MobileRow` claim covers its bars and type label. Preview and `SlotClaimRegistry` call the same function.
- **Ports**: renderers (`StackedRenderer`, `DuoRenderer`, `CarrierRenderer`, `LeftRenderer`) never reference one another; cross-feature calls go through `IconHostPorts`, wired in `bootstrap/SystemUiIconPorts.kt` and enforced by `check_architecture.py` (AOD's use of the Duo view factory is the one declared collaboration). Remaining coupling: Duo calls `SlotMaskApplier.setDuoMask`, stacked calls `stackedReady`, and some handover code writes `View.alpha` directly.
- **Notification count**: a generation that used the override passes a Boolean to its replacement so disabling replays the native limit once.

## Mask applier and native rows

- `SlotMaskApplier` is the only writer of container `ignoredSlots` and native network child visibility. Masks are resolved separately for main, keyguard, collapsed and expanded control-center containers; a shared mobile VM visibility flow never carries a surface-specific mask.
- OS4 container measure/layout admits rows through `ModernStatusBarView.isIconVisible()`, independent of `View.visibility`. The applier overrides that predicate for whole-row masks and deoptimizes the container callers, so hidden SIMs reserve no width.
- The host icon-list factory reserves an empty stacked slot in every signal style; publishing or removing its holder leaves catalog indices and other views intact.
- **Type label ↔ Wi-Fi**: one slot, held by the network carrying traffic. The host shows the type-only label only while Wi-Fi is not default, but shows the glyph for any connected Wi-Fi (about 200 ms during a switch, indefinitely for a Wi-Fi without internet). `wifiYieldsToType` answers `isIconVisible() = false` for the glyph while its container shows the label, so the leaving icon fades in place and the row never widens. The container restores alpha 1 on every layout after the fade, even at visible state 2, so the applier also holds the yielded glyph at `transitionAlpha` 0. Skipped when `icon_tuner_cellular_type_keep_on_wifi` is on or the `wifi` slot is masked.
- **Custom type text**: `CellularTypeIconHooker` rewrites `OperatorConfig.mobileTypeName`, the 15-entry table indexed by `miuiDataType`. `CellularTypeNames` owns the stored form: one comma-free value overrides every type; exactly 15 comma entries are per-index (empty keeps host text); anything else, or a host table that is not 15 strings, leaves the host alone. Stacked labels and carrier rows read it back through `getShowName`.
- **Native type margins** (`icon_cellular_type_margin_{start,end}_dp`) are layout margins of `mobile_type_single` inside `MobileSignalAnimatorContainer`, applied after `MiuiMobileIconBinder.bind`, which never writes them.

## Stacked signal

- Stacked mode draws bars only and forces the native standalone type label on. `icon_stacked_type_label_style` 1 (Capsule artwork, home only) instead claims whole `MobileRow`s and `StackedTypeLabels` draws each SIM's `getShowName` at its own row; labels appear only while the host shows the data SIM's label (`typeSingleVisible`), so the Wi-Fi/disconnect gates and "hide type" still apply.
- Artwork families (`SignalArtworkStyle`: HyperOS / iOS / HarmonyOS = HYPEROS3 / IOS27 / CAPSULE) are generated by `SignalBarArtwork` from per-family geometry; no bundled assets. HyperOS and iOS reproduce measured artwork kept as goldens (`SignalArtworkGeometryTest`). iOS is scaled per layout so its ink spans HyperOS's rows. HyperOS keeps its three-cubic corner so single bars keep the `MCCCHCCCVCCCHCCCVZ` topology `DuoSignalBars` requires. Every family uses HyperOS's 1.771-unit gap plus `icon_stacked_bar_gap_dp`.
- The stacked bitmap key includes the artwork instance, so an artwork-only change republishes at unchanged levels. `SignalArtworkRenderer` draws paths directly; weight is a round-join stroke in the fill layer.
- `icon_stacked_size_percent` (60..130) scales the holder bitmap. IconManager pins holders to `status_bar_icon_height`, so `StackedHolderLayout` hooks `StatusBarIconView.onMeasure` to report the enlarged height.
- `icon_stacked_margin_{start,end}_dp` are not padding: `MiuiStatusIconContainer` adds padding on top of a width that already includes it, doubling the gap. The holder measures `intrinsic + start + end` with zero padding and draws through a whole-pixel `ScaleType.MATRIX` translate, re-asserted after the host's `set()` restores `FIT_CENTER`. `icon_stacked_vertical_offset_dp` (-4..4 dp) applies whole-pixel `translationY` on top of the host's value so `StatusBarIconView`'s `cropToPadding=true` never clips it and `MiuiStatusIconContainer` keeps the native vertical centring. Retire restores padding, scale type and `translationY`.
- Panel handover with labels: `PublishedSignalPicture.barsSpan` narrows the source to the bars, each label travels to its carrier row's type label through `IconHostPorts.stackedTypeLabel` (a live `CroppedSource`). A label with no visible target is faded and blurred by `LabelFadeLayer` over the first 55 % of the drag; Duo's stacked target is unavailable while labeled.

## Per-SIM display scope

`SimVisibilityPolicy` resolves slot and non-default rules (strongest mode wins). Status-bar-only applies to status/keyguard icons; all applies to control-center icons and labels too. A shared stacked holder has one artwork, so status-bar-only suppresses only its expanded control-center slot and releases native rows there; expanded-only SIMs never enter carrier handover through retained geometry. Compact carrier rows resolve row hiding and count in `CarrierBlockPolicy`; hidden rows leave geometry and badge width. Legacy SIM booleans are read only for migration.

## Duo

- **Scene**: one 47 pt coordinate system (`DuoScene`, `DuoDrawable.VIEWPORT`) with iPhone Duo measurements; no Apple artwork or font data is bundled. Digits and type letters are paths in the system MiSans Rounded family (wght 700 status bar, 560 elsewhere). Full charge hides the bolt only when digits show; `mCharging` includes plugged FULL. Only AOD centre battery uses the host drawable. Verify detached frames with `app/src/test/android/duo/run_render_probe.py`, including the 72/100 power matrix.
- **Keyguard**: `AodKeyguardPolicy` decides from `MiuiFullAodManager.isDozing` (`mToLockScreen` alone is not a dozing flag). Lit or unknown phases keep the native battery row unless the ordinary Duo switch is on; AOD options apply only in AOD phases.
- **Expanded signal**: `icon_duo_expanded_signal_style` (0 native, 1 stacked) admits the Duo stacked destination only on `CONTROL_CENTER_EXPANDED` and never starts a stacked motion from HOME. Carrier claims keep priority.
- **Centre artwork**: the selected `SignalArtworkStyle` applies; hand-over targets onto native carrier signal stay HyperOS. A single SIM shows centre bars and four dots on Wi-Fi; `icon_duo_cellular_dots` / `icon_duo_dual_dots` pick dots for two SIMs. A hidden connected Wi-Fi turns into cellular content when a SIM stays visible. `DuoSignalArtwork` keeps both one-row and two-row contour families: Wi-Fi and the dual ring request them alternately in one pre-draw, and a last-key cache rebuilt contours on main every frame.
- **`mBattery` swap**: `MiuiStatusBatteryContainer` reserves space from `mBattery`'s width. Duo swaps `mBattery` often from the container's own `onLayout`, where a plain `requestLayout()` is cleared, so `requestBatteryLayout` posts it; otherwise the lockscreen right cluster stays laid out under Duo after screen-on.
- **Full-AOD native row** (`DuoAodController`): without AOD Duo the keyguard `MiuiBatteryMeterView` stays native and Folme owns child visibility and alpha. The module touches children only while `mToAod` and style 3 hold, only sets GONE on what AOD options turned off (recorded in `FullAodNativeState`), and returns those through `updateChargeAndText()`. It never forces VISIBLE, writes alpha or replays a snapshot. With the Duo switch off and AOD options at default the row is never owned, and network/airplane slots are masked in this mode only when the lit row is Duo: lifting a mask on wake makes the host replay each icon's APPEAR animation. With `mStoreRealStyle` 3 an animated wake never resets `mToAod`, so that field must not hold the row.
- **Hot-reload handover**: rebuilding Duo showed the native row for 2–3 s, so the retiring generation freezes eligible rows (`DuoRenderer.freezeForHandoff`; active, HOME/COLLAPSED_PROXY or lit KEYGUARD, out of AOD and airplane) and the replacement adopts them in one frame. Records cross generations as platform-typed `HashMap`s keyed by `DuoHotReloadHandoff` constants and exist only in saved state, so only a real hot reload freezes. Root prepare order is not stable, so both `SlotMaskApplier.onPrepareHotReload` and Duo call the freeze (`handoffFrozen` caches it). The retiring side's `FALLBACK_MS` runnable restores anything never claimed, with direct reflection so any generation can run it.

## Per-frame work

- Duo and carrier pre-draw and `PanelHub` progress listeners run every control-center frame. Duo's listener sits on the shared shade-window observer, so it reconciles only while `binding.parent.isShown`. A shown row is event-driven; `needsFrameReconcile` compares host values without callbacks in `FrameInputs`. A new `reconcile` input with no callback must join that check. `DuoPanelHandover.updatePanelBinding` stays ungated because `DuoPanelArrival` must see hidden frames.
- `View#setVisibility` / `setAlpha` are framework-hooked, so per-frame writes compare first. Keep unchanged paths allocation-free: compare lists in place, memoize derived text, reuse found views while attached, cache negative lookups only when the class structurally lacks the member.
- A property with two per-frame writers needs one owner (the collapsed proxy's Wi-Fi glyph comes from `borrowsWifi` while the panel moves it).
- Measure with `simpleperf -e instructions` after warm-up. After many hot reloads, check the interpreted share first: a host that keeps retired generations fills the JIT cache.

## Handover

- `HandoverCoordinator` (main thread) holds endpoint providers, single-borrower leases and `HandoverPresence`. A provider's retirement releases its borrows.
- `StackedPanelMotion` releases layers, leases and owned alpha on missing host references, rejected frames, cancellation and root detach. Submitted frames keep native copies visible until the first overlay draw succeeds.
- `WifiPipelineAdapter` keeps per-VM activity/direction `LiveFlowGate`s because living binders retain their wrapped flows: retirement passes native values through, install re-arms the same gates before any emission.
- **Left icons**: HyperOS draws the home bar in two windows (`StatusBar` and `StatusBar1`), each with its own left container. `LeftHandoverController` takes artwork from the first qualifying row and applies the source alpha to the same slot in every other row. `LeftPanelMotion` is ready only after the overlay window commits a visible frame, because the two windows commit independently.
- **Control-center header alpha**: `ConstraintSet.applyTo` in `updateConstraint` writes alpha 1 to every header child, so `ControlCenterPrivacyHooker.refreshConstraint` restores the children's alphas around its calls; otherwise a reload left the hidden header opaque.

## Lockscreen left icons and airplane

- `keyguard_left_frame` shows one of carrier, clock and alarm; left icons follow the clock/alarm anchors and would draw over a visible carrier. `LeftKeyguardCarrierSwap` crossfades carrier and container through `transitionAlpha` only (Folme owns carrier `alpha`, the handover owns container `alpha`). A carrier counts as shown only while a descendant TextView is visible with text.
- `icon_left_keyguard_carrier` 1 keeps the carrier 1.5 s after `ACTION_SCREEN_ON`; screen-off only arms it and the carrier takes over once the bar is hidden, so neither side flashes. A tap flips the view until screen-off.
- The lockscreen airplane glyph lives in exactly one place: the label, the left clone, Duo's lit ring (`IconHostPorts.duo.keyguardAirplane`; Duo wins over left placement), or the native slot. The others yield (span opacity, `DuoIconView.airplaneYielded`, a `RendererId.AIRPLANE` mask). Moves run a critically damped `AirplaneFlightSpring` on the straight endpoint line; reversal keeps position and velocity.
- The screen-on intro acquires the host Handler lazily; eager access creates a singleton initialization cycle.

## Carrier airplane label

- `AirplaneLabelHooker` observes `onCarrierTextChanged`, the only writer of row text. The airplane row is the one whose text equals `lock_screen_carrier_airplane_mode_on` (with VoWiFi the host shows carrier names and the feature stays inactive). Glyph modes draw an `AirplaneGlyphSpan` inside the TextView, tinted from `paint.color` at draw time.
- While the control-center label draws the glyph, the header container gets a `RendererId.AIRPLANE` claim. `HideCarrierLabelHooker` never hides the airplane row.
- Every drawn glyph is a hand-over endpoint in `AirplaneGlyphTargets` (scoped by producer; weak views). `GlyphMotionLease` gives each glyph one motion writer: Duo preempts the fallback only after the previous owner restores alpha.
- A keyguard label change posts `IconHostPorts.left.visibilityChanged()`: the host delivers carrier text while the window attaches, and a synchronous reconcile there adds views mid-`dispatchAttachedToWindow` (SystemUI crash loop).
- Fake-row copies stay hidden while the panel is open: `updateFakeAlpha` fades the fake row only after the window reports expanded.

## Connection speed

`NetworkSpeedHooker` (`icon_net_speed_*`, defaults install no hooks) needs the system's own switch, `Settings.System` `status_bar_show_network_speed`.

- The host samples total bytes on `mBgHandler` every 4 s and formats on `mHandler`; both are one merged `Handler` class. The module samples Tx/Rx beside it and replaces only the formatting. The speed is the only `Long` the main handler receives, so no message number is matched. Our baseline is valid only while the host's `mLastTime` equals the value seen after our last sample.
- Upload goes into the number `TextView` and download into the unit `TextView`; `updateResources$N` resets both, so rows are restyled after it. The two-row text size (`icon_net_speed_text_size_percent`, 70–130) scales the host's size and offsets, so `style` must only run from that hook; recovery calls `updateResources$N` instead of restyling directly. The two-row weight (`icon_net_speed_weight`, 150–700) is a MiSans `wght` value; 630 is what the host's `mipro-bold` resolves to and leaves its font alone. `updateResources$N` does not clear variation axes, so styling and retirement do. The arrow stroke follows the weight. Arrows are module drawables in host views and are removed on retirement.
- Slow hiding must not change `NetworkSpeedState.visible` for longer than one publish: the host resumes sampling after a hidden status bar only while it is true. `updateVisibility` keeps views the host recreates hidden.
- The shorter interval re-posts the pending background message, only while one is pending and the screen is interactive.

## Privacy indicator

`icon_privacy_indicator_mode` (0 default, 1 control-center only, 2 status-bar only) and `icon_privacy_excluded_apps`; installs no hooks in default mode with no exclusions. Status-bar attribution reads `MiuiPrivacyControllerImpl` prompt info, history and items; empty attribution fails closed. `normal_fake_privacy_container` is set INVISIBLE, never GONE, so the pull-down anchor keeps its bounds. Hot reload passes through natively and replays `updatePrompt` / `updateDotVisibility`.
