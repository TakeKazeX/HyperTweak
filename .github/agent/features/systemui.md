# SystemUI: lock screen, gesture bar, Control Center and volume

Part of the [feature reference](../features.md). Search by feature or class name and read only the matching section. Host facts below were verified on SystemUI 17.03.260226.r (`6c6c1121…`) and the control-center plugin 18.3.2.57.0 (`233eede4…`) unless noted; recheck after an OTA.

## Hide lock-screen date
- `LockscreenDateHooker` hides semantic date labels and `ClassicTextAreaView` lines (native types 11, 100, 103) in a pre-draw pass and restores saved visibility on disable, detach and hot reload.
- `AllInOneHourClock/AllInOneMinuteClock.updateDepthContentVisibility()` is the only writer of `TEXT_AREA` visibility, and its callers can run inside another module's pre-draw after ours (HyperMusicCover), so the after-hook sits on that writer.
- The minute clock lives in `mKeyguardSecondaryClockContainer`, not `KeyguardClockContainer`. Match clocks through the controllers' `mClockView`, never by ancestor lookup.

## Glass material tuner: shade sink
- `hook/rules/systemui/glass/` scales blend/radius resources and `View.setMiGlass` params.
- With MiBlur, the shade has no window blur; `ShadeBlendBlurControllerImpl$BlurProvider.setBlurRatio` writes the radius and, on providers with `enableScale`, shrinks the backdrop (the sink, max 0.075).
- Below about 10 px the blur cross-fades in the unblurred backdrop (AOSP `kMaxCrossFadeRadius`), so the app shows beside its sunk copy. With radius scale < 1, after-hooks on `setBlurRatio` / `updateMaxRadius` keep sinking providers on the stock ramp, capped at `max(tuned max, 10px)`; callers are deoptimized.

## Hide status bar in screenshots
- `ScreenshotHideStatusBarHooker` (`com.miui.screenshot`) adds `StatusBar` to `DisplayCapture.resolveExcludeLayerNames`, the list every non-rear capture passes to `setExcludeOrIncludeLayerNames`; `captureDisplay` is deoptimized.
- Do not hide the bar from SystemUI on `miui.intent.TAKE_SCREENSHOT`: the start and finish broadcasts are ~30 ms apart, so the capture is not ordered after a SystemUI-side hide. The lock-screen bar, `screencap` and third-party capture are not covered.

## Lock-screen PIN scramble
- `LockscreenPinScrambleHooker`, moves via `hook/rules/shared/DigitKeypadShuffle`. `KeyguardPINView.mViews` (6 rows) and `mNumViews` (4 rows) share the digit arrays; `NumPadKey.mDigit` drives input, so moving keys keeps input. Any other shape leaves the view native.
- A new order is drawn before every `startAppearAnimation()` (called on every bouncer show); both matrices are rewritten so the appear animation follows. Keypad order is derived from the digits, so a view left shuffled by an older build is repaired.

## Lock-screen PIN glass keys
- `LockscreenPinGlassKeysHooker` copies the emergency dialer's look (`Glass_Bionic_Medium_Bold_Motion`, press params from `MaterialUtils`). A tagged (`hypertweak:pin_glass_disc`) disc is child 0 of each `NumPadKey`, sized to `min(w, h)`; the host ripple is parked in tag `0x5a71c0de` and restored by any generation.
- Never enlarge the disc: PIN rows are 5.3 dp apart on every phone.
- Press feedback follows the dialer: light, disc and labels (scale 0.9) share `PressSpring`, Folme `spring(1, 0.2)` down and `spring(0.95, 0.35)` up. Scale the children, never the key: the host animates the key itself.
- MiGlass needs a blur container ancestor: `KeyguardSecurityContainer` gets the in-call dialpad's container settings. Without it the element draws nothing.
- Gate: `persist.sys.bionic_material_supported`, Secure `material_style==1`, `background_blur_enable==1`, read when a key is built; changes need a rebuild or toggle.

