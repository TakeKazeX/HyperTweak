# HyperTweak task workflows

Read only the section the current task needs. These workflows supplement [AGENTS.md](../../AGENTS.md); they are not a checklist to run for every change.

## Choose validation by changed behavior

| Change or request | Applicable checks |
| --- | --- |
| Read-only research or review | Source-backed findings and limitations; no build. |
| Documentation or comments only | Inspect content, links, and diff; no Gradle tasks. |
| Ordinary Kotlin/Java logic | Relevant compilation and existing focused JVM tests; add regression tests for meaningful behavior changes. Broaden tests for shared infrastructure. |
| UI or resources | Relevant compilation/resource build; `:app:lintDebug` for Compose/UI-sensitive changes; relevant tests for behavior changes. |
| Hook registration, reflection, host/process routing, lifecycle, or compatibility | Relevant JVM tests plus `:app:assembleRelease`; inspect affected DEX symbols, retained constants, or keep rules when shrinking can change behavior. |
| Dependencies, build configuration, or R8 rules | `:app:testDebugUnitTest :app:lintDebug :app:assembleRelease`, plus checks specific to the changed build mechanism. |
| Formal release readiness | Full applicable test/lint/release checks plus the release section below. |

Run tasks with `./gradlew`. For Kotlin-only compilation use `:app:compileDebugKotlin`; include `:app:compileDebugJavaWithJavac` when Java is affected, or use `:app:assembleDebug` when a complete debug artifact is needed. Filter JVM tests with `:app:testDebugUnitTest --tests '<test-class-or-pattern>'` when the affected behavior is isolated.

Combine selected tasks in one invocation where useful; do not separately repeat compilation already covered by a selected task. Preserve the requested build channel. Use `BUILD_CHANNEL=stable` only for stable-channel builds, not every release-variant check.

Fix failures caused by the change and rerun affected checks. Report unrelated failures or unavailable dependencies accurately; they do not justify unrelated repairs or repeated identical attempts. A code-delivery task can finish with explicitly pending manual acceptance; a request to prove device behavior cannot be marked verified without that evidence.

## Build toolchain

Compiler warnings fail the build: Kotlin uses `allWarningsAsErrors` and javac `-Werror` (`app/build.gradle.kts`), and native code already builds with `-Werror`. Fix the cause; suppress only at the site, with a reason.

Configuration Cache is enabled with `problems=fail`; fix incompatibilities rather than
switching artifact builds to warn mode. AGP stays on 9.5 (currently `9.5.2`) because it removes
the internal `Configuration.setVisible` calls deprecated by Gradle 9.8; `9.4.1` still
emits them. When changing the build toolchain, run the applicable checks with
`--warning-mode all`, then repeat the same task set to verify Configuration Cache reuse.

## Architecture and lifecycle

Architecture changes also run `python3 .github/scripts/check_architecture.py`,
`python3 .github/scripts/check_hook_callbacks.py`, and
`python3 -m unittest discover -s .github/scripts -p 'test_check_*.py'`. The guard covers
Kotlin/Java imports and fully qualified source references, not reflection or runtime wiring.

API-102 retirement has a commit boundary: state capture and framework saved-state publication
must succeed before destructive cleanup. Preflight failures reject replacement; after cleanup
starts, run every retirement step and accept the next generation even if one step fails.
Do not report a partially retired owner as a healthy old generation. Settings queue deadlines
may cancel unstarted bulk work; started commits must return their actual receipt before
the caller updates local mirrors or reports success/failure. These waits belong on IO dispatchers.

Changes to retirement, host registrations, threads, executors or coroutines need a hot-reload
leak check on the device: `python3 .github/scripts/hot_reload_check.py --root-adbd rounds <apk>`
(3 rounds by default). Expect no reload errors, crashes or host pid changes, and system_server,
powerkeeper, xmsf and SystemUI back to their starting loader/DEX counts after the final settle.
If one keeps growing, find the holder with `hot_reload_check.py heap <process>`; for SystemUI tell
the user not to touch the phone first, since the dump pauses SystemUI and a touch restarts it.

## Debug settings and diagnostics

For the root settings interface or diagnostic collector, see `docs/DEBUG_DIAGNOSTICS.md`.
Run the shared settings/DebugSetting/DebugAccessSession JVM regressions, the Python script
tests below, `generate_debug_catalog.py --check`, and shell syntax validation for
`app/src/main/assets/diagnostics/collector.sh`. Release verification includes the provider
manifest entry, protocol strings and script asset. Device probes must restore each tested
setting's original explicit/absent state and distinguish backend commits from host effects.

## Feature validation recipes

### Stacked cellular signal artwork

