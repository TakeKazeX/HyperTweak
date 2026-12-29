# Security Center, PowerKeeper and Joyose

Part of the [feature reference](../features.md). Search by feature or class name and read only the matching section.

## Security Center app link management

The default-off `app_link_management` switch lives under App details. On OS4, the
Security Center main process reuses the host's `app_default_pref` row. The DEX contract
checks the preference binding, click branch, loader bridge and package parsing, and
resolves the viewed app from the host's `ApplicationInfo`. The title and link-permission
summary refresh after native data loads and when returning from Android Settings.
Clicking an owned row opens the system open-by-default page for that package. A failed
launch restores the row and consumes that click to prevent an accidental clear.

Removed rows (including the browser on the verified build), apps belonging to a different
user, and unavailable Settings routes retain native behavior. Android's public domain
state and Settings action address the calling user. Missing domain state displays the
disallowed summary. The preference key and order stay available to the AOSP app info
entry. Settings changes and new generations bind live fragments through the activity's
typed fragment field. Disable, reset and retirement restore native text.

## App details: share all apps

`app_details_share_all` (default off) lives in `AppDetailsActionsHooker`. The host (13.8.0-261020)
starts its share-file worker only without `FLAG_SYSTEM`, and the worker prepares no file when
`splitNames` is non-empty, so `app_share` stays hidden for system apps (updated ones included) and
split apps. The hooker reveals the item for exactly those apps of the calling user. A click on a
revealed item is consumed and opens `ApkShareActivity`, which names the file and packs splits; the
host's own dispatch would pass a null File to its FileProvider. Items the host shows stay native, so
`NamedApkShareHooker` handles only those.

## Security Center privacy

`SecurityCenterPrivacyResolver` reuses the operand/call-graph index to recover privacy gates, native function-card builders and the beauty initializer/support path. No obfuscated owner/member names or ROM-version branches are stored. Missing optional capabilities remain independent; selecting an absent anti-peeping variant preserves the native gates/visibility. Beauty support overrides are scoped to the native initializer with nested/exception-safe thread ownership.

## App Lock PIN scramble
- Code: `hook/rules/securitycenter/AppLockPinScrambleHooker.kt` (Security Center main process, `securitycenter_app_lock_scramble_pin`, default off; Security Center → App Lock; runtime group `securitycenter.app_lock`). Behavior follows HyperCeiler's `AppLockPinScramble`; independently implemented. Key moves go through the shared `hook/rules/shared/DigitKeypadShuffle`, also used by the lock-screen PIN.
- Host (`com.miui.securitycenter` 13.8.0-261020.0.1, sha256 `e53a09e3…`): `com.miui.applicationlock.widget.MiuiNumericInputView` (a `LinearLayout`) builds itself in its only constructor: four fields of one nested `LinearLayout` row class (three nested `FrameLayout` keys each) and one nested-key array indexed by key code, 0..9 digits and 10/11 the bottom-row action keys around 0. Contract: exactly one such array (12 entries at use), four row fields of one type, four row children of that type with three keys each, and the two bottom-row ends being codes 10/11. Anything else leaves the pad native.
- The after-constructor hook shuffles each pad once; listeners and the key-code array are untouched. Every Security Center screen using this widget is shuffled (unlock, set/change PIN). `com.miui.auth.widget.MiuiNumericInputView` (privacy password / biometric PIN) is a different widget and is not covered.
- Live and lifecycle: enabling shuffles living pads, disabling restores keypad order; retirement restores keypad order, and a new generation finds living pads through `WindowInspector`. Keypad order is derived from the key-code array, so a pad left shuffled by a build that saved no state is repaired too.

## Security Center sidebar app shortcuts

