# SystemUI islands and media

Part of the [feature reference](../features.md). Search by feature or class name and read only the matching section.

## Island ownership and geometry

- Assembly lives in `IslandHookPlan`; `IslandRuntime` builds per-generation coordinators; `IslandSessionState` holds the session registry and publishes typed `*Actions` capabilities. Coordinators never import the composition root or each other. The hook plan stays uninstalled until an island switch is on.
- `IslandSessionState.readOnlyGate` reuses one snapshot of orientation, slot readiness and phone eligibility per owner for read-only coordinate callbacks. Never open it around code that changes slots, handlers or windows.
- The scheduling session (row admission, settle, frame relayout, full templates) runs only for three islands / landscape full / landscape more. Placeholder removal is a stateless per-view rewrite in `CompactCoordinator`, keyed by the content view, so expand, hide and exit animations keep the width they started with.
- A full template leaving the row keeps its lease until the matching `DynamicIslandAnimationDelegate` FINISH/CANCEL (or a timeout); promotion to BIG or EXPANDED releases it at once.
- **App close width**: the host hands WM the BIG rect at `request_close_position` and re-measures at `close_app_start`; another module (HyperLyrics) changing the width in between shrinks the content. `AppCloseWidthBinder` pins the stored geometry the close rect came from until `updateViewStateWhenCloseEnd` (1.5 s timeout). Keep the helper result hook at default priority: outside HyperLyrics' width hook it defeats that module's content barrier.
- Module budgets cap each template at the host `maxWidth` (the host measures with `AT_MOST(screen/2)` and lyric templates fill it). With Duo on, SystemUI's 8 dp charging allowance is removed, since the bolt is inside the Duo icon.
- **Native recovery**: keyless views never enter the scheduler, but keyless BIG/SMALL pointers must not lock out recovery. `SettlementCoordinator.reconcileNative` reads the living content registry, slots and queue, releases keyless pointers and lets native `handleFillInState` repair the slot. It never flushes the host list itself. `CallbackContext.withNativeSession` carries the owner across the whole native event, including AppStateHandler, which is not one of the five slot handlers.
- `NativeIslandDiscovery` resolves the ordinary admission path by its log anchor and type relations; it must not confuse the identically shaped tiny-screen path.
- All measurements go through `IslandSessionState.measure` (content identity, task key and both real areas required). `calculateBigIslandWidth` is destructive on an unbound view (`removeByError` clears it). Never measure the queue's Empty marker.
- Restoration revokes module frames, leases and projections, then one native addState/stop batch publishes after the new layout with row scheduling off. Width alone cannot restore the root alpha, clip or translation that configuration transitions change; never patch with `alpha=1`.
- Diagnostics: DUMP includes raw slots, the living registry and queue; traces are bounded to 60 s / 500 events; per-frame properties need `trace_frames=true`.

## Island timer font and camera padding

A media/camera lease zeroes the camera-side padding, but `IslandTemplateFactory.updateLeftWidth/updateRightWidth` still pass a width reduced by it, so a before-hook adds it back; otherwise a narrowed timer overflows and `IslandSameWidthDigitViewHolder` applies its fixed 0.79 digit scale. `IslandTimeFontHooker` swaps the font at `setFixedFont` inside the holder's width pass; a change outside that pass re-runs `updateWidth(budget)` and `calculateBigIslandWidth()`. `IslandFixedWidthDigitViewHolder` sizes from `island_fixed_width`, so the font cannot shrink it.

## Island pull-down stretch

`IslandPullDownHooker` derives each frame from `FakeViewTrackingParams` alone (outline height and alpha): the expanded view's children scale from the top (cap 1.6) and blur through `setMiSelfBlurCompat`. `pull_down_action_offset_y` (consumed only by the media binder) is published as 0 while on. Transforms are restored at the rest frame, tracking reset, detach, hide, disable and hot reload.

## Island Lottie resume

The `AnimEventBridge` listener resumes paused Lottie scenes only while `lottiePausedByAnim` is set, and a second transition starting before the first finishes clears it without resuming, so a timer icon holds frame 0. An after-hook on `onAnimTrulyStarted` sets the flag again while paused keys remain. Stateless.

## Island flashlight panel

`IslandFlashlightHooker` (plugin session) plus `FlashlightIslandRetentionHooker` and `FlashlightPageExitHooker`.