For stacked cellular signal artwork, run the `SignalArtworkStyle`, `PreferencesSignalArtworkStyle`,
`SignalArtworkGeometry`, `SignalWeight`, `StackedTypeLabels`, `MobileSignalState`
(native row mask), `StatusBarPreviewModel` and `IconTunerPreferenceState` JVM regressions plus the shared settings/hot-reload tests.
Surface ownership changes also run `SlotClaimRegistryTest`, `NativeMobileSurfaceMaskTest`, `StackedPanelMotionTest` and shared DEX preparation lifecycle regressions. Set `SYSTEMUI_APK` to the verified SystemUI APK for `IconInfrastructureHostContractTest`; skipped contracts are not a pass.
UI/lifecycle changes also require lint and a release build. Inspect all APK DEX files for the
new `icon_stacked_signal_style` key and the retained old stacked compatibility key; the APK
bundles no signal SVG assets or SVG library (all signal artwork is generated by `SignalBarArtwork`), and has no iOS26 or the removed internal type-badge settings.
Renderer changes need pixel parity: draw every style × single/stacked × level × weight × alpha
on the device with the old and new debug APKs (detached app_process) and compare alpha per pixel.
For stacked handover readiness changes, also build `:app:assembleDebug` and run
`python3 app/src/test/android/icon/run_panel_glyph_probe.py <debug-apk> --output ../reverse/<probe-dir>`. This detached ART/Canvas probe verifies pending first-draw retention, ready copy masking, reverse drag, invalid-endpoint cleanup and existing glyph regressions without creating windows or installing the debug APK.
For live stacked artwork switches, run the detached runner with `--probe StackedArtworkReloadProbe`. It calls the production stacked render/publication path against a detached host-shaped icon controller and actual host holders: single/dual SIM at fixed strength, HyperOS3→iOS27→HyperOS3 pixel changes and no redundant idle publication.
The same probe alternates Duo's one-row Wi-Fi destination and dual-SIM contour requests for 100 frames; both must retain identity until weight/generation invalidation. For expanded-signal changes, include `DuoExpandedSignalTest` and the scoped settings routing tests. For island ownership changes, run the island JVM suite and `SystemUiLiveSettingsRoutingTest`, with verified `SYSTEMUI_PLUGIN_APK` / `SYSTEMUI_APK` for host contracts. `IslandMeasurementSafetyTest` must reject queued Empty markers and real tasks before template binding; the verified APK contract must retain the destructive missing-area measurement check. `NativeSlotRecoveryTest` reproduces living Hidden tasks behind null-state BIG/SMALL shells, preserving a valid main during SMALL-only repair, orphan readmission, rebuild deferral and native-mode publication after rotation. `NativeIslandTargetApkTest` verifies native deletion/refill, rebuild/arbitration and inventory getter operands; the ordinary and tiny-screen admission methods share a signature and must not be confused. `IslandNativePortraitSchedulingTest` covers immediate projection invalidation and post-layout native state publication. Run detached `IslandProgressRefreshProbe`, `TemplateWidthProbe` and `NativeMediaGeometryProbe` for Android template/relayout behavior. Device delivery must inspect the full raw slot/registry/queue diagnostic, then distinguish alpha/position/state observations from manual visual acceptance.
For Wi-Fi activity/direction gate lifecycle changes, run the same detached runner with `--probe WifiActivityReloadProbe`. It loads the installed SystemUI's coroutine types and keeps one collector/wrapper through retirement and re-arm cycles, live toggles, native emissions and restoration; it does not change device settings. Signal reload routing also runs `SystemUiLiveSettingsRoutingTest` and the stable host-catalog regression in `IconSlotPolicyTest`.
The geometry test reads the generated bar paths (and the measured goldens in `signal-golden/`) and verifies stroke-expanded per-SIM crops; it does
not prove visible handoff quality. Device acceptance is user-driven: both styles, control-center
handoff, enable/disable, reset/restore and upgrading existing hosts. Do not automate device UI
or equate HOOK_OK logs with visible correctness.

### Lockscreen airplane glyph handover

For airplane carrier-label/Duo handover, run `Left*Test`, `Duo*Test`, `Airplane*Test`,
`CarrierAirplaneVisibilityTest`, `GlyphMotionLeaseTest`, `SystemUiLiveSettingsRoutingTest`,
and `IconInfrastructureHostContractTest` with `SYSTEMUI_APK`
set to the absolute path of the verified host APK. Build debug/release and run lint. Run the detached
`run_panel_glyph_probe.py <debug-apk> --probe KeyguardAirplaneProbe --output ../reverse/<probe-dir>`
for no-left Duo intro/expiry, glyph-only ownership, pixel-identical reversal start and retained velocity,
straight-line Canvas output even with cutout insets, first reverse-frame retention, missing-endpoint
restoration, arrival and retirement. Repeat with `--large-font` to cover clipped 48px ink in a fixed
40×32 label. Run `--probe AirplaneEndpointProbe` for native filter/tint invalidation, immutable
snapshots, producer-scoped retirement, detach/reattach and actual left/Duo controller preemption.
Its weak-reference expiration check is deterministic; it does not prove GC timing or long-term heap behavior.
`AirplaneFlightSpringTest` covers spring acceleration/braking, frame-rate independence and repeated
retargeting. `PanelGlyphProbe` covers existing carrier/native travel after shared
`LeftPanelMotion` changes. These probes create no windows and capture no device screen.
The user checks screen off/on, label↔Duo/left/native movement and interrupted reversals, live changes,
disable/reset and hot reload. Recreated or unavailable endpoints restore/settle ownership rather than
borrowing stale geometry; only reversal along the same live endpoints preserves an in-flight overlay.

### Native photo/file pickers

For native photo/file picker routing, run `PickerReroute*` and runtime-settings JVM
regressions with `PICKER_APK`, `PICKER_SERVICES` and `PICKER_MIUI_SERVICES` set to the
verified Photopicker APK, services.jar and miui-services.jar. The host tests verify the
private vendor helper and its caller, the PM nine-argument overload, and Hyper's browse
component chain. After the release build, inspect retained host class/method strings and
both scope declarations. User checks cover new media/file requests, Hyper browse, disable,
reset and module upgrade; existing picker windows must be reopened.

### Copy Direct browser routing