## Fingerprint on the bouncer
- `BouncerFingerprintHooker` (under-display sensor only, `MiuiConfigs.GXZW_SENSOR`), setting `systemui_lockscreen_bouncer_fingerprint`: 0 native, 1 off, 2 fingerprint page first. The password page in modes 1 and 2 pairs two changes; never ship one alone, because the lowered 8 key sits on the sensor.
- Mode 2 has one state, `passwordChosen`, reset when the bouncer flag drops. The fingerprint page is the same credential view with its keys hidden by `BouncerPageSwitch` (`transitionAlpha` plus INVISIBLE; the host owns `alpha`). `cancel_button` becomes the switch by wrapping its click listener, renewed on every show; the back gesture never uses that button. `HideFingerprintIcon` leaves the icon alone while this page is up.
- Page choice: `startAppearAnimation` opens it, `handleShowBouncerMessage` settles it, `handleFingerprintStateChanged` moves to the password page on lockout or strong auth. That last callback also fires on a match, so it must not consult the listening policy there or the keypad flashes during unlock. A switch calls `updateFingerprintListeningState(2)` and repeats `handleShowBouncerMessage` for the title.
- Listening: `KeyguardUpdateMonitorInjector.shouldListenForFingerprint` answers false while `mPrimaryBouncerIsOrWillBeShowing`, the device is interactive and not going to sleep. The host cancels the session, system_server sends FOD action 102 and `MiuiGxzwManager` removes the icon and touch window; the title drops its fingerprint wording. Leaving the bouncer restarts listening.
- Layout: after `updatePositionForFod()` of `KeyguardPINView`, `KeyguardPatternView` and `KeyguardPasswordView`, the sensor space is zeroed and the emergency row (and PIN row 4) get their non-FOD margins. The host rewrites all of these on each call, so calling it with the feature off is the restore path. PIN keys keep their size.
- PIN row gap: rows 1-3 use the host's flip-device gap (20.7 dp). The host never rewrites these margins, so the native ones are recorded and restored before the host pass. `startAppearAnimation` computes key start offsets from the native gap; `keysAnimStartState` is corrected right after it.

## Gesture bar hiding
- `HideBottomBarHooker` has one decision owner, `GestureBarState` (per-display idle/leaving/hidden/returning, each with a fail-safe deadline).
- Three moments stay separate: the fade plays inside the app ~260 ms into the gesture (`FADE_OUT`); the platform's `sampling=true` restore stops drawing at once (`HIDE_NOW`), because the platform fades its own copy in there and animating flashes; the reveal on `appTransitionFinished` writes host alpha back only for a display not suppressed.
- The launcher's authenticated Overview broadcast is the only source of truth: HYOS runs Recents in the Dart launcher and `ShellController.isOverviewVisible` stays `false`. While `overviewReported` is set the platform query is never consulted (trusting it drew the bar over Recents). The query is only the fallback for a cancelled swipe the launcher never described.
- The Overview bridge needs an application context, so it registers from `onSystemUiContextReady`; package-ready alone left zero registrations.
- Idle auto-hide (`gesture_bar_auto_hide`, `GestureBarIdleController`) never enters `GestureBarState` and never writes `View.alpha` (three host writers already do): it is a draw-time multiplier through `saveLayerAlpha`, guarded against re-entrant `onDraw`. Wake events (bottom-band touch, task changes, keyguard, `appTransitionFinished`, Overview) restart the 1.5 s countdown; it fades only over an app confirmed by a fresh task probe. The touch band comes from a passive `monitorGestureInput` observer that never pilfers; if attaching fails, auto-hide stays disarmed.

## Slider percentages
- `hook/rules/systemui/slider/`: `SliderPercentageHooker` (control-center plugin session) owns policy, `PercentLabels` (one host baseline per view) and `PercentLabelStyle`. `ControlCenterPercentage` and `VolumePanelPercentage` are its components.
- A label is written only after `PercentLabels.capture`, styled only through `PercentLabelStyle`, and typography runs last. Disable, live change and hot reload restore from the single baseline.
- Labels restyle on every drag frame, so style writes are change-only (`TextBaseline.blend`, `setVisibilityIfChanged`), and the host's per-frame `updateSuperVolumeViewColor` is skipped while the popup is on rather than undone.
- With the control center closed there is no living CC owner after hot reload (the seek-bar listener exists only while listening), so both CC controllers render on `setListening(true)`.
- An enlarged outer capsule keeps its bottom edge: an after-hook on `MiuiVolumeDialogMotion.updateSuperVolumeState()` (the only `topMargin` writer) subtracts the extra height.
- Colours live in `presentation/slider/SliderPercentageColors`, shared with the preview. The popup capsule has its own pair because the host collapsed colour is dark grey in both themes.