- The flashlight entry (`miui.systemui.plugin`, `flashlight_channel`, business `miui_flashlight`) gets `FlashlightIslandPanel` as its expanded `view` and a non-interactive copy as `fakeView`. The panel inflates the plugin's own `mi_flashlight_layout`, scaled into a 200×320 dp card above a 26 dp strip for the pull handle. Any missing resource rejects the feature for the generation.
- The real panel runs the plugin's OpenGL `FlashlightRender` on a `GLTextureView`; the fake copy uses the static layers because `MglContext` is a per-process singleton that each new surface resets. The GL contract is checked and `libmglnative` loaded on main; the render thread has no exception guard, so each thread gets an uncaught handler that falls back to static layers instead of crashing SystemUI.
- `updateExpandedView` removes and re-adds the expanded view on every update, destroying the surface. The last frame is read back (half size, one reused bitmap, 150 ms dedupe) and shown until the new surface draws its first frame.
- The host stretches expanded content to `expandedViewMaxWidth`, so `updateExpandedSize` gets the panel's own size; `miui.focus.isPromoted` is the only flag that lets the height pass `expanded_island_height_dp`. Restore writes host values back.
- Touch: `DynamicIslandWindowView.dispatchTouchEvent` feeds every event to the window's gestures first, so a before-hook takes a gesture whose down lands on the flashlight body and dispatches it to the panel. Beam and handle strip stay with the island. Slider rules follow `MiFlashlightController`; the switch Lottie is inflated as a plain `View` because Lottie's async loader throws on main when it fails.
- Brightness uses the native channel (`Settings.Global mi_flashlight_strength` + `ACTION_OPERATE_FLASHLIGHT`), lighting at the saved logical level and ignoring torch echoes for 800 ms (switching on passes through the default level, and following it flashed the beam).
- Retention rewrites switch-on shows and resends to `op 3` while the panel is held (the repost ~0.5 s later re-added the panel mid-drag), and an off close becomes status-only until the panel has been hidden 450 ms.
- Full-screen page (`MiFlashlightActivity`, process `miui.systemui.plugin:flashlight`, needs the `miui.systemui.plugin` scope): back sends `ExitApp`, which restores only `EnterApp` islands, so an after-hook on `exitApp` calls `exitMiniWindow`. `FlashlightPageExitHooker` flies the lit page into the island over 380 ms and asks SystemUI for the island bounds through the ordered broadcast `com.takekazex.hypertweak.action.FLASHLIGHT_PAGE_EXIT` (sender needs `STATUS_BAR_SERVICE`). During that restore `resolveFromMiniWindow` is replaced with `HiddenToBigIsland` so the pill grows from the cutout instead of morphing from the 200×320 box; the native `exitApp` is skipped for 3 s after.
- `miui.systemui.plugin` also loads inside SystemUI, so force-stopping it kills SystemUI: `RestartScopeSelection.SHARED_WITH_SYSTEM_UI` keeps it out of restart paths.

## Control Center island hide

The host's combined `tempHidden` can stay false when only Control Center changes, so `ControlCenterSuperIslandHooker` forces `isTempHiddenExt`, dispatches `onIslandTempHide`, and first calls `setTempHiddenChange(TRUE)` like the native collector. Without that mark a restore resolves as `BigIslandChanged` and holders stay paused (Lottie, HyperSpectrum).

## HyperOS media carousel

- `media_card_carousel_style`: 0 system single card, 1 AOSP, 2 HyperOS pager (unset reads the old `media_card_swipe`). In the unlocked shade the HyperOS style yields to the stock row when sessions come from one app and profile with none filtered.
- The pager builds one native `miui_media_session` view, binder, seek model and scope per MIUI-sorted candidate, so materials follow the host. It syncs each header's `ExpandableView.actualHeight`, or hit testing misses the controls.
- Long press opens a copy in a full-screen sub-panel with a dedicated `ModalWindowManager` from the host factory (the stock row modal requires a NotificationEntry). The source page goes invisible without changing size. Hide app filters in memory until leaving the style or restarting SystemUI.
- AOSP style hosts SystemUI's Compose `Media` carousel in the header; the bridge releases only entries it published, and the MIUI player stays until the Compose view measures a nonzero area.

## Media card on the full-screen AOD

`media_card_aod_mode`: 0 host (collapsed), 1 expanded with minute progress, 2 expanded with continuous progress. `MediaCardAodHooker` is installed only for 1 and 2.

- The host collapses in two places that must agree: `MiuiMediaViewControllerImpl.onFullAodStateChanged(true)` (card height, seek bar, times) and `MiuiMediaHeaderView.setAnimateHeight` from `KeyguardPanelViewController.linkageViewAnim$default` (stack row; that caller is deoptimized).
- Cards observe `MiuiMediaSeekBarProgressOwner` only while awake. The hooker holds that registration itself, records what the host wants meanwhile, and hands it back on exit; a detached card is always let go. Attached cards, carousel pages included, come from `NotifiFullAodController.mListeners`.
- Drawing in a suspended doze display needs a draw wake lock. Minute mode takes one per `TIME_TICK` and media change; continuous mode renews it on each progress emission, so it lapses when playback pauses, and stops while the display is off.

## Independent media Super Islands

`media_super_island_multi_session` takes over when at least two cards play. Each card gets its own holders, binder, seek model and scope, keyed by a session-owned task key; the media instance ID dedupes stale aliases. The native controller's single-task add/remove is held during takeover, its template builder runs with plugin lookup suspended, and the plugin's single pending media-view reuse is skipped for these keys so a new card cannot take another's animation view. Disable and hot reload retire the cards and resume the native publisher; recovery reads the living Dagger component and media list.
