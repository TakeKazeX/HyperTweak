# HyperTweak task workflows

Read only the section the task needs. These supplement [AGENTS.md](../../AGENTS.md); they are not a checklist for every change.

## Choose validation by changed behavior

| Change or request | Checks |
| --- | --- |
| Research or review | Source-backed findings; no build. |
| Documentation or comments | Read the diff and links; no Gradle. |
| Ordinary Kotlin/Java logic | Compile, plus focused existing JVM tests. |
| UI or resources | Compile/resource build and `:app:lintDebug` (catches `StringFormatInvalid` and Compose issues that `lintVitalRelease` misses). |
| Hook registration, reflection, process routing, lifecycle | `:app:assembleRelease` (now depends on `:app:testDebugUnitTest` and `:app:lintDebug` to match CI); inspect retained DEX strings or keep rules when R8 can change behavior. |
| Dependencies, build config, R8 rules | `:app:testDebugUnitTest :app:lintDebug :app:assembleRelease`. |
| Architecture, hook infrastructure | Also `python3 .github/scripts/check_architecture.py`, `check_hook_callbacks.py`, and `python3 -m unittest discover -s .github/scripts -p 'test_check_*.py'`. |
| Retirement, host registrations, threads, coroutines | Also the device hot-reload leak check below. |
| Release readiness | [Formal release](#formal-release). |

Use `./gradlew`, one invocation for all selected tasks. Kotlin-only: `:app:compileDebugKotlin`; add `:app:compileDebugJavaWithJavac` for Java. Filter with `--tests '<pattern>'`. `BUILD_CHANNEL=stable` only for stable builds. Run slow commands (`./gradlew`, `jadx`, native harnesses) synchronously with an adequate timeout—never poll background progress with 1s `write_stdin`/`tail` loops, and check imports across touched main/test files before invoking Gradle. Fix failures the change caused; report unrelated ones.

**Hot-reload leak check**: `python3 .github/scripts/hot_reload_check.py --root-adbd rounds <apk>` (3 rounds, about 3 minutes; it moves on once each process logs its release, so a slow round with `unreleased=[...]` names the process that held on). Expect `RESULT: back to starting counts`, no reload errors, crashes or pid changes, and system_server, powerkeeper, xmsf and SystemUI back to their starting loader/DEX counts. Find a holder with `hot_reload_check.py heap <process>`; for SystemUI tell the user not to touch the phone first (the dump pauses SystemUI for seconds and a touch restarts it).

### Writing tests

Add a test only for non-trivial behavior that is pure enough to pin down, or for a real boundary: persisted or imported data, root/shell commands, network input, the native wire format, structural resolution against a host APK. One or two cases per file; extend an existing file first.

Do not test unreachable internal states (null or wrong-typed internal arguments, a throwing logger, a duplicated callback), constants or tables restated from source, a feature's lifecycle through fake hosts (`hook/base` and `runtime/settings` cover the contract once; the device covers the feature), or synthetic resolver fixtures per feature (`DexOperandIndexTest`, `HostSelectTest`, `HostMembersTest` cover structural resolution).

Host APK contract tests read the artifact from an environment variable and skip without it. A skip is not a pass when the task changes that hook.

## Build toolchain

Warnings fail the build (Kotlin `allWarningsAsErrors`, javac `-Werror`, native `-Werror`); fix the cause, suppress only at the site with a reason. Configuration Cache runs with `problems=fail`; fix incompatibilities rather than switching to warn. AGP stays on 9.5.x: 9.4.1 still calls `Configuration.setVisible`, deprecated by Gradle 9.8. After toolchain changes run the checks with `--warning-mode all`, then repeat to confirm cache reuse.

## Debug settings and diagnostics

See `docs/DEBUG_DIAGNOSTICS.md`. Run the settings and `DebugSettingTest` JVM tests, the script tests, `generate_debug_catalog.py --check`, and `sh -n` on `app/src/main/assets/diagnostics/collector.sh`. Device probes restore each setting's original explicit/absent state and tell a backend commit apart from a host effect.

## Feature recipes (Java/Kotlin hosts)

Contract tests need the verified host artifacts in environment variables. Probes under `app/src/test/android/` need `:app:assembleDebug` first, create no windows and leave settings alone. The user checks visible behavior, enable/disable, reset and hot reload.

| Feature | Checks |
| --- | --- |
| Stacked signal artwork | Icon JVM tests, `StatusBarPreviewModelTest`, `SignalArtworkGeometryTest` (goldens in `src/test/resources/signal-golden/`), `IconInfrastructureHostContractTest` (`SYSTEMUI_APK`). Atlas: `app/src/test/android/icon/atlas/render.py <debug-apk> --output ../reverse/icons/atlas.png` (`--baseline-apk` per-pixel, `--golden` exact). Renderer changes need per-pixel parity of every style × layout × level × weight × alpha between old and new debug APKs. Handover probes: `run_panel_glyph_probe.py <debug-apk> --output ../reverse/<dir>` with `--probe StackedArtworkReloadProbe` / `WifiActivityReloadProbe`. |
| Lockscreen airplane glyph | Icon tests and `IconInfrastructureHostContractTest`; `run_panel_glyph_probe.py --probe KeyguardAirplaneProbe` (again with `--large-font`), `--probe AirplaneEndpointProbe`, and `PanelGlyphProbe` after `LeftPanelMotion` changes. User: screen off/on, interrupted reversals. |
| Islands | Island JVM tests; `*TargetApkTest` with `SYSTEMUI_PLUGIN_APK` / `SYSTEMUI_APK` (in `NativeIslandTargetApkTest` the ordinary and tiny-screen admission methods share a signature). Probes: `IslandProgressRefreshProbe`, `TemplateWidthProbe`, `NativeMediaGeometryProbe`. |
| Native pickers | `PickerRerouteHostContractTest` with `PICKER_APK`, `PICKER_SERVICES`, `PICKER_MIUI_SERVICES`; inspect retained host strings and both scope declarations. Open picker windows must be reopened. |
| Copy Direct routing | `AicrPanelDispatchHostContractTest` (`AICR_APK`). Isolated probe: `:app:assembleContractProbe`, then `app/src/test/android/aicr/run_panel_dispatch_probe.py <AICR.apk> --module-apk <contractProbe.apk> --browsers <default> [others] --output ../reverse/research/<task>/probe`. The contractProbe APK keeps test-only reflection roots: never install or publish it. |
| Assistant widget catalog | `AndroidWidgetPickerApkTest` (`PERSONAL_ASSISTANT_APK`); native receiver changes also run `native_rule_settings_dispatch_test.cpp` under ASan/UBSan. |
| Back gesture | Back-gesture JVM suite, `ServerRecentsStatusReleaseTest`, `BackGesture0130HostContractTest` (SystemUI, services, Shell, `BACK_GESTURE_MIUI_SERVICES_JAR`). Native: `run_backgesture_0130_test.py [--return-home] <libapp_launcher.so> <libapp.so>` (the flag requires the launcher-owned preview targets, for 1029 and newer), `run_contextual_search_terminal_test.py`, and the status-query, IPC, owner, broadcast and Dart-state harnesses. Layer sampling must use a real up-swipe that starts a task transition. Check the Recents status bar with bar following on and off, and OPEN with Home preview off. |

## Native launcher recipes

Compiler flags for standalone harnesses come from `app/src/test/cpp/native_test_paths.py`. The portable suite is `python3 app/src/test/cpp/run_portable_native_tests.py` (ASan/UBSan, no artifacts; Linux CI adds `--include-linux-worker`). Host ELF and ABI checks are separate.

Most rules follow one pattern: compile `<rule>_target_test.cpp` with `dart_image.cpp`, `dart_target_spec.cpp`, `dart_targets.cpp` (and `dart_resolution_cache.cpp` where the rule uses it) under ASan/UBSan and run it against every stored `libapp.so`; then `run_<rule>_abi_test.py <NDK-clang>` executes the production assembly offline (Unicorn, pyelftools). Rules that persist settings also run `native_rule_settings_record_test.cpp` and `NativeSnapshotLedgerTest`.

| Rule | Extra checks and pitfalls |
| --- | --- |
| Dock glass | `dart_probe` for the `native_dock_*` families; ABI test again with `--context-slot 15`; `run_native_dock_context_test.py`. |
| Recents haptics | Exercise both notification-dispatch shapes (lazy instance, constant receiver). |
| Stacked folder | Shim pops the original frame before the Dart tail transfer; record schemas 1–7. |
| Icon size | `run_icon_scale_test.py <libapp.so>`, gate and scope ABI tests; run `icon_scale_gate_target_test.cpp` on a PT_LOAD-mapped Rust `libapp_launcher.so`. Check the live `GridConfig` iconSize, not the accepted value (the old Dart clamp may still limit it). Record stays 20 bytes in schema 9. |
| Icon theme | `run_icon_theme_test.py`, `run_icon_theme_abi_test.py`, `run_icon_theme_flow_test.py` against both compiler generations; JVM `LauncherIconTheme*`, `Native*`, `RuntimeSettings*`, `DebugSetting*`. The existing Dart observer does the refresh; no native thread calls Dart. Limits: `docs/launcher/DESKTOP_ICON_THEME.md`. |
| Rows/columns | `run_desktop_grid_test.py` (both compiler shapes) and all 12 ABI combinations. Frame callbacks keep primitives only, no IO, no Dart allocation. Compare live geometry and host x/y prefs after submission; a saved module setting is not host completion. Do not enable grid layouts as a delivery check. |
| Workspace loop, recents header, badge color, layout margins, folder launch close | Target test against every stored `libapp.so` plus the ABI test. Badge color also `NativeSnapshotLedgerTest` (FNV-1a vectors); badges already shown need a launcher restart after a toggle. |
| Widget stack, assistant widget shim | Target and ABI tests; widget stack also `run_dart_rule_cache_test.py`. |
| Opened-folder columns | `folder_columns_abi_test.cpp` + `.S` with the production `folder_columns_hook.S`. |
| Dart state observer / worker | `run_dart_state_abi_test.py <NDK-clang>`; `run_dart_state_worker_test.py --android-compiler <NDK-clang++>` (macOS lacks eventfd). |
| Return-home preview, island start pose | `run_return_home_preview_abi_test.py`, `run_island_spring_abi_test.py`, `run_return_home_handoff_test.py`. |
| Preparation, cache, remap | `run_dart_rule_cache_test.py <libapp.so>` and the runtime test below. |

**Settings transport**: a new launcher setting needs a never-used `kSettings` id, the `putExtra` in `NativeRuleStatePublisher`, the snapshot field and ledger slot, then `.github/scripts/check_native_settings_wire.py` and `run_native_settings_test.py`. Table, capture or receive-path changes need a trace comparison against the previous build (`Set*` stubs logging arguments, toggle each key, restart from persisted `rule_settings`).

**Runtime and dispatch order**: `run_native_rule_runtime_test.py` builds `native_rule_runtime_test.cpp` for `aarch64-linux-android35` with `-Wl,--wrap=dlopen -Wl,--wrap=dlclose`; it runs on the device only when device checks are requested. Changing rule-table rows or order arrays changes dispatch order, which that test does not see: diff a call trace (stub rules append their names, `pthread_create` wrapped) across all-off, each predicate alone and all-on against the previous build.

**Back-gesture IPC and broadcast**: `run_backgesture_ipc_test.py`, `run_backgesture_owner_test.py`, `run_backgesture_broadcast_test.py`, `run_backgesture_status_query_test.py`, `run_broadcast_transport_test.py`. Resolver changes also run `run_launcher_profile_target_test.py`. Protocol changes need both a SystemUI refresh and a launcher native refresh; Java hot reload cannot update a mapped payload.

## Reverse engineering

- Root `../reverse`; derived cache `../reverse/cache/<component>-<first-16-SHA-256>/` with `input/`, `jadx/`, `apktool/`, `SHA256SUMS`. Verify the full SHA-256 before first reuse in a task; the directory suffix alone is not verification.
- Prefer DexSQL for DEX class/method/string/caller queries and single-method smali to avoid full-APK decompilation when structural queries suffice. Use JADX (cached under `../reverse/cache/` or scoped to the target package/class, waiting for completion before searching its output) for complex Java control flow, and APKTool/smali for manifests, resources and doubtful decompilation. Run only what the question needs.
- Dated research is historical; an OTA invalidates affected signatures.

## Formal release

Only when the user asks for release readiness or an audit. Check version/tag collisions, scope registration against its presentation, the release diff and notes; run the full checks once; verify the signing certificate with `apksigner verify --print-certs`. Preparing a release does not authorize publishing it.

## CI

Branch CI runs the debug catalog and source guards, unit tests, lint and release packaging; Python tool tests when CI scripts or diagnostic assets change; the native sanitizer suite when native sources, native tests or the back-gesture Java sources change. Toolchain versions live in `app/build.gradle.kts` and `.github/actions/setup-android` installs them.

`ci.yml` moves the rolling `ci-latest` prerelease tag to the verified commit only after the monotonicity guard and the anonymous asset self-check pass; failed runs leave the tag alone. Patch tags are `vX.Y.Z-fix`, then `-fix1`, `-fix2`, matching `hypertweak.version`, with the previous tag as an ancestor. The release workflow fetches only `v*` tags so a moving CI tag cannot break it.

## Device delivery and commits

- Install the actual built APK with `adb install -r`; never change signing or channel to make it install. Use `:app:assembleDebug` during multi-round probes or UI/logic iteration when the device accepts it, and `:app:assembleRelease` for final delivery or whenever hook registration, reflection or R8 keep rules are involved. Report build, install and runtime evidence separately.
- `.githooks/pre-commit` regenerates `DebugSettingsCatalog.kt` and `SettingsSearchIndex.kt` and runs the source guards (`git config core.hooksPath .githooks` once per clone). Never hand-edit those two files.
- For an authorized PR merge, reuse local evidence instead of waiting for a duplicate remote build unless branch protection requires it. For linear history, rebase onto the target and use rebase merge; preserve authorship.