For Copy Direct browser routing, set `AICR_APK` to the verified installed AI engine APK when
running the AICR tests. `AicrPanelDispatchHostContractTest` verifies the unique native AI Panel
handler reads ToolRequest input before serializing/reporting its EventManager event. An unused
service parser alone is not evidence of the production dispatch path. The same host test checks
the native browser allowlist renderer, model and persistent state loader. For isolated
contract checks, build `:app:assembleContractProbe`, then
run `python3 app/src/test/android/aicr/run_panel_dispatch_probe.py <local-AICR.apk>
--module-apk <contractProbe-HyperTweak.apk> --browsers
<current-default-package> [other-installed-browser-packages] --output
../reverse/research/<task>/probe` to exercise production rewriting with the
host's actual ToolRequest/Kotlin JSON classes and installed application labels in an isolated
ART process. Production release has no test-only reflection keep roots. The contractProbe
variant retains those roots under `src/test/android/aicr/`; never install or publish that APK.
Its R8 transformations differ from production, so check the actual release artifact and
device logs separately instead of calling this an exact-release probe.
The probe APK uses a separate loader with a boot parent: sharing the host
parent can collide with independently obfuscated class names. It also reports the installed
browser catalog. The same probe instantiates the installed host's unshown BubbleView,
executes its actual binder, and measures/draws the title into an offscreen Bitmap. Check
colored pixels, exact span boundaries, preserved widths at 15/24/32 sp, narrow ellipsis,
repeat-bind idempotence, disable cleanup and existing-view recovery. It initializes the
system font map explicitly because app_process does not run normal application bootstrap.
No windows are added and no device screenshots are captured. It checks APK identity and starts no activities; it does not install/restart the
module or establish visible gradient/color acceptance.

### Assistant widget catalog

For assistant catalog changes, set `PERSONAL_ASSISTANT_APK` to the verified
assistant APK when running `:app:testDebugUnitTest`; the target-bytecode test
checks the independent native footer lifecycle, both catalog producers, navigator, model, cell geometry and native Miuix chooser contracts. Native receiver dispatch changes also require the host
`native_rule_settings_dispatch_test.cpp` under ASan/UBSan, which covers an original
receiver consuming its Intent and ensures capture precedes forwarding.

## Native launcher rules

Standalone native compiler commands must include the NativeRules root plus `platform`, `dart`,
`host_runtime`, `hosts/miuihome` and its `resolver`, `rules`, `runtime` and `transport`
subdirectories; Python runners share these explicit flags via `app/src/test/cpp/native_test_paths.py`.
Portable native ownership/IPC/transport checks run through
`python3 app/src/test/cpp/run_portable_native_tests.py` (ASan/UBSan, no target artifacts).
Linux CI adds `--include-linux-worker` for eventfd/fork/remap tests. On macOS use
the dedicated Android compiler/Bionic worker command below when device checks are requested.
Host APK/ELF and assembly ABI checks remain separately selected; this suite does not replace them.

For Native Dock glass, run `dart_probe` on the current Launcher snapshot for the
`native_dock_glass`, `native_dock_route`, `native_dock_refresh` and `native_dock_interaction` families.
Exercise conflicting calls/fields, partial installs and the frame admission/restore
path, then run `python3 app/src/test/cpp/run_native_dock_abi_test.py <NDK-clang>`.
Run the ABI runner with `--context-slot 15` as well as its default slot, plus
`python3 app/src/test/cpp/run_native_dock_context_test.py` under ASan/UBSan. Alternate
two eligible engines repeatedly: each may rebuild once, and their frame stages,
geometry/remap recovery and disable restoration must stay independent. Cover a
disable/re-enable before the next frame, missing HomePage state, fork reset and
full-bank rejection without evicting a selected engine. ABI checks include peer
frame preservation and a pending geometry bit belonging only to another engine.
It executes the branch, factory (insets for fill, explicit overflow and unbounded heights;
adaptive margins for fewer, full, overfull and empty rows, both cell flag values, a
foreign list class, missing columns, non-finite width and a missing table, flag holder,
config holder or Rx value),
the stage-1 Padding/glass frame chain, the stage-2 item frame and center call, the
center gate (owned frame, missing center, host frames), the wrap gate (owned return,
title replay and item center diagnostics), every resume path and idle recovery. Geometry
persistence is covered by `native_rule_settings_record_test.cpp` and the snapshot
ledger tests; the visible size, edges and animation remain device acceptance.
Check real Launcher visibility, icon launch/return, long press, drag and persistence,
lock/resume and live disable. Runtime logs establish activation and legacy lease
retirement separately from manual UI acceptance.

### Dart state observer

For Dart state-observer assembly changes, execute the production observer offline
with Unicorn and pyelftools using the installed Android NDK compiler:

```sh
python3 app/src/test/cpp/run_dart_state_abi_test.py /absolute/path/to/NDK-clang
```

This checks independent Overview exit publication, owner fencing, exact source and
boolean validation, retirement, and preservation of registers, SIMD, SP and NZCV.
Actual recent-task exit and next-gesture behavior remain manual device acceptance.

### Recent-task card haptics

For recent-task card haptics, compile `recents_haptic_policy_test.cpp` and
`recents_haptic_rule_test.cpp` (the latter links `dart_image.cpp`, `dart_target_spec.cpp` and
`dart_targets.cpp`) with the explicit NativeRules include directories from the rule above and
ASan/UBSan. Pass
an externally stored, verified `libapp.so` to the rule test. It exercises the
production resolver/decoder, duplicate and corrupt targets, dynamic CIDs,
notification samples, disable/re-enable and patch ownership/remap handling.
Run `run_recents_haptic_abi_test.py <NDK-clang>` with Unicorn and pyelftools for
the production observer's enabled/disabled state and complete register/FP state.
Actual card-switch timing and haptic strength remain manual device acceptance.
When changing notification dispatch discovery, exercise both lazy-instance and
constant-receiver shapes. Reject duplicate entries across either family and
inconsistent constant receivers; retain the real entry ABI.

