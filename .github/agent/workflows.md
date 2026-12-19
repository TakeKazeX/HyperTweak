# HyperTweak task workflows

Read only the section the current task needs. These workflows supplement [AGENTS.md](../../AGENTS.md); they are not a checklist to run for every change.

## Choose validation by changed behavior

| Change or request | Applicable checks |
| --- | --- |
| Read-only research or review | Source-backed findings; no build. |
| Documentation or comments only | Inspect content, links, and diff; no Gradle tasks. |
| Ordinary Kotlin/Java logic | Relevant compilation and the focused existing JVM tests. |
| UI or resources | Relevant compilation/resource build; `:app:lintDebug` for Compose/UI-sensitive changes. |
| Hook registration, reflection, host/process routing, lifecycle, or compatibility | Relevant JVM tests plus `:app:assembleRelease`; inspect affected DEX symbols, retained constants, or keep rules when shrinking can change behavior. |
| Dependencies, build configuration, or R8 rules | `:app:testDebugUnitTest :app:lintDebug :app:assembleRelease`, plus checks specific to the changed build mechanism. |
| Formal release readiness | Full applicable test/lint/release checks plus the release section below. |

Run tasks with `./gradlew`. For Kotlin-only compilation use `:app:compileDebugKotlin`; include `:app:compileDebugJavaWithJavac` when Java is affected, or use `:app:assembleDebug` when a complete debug artifact is needed. Filter JVM tests with `:app:testDebugUnitTest --tests '<test-class-or-pattern>'` when the affected behavior is isolated. Combine selected tasks in one invocation. Use `BUILD_CHANNEL=stable` only for stable-channel builds.

Fix failures caused by the change and rerun the affected checks. Report unrelated failures instead of repairing them as part of the change.

### Writing tests

Add a test only when the behavior is non-trivial and pure enough to pin down, or crosses a real boundary: persisted or imported data, root/shell commands, network input, the native wire format, structural resolution against a host APK, or layout/scheduling math. Keep it to one or two cases per file; extend an existing test file before creating a new one.

Do not add tests for:
- states that typed internal code cannot reach, such as null or wrong-typed arguments to internal functions, a throwing logger, or a callback delivered twice;
- tables, constants, key lists or routing declarations restated from the source;
- a feature's sessions, leases, ownership or retirement driven through fake hosts. The shared lifecycle infrastructure (`hook/base`, `runtime/settings`) covers that contract once, and the device covers the feature;
- resolver fixtures per feature (renamed, missing or ambiguous synthetic graphs). `DexOperandIndexTest`, `HostSelectTest` and `HostMembersTest` cover structural resolution.

Host APK contract tests read the artifact from an environment variable and skip without it; a skipped contract is not a pass when the task changes that hook. Keep the positive resolution against the real artifact.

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
Run the settings and `DebugSettingTest` JVM tests, the Python script
tests below, `generate_debug_catalog.py --check`, and shell syntax validation for
`app/src/main/assets/diagnostics/collector.sh`. Release verification includes the provider
manifest entry, protocol strings and script asset. Device probes must restore each tested
setting's original explicit/absent state and distinguish backend commits from host effects.

## Feature validation recipes

### Stacked cellular signal artwork

- JVM: the icon tests under `hook/rules/systemui/icon` and `presentation/icon`, plus `StatusBarPreviewModelTest`. Set `SYSTEMUI_APK` to the verified SystemUI APK for `IconInfrastructureHostContractTest`.
- `SignalArtworkGeometryTest` reads the generated bar paths and the measured goldens in `src/test/resources/signal-golden/`.
- Release artifact: the DEX holds the `icon_stacked_signal_style` key and the old stacked compatibility key. The APK bundles no signal SVG assets or SVG library; `SignalBarArtwork` generates all artwork.
- Generate the named icon atlas after `:app:assembleDebug` with `python3 app/src/test/android/icon/atlas/render.py <debug-apk> --output ../reverse/icons/atlas.png`. Use `--baseline-apk <old-debug-apk>` for per-pixel signal comparisons and `--golden <accepted.png>` for an exact atlas comparison on the same device, font and OS. The probe uses the supplied APK's resources, checks both label rows and compares Duo with and without pre-recorded pictures. Use the matching compiled debug classes. Set `ANDROID_SERIAL` if needed.
- Renderer changes need pixel parity: draw every style × single/stacked × level × weight × alpha on the device with the old and new debug APKs (detached app_process) and compare alpha per pixel.
- Probes (build `:app:assembleDebug` first): `python3 app/src/test/android/icon/run_panel_glyph_probe.py <debug-apk> --output ../reverse/<probe-dir>` for stacked handover readiness; add `--probe StackedArtworkReloadProbe` for live artwork switches and `--probe WifiActivityReloadProbe` for the Wi-Fi activity/direction gate. The probes create no windows and leave device settings alone.
- The user checks both styles, the control-center handoff, enable/disable, reset/restore and upgrading existing hosts.

