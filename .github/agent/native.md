# Native payload reference

The launcher native payload (`app/src/main/cpp/NativeRules/`): structure, structural Dart resolution, settings delivery and per-rule contracts. Validation recipes are in [workflows.md](workflows.md#native-launcher-rules).

## Payload overview

`app/src/main/cpp/NativeRules/` builds `libhypertweak_native.so` from `app/CMakeLists.txt`; LSPosed injects it via `app/src/main/resources/META-INF/xposed/native_init.list` and calls the upstream `hosts/miuihome/miui_home_native_hook.cpp` entry. The launcher lifecycle, AOT state hooks, remap repair, fork owner reset, and LSPlt backend derive from the Apache-2.0 upstream implementation. Launcher entry selection always uses structural resolution; version tables and fixed-address fallback candidates are removed. `clear_button_rule.cpp`, `folder_columns_rule.cpp`, and `assistant_widget_rule.cpp` are the feature-specific rules; they resolve their targets through the structural registry (see below) and use upstream's validated Dart image and action-down maintenance paths. Their load callbacks consume the supplied handle and never call `dlopen`.

### Settings transport

The launcher-side rule switches normally arrive from SystemUI, which reads complete remote `Preferences` snapshots and publishes an explicit `com.android.systemui.fsgesture` intent to `com.miui.home` with shared sender identity. `NativeRuleStatePublisher` performs finite replays at startup/settings changes/boot/unlock and closes its receiver and queued tasks on hot reload. The independent receiver-dispatch PLT hook captures and authenticates the actual SystemUI package and uid, schema and complete primitive payload before forwarding the borrowed Intent. After the original receiver returns it accepts the monotonic revision and applies cached rules without reading the consumed Intent. It preserves upstream's inline receiver and private-send hook ownership. There is no file channel either: the old `hypertweak_native.conf` bootstrap was removed on 2026-12-02 (without a snapshot it only won about one second before the first carrier, which arrives after a launcher restart without restarting SystemUI). The HYOS launcher is a native `hyos_spawner` child with no ART, so the module's Java never runs there: there is no JNI route, and the payload's persisted snapshot covers the time before the first carrier.

### Stacked-folder preview

The stacked-folder preview rule for the structurally verified big-folder family transforms validated cached preview geometry at the native getter boundary and adjusts primitive count/index arguments in the original Dart child generator. The layout factory is found by its optional-argument entry seed, bounded with `DartBodySpan`, and its enum switch is evaluated for ordinal 24 (folder 2x1) instruction by instruction (cmp/b.cond/SMI check/b only), so rebalanced switch trees and added ordinals (801030308 added 27/28) do not matter. The children generator's closure-context size operand is masked. It decodes family CIDs through the shared constructor, infers rows/columns from canonical native geometry, preserves every large icon and small-preview interaction classification, and renders at most three stacked cards with the earliest small application in front, and leaves the source application list and original Dart stores/write barriers intact. All six hook sites (geometry/count/order/frame/scoped-ID/completion) must be ready before callbacks apply the feature; staged failures roll back and contended callbacks retain native arguments. Value changes, first installation and fork recovery enqueue one primitive refresh generation. At the next native begin-frame boundary, before build/layout, a verified Dart tail transfer invokes the existing all-folder preview invalidation body after popping the original frame. Within this module-owned DartThread scope, the original ID-array fill reads the parent layout GetBuilder ID decoded from its registration site; normal monochrome calls retain their preview ID. The parent rebuild is required because the preview-container builder can return its cached Widget unchanged. The original refresh return records completion and clears scope. This restores canonical geometry on disable/reset without retaining heap roots or calling Dart from C++. Model/DI initialization guards retain pending work; equal snapshots remain idle. No new frame is forced while the launcher is fully idle or paused; returning Home supplies the next frame.

### Rule switches

The switches are `folder_stack_preview`, `android_widget_stack`, `hide_recents_clear`, `recents_card_haptic`, `opened_folder_columns`, `contextual_search_long_press`, and `allow_android_widgets_to_assistant`. Unavailable or malformed remote Preferences never publish defaults.

### Preparation worker and caches

`native_rule_runtime.cpp` saves accepted snapshots in launcher-owned device-encrypted `hypertweak-native` storage and restores them without Java initialization. One eventfd worker prepares targets; input/receiver/load boundaries consume prepared results. A thread-local internal-library-query guard and generation gate prevent LSPosed's `RTLD_NOLOAD` callback from requeueing the worker; completed generations remain idle and failures retry only on bounded external events. `dart_resolution_cache.cpp` persists successful relative offsets keyed by Dart build ID, `HYPERTWEAK_DART_CACHE_KEY` (a Gradle `ValueSource` hash of every `NativeRules/` source, so Kotlin-only commits keep the cache and any native edit invalidates it), schema and site contracts, with executable-range and exact 32-byte evidence checks before reuse. The process-local cache reserves one slot for each registered family and reuses that slot when the Dart image changes. It retains live resolutions even when all features are enabled, because the installed shims can overwrite discovery evidence. Failed results remain process-local; configuration/fork/identity changes permit fresh preparation.

### Rule table

Every rule lifecycle phase (prepare, apply, the pending check, action-down maintenance, library-load, config refresh, and both post-fork resets) dispatches through one `NativeRuleDescriptor` table (`host_runtime/native_rule_registry.h`); the launcher's is `hosts/miuihome/rules/launcher_rule_table.cpp`, returned by `CurrentNativeHostRules()`. A row lists the callbacks the rule takes part in, and a null callback means "not in this phase":
- `wants_preparation`: a pure predicate. All predicates are evaluated without short-circuit before anything prepares. Only those reading `g_settings_lock`-protected settings set `wants_under_settings_lock` (clear, folder columns, assistant widgets); `DesktopGridNeedsPreparation` takes its own lock and must stay outside.
- `prepare(handle, wanted)`: runs on the worker, never short-circuited. `prepare_counts_toward_readiness` is false for the menu/layout gates (small window, share, launch close, margin), which run on every pass and keep their own install state. Scanned contracts resolve one spec each through `PrepareDartRuleTarget`.
- `apply` and `reason`: table order is the apply order. A non-null `reason` puts the rule in the "dart_preparation_pending" retry check; the grid has none because it reports staged progress.
- `maintain`: runs on action-down, with the upstream entry's `g_dart_app_handle` when `maintain_with_upstream_handle` is set (clear, folder columns), and the runtime's handle otherwise.
- `on_library_loaded`, `reset_in_fork_child`: the three legacy rules. `reset_in_runtime` is the runtime's post-fork reset.

Preparation and runtime reset have their own order arrays (`kPrepareOrder`, `kResetOrder`). The icon pipeline is order-coupled: theme → grid → scale on apply, scale → grid on prepare, and scale → grid → theme on reset. Margin's reload request rides the grid. A `static_assert(ValidNativeHostRules(...))` rejects a table whose order arrays miss or repeat a participating rule. Adding a rule means one row plus its order-array entries, plus a settings row if it has a switch. Grid storage polling is a host hook too (`before_preparation_locked`, `idle_poll_delay_ms`, `poll_idle`).

### Settings table and record

Settings are a key table too (`host_runtime/native_settings.h`; the launcher's `kSettings` in `hosts/miuihome/rules/launcher_rule_table.cpp`). Each `NativeSettingSpec` row gives:
- a permanent id. Ids are persisted, so a retired one is never reused; 12 is retired (night refresh, old bit 21);
- the carrier extra name and type (`kBool` read with `ReadNativeBool`, `kInt32` with `ReadNativeI32`);
- whether the extra is required, the default, a validator, and the invalid-value policy;
- the `apply` call that hands the value to the rule.

Table order is the apply order, and margins stay last because they toggle the grid bridge.

Invalid values follow the row's policy. `kRejectSnapshot` refuses the whole carrier; columns, icon percent, grid, theme and recents header use it, and a bool outside 0/1 is refused the same way. `kUseDefault` replaces only that key; Dock glass and layout margins use it. An absent optional extra takes the default.

The carrier capture in `hosts/miuihome/transport/broadcast_bridge.cpp` walks the table. The extra names, types, schema 3/4 acceptance and the required set (hide clear, folder columns, contextual search, assistant widgets, plus the revision) are the SystemUI wire format. They change only together with `NativeRuleStatePublisher`. `.github/scripts/check_native_settings_wire.py`, which runs in CI, fails on a drifted name or type. `grid_nonce`, the revision and the badge colour table are transport-only and never persisted.

Persistence is one fixed-size record, `rule_settings` (`NativeSettingsRecord`: magic, schema 1, up to 32 `{id, value}` entries, FNV-1a checksum):
- It stores only present keys, so a restore never applies a default it did not have.
- Decoding ignores unknown ids (a newer payload) and leaves missing keys at their default without applying them.
- It rejects a bad checksum, a duplicate or zero id, non-zero unused entries and invalid known values.

Restore order:
1. A valid `rule_settings` record is restored.
2. A present but rejected one restores nothing. It never falls back to older records.
3. With no new record, `restore_legacy_settings` reads the schema ≤ 16 `settings`/`dock_glass`/`layout_margins` records independently, applying exactly what each carried. A valid `settings` record makes the result persist as `rule_settings`, after which `retire_legacy_settings` deletes the three old files.

A downgraded payload therefore finds no record and waits for SystemUI's replays (0–10 s). After a downgrade and a re-upgrade, the older `rule_settings` wins over the legacy files that the downgraded payload wrote, until SystemUI's first carrier arrives. Those legacy files stay on disk because retirement runs only on the migration path; they are never read while `rule_settings` exists. The legacy decoder, `native_rule_settings_record.h`, stays only for that migration and for the glass and margin constants.

### Opened-folder columns

The opened grid reads a late-static column cache rather than recomputing the getter on each open. A separately resolved `onFolderOpen` Dart shim synchronizes that cache on the owning Dart thread before layout, using the field displacement decoded from the unique width-calculation reader. The reader's spacing/width displacements are masked and must satisfy width = spacing + 0x10; the open entry's receiver field is masked, and an entry candidate is accepted only if it contains exactly one companion reset fragment whose two cleared fields are 4 bytes apart (801030308 moved the receiver from 0x1f to 0x23). It captures and restores the native SMI on disable, leaves sentinels/objects untouched, and retains a passive open boundary after removing grid/preview overrides. It preserves the native frame, arguments and NZCV without entering a C++ or Dart trampoline. Device testing on 2026-10-03 confirmed live clear-button changes, idle preparation while dozing, and user-visible 4/5/native column changes on reopening, with folder close/Home return and preview intact.

### Packaging

`liblsplt.so` comes from the vendored AAR in `app/libs/`. The payload is fail-closed and runs its native launcher hooks only in the upstream HYOS launcher process family.

## Source layout and ownership

Native files under `app/src/main/cpp/NativeRules/` are layered so a second Flutter host can reuse everything below `hosts/`:

| Layer | Holds | May include |
| --- | --- | --- |
| `platform/` | Logging, the LSPosed/LSPlt hook backend, `native_api.h`, the DE record store (`native_store.*`), `scoped_mutex.h` | `platform/` |
| `dart/` | The structural engine: `dart_image.*`, `dart_target_spec.*`, `dart_object_model.h`, `dart_heap.h`. No Android headers; `tools/dart_probe` builds it on the desktop | `dart/` |
| `host_runtime/` | Rule lifecycle and settings: `owned_inline_hook.h` (the 16-byte inline-hook ownership record: install, rollback, revalidate), `native_rule_runtime.*`, `native_rule_registry.h`, `native_settings.h`, `native_rule_events.h`, `native_rule_settings_dispatch.h`, `native_runtime_identity.h`, `dart_rule_support.*`, `dart_resolution_cache.*`, and the host-image interface `dart_host_image.h` | `platform/`, `dart/`, `host_runtime/` |
| `hosts/miuihome/` | Everything launcher-specific: the entry TU (`miui_home_native_hook.cpp`: `native_init`, library-load handling, profile resolution, Dart owner lifecycle and shared state) with its internal header `miui_home_hook_internal.h` (namespace `miui_home_hook::detail`; each definition lives in one TU, per-thread state stays file-local so no TLS wrapper crosses TUs; source-reading tests read the whole group through `native_test_paths.entry_source`), `resolver/` (target specs, profiles, the upstream resolvers), `rules/` (rules, `*_target.inc`, `launcher_rule_table.cpp`), `runtime/` (process identity, mapped image, Dart state publisher/worker/observer, `dart_state_hooks.cpp`, `input_hooks.cpp`, `launcher_hooks.cpp`, `back_gesture_bridge.cpp`, assembly hooks), `transport/` (Rust broadcast, `broadcast_bridge.cpp`: receiver hook, carrier capture, native sends) | shared layers and itself; never another `hosts/<name>` |

`tools/` and the root `exports.map` sit outside the layers. Includes are by basename through `-I`, so basenames must stay unique across the tree. `.github/scripts/check_architecture.py` enforces the include directions, unique basenames, no Android headers in `dart/`, and no `MiuiHome`/`miui_home` identifiers in shared layers (comments excepted; the `MiuiHomeHyosMadvise` log tag is allow-listed as an external contract). CMake and `app/src/test/cpp/native_test_paths.py` list the same include directories.

Shared layers learn the host only through its rule table, one C hook and the host-image functions. `NativeHostRules` carries `host` (package), `is_host_process` and `dart_library_name` (the `dlopen(RTLD_NOLOAD)` fallback). The host defines `HyperTweakNativeStorePackage()`, and `native_store` opens `/data/user_de/<user>/<package>/hypertweak-native`; without a package nothing is read or written. The host also defines the `dart_host_image.h` functions (`HostResolveDartImage`, `HostDartRangeHasFlags`, `HostCurrentDartHandle`; the launcher's are in `hosts/miuihome/runtime/dart_mapped_image.cpp`). Exported symbols, assembly symbols and log tags keep their `MiuiHomeHyos*` names.

Native AOT identity: `_kDartSnapshotBuildId` points to the 32-byte GNU note (16-byte header followed by the 16-byte ID), not the ID alone. The upstream Dart resolver validates this note and the mapped executable ranges before feature code reads the target.

`launcher_process_identity.*` owns native process/library admission; `dart_mapped_image.*` owns mapped-ELF bounds and branch checks plus the existing image-resolution ABI, whose declarations (`Host*`) live only in `host_runtime/dart_host_image.h`. `dart_state_publisher.*` owns publication receipts, per-channel in-flight gates and retry decisions; `broadcast_transport.*` owns public Rust broadcast allocation/consumption, runtime retain/release, share-identity option lifetime and diagnostics. `dart_state_worker.*` owns eventfd start/wake/coalescing/retry/readiness and child-only fd reset; `dart_observer_retirement.*` owns paired observer gating and stable draining before remap repair. Both borrow pointers to the original entry cells. The entry TU retains host symbol/profile binding, process-owner admission/epoch reset ordering, structural remap detection/patch repair, raw callbacks and assembly cells. Carrier/Duo target leases use referential identity through `SignalTargetOwnership`; `SignalHandoverEvents` routes Shade events without the Carrier constructing the Duo renderer. View indexes, animation state and masks retain their own lifecycles.

Dart publication failures retain pending bits and use exponential retry delays from 16 ms up to 5 seconds. Raw observer eventfd writes are drained without resetting the current retry deadline, so repeated observations cannot turn an unavailable publisher into a busy loop. Explicit `Wake`/readiness requests interrupt the backoff through a private urgent flag; they do not alter the assembly-visible input cells. Idle workers still block indefinitely. Validate the production Bionic worker with sustained failure/raw events, prompt explicit recovery, owner changes and fork reset; the detached performance runner preserves baseline/current source hashes and uses ABBA order.

## Structural Dart target resolution

Dart feature targets are resolved **structurally**, not from a per-build table: `dart_image.cpp` (ELF validation, AArch64 decoding, instruction-kind classification, masked patterns) plus `dart_targets.cpp` (one spec per site, tiered evidence) re-derive each address from instruction shape and call-graph relationships, so a launcher update does not need a new table row. `dart_rule_support.cpp` is the Android-only bridge that turns a spec into runtime addresses for a rule; the two rules carry no build id and no RVA. Any site that is not uniquely resolvable is rejected rather than guessed.

Authoring a new hook:
- Declare a `TargetSpec` in `dart_targets.cpp`, add it to `kLauncherTargetRegistry`, and write a rule that consumes it. The engine (`dart_target_spec.{h,cpp}`: `SiteSpec`/`TargetSpec`/`ResolveTarget`/`TargetRegistry`) names no host or feature; `dart_rule_support` and the resolution cache depend only on it. Nothing in `hosts/miuihome/miui_home_native_hook.cpp` changes.
- A byte pattern is only usable when it is both **stable across builds and unique**. Verify both: many Dart prologues/epilogues are stock shared code, and a masked pattern is strictly more general than the bytes it masks. A site whose stable prefix is short, or whose match count is large, needs structural evidence instead.
- Use the host probe to develop and regression-test offline; it shares `dart_image.cpp`/`dart_targets.cpp` with the payload, so its verdict is the payload's verdict:
  `clang++ -std=c++17 -O2 -Wall -Wextra -Werror -I dart -I hosts/miuihome/resolver -I hosts/miuihome/rules -o /tmp/dart_probe tools/dart_probe.cpp dart/dart_image.cpp dart/dart_target_spec.cpp hosts/miuihome/resolver/dart_targets.cpp`
  (run from `app/src/main/cpp/NativeRules`; `hosts/miuihome/rules/` supplies the `*_target.inc` files that `dart_targets.cpp` includes)
  then `dart_probe <libapp.so>` (resolve + report), `--expect site=0xADDR` (assert a known RVA), `--mutate 0xADDR` (fail-closed negative control), `--classes 0xADDR` (dump the instruction-class sequence used for structural specs).
- Decode Dart object-model shapes through `dart/dart_object_model.h`, never a local copy: `InsnAt` (word or 0), `Imm9Signed`/`Imm9Raw`, `MovWideImm16`, `DecodeTaggedFieldOffset`, and the allocation-stub class ID (`DecodeAllocationStubWords`/`DecodeAllocationStubCid`/`DecodeAllocationCallCid`). Live heap reads in rule callbacks use `dart/dart_heap.h` (`LoadCompressed`, `Decompress`, `DecompressAny`, `ObjectCid`); a rule keeps its own thin `Field()` wrapper because Smi handling (sign-extend, treat as absent, or never expected) is the rule's contract. A change to either header must keep `dart_probe` output byte-identical on every stored launcher snapshot, including the `--mutate` verdicts.
- Bound a body with `DartBodySpan` (first terminal instruction that no earlier forward branch passes), never with "until the next prologue": frameless stubs often follow a Dart body. A body ending in no-return throw `bl`s may include the short stub after it, so count only shapes such a stub cannot complete. `TraceGprSource` / `TraceCompressedField` give register provenance instead of fixed instruction distances.
- Launcher support floor (2026-12-02): `desktop_grid_pipeline` accepts only the 9209+ shapes (inlined `applyPreviewLayout`, compact variable body, role-decoded `loadGridConfig`). The October 2026 builds with the out-of-line apply/variable bodies and the whole-function `loadGridConfig` pattern (`5835a12f`, `68f62bbd`, `6f5274f4` in `../reverse`) now reject the grid rule; its old patterns and fixed-offset branches were removed. Other rules keep their own alternatives.
- 801030308 lessons (verified 2026-11-18): register reallocation and inserted calls (`_closeLayoutPreviewWindow`) broke every whole-function pattern. `desktop_grid_pipeline` now finds `hideLayoutPreview` by its apply/cancel tail, verifies `applyPreviewLayout` by a 36-word head with role masks, and decodes `loadGridConfig` by roles: async-return branches to one validated tail, a class-guard family whose single layout kind feeds the same enum conversion twice, a unique `cmp w0, #26` prepare call, and the migrate callee contract. `recents_card_haptic` accepts the out-of-line `ScrollUpdateNotification` constructor with any x4–x14 delta source register. Its policy (`recents_haptic_policy.h`) is an early detent: a tick fires once the focused card has travelled 0.3 of a card (the incoming card is still at the side), the neighbour becomes committed, reversing needs 0.25 of travel back from the furthest point since the last tick (without it the early forward threshold immediately satisfies the backward one), and a multi-slot frame gives one tick. SystemUI plays Xiaomi `mesh_normal` (0x10000005, `sys.haptic.mesh.normal=[5,2]` HEAVY_CLICK strong); `mesh_light` `[5,1]` and an on-arrival (centre) trigger were both tried on device and rejected as too weak / odd. `_StackListState.build` keeps `widget` at +0xb and `itemExtent` at +0x13 on 9239 and 801030308.
- `dart_runtime_resolver.cpp` stays byte-identical to upstream. `runtime_profile_resolver.cpp` retains the upstream structural algorithms with the fixed-address side-handler fallback removed; the launcher entry path never consults a per-build profile table. The side boundary (the Rust `libapp_launcher.so` back-gesture handler) is the unique function that starts with any AAPCS64 callee-save prologue (sp allocation, sp-based saves, `stp x29, x30`, `add x29, sp, #k`; 801030308 added d12–d14 and broke both literal prologues), reads the `ldrb w20, [x0, #edge]` flag before its first MotionEvent call, and issues the ordered actionMasked/actionIndex/rawX/actionIndex/rawY import calls with no `ret` before them (the `ret` guard rejects the preceding function's tail window). When this rejects (`runtime side-boundary launcher profile rejected: stage=103`), input hooks, business hooks and the native broadcast runtime are all absent, so back gestures, haptic signals and settings delivery after a launcher restart fail together. Gate: `run_launcher_profile_target_test.py` over every stored `libapp_launcher.so`.
- New launcher artifacts and AOT research: [launcher research manual](../../docs/launcher/LAUNCHER_UNPACK_RESEARCH_MANUAL.md). Native target discovery, settings, lifecycle and ABI work: [native hook implementation manual](../../docs/launcher/NATIVE_HOOK_IMPLEMENTATION_MANUAL.md). Never add version/build-ID/RVA target tables.

## Native settings delivery

Native settings have two event paths: framework remote preference callbacks and authenticated app-to-SystemUI notifications after acknowledged commits. Native setters derive a complete desired native subset from the last acknowledgement. Ordinary remote commits send only differences against both that acknowledgement and the current editor shadow, so rejected shadow values cannot contaminate a later commit; reset/restore and clear-based rollbacks explicitly repopulate the complete desired subset. Successful native commits reconcile the app-local mirror only when no newer edit is queued. Failed reset or backup restoration replaces the entire map captured on the serialized writer so newly introduced keys cannot survive rollback. Requests use the app acknowledgement ledger, not a possibly uncommitted mutable editor map. `native_rules_revision` is runtime bookkeeping, excluded from portable backups; reset epochs supersede older commits. `NativeSnapshotLedger` rejects stale/conflicting snapshots and carries only bootstrap primitive values across classloader replacement. SystemUI attaches its receiver even while its remote channel is recovering, requests an app snapshot on readiness/boot/unlock only when its daemon-seeded runtime baseline is not current (see architecture.md, runtime settings), and finishes publication after restoring package state. All transport replays/retries are finite; retired publishers close their receivers and queued work. Normal setting changes never invoke native activation or root.

### Native Dock glass

This is the only Dock background style; the old WMS Surface style is retired. It keeps
the phone Hotseat with its own animation, edit, recents and size behavior, and replaces
only the background child with the Launcher's native material, wrapped in the Hotseat's
own unlock animation widget so it enters with the icons. The settings key and native
option bit keep their historical `native_pad_dock` names.

`native_dock_glass` matches the phone Hotseat LayoutBuilder's optional background
branch, which appends the factory result only while a captured Rx flag is true. The
captured flag displacement comes from the branch. The shim branches to the host's own
`tbnz` skip target, so the skip destination's shape is not part of the contract. The factory must be a single allocation whose stub
differs from the glass arm's stub. The glass arm is `_buildStrategy`'s first mode arm.
Its prologue must spill state, mode and the radius as an unboxed double into the
0x20-byte frame. The arm fills radius, tint and opacity only from that frame and the
object pool. The same family also decodes the geometry wrapper:
- The Hotseat return site: the three displaced words after the factory call give the
  child-list and result slots and the list length field. The constraints argument slot
  and `maxHeight` field come from the LayoutBuilder body.
- `EdgeInsets operator +`: the four unboxed frame slots stored to left/top/right/bottom
  in field order, the frame size and the allocation stub's class id.
- The Padding builder fragment: its padding slot must be fed by
  `bl insets_stub; stur x0, [fp, #slot]`, its child call's return PC must store the
  child, and the Padding class id comes from its allocation stub. Of several insets
  candidates (EdgeInsets and EdgeInsetsDirectional), only the one whose stub feeds a
  Padding fragment is accepted.
- The item builder (`_buildItems`, found from the closure's call whose x6 argument is
  traced back by `TraceGprSource` to `ldur xR, [fp, #S]`): the Dock center call is
  either a switchable call through a pool pair, or (801030308) a direct `bl` whose x1
  is traced through `TraceCompressedField` to the same context field. Exactly one of the
  two shapes must decode; the direct target is published as `center_target` and the
  shim calls it with the host's `mov x1, x10` replay. The receiver is the context field
  that the x6 spill feeds and that the closure slot `S` holds (stored only before the gate). The fragment after it gives the item slot, center slot
  and info field it displaces. The unlock wrapper allocation (class id distinct from
  Padding and EdgeInsets) must store child, position, kind 2 (hotseat), fixed `true`
  and screen −1, then the title (field 0x2b) from its slot, followed by a pool load.
  No branch may land inside either 16-byte window; the frame size, child slot and
  position slot come from these stores.

The probe resolves on 9239 (center 0x10dcd40, wrap 0x10dcf98) and 9226 (0x11047ac,
0x1104a04). It rejects mutations of the branch shape, flag
operand, skip target, factory call, strategy prologue and glass stores, and of the
insets field store, insets slot load, padding slot store/load, child store, the
return-site resume words, the context capture field, the center receiver field and
call register, the wrapper kind, fixed flag and title fields, the controller argument
register, a controller slot rewritten after the gate, a branch into either window, and the item-cell flag store or its `true` value.

`native_dock_refresh` finds the scheduler's successful
return only when the normal and exceptional exits restore the same idle phase and clear
the same timestamp on the saved receiver. It derives the root and build-owner fields
from the original Flutter reassemble bridge and requires the draw path to read both
fields in the same roles. The bridge's original calls identify the Element entry.
It rejects a duplicate frame or changes to the frame return, exception cleanup, root
field or Element dispatch.

`native_dock_route` and `native_dock_interaction` are still resolved, but none of their
sites are patched. The interaction contract pairs the drag-end observer with its
drag-start writer: the start caller may be a closure (801030308), so the start write is
found among callers that share the end caller's first seven words, a `bl`, and the
`mov x1, x0` handler hand-off; at most six instructions may separate that move from the
handler call, and none may branch or write x1. They supply the HomePage binding, DeviceConfig form-factor fields
and drag guards that the idle admission check reads.

Five glass gates and one scheduler idle shim install as a bank. Track selections
per native Dart Thread identity: Launcher settings and Home can use separate
eligible engines on the same UI thread. A single process-wide owner makes them
steal selection at every idle frame and repeatedly reassemble the whole tree.
Each admitted engine has its own 0x210-byte (`GLASS_FRAMES_SIZE`) construction/diagnostic frame bank and
one-shot geometry/remap recovery bit. Preserve those identities during bank repair;
passive admission checks ready, disable restores each engine once, and fork clears
the bank. Store no managed references. The fixed 16-entry bank rejects additional
engines without evicting existing ones; native activation resets the process bank.
The branch gate forces the background child only for an admitted isolate. The factory gate acts only
on the verified Hotseat call's return PC; every other path tail-calls the stock
allocation stub. No module PC is ever on the Dart stack, and native code runs only
between host fragments:
1. Factory gate: reads `maxHeight` from the LayoutBuilder constraints, computes the
   insets, opens an `EdgeInsets +` frame (tagged slots null, unboxed slots filled) and
   enters its allocation. That returns to the Hotseat call's return site.
2. Return gate, stage 1 (same thread, result class EdgeInsets): opens the Padding
   builder frame returning to the Hotseat site with the insets in its live padding
   slot, then the glass strategy frame returning into the Padding child call, and
   enters the selected material arm.
3. Return gate, stage 2 (result class Padding): opens an item builder frame whose
   saved PC is the Hotseat site, keeps the Padding in its child slot (every other
   tagged slot null), and performs the center call on the captured controller with
   the genuine center-call return PC.
4. Center gate, stage 3, only in that owned frame (its saved PC is the Hotseat site):
   stores the center Offset in the position slot and enters the wrapper allocation.
   A non-object center returns the plain Padding instead. Every other frame replays
   the displaced words.
5. Wrap gate: always replays the title store. At stage 4 in the owned frame it clears
   the wrapper's item-cell flag (field 0x27, stored `true` by the host), pops the
   frame and returns the wrapper to the Hotseat site, where the return gate resumes
   the Hotseat code. Any other stage or result replays and resumes.

The material resolver follows the mode-1 branch and verifies that its own allocation
and frame reads match the classic blur constructor. It also decodes the raw
system-material static slot from the observer's paired read and write. The idle
shim samples that slot for each Dart engine and reassembles once after a change
in selected arm. Dart Smi 0 selects classic blur. Unsupported values, uninitialized
slots and ambiguous contracts keep the glass arm. Refresh runs on the next eligible
Launcher frame and waits for an active Dock drag to end.

The flag matters: with it set, `_UnlockWidgetState.isCurrentScreen` needs item info
(container −101…−106) or a matching screen id, so a wrapper without info logs
`canRunUnlockAnim, null, false, …` and never animates. Cleared, it counts as current
screen, and `_resolveCellLocationInfo` falls back to the wrapper's position (the Dock
center) for kind 2, the same supported path the indicator and search bar wrappers use.

Geometry is relative to the Hotseat LayoutBuilder area (about 102 dp on HyperOS 4
phones): left = right = margin, bottom = bottom offset, top = maxHeight −
bottom − height. A negative top inset extends the background above the Hotseat. Height 0 fills the area, and an unbounded maxHeight (≥ 4096) gets
no top inset. The setting `launcher_native_dock_glass` packs height | margin << 8 |
bottom << 16 | radius << 24; the supported height is 0–127 dp. Bit 15 is read only to clamp
legacy 128–150 dp settings to 127 without changing the other fields. Bit 7 remains
the adaptive width flag (`kNativeDockGlassAdaptive`, Kotlin `ADAPTIVE_BIT`), and
the Kotlin `NativeDockGlassGeometry.DEFAULT` must equal the native `kNativeDockGlassDefault`. It
travels in the native rule snapshot (`hypertweak_rule_dock_glass`, absent or malformed
= default), is persisted in its own checksummed `dock_glass` record only when it
changes, and is restored with the settings record at bootstrap. A change while the
glass is selected sets the recovery flag, so the next idle frame rebuilds once. The
factory gate records the last `maxHeight` and the center gate the last center; the
idle log prints both. The settings page preview mirrors these insets on a measured
area (`NativeDockGlassPreviewGeometry`), which is never sent to the Launcher.

Adaptive width (optional contract, off by default). The phone Hotseat keeps a fixed
cell (`GridController.dockCellWidth`) and centers fewer icons, so with the flag set the
factory gate uses the default full-row margin (the packed margin is ignored) and adds
(columns − max(n, 1)) × cell / 2 to both sides, capped at half the width: an empty row
keeps one cell, n ≥ columns or unbounded width keep the margin. The cell is read the way
the item builder computes it (inline `kCell`, or on 801030308 a separate
`GridController.dockCellWidth` body found from its unique `bl F; mov v1, v0;
fmov d0, #2; fdiv d2, d1, d0` call site): static table `[THR + table]`, a flag holder static whose
bool field is tested with the host's own `tbnz #4` (true → `config.cell + extra`, false →
`config.alt`), and `config` = the `currentConfig` holder static → Rx field → Rx value. A
null, sentinel (`pp[sentinel]`) or non-object at any step, or a cell outside
(0, maxWidth), keeps the margin. The decoder takes, from the Hotseat builder, the
`ldur xC, [fp, #slot]; ldur w5, [xC, #items]; add x5, x5, heap` load before the item
builder call (followed only by frame reloads, the slot written only before the gate) and
the single `fdiv` whose operands trace back (`fmov d, #columns` within four words,
`ldur d, [x, #maxWidth]` within eight) to an integer 3–6 and the width field. The item
builder must spill x5, publish it into its own context and iterate it with the resume
length field, and contain exactly one `kCell` sequence (flag load, `tbnz #4`, two
`currentConfig` calls on the same receiver, `fmov #extra`, `fadd`, the alt load, then a
halved add to the item x); `currentConfig` must be the static-or-find getter whose Rx
getter rejects the sentinel. Any mismatch leaves columns 0 and the glass at fixed width,
logged once. At run time the list must have the child list's class id and a Smi length.
801030308 decodes flag 0x2830/0xe7, config 0x2898 → 0x2f → 0x13, cell 0x77 + 20,
alt 0x2b, 4 columns, items −8/0x13, controller −16, build frame 0xd8.
9239 and 9226 both decode slot −8, field 0x13, 4 columns, table 0x78, flag 0x27c0/0xe7,
config 0x2828 → 0x2f → 0x13, cell 0x77 + 20, alt 0x2b (the device measures a 94.4 dp
pitch). Mutations of the fmov, fdiv, maxWidth load, x5 load/add, argument reloads, a
post-gate slot store, the builder spill, publish and length field, and of every structural
word of `kCell` and its static prelude disable it; operand-only flips re-decode
consistently. The factory also records maxWidth, n and the cell, and the wrap gate's host
path records the first and last item unlock center x since that factory (integer
registers only); the selection log prints them. The glass width changes when the
Hotseat rebuilds after an item change; it does not animate, and during a drag the host
keeps the full-row layout until the drop.

The idle callback requires a live phone HomePage and inactive drag and drop guards. It
then sets that engine's selection and tail-transfers to the host's Element
reassemble with the original caller PC. Disable restores stock on the same boundary.

## Desktop icon theme

`icon_theme_target.inc` follows a Settings/Rx/observer graph rather than whole-body
instruction fingerprints. It retains the native SDK >= 33 admission, then proves
the local region Boolean and the three related async logging/return arms. The
observer callback's four Rx reads must retain the same controller fields and
getter across the settings reload. Both compiler control flows are admitted:
an enable comparison followed by a color comparison, or a combined changed flag
followed by the final color comparison. Hook the complete 16-byte decision
window ending at the proved EQ branch, never the branch alone: a native TBZ may
target the following refresh join. Decode all direct branch targets in the
containing function and reject any entry into either patch window's interior.
Validate the new changed flag's getter provenance and the native refresh join's
dead scratch registers. Passive refresh runs the relocated original decision;
forced refresh transfers directly to the native join after the owned window,
preserving value registers and NZCV. An inline backend may clobber x16/x17, so
direct shim ABI checks alone cannot establish safe native branch entry.

Settings keys and namespace pool operands must agree with both native URI
registrations. Paired URI futures, await/parser/closure/observer callees, the
registered flag's guard/success store, lifecycle static publication, and bootstrap
allocation/DI/settings-load provenance establish the observer contract. Decode
frame slots, pool/field/static displacements and allocation CID from operands.
Incomplete or ambiguous graphs keep native behavior. Cache admission revalidates
these semantic relations, overlaying only the exact original bytes of owned
hooks. The changed site verification contract invalidates old persistent offsets.
The existing settings journal, default-off modes, passive disable and shared
frame-tail observer adoption remain the lifecycle owners. Removed automatic
day/night refresh stays removed. Run the desktop-icon-theme workflow against both
verified compiler generations; installation and native activation establish code
delivery, while visible colors remain user acceptance.

## Native binary upgrade

The hot-reload dialog includes a separate native-update action requiring root and an up-to-date SystemUI Java target. `NativeUpgradeManager` compares the actual payload hashes in the signed mapped/installed APKs. HYOS may label its root spawner `usap64`; ownership is established from the launcher's parent, exact executable, uid and `/proc` start time, not its displayed name or a ROM table. A changed native image is activated by guarded spawner replacement following upstream `abe7d4d6f880422d7faef973bd9c90457d662495`. Verification checks the new process family, current APK inode mapping and the native `runtime_identity` record (version/pid/start time/checksum). This is a launcher-process refresh, not same-process `.so` unloading. The previous complete signed APK is retained for explicit PackageManager rollback with data preserved. Root IO, output sizes and activation waits are bounded; an interrupted activation is reported after reopening. Temporary mapped APK copies are removed on inspection failure, and successful process checks are not restored as current facts from the journal. Rollback always resolves the current spawner afresh and records failures.

## Android widget stack

The Android-widget-stack rule (`widget_stack`) resolves the launcher's paired eligibility gates from one Dart image contract: the drag-side and target-side MIUI-flag reads must agree with a third site, the AppWidget serializer, on both the model field displacement and the class ID. Each finder re-derives the whole family, so a relocated or recompiled gate is accepted while a partial or ambiguous one is rejected. Two passive shims replace the conditional branches that carry the flag decision: while the setting is on and preparation succeeded they resume at the native success block, otherwise they replay the stolen words and continue to the native rejection block. The shims never write the model's MIUI bit and never touch span equality, the 1x1 rule, the ten-card capacity, gadget/serviceDelivery exclusion, or the HyperOS4/PA gates, and they preserve every general-purpose, SIMD, SP and NZCV value. Disabling keeps the shims installed and merely clears the request/ready pair, so no executing trampoline is ever freed; already-created stacks remain ordinary native containers. Test the structural contract with `widget_stack_target_test.cpp` and the production assembly offline with `run_widget_stack_abi_test.py` (Unicorn + pyelftools, Android NDK clang); `run_dart_rule_cache_test.py` covers its preparation deferral, paired install, remap repair and foreign-patch rejection. Static and offline verification is not manual drag acceptance, and provider binding, RemoteViews rendering, card paging and dissolve/restart recovery remain manual device checks.

## OS4 Android widget to assistant

The OS4 Android-widget rule resolves a unique eligibility/serializer family from the current Dart image, deriving the provider flag displacement and AppWidget CID. The span-check argument register is masked (x6 on 9239, x5 on 801030308; the accepted block reloads its registers), and the second rejection may be a tail-merged copy of the first block's first word plus a branch to its second. Its assembly replays the stolen instructions and bypasses the MIUI identity and size eligibility rejection only for ordinary AppWidgets of that CID. It derives and verifies the native success continuation; model dimensions/identity, Bundle metadata, placement, and drop acknowledgement remain stock. MIUI providers and other card types keep their size policy. It uses the same preparation/cache/settings/remap lifecycle and restores its owned hook when disabled. Test the structural contract with `assistant_widget_target_test.cpp` and the actual assembly offline with `run_assistant_widget_abi_test.py` (Unicorn + pyelftools, Android NDK clang). Current 7722 static/build verification is not manual drag acceptance.

## Launcher compiler changes

On the 801031029 fixture, validate the paired CellCountXY header extractions
and their shared type-error destination within the legacy calculator. A grid
site match alone does not validate the layout. The Dock list allocation may
be inline. Anchor on the flag-to-factory path and trace the saved x5 argument
through the object stores and two Smi unboxing branches for adaptive width.
The split fling helpers must agree on the viewport scaling callee and field.
Folder preview accepts compact dispatch indices and the expanded builder
context with a linked ID store and context reload. The notification depth
argument must agree across the compare, unbox, bit test and boxed load.
Small-window log pool loads and the share action field can move independently.

## Back gesture 0.16.2 integration

`dart_runtime_resolver.cpp` stays byte-identical to upstream `840946f`.
The runtime resolver retains HyperTweak's independent broadcast profile,
structural side prologue and SfAnim task metadata. The contextual completion
layout is derived from the callback body. Only an external completion allows
a null optional callback in closure word zero. The SystemUI and system_server
bar hooks use the local hook registrar. The Recents status bar opt-in travels
through the back gesture settings snapshot and defaults off.
The optional NavLongPress selector preserves the native Dart action setting and
replays the resolved frame/register contract; the settings table (`contextual_search`)
remains the sole writer of the contextual-search switch. Physical cancellation is observed before native
redirection, through the uniquely proved id/action/ack/manager dispatch graph.
Saved event/receiver/token registers are decoded by operand role, including the
current compiler's direct-self capture. The native Fn completes its own state;
never replace its marker with an offset write or reinterpret its callback as cleanup.
XiaoAi supports both direct and owned-string-adapter graphs, rejecting ambiguity.

The optional SfAnim start rewrite decodes geometry from the entry log argument
array, validates every direct caller's parameter copy, and decodes app-vector and
task-ID fields from the same native task comparison. SystemUI's private handoff
binds UID, task, arbiter generation, monotonic sequence and expiry. Parse borrowed
Intent data before forwarding the OEM receiver. Independent-module native ownership
protection still covers these extensions. Native payload activation needs the guarded
HYOS process refresh; Java hot reload cannot replace it.

## Launcher icon menu small window

The launcher system shortcut list already constructs and renders the small-window
action. `launcher_small_window` uniquely matches the conditional branch that
bypasses the phone rejection, the async false path, and the continuation's
shortcut-model dispatch. The preparation worker atomically redirects the shared
phone rejection entry and the desktop-mode rejection entry to their original
success continuations. The write uses the
shared launcher page guard and rechecks the stock instruction. All subsequent
eligibility, supported-app checks, menu rendering, and Xiaomi launch calls remain
host-owned. The switch is `launcher_small_window_menu` (default off), carried as
native option bit 23 (settings schema 11, extra `hypertweak_rule_small_window_menu`,
ledger slot 17). The worker installs the words when the bit is set and restores the
stock words when it is cleared; a replaced Dart handle drops the record without
touching the old mapping and resolves afresh. A newly opened menu recalculates
eligibility from the original model. Run `dart_probe` with stock and mutated
candidate instructions to verify target admission before a device build.

The same validator's app recommendation gate and system-app blacklist are
relaxed. The resolver binds the blacklist helper to the call after the
recommendation test. All four instruction sites must verify before writing. If
a write fails, the rule restores the earlier writes. Component checks and the
Shell and task startup path remain under Launcher control.

## Launcher icon menu share app

The launcher already appends the share-app candidate (`shareAppShortcutMenu`, type 5)
for app icons. The factory builds its validator, but the validator's File field is never
initialized. `ValidShareAppShortcutMenu.isValid` still checks the app-model class ID
and compares the current user with the icon user, yet every path returns the false
object. `onItemClick` keeps the Rx early return, then requires the nullable File field to
exist before it shows the first-use disclaimer and calls `shareApk`. `shareApk` sends an
implicit `SEND` with the APK MIME, `PACKAGE_NAME` and
`MISHARE_APK_PACKAGE_NAME` extras and no stream. No installed receiver can obtain the
APK from it: Mi Share only reads the extra to draw the share-sheet header.

`launcher_share_app` matches both bodies with masked words. The resolver also requires
the class-gate return and the false return to branch to the same async return stub. The
worker writes three words in order: the own-user `csel` result moves into x0, the next
word jumps to that async return, and the File gate jumps to the disclaimer read. Restore
runs in reverse. The class-ID gate, own-user check, Rx return, disclaimer and the host's
send path remain host code. The host discards its awaited `isSystemPackage` result, so
system apps pass; clones and other users are still rejected. The switch is
`launcher_share_app_menu` (default off), carried as native option bit 24 (settings schema 12,
extra `hypertweak_rule_share_app_menu`, ledger slot 18).

The same key also drives `LauncherApkShareRouteHooker` in system_server, through the
`system.launcher_share_route` group. `ActivityTaskManagerServiceImpl.hookStartActivity(Intent,
callingPackage)` runs in `ActivityStarter.Request.resolveActivity` before resolution, and
its result replaces the request intent. The resolver caller is deoptimized against
inlining. Only a non-explicit, data-less, stream-less launcher `SEND` with the APK MIME and
two equal valid package extras is re-targeted to `ApkShareActivity`
(`util/share/LauncherApkShare`).

That translucent page shares the installed base APK in place through the non-exported
`ApkShareProvider`. A split app is first packed in the background into one `.apks` (stored
entries, `cacheDir/apk_share`, stale bundles removed after six hours). The page then opens
the system chooser with one granted URI. Both sides use `apkShareFileName` for the display
name. Verify target admission with `dart_probe` and `--mutate` inside each body (801030308
and 9239 resolve uniquely).

## Desktop workspace loop scrolling

The workspace `ScreenPageView` passes `NoSwipeRightAtFirstPagePhysics` to `CustomPageView`,
which wraps it only in `_ForceImplicitScrollPhysics`, so every workspace release reaches its
`_createBallisticSimulation`. When the position is out of range and
`_tryReverseFlingSimulation` declines, the host builds a spring to `maxScrollExtent` past the
last page and to `minScrollExtent` otherwise. `ScrollPositionWithSingleContext.goBallistic`
builds that simulation before `beginActivity`, so the releasing activity is still current.

`workspace_loop` (`hosts/miuihome/rules/workspace_loop_target.inc`) resolves four masked sites, each unique
on 801030308 and 9239:
- The spring block from `bl _tryReverseFlingSimulation` to the velocity read.
- `WorkspaceGetxController._isUserDrivenScroll`, which supplies the `_activity` field and the
  two classes the host treats as user driven: `DragScrollActivity` and `BallisticScrollActivity`.
- The tail of `ScrollPositionWithSingleContext.goBallistic`. It reads the same `_activity` field
  and allocates the ballistic class, which proves that the predicate's other class is the drag
  (801030308: drag 0x138c, ballistic 0x138b, hold 0x138d).
- `PageController.createScrollPosition`, whose allocation stub gives the page-position class.

The decoder requires the following, and rejects the contract otherwise:
- Adjacent min/max extent fields and tagged displacements.
- Out-of-line null-check stubs.
- `viewportDimension` equal to pixels + 4, as the reverse-fling helper reads it.
- A body test of the same controller class the factory tests.
- No branch of the enclosing body landing inside the four hooked words.

`workspace_loop_hook.S` replaces `fcmp d0, d1; b.gt; ldur w2, [x1, #min]; add`. Below the
maximum it replays the stolen load and returns to the stock continuation. Past the last page
it substitutes `minScrollExtent` (the first page) only when all of these hold:
- The rule is requested and ready.
- The position has the page-position class.
- Its activity is the drag. A screen removal, rotation or edit-mode fraction change runs with
  an idle, hold or ballistic activity and keeps the stock target. Accepting the ballistic class
  would let a relayout during a fling loop.
- Either the overscroll reaches 0.12 of the viewport, or the forward release velocity reaches
  one viewport per second.

Any NaN or null box keeps the stock target. It clobbers only x16/x17, d2–d4 and NZCV. The host
writes each of them again before reading it. Two UI-thread counters,
`hypertweak_workspace_loop_overscrolls` (releases past the last page) and
`hypertweak_workspace_loop_loops` (loops taken), tell an unreached shim from a gated-out one.

Rule lifecycle:
- The worker scans the targets (`PrepareWorkspaceLoopTargets`).
- The receiver and action-down apply boundaries install the passive inline hook once, from
  prepared results only.
- Disable and reset only clear readiness, so an executing trampoline is never freed.
- Fork clears readiness, and the next apply revalidates the owned patch bytes.
- A rejected layout is not decoded again for the same image. Each failure reason is logged
  once per change.

The switch is `launcher_workspace_loop` (default off), carried as native option bit 25
(settings schema 13, extra `hypertweak_rule_workspace_loop`, ledger slot 19). The left edge of
page 0 belongs to the assistant, so only last-to-first looping exists. The target is the first
page, not a different default home screen.

Checks:
- `workspace_loop_target_test.cpp` against each stored `libapp.so`.
- `run_workspace_loop_abi_test.py <NDK-clang>` (Unicorn).

The spring's look, the thresholds and edit-mode behaviour remain device acceptance.

## Recents card header layout

The `recents_header` target edits the single-task header above each recents card: the app
icon and name can be centered, and each can be hidden. Two builders share one tail:
- `_buildIconLayout` builds the card header.
- `_SingleTaskHeaderLayout.build` builds the hero-flight header used while a card animates.

Each ends with `stur w1, [x0, #0xb]; mov x15, x29; ldp x29, x30, [x15], #0x10; ret`. It builds
`Row(start, min)[Flexible(Row(start, min)[icon, SizedBox gap, title]), lock...]`. Both parents
already give the header a tight card width, so changing only the outer Row's
`mainAxisAlignment` centers it.

How the targets are resolved:
- There are three masked sites: `card_header_tail`, `flight_header_tail`, and
  `icon_layout_empty`. The empty site is the zero-icon return that loads the host's empty widget.
- The flight pattern starts at the inner Row constructor. The two- and multi-task header
  layouts share only the outer tail, so a shorter pattern is ambiguous.
- `DecodeRecentsHeaderLayout` cross-checks the card, flight-outer and flight-inner Row
  constructors. They must agree on the axis, `start` and alignment-field slots and on the Row
  CID. The Flexible CID must differ from the Row CID, and its child field must be a tagged
  field other than the flex/fit fields.
- The card tail and the empty load must be in the same function. The flight tail must be in a
  different one, and no local branch may land inside either 16-byte hook window.
- `MainAxisAlignment.center` is never taken from a fixed slot. The decoder collects up to
  eight pool slots that other Row constructors store into the same field. At the first build,
  the shim picks the candidate whose class is `start`'s and whose index is 2, then caches it.
- `_Enum.index` is an unboxed int64 at +7; `_enumToString` reads `_name` at +0xf. The decoder
  requires the image-wide unboxed-int getter shape, and the shim requires `start` to read a full
  zero int64 there. A Smi-boxed layout therefore leaves the Row stock.

The shim has one entry per site (`HyperTweakRecentsHeaderCardHook` /
`...FlightHook`), which only selects that builder's frame slots. It replays the store and
edits the new widgets in place:
- Center: only if the field still holds `start`. With the icon and name both shown, the name
  itself is centred. The inner Row becomes `[icon, name, gap box]`, `Flex.spacing` (an unboxed
  double, +0x2f) becomes the gap, and the gap box's fresh Double becomes the icon size. The two
  sides of the name are then equal. The icon size and gap come from the builder's frame:
  - The card spills them in its entry, which the empty-return pattern now covers.
  - The flight loads them before it builds the icon and the gap SizedBox.
  - The decoder takes the slots from those words, the SizedBox and Double CIDs from the flight
    allocation, and requires all three Row constructors to clear the same spacing field. It
    also requires the card to build its gap SizedBox from the spilled gap slot.
  - At run time the frame's gap must equal the gap box's Double, and the icon size must be a
    positive double below 256. Otherwise only the whole group is centred.
  - A long name that no longer fits pushes the invisible gap box past the right edge, so it
    looks like stock.
- Hide icon: inner children 0 and 1 become the empty widget.
- Hide name: inner children 1 and 2 become the empty widget.

It class-checks every object on the path and requires the inner list to have exactly three
children. It skips any store whose write barrier would be needed, so any surprise leaves the
stock Row. It then pops the frame as the stock tail does.

The rule follows the workspace-loop lifecycle: worker preparation, apply-boundary install,
disable as a readiness clear, and fork revalidation.

The switches are `launcher_recents_header_center`, `_hide_icon` and `_hide_title` (default
off). Natively they are mode bits 0/1/2, carried in option bits 26–28 (settings schema 14,
extra `hypertweak_rule_recents_header`, ledger slots 20–22).

Not covered:
- The opening header in the false branch of `_buildTaskHeader`.
- Two-task and multi-task split cards.
- The header's padding is asymmetric (metric on the left, 9 on the right), so a centered
  header can sit off-center by half the difference.

Checks:
- `recents_header_target_test.cpp` against each stored `libapp.so`.
- `run_recents_header_abi_test.py <NDK-clang>` (Unicorn).

## Close folder on app launch

`AppIconRemoteClick.handleRemoteClick` is the launch path for desktop, Dock and folder
icons (`ShortcutIconGetxController.clickIcon`, its `finishLaunch` and
`FolderIconGetxController.handleLargeIconClick`). In laptop mode it already closes an open folder
before launching. That block is guarded by `ldur x1, [x29, #slot]; bl RxObjectMixin.value;
tbnz w0, #4, resume`. It then runs these steps:
1. `Inst.isRegistered` / `Inst.find<FolderClingGetxController>` with one shared type-argument
   pool reference.
2. The isOpen Rx at controller `+0x103` on 801030308. `open` writes it first and
   `handleFolderClingClose` clears it.
3. `handleFolderClingClose(controller, true)`.
4. At `resume`, the same frame slot is re-read and re-tested, so the host still picks the laptop or
   the normal `_doStartApp` path by real state.

`folder_launch_close` replaces only the outer `tbnz` with a `nop`. The stock word carries a
build-specific branch offset, so it is read and captured at install time, and restore writes it
back only while the `nop` is still in place.

Resolution:
- A 25-word masked head (gate, static guard, isRegistered/find) is unique on 801030308, 9239 and
  9226.
- `DecodeFolderLaunchCloseGate` then decodes the rest by role:
  - the registered test and the single isOpen test (`ldur w1, [x0, #imm]` on 9239,
    `mov x17, #imm; ldr w1, [x0, x17]` on 801030308) both branch to `resume`;
  - no local branch leaves the block;
  - `add x2, x22, #0x20` (true) precedes the final `bl`, and `resume` follows it;
  - `resume` repeats the gate's slot load, Rx call and test.

The switch is `launcher_folder_launch_close` (default off). It is native setting id 19 (extra
`hypertweak_rule_folder_launch_close`, ledger slot 24; option bit 30 in legacy schema 16 records).

Limitations:
- With the switch on, the host still logs its laptop-mode text for every folder launch.
- `FolderSheetGetXController` folders do not use this path.
- The folder close animation runs together with the app launch animation.

## Launcher layout margins

The phone grid geometry comes from `ComputePipeline` handlers, not the legacy
`PhoneDeviceRules`/`GridSizeCalRules`. `PhoneCellSizeHandler.calVariableValues` builds
`ComputeContext.padding` with `Insets.copyWith(top: d6 + d7, bottom: -d1)`:
- `d7` is the closure's extra top space (context `+0x53` on 801030308). `padding.top` places
  the workspace grid; the leftover height is not redistributed, so the icons move.
- `d1` is the Dock bottom margin (search bar margin, plus 62 when the search bar shows, plus
  the hotseat height). `GridController.hotSeatsMarginBottom` reads `|padding.bottom|` and
  places the whole hotseat layer, so the Dock icons and the search button move together.
- `GridController.searchBarMarginBottom` reads the separate `ComputeContext` field fed from
  context `+0x33`. Offsetting it showed no visible effect on 801030308: the phone search
  button is laid out inside the hotseat. An independent search offset needs that layout first.

`launcher_margin` installs two LSPosed inline hooks once either offset is nonzero; they stay
installed, and zero offsets reproduce the host. State is `hypertweak_launcher_margin` (logical px
doubles). The bottom offset is split by sign:
- Padding window (`fadd d8, d6, d7` …): the shim adds `top` to `d7` and the lift (bottom > 0) to
  `d1`, then continues in the LSPosed backup. Lifting also shrinks the workspace above the Dock.
- `GridController.hotSeatsMarginBottom` returns `|padding.bottom| + screenMarginBottom`, so a
  negative `d1` would flip the Dock back up. `padding.bottom` itself must stay non-positive:
  `workspaceCellPaddingBottom` and `FolderClingGetxController.getFolderInitPaddingBottom` read it
  signed. Lowering (bottom < 0) is therefore added to the getter's result, held at zero, by
  replacing `ldur d1, [x29, #-0x10]; fadd d2, d1, d0; mov v0, v2; mov x15, x29` and resuming at
  the epilogue. The workspace does not move. Every hotseat consumer (Dock, search button, hit
  tests, page indicator) calls this getter; none inlines it. The shim records the host value at
  offset 40: 32.08 dp on 801030308, hence the -32 floor.
- `GridConfig.==` compares every value field, padding included, and a reload whose config
  compares equal does not re-lay out the hotseat. Lowering alone changes no field, so the lift
  slot then carries a sub-pixel mark (2^-20 px per dp, never negative) to make each offset a
  distinct config.

Resolution:
- A 48-word masked block (`ldur w3, [x2, #F]` … `cmp x0, x3`) and the 24-word getter tail (abs,
  spill, `bl screenMarginBottom`, sum, epilogue) are each unique on 801030308 (`0x18482cc`,
  `0x919d74`), 9239 and 9226. Register numbers are exact; displacements, pool slots, calls and
  branch offsets are masked.
- `DecodeLauncherMargin` decodes the `Insets.copyWith` call; `DecodeHotseatMargin` requires the
  getter body to end at the matched `ret` and the call to reach a Dart function. Both reject any
  branch in the body landing inside their window.

Coexistence: the desktop grid rule verifies the whole values body with `kGridValues`. It reads
the margin windows' original bytes through `LauncherMarginOwnedWindows` / `OwnedCodeWindow`, so
either rule may install first. With both windows filled, every other target still resolves.

Live refresh: each offset change makes the next preparation call `RequestDesktopGridReload`. Other changes that replay the same offsets leave the layout generation untouched. The
grid frame bridge dispatches `GridController.loadGridConfig(26)` once while no grid transaction
runs (log `desktop grid layout reload dispatched`). A nonzero offset sets
`SetDesktopGridBridgeWanted`, which installs the passive grid hooks (geometry 0) and the icon-scale
frame dispatch without a grid or icon-size request; storage, journal and restore still follow
`DesktopGridNeedsPreparation`. The want lasts while a reload is pending, so returning to zero
still reloads once.

The setting is `launcher_layout_margins`, a packed Int (`LauncherLayoutMargins`): top in the
low signed byte (-48..120), bottom in the next (-32..96). Kotlin clamps an out-of-range stored
value rather than rejecting the snapshot. It travels as the extra
`hypertweak_rule_layout_margins`, ledger slot 25, and persists in its own native record
`layout_margins` (schema 1, checksum). An absent or malformed value is 0.

Limitations:
- Live refresh needs the grid metadata and the icon-scale frame contracts. If either is rejected
  after an OTA, offsets apply after a launcher restart; the UI says so as a fallback.
- The search button cannot be offset separately from the Dock yet.
- Only the phone cell-size handler is covered; Pad/fold handlers are untouched.

## Notification badges follow the icon color

The `badge_color` target recolors desktop and folder-icon notification badges
(`MessageDecorationBox`) with each app's icon color. The switch is
`KEY_LAUNCHER_BADGE_ICON_COLOR`, settings option bit 29 (schema 15).

Hook point:
- An inline hook replaces the 16-byte `Color.withAlpha` tail
  (`stur d2, [x0, #0x1f]; mov x15, x29; ldp x29, x30, [x15], #0x10; ret`). The tail must match
  exactly, because the shim replays it.
- The fast path is one load and one compare: x30 must be `_buildDecoration`'s return from its
  virtual withAlpha call. `[x29+8]` must also be the ValueListenableBuilder closure's return
  into `_buildDecoration`. The direct path, which builds an empty, invisible badge, is ignored.
- withAlpha always allocates a fresh Color. The callback overwrites only its r/g/b doubles, so
  the host keeps animating alpha. Nothing is allocated, no barrier is needed and no Dart code is
  called. When the input Color equals the result, the call is rejected.

Identity: `HyperTweakBadgeColorApply` resolves the package through the Element tree, reading
every hop with `process_vm_readv` and checking each class.
- The path is VLB context → `_parent` box element (its widget is the closure's box) →
  middle builder (CID from its allocation) → `GetBuilder`. The GetBuilder's update id must be
  the pool's `shortcut_icon_controller_message_id`.
- The state's controller must equal the controller the middle builder captured. Its
  `shortCutInfoModel` CID must lie in the ShortcutInfoModel range.
- That range is taken from `CellLayoutGetxController._itemPackageName`, whose
  `is ShortcutInfoModel` test guards a direct call. The decoder requires that call to land on the
  decoded `ShortcutInfoModel.getPackageName`.
- The package comes from `getPackageName`'s own fields: the intent component's package,
  otherwise the model's. OneByteString data offset is learned from the known id string.
- Element `_parent`, `_widget` and `StatefulElement._state` come from `visitAncestorElements`
  and the Stateless/Stateful `build` pair.

Color source:
- The launcher has no Java hooks, so SystemUI's `LauncherBadgeColors` samples every launchable
  app with `presentation/icon/AppIconColor`. This is the same sampler that app-volume colors use.
  It samples the launcher activity's icon, not the application icon: apps that switch icons
  through activity aliases declare a different icon per alias. The cache is keyed by that
  component, and `PACKAGE_CHANGED` (alias enable/disable) drops the package's entry.
- A multicolor logo has no single accent; the heaviest saturated hue bin wins (Play Store's
  yellow, blue and red bins are close).
- Each color is darkened until white text reaches 3:1 contrast. In icon tint modes (>= 2) every
  app gets the applied tint instead.
- The table is sent after each settings publication on the same carrier action, marked by
  `hypertweak_badge_schema`. It holds `hypertweak_badge_<i>` = `fnv1a32(package) << 32 | argb`
  entries, keys strictly ascending, at most 1024. Colliding hashes are dropped.
- The native capture uses the settings carrier's SystemUI authentication but never touches the
  settings snapshot. The table sits behind a seqlock, and the UI thread binary-searches it.
- A package missing from the table keeps the host color.

Host limitations:
- Already-built badges change only when the host rebuilds them: on a new or changed count, or
  on a launcher restart. This includes toggling the switch and table updates.
- The host's only badge-wide rebuild is `MessageBadgeColorController._onThemeChanged`. It hangs
  off a theme notifier with no external trigger.
- Icon-reload signals such as a `key_monochrome` change notification do not rebuild the badge
  subtree, so the module sends none. The switch summary tells the user to restart the launcher.
- A folder's own badge keeps the host color.
- Badges of icons inside a folder do follow their apps.

Tests:
- `app/src/test/cpp/badge_color_target_test.cpp`, run against an external 801030308 `libapp.so`,
  checks the resolved sites, decoded slots, fields and CIDs, and the mutation rejects.
- `run_badge_color_abi_test.py <NDK-clang>`, using Unicorn and pyelftools, runs the shim
  against a callback stub that clobbers every caller-saved register, NZCV and FPSR. It checks
  three things:
  - Off the call site, the stock tail runs.
  - When the rule is not ready, the callback is never reached.
  - On the call site, the callback's arguments arrive and the native stack is aligned. All Dart
    registers, q registers, flags and FPCR/FPSR then survive, except the scratch x16.
- The ledger and FNV vectors are in `NativeSnapshotLedgerTest`.

### Home clock widget

The OS4 switch `launcher_clock_widget` defaults off. Setting 22 travels as the optional
`hypertweak_rule_clock_widget` boolean, ledger slot 26. The widget_clock family pairs
the two MamlLifecycleGuard transitions by their shared closure allocator, logger and
sendAction calls, verifies distinct title and action frame reloads in either order
at discovery and installation, and derives the string CID pair from
String equality. The hooks observe transitions before the controller call. They retain
only numeric widget IDs in the Flutter UI thread, exclude thumbnails and match 时钟,
時鐘 or Clock/clock in MAML titles. This excludes arbitrary Android AppWidgets and
unlabelled/custom clock themes. A silent disposal without pause can leave stale state.
The eventfd worker sends only aggregate visibility and boot time to SystemUI. The
publisher checks launcher identity, owns a dedicated DISABLE_CLOCK token, and clears
it on disable or retirement. A foreground check runs only while hidden to recover
from launcher exit. Settings replay republishes the surviving native observation.
With an older payload, refresh Home once. A newly installed observer needs the next
MAML transition. No logcat reader or external process is involved.

Run widget_clock_rule_test.cpp against the verified libapp.so with the same units as
dart_probe and run_widget_clock_abi_test.py with NDK clang. Test page switches,
app launch/return, stack changes, removal, disable, reset and hot reload on device.

### Bottom corner actions

Both lower corners publish their launcher gate through the optional `bottom_corners` native settings
field (ID 23), paired with per-side string specs (`bottom_corner_left_action` and
`bottom_corner_right_action`, routed via `systemui.bottom_corners` and `system.power_button`).
Each native three-bit slot carries follow system (0), off (1), custom/default assistant (2),
Google Lens (3), or Circle to Search (4). Extended actions (flashlight, force stop current app,
screenshot, switch to previous app, lock screen, expand notifications, expand Control Center, and
`assistant:<packageName>` for any installed system assistant) reuse native slot 2 so the launcher
ABI stays unchanged, while empty string specs fall back to the legacy 3-bit slot on upgrade.
The native settings ledger and the shared runtime dispatcher deliver the packed gate to
Launcher and SystemUI, with the string specs and assistant/Lens dependencies delivered to
SystemUI, system_server and Google.

The `bottom_corner_actions` target resolves the geometry and admission branch inside the Dart
corner recognizer, and the argument stores in the sole assistant wrapper’s Dart serializer. The geometry
resolver decodes the unboxed down-X and width offsets. The admission shim preserves the stock
decision for Follow System, rejects Off before claiming a regular gesture, and admits custom
actions through the host's existing angle, distance, rotation and cancellation handling. The
normal-assistant gate is where Xiaomi's Google-only availability reaches the recognizer. The
special edit-mode path remains host-controlled. Both patches must be installed before either
takes effect. Stable passive continuations avoid freeing live Dart trampolines during a settings
change. Unknown layouts decline installation.

The dispatch shim writes the side marker directly into the serialized `triggered_by` slot.
The Dart compiler folded both arguments into constants inside the serializer. Managed calls
retain their original addresses and the host invocation type is preserved. SystemUI accepts the marker only from
the verified Launcher Binder operation and removes it before running host code. System_server
keeps the selected assistant aligned while at least one binding needs it, and rolls back the
saved values when the final binding is removed. Lens uses its existing GSA compatibility route, gated by a distinct corner-launch marker. Circle to
Search reuses the existing SystemUI bridge. System actions execute inside SystemUI (`TOGGLE_TORCH`,
`CAPTURE_SCREENSHOT`, `PowerManager.goToSleep`, `StatusBarManager.expandNotificationsPanel` /
`expandSettingsPanel`, `ActivityManager.forceStopPackage`, and `startActivityFromRecents` /
`moveTaskToFront`). Specific installed assistants launch a full voice-interaction session via
`AssistUtils.showSessionForActiveService`; when the target differs from the active voice service,
SystemUI temporarily switches `assistant` and `voice_interaction_service` under a bounded
`hypertweak_temp_assist_until` lease (so `DefaultAssistantHooker` defers alignment), hooks
`AssistManager`'s own `IVoiceInteractionSessionListener$Stub#onVoiceSessionHidden` structurally
(avoiding a leaked Binder stub on hot reload), and restores the original settings once the session
hides or times out.

Run the Dart host probe against the actual APK snapshot, including a mutated admission and
dispatch window. Run `run_bottom_corner_abi_test.py` with NDK clang and the native snapshot and
runtime routing JVM tests. Device acceptance is separate for the two sides, off, a non-Google
assistant, optional providers, and restoring stock navigation.
