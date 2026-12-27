# System framework features

Part of the [feature reference](../features.md). Search by feature or class name and read only the matching section.

## Notification forced grouping

`ForceGroupExemptionHooker` runs in system_server. Notifications → Forced grouping exemptions stores extra publishers in `system_force_group_exempt_apps` (empty by default). On SDK 37, GroupHelper.NotificationSectioner asks NotificationManagerServiceImpl.skipGroup before assigning a section, including when checking sparse app groups. Preserve every native exemption and change a false decision to true for every notification from a selected StatusBarNotification.opPkg. The resolver uses `miui_skipForceGroup` only to identify the host method. Apps need no flag. App group keys remain intact and no new groups are created. SystemUI's ungroup option separately controls presentation.

On selection and hot reload, recover live children through GroupHelper's section-change method on the NMS worker looper under mNotificationLock then mAggregatedNotifications. Only detach records matching both the aggregate membership and override. The host synchronously removes overrides before its empty-summary cancellation runs. Protect unmatched posted and pending children and notify ranking listeners. Clear canceled-summary metadata only for restored groups so apps can repost missing summaries. Android retains no full copy of those summaries. Clearing the selection resumes native policy on future posts.

Run `ForceGroupContractTest` with `FORCE_GROUP_MIUI_SERVICES` pointing to miui-services.jar (SHA-256 `6afaf35a65f057e4fb5cecc19a7449be17749b7b93e3ab44f288076800ee81b3`) and `FORCE_GROUP_SERVICES` pointing to services.jar (`de7af69f05034a9570499cf48024b76aea0512aaedbbc6812e291ee2301fecb1`).

## Clipboard and phrases

- Three default-off switches. `phrase_unlock_limits` controls phrase count and editor length (restores the native 256-character filter on disable, reset and hot reload; open drafts survive). Clipboard retention offers 10–500 entries and 3–90 days; unknown values normalize to the host's 20 and 3.
- Access (provider scope `com.miui.phrase`) admits only the current user's default IME with an unshared UID, and only for query and insert on the local-history URI. Grants are thread-local; partial chunk transfers are tied to caller UID and next index.
- Age and count apply on merge, write-back and query snapshots. A result with no rows stays empty instead of exposing the provider's raw-JSON fallback. Large limits increase latency because native storage rewrites the full JSON.
- With either clipboard switch on, a plain-text item and its HTML twin with matching text and size within 2 s collapse into the formatted record (measured pairs were 904 and 1,063 ms apart).
- The phrase panel's own three-day filter lives in the side-loaded phrase APK, adjusted through the configured keyboard's IME layout loader, so that keyboard must be in scope. Keyboards with private history need their own integration.
- Contract: `PhraseLimitResolverApkTest` with `PHRASE_APK` (MIUIFrequentPhrase 5.7.4, `5e15d459…`).

## SMS verification-code copying

- `SmsCodeHooker` (`com.android.mms`, `sms_auto_copy_code`). `SmsCodeResolver` follows the native copy action's text operand back to the OTP getter, then proves the message-ID getter and the SMS_DELIVER Handler caller; callers are deoptimized. A thread-local delivery scope excludes UI reclassification, notification updates, cloud SMS, RCS and Message Flow. The module consumes the host's recognition result and inherits its limits.
- `SmsCopyQueue` dedupes up to 128 IDs and orders by admission; only nonempty OTPs qualify. On keyguard only the newest code waits, at most two minutes, re-evaluated on USER_PRESENT. A newer clipboard timestamp suppresses delayed publication (best effort: vendor builds may hide it). No clipboard text is read.
- Publication writes ClipData with the native `mms_is_ververification_code` marker and `EXTRA_IS_SENSITIVE`; it never sends the native copy PendingIntent, which also marks messages read. No body, sender or OTP is logged.
- Hot reload carries IDs and an unexpired pending code as JDK values in saved state, never preferences or files.
- Tests: `SmsCopyQueueTest`; `SmsCodeResolverApkTest` with `SMS_APK`.

## Force allow freeform

On HyperOS 4.0.6.0 the Recents eligibility query and the window-mode change are separate checks. Call-scoped overrides make `Task.isResizeable()` (in `findTaskToMoveToFront`, explicit freeform launch) and `TaskDisplayArea.isValidWindowingMode` (mode 5 with a task, including mini freeform) accept non-resizable tasks, while display support and minimum sizes still apply. No task metadata is rewritten. Check with a non-resizable task such as System Updater.

## Force allow split screen

`ForceSplitScreenHooker` (system_server, `system.freeform` group) gives split-specific task and ActivityRecord checks a call-scoped non-resizable allowance; the resize denylist and minimum sizes still apply. SoSc reads both split and multi-window fields, so passing tasks advertise both. Organizer reparents and Recents moves get the generic allowance only for a verified SoSc stage destination. Live changes ask the organizer to republish task info. Layout compatibility is app-specific.