## Device Center single row
`DeviceCenterSingleRowHooker` swaps the pending device list for its first three entries only while the private `(Z)V` builder runs, so the host's own "more" item takes the fourth slot and its mode logic picks one row. Changing `getMode()` or height alone clips devices. `onResume` rebuilds on every open, which covers controllers from older builds.

## Control Center layout and editor
- `ControlCenterLayoutHooker`; order format, packing and move rules in `settings/contract/ControlCenterLayout.kt`, shared with the preview.
- The host's 4-column `GridLayoutManager.layoutChunk` stretches a row to its tallest item and cannot stack short items beside a tall one, so before-hooks answer layout and scroll for the panel adapters' managers. The adapter order stays the host's, so DiffUtil and the stock tile mover are untouched. Any failure falls back to stock; disable and hot reload `requestLayout()`.
- Editor: two grid tiles keep the host mover (`QSListController.moveElement` only knows added tiles); other moves pin or unpin. Drag reflows suppress `ControlCenterItemAnimator` (interrupted moves leave wrong translations). The order is written once in `onStopDrag`.
- Limitation: add/remove animations fade instead of sliding (no predictive layout).

## Control Center sizes
- `ControlCenterCardResizeHooker`; presets and `CxR` tokens in `settings/contract/ControlCenterSizes.kt`. Presets offer only what host views can draw.
- Horizontal sliders set rotation 0 on the 270°-rotated `VerticalSeekBar`, skip the vertical overscroll stretch, and answer `!vertical` in the slider `GestureHelper.check` so the drag no longer switches pages. Everything is undone before the host `updateSize()` on release.
- Quick switches as cards use module type 4242; `createViewHolder` answers it even while off, because an unanswered type throws. The page reads `sysui_qs_tiles` with root `settings get` (readable only to SDK ≤ 33 targets).
- Live changes call `notifyDataSetChanged()`; `MainPanelAdapter.notifyChanged` diffs identity and rebinds nothing.
- `updateSize` resets dimensions and bottom margin only. Retire horizontal outlines before loader replacement; older loaders can leave nested outlines, so recover the original provider through the SeekBar and reapply rotation and icon gravity.

## Control Center Edit button and security notice
- `MainPanelContentHider` subclasses turn `available(Z)` true into false for `EditButtonController` / `SecurityFooterController`, so `distributePanels` drops them without an empty slot. Hiding the button also removes the only entry to the card editor. The security notice hides every disclosure kind together.
- Live: redistribute through `distributePanels$default` + `handleNotifyChanged$default`; `onStart()` catches up a distributor whose last layout lags.

## Extra Dim tile icon sizing
`ControlCenterExtraDimIconHooker` (key prefix `systemui_control_center_`: `systemui_cc_` routes to `ICONS`). The host sizes every `AnimatedVectorDrawable` to the full tile, assuming MIUI's padded 204 dp assets, so the unpadded AOSP Extra Dim icon is oversized. After-hooks substitute the custom bitmap size only for `reduce_brightness` with `intrinsicWidth < tileSize / 2`, so a padded OTA asset hands back to native sizing.

## Cellular detail 5G switches
- `CellularDetailFiveGHooker` rewrites the `Item[]` in `QSDetailContent$uiHandler$1.handleMessage` (only caller is the framework, so no deopt needed). The page is identified by `getSuffix() == "Cellular"`, not by the callback, which is unset on a fresh open.
- R8 removed `ToggleItem`'s constructor, so rows are `Unsafe`-allocated. Adjacent toggles holding an injected row get outer corners only to form one card.
- The host treats every `ToggleItem` click as Smart dual SIM: injected rows are matched by identity, and a recycled holder's `setChecked` during `onBindViewHolder` is reverted (without that guard rows are not injected).
- Rows show only when the 5G and visibility gates the phone publishes allow it; writes go through `miui.telephony.TelephonyManager.setUserFiveGEnabled`. Nothing touches telephony singletons in `onHook`.

