// SPDX-License-Identifier: Apache-2.0
//
// Launcher input and in-process hooks: MotionEvent action getters (DOWN maintenance), contextual-search long press, the PackageManager feature gate, XiaoAi Bundle reads, the Dart feature profile, launcher dlopen observation and the SfAnim CLOSE_TO_HOME start.
// Split from miui_home_native_hook.cpp; shared declarations are in
// miui_home_hook_internal.h.
#include "miui_home_hook_internal.h"

namespace miui_home_hook::detail {

namespace {

// The last DOWN (by MotionEvent address) that ran rule maintenance on this input
// thread, so a getter called repeatedly for one DOWN maintains once.
thread_local uintptr_t g_last_dart_maintenance_down = 0u;

}  // namespace

void ResetActionDownMaintenanceForThread() {
    g_last_dart_maintenance_down = 0u;
}

// Read-only cancellation evidence at the physical monitor that starts
// Xiaomi's detector, before redirection can bypass the long-press manager.
void RecordContextualMotion(void* event, uintptr_t receiver, int32_t action, int64_t down_time) {
    if (event == nullptr || AtomicLoad(&g_contextual_search_enabled) == 0u || gettid() != getpid()) return;
    const auto device = reinterpret_cast<MotionEventIntFn>(AtomicLoad(&g_motion_get_device_id));
    const auto source = reinterpret_cast<MotionEventIntFn>(AtomicLoad(&g_motion_get_source));
    const auto raw_x = reinterpret_cast<MotionEventIndexedFloatFn>(AtomicLoad(&g_motion_get_raw_x));
    const auto raw_y = reinterpret_cast<MotionEventIndexedFloatFn>(AtomicLoad(&g_motion_get_raw_y));
    if (device == nullptr || source == nullptr || raw_x == nullptr || raw_y == nullptr) return;
    const auto before = g_contextual_motion_gate.read();
    const int32_t masked = action & 0xff;
    g_contextual_motion_gate.observe(receiver, getpid(), down_time, device(event), source(event),
            masked, raw_x(event, 0), raw_y(event, 0));
    const auto after = g_contextual_motion_gate.read();
    if ((masked == 0 && before.down_time != down_time) || (!before.cancelled && after.cancelled))
        __android_log_print(ANDROID_LOG_INFO, kLogTag,
                "native contextual-search input action=%d down=%" PRId64 " valid=%u cancelled=%u y=%.1f",
                masked, down_time, after.valid ? 1u : 0u, after.cancelled ? 1u : 0u,
                static_cast<double>(after.y));
}

void HookContextualLongPressInput(void* self, uintptr_t token, void* receiver,
                                  void* event, uint32_t index) {
    if (index >= kLauncherInputSlotCount) return;
    LauncherInputHookSlot& slot = g_launcher_input_slots[index];
    const auto original = reinterpret_cast<ContextualLongPressInputFn>(AtomicLoad(&slot.original_contextual_input));
    if (original == nullptr) return;
    const uint32_t home_actions = AtomicLoad(&g_contextual_home_action_count);
    if (home_actions != AtomicLoad(&g_contextual_home_logged_count)) {
        AtomicStore(&g_contextual_home_logged_count, home_actions);
        __android_log_print(ANDROID_LOG_INFO, kLogTag,
                "native Home NavLongPress selected CTS count=%u", home_actions);
    }
    if (event != nullptr && AtomicLoad(&g_contextual_search_enabled) != 0u
            && gettid() == getpid() && EnsureDartStateOwnerForCurrentProcess()) {
        const auto action = reinterpret_cast<MotionEventIntFn>(AtomicLoad(&slot.original_action_masked));
        const auto down_time = reinterpret_cast<MotionEventLongFn>(AtomicLoad(&g_motion_get_down_time));
        if (action != nullptr && down_time != nullptr)
            RecordContextualMotion(event, 1u, action(event) & 0xff, down_time(event));
    }
    original(self, token, receiver, event); // Preserve native acknowledgement and dispatch.
}
void HookContextualLongPressInput0(void* self, uintptr_t token, void* receiver, void* event) {
    HookContextualLongPressInput(self, token, receiver, event, 0u);
}
void HookContextualLongPressInput1(void* self, uintptr_t token, void* receiver, void* event) {
    HookContextualLongPressInput(self, token, receiver, event, 1u);
}
void HookContextualLongPressInput2(void* self, uintptr_t token, void* receiver, void* event) {
    HookContextualLongPressInput(self, token, receiver, event, 2u);
}
void HookContextualLongPressInput3(void* self, uintptr_t token, void* receiver, void* event) {
    HookContextualLongPressInput(self, token, receiver, event, 3u);
}
bool InstallContextualLongPressInputForSlot(uint32_t index) {
    if (index >= kLauncherInputSlotCount) return false;
    auto& slot = g_launcher_input_slots[index];
    if (AtomicLoad(&slot.contextual_input_entry) == 0u) return false;
    if (AtomicLoad(&slot.original_contextual_input) != nullptr) return true;
    constexpr ContextualLongPressInputFn hooks[kLauncherInputSlotCount] = {
            HookContextualLongPressInput0, HookContextualLongPressInput1,
            HookContextualLongPressInput2, HookContextualLongPressInput3,
    };
    return InstallInlineHook(reinterpret_cast<void*>(AtomicLoad(&slot.contextual_input_entry)),
            reinterpret_cast<void*>(hooks[index]), &slot.original_contextual_input) == kHookSuccess
            && AtomicLoad(&slot.original_contextual_input) != nullptr;
}
void RepairContextualLongPressInputIfRemapped(uint32_t index) {
    if (index >= kLauncherInputSlotCount) return;
    auto& slot = g_launcher_input_slots[index];
    if (AtomicLoad(&slot.base) != reinterpret_cast<uintptr_t>(AtomicLoad(&g_launcher_base))) return;
    const auto entry = AtomicLoad(&slot.contextual_input_entry);
    if (entry == 0u || AtomicLoad(&slot.original_contextual_input) == nullptr
            || memcmp(reinterpret_cast<const void*>(entry), slot.contextual_input_prologue, 32u) != 0) return;
    g_contextual_motion_gate.invalidate();
    const int removed = RemoveInlineHook(reinterpret_cast<void*>(entry));
    AtomicStore(&slot.original_contextual_input, static_cast<void*>(nullptr));
    if (removed != kHookSuccess || !InstallContextualLongPressInputForSlot(index)) {
        AtomicStore(&slot.contextual_input_entry, uintptr_t{0});
        Log(ANDROID_LOG_WARN, "native contextual-search long-press monitor repair unavailable");
    }
}

NativeResult HookPackageManagerHasSystemFeatureForSlot(
        void* package_manager, const char* name, size_t name_length,
        uint32_t flags, uint32_t slot_index) {
    if (slot_index >= kLauncherInputSlotCount) return NativeResult{};
    LauncherInputHookSlot& slot = g_launcher_input_slots[slot_index];
    PackageManagerHasSystemFeatureFn original =
            reinterpret_cast<PackageManagerHasSystemFeatureFn>(
                    AtomicLoad(&slot.original_has_system_feature));
    if (original == nullptr) return NativeResult{};
    NativeResult result = original(package_manager, name, name_length, flags);
    const bool contextual_feature = IsExactCallbackName(
            name, name_length, kPlatformContextualSearchFeature) ||
            IsExactCallbackName(name, name_length,
                                kGoogleContextualSearchFeature);
    if (!contextual_feature) return result;
    __atomic_fetch_add(&g_contextual_feature_query_count, uint32_t{1},
                       __ATOMIC_RELAXED);
    if (AtomicLoad(&g_contextual_search_enabled) != 0u &&
            IsNativeSuccess(result) && result.bytes[1] == uint8_t{0}) {
        // HyperOS PackageManager_has_system_feature returns Result<bool> in
        // the 48-byte native wrapper: byte 0 is the Result tag and byte 1 is
        // the successful boolean. Preserve errors and already-true results.
        result.bytes[1] = uint8_t{1};
        __atomic_fetch_add(&g_contextual_feature_override_count, uint32_t{1},
                           __ATOMIC_RELAXED);
    }
    return result;
}

NativeResult HookPackageManagerHasSystemFeature0(
        void* package_manager, const char* name, size_t name_length,
        uint32_t flags) {
    return HookPackageManagerHasSystemFeatureForSlot(
            package_manager, name, name_length, flags, 0u);
}
NativeResult HookPackageManagerHasSystemFeature1(
        void* package_manager, const char* name, size_t name_length,
        uint32_t flags) {
    return HookPackageManagerHasSystemFeatureForSlot(
            package_manager, name, name_length, flags, 1u);
}
NativeResult HookPackageManagerHasSystemFeature2(
        void* package_manager, const char* name, size_t name_length,
        uint32_t flags) {
    return HookPackageManagerHasSystemFeatureForSlot(
            package_manager, name, name_length, flags, 2u);
}
NativeResult HookPackageManagerHasSystemFeature3(
        void* package_manager, const char* name, size_t name_length,
        uint32_t flags) {
    return HookPackageManagerHasSystemFeatureForSlot(
            package_manager, name, name_length, flags, 3u);
}

uint64_t HookBundleGetBooleanForSlot(void* bundle, const char* key,
                                     size_t key_length,
                                     uint32_t slot_index,
                                     uintptr_t return_pc) {
    if (slot_index >= kLauncherInputSlotCount) return uint64_t{1};
    LauncherInputHookSlot& slot = g_launcher_input_slots[slot_index];
    BundleGetBoolFn original = reinterpret_cast<BundleGetBoolFn>(
            AtomicLoad(&slot.original_bundle_get_boolean));
    if (original == nullptr) return uint64_t{1};
    const uint64_t result = original(bundle, key, key_length);
    const uintptr_t base = AtomicLoad(&slot.base);
    const auto* profile = AtomicLoad(&slot.profile);
    const bool exact_xiaoai_call =
            AtomicLoad(&slot.xiaoai_state) == uint32_t{3} &&
            base != 0u && profile != nullptr &&
            profile->xiaoai_bundle_bool_return_offset != 0u &&
            return_pc == base +
                    profile->xiaoai_bundle_bool_return_offset &&
            key != nullptr && key_length == 7u &&
            memcmp(key, "isEnter", 7u) == 0;
    if (!exact_xiaoai_call || (result & uint64_t{1}) != 0u) return result;
    // The exact live voice-assistant window and this caller's isEnter result
    // were observed together: true means the overlay is showing. Publish the
    // semantic visibility while preserving malformed/error results above.
    const uint32_t observed = ((result >> 8u) & uint64_t{1}) != 0u
            ? uint32_t{2} : uint32_t{1};
    __atomic_fetch_add(&g_xiaoai_state_observe_count, uint32_t{1},
                       __ATOMIC_RELAXED);
    __atomic_store_n(&g_xiaoai_state_observed, observed, __ATOMIC_RELEASE);
    PublishXiaoAiStateForCurrentGeneration();
    return result;
}

#define DEFINE_XIAOAI_BOOLEAN_HOOK(index)                                  \
    uint64_t HookBundleGetBoolean##index(                                  \
            void* bundle, const char* key, size_t key_length) {            \
        const uintptr_t return_pc = reinterpret_cast<uintptr_t>(           \
                __builtin_extract_return_addr(__builtin_return_address(0))); \
        return HookBundleGetBooleanForSlot(                                \
                bundle, key, key_length, index##u, return_pc);             \
    }

DEFINE_XIAOAI_BOOLEAN_HOOK(0)
DEFINE_XIAOAI_BOOLEAN_HOOK(1)
DEFINE_XIAOAI_BOOLEAN_HOOK(2)
DEFINE_XIAOAI_BOOLEAN_HOOK(3)

#undef DEFINE_XIAOAI_BOOLEAN_HOOK

const miui_home_profiles::LauncherProfile* ResolveDartFeatureProfile(
        void* dart_handle, bool retry_rejected) {
    const auto* current = AtomicLoad(&g_resolved_dart_profile);
    if (current != nullptr) return current;
    const auto* launcher = CurrentLauncherProfile();
    if (dart_handle == nullptr || !NeedsDartFeatureResolution(launcher)) {
        return nullptr;
    }
    uint32_t expected = 0u;
    if (retry_rejected) {
        const uint32_t state = AtomicLoad(&g_dart_profile_resolve_state);
        if (state < static_cast<uint32_t>(
                           miui_home_dart_profile::ResolveStage::
                                   kRejectedElf)) {
            return nullptr;
        }
        expected = state;
    }
    if (!__atomic_compare_exchange_n(&g_dart_profile_resolve_state, &expected,
                                     uint32_t{1}, false,
                                     __ATOMIC_ACQ_REL, __ATOMIC_ACQUIRE)) {
        return nullptr;
    }
    void* instructions = dlsym(dart_handle,
                               kDartSnapshotInstructionsSymbol);
    void* build_id = dlsym(dart_handle, kDartSnapshotBuildIdSymbol);
    Dl_info info{};
    const bool mapped = instructions != nullptr && build_id != nullptr &&
            dladdr(instructions, &info) != 0 && info.dli_fbase != nullptr &&
            IsDartLibraryPath(info.dli_fname);
    auto* base = mapped ? static_cast<uint8_t*>(info.dli_fbase) : nullptr;
    const bool resolved = mapped &&
            miui_home_dart_profile::ResolveDartFeatureProfile(
                    base, instructions, build_id, *launcher,
                    &g_dart_profile_storage, &g_dart_profile_diagnostics);
    __atomic_store_n(&g_dart_drawer_candidate_count,
            g_dart_profile_diagnostics.drawer_candidate_count,
            __ATOMIC_RELAXED);
    __atomic_store_n(&g_dart_transition_candidate_count,
            g_dart_profile_diagnostics.transition_candidate_count,
            __ATOMIC_RELAXED);
    __atomic_store_n(&g_dart_overview_enter_candidate_count,
            g_dart_profile_diagnostics.overview_enter_candidate_count,
            __ATOMIC_RELAXED);
    __atomic_store_n(&g_dart_overview_exit_candidate_count,
            g_dart_profile_diagnostics.overview_exit_candidate_count,
            __ATOMIC_RELAXED);
    __atomic_store_n(&g_dart_editing_candidate_count,
            g_dart_profile_diagnostics.editing_candidate_count,
            __ATOMIC_RELAXED);
    __atomic_store_n(&g_dart_drawer_resolved_offset,
            g_dart_profile_diagnostics.drawer_progress_end_offset,
            __ATOMIC_RELAXED);
    __atomic_store_n(&g_dart_transition_resolved_offset,
            g_dart_profile_diagnostics.drawer_transition_complete_offset,
            __ATOMIC_RELAXED);
    __atomic_store_n(&g_dart_overview_enter_resolved_offset,
            g_dart_profile_diagnostics.overview_enter_offset,
            __ATOMIC_RELAXED);
    __atomic_store_n(&g_dart_overview_exit_resolved_offset,
            g_dart_profile_diagnostics.overview_exit_offset,
            __ATOMIC_RELAXED);
    __atomic_store_n(&g_dart_editing_resolved_offset,
            g_dart_profile_diagnostics.editing_query_offset,
            __ATOMIC_RELAXED);
    if (!resolved) {
        __atomic_store_n(
                &g_dart_profile_resolve_state,
                static_cast<uint32_t>(g_dart_profile_diagnostics.stage),
                __ATOMIC_RELEASE);
        __android_log_print(
                ANDROID_LOG_WARN, kLogTag,
                "mapped Dart AOT feature family was absent or ambiguous "
                "stage=%u drawer=%u transition=%u overview=%u/%u editing=%u",
                static_cast<uint32_t>(g_dart_profile_diagnostics.stage),
                g_dart_profile_diagnostics.drawer_candidate_count,
                g_dart_profile_diagnostics.transition_candidate_count,
                g_dart_profile_diagnostics.overview_enter_candidate_count,
                g_dart_profile_diagnostics.overview_exit_candidate_count,
                g_dart_profile_diagnostics.editing_candidate_count);
        return nullptr;
    }
    AtomicStore(&g_resolved_dart_profile,
                static_cast<const miui_home_profiles::LauncherProfile*>(
                        &g_dart_profile_storage.profile));
    __atomic_store_n(
            &g_dart_profile_resolve_state,
            static_cast<uint32_t>(
                    miui_home_dart_profile::ResolveStage::kComplete),
            __ATOMIC_RELEASE);
    __atomic_store_n(&g_drawer_state_hook_state, uint32_t{1},
                     __ATOMIC_RELEASE);
    __atomic_store_n(&g_overview_state_hook_state, uint32_t{1},
                     __ATOMIC_RELEASE);
    __atomic_store_n(&g_editing_state_hook_state, uint32_t{1},
                     __ATOMIC_RELEASE);
    __android_log_print(
            ANDROID_LOG_INFO, kLogTag,
            "resolved mapped Dart drawer, Overview, and editing family "
            "candidates=%u/%u/%u/%u/%u offsets=0x%" PRIxPTR
            "/0x%" PRIxPTR "/0x%" PRIxPTR "/0x%" PRIxPTR
            "/0x%" PRIxPTR,
            g_dart_profile_diagnostics.drawer_candidate_count,
            g_dart_profile_diagnostics.transition_candidate_count,
            g_dart_profile_diagnostics.overview_enter_candidate_count,
            g_dart_profile_diagnostics.overview_exit_candidate_count,
            g_dart_profile_diagnostics.editing_candidate_count,
            g_dart_profile_diagnostics.drawer_progress_end_offset,
            g_dart_profile_diagnostics.drawer_transition_complete_offset,
            g_dart_profile_diagnostics.overview_enter_offset,
            g_dart_profile_diagnostics.overview_exit_offset,
            g_dart_profile_diagnostics.editing_query_offset);
    return &g_dart_profile_storage.profile;
}

void* HookLauncherDlopenForSlot(
        const char* filename, int flags, uint32_t slot_index) {
    if (slot_index >= kLauncherInputSlotCount) return nullptr;
    LauncherInputHookSlot& slot = g_launcher_input_slots[slot_index];
    DlopenFn original = reinterpret_cast<DlopenFn>(
            AtomicLoad(&slot.original_dlopen));
    if (original == nullptr) return nullptr;
    void* result = original(filename, flags);
    if (result != nullptr && IsDartLibraryPath(filename)) {
        const auto* profile = ResolveDartFeatureProfile(result);
        if (profile != nullptr) {
            TryInstallDartDrawerStateHook(result, profile);
            TryInstallDartOverviewStateHook(result, profile);
            TryInstallDartEditingStateHook(result, profile);
            TryInstallDartContextualHomeAction(result, profile);
        } else {
            const auto* launcher = CurrentLauncherProfile();
            const uint32_t dart_stage = AtomicLoad(
                    &g_dart_profile_resolve_state);
            if (launcher != nullptr && g_launcher_base != nullptr &&
                    StringsEqual(launcher->id, "runtime-side-v1") &&
                    dart_stage >= static_cast<uint32_t>(
                            miui_home_dart_profile::ResolveStage::
                                    kRejectedElf)) {
                if (AtomicLoad(&g_overview_state_hook_state) == uint32_t{1}) {
                    __atomic_store_n(&g_overview_state_hook_state,
                                     uint32_t{2}, __ATOMIC_RELEASE);
                }
                if (AtomicLoad(&g_editing_state_hook_state) == uint32_t{1}) {
                    __atomic_store_n(&g_editing_state_hook_state,
                                     uint32_t{2}, __ATOMIC_RELEASE);
                }
            }
        }
        hypertweak::native::ObserveNativeRuleDartLibrary(result);
        hypertweak::native::NotifyNativeRulesLibraryLoaded(filename, result);
    }
    return result;
}

void* HookLauncherDlopen0(const char* filename, int flags) {
    return HookLauncherDlopenForSlot(filename, flags, 0u);
}
void* HookLauncherDlopen1(const char* filename, int flags) {
    return HookLauncherDlopenForSlot(filename, flags, 1u);
}
void* HookLauncherDlopen2(const char* filename, int flags) {
    return HookLauncherDlopenForSlot(filename, flags, 2u);
}
void* HookLauncherDlopen3(const char* filename, int flags) {
    return HookLauncherDlopenForSlot(filename, flags, 3u);
}

void MaintainLauncherHooksOnActionDown(uint32_t slot_index) {
    hypertweak::native::RequestNativeRulePreparation();
    RepairBusinessHooksIfRemapped(slot_index);
    RepairContextualLongPressInputIfRemapped(slot_index);
    EnsureDartStatePublisherThread();
    const auto* profile = CurrentDartFeatureProfile();
    if (profile == nullptr &&
            NeedsDartFeatureResolution(CurrentLauncherProfile()) &&
            AtomicLoad(&g_dart_profile_resolve_state) == uint32_t{0}) {
        // libflutter may own the AOT load rather than calling through
        // libapp_launcher's PLT. Acquire only the already-loaded image.
        TryResolveAndInstallLoadedDartProfile();
        profile = CurrentDartFeatureProfile();
    }
    const uint32_t remap_mask = DetectDartStateHookRemapMask(profile);
    uint32_t expected = 0u;
    if (remap_mask != 0u && __atomic_compare_exchange_n(
                &g_dart_remap_repair_in_flight, &expected, uint32_t{1},
                false, __ATOMIC_ACQ_REL, __ATOMIC_ACQUIRE)) {
        __atomic_fetch_or(&g_dart_remap_pending_mask, remap_mask,
                          __ATOMIC_ACQ_REL);
        if (PrepareDartStateHookRetirement(remap_mask)) {
            InvalidateDartStateOwnerForRemap();
            RepairDartDrawerStateHookIfRemapped(
                    profile,
                    (remap_mask & kDartDrawerRemapped) != 0u);
            RepairDartOverviewStateHookIfRemapped(profile, remap_mask);
            RepairDartEditingStateHookIfRemapped(
                    profile,
                    (remap_mask & kDartEditingRemapped) != 0u);
            FinishDartStateHookRetirement(remap_mask);
            __atomic_store_n(&g_dart_remap_pending_mask,
                             DetectDartStateHookRemapMask(profile),
                             __ATOMIC_RELEASE);
        }
        __atomic_store_n(&g_dart_remap_repair_in_flight, uint32_t{0},
                         __ATOMIC_RELEASE);
    }
    TryInstallLoadedDartDrawerStateHook(profile);
    // Rule maintenance and prepared-target consumption on this boundary.
    hypertweak::native::MaintainNativeRulesOnActionDown(g_dart_app_handle);
    void* dart_handle = AtomicLoad(&g_dart_app_handle);
    if (dart_handle != nullptr && profile != nullptr)
        TryInstallDartContextualHomeAction(dart_handle, profile);
}

int32_t HookMotionGetActionForSlot(void* event, uint32_t slot_index,
                                   bool masked) {
    if (slot_index >= kLauncherInputSlotCount) return -1;
    if (!EnsureDartStateOwnerForCurrentProcess()) return -1;
    // hyos_spawner can resolve app_entry_point before the final Launcher child
    // remaps the APK-backed libapp_launcher text.  The PLT hooks survive that
    // transition, while inherited inline-hook state can outlive the actual
    // text patch. Repair only the exact return-epilogue loss;
    // the triggering stream remains native because its outer handler may
    // already be on the stack.
    LauncherInputHookSlot& slot = g_launcher_input_slots[slot_index];
    void* target = masked ? slot.original_action_masked
                          : slot.original_action;
    MotionEventIntFn original = reinterpret_cast<MotionEventIntFn>(
            AtomicLoad(&target));
    if (original == nullptr) return -1;
    const int32_t action = original(event);
    RecordLastMotionEvent(event);
    if ((action & 0xff) == 0) {
        const uintptr_t down_identity = reinterpret_cast<uintptr_t>(event);
        if (g_last_dart_maintenance_down != down_identity) {
            g_last_dart_maintenance_down = down_identity;
            MaintainLauncherHooksOnActionDown(slot_index);
        }
        // Dart observers only store epoch-bound atomics and wake the sleeping
        // dispatcher. Do not publish from a MotionEvent getter: its native
        // caller can still be an active Flutter/Rust 1.ui frame.
        __atomic_fetch_add(&g_motion_down_capture_count, uint32_t{1},
                           __ATOMIC_RELAXED);
    } else {
        g_last_dart_maintenance_down = 0u;
    }
    CaptureMotionAction(event, action);
    return action;
}

int32_t HookMotionGetAction0(void* event) {
    return HookMotionGetActionForSlot(event, 0u, false);
}
int32_t HookMotionGetAction1(void* event) {
    return HookMotionGetActionForSlot(event, 1u, false);
}
int32_t HookMotionGetAction2(void* event) {
    return HookMotionGetActionForSlot(event, 2u, false);
}
int32_t HookMotionGetAction3(void* event) {
    return HookMotionGetActionForSlot(event, 3u, false);
}
int32_t HookMotionGetActionMasked0(void* event) {
    return HookMotionGetActionForSlot(event, 0u, true);
}
int32_t HookMotionGetActionMasked1(void* event) {
    return HookMotionGetActionForSlot(event, 1u, true);
}
int32_t HookMotionGetActionMasked2(void* event) {
    return HookMotionGetActionForSlot(event, 2u, true);
}
int32_t HookMotionGetActionMasked3(void* event) {
    return HookMotionGetActionForSlot(event, 3u, true);
}

void HookContextualLongPressHandler(void* closure, uint32_t trigger_mode) {
    __atomic_fetch_add(&g_contextual_long_press_trigger_count, uint32_t{1}, __ATOMIC_RELAXED);
    const auto original = reinterpret_cast<ContextualLongPressHandlerFn>(
            AtomicLoad(&g_original_contextual_long_press_handler));
    const auto invoke = reinterpret_cast<ContextualSearchInvokeFn>(AtomicLoad(&g_contextual_search_invoke));
    bool observer_ready = false;
    const uintptr_t current_base = reinterpret_cast<uintptr_t>(AtomicLoad(&g_launcher_base));
    for (const auto& slot : g_launcher_input_slots)
        if (current_base != 0u && AtomicLoad(&slot.base) == current_base
                && AtomicLoad(&slot.contextual_input_entry) != 0u
                && AtomicLoad(&slot.original_contextual_input) != nullptr) observer_ready = true;
    // Off, an unknown native enum, or an unreadable closure retains the exact
    // original callback. The two validated native modes are MarkOnly/Feature.
    if (AtomicLoad(&g_contextual_search_enabled) == 0u || invoke == nullptr || !observer_ready
            || original == nullptr || trigger_mode > 1u || closure == nullptr
            || AtomicLoad(reinterpret_cast<void**>(closure)) == nullptr) {
        __atomic_fetch_add(&g_contextual_long_press_passthrough_count, uint32_t{1}, __ATOMIC_RELAXED);
        if (original != nullptr) original(closure, trigger_mode);
        return;
    }
    // Run Xiaomi's normal Fn as MarkOnly: it publishes its own completion
    // marker and forwards the same non-feature mode to its optional callback.
    // That tail is a trigger callback, not a destructor: never call it with a
    // guessed one-argument ABI or accidentally launch XiaoAi beside CTS.
    original(closure, 0u);
    const auto motion = g_contextual_motion_gate.read();
    const bool allowed = motion.allows(getpid()) && AtomicLoad(&g_contextual_search_enabled) != 0u;
    __android_log_print(ANDROID_LOG_INFO, kLogTag,
            "native contextual-search native completion mode=%u allowed=%u coherent=%u"
            " valid=%u cancelled=%u action=%d down=%" PRId64 " down_y=%.1f current_y=%.1f",
            trigger_mode, allowed ? 1u : 0u, motion.coherent ? 1u : 0u,
            motion.valid ? 1u : 0u, motion.cancelled ? 1u : 0u, motion.action,
            motion.down_time, static_cast<double>(motion.down_y), static_cast<double>(motion.y));
    if (!allowed) {
        __atomic_fetch_add(&g_contextual_long_press_upward_cancel_count, uint32_t{1}, __ATOMIC_RELAXED);
        return;
    }
    const uint8_t result = invoke(uint32_t{1});
    __atomic_fetch_add(&g_contextual_search_invoke_count, uint32_t{1}, __ATOMIC_RELAXED);
    __atomic_store_n(&g_contextual_search_invoke_last_result, static_cast<uint32_t>(result), __ATOMIC_RELEASE);
    __android_log_print(ANDROID_LOG_INFO, kLogTag,
            "native contextual-search terminal invoked result=%u", static_cast<unsigned int>(result));
    if (result != 0u && !SendNativeBroadcast("com.takekazex.hypertweak.backgesture.action.CONTEXTUAL_SEARCH_TRIGGERED", nullptr))
        Log(ANDROID_LOG_WARN, "contextual-search trigger haptic signal could not reach SystemUI");
}

// SfAnim CLOSE_TO_HOME, the SurfaceFlinger flight from the closing app to its
// Home icon (or the screen centre). See reports/028-os4-return-home-icon.
constexpr int32_t kSfAnimTypeCloseToHome = 2;

using SfAnimStartFn = uint32_t (*)(void* self, uint8_t* param);

void WriteSfAnimFloat(uint8_t* param, uint32_t offset, float value) {
    memcpy(param + offset, &value, sizeof(value));
}

float ReadSfAnimFloat(const uint8_t* param, uint32_t offset) {
    float value = 0.0f;
    memcpy(&value, param + offset, sizeof(value));
    return value;
}

uint32_t HookSfAnimStartAnimation(void* self, uint8_t* param) {
    const auto original = reinterpret_cast<SfAnimStartFn>(
            AtomicLoad(&g_original_sf_anim_start));
    const auto& layout = g_sf_anim_start_layout;
    int32_t anim_type = -1;
    if (param != nullptr) memcpy(&anim_type, param + layout.anim_type, sizeof(anim_type));
    if (anim_type == kSfAnimTypeCloseToHome) {
        // The first app target's leading i32 is its task id (the same field
        // start_animation compares against its saved task).
        uint8_t* targets = nullptr;
        size_t target_count = 0u;
        int32_t task_id = -1;
        memcpy(&targets, param + layout.app_targets, sizeof(targets));
        memcpy(&target_count, param + layout.app_target_count, sizeof(target_count));
        if (targets != nullptr && target_count >= 1u) {
            memcpy(&task_id, targets + layout.target_task_id, sizeof(task_id));
        }
        ReturnHomeHandoffRecord record{};
        pthread_mutex_lock(&g_return_home_handoff_lock);
        if (g_return_home_handoff.valid && g_return_home_handoff.task_id == task_id &&
                g_return_home_handoff.generation == AtomicLoad(&g_systemui_arbiter_generation) &&
                AtomicLoad(&g_systemui_arbiter_ready) != 0u &&
                MonotonicMillis() - g_return_home_handoff.received_ms <=
                        kReturnHomeHandoffMaxAgeMs) {
            record = g_return_home_handoff;
            g_return_home_handoff.valid = false;
        }
        pthread_mutex_unlock(&g_return_home_handoff_lock);
        if (record.valid) {
            WriteSfAnimFloat(param, layout.w_start, record.right - record.left);
            WriteSfAnimFloat(param, layout.h_start, record.bottom - record.top);
            WriteSfAnimFloat(param, layout.cx_start, (record.left + record.right) * 0.5f);
            WriteSfAnimFloat(param, layout.cy_start, (record.top + record.bottom) * 0.5f);
        }
        __android_log_print(ANDROID_LOG_INFO, kLogTag,
                "CLOSE_TO_HOME task=%d handoff=%lld start w=%.1f h=%.1f cx=%.1f cy=%.1f",
                task_id, static_cast<long long>(record.valid ? record.sequence : 0),
                static_cast<double>(ReadSfAnimFloat(param, layout.w_start)),
                static_cast<double>(ReadSfAnimFloat(param, layout.h_start)),
                static_cast<double>(ReadSfAnimFloat(param, layout.cx_start)),
                static_cast<double>(ReadSfAnimFloat(param, layout.cy_start)));
    }
    return original(self, param);
}

bool InstallSfAnimStartHook(uint8_t* base) {
    miui_home_runtime_profile::SfAnimStartLayout layout{};
    if (base == nullptr ||
            !miui_home_runtime_profile::ResolveSfAnimStartAnimation(base, &layout)) {
        Log(ANDROID_LOG_WARN, "SfAnim start_animation layout unresolved");
        return false;
    }
    g_sf_anim_start_layout = layout;
    if (InstallInlineHook(base + layout.entry_offset,
                          reinterpret_cast<void*>(HookSfAnimStartAnimation),
                          &g_original_sf_anim_start) != kHookSuccess ||
            AtomicLoad(&g_original_sf_anim_start) == nullptr) {
        Log(ANDROID_LOG_ERROR, "SfAnim start_animation hook failed");
        return false;
    }
    __android_log_print(ANDROID_LOG_INFO, kLogTag,
            "installed SfAnim start_animation hook entry=0x%" PRIxPTR
            " anim_type=0x%x w=0x%x/0x%x/0x%x h=0x%x/0x%x/0x%x cx=0x%x/0x%x cy=0x%x/0x%x",
            layout.entry_offset, layout.anim_type,
            layout.w_start, layout.w_end, layout.w_velocity,
            layout.h_start, layout.h_end, layout.h_velocity,
            layout.cx_start, layout.cx_end, layout.cy_start, layout.cy_end);
    return true;
}

bool InstallContextualSearchLongPressHook(
        uint8_t* base,
        const miui_home_profiles::LauncherProfile* profile) {
    if (base == nullptr || profile == nullptr) return false;
    const bool absent = profile->contextual_long_press_handler_offset == 0u &&
            profile->contextual_long_press_handler_prologue == nullptr &&
            profile->contextual_long_press_handler_prologue_size == 0u &&
            profile->contextual_search_invoke_offset == 0u &&
            profile->contextual_search_invoke_prologue == nullptr &&
            profile->contextual_search_invoke_prologue_size == 0u;
    if (absent) {
        __atomic_store_n(&g_contextual_long_press_hook_state, uint32_t{2},
                         __ATOMIC_RELEASE);
        return true;
    }
    if (profile->contextual_long_press_handler_offset == 0u ||
            profile->contextual_long_press_handler_prologue == nullptr ||
            profile->contextual_long_press_handler_prologue_size == 0u ||
            profile->contextual_search_invoke_offset == 0u ||
            profile->contextual_search_invoke_prologue == nullptr ||
            profile->contextual_search_invoke_prologue_size == 0u ||
            !MatchesCode(
                    base, profile->contextual_long_press_handler_offset,
                    profile->contextual_long_press_handler_prologue,
                    profile->contextual_long_press_handler_prologue_size) ||
            !MatchesCode(base, profile->contextual_search_invoke_offset,
                         profile->contextual_search_invoke_prologue,
                         profile->contextual_search_invoke_prologue_size)) {
        __atomic_store_n(&g_contextual_long_press_hook_state, uint32_t{5},
                         __ATOMIC_RELEASE);
        AtomicStore(&g_contextual_search_invoke, static_cast<void*>(nullptr));
        Log(ANDROID_LOG_ERROR,
            "contextual-search native route rejected profile fingerprints");
        return false;
    }
    __atomic_store_n(&g_contextual_long_press_hook_state, uint32_t{1},
                     __ATOMIC_RELEASE);
    AtomicStore(&g_contextual_search_invoke,
                static_cast<void*>(
                        base + profile->contextual_search_invoke_offset));
    if (InstallInlineHook(
                base + profile->contextual_long_press_handler_offset,
                reinterpret_cast<void*>(HookContextualLongPressHandler),
                &g_original_contextual_long_press_handler) != kHookSuccess ||
            AtomicLoad(&g_original_contextual_long_press_handler) == nullptr) {
        AtomicStore(&g_contextual_search_invoke, static_cast<void*>(nullptr));
        __atomic_store_n(&g_contextual_long_press_hook_state, uint32_t{6},
                         __ATOMIC_RELEASE);
        Log(ANDROID_LOG_ERROR,
            "contextual-search native long-press hook failed");
        return false;
    }
    __atomic_store_n(&g_contextual_long_press_hook_state, uint32_t{3},
                     __ATOMIC_RELEASE);
    Log(ANDROID_LOG_INFO,
        "installed exact native contextual-search long-press route");
    return true;
}

}  // namespace miui_home_hook::detail