### Islands

- Run the island JVM suite. Set `SYSTEMUI_PLUGIN_APK` / `SYSTEMUI_APK` for the `*TargetApkTest` contracts. In `NativeIslandTargetApkTest`, the ordinary and tiny-screen admission methods share a signature; the contract tells them apart.
- Detached probes for Android template/relayout behavior: `IslandProgressRefreshProbe`, `TemplateWidthProbe`, `NativeMediaGeometryProbe`.
- Device delivery reads the raw slot/registry/queue diagnostic; the user judges the visible result.

### Lockscreen airplane glyph handover

- JVM: the icon tests, and `IconInfrastructureHostContractTest` with `SYSTEMUI_APK`. Build debug and release and run lint.
- Probes: `run_panel_glyph_probe.py <debug-apk> --probe KeyguardAirplaneProbe --output ../reverse/<probe-dir>`, repeated with `--large-font` (48px ink in a fixed 40×32 label); `--probe AirplaneEndpointProbe` for native filter/tint invalidation and left/Duo preemption; `PanelGlyphProbe` after shared `LeftPanelMotion` changes.
- The user checks screen off/on, label↔Duo/left/native movement and interrupted reversals, live changes, disable/reset and hot reload.

### Native photo/file pickers

- Set `PICKER_APK`, `PICKER_SERVICES` and `PICKER_MIUI_SERVICES` to the verified Photopicker APK, services.jar and miui-services.jar for `PickerRerouteHostContractTest`.
- After the release build, inspect the retained host class/method strings and both scope declarations.
- The user checks new media/file requests, Hyper browse, disable, reset and module upgrade. Existing picker windows must be reopened.

### Copy Direct browser routing

- Set `AICR_APK` to the verified AI engine APK for `AicrPanelDispatchHostContractTest`.
- Isolated probe: build `:app:assembleContractProbe`, then run `python3 app/src/test/android/aicr/run_panel_dispatch_probe.py <local-AICR.apk> --module-apk <contractProbe-HyperTweak.apk> --browsers <current-default-package> [other-installed-browser-packages] --output ../reverse/research/<task>/probe`. It runs production rewriting and the installed `BubbleView` binder in an isolated ART process, and reports the installed browser catalog.
- The contractProbe variant keeps test-only reflection roots (`src/test/android/aicr/`) and its R8 output differs from release. Never install or publish it; check the release artifact and device logs separately.
- The probe loads the module with a boot-parent loader, because sharing the host parent collides with independently obfuscated class names. It initializes the system font map itself, because app_process skips application bootstrap.

### Assistant widget catalog

Set `PERSONAL_ASSISTANT_APK` to the verified assistant APK for `AndroidWidgetPickerApkTest`. Native receiver dispatch changes also run `native_rule_settings_dispatch_test.cpp` under ASan/UBSan.

## Native launcher rules

Standalone native compiler commands must include the NativeRules root plus `platform`, `dart`, `host_runtime`, `hosts/miuihome` and its `resolver`, `rules`, `runtime` and `transport` subdirectories; Python runners share these flags via `app/src/test/cpp/native_test_paths.py`. Portable native ownership/IPC/transport checks run through `python3 app/src/test/cpp/run_portable_native_tests.py` (ASan/UBSan, no target artifacts). Linux CI adds `--include-linux-worker` for eventfd/fork/remap tests; on macOS use the Android compiler/Bionic worker command below when device checks are requested. Host APK/ELF and assembly ABI checks are selected separately.