### Stacked-folder preview

For stacked-folder preview changes, compile `folder_stack_rule_test.cpp` with
`dart_image.cpp`, `dart_target_spec.cpp`, `dart_targets.cpp` and `dart_resolution_cache.cpp` under ASan/UBSan against the verified external
snapshot. It covers complete target contracts, corrupt/ambiguous discovery, dynamic
allocation CIDs, whole-function relocation, shifted strategy fields and inconsistent-field rejection, target-cache identity/evidence, existing-cache enable/disable, foreign geometry, fresh hosts, and
three-layer count/order mapping without changing the source application list,
all-stage rollback, callback lock contention, refresh generations, scaled singleton
slots, scheduler call relationships and patch ownership/remap. Execute
`run_folder_stack_abi_test.py <NDK-clang>` with Unicorn and pyelftools to verify
the production getter/count/order/frame/identity/completion shims, including compressed return pointers,
primitive count/index results, replayed frame stores, continuations, native/Dart
stacks, SIMD and condition/FP registers. Cover pending/equal epochs, disable
restoration, uninitialized model/DI, missing targets and a newer epoch arriving
during refresh; parent layout ID versus original monochrome ID, foreign-isolate
isolation, actual compressed-array stores and completion ordering. Verify the original frame is popped before the Dart tail transfer. A successful
lookup is not a frame repaint: preview refresh timing, opening/closing, clicks and
drag/drop remain manual device acceptance. Run `native_rule_settings_record_test.cpp`
under ASan/UBSan for persisted schemas 1–7, disabled defaults on migration and
invalid-field/checksum rejection.

### Desktop icon size

For desktop icon size changes, run
`python3 app/src/test/cpp/run_icon_scale_test.py /absolute/path/to/verified/libapp.so`
under ASan/UBSan. Run `run_icon_scale_gate_abi_test.py <NDK-clang>` and
`run_icon_scale_scope_abi_test.py <NDK-clang>` from the same directory with Unicorn/pyelftools.
These exercise production discovery, corrupt/duplicate targets, cross-call rejection,
relocation, pool/static-slot and field/CID mutations with conflicting producer rejection,
rollback including null backups, remap/foreign patches, active-grid geometry,
request caps and disabled original bounds. Cover both out-of-line and inlined current-grid getters,
including conflicting singleton slots and matching Rx/geometry field mutations.
The ABI runners execute the actual Rust gate
and Dart initializer shims with hostile clobbering, original continuations, preserved
registers/SIMD/flags/stacks, and unchanged Dart objects. Run `icon_scale_gate_target_test.cpp`
against an ELF PT_LOAD-mapped copy of the matching Rust libapp_launcher.so; record its
original full hash. The old scheduler tail-transfer harness is only legacy ABI coverage;
the production frame callback observes geometry and never dispatches the old setter.
Keep queue/settings/snapshot/reset/backup JVM tests, cache/remap checks, lint and release
artifact checks. Verify real active GridConfig iconSize, not only API acceptance/current
scale: the provider cache can change while the old Dart clamp still limits rendered size.
The record remains 20 bytes in
schema 9; test schemas 1–7 migrating with grid override absent, schemas 1–6 with size override absent, schemas 1–8 with icon-theme overrides absent, and schemas 7–9 full-width checksum. Inspect `home_icon_size_percent`, `hypertweak_rule_icon_percent` and retained JNI
V1–V5 exports in the release artifact. The preview is approximate and its row/column
controls remain drafts until explicit Confirm, which submits through the native grid bridge. Actual ordinary/theme/Dock/folder sizes, disable,
reset/restore, cold start and orientation remain manual user acceptance. Install the
validated build and refresh affected processes/native payloads under the AGENTS.md standing
authorization, then inspect logs. Do not automate device UI.

### Desktop icon theme

For desktop icon theme changes, run `run_icon_theme_test.py <verified-libapp.so>`
against both the older split enable/color comparator and the newer combined-change
compiler graph. Cover relocated/duplicate families, broken getter/URI relations,
changed static slots and paired/mismatched registration fields, and reject native
branches entering the interior of either 16-byte inline patch window, alongside
structural targets, cached-address revalidation, patch rollback, passive disable,
fork/remap, foreign patch rejection and observer registration. Run
`run_icon_theme_abi_test.py <NDK-clang>` and
`run_icon_theme_flow_test.py <NDK-clang> <verified-libapp.so>` for both compiler
generations. The latter executes actual host decision words, native branch arms,
the ADRP/ADD/BR inline entry and a relocated trampoline; passive paths must match
native boundaries/registers/flags and active paths must reach the native join.
Also run `run_icon_scale_test.py <verified-libapp.so>`
and `run_icon_scale_abi_test.py <NDK-clang>` for native settings updates and the shared
observer-adoption frame. Include `LauncherIconTheme*`, `Native*`, `RuntimeSettings*`,
`DebugSetting*` JVM tests, native record migration, lint and release checks;
regenerate the debug catalog after settings changes. Automatic night icon refresh
was removed after failed device acceptance. Retired schema-9 bit 21 must migrate
away without altering theme modes or other native settings; legacy saved arrays
may retain a fifteenth value, which restore must ignore.
SystemUI journals original host Settings values before writes; test absence, explicit
values, failed writes and newer native edits on restoration. Native support bypass
is feature-local and preserves SDK admission. The existing Dart observer performs
refresh; no native thread calls Dart. Install the release APK and activate the HYOS
spawner's new payload as needed, then inspect the actual mapped APK and runtime
identity. Visible icon colors, theme-source coverage and brightness transitions
remain user acceptance. Current scope and shape limitations: `docs/launcher/DESKTOP_ICON_THEME.md`.

