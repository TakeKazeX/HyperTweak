# Native payload reference

The launcher native payload (`app/src/main/cpp/NativeRules/`): structure, structural Dart resolution, settings delivery and per-rule contracts. Validation recipes are in [workflows.md](workflows.md#native-launcher-recipes). Read the code for mechanics; this file keeps constraints, pitfalls and host limits.

## Payload overview

- `libhypertweak_native.so` builds from `app/CMakeLists.txt`; LSPosed injects it via `META-INF/xposed/native_init.list` and calls the upstream entry `hosts/miuihome/miui_home_native_hook.cpp`. Lifecycle, AOT state hooks, remap repair, fork reset and the LSPlt backend derive from the Apache-2.0 upstream. `liblsplt.so` comes from the vendored AAR in `app/libs/`.
- The payload is fail-closed and hooks only the HYOS launcher process family. That launcher is a native `hyos_spawner` child with no ART: the module's Java never runs there and there is no JNI route.
- Entry and target selection are always structural. No version tables, no fixed-address fallbacks. Load callbacks consume the supplied handle and never call `dlopen`.

### Settings transport

- SystemUI reads complete remote `Preferences` snapshots and `NativeRuleStatePublisher` sends an explicit `com.android.systemui.fsgesture` intent to `com.miui.home` (finite replays at startup, settings change, boot, unlock; closed on hot reload). Unavailable or malformed remote Preferences never publish defaults.
- The receiver-dispatch PLT hook (`transport/broadcast_bridge.cpp`) authenticates the SystemUI package and uid, schema and primitive payload before forwarding the borrowed Intent, and applies after the original receiver returns without rereading the consumed Intent. It keeps upstream's inline receiver and private-send ownership.
- There is no file channel: the old `hypertweak_native.conf` bootstrap was removed (2026-12-02); it only won about a second. The persisted snapshot covers the time before the first carrier.
- App side: native setters derive the complete desired native subset from the last acknowledgement; ordinary commits send differences against both that acknowledgement and the editor shadow, reset/restore repopulates the whole subset. `native_rules_revision` is runtime bookkeeping, excluded from backups. `NativeSnapshotLedger` rejects stale or conflicting snapshots. Normal setting changes never invoke native activation or root.

### Preparation worker and caches

- `native_rule_runtime.cpp` persists accepted snapshots in launcher-owned device-encrypted `hypertweak-native` storage and restores them without Java.
- One eventfd worker prepares targets; input/receiver/load boundaries consume prepared results only. A thread-local internal-query guard and a generation gate stop LSPosed's `RTLD_NOLOAD` callback from requeueing the worker.
- `dart_resolution_cache.cpp` persists relative offsets keyed by Dart build ID, `HYPERTWEAK_DART_CACHE_KEY` (a Gradle `ValueSource` hash of every `NativeRules/` source: Kotlin-only commits keep the cache, any native edit invalidates it), schema and site contracts, and checks executable range plus exact 32-byte evidence before reuse. It keeps live resolutions even when every feature is on, because installed shims overwrite the discovery evidence. Failures stay process-local.
- Dart publication failures keep pending bits and back off 16 ms → 5 s; raw observer writes do not reset the deadline (no busy loop), explicit wake interrupts it.

### Rule table

- Every lifecycle phase dispatches through one `NativeRuleDescriptor` table (`host_runtime/native_rule_registry.h`; launcher table in `hosts/miuihome/rules/launcher_rule_table.cpp`). A null callback means "not in this phase".
- All `wants_preparation` predicates run without short-circuit before anything prepares. Only predicates reading `g_settings_lock` data set `wants_under_settings_lock`; `DesktopGridNeedsPreparation` takes its own lock and must stay outside.
- Table order is apply order. `kPrepareOrder` / `kResetOrder` are separate. The icon pipeline is order-coupled: theme → grid → scale on apply, scale → grid on prepare, scale → grid → theme on reset; margin's reload rides the grid. `static_assert(ValidNativeHostRules(...))` rejects missing or repeated entries.
- Adding a rule: one row, its order-array entries, and a settings row if it has a switch.

### Settings table and record

- `NativeSettingSpec` rows (`host_runtime/native_settings.h`, launcher `kSettings`) give a permanent id (persisted, never reused; 12 is retired), extra name and type, required flag, default, validator, invalid policy and the apply call. Margins stay last because they toggle the grid bridge.
- `kRejectSnapshot` refuses the whole carrier (columns, icon percent, grid, theme, recents header, any bool outside 0/1); `kUseDefault` replaces only that key (Dock glass, layout margins).
- Extra names, types, schema 3/4 and the required set are the SystemUI wire format; they change only together with `NativeRuleStatePublisher`. `check_native_settings_wire.py` (CI) fails on drift. `grid_nonce`, the revision and the badge colour table are transport-only.
- `rule_settings` (`NativeSettingsRecord`: magic, schema 1, ≤ 32 `{id, value}`, FNV-1a) stores only present keys, ignores unknown ids, and rejects bad checksums, duplicate/zero ids and invalid known values. A present but rejected record restores nothing and never falls back. Without it, `restore_legacy_settings` reads the schema ≤ 16 `settings`/`dock_glass`/`layout_margins` records and migrates. A downgraded payload waits for SystemUI's replays (0–10 s).

## Source layout

| Layer | Holds | May include |
| --- | --- | --- |
| `platform/` | Logging, LSPosed/LSPlt backend, `native_api.h`, DE store, `scoped_mutex.h` | `platform/` |
| `dart/` | Structural engine (`dart_image`, `dart_target_spec`, `dart_object_model.h`, `dart_heap.h`); no Android headers, builds on desktop | `dart/` |
| `host_runtime/` | Rule lifecycle and settings, `owned_inline_hook.h` (16-byte inline-hook ownership: install, rollback, revalidate), resolution cache, `dart_host_image.h` | shared layers |
| `hosts/miuihome/` | Entry TU and `miui_home_hook_internal.h`, `resolver/`, `rules/`, `runtime/`, `transport/` | shared layers and itself, never another host |

- Includes are by basename, so basenames stay unique. `check_architecture.py` enforces include directions, unique basenames, no Android headers in `dart/`, and no `MiuiHome`/`miui_home` identifiers in shared layers (the `MiuiHomeHyosMadvise` log tag is an allowed external contract). CMake and `native_test_paths.py` list the same include dirs.
- Shared layers learn the host only through its rule table, `HyperTweakNativeStorePackage()` and the `dart_host_image.h` functions. Exported symbols, assembly symbols and log tags keep their `MiuiHomeHyos*` names.
- `_kDartSnapshotBuildId` points to the 32-byte GNU note (16-byte header + 16-byte ID), not the ID alone.

## Structural Dart target resolution

`dart_image.cpp` (ELF validation, AArch64 decoding, masked patterns) and `dart_targets.cpp` (one `TargetSpec` per site, tiered evidence) re-derive each address from instruction shape and call-graph relations. Anything not uniquely resolvable is rejected.

- **New hook**: declare a `TargetSpec`, add it to `kLauncherTargetRegistry`, write a rule that consumes it. The entry TU does not change.
- **Patterns** must be stable across builds and unique. Stock Dart prologues/epilogues are shared code; a short stable prefix or many matches needs structural evidence instead. Mask register numbers where compilers reallocate them, and displacements, pool slots, calls and branch offsets.
- **Decode, don't assume**: field offsets, frame slots, pool slots and CIDs come from operands (`dart/dart_object_model.h`: `DecodeTaggedFieldOffset`, `DecodeAllocationStubCid`, …; never a local copy). Live heap reads use `dart/dart_heap.h`; each rule keeps its own `Field()` wrapper because Smi handling is the rule's contract. A change to either header must keep `dart_probe` output byte-identical on every stored snapshot.
- **Body bounds**: `DartBodySpan` (first terminal no earlier forward branch passes), never "until the next prologue": frameless stubs follow Dart bodies. Use `TraceGprSource` / `TraceCompressedField` for register provenance, not fixed distances.
- **Patch windows**: decode every direct branch in the containing function and reject any landing inside a patched window. An inline backend may clobber x16/x17, so shim ABI tests alone do not prove a native branch entry safe.
- **Passive shims**: disable clears readiness and keeps the shim installed, so an executing trampoline is never freed. Fork clears readiness; the next apply revalidates owned bytes.
- **Probe**: from `app/src/main/cpp/NativeRules`, `clang++ -std=c++17 -O2 -Wall -Wextra -Werror -I dart -I hosts/miuihome/resolver -I hosts/miuihome/rules -o /tmp/dart_probe tools/dart_probe.cpp dart/dart_image.cpp dart/dart_target_spec.cpp hosts/miuihome/resolver/dart_targets.cpp`, then `dart_probe <libapp.so>` with `--expect site=0xADDR`, `--mutate 0xADDR` (negative control) or `--classes 0xADDR`.
- `dart_runtime_resolver.cpp` stays byte-identical to upstream (`c13511e`, 0.17.0). `runtime_profile_resolver.cpp` keeps upstream's structural algorithms without the fixed-address fallback.
- **Side boundary** (Rust `libapp_launcher.so` back-gesture handler): found by an AAPCS64 callee-save prologue of any shape (801030308 added d12–d14), the `ldrb w20, [x0, #edge]` flag before the first MotionEvent call, and the ordered actionMasked/actionIndex/rawX/actionIndex/rawY imports with no earlier `ret`. When it rejects (`stage=103`), input hooks, business hooks and the native broadcast runtime are all absent: back gestures, haptics and settings delivery fail together. Gate: `run_launcher_profile_target_test.py`.
- **Support floor** (2026-12-02): `desktop_grid_pipeline` accepts only 9209+ shapes; the October 2026 builds now reject the grid rule.
- **801030308 lesson**: register reallocation and inserted calls broke every whole-function pattern. Prefer role decoding (tails, call contracts, shared stubs) over long literal bodies.
- Research manuals: `docs/launcher/LAUNCHER_UNPACK_RESEARCH_MANUAL.md`, `docs/launcher/NATIVE_HOOK_IMPLEMENTATION_MANUAL.md`.

## Native binary upgrade

The hot-reload dialog has a separate root-only native update. `NativeUpgradeManager` compares payload hashes in the signed mapped and installed APKs. The spawner (HYOS may name it `usap64`) is identified from the launcher's parent, executable, uid and `/proc` start time, never its name or a ROM table. Activation replaces the spawner (upstream `abe7d4d6`) and verifies the new process family, APK inode mapping and the native `runtime_identity` record. It is a process refresh, not `.so` unloading. The previous signed APK is kept for PackageManager rollback; rollback resolves the spawner afresh.

## Rules

Each rule: switch key (default off unless noted), its contract, and host limits. Settings ids, option bits and ledger slots are in `kSettings` and `NativeSnapshotLedger`.

### Stacked-folder preview (`folder_stack_preview`)

Transforms cached preview geometry at the native getter and adjusts count/index arguments in the original child generator; at most three stacked cards, earliest small app in front. The layout factory's enum switch is evaluated for ordinal 24 (folder 2x1) instruction by instruction, so rebalanced switch trees and new ordinals do not matter. All six hook sites must be ready before anything applies; staged failures roll back. Refresh is a verified Dart tail transfer into the host's all-folder invalidation at the next begin-frame (after popping the original frame); the parent rebuild is needed because the preview builder returns its cached Widget. No heap roots, no C++ → Dart calls, no forced frames while idle.

### Opened-folder columns (`opened_folder_columns`)

The opened grid reads a late-static column cache. An `onFolderOpen` shim syncs it on the Dart thread before layout, using the displacement from the unique width reader (width = spacing + 0x10). The open entry needs exactly one companion reset fragment whose two cleared fields are 4 bytes apart (801030308 moved the receiver 0x1f → 0x23). Restores the native SMI on disable; preserves frame, arguments and NZCV with no trampoline.

### Dock glass (`native_dock_glass`, key `launcher_native_dock_glass`)

The only Dock background style (historical names `native_pad_dock`). Keeps the phone Hotseat and replaces only its optional background child with the Launcher's native material, wrapped in the Hotseat's unlock-animation widget so it enters with the icons.

- Gates: branch, factory, return, center, wrap, plus a scheduler idle shim, installed as a bank. Native code runs only between host fragments; no module PC is ever on the Dart stack. The factory gate acts only on the verified Hotseat call's return PC.
- Track selection per Dart Thread identity: Settings and Home can be separate engines on one UI thread; a single process owner makes them steal selection each idle frame and reassemble the whole tree. 16-entry bank, 0x210 bytes each, no managed references; extra engines are rejected, not evicted.
- The wrapper's item-cell flag (field 0x27) must be cleared: with it set, `_UnlockWidgetState.isCurrentScreen` needs item info, logs `canRunUnlockAnim, null, false, …` and never animates.
- Material: Smi 0 in the system-material static selects classic blur; anything unsupported keeps glass. Refresh waits for the next eligible frame with no active drag.
- Geometry is relative to the Hotseat LayoutBuilder area (~102 dp): packed height | margin << 8 | bottom << 16 | radius << 24, height 0–127 (bit 15 only clamps legacy 128–150), bit 7 = adaptive width. Kotlin `NativeDockGlassGeometry.DEFAULT` must equal native `kNativeDockGlassDefault`. The settings preview mirrors it on a measured area.
- Adaptive width adds (columns − max(n, 1)) × cell / 2 per side, read the way the item builder computes the cell. Any mismatch keeps fixed width, logged once. It updates when the Hotseat rebuilds after an item change, not during a drag, and does not animate.
- `native_dock_route` / `native_dock_interaction` are resolved but unpatched; they feed the idle admission check (live HomePage, no drag).

### Shortcut management and icon titles

- `launcher_shortcut_management` (id 24) expands the host management page. Resolve both regional metadata checks, their common rejection and the prohibited-component check together. Install the notification skip before redirecting the rejection, restore in reverse order. The switch affects the next list load. Hidden components stay in the host list when disabled. Re-enable the switch to restore them. The independent long-press menu keeps its own policy.
- `launcher_titles` stores flattened component, tab, UTF-16 title per line for user 0. SystemUI packs four units per Int64 extra on the authenticated settings carrier. The persisted `title_alias` gate (id 25) prepares the rule at startup. Names are replayed from Preferences, never written into launcher records. A table replacement or activation requests the existing layout reload without changing grid settings.
- Resolve the three controller title reads in `ShortcutIconWidget._buildTextWidget`, the shortcut model family, item type, user, container, intent and component fields, and both string allocation fast paths. Only placed application entries qualify. Run the shim on the Dart mutator, return the original reference if allocation cannot fit and retain no managed objects. The disabled shim replays the displaced instructions. Test with `run_title_alias_test.py`, `run_title_alias_abi_test.py`, `launcher_shortcut_management_target_test.cpp` and `run_native_settings_test.py`.

### Desktop icon size and theme

- Size: check the live `GridConfig` iconSize, not the accepted API value; the old Dart clamp can still limit it. The record stays 20 bytes in schema 9.
- Theme (`icon_theme_target.inc`) follows the Settings/Rx/observer graph, not body fingerprints. Both compiler shapes are admitted (enable then color compare, or combined changed flag then color). Hook the whole 16-byte decision window ending at the EQ branch, never the branch alone: a native TBZ may target the following join. The existing Dart observer refreshes; no native thread calls Dart. SystemUI journals original host Settings before writing. Automatic day/night refresh was removed after failed device acceptance and stays removed.

### Desktop rows/columns (`desktop_grid_pipeline`)

The x/y copy is decoded from the `copyWith` idiom (y follows x by 8). Frame callbacks keep primitives only: no IO, no Dart allocation. A saved module setting is not host completion: compare live geometry and the host x/y preferences. The DB-layout marker may keep its old suffix after a stock save; that is not a rollback trigger.

### Layout margins (`launcher_layout_margins`)

- Phone geometry comes from `ComputePipeline` handlers. `PhoneCellSizeHandler.calVariableValues` builds padding with `copyWith(top: d6 + d7, bottom: -d1)`; the shim adds top to `d7` and a positive lift to `d1`.
- `padding.bottom` must stay non-positive (`workspaceCellPaddingBottom` and the folder padding read it signed), so lowering is added to `GridController.hotSeatsMarginBottom`'s result instead, floored at zero (host value 32.08 dp, hence −32). Every hotseat consumer calls that getter.
- `GridConfig.==` compares padding, and an equal config does not relayout, so a lowering-only change marks the lift slot with 2^-20 px per dp.
- Live refresh dispatches `GridController.loadGridConfig(26)` through the grid bridge; it needs the grid metadata and icon-scale frame contracts, otherwise offsets apply after a launcher restart. The search button cannot move separately (it lives inside the hotseat); Pad/fold handlers are untouched. Coexists with the grid rule through `OwnedCodeWindow`.

### Workspace loop (`launcher_workspace_loop`)

Past the last page the shim swaps the spring target to `minScrollExtent` only when the position is the page-position class, its activity is the drag (not ballistic: a relayout during a fling would loop), and overscroll ≥ 0.12 viewport or forward velocity ≥ 1 viewport/s. Screen removal, rotation and edit-mode changes run with other activities and keep stock. Only last → first exists (page 0's left edge is the assistant). Counters `hypertweak_workspace_loop_overscrolls` / `_loops` tell an unreached shim from a gated one.

### Recents card header (`launcher_recents_header_center`, `_hide_icon`, `_hide_title`)

Patches the shared tail of `_buildIconLayout` (card) and `_SingleTaskHeaderLayout.build` (hero flight). Centering changes only the outer Row's `mainAxisAlignment`; `center` is picked at run time from pool candidates by class and index 2, never a fixed slot. With icon and name both shown, the name is centred by rebalancing with `Flex.spacing` and the gap box. Any class mismatch or needed write barrier leaves the stock Row. Not covered: the opening header in `_buildTaskHeader`'s false branch, two-/multi-task cards; asymmetric padding (metric vs 9) can put a centred header off by half the difference.

### Close folder on app launch (`launcher_folder_launch_close`)

Replaces the outer laptop-mode `tbnz` in `AppIconRemoteClick.handleRemoteClick` with `nop`; the stock word (build-specific offset) is captured at install and restored only while the `nop` is still there. The host still logs its laptop-mode text, `FolderSheetGetXController` folders are not covered, and the close animation runs with the launch animation.

### Notification badge colors (`KEY_LAUNCHER_BADGE_ICON_COLOR`)

- Inline hook on the 16-byte `Color.withAlpha` tail, fast-pathed by `_buildDecoration`'s return address; overwrites only r/g/b of the fresh Color (no allocation, no barrier, no Dart call).
- The package is resolved through the Element tree with `process_vm_readv` and class checks at every hop, via the GetBuilder whose id is `shortcut_icon_controller_message_id`.
- Colors come from SystemUI (`LauncherBadgeColors`, sampler `presentation/icon/AppIconColor`, keyed by launcher activity component because alias icons differ; `PACKAGE_CHANGED` drops entries), darkened to 3:1 against white. The table (`fnv1a32(package) << 32 | argb`, ascending, ≤ 1024) rides the settings carrier behind a seqlock.
- Host limit: built badges change only on a count change or launcher restart (including after a toggle); the only badge-wide rebuild hangs off an internal theme notifier. A folder's own badge keeps the host color.

### Small window and share in the icon menu

- `launcher_small_window_menu`: redirects the phone and desktop-mode rejections, the recommendation gate and the system-app blacklist to their success paths; all four sites verify before writing and earlier writes roll back. Launch stays host code.
- `launcher_share_app_menu`: the host's share validator never initializes its File field and its `SEND` carries no stream, so no receiver can get the APK. Three words make the validator return the own-user result and skip the File gate. System_server's `LauncherApkShareRouteHooker` (`ActivityTaskManagerServiceImpl.hookStartActivity`, caller deoptimized) re-targets only that exact launcher `SEND` to `ApkShareActivity`, which shares the base APK (or a packed `.apks` for splits) through `ApkShareProvider`.

### Android widgets

- `android_widget_stack`: two passive shims take the MIUI-flag branches to the native success block; span equality, 1x1, ten-card capacity and the other gates stay host. Existing stacks stay ordinary containers after disable.
- `allow_android_widgets_to_assistant`: bypasses identity and size rejection only for ordinary AppWidgets of the decoded CID; MIUI providers keep their size policy. The span-check register is masked (x6 on 9239, x5 on 801030308).

### Home clock widget (`launcher_clock_widget`)

Pairs the two `MamlLifecycleGuard` transitions and matches 时钟 / 時鐘 / Clock in MAML titles (no arbitrary AppWidgets, no unlabelled clock themes). The eventfd worker sends only aggregate visibility to SystemUI, which owns a `DISABLE_CLOCK` token and clears it on disable or retirement. A silent disposal without pause can leave stale state; a newly installed observer needs the next MAML transition.

### Bottom corner actions (`bottom_corners`, `bottom_corner_{left,right}_action`)

- Native 3-bit slots: follow system, off, custom/default assistant, Lens, Circle to Search. Extended actions reuse slot 2 so the launcher ABI is unchanged; the action string goes to SystemUI.
- Admission shim keeps the stock decision for follow-system, rejects off before claiming the gesture, and admits custom actions through the host's angle/distance/cancel handling. Both patches must install before either applies.
- The dispatch shim writes the side marker into the serialized `triggered_by` slot (the compiler folded both arguments to constants). SystemUI accepts it only from the verified Launcher Binder call and strips it before host code.
- A non-active assistant is launched by temporarily switching `assistant` / `voice_interaction_service` under a bounded `hypertweak_temp_assist_until` lease (so `DefaultAssistantHooker` defers) and restoring on `onVoiceSessionHidden` or timeout.

### Back gesture 0.17.0 integration

The runtime resolver keeps HyperTweak's broadcast profile, structural side prologue and SfAnim task metadata. The settings table (`contextual_search`) is the only writer of the contextual-search switch. The native Fn completes its own state: never replace its marker with an offset write or treat its callback as cleanup. XiaoAi supports both direct and owned-string-adapter graphs and rejects ambiguity. Parse borrowed Intent data before forwarding the OEM receiver. Payload changes need the HYOS process refresh; Java hot reload cannot replace them.

**Launcher-owned return-home preview** (`runtime/return_home_preview.cpp`): a Dart hook drives the launcher's own swipe-up background while SystemUI moves only the card. It is advertised to SystemUI (`hypertweak_return_home_launcher_owned_scrim`) only when both the Dart target and the scene signal resolved, and is withdrawn if the hook bytes are remapped away. Otherwise SystemUI keeps drawing its own scrim: 801030308 and 9239 do not resolve. Local message keys are `hypertweak_return_home_*`, so upstream's module can coexist.
- SystemUI sends preview (active true/false, repeated as a heartbeat), then the commit handoff, then the CLOSE wrapper's layer id. All three carry one sequence. `HandleReturnHomeHandoff` authenticates them once.
- `return_home_blur_resolver.cpp` covers launchers whose `LauncherBlurGetxController.setTo` lost its third argument (1029); without it the preview opens one frame unblurred.
- `runtime/island_spring_hook.S` starts the launcher's widget and dynamic-island close flights from the frozen card pose. The pose is one-shot and expires.
- `MatchesHomeSurfaceLayout` accepts the 113-word layout (offsets 27/31) and the 111-word one (19/23, 8.01.03.1675).

### Recents haptics (`recents_card_haptic`)

Early detent: a tick fires once the focused card has travelled 0.3 of a card, reversal needs 0.25 back from the furthest point (otherwise the forward threshold satisfies the backward one at once), one tick per multi-slot frame. SystemUI plays `mesh_normal` (`[5,2]`); `mesh_light` and an on-arrival trigger were rejected on device as too weak or odd.