`SecurityCenterDockShortcutsHooker` (`com.miui.securitycenter:ui`, switch
`securitycenter_dock_app_shortcuts`, own runtime group `securitycenter.dock_shortcuts` so toggling
never rebuilds dock models) adds a card of the long-pressed app's App Shortcuts under the native
full-screen/split card. Security Center is UID 1000, which `checkPermission(ACCESS_SHORTCUTS)`
grants, so `LauncherApps.getShortcuts`/`startShortcut` work in-process with no system_server hook.
`SecurityCenterDockShortcutsResolver` anchors the window-manager show method
(`showOrHideShortCutMenu: invalid!!!`, `(panel, item, View, callback, Z)V`), the CardView field it
positions, the dismiss method (`dismissShortCut mShortCutMenu: `), and the app model via the
callback base type's uid/package accessors; the model's `AppInfo{uid=` printer proves the int is
a uid. Only an after-hook on the show method is installed. The card is a host `CardView` sibling in
the same panel `FrameLayout`, copying radius, colour, compat padding, elevation and `setMiShadow`
from the native card. A pre-draw listener mirrors its visibility, alpha and scale, so every native
dismiss path also hides the card. The horizontal-sidebar branch (`Z = true`) stays native.
Rows use the host's Miuix drop-down metrics/typography (`miuix_appcompat_popup_menu_item_min_height`,
`drop_down_item_text_size`, `miuix_font_weight_headline2`, immersion text colours). Each row's
foreground is the host's `drawable/miuix_popup_window_list_item_fg` (`PressEffectDrawable`: inset,
rounded, Folme-animated alpha over the whole row, light/night variants). Folme touch tint is not
used: on a transparent row it only darkens the icon pixels. After `startShortcut` the hooker calls the
window manager's animated collapse (`hideNewDockSidebar withAnim`, `(I)V`, gesture 0), which SystemUI
normally requests over the overlay binder for native launches. Results are cached per user/package and invalidated by `LauncherApps.Callback`.
Ordering follows the launcher (manifest first, then rank) with no count cap; a card taller than the
window scrolls. `securitycenter_dock_app_shortcuts_freeform` passes the framework
`MiuiMultiWindowUtils.getActivityOptions(ctx, pkg, true)` to `startShortcut`; a null result (app
without small-window support) opens normally. Validation: `SecurityCenterDockShortcutsContractTest`
(set `SECURITY_CENTER_APK`); the user checks placement, tapping, dark mode and hot reload on device.

## PowerKeeper allowlist restore block

`PowerKeeperWhitelistRestoreHooker` runs in every `com.miui.powerkeeper` process. Its switch is on the Features tab, key `powerkeeper_block_whitelist_restore`, group `PASSIVE_POLICIES`. Verified on OS4.0.8.0.XPMCNXM with PowerKeeper 4.2.00 (SHA-256 `6d9eeff68ef528775999ee8d15203c409e79f39d982fe04c4120a05b1bc7f473`) and Security Center (`e53a09e38772327e059f74cdaf02e8b3674f9f001e3eea29f10f77fda25448c6`).

**Where PowerKeeper adds apps.** `DeviceIdlePolicyHelper.c(String[]) → CommonAdapter.addPowerSaveWhitelistApps → IDeviceIdleController.addPowerSaveWhitelistApps(List)` is its only allowlist add. Three sources feed it:
- `DeviceIdleController.onHandleMessage(what=1)` re-adds `sAlwaysWhiteApps` on every rule pass. On CN builds that set is `array/doze_always_white_apps` (WeChat, QQ, QQ Lite) plus `pkg_deskclock`.
- Apps whose rule allows them, such as those in the cloud `dozeWhiteListApps` list or set to user `noRestrict`, are added through `setUidState`.
- The force-idle and power-save restores.

PowerKeeper removes apps only through `IDeviceIdleController.removePowerSaveWhitelistApp(String)`. Rule flips also remove apps that the user allowlisted in Settings. Natively, PowerKeeper adds them back later.