Most rule recipes below follow the same pattern: compile `<rule>_target_test.cpp` with `dart_image.cpp`, `dart_target_spec.cpp` and `dart_targets.cpp` (plus `dart_resolution_cache.cpp` where noted) under ASan/UBSan and run it against every stored `libapp.so`; then run `run_<rule>_abi_test.py <NDK-clang>` with Unicorn and pyelftools to execute the production assembly offline.

### Native Dock glass

- Run `dart_probe` on the current Launcher snapshot for the `native_dock_glass`, `native_dock_route`, `native_dock_refresh` and `native_dock_interaction` families.
- `python3 app/src/test/cpp/run_native_dock_abi_test.py <NDK-clang>`, again with `--context-slot 15`, and `run_native_dock_context_test.py` under ASan/UBSan.
- Geometry persistence: `native_rule_settings_record_test.cpp` and `NativeSnapshotLedgerTest`.
- The user checks Launcher visibility, icon launch/return, long press, drag and persistence, lock/resume and live disable.

### Dart state observer

```sh
python3 app/src/test/cpp/run_dart_state_abi_test.py /absolute/path/to/NDK-clang
```

The user checks recent-task exit and the next gesture.

### Recent-task card haptics

- Compile `recents_haptic_policy_test.cpp` and `recents_haptic_rule_test.cpp` (the latter with the Dart sources) and pass the rule test a verified `libapp.so`. Run `run_recents_haptic_abi_test.py <NDK-clang>`.
- Notification dispatch discovery has a lazy-instance shape and a constant-receiver shape; exercise both.
- The user checks card-switch timing and haptic strength.

### Stacked-folder preview

- `folder_stack_rule_test.cpp` (with `dart_resolution_cache.cpp`) against the verified snapshot, and `run_folder_stack_abi_test.py <NDK-clang>`. The shim pops the original frame before the Dart tail transfer.
- `native_rule_settings_record_test.cpp` for persisted schemas 1–7.
- The user checks preview refresh timing, opening/closing, clicks and drag/drop.

### Desktop icon size

- `python3 app/src/test/cpp/run_icon_scale_test.py /absolute/path/to/verified/libapp.so` under ASan/UBSan, plus `run_icon_scale_gate_abi_test.py <NDK-clang>` and `run_icon_scale_scope_abi_test.py <NDK-clang>`.
- Run `icon_scale_gate_target_test.cpp` against an ELF PT_LOAD-mapped copy of the matching Rust `libapp_launcher.so` and record its full hash.
- The old scheduler tail-transfer harness is legacy ABI coverage only: the production frame callback observes geometry and never dispatches the old setter.
- Check the real active `GridConfig` iconSize, not the accepted API value: the provider cache can change while the old Dart clamp still limits the rendered size.
- The native record stays 20 bytes in schema 9. Schemas 1–7 migrate with the grid override absent, 1–6 with the size override absent, 1–8 with icon-theme overrides absent; schemas 7–9 carry a full-width checksum.
- Release artifact: `home_icon_size_percent`, `hypertweak_rule_icon_percent` and the JNI V1–V5 exports.
- The preview is approximate; row/column controls stay drafts until Confirm submits through the native grid bridge.
- The user checks ordinary/theme/Dock/folder sizes, disable, reset/restore, cold start and orientation.

### Desktop icon theme

- `run_icon_theme_test.py <verified-libapp.so>` against both the older split enable/color comparator and the newer combined-change compiler graph; `run_icon_theme_abi_test.py <NDK-clang>`; `run_icon_theme_flow_test.py <NDK-clang> <verified-libapp.so>` for both compiler generations. Also `run_icon_scale_test.py` and `run_icon_scale_abi_test.py` for the shared observer-adoption frame.
- JVM: `LauncherIconTheme*`, `Native*`, `RuntimeSettings*`, `DebugSetting*`. Regenerate the debug catalog after settings changes.
- Automatic night icon refresh was removed after failed device acceptance. Retired schema-9 bit 21 migrates away without altering theme modes; a saved array may carry a fifteenth value, which restore ignores.
- SystemUI journals the original host Settings values before writing. The existing Dart observer performs the refresh; no native thread calls Dart.
- Activate the HYOS spawner's new payload, then inspect the mapped APK and runtime identity. The user checks icon colors, theme-source coverage and brightness transitions. Scope and shape limits: `docs/launcher/DESKTOP_ICON_THEME.md`.