## Force screenshot and screen recording

- `ForceScreenshotHooker` (system_server, `system_force_screenshot`) resolves ScreenCapture from `nativeCaptureLayers` and the secure-content field by controlled constructor probes. `nativeCaptureDisplay` is overridden while on; `nativeCaptureLayers` only inside WMS `captureDisplay`, so task snapshots keep native policy. The vendor `notAllowCaptureDisplay` override is scoped to that call. Request fields are restored in `finally`.
- `ForceScreenshotExtrasHooker` (`WHEN_ENABLED`, optional, HyperCeiler parity) returns false from the decoded `WindowState.isSecureLocked` outside Surface creation; the single `SurfaceControl.Builder` caller marks its thread, so the hook never walks the stack. It also hides capture observers and marks virtual displays secure for non-app/MediaProjection calls. A missing symbol fails only the extension.
- `ForceScreenshotSurfaceRecovery` repairs Surface security left by older generations. SKIP_SCREENSHOT and DRM content are out of scope.

## Package manager core patches

- `PackageManagerHooker` (system_server). `KEY_SHARED_UID` changes only error −8 from `verifySignatures` for ordinary application shared groups (factory packages excluded). The nested `KEY_SYSTEM_SHARED_UID` admits −7/−8 for system/privileged shared groups and scopes the capability override to the exact signer pair of that prepare call. Permission-signature comparisons stay native except same-package redeclaration in a matching system shared identity. Reconciliation is deoptimized. Classification: `SharedUidInstallPolicy`.
- Installed shared-UID membership is persistent PMS state; disabling does not undo it (the UI says so and labels the option extremely dangerous).
- The system child needs a WindowDialog confirmation, is cleared when the parent is disabled or reset, and a stale true child under a false parent is cleared on load.

## Native photo/file pickers

`NativePhotoPickerHooker` filters Hyper candidates only for implicit media picker queries; `NativeFilePickerHooker` bypasses the vendor OPEN_DOCUMENT rewrite and routes Hyper's Browse through OPEN_DOCUMENT. Missing keys inherit `KEY_NATIVE_PICKER`; explicit false wins. File also needs `com.android.photopicker` scope. Open pickers must be reopened. Research: `docs/framework/PICKER_REROUTE_RESEARCH_20261024.md`.

## Share menu and Open with editors