## 5G Quick Settings tile
`ControlCenterFiveGTileHooker` appends `ht_5g` to stock tiles and, inside `MiuiQSFactory.createTile`, swaps `miuiQSTilePlugin` under a lock for a proxy that adds the tile, restoring the field only if unchanged. Retirement marks the tile unavailable and posts `updateTiles` so the host destroys the old generation's tile.

## App volume in the volume dialog
- `hook/rules/systemui/volume/app/`, ported in behavior from AppVolumeBarHook `952ce50` (no code copied). Off while the AOSP volume panel is on.
- Gain path: `AudioManager.setPlayerVolume` → `PlaybackActivityMonitorStubImpl`, which no-ops unless `Settings.Global.sound_assist_key` is 1, skips UID < 10000, and keeps values in memory by package until reboot. Clones share the main app's gain.
- The collapsed dialog's touchable region is its own bounds, so the app strip lives inside `volume_dialog_container` and the entry under the ringer layout, using host resource statics so materials track the host.
- `MiuiVolumeDialogMotion.getShowX()` assumes native columns only; an after-hook subtracts the strip width or auto-expand pushes the native column off screen.
- The MiSound floating entry is suppressed in system_server (`MiSoundVolumeEntryHooker`), so the key is in the `VOLUME` group (SystemUI + android).
- Views carry the `hypertweak.appVolume` tag so a newer generation removes older views.