### Desktop rows/columns

- `run_desktop_grid_test.py <verified-libapp.so>` under ASan/UBSan against both the original and rewritten compiler shapes, and `run_desktop_grid_abi_test.py <NDK-clang>` (all 12 combinations). Also `run_icon_scale_abi_test.py` and, on a connected device, `run_native_rule_runtime_test.py <NDK-clang++>`.
- The x/y copy step is decoded from the `copyWith` idiom (null check, SMI untag or boxed load, frame spill, later store), not from a whole-function word pattern; the y field follows x by 8.
- Preparation decodes on the worker. Frame callbacks keep only primitives, do no IO and allocate no Dart objects.
- A persisted module setting is not host completion: compare live geometry and the host x/y preferences after native submission. The DB-layout marker can keep its old suffix after a stock save; that is not a rollback trigger.
- Release artifact: `home_grid_layout`, schemas 8–9.
- The user checks database contents, widgets, orientation, cold start, upgrade and restoring the original layout. Do not enable grid layouts as a delivery check.

### Preparation, cache and remap

```sh
python3 app/src/test/cpp/run_dart_rule_cache_test.py /absolute/path/to/verified/libapp.so
```

Worker preparation changes also run the Bionic runtime test under [Eventfd worker and loader callbacks](#eventfd-worker-and-loader-callbacks).

### Desktop workspace loop scrolling

- `workspace_loop_target_test.cpp` against every stored `libapp.so` (801030308 and 9239), and `run_workspace_loop_abi_test.py <NDK-clang>`.
- The user checks a slow drag and a fast flick past the last page, a small bounce that stays on the last page, deleting the empty last screen while on it, entering and leaving edit mode on the last page, and live disable.

### Recents card header layout

- `recents_header_target_test.cpp` against every stored `libapp.so` (801030308 and 9239); changed hook bytes stay resolved but unverified. Then `run_recents_header_abi_test.py <NDK-clang>`.
- The user checks each switch alone and all together with live toggling, opening and closing an app from recents (hero flight header), a locked task, landscape and split-screen cards, and whether centering looks off by the asymmetric padding.

### Notification badges follow the icon color

- `badge_color_target_test.cpp` against every stored `libapp.so`; the model field is decoded, not assumed. Then `run_badge_color_abi_test.py <NDK-clang>`, and `NativeSnapshotLedgerTest` for the setting slot and the FNV-1a vectors shared with native.
- Device: turn the switch on and restart the launcher. Badges on the desktop and inside folders take each app's color and the number stays readable; a folder's own badge keeps the host color. New or changed counts recolor without a restart; badges already shown need a restart after a toggle or table change.
- Logs: `badge colour installed`, `badge colour table applied entries=N` (launcher), `LauncherBadges: badge colour table sent` (SystemUI). `launcher-kit mem hypertweak_badge_color_hits --size 16` shows lookups and recolors.

### Launcher layout margins

- `launcher_margin_target_test.cpp` against every stored `libapp.so`: one padding block and one hotseat getter each.
- `dart_probe` on a copy with both windows filled with `0xa5`: every other target resolves unchanged.
- `run_desktop_grid_test.py`, `run_icon_scale_test.py`, `native_rule_settings_record_test.cpp` (layout margins record) and `NativeSnapshotLedgerTest` (slot 25).
- Device: a nonzero offset logs `launcher margin hooks installed padding=0x… hotseat=0x… resume=0x…`; with no grid requested, `desktop grid ComputePipeline hooks installed` still follows. Each slider change logs `desktop grid layout reload dispatched`. `launcher-kit mem hypertweak_launcher_margin --size 48 --as top:f64@0,lift:f64@8,drop:f64@24,seen:f64@40` shows the published offsets and the last host Dock margin. The user checks the visible movement.

### Close folder on app launch

- `folder_launch_close_target_test.cpp` against every stored `libapp.so`, `check_native_settings_wire.py` (setting id 19), `native_rule_settings_record_test.cpp` (legacy bit 30) and `NativeSnapshotLedgerTest` (slot 24).
- Device: turning the switch on logs `folder launch close gate installed gate=0x… open=0x… close=0x… resume=0x…`; off logs `folder launch close gate restored`. Launching an app from an open folder logs the host's own `AppIconRemoteClick handleRemoteClick: laptop mode, close opened folder on app launch` under the `flutter` tag, even outside laptop mode.
- The user checks launch and return animations, folders in the Dock, the big-folder large icon (unchanged) and laptop mode (unchanged).

### Android widget stack

- `widget_stack_target_test.cpp` (with `dart_resolution_cache.cpp`) against the verified snapshot, `run_widget_stack_abi_test.py <NDK-clang>`, and `run_dart_rule_cache_test.py`.
- The user checks provider binding, RemoteViews rendering, card paging, drag/dissolve and restart recovery.

### Assistant widget shim

- `assistant_widget_target_test.cpp` against the verified snapshot and `run_assistant_widget_abi_test.py <NDK-clang>`.
- The user checks widget binding, placement, RemoteViews updates and restart restoration.

### Back gesture 0.16.2 features

Include `ServerRecentsStatusReleaseTest` and verify the Recents status bar
opt-in with bar following both enabled and disabled. Check OPEN progress with Home preview off.

- `BackGesture0130HostContractTest` with the current SystemUI, services and Shell inputs, plus `BACK_GESTURE_MIUI_SERVICES_JAR` for the state-6/state-10 status and navigation split. Run the back-gesture JVM suite.
- Native: `run_backgesture_0130_test.py <libapp_launcher.so> <libapp.so>` under ASan/UBSan, `run_contextual_search_terminal_test.py`, the status-query, IPC, owner and broadcast harnesses, and the Dart-state ABI harness. The Home action assembly runs with the upstream `contextual_home_action_test` sources.
- On-device layer sampling compares the first and later real up-swipes. An injected swipe that starts no task transition does not count as the first case.
- The user checks held/released/cancelled OPEN, off-band touch delivery, bar appearance and preview handoff.

### Back-gesture status query and receiver

Run `python3 app/src/test/cpp/run_backgesture_status_query_test.py`. The receiver captures borrowed Intent data before forwarding and replies only after the original callback succeeds.

### Broadcast transport and publication receipts

Run `python3 app/src/test/cpp/run_broadcast_transport_test.py` (`run_owned_rstring_test.py` is a compatibility entry for the same tests). Run the status-query, GOT-chain, owner and IPC harnesses when their integration changes; state-observer changes also need the Dart state ABI test.

### Native settings

To add a launcher setting:
1. Add a `kSettings` row with a new, never-used id.
2. Add the matching `putExtra` in `NativeRuleStatePublisher`, the snapshot field and its ledger slot.
3. Run `.github/scripts/check_native_settings_wire.py`.

Run `run_native_settings_test.py` (part of the portable suite).

A change to the settings table, capture or runtime receive path needs a settings trace parity against the previous build: use the rule-table harness approach with `Set*` stubs logging their arguments, toggle each key live, then restart from the persisted `rule_settings`.

### Eventfd worker and loader callbacks

`run_native_rule_runtime_test.py` compiles `app/src/test/cpp/native_rule_runtime_test.cpp` with `native_rule_runtime.cpp` and `hosts/miuihome/rules/launcher_rule_table.cpp` using the installed Android NDK `clang++`, `--target=aarch64-linux-android35`, `-std=c++17`, `-static-libstdc++`, the NativeRules include directories and `-Wl,--wrap=dlopen -Wl,--wrap=dlclose`. With device verification requested, run the executable in `/data/local/tmp` and remove it afterward.

A change to the rule table's rows or order arrays changes dispatch order, which the runtime test does not check. Compare a call trace instead: include the runtime TU in a harness whose rule stubs append their names, wrap `pthread_create` so no worker races the harness, and drive `Prepare()`, `ApplyPreparedNativeRules()`, `ResetNativeRuleRuntimeAfterFork()` and the four entry-TU dispatchers with all rules off, each predicate alone and all on. Diff the call lines against the previous commit's build; predicates are pure, so compare those as sets.

### Dart publication worker and observer retirement

Run `python3 app/src/test/cpp/run_dart_state_worker_test.py --android-compiler <NDK-clang++>` when device verification is requested; the runner removes its device executable. Linux can run the same harness with ASan/UBSan by omitting the compiler; macOS lacks eventfd and needs the Android path.

### Opened-folder column shim

Compile and run `app/src/test/cpp/folder_columns_abi_test.cpp`, `folder_columns_abi_test.S` and the actual `folder_columns_hook.S` with the same Android NDK target and static runtime. The user checks folder open/close, Home return and the preview.

### Back-gesture IPC

Run `python3 app/src/test/cpp/run_backgesture_ipc_test.py`, `run_backgesture_owner_test.py` and `run_backgesture_broadcast_test.py`, plus the back-gesture JVM/host contracts and a release build. Broadcast-metadata resolver changes also run `run_launcher_profile_target_test.py` against the verified launcher ELF. Protocol namespace changes need both a SystemUI Java refresh and a launcher native refresh: Java hot reload cannot update a mapped native payload.

## Reverse engineering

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
- Report readiness, blockers, and pending manual acceptance.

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
Patch tags start with `vX.Y.Z-fix` and continue with `-fix1`, `-fix2`, etc.
Match `hypertweak.version` exactly and keep the previous tag as an ancestor.
Each patch gets a higher commit count and a stable Release with the APK as
its only uploaded file. Both channels embed update metadata in the body.
The next successful rolling publication removes the obsolete attachment.

The formal release workflow fetches only `v*` tags for its changelog so a rolling
CI tag moving during the build cannot cause a tag-fetch rejection.

## Device delivery

Trigger: implementation changes under AGENTS.md standing delivery authorization, or requested installation/device verification. Honor explicit no-install and review-before-delivery instructions; reuse authorization throughout the delivery.

- Identify the actual APK, requested channel, signing compatibility, connected device, and affected packages. Do not guess an artifact filename or change the signing/channel to make installation succeed.
- Install with `adb install -r app/build/outputs/apk/release/<actual-apk>` for the requested release artifact.
- Restart affected app processes as appropriate. Services and system processes may require a different restart mechanism; do not infer permission to reboot the device from a routine app install request.
- Check relevant logs/state; code registration is not the same as an enabled LSPosed scope. Without device access, report the remaining installation step.
- Report build, install/restart, and runtime evidence separately.

## Commit and cleanup

Trigger: a commit or cleanup request, not every implementation task.

- `.githooks/pre-commit` regenerates `DebugSettingsCatalog.kt` and `SettingsSearchIndex.kt`, stages them, and runs the architecture and hook-callback checks; enable it once per clone with `git config core.hooksPath .githooks`. Never hand-edit those two generated files.
- Inspect the final diff and selectively stage intended files; run `git diff --check` and `git diff --cached --check`. Commit with a Conventional Commit prefix, then report the hash and remaining status. Do not rerun passed tests solely because a commit was requested.
- For an authorized PR merge, reuse matching local build/test/lint and device evidence. Do not wait for a duplicate remote build unless branch protection or the user requires it; inspect available CI status and report pending checks accurately. A real failure still needs investigation.
- Choose the target branch before organizing PR commits. When linear history is requested, rebase onto that baseline and use GitHub rebase merge; avoid creating a temporary merge graph and then rebuilding it. Preserve contributor authorship and unrelated history.
- Keep local research in ignored `docs/` unless the user explicitly requests tracking it; do not force-add it as part of a general commit.
- Limit cleanup to requested items or disposable outputs created for this task. Do not infer deletion of pre-existing caches, research, branches, or uncommitted changes. Record any retained evidence needed for reproducibility before deleting task outputs.