- Both menus live in `com.android.intentresolver`: `ChooserActivity` (`:chooser`) and `ResolverActivity` (main). `SharePanelHooker` owns show-all-channels; `ShareMenuEditorHooker` owns the editors (`intentresolver.share_panel` group).
- `ShareMenuLists` stores flattened `ComponentName`s per activity (WeChat's 朋友 and 朋友圈 are separate). Hide answers `isComponentFiltered` in both list controllers; their only caller `filterIneligibleActivities` is deoptimized.
- Share pins reorder after `onPostExecute`'s fixed-slot pass (Notes, Mirror, assistant, Xiaomi Share), then `notifyDataSetChangedSafely()`. Open-with pins reorder `mDisplayList` before `onListRebuilt`.
- The China-build recommendation card never hides once shown, so with the switch on every candidate is set aside before `onListRebuilt` and reinserted after.
- Not covered: the special top rows and caller `EXTRA_INITIAL_INTENTS`. Changes apply when a menu next opens. Contract: `ShareMenuEditorHostContractTest` (`SHARE_PANEL_APK`).

## Motion Cues and floating window gestures

Xiaomi puts the Motion Cues `TYPE_VOLUME_OVERLAY` in both tap-excluded lists and merges its frame into both gesture regions. `MotionCuesFreeformHooker` finds the overlay by following its allocation into `addView` and makes it report an empty touchable region, so WMS computes regions from everything else. Disable requests another traversal to restore default insets. Check the regions `MiuiFreeformModeController` receives, then captions, resize and rotation with dots visible.

## MiLink: relay all apps and clipboard region

- Ported and narrowed from HyperCeiler `UnlockSendApp` / `DisablePcManagerClipboardRegionCheck`. Research: `docs/apps/MILINK_SEND_APP_AND_CLIPBOARD_REGION_UPSTREAM_20261124.md`. Contract: `MiLinkSendAppContractTest` (`MILINK_APK`, `MIRROR_APK`).
- Relay: the real gate is Mirror's own "all apps" static flag, found as the guard of the `isSupportSubScreen… all app support` logs. The hooker sets the field (not the inlinable getter) and on disable re-runs the host initializer so it restores its value. MiLink's local sub-screen allow list answers true except for empty names, the launcher and MiLink itself.
- Not ported on purpose: SDK and peer capability getters (already true with Mirror's switch on, or peer-side). Mirror hard-codes phone targets off.
- Clipboard: `UniversalClipDataReceiver.processMessageData` drops non-PC peers of another region; the hook answers true for the static check before the "not same region" log.

## MiPlay cast fit

- `MiPlayCastFitHooker` (`com.milink.service` main process), `milink_cast_fit_screen`. MiPlay draws a virtual display sized like the phone into a TV-sized stream. `BlackCheck` treats dark sides as bars and `STextureRender` then zooms to fill; `BlackEdgeSmoother` keeps the last crop after three failed detections.
- Mirroring, landscape: the raw detection is right (Hills on 2608x1200: 237/237 with a bare 16:9 video, 205/177 with controls shown); only `BlackEdgeSmoother` is wrong. Its hook zooms after two empty checks in a row and zooms out on the first check that finds content. The host samples every 90 frames or 5 s, so controls can stay cut for that long.
- Mirroring, portrait: the fill argument of `getScale` is forced, because the display's sides are empty.
- App cast (`mMirrorMode == 1`): the app's task lives on the virtual display. The hooker resizes it to the stream size and sets the scale to 1 on the render thread, because `drawFrame(true)` never recomputes it. Mode 0, disable and hot reload restore the source size. Set the `SurfaceTexture` default buffer size before `VirtualDisplay.resize`: `ContentRecorder` reads it during the resize to place mirrored content. Density is kept: most players do not declare `density` in `configChanges`.
- The host drops a mode that arrives before the encoder exists; the hooker replays it after `EGLRender.start()`.
- Not covered: LeLink, Miracast and wired casts, and streams above the negotiated size.

## Flip outer screen: all apps

- `FlipHomeAllAppsHooker` (FlipHome) and `FlipInterceptHooker` (system_server), `flip_outer_screen_all_apps`. Shown only when `util/device/FlipDevice` finds the outer launcher. Contract: `FlipHomeAllAppsContractTest` (`FLIPHOME_APK`).
- FlipHome offers only apps in the continuity allow list; the hooker adds the checked packages to the package set before the filter, and the first loader call after a switch change runs the full `loadAllInstallApps` refresh (otherwise stale entries survive a disable). FlipHome's own block sets stay native.
- system_server's `isInterceptListUnCheckFold` intercepts by default when `isDialogContinuityEnabled()`; the hooker flips only that default inside the decision call (caller deoptimized). Its class lives in a jar `MiuiStubRegistry.loadJar` adds during service collection, so at cold boot installation waits for that `loadJar` to return.

## AirPods spatial audio and adaptive ANC

- Neither MiLink nor Settings Bluetooth plugin ships a 4-button ANC layout with Adaptive; both are fixed 3-button cards.
- `SpatialAudioBlockerHooker` (`com.xiaomi.bluetooth`) loads known class names first and falls back to DexKit only for names that do not load. The fallback contract `bluetooth.spatial_audio.targets` caches empty results per APK hash; a failing query caches nothing, so it retries next start. Installs through `prepareCachedDexTargets`. `AirLocalStorage` methods are static on OS4, so the `airCore`/`storage` callbacks pass `param.thisObjectOrNull`.
- `SpatialAudioBlockerHooker` (`com.milink.service`) resolves both spatial-audio cards (`milink.spatial_audio.cards`) by unique log markers (`updateMiAudioEffectStatus: `, `updateAudioEffect: `) plus `HeadSetsDetail` constructor/field and single public `void(boolean)` / `void(int)` method shape, and hides non-owner `View` fields structurally.
- Adaptive ANC in MiLink (`milink.adaptive_anc.card`) resolves the ANC card by `"updateMode: "` + `(HeadSetsDetail)` constructor and the single static `boolean(String)` `vidPid` predicate called inside that constructor. For AirPods (`type` 5/6) with the switch on, the predicate returns `true`, activating MiLink's native 3-button Adaptive item (mode `3`, `headset_adaptive_selector`, `circulate_headset_control_anc_adaptive`), which `AirPodsHeadsetStrategy` already maps `3 ↔ "04"`.
- Adaptive ANC in Settings (`BluetoothPluginHooker`) hooks `plugin.settings.java.airpods.AncController` when `Instrumentation.callActivityOnCreate` sees `plugin.settings.java.JavaActivity` (because Qigsaw loads `java-master.apk` into a plugin `ClassLoader`). For `mIsAirPods == true`, it replaces the 3rd button's label (`adaptiveAncLabel`) and icon (`AirPodsAdaptiveIconDrawable`, matching `closeanc_on`/`closeanc_off` light and night geometry with MiLink's adaptive vector glyph), maps `toCommandCode(2)` → `"04"` and `toAncCode("04")` → `2`, and restores original text/icon on generation cleanup.
- `AirPodsScope.isAirPodsPreferenceScope` accepts the Settings Bluetooth plugin's `plugin.settings.java.JavaActivity` when `mIsAirPods` is `true` (unwrapping `ContextWrapper`), because Settings and its Qigsaw plugin do not ship `HeadsetDeviceInfo`/`HeadsetDeviceManager`.