## Headset noise control in the volume dialog
- `hook/rules/systemui/volume/anc/` (`systemui_volume_headset_anc`, `VOLUME` group across SystemUI + `com.xiaomi.bluetooth` + system_server), attached from `SystemUIPluginHooker`. Off while the AOSP volume panel is on. `HeadsetAncController` picks a backend per active A2DP device: AirPods (`airpodsRepository`, four modes) when `check_feature_support(NoiseControl)` says so, otherwise MiLink's local headset runtime (three modes, slots for unsupported modes are `GONE` and the strip shrinks).
- AirPods backend: calls `content://com.android.bluetooth.ble.app.headsetdata.provider/airpodsRepository` (`check_feature_support` with `NoiseControl`, `get_state` / `send_command` with `air_anc`). `PermissionChecker.d` allowlists `com.android.systemui`, but the `airpodsRepository` branch checks `PermissionChecker.a` (missing SystemUI); `HeadsetAncProviderAllowlistHooker` (`com.xiaomi.bluetooth`) widens only that package match while keeping `PermissionChecker`'s signature check intact. Updates arrive through `ContentObserver` (`notifyForDescendants = true`) and A2DP broadcasts.
- Codes (cross-checked against MiLink `ExtensionKt.getAirpodAncStateToAncState` and `AirPodsHeadsetStrategy.setAncStateBlock`): `"01"` off, `"02"` ANC, `"03"` transparency, `"04"` adaptive. `HeadsetAncProviderAllowlistHooker` tracks explicit Off (`"01"`) selections per device address from our 4-mode bar (cleared on any other mode or non-SystemUI command) so `SpatialAudioBlockerHooker` preserves real Off across asynchronous Bluetooth storage callbacks without affecting MiLink/Settings 3-button cards.
- Icons are verbatim from MiLink (`headset_noise_cancel_off`, `headset_transparent_off`, `headset_anc_off_off`, `headset_anc_adaptive_off`). The expanded OS4 capsule keeps exact `host.buttonHeight` (40dp) with equal 48dp icon slots (four for AirPods, three for MiLink) and a single continuous sliding thumb (`1:1` finger tracking during drag, glide on release). `AncThumbMotion` is the only writer of the thumb's X and advances in pre-draw; `renderState` only names a target, so the state callback that follows every `setMode` cannot cut the glide short. While AirPods commands are queued, provider reads do not replace the optimistic mode. A non-touchable floating mode label lives in the dialog root overlay directly above the active thumb (never occluded by thumb, never changes row height). Supports press-hold / slide-left on the entry button, aligns `mSuperVolumeBg` back above the native column, and extends `computeTimeoutH()` to 8s while open (cancelling dismiss `what=2` mid-drag).
- MiLink backend (`MiLinkHeadsetSession`): binds `com.milink.service/com.miui.headset.runtime.HeadsetLocalService` (`:core`, extra `caller`), the source of MiLink's own headset card. It hides Xiaomi TWS protocols (`IMMAService`/RCSP) and is where OppoPods presents OPPO headsets (it hooks `AncBatteryController.getAncState`/`setAncStateBlock` in that process), so no per-vendor code lives here. MiLink's AIDL classes are not on SystemUI's class path; the wire contract is spoken directly and each binder's interface descriptor is checked first: `IHeadsetLocalService` (`getProfile`=2, `newCaller(caller, IHeadsetClientController, IHeadsetHostListener)`=102, `removeCaller`=103, `startDiscovery`=104, `stopDiscovery`=105), `IProfile.getHeadsetProperty(requestId, caller, hostId, address, deviceId)`=104 (called once per session per headset address after `ActiveHeadsetChange`, matching `HeadSetsDetail`), `IProfile.updateHeadsetMode(requestId, caller, hostId, address, deviceId, mode)`=105 (returns `0` synchronously on coroutine launch), one-way `IHeadsetClientController.onReply(requestId, caller, code)`=2 (logs async status and rolls back optimistic mode updates only on MiLink error codes `< 0` or `>= 201`, leaving `0/1/2` alone because OppoPods returns mode values), one-way `IHeadsetHostListener.onHeadsetHostUpdate(type, HeadsetHost)`=102 / `onHeadsetHostLost`=103. The local host id is `"local_device_id"`; `HeadsetInfo` parcels `address, name, deviceId, powers[], mode, …` from fields, and `DiscoveryImpl.assembleHeadsetInfo` fills `mode` from `ProfileContext.getAncState` → `AncBatteryController.getAncState`. Modes: 0 off, 1 ANC, 2 transparency, -1 unsupported (`support_anc_mode` is not consulted; OppoPods does not answer it).
- Access: the service needs `miui.permission.ACCESS_HEADSET_LOCAL` (signature|privileged, not requested by SystemUI); `HeadsetLocalServiceAccessHooker` (system_server) grants it in the static `ActivityManagerService.checkComponentPermission(String,int,int,int,boolean)` only for the uid owning `com.android.systemui`. MiLink's `RestrictAccessCheck` then passes because MiLink and SystemUI share the platform signature.
- Session lifetime: only callers with discovery on receive host updates, and MiLink stops its shared discovery only when one caller remains, so a registered caller must not linger. For an uncached non-AirPods A2DP headset, `HeadsetAncController` runs one bounded pre-probe (up to 5 s, one attempt per connected address) and closes immediately once a valid mode arrives, so the button is ready before the first volume press. Live sessions open (bind + `newCaller` + `startDiscovery`, local only because `initChannelService` is never called) when `VolumePanelViewController.notifyVisibleChanged(true)` fires, promoting any in-flight pre-probe, and close on `notifyVisibleChanged(false)`, device loss, disable or hot reload (one-way `stopDiscovery` + `removeCaller`, then unbind). `:core` is not running at idle; the bind starts it. The last local headset is kept across sessions and used only while its address matches the active A2DP device. If the entry still becomes available after the dialog is visible, `HeadsetAncPanel` fades/scales it in instead of snapping from `GONE` to `VISIBLE`.
- Layout stacks under the AppVolume entry when visible (`hypertweak.headsetAnc` tag). `MiuiVolumeDialogMotion.getShowX()` subtracts `max(0, ancExtra - appStripWidth)` so the total shift is `max(appStripWidth, ancExtra)` regardless of hook order.

## Instant volume adjustment
`VolumeFirstPressHooker` (system_server) turns `AudioService$VolumeController.suppressAdjustment` true into false for non-mute STREAM_MUSIC; the caller `adjustSuggestedStreamVolume` is deoptimized. Read per call.

## Notification groups
`NotificationGroupHooker` raises the expanded-group limit to the host debug value 500 and the bind cutoff during inflation, and skips `CountLimitCoordinator`'s bind listener (which dismisses entries above the package quota; dismissed entries cannot come back). System-server retention, collapsed counts and Android bundles keep native limits. Live changes rebuild through the shade pipeline's Dagger provider.