### Desktop rows/columns

For desktop row/column changes, run `run_desktop_grid_test.py <verified-libapp.so>`
under ASan/UBSan and `run_desktop_grid_abi_test.py <NDK-clang>` with Unicorn/pyelftools.
The former checks corrupt/duplicate contracts, field conflicts, journal gating, async
preview/cache-rebuild/apply ordering, old-DB-suffix-independent readback, cold-start
reflow, queued requests, bounded rollback and patch ownership.
Run resolver/rule regressions against both the original
and rewritten compiler shapes (inlined apply, compact variable calculation,
changed copy temporaries and expanded loader). The x/y copy step is decoded from the
`copyWith` idiom (null check, SMI untag or boxed load, frame spill, later store into the
copy), not from a whole-function word pattern; the y field must follow x by 8. Preview
geometry must agree with
an independent live-geometry consumer. The ABI runner executes the real
ComputePipeline input/row/clamp assembly, including null row hints and stock
replay, for all 12 combinations (360 cases).
Also run `run_icon_scale_abi_test.py <NDK-clang>` for the actual frame tail-transfer
and `run_native_rule_runtime_test.py <NDK-clang++>` on a connected device for the
Bionic eventfd worker. Keep settings/snapshot/ledger tests, lint and release checks.
Inspect `home_grid_layout` and schemas 8–9 compatibility. Preparation must decode on the
worker; frame callbacks may retain only primitives and must not do IO or allocate Dart
objects. A persisted module setting is not host completion: compare live geometry,
host x/y preferences after native submission/backend synchronization. The DB-layout
marker describes the loaded DB and can retain its old suffix after stock save; it must
not trigger a false rollback. Real database contents, widgets,
orientation, cold start, upgrade and restoring the original layout require user UI
acceptance. Do not enable grid layouts automatically as a delivery check.

### Preparation, cache and remap

For native launcher preparation/cache/remap changes, also run the host regression harness against the verified target `libapp.so`:

```sh
python3 app/src/test/cpp/run_dart_rule_cache_test.py /absolute/path/to/verified/libapp.so
```

It covers cache identity and corruption, relocation, readiness/input deferral, repeated application, remap recovery, preservation of another owner's patch, and the event-generation gate including self-generated library notifications. The executable and compiler output are temporary; target artifacts remain outside the repository.
Worker preparation changes also require the Bionic runtime regression below: a rejected
optional contract must leave grid target/layout preparation and partial-completion ACK
available, with idle sleep, bounded external retries and settings-generation recovery.

### Desktop workspace loop scrolling

For workspace-loop target or shim changes:
- Compile `workspace_loop_target_test.cpp` with `dart_image.cpp`, `dart_target_spec.cpp` and `dart_targets.cpp` under
  ASan/UBSan.
- Run it against every stored `libapp.so` (801030308 and 9239). It covers unique sites,
  adaptive fields and CIDs, the goBallistic cross-check, compare/branch/extent/viewport mutations, a branch into the stolen
  window, and duplicate ambiguity.
- Run `run_workspace_loop_abi_test.py <NDK-clang>` with Unicorn and pyelftools. It covers the
  stock replay and NZCV, enable/ready, position class, drag-only activity (hold/ballistic/idle/null rejected),
  overscroll and fling thresholds, NaN/inf, null boxes, shifted fields, the compressed heap,
  and register/SIMD/SP preservation.

On the device, check each of these:
- A slow drag and a fast flick past the last page.
- A small bounce that must stay on the last page.
- Deleting the empty last screen while standing on it.
- Entering and leaving edit mode on the last page.
- Live disable.

### Recents card header layout

For recents-header target or shim changes:
- Compile `recents_header_target_test.cpp` with `dart_image.cpp`, `dart_target_spec.cpp` and `dart_targets.cpp` under
  ASan/UBSan. Run it against every stored `libapp.so` (801030308 and 9239).
- The target test covers unique sites, hook offsets, decoded fields, CIDs and center candidates.
  It also covers rejection of a mismatched start slot, a moved or untagged alignment field, a
  shifted Flexible child, an empty-widget load into another register, a branch into the hook
  window and duplicate candidates. It checks that changed hook bytes stay resolved but unverified.
- Run `run_recents_header_abi_test.py <NDK-clang>` with Unicorn and pyelftools. It covers the
  stock store and frame pop, disabled/unready/foreign Row, center discovery (class, index,
  cache, Smi slot, non-start Row), hiding the icon, the name or both with and without the lock
  slot, Flexible, inner-Row, length, capacity and Smi-child rejection, the write-barrier skip,
  and register/SIMD/SP preservation.

On the device, check each of these:
- Each switch alone and all together, with live toggling.
- Opening and closing an app from recents (hero flight header).
- A locked task, landscape and split-screen cards.
- Whether centering looks off by the asymmetric padding.

### Notification badges follow the icon color

For badge-color target, shim or table changes:
- Compile `badge_color_target_test.cpp` with `dart_image.cpp`, `dart_target_spec.cpp` and `dart_targets.cpp` under
  ASan/UBSan. Run it against every stored `libapp.so`.
  - Every sample must resolve uniquely and decode a self-consistent contract.
  - 801030308 also checks the fixture values and the mutation rejects: the tail, the color
    slot, the builder call, the controller field, the state builder field and the guarded
    `getPackageName` call. The moved model field must be decoded, not assumed.
- Run `run_badge_color_abi_test.py <NDK-clang>` with Unicorn and pyelftools.
- Run `NativeSnapshotLedgerTest` for the setting slot and the FNV-1a vectors shared with native.