**What the hook does.** It sits on the framework `IDeviceIdleController$Stub$Proxy`, so it is independent of PowerKeeper obfuscation:
- **Remove:** while installed (`WHEN_ENABLED`), it queries `getUserPowerWhitelist()` before each removal and records listed packages in `AllowlistRestoreLedger`.
- **Add:** allow one restore per recorded removal, GMS while FCM Live is on, and packages with a current `noRestrict` row. Query `content://com.miui.powerkeeper.configure/userTable` once per batch. Doze uses package names across profiles. When the query fails, pass the batch unchanged and consume its restore records.
- **Security Center (#21):** `PowerDetailActivity` calls `IPowerKeeper.setPowerSaveAppConfigure` with `no_restrict`. PowerKeeper writes `bgControl=noRestrict` and schedules the Doze add. On re-entry, `PowerSaveConfigureManager.getPowerSaveAppConfigure` writes back `miuiAuto` if `isIgnoringBatteryOptimizations` is false. Read the raw table to avoid triggering that reconciliation inside the filter.
- **Retesting with XMillet 1.6.0:** use the running PowerKeeper service's `IPowerKeeper` transactions 2 (set) and 3 (get). [P31 and P8](https://github.com/univers629/XMillet/blob/v1.6.0/app/src/main/java/io/github/univers629/millet/powerkeeper/PowerKeeperHooks.kt#L534-L609) rely on a [15-second intent record](https://github.com/univers629/XMillet/blob/v1.6.0/app/src/main/java/io/github/univers629/millet/powerkeeper/PowerKeeperState.kt#L487-L580). A direct table write or a setter in a separate process skips P31. P8 can then block the removal at CommonAdapter before HyperTweak sees it. Check the Binder proxy and actual user allowlist alongside the PowerKeeper helper log.
- **Hot reload:** the ledger crosses as a `HashSet<String>`.
- **Limitations:**
  - A PowerKeeper process restart, or an upgrade from a build that saved no state, forgets pending restores.
  - If the user restricts an app in Settings while PowerKeeper has it removed, PowerKeeper's later restore overrides that change.

**Compared with upstream.** HyperCeiler's `PreventBatteryWitelist` hooks `DeviceIdlePolicyHelper.c` and blocks only arrays longer than 1. It misses single-package adds, and it blocks PowerKeeper's legitimate restores whenever they are batched.

**Inlining.** `CommonAdapter.addPowerSaveWhitelistApps` has no AOT code in `PowerKeeper.odex`, so nothing inlines the proxy.

## Joyose game enhancement cutoff

`GameEnhanceCutoffHooker` (`com.xiaomi.joyose` main process), keys `game_enhance_cutoffs` (`pkg:temperature;…`, `0` = never) and `game_enhance_double_rate_games` (StringSet of packages), group `GAME_ENHANCE`. Verified against Joyose 2.5.38 (SHA-256 `6a318270760c7bd9811039772f9229b55a2c3502dce910ff92bf3097e2f128c1`).

- **Native check.** Each enhancement backend (`NovaTekEnhanceContext`, and a second one for other hardware) has a handler that re-posts message 1004 every 10 s with the game's package in `obj`. It compares `board_sensor_temp` with the config's close/recover arrays: `tgame*` in performance mode, `mgame*` in balanced mode. Reaching the last level stops interpolation and super-resolution; earlier levels only switch parameters.
- **Contract.** `GameEnhanceContract` finds the config model by the labels in its `toString`, then the two `tgame*` getters and the `handleMessage` methods calling both; it also resolves `MiDFUtils`'s `/data/system/mcd/df` writer (`w.h`) and NovaTek's `DUALDPU_GAMEMEMC` sender (`a.z`) as a pair, and 60→120 stays off unless both resolve. Test: `GameEnhanceTest` (`JOYOSE_APK`).
- **What the hook does.** During the check of a listed game, the getters return copies with the last level replaced. Never write the arrays: all games without their own entry share the `OTHER` object. The checks are deoptimized because the getters can be inlined. For games in `game_enhance_double_rate_games`, `w.h` raises the 40→120 entries' `reason == 4` `DynamicFPS` cap (`40.6`) to `61f`, and `a.z` rewrites `InputFPS:40` to `InputFPS:60` on `TargetFPS:120` + `MEMC:1` commands while keeping the native `MEMCMode`/LDSR/SDR2HDR fields. Other entries, such as 30→90 (`31#90#30,90`), stay native in both halves.
- **Live changes.** Threshold changes apply on the next 10 s check with no recovery path. The 60→120 override applies on the next enhancement start (game restart or interpolation toggle).
- **Still native:** balanced mode, power saving, the display chip's limit (`x7_thermal_limit_switch`), `MEMCMode` and the cloud config. While interpolation runs, Joyose also skips its temperature frame-rate lock.
