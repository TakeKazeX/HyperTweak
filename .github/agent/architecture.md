# Architecture reference

Cross-cutting structure and the shared settings, lifecycle, DEX and logging infrastructure. Feature internals live in [features](features.md). Each rule below exists because breaking it failed on a device; the reason is given so you can judge edge cases instead of copying patterns.

## Build and packaging

- Build facts (plugins, SDKs, Java level, dependencies, signing, shrinking) live in `build.gradle.kts`, `app/build.gradle.kts`, `gradle.properties` and the wrapper. Release may fall back to debug signing without the keystore.
- Release compresses DEX in the APK and keeps native libraries uncompressed and page-aligned for injection. The final resource-encoding hook follows the pinned AGP task contract; recheck it on AGP upgrades.
- Production R8 rules hold no test roots. `assembleContractProbe` adds them for the AICR probe; never install or publish that APK.

## Source map

Kotlin sources are under `app/src/main/kotlin/com/takekazex/hypertweak/` (map in [CLAUDE.md](../../CLAUDE.md)).

- **Layering** is enforced by `.github/scripts/check_architecture.py`: hook infrastructure (hook root, `base`, `runtime`, `preferences`, `nativebridge`, `logging`) never references `rules`; feature families reference only `rules.shared` plus the `FEATURE_COLLABORATIONS` allowlist; UI never imports `hook.rules` or `Preferences`.
- **Process entry.** `HookEntry` keeps only the LSPosed callbacks. Per generation it composes `HookProcessState`, `ProcessSettings` (remote preferences, live-settings dispatch, native publication), `PackageHookDispatcher` (hook plans, one DEX session per package dispatch) and `HotReloadOrchestrator`. `ProcessLifecycleHooks` decides which hookers run at process/context/hot-reload boundaries, so `HookEntry` imports no feature.
- **Process scope.** Narrow a hooker to fewer processes only after checking where its targets run (the host manifest's `android:process`), never from zero hit counts. Settings `:remote` hosts only services, receivers and `WifiProvider`; Security Center's remote services read some static gates, so those hookers stay process-wide.
- **App process.** `ui/app/` owns the Compose shell; pages get storage through `LocalAppSettingsStore` (backed by `app/PreferencesAppSettings`) and services through `LocalAppServices` (`app/DefaultAppServices`). Multi-key UI writes live in `app/FeatureSettingsWriters`.
- **Shared contracts.** `settings/contract/` holds storage-independent keys, defaults and policies used by both UI and hooks. `presentation/` holds rendering math shared by previews and hooks, with no hook registration.

## Settings

### AppFunctions

`app/functions` exposes settings to on-device assistants. AndroidX KSP generates the bound service and
`assets/hypertweak_settings.xml`; keep the manifest properties aligned with the generated file. The KDoc of
`SettingsFunctions` and its data classes is the schema the assistant reads, so write it for that reader.

- **Catalog**: run `generate_debug_catalog.py`, then `generate_search_index.py`, which calls
  `generate_function_bindings.py` to join each row's bound state or explicit key to the typed inventory and emit
  `FunctionBindings.kt` (never hand-edit). Custom editors use its reviewed helper mappings, including the group
  shown in `path`. Icon slots and control center cards reuse the UI catalogs.
- **Values**: `FunctionValues.kt` holds types, domains and the interactive-only list. Every choice needs labels:
  plain dropdowns are detected, others go in `FunctionOptions.kt`. A token must mean what the page says (the power
  key's 0 is `system`, not `disabled`). `requirements()` mirrors the pages' `enabled`/expandable conditions; update
  it when a row gains a parent switch. Never forward arbitrary keys, privileged actions or backup data.
- **Writes**: `FunctionEdits.kt` maps related controls to one revision-checked patch, including migrations and
  sibling-preserving field edits.
- **Effect**: `setSetting` collects host receipts. While `RuntimeSettingsReceipts.collect` runs, snapshots carry a
  receipt flag; each host answers with `RUNTIME_SETTINGS_APPLIED` once `SettingsReloadDispatcher` has settled,
  listing failed groups. UI writes request none. A receipt proves that the participants ran, not the visible result.
  The launcher's native payload never answers, so its keys stay `unconfirmed`.
- **Search**: `FunctionSearch` scores partial matches in the device language, English and Chinese. Add everyday
  words to `SYNONYMS`. The in-app search keeps its exact matching.

Check on device with `adb shell cmd app_function list-app-functions --package com.takekazex.hypertweak` and
`execute-app-function` (IDs start with `com.takekazex.hypertweak.app.functions.SettingsFunctions#`). Undo test writes
with `previousValue`, and do not send the PendingIntent from `openSetting`.

### Storage and delivery

- **`Preferences`** is the runtime read and acknowledged-write boundary. Its member list is frozen (`check_hook_callbacks.py` / `PREFERENCES_API`). Logic that interprets several keys (migration, coercion) goes in a `<Feature>Prefs` object in `hook/preferences/`; the guard checks the name and that `hook/rules` reads it only inside a `hookSetting` capture.
- **`hookSetting(default) { ... }`** slots are volatile values refreshed by the snapshot listener before live effects run. Never read storage under registry locks or under a hooker's monitor.
- **Synchronous commits** that need the result go through `util/storage/commitEdit`. KTX `edit(commit = true)` returns Unit and drops a rejection.
- **Groups.** `RuntimeSettingsGroups` / `RuntimeSettingsDefinitions` declare each group's target processes and owned keys (`strict` = must be Boolean). `SettingsMutationWriter` serializes writes; `RuntimeSettingsSignal` publishes acknowledged subsets; receivers deliver scoped snapshots to `SettingsReloadDispatcher`.
- **Host baseline.** At preferences init a host seeds its ledger from the daemon copy (`RuntimeSettingsStore.seed`); every acknowledged commit writes owned values and `runtime_settings_revision` in one editor. While the ledger revision is current, attach and boot send no request, because each request can cold-start the module process, which HyperOS counts as an auto-start.
- **Backups** are v2 JSON grouped by type (v1 still imports); metadata never enters the restore map and explicit defaults stay explicit.
- **Framework-wide hooks** have one owner each: `ViewVisibilityRouter` (SystemUI visibility/alpha), `ResourceValueRouter` (SystemUI `Resources` getters, subscribed per entry name while a switch is on). Never add a second hook on those framework methods.

### Live settings dispatch

- A participant re-applies its group on living hosts and returns `true` when done. `false` is retried a few times (about 1 s); return `true` whenever there is nothing this process can do yet (hooker not installed, targets not resolved), because installation applies the current settings itself.
- Snapshots carry their changed keys, so a group owning several hooks routes each key to the hooker that applies it.
- **Switch-gated hookers** (`installPolicy = WHEN_ENABLED`, `isFeatureEnabled()` = OR of master switches) install no hook, deopt or DEX scan while off. The dispatcher enables newly-on hookers before participants run and retires newly-off ones after, so the participant restores native rendering while hooks are still attached. The same singleton is re-enabled later in the same loader: `onPrepareHotReload` must not destroy what only `init` recreates.
- Do not gate a hooker whose disable path is an asynchronous restoration that retirement would cancel (ForceScreenshot, GestureBarTransition, ForceSplitScreen), or one that restores a persisted host setting while off (CircleToSearchGesture, DefaultAssistant).

## Hooks

- **DSL.** `BaseHooker.hook {}` installs through `hook/base/HookDsl.kt` (ported from EzHookTool 1.3.1, chain contract in `HookDslTest`). A failing callback is caught by the dispatcher, counted per hook id and falls back to the unmodified original; callback bodies do not wrap themselves in `runCatching`. Optional steps use `HookFailurePolicy.open`; repeated failures are rate-limited by `FailureLogBudget`.
- **Dropped failures** are legitimate only on cleanup, hot-reload and restore paths: `ignoreFailure { }`. `check_architecture.py` caps discarded `runCatching`/`ignoreFailure` in hook code; the cap may only fall.
- **Member selection.** `HostSelect` returns a member only when exactly one matches, otherwise null with a `HostSelect ambiguous` log. Walk an inherited target's hierarchy explicitly to the declaring level. Reflection goes through `HostAccess` / `HostMembers` (cached by actual `Class` identity, full signatures, explicit `accessible`); never cache live host values there.
- **Bundled class names.** R8 renames the module's own `kotlin`/`kotlinx`/`androidx` copies and rewrites matching string literals, so a host lookup by such a name asks for the obfuscated name. Pass these names through `HostClass` (pinned in `proguard-rules.pro`); the guard rejects direct forms. Verify on the release artifact.
- **Cold start.** On a cold start `onHook` runs inside `LoadedApk.createAppFactory`, before the Application exists. Only look up classes and members there; never call host singletons. A failed static initializer leaves the class erroneous for the host itself (a SystemUI boot loop from `miui.telephony.TelephonyManager.getDefault()`). Verify a new hooker with one cold start, not only hot reloads.
- **Deoptimization.** `deoptimize(m)` does not undo inlining of `m` into callers. Deoptimize the compiled caller that inlines a hooked method, and only after oatdump shows it (`--dump:code_info_stack_maps`, map `InlineInfo` rows); a DEX call graph cannot show inlining. Removing a deopt only takes effect in a new process. The ~250 older self-deopts on cold paths stay unless simpleperf shows one hot.
- **system_server receivers.** `RestartBroadcastHooker` refuses the `android` context: a receiver there runs on system_server's looper, and an escaped exception rebooted the device. Host receivers extend `ModuleBroadcastReceiver`, which resets the extras loader (system_server keeps delivered Intents in its broadcast history).
- **Hit counters.** `am broadcast -a com.takekazex.hypertweak.action.DUMP_HOOK_HITS [--ez reset true]` logs per-hook hit counts under `HookHits`. Use it to choose hot paths or narrow scope, never as proof of visible behavior.

## DEX targets

- Consumers use `DexRuntime` and `BaseHooker.prepareDexTargets` / `prepareDexContract`; nothing outside `hook/base` touches `DexKitManager`. Install callbacks (host main thread at start, binder thread on hot reload) replay a cached contract synchronously; a miss queues the scan on the worker and publishes `install` on main.
- **Never scan or hash on the main thread.** A cache-only resolve on main returns a miss for a cold APK identity instead of hashing a 50–350 MB APK. A scan on an install thread logs `scanned on install thread` unless wrapped in `DexRuntime.synchronousScan(reason)` (only Camera's config gates, which must hook before the host's provider reads them).
- **APK identity** revalidates by kernel stat; `ApkDigestStore` persists each APK's SHA-256 per host so process starts never re-read the APK.
- **Sibling processes** of one host do not scan the same feature or hash the same APK at once: `HostFileLock` (POSIX record lock, per-file in-process lock in front of it, 30 s give-up, never taken on main). After 500 ms of waiting the thread closes its idle DexKit bridge, because an open bridge blocks hot reload.
- `DexOperandIndex` decodes with `Opcodes.forApi(36)`. dexlib2's default is API 20 and misreads DEX 038/039 opcodes, which broke framework.jar and AICR walks.
- Whole-APK caller scans compare member names before building descriptors (`DexOperandIndex.callers`, `CallTargets.matches`); building every descriptor made a cold Security Center resolution take 12 s.
- `prepareLowPriorityDexTargets` queues behind normal preparation (GameBooster yields to the sidebar Dock).

## Lifecycle and hot reload

- **Transient state** uses the `BaseHooker.generation*` helpers: `generationState` resets after host cleanup, `generationResource` clears under its own monitor, `generationMainResource` retires UI collections on main. Host inputs use `generationMainHandler`, `generationWorker`, `generationScope`, `generationRegistration`, `generationObserver`, `generationReceiver`; they are released before `onPrepareHotReload` and refuse registrations between retirement and reinstall. Ordered restoration that needs an input still attached stays in `onPrepareHotReload`.
- **Living-host recovery** is declared next to its feature with `hostRecovery(...)`; `StatusIconHotReloadRecovery` dispatches SystemUI phases. Never add a central per-feature recovery list. The same recovery runs when a switch turns on live, so it is not upgrade-only code. Living views come from `HostViews` (`roots`/`all`/`find`/`tree`); `check_architecture.py` rejects `WindowInspector` or reflective `WindowManagerGlobal` in `hook/rules`.
- **Saved hand-over state** must contain only hosts that are still live: the list is a strong reference, so a dead view carried once is carried forever (left icons once reached 38 roots).
- **Receivers registered from application attach** go through `HostApplicationContext.whenPublished`; before the Application is published a registration is keyed on the bare `ContextImpl` and cannot be unregistered.
- **Retirement commit boundary** (`HotReloadRetirement`): preflight (state capture, saved-state publication) may reject replacement; once cleanup starts, every step runs and the next generation is accepted even if one step fails.

### Generation memory

Each generation is about 12 MB of in-memory DEX and is freed only when nothing in the host reaches its loader. Known pins, each of which happened:

- a module value in a host `ClassValue` (use `RetiringClassValue`, retired last by `GenerationRetirement`);
- a live module thread. Hook code uses `HookDispatchers.IO` and `HookExecutors.serial` / `generationWorker` (idle threads exit, no Cleaner action); the guard rejects `Dispatchers.IO/Default` and `Executors` factories in hook code, because the bundled kotlinx scheduler never retires its workers and terminating it crashes later dispatches;
- a module `Class` or loader key in a host cache, including `Parcel`'s CREATOR maps (`HostClassCaches.purge`);
- a host callback registered late by a retiring generation's still-firing hooks (register through `generation*` helpers, or check `generationRetired` on the cleanup's thread);
- a delivered Intent's extras loader (`ModuleBroadcastReceiver`), a module binder in a cross-process cycle, a module `View` left in a host tree.

Even after the loader unloads, ART can keep the DEX mapped. `RetiredDexFiles` hands the retired `DexFile`s and a `PhantomReference` to the loader to the replacement, which closes them only after the loader is collected and two further GCs have completed. Closing earlier crashed system_server (`defineClassNative`, `ResetSingleImplementationInHierarchy`). A refused close is never retried. The worker forces spaced full GCs within a per-generation budget, because idle hosts can go an hour without one.

Check long-lived hosts with `.github/scripts/hot_reload_check.py rounds <apk>` (a leak grows by one generation per round) and find holders with `hot_reload_check.py heap <process>`. One boot generation per process held by LSPosed's own table is expected.

## Logging

- `DebugLog` owns severity, bounded dispatch and repeat suppression; `LogRecord`/`LogCodec` is the wire format. DEBUG for registration, resolution and per-frame detail; INFO for meaningful state changes. Never pick a severity from words in the message.
- Gate expensive diagnostics with `DebugLog.isEnabled` or the inline `d(scope) { }`; never gate functional state updates by log level.
- App records live in `AppLogStore`; the log page merges them with `LsposedLogReader` (root, four newest module files, size-capped). One global log level applies to the app and every injected process.

## Runtime performance

- Per-frame paths compare before writing `View` visibility/alpha (framework-hooked, every call pays the hook chain) and stay allocation-free.
- Background owners (stacked artwork worker, Preferences/root/log executors, battery monitor) exist only while their feature needs them and release idle threads after 30 s.
- Measure with `simpleperf -e instructions` after warm-up, and check the interpreted share first: after many hot reloads a pinned host runs module code interpreted and the numbers mean nothing.