On the device:
- Turn the switch on and restart the launcher. Badges on the desktop and inside folders take
  each app's color, and the number stays readable. A folder's own badge keeps the host color.
- New or changed counts recolor without a restart. Badges already shown need a restart after a
  toggle or a table change.
- Logs: `badge colour installed`, `badge colour table applied entries=N` (launcher) and
  `LauncherBadges: badge colour table sent` (SystemUI).
- `launcher-kit mem hypertweak_badge_color_hits --size 16`: lookups and recolors.

### Launcher layout margins

For `launcher_margin` target or rule changes:
- Compile `launcher_margin_target_test.cpp` with `dart_image.cpp`, `dart_target_spec.cpp` and `dart_targets.cpp` under
  ASan/UBSan and run it against every stored `libapp.so`. Each must decode one padding block and
  one hotseat getter; nine mutations must be rejected.
- Run `dart_probe` on a copy with both windows filled with `0xa5`: every other target must
  resolve unchanged.
- Run `run_desktop_grid_test.py` (owned-window overlay, bridge-only reloads with no grid
  requested), `run_icon_scale_test.py`, `native_rule_settings_record_test.cpp` (layout margins
  record) and `NativeSnapshotLedgerTest` (slot 25).

On the device:
- A nonzero offset logs `launcher margin hooks installed padding=0x… hotseat=0x… resume=0x…`.
  With no grid requested, `desktop grid ComputePipeline hooks installed` still follows.
- Each slider change logs `desktop grid layout reload dispatched`.
- `launcher-kit mem hypertweak_launcher_margin --size 48 --as top:f64@0,lift:f64@8,drop:f64@24,seen:f64@40`
  shows the published offsets and the last host Dock margin. Visible movement is a manual check.

### Close folder on app launch

For `folder_launch_close` target or rule changes:
- Compile `folder_launch_close_target_test.cpp` with `dart_image.cpp`, `dart_target_spec.cpp` and `dart_targets.cpp`
  under ASan/UBSan and run it against every stored `libapp.so`. Each must resolve one site and
  decode the block; the test rejects eight mutations (installed nop, gate/isOpen/escaping branch
  targets, a missing isOpen test, `false` passed to the close, the resume slot and its re-test).
- Run `check_native_settings_wire.py` (setting id 19), `native_rule_settings_record_test.cpp` (legacy bit 30) and `NativeSnapshotLedgerTest`
  (slot 24).

On the device:
- Turn the switch on. The launcher logs `folder launch close gate installed gate=0x… open=0x…
  close=0x… resume=0x…`; turning it off logs `folder launch close gate restored`.
- Launching an app from an open folder logs the host line `AppIconRemoteClick handleRemoteClick:
  laptop mode, close opened folder on app launch` under the `flutter` tag even outside laptop
  mode. That is the host's own text, and it proves the block ran with the folder open.
- The user checks the launch and return animations, folders in the Dock, the big-folder large
  icon (folder not open, so no change) and laptop mode (unchanged).

### Android widget stack

For Android-widget-stack target or shim changes, compile `widget_stack_target_test.cpp`
with `dart_image.cpp` / `dart_target_spec.cpp` / `dart_targets.cpp` / `dart_resolution_cache.cpp` under ASan/UBSan
against the verified snapshot. It covers the paired drag/target gates, the shared
serializer agreement, shifted CID/field operands, span/capacity/serialization/branch
rejection, whole-family relocation, ambiguous duplicates and persistent-cache evidence.
Execute the production assembly offline with `run_widget_stack_abi_test.py <NDK-clang>`
(Unicorn + pyelftools): two gates x enable/disable/partial preparation x MIUI/native flag x
shifted field x compressed heap base x three NZCV states, asserting register, SIMD, SP, FPCR/FPSR
and object-memory preservation. `run_dart_rule_cache_test.py` additionally exercises its
preparation deferral, paired install, remap repair, foreign-patch rejection and passive disable.
Provider binding, RemoteViews rendering, card paging, drag/dissolve and restart recovery remain
manual device acceptance.

### Assistant widget shim

For assistant-widget target or shim changes, compile `assistant_widget_target_test.cpp`
with `dart_image.cpp` / `dart_target_spec.cpp` / `dart_targets.cpp` against the verified snapshot, and execute
the actual production assembly offline with `run_assistant_widget_abi_test.py <NDK-clang>`
(Unicorn and pyelftools). The tests cover shifted field/CID operands, mismatched
serialization, branch/size contracts, ambiguous candidates, native flag preservation,
Dart registers/SP and NZCV, ordinary-widget size bypass, native-success receiver restoration and unchanged MIUI/card paths. The shared cache harness includes this rule's disable,
remap and foreign-hook ownership checks. Actual widget binding, placement, RemoteViews
updates and restart restoration remain manual device acceptance.

### Back gesture 0.13.0 features

Run BackGesture0130HostContractTest with the current SystemUI, services and Shell
inputs, plus `BACK_GESTURE_MIUI_SERVICES_JAR` for the state-6/state-10 status and
navigation split; run the backgesture JVM suite and settings snapshot migration tests.
Snapshot handling also runs `ServerBarGestureScopeTest` for repeated gestures,
exact controller/thread admission, nested native callbacks, retirement and exceptions.
On-device layer sampling must compare the first and subsequent actual up-swipes;
an injected swipe that does not start a task transition is not a passing first case.
Native
changes run `run_backgesture_0130_test.py <libapp_launcher.so> <libapp.so>` under
ASan/UBSan, `run_contextual_search_terminal_test.py`, the existing status-query,
IPC, owner and broadcast harnesses, and the Dart-state ABI harness. The new Home
action assembly must also execute with source/preference/generation/retirement,
frame and register controls (upstream contextual_home_action_test sources).
Keep compile/target/initialization evidence separate from held/released/cancelled
OPEN, off-band touch delivery, bar appearance and preview handoff acceptance.