## Notification group identity
`NotificationGroupIdentityHooker` (`notification_group_conversation_icon`, default off). HyperOS draws the publisher's icon on every group, ignoring the summary's conversation. Where depends on `status_bar_notification_style`: MIUI (0) uses `NotificationChildrenContainerInjectorImpl.updateIconArea`; native Android (1) has no icon area and uses the framework header (`mGroupHeaderWrapper` / `mMinimizedGroupHeaderWrapper`, filled by `NotificationHeaderViewWrapper.resolveHeaderViews`). The hook replaces it only when the summary and all attached children are conversations with the same shortcut id; mixed groups stay native.
- Result: the group looks like one conversation notification. The group icon is a composed avatar plus publisher badge, and children lose their repeated avatar. Host geometry: a 40dp avatar clipped to a circle by `clipToOutline` in `notification_2025_conversation_icon_container`, and a 16dp badge icon flush with its bottom end corner. HyperOS tints the badge's backing disc transparent (`NotificationConversationTemplateViewWrapperInjectorImpl`), so there is no disc or gap. A child in a group natively hides its badge because the header shows the publisher, so replacing the header icon without a badge would drop the publisher everywhere.
- The header text is left native: `NotificationGroupingUtil` compares each child's app name with it, so renaming the header makes children show the publisher name again.
- `updateMiuiHeader` runs after every summary update and child count change, so it is the only refresh point. Do not hook `NotifImageUtil.applyAppIconAllowCustom`: single notifications, headers and the flip panel share it.
- Child avatars are hidden through frames the host never touches (`conversation_icon_container` INVISIBLE, the one-line preview's icon frame GONE) and shown again in `NotificationChildrenContainer.removeNotification`, because a promoted last child stands alone.
- Disable and hot reload call `updateMiuiHeader(false)` with the hooks inert, plus `resolveHeaderViews` for the framework headers.
- The app name in a single notification's header stays the publisher's: NMS strips `android.substName` from ordinary apps and SystemUI rewrites the text.

## Notification order
`NotificationOrderHooker` (`notification_pinned_apps`, `notification_sink_silent`). Host order: section index, then `MiuiComparator`, then time; the system rank only orders children inside a group.
- Pinned apps: `HighPriorityCoordinator$sectioner$1.isInSection` returns true for them, which places them below heads-up and Focus. Do not widen `HighPriorityNotificationHelper`: it also drives folding and default expansion.
- Silent last: `MiuiComparator` ties inside the Alerting section (bucket 5) are broken by the host's `HighPriorityProvider.isHighPriority(entry, true)`. The host's Silent section stays unused (its predicate is hard-coded false), because entering it also sets `isSilent` (status-bar icons) and restyles rows.
- "Keep notifications from each app together" treats the silent tail as a separate section, through `NotificationOrderHooker.sinks`.
- While the shade is open the host defers moving rows it already shows.

## Default expansion
`NotificationExpandHooker` (`notification_expanded_apps`) turns the `false` that `RowAppearanceCoordinator` passes to `ExpandableNotificationRow.setSystemExpanded` on every list pass into `true` for selected apps. Rewrite the argument on entry: correcting it afterwards would collapse and re-expand the row each pass. `isExpanded` still puts the user's own choice (`mHasUserChangedExpansion`) and hidden content first; bundles have no entry and are skipped.
- Groups: a closed group draws `HybridNotificationView` lines, so child expansion shows only once the group is open. `syncGroup` opens it through `GroupExpansionManagerImpl.setGroupExpanded` without touching the row's user flags, so `mHasUserChangedExpansion && !mUserExpanded` still means "closed by the user".
- Groups open only in an open shade off the keyguard. `getPinnedHeadsUpHeight` of a summary is its children container's height, so a group left open would fill the heads-up. The host's `collapseGroups` on shade close skips groups the user did not open; the hook closes those itself. `collapseAllGroups` runs on sleep and on entering the keyguard's count view.

## Notification header layout
- `NotificationHeaderLayoutController` never edits the clock/date constraints. The host's expansion (`NotificationHeaderExpandController`) assumes start-anchored rows: it scales the clock around its start edge, translates by `statusBarClock.x - bigTime.left`, and relayouts at progress 0.5 (text size) and around 1/6 and 1/3 (weight). Constraint-based centering moved `left` at each of those and made the clock jump.
- After each host `onExpansionChanged`, `render` rewrites the row transforms from absolute host values. `NotificationHeaderPlacement` holds the pure geometry, in terms of text widths at the status-bar and expanded sizes.
- `onSwitchProgressChanged` (shade/control-center handover) writes translations relative to the host's resting place; `renderSwitch` adds ours back. Skip the frames the host skips (`switching` at progress 1).
- Vertical changes stack up from the host's bottom row. Only what does not fit below the status bar becomes extra list padding and clip height, constant during the animation.
- A moved date gives its space back through the carrier's start margin, not padding: the weather hook counts carrier padding as content.
- Alignment, order and size apply in portrait only.

## Status-bar notification icon level
- `notification_icon_filter_mode`: lowest importance that keeps its icon (0 native, 2 hide Min, 3 hide Low and below, 4 High only; legacy 1 reads as 3). HyperOS labels are one step above AOSP's.
- Native HyperOS hides nothing by importance (`RankingCoordinatorInjectorImpl` is a stub, so `isSilent` is always false). The hook rewrites `isSilent` in `toModel` and clears `showLowPriority` in the DEX-resolved predicate only for the status-bar call (`showAmbient` false). Native until the predicate is prepared.

## Banner mini-window handle
- `notification_mini_window` whitelists every app in `canNotificationSlide`; `notification_heads_up_mini_bar_hidden` hides the handle on banners.
- Hiding makes the gate return false for that one `updateMiniWindowBar` call on pinned/disappearing rows outside the modal, so the host takes its own hidden branch, then writes the real result back to `canSlide`. Pull-down still works because touch picks rows by `canSlide`. Tiny screens skip the modal check, so the hook tests `isInModal` itself.

## Recents status bar
- Independent of predictive back. Show masks the launcher's Recents disable bits in system_server; hide fades `PhoneStatusBarView` via `transitionAlpha` in SystemUI (`RecentsStatusBarHooker`). Visual only: never move it back to launcher `SystemChrome.setEnabledSystemUIMode`, which relayouts every app after release.
- Signal: `RecentsTransitionHandler$1.onGestureStateUpdated(int)` (found by probing `$N` for the single Stub subclass; the shell jar has no InnerClasses). 0/15 hide instantly on release; 3/6/12/14 are neutral; 2/7/9/13 (open from Recents) stay hidden until that app's `onSystemBarAttributesChanged` (~20 ms, 800 ms fallback) and then fade in over 560 ms ease-in. `appTransitionFinished` (~620 ms) is too late.
- Safety: a foreign `onSystemBarAttributesChanged` more than 1 s after entry shows the bar.

## Cross-family host surfaces
Families share a few host methods but write disjoint targets. When adding a hook here, check that write targets are disjoint, not whether the hook point is shared.

| Host method(s) | Families | Writes |
| --- | --- | --- |
| `MiuiClock` attach / visibility | icon, notification | icon hides only `normal_control_center_date_view`; notification only its registered header views. |
| `KeyguardStatusBarViewController#onViewAttached` | lockscreen, icon/left | Both only capture; root visibility goes through `ViewVisibilityRouter`. |
| `VolumePanelViewController` init/show/config/material | slider, volume | slider owns native capsules; volume owns its strip and the `getShowX` offset. |
| `KeyguardStateControllerImpl#notifyKeyguardState` | lockscreen, gesturebar | Observe only. |
| `MiuiFullAodManager` constructors | aod, icon/duo | Capture only (declared collaboration). |

Cross-family state goes through ports in `bootstrap/`: lockscreen is the only owner of "keyguard surface showing" (`KeyguardSurfacePolicy`) and feeds `IconHostServices.Keyguard`; AOD draws the Duo view; `ControlCenterCornerHooker` uses `CornerOverridePolicy`. Put new cross-family writes behind the existing routers (`ViewVisibilityRouter`, `ResourceValueRouter`) or on disjoint views.