### Back-gesture status query and receiver

For native back-gesture status query or receiver changes, run
`python3 app/src/test/cpp/run_backgesture_status_query_test.py`. It executes the
production capture and dispatch functions with a consuming OEM receiver under
ASan/UBSan: ordinary settings publications, authenticated queries, foreign/malformed
requests, unavailable APIs, owner retirement and original-callback failure. Capture
borrowed Intent data before forwarding and reply only after the original succeeds.

### Broadcast transport and publication receipts

For native broadcast allocation/cleanup or Dart publication receipt/retry changes, run
`python3 app/src/test/cpp/run_broadcast_transport_test.py`. It compiles the actual
`broadcast_transport.cpp` and `dart_state_publisher.cpp` under ASan/UBSan with consuming
host setters, allocator failures, missing APIs, runtime/options failures, balanced cleanup,
Rust result-tag semantics, owner/generation fencing, failed-send retries and a blocked
publisher racing a newer observation. `run_owned_rstring_test.py` remains a compatibility
entry for the same production tests. Run the existing status-query, GOT-chain, owner and
IPC harnesses when changing their integration. State-observer changes also need the
production assembly ABI test above. Host stubs do not prove device broadcast delivery.

### Native settings

To add a launcher setting:
1. Add a `kSettings` row with a new, never-used id.
2. Add the matching `putExtra` in `NativeRuleStatePublisher`, the snapshot field and its ledger slot.
3. Run `.github/scripts/check_native_settings_wire.py`.

Run `run_native_settings_test.py` (part of the portable suite: the settings record and normalization, the legacy record and the carrier dispatch, all under ASan/UBSan).

A change to the settings table, capture or runtime receive path needs a settings trace parity against the previous build. Use the same harness approach as the rule table, with `Set*` stubs logging their arguments. Cover live receive with each key toggled, each invalid value, stale, equal and conflicting revisions, the JNI fallback, and bootstrap from each combination of legacy records. Then restart from the persisted `rule_settings` and corrupt it.

### Eventfd worker and loader callbacks

For changes to the actual eventfd worker or loader callbacks, also compile `app/src/test/cpp/native_rule_runtime_test.cpp` together with `native_rule_runtime.cpp` and `hosts/miuihome/rules/launcher_rule_table.cpp` (`run_native_rule_runtime_test.py` does this) using the installed Android NDK `clang++`, `--target=aarch64-linux-android35`, `-std=c++17`, `-static-libstdc++`, the explicit NativeRules include directories from the rule above and `-Wl,--wrap=dlopen -Wl,--wrap=dlclose`. With device verification requested, run the resulting executable in `/data/local/tmp` and remove it afterward. This Bionic regression simulates LSPosed synchronous callback re-entry, rejects stale/conflicting revisions, and checks completed-worker idleness and updates arriving during preparation. A host-only scheduling test does not exercise Bionic TLS/loader behavior.

A change to the rule table's rows or order arrays changes dispatch order, and the runtime test does not check that. Compare a call trace instead. Include the runtime TU in a harness whose rule stubs append their names, wrap `pthread_create` so no worker races the harness, and drive `Prepare()`, `ApplyPreparedNativeRules()`, `ResetNativeRuleRuntimeAfterFork()` and the four entry-TU dispatchers. Cover all-off, each predicate alone, all-on, the grid bridge without icon scale, per-rule prepare failures and a null handle. Diff the call lines against the previous commit's build; predicates are pure, so compare those as sets.

### Dart publication worker and observer retirement

For Dart publication eventfd/fork or observer-remap retirement changes, run
`python3 app/src/test/cpp/run_dart_state_worker_test.py --android-compiler <NDK-clang++>`
when device verification is requested. It executes the production worker and retirement
fence on Bionic: idle sleep, failed-publication retry without another wake, owner changes
during drain, child fd closure/reset/restart, paired Overview fencing and rejection keeping
the gate closed. The runner removes its device executable. Linux can run the same harness
with ASan/UBSan by omitting the compiler; macOS lacks eventfd and requires the Android path.
Keep the broadcast publisher/transport, native rule runtime and cache/remap regressions above.

### Opened-folder column shim

For folder Dart shim/register/stack changes, compile and execute `app/src/test/cpp/folder_columns_abi_test.cpp`, `folder_columns_abi_test.S` and the actual `folder_columns_hook.S` using the same Android NDK target and static runtime. This verifies the real assembly with synthetic Dart thread/static storage, including cache changes, native-default restoration, sentinels and receiver/argument/NZCV preservation. Host hook stubs cannot establish these ABI properties; actual folder open/close, Home return and preview acceptance remain manual.

### Back-gesture IPC

For back-gesture IPC changes, run
`python3 app/src/test/cpp/run_backgesture_ipc_test.py` and
`python3 app/src/test/cpp/run_backgesture_owner_test.py`, plus
`python3 app/src/test/cpp/run_backgesture_broadcast_test.py` in addition to the focused
back-gesture JVM/host contracts and release build. This compiles the production
native marker/admission path under ASan/UBSan to reject foreign generations and
untrusted senders while retaining local generation fencing and feature ownership.
The owner harness executes the production library callback in both ownership
modes: upstream owns shared input/contextual/Dart-state hooks while independent
HyperTweak rules and their authenticated settings receiver continue to run.
The broadcast harness covers direct/upstream/unknown GOT owners, retaining the
upstream continuation, install serialization, concurrent mutation and rollback.
For broadcast-metadata resolver changes, also run `run_launcher_profile_target_test.py`
against the verified launcher ELF; its side-patched negative control must retain
read-only broadcast metadata while rejecting shared gesture target discovery.
Protocol namespace changes require both SystemUI Java and launcher native refresh
for device delivery; Java hot reload alone cannot update a mapped native payload.

## Reverse engineering

Use this section when inspecting host APK/JAR behavior or changing the target baseline.

- Root: `../reverse` (sibling of the main checkout); derived cache: `../reverse/cache/<component>-<first-16-SHA-256>/`.
- Keep applicable `input/`, `jadx/`, `apktool/`, and `SHA256SUMS` entries. Verify the full input SHA-256 before first reuse in a task; retain that evidence while the input remains unchanged. The short directory suffix alone is not verification.
- Reuse matching cached output. Use JADX for navigation and APKTool/smali for manifests, resources, or uncertain decompilation; run only the tools needed for the question.
- Select baselines by component and target build. Dated research is historical evidence; an OTA or changed target APK invalidates assumptions about affected signatures and behavior.

## Formal release preparation

Trigger: the user asks for release readiness, a stable release, or a release audit; merely compiling the release variant does not trigger this section.

- Inspect the current version, intended tag/channel, relevant local/remote tags, and current release workflow. Check version/tag collisions for a new release; distinguish that from verifying an already published artifact.
- Check scope registration and presentation parity, allowing documented dynamic/platform-specific differences. Review security-sensitive changes when present in the release scope.
- Run the full applicable validation set once. Inspect the actual APK identity/version and verify the expected signing certificate using `apksigner verify --print-certs`; signature validity alone is insufficient.
- Check the intended release diff and release notes. Local `docs/` files are not build or publication prerequisites. Preparing/auditing a release does not itself authorize publishing it.
- Report readiness, specific blockers, and pending manual acceptance separately. Do not require a connected device unless device verification is part of the request.

## Rolling CI publication

Branch CI always runs the debug catalog and source guards, Gradle unit tests, lint,
and release packaging. It runs the Python tool regressions for changes to CI scripts
or diagnostic assets, and the native sanitizer suite for changes to native sources,
native tests, or the Java back gesture sources exercised by the native harness.
Workflow edits, manual dispatch, and runs without a usable comparison base run both
suites. The wireless ADB harness requires `mksh` to match Android's shell syntax.

All build jobs use `.github/actions/setup-android` before configuring Gradle.
It accepts SDK licenses and installs the NDK and CMake versions pinned in
`app/build.gradle.kts`, including preview-channel packages. Keep toolchain
versions in that source file so CI and formal releases use the same versions.

`ci.yml` retains the existing `ci-latest` prerelease and fixed download URLs. After
the monotonicity guard permits publication and the anonymous asset self-check
passes, it moves the rolling `ci-latest` tag to the verified build commit and
saves the existing release's target to refresh GitHub's cached creation date.
This refreshes its commit/date metadata without recreating the release or
changing the stable `Latest` release. GitHub's default list is not guaranteed to
follow `created_at`; this is not a permanent pin. Skipped or failed publications
must not move the tag; formal version tags remain unchanged.
The formal release workflow fetches only `v*` tags for its changelog so a rolling
CI tag moving during the build cannot cause a tag-fetch rejection.

## Device delivery

Trigger: implementation changes under AGENTS.md standing delivery authorization, or requested installation/device verification. Honor explicit no-install and review-before-delivery instructions; reuse authorization throughout the delivery.

- Identify the actual APK, requested channel, signing compatibility, connected device, and affected packages. Do not guess an artifact filename or change the signing/channel to make installation succeed.
- Install with `adb install -r app/build/outputs/apk/release/<actual-apk>` for the requested release artifact.
- Restart affected app processes as appropriate. Services and system processes may require a different restart mechanism; do not infer permission to reboot the device from a routine app install request.
- Check relevant logs/state and distinguish code registration from enabled LSPosed scope. If device access is unavailable, finish artifact verification and report the remaining installation step.
- Record build, install/restart, and runtime evidence separately. The user performs UI interactions; do not capture device screenshots or automate UI. Never turn build success or `HOOK_OK` into a claim of visual/audio correctness.

## Commit and cleanup

Trigger: a commit or cleanup request, not every implementation task.

- `.githooks/pre-commit` regenerates `DebugSettingsCatalog.kt` and `SettingsSearchIndex.kt`, stages them, and runs the architecture and hook-callback checks; enable it once per clone with `git config core.hooksPath .githooks`. Never hand-edit those two generated files.
- Inspect the final diff and selectively stage intended files; run `git diff --check` and `git diff --cached --check`. Commit with a Conventional Commit prefix, then report the hash and remaining status. Do not rerun passed tests solely because a commit was requested.
- For an authorized PR merge, reuse matching local build/test/lint and device evidence. Do not wait for a duplicate remote build unless branch protection or the user requires it; inspect available CI status and report pending checks accurately. A real failure still needs investigation.
- Choose the target branch before organizing PR commits. When linear history is requested, rebase onto that baseline and use GitHub rebase merge; avoid creating a temporary merge graph and then rebuilding it. Preserve contributor authorship and unrelated history.
- Keep local research in ignored `docs/` unless the user explicitly requests tracking it; do not force-add it as part of a general commit.
- Limit cleanup to requested items or disposable outputs created for this task. Do not infer deletion of pre-existing caches, research, branches, or uncommitted changes. Record any retained evidence needed for reproducibility before deleting task outputs.
