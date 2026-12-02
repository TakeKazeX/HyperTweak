// SPDX-License-Identifier: Apache-2.0
//
// Launcher input (PLT) and business hook installation for a resolved profile, and their remap repair.
// Split from miui_home_native_hook.cpp; shared declarations are in
// miui_home_hook_internal.h.
#include "miui_home_hook_internal.h"

namespace miui_home_hook::detail {

bool InstallLauncherInputHooksForProfile(void* app_entry_point) {
    uint8_t* base = nullptr;
    const auto* profile = ResolveLauncherProfile(app_entry_point, &base);
    if (profile == nullptr || base == nullptr) return false;
    for (uint32_t index = 0u; index < kLauncherInputSlotCount; ++index) {
        LauncherInputHookSlot& existing = g_launcher_input_slots[index];
        if (AtomicLoad(&existing.base) ==
                reinterpret_cast<uintptr_t>(base)) {
            return AtomicLoad(&existing.state) == uint32_t{3};
        }
    }
    const uint32_t index = __atomic_fetch_add(
            &g_launcher_input_slot_count, uint32_t{1}, __ATOMIC_ACQ_REL);
    if (index >= kLauncherInputSlotCount) return false;

    using MotionHookFn = int32_t (*)(void*);
    constexpr MotionHookFn kActionHooks[kLauncherInputSlotCount] = {
            HookMotionGetAction0, HookMotionGetAction1,
            HookMotionGetAction2, HookMotionGetAction3,
    };
    constexpr MotionHookFn kActionMaskedHooks[kLauncherInputSlotCount] = {
            HookMotionGetActionMasked0, HookMotionGetActionMasked1,
            HookMotionGetActionMasked2, HookMotionGetActionMasked3,
    };
    using FeatureHookFn = NativeResult (*)(void*, const char*, size_t, uint32_t);
    constexpr FeatureHookFn kContextualFeatureHooks[kLauncherInputSlotCount] = {
            HookPackageManagerHasSystemFeature0,
            HookPackageManagerHasSystemFeature1,
            HookPackageManagerHasSystemFeature2,
            HookPackageManagerHasSystemFeature3,
    };
    constexpr BundleGetBoolFn kXiaoAiBooleanHooks[kLauncherInputSlotCount] = {
            HookBundleGetBoolean0, HookBundleGetBoolean1,
            HookBundleGetBoolean2, HookBundleGetBoolean3,
    };
    constexpr DlopenFn kLauncherDlopenHooks[kLauncherInputSlotCount] = {
            HookLauncherDlopen0, HookLauncherDlopen1,
            HookLauncherDlopen2, HookLauncherDlopen3,
    };
    LauncherInputHookSlot& slot = g_launcher_input_slots[index];
    AtomicStore(&slot.base, reinterpret_cast<uintptr_t>(base));
    AtomicStore(&slot.profile, profile);
    AtomicStore(&slot.state, uint32_t{1});
    if (InstallPltHook(base, "input_MotionEvent_getAction",
                      reinterpret_cast<void*>(kActionHooks[index]),
                      &slot.original_action) != kHookSuccess ||
            slot.original_action == nullptr ||
            InstallPltHook(base, "input_MotionEvent_getActionMasked",
                          reinterpret_cast<void*>(kActionMaskedHooks[index]),
                          &slot.original_action_masked) != kHookSuccess ||
            slot.original_action_masked == nullptr ||
            InstallPltHook(base, "input_InputMonitor_pilferPointers",
                          reinterpret_cast<void*>(
                                  MiuiHomeHyosInputMonitorPilferHook),
                          &slot.original_pilfer) != kHookSuccess ||
            slot.original_pilfer == nullptr) {
        AtomicStore(&slot.state, uint32_t{6});
        return false;
    }
    if (AtomicLoad(&g_original_motion_get_action) == nullptr) {
        AtomicStore(&g_original_motion_get_action, slot.original_action);
    }
    if (AtomicLoad(&g_original_motion_get_action_masked) == nullptr) {
        AtomicStore(&g_original_motion_get_action_masked,
                    slot.original_action_masked);
    }
    if (AtomicLoad(&g_original_input_monitor_pilfer) == nullptr) {
        AtomicStore(&g_original_input_monitor_pilfer,
                    slot.original_pilfer);
    }
    uintptr_t contextual_input_entry = 0u;
    bool contextual_input_ready = false;
    if (miui_home_runtime_profile::ResolveContextualLongPressInput(base, &contextual_input_entry)) {
        AtomicStore(&slot.contextual_input_entry,
                reinterpret_cast<uintptr_t>(base) + contextual_input_entry);
        memcpy(slot.contextual_input_prologue, base + contextual_input_entry,
                sizeof(slot.contextual_input_prologue));
        contextual_input_ready = InstallContextualLongPressInputForSlot(index);
    }
    __android_log_print(ANDROID_LOG_INFO, kLogTag,
            "native contextual-search long-press monitor observer ready=%u", contextual_input_ready ? 1u : 0u);
    if (NeedsDartFeatureResolution(profile) ||
            profile->dart_drawer_progress_end_offset != 0u) {
        __atomic_store_n(&g_dart_loader_hook_state, uint32_t{1},
                         __ATOMIC_RELEASE);
        if (InstallPltHook(base, "dlopen",
                           reinterpret_cast<void*>(
                                   kLauncherDlopenHooks[index]),
                           &slot.original_dlopen) != kHookSuccess ||
                slot.original_dlopen == nullptr) {
            __atomic_store_n(&g_dart_loader_hook_state, uint32_t{6},
                             __ATOMIC_RELEASE);
            __atomic_store_n(&g_drawer_state_hook_state, uint32_t{6},
                             __ATOMIC_RELEASE);
            Log(ANDROID_LOG_ERROR,
                "native launcher Dart-library observation hook failed");
        } else {
            __atomic_store_n(&g_dart_loader_hook_state, uint32_t{3},
                             __ATOMIC_RELEASE);
            TryResolveAndInstallLoadedDartProfile();
        }
    }
    AtomicStore(&slot.contextual_search_state, uint32_t{1});
    if (InstallPltHook(base, "PackageManager_has_system_feature",
                      reinterpret_cast<void*>(kContextualFeatureHooks[index]),
                      &slot.original_has_system_feature) == kHookSuccess &&
            slot.original_has_system_feature != nullptr) {
        AtomicStore(&slot.contextual_search_state, uint32_t{3});
        __atomic_store_n(&g_contextual_feature_hook_state, uint32_t{3},
                         __ATOMIC_RELEASE);
        Log(ANDROID_LOG_INFO,
            "installed native launcher contextual-search feature hook");
    } else {
        AtomicStore(&slot.contextual_search_state, uint32_t{6});
        if (AtomicLoad(&g_contextual_feature_hook_state) != uint32_t{3}) {
            __atomic_store_n(&g_contextual_feature_hook_state, uint32_t{6},
                             __ATOMIC_RELEASE);
        }
        Log(ANDROID_LOG_WARN,
            "native launcher contextual-search feature hook unavailable");
    }
    if (profile->xiaoai_bundle_bool_return_offset != 0u) {
        AtomicStore(&slot.xiaoai_state, uint32_t{1});
        if (InstallPltHook(base, "Bundle_get_boolean",
                          reinterpret_cast<void*>(
                                  kXiaoAiBooleanHooks[index]),
                          &slot.original_bundle_get_boolean) == kHookSuccess &&
                slot.original_bundle_get_boolean != nullptr) {
            AtomicStore(&slot.xiaoai_state, uint32_t{3});
            __atomic_store_n(&g_xiaoai_state_hook_state, uint32_t{3},
                             __ATOMIC_RELEASE);
            Log(ANDROID_LOG_INFO,
                "installed dynamically resolved native XiaoAi state observer");
        } else {
            AtomicStore(&slot.xiaoai_state, uint32_t{6});
            __atomic_store_n(&g_xiaoai_state_hook_state, uint32_t{6},
                             __ATOMIC_RELEASE);
            Log(ANDROID_LOG_WARN,
                "dynamic native XiaoAi state observer unavailable");
        }
    } else {
        AtomicStore(&slot.xiaoai_state, uint32_t{2});
        if (AtomicLoad(&g_xiaoai_state_hook_state) == uint32_t{0}) {
            __atomic_store_n(&g_xiaoai_state_hook_state, uint32_t{2},
                             __ATOMIC_RELEASE);
        }
    }
    AtomicStore(&slot.state, uint32_t{3});
    return true;
}

bool InstallClaimedBusinessHooksForProfile(void* app_entry_point, bool repair) {
    uint8_t* base = nullptr;
    const auto* profile = ResolveLauncherProfile(app_entry_point, &base);
    if (profile == nullptr || base == nullptr) {
        AtomicStore(&g_business_hook_state, uint32_t{4});
        Log(ANDROID_LOG_ERROR,
            "business probe failed to resolve a supported launcher profile");
        return false;
    }
    g_launcher_base = base;
    const bool side_matches = MatchesCode(
            base, profile->side_handler_offset,
            profile->side_handler_prologue,
            profile->side_handler_prologue_size);
    const bool legacy_matches =
            profile->business_topology !=
                    miui_home_profiles::BusinessHookTopology::kLegacyThreeStage ||
            (MatchesCode(base, profile->pointer_handler_offset,
                         profile->pointer_handler_prologue,
                         profile->pointer_handler_prologue_size) &&
             MatchesCode(base, profile->touch_processor_offset,
                         profile->touch_processor_prologue,
                         profile->touch_processor_prologue_size));
    __android_log_print(ANDROID_LOG_INFO, kLogTag,
            "launcher profile fingerprints: id=%s side=0x%zx match=%d legacy=%d",
            profile->id, profile->side_handler_offset,
            side_matches ? 1 : 0, legacy_matches ? 1 : 0);
    if (!side_matches || !legacy_matches) {
        AtomicStore(&g_business_hook_state, uint32_t{5});
        Log(ANDROID_LOG_ERROR,
            "business probe rejected profile hook fingerprints");
        return false;
    }

    void* launcher_handle = AtomicLoad(&g_launcher_handle);
    if (launcher_handle == nullptr) {
        AtomicStore(&g_business_hook_state, uint32_t{6});
        Log(ANDROID_LOG_ERROR, "business probe missing launcher handle");
        return false;
    }
    AtomicStore(&g_motion_get_id,
                dlsym(launcher_handle, "input_MotionEvent_getId"));
    AtomicStore(&g_motion_get_down_time,
                dlsym(launcher_handle, "input_MotionEvent_getDownTime"));
    AtomicStore(&g_motion_get_device_id,
                dlsym(launcher_handle, "input_MotionEvent_getDeviceId"));
    AtomicStore(&g_motion_get_source,
                dlsym(launcher_handle, "input_MotionEvent_getSource"));
    AtomicStore(&g_motion_get_raw_x,
                dlsym(launcher_handle, "input_MotionEvent_getRawX"));
    AtomicStore(&g_motion_get_raw_y,
                dlsym(launcher_handle, "input_MotionEvent_getRawY"));
    AtomicStore(&g_motion_get_y,
                dlsym(launcher_handle, "input_MotionEvent_getY"));
    if (AtomicLoad(&g_motion_get_id) == nullptr ||
            AtomicLoad(&g_motion_get_down_time) == nullptr ||
            AtomicLoad(&g_motion_get_device_id) == nullptr ||
            AtomicLoad(&g_motion_get_source) == nullptr ||
            AtomicLoad(&g_motion_get_raw_x) == nullptr ||
            (AtomicLoad(&g_motion_get_raw_y) == nullptr &&
                    AtomicLoad(&g_motion_get_y) == nullptr) ||
            AtomicLoad(&g_original_motion_get_action) == nullptr ||
            AtomicLoad(&g_original_motion_get_action_masked) == nullptr ||
            AtomicLoad(&g_original_input_monitor_pilfer) == nullptr) {
        AtomicStore(&g_business_hook_state, uint32_t{6});
        Log(ANDROID_LOG_ERROR,
            "business probe MotionEvent identity hook failed");
        return false;
    }
    // Install transparent leaf hooks first. They cannot claim a stream until
    // the outer accepted-DOWN handler publishes thread-local ownership, so a
    // later failure cannot leave Xiaomi business unconditionally disabled.
    if (InstallInlineHook(
                base + profile->side_handler_offset,
                reinterpret_cast<void*>(HookGestureStubBackHandler),
                &g_original_gesture_stub_back_handler) != kHookSuccess ||
            AtomicLoad(&g_original_gesture_stub_back_handler) == nullptr) {
        AtomicStore(&g_business_hook_state, uint32_t{6});
        Log(ANDROID_LOG_ERROR, "GestureStub Back handler hook failed");
        return false;
    }
    if (profile->business_topology ==
            miui_home_profiles::BusinessHookTopology::kLegacyThreeStage) {
        // 4371 still has the two transparent diagnostic stages around the
        // side-only boundary. They never claim a stream themselves.
        if (InstallInlineHook(
                    base + profile->touch_processor_offset,
                    reinterpret_cast<void*>(HookGestureBackTouchProcessor),
                    &g_original_gesture_back_touch_processor) != kHookSuccess ||
                AtomicLoad(&g_original_gesture_back_touch_processor) == nullptr) {
            AtomicStore(&g_business_hook_state, uint32_t{6});
            Log(ANDROID_LOG_ERROR, "inner processor business hook failed");
            return false;
        }
        if (InstallInlineHook(
                    base + profile->pointer_handler_offset,
                    reinterpret_cast<void*>(HookGestureStubPointerHandler),
                    &g_original_gesture_stub_pointer_handler) != kHookSuccess ||
                AtomicLoad(&g_original_gesture_stub_pointer_handler) == nullptr) {
            AtomicStore(&g_business_hook_state, uint32_t{6});
            Log(ANDROID_LOG_ERROR, "accepted-DOWN outer handler hook failed");
            return false;
        }
    }
    if (!InstallContextualSearchLongPressHook(base, profile)) {
        // Contextual Search is an optional terminal route. Its exact profile
        // failure must leave Xiaomi's original closure intact without taking
        // down the independently proven side-gesture handoff.
        Log(ANDROID_LOG_WARN,
            "continuing without native contextual-search terminal route");
    }
    if (!InstallSfAnimStartHook(base)) {
        // Optional return-home continuity; Xiaomi's flight stays unchanged.
        Log(ANDROID_LOG_WARN, "continuing without SfAnim start rewrite");
    }
    const auto* dart_profile = CurrentDartFeatureProfile();
    if (!InstallDrawerStateHook(
                       base, dart_profile != nullptr ? dart_profile : profile)) {
        // Drawer state is independent of accepted-DOWN ownership. If its
        // exact bridge is absent or ambiguous, idle launcher Home remains
        // unclaimed and the side gesture path stays otherwise unchanged.
        Log(ANDROID_LOG_WARN,
            "continuing without native ALL_APPS state bridge");
    }
    if (!InstallOverviewStateHook(
                       base, dart_profile != nullptr ? dart_profile : profile)) {
        // Overview is callback-only ownership. A missing exact state bridge
        // must leave launcher Home unclaimed; it must not weaken the already
        // validated in-app side-gesture handoff.
        Log(ANDROID_LOG_WARN,
            "continuing without native Overview state bridge");
    }
    AtomicStore(&g_business_hook_state, uint32_t{3});
    __android_log_print(ANDROID_LOG_INFO, kLogTag,
            "%s profile %s with %s business hook",
            profile->id, repair ? "repaired" : "installed",
            profile->business_topology ==
                    miui_home_profiles::BusinessHookTopology::kLegacyThreeStage
                    ? "legacy diagnostics + side boundary"
                    : "side boundary only");
    TryInstallArbiterBridge();
    return true;
}

void InstallBusinessHooksForProfile(void* app_entry_point) {
    uint32_t expected_state = 0u;
    if (!__atomic_compare_exchange_n(&g_business_hook_state, &expected_state,
                                     uint32_t{1}, false,
                                     __ATOMIC_ACQ_REL, __ATOMIC_ACQUIRE)) {
        return;
    }
    InstallClaimedBusinessHooksForProfile(app_entry_point, false);
}

void RepairBusinessHooksIfRemapped(uint32_t slot_index) {
    if (slot_index >= kLauncherInputSlotCount ||
            AtomicLoad(&g_business_hook_state) != uint32_t{3}) {
        return;
    }
    auto* base = reinterpret_cast<uint8_t*>(
            AtomicLoad(&g_launcher_input_slots[slot_index].base));
    const auto* profile = AtomicLoad(
            &g_launcher_input_slots[slot_index].profile);
    if (base == nullptr || base != g_launcher_base || profile == nullptr ||
            profile != CurrentLauncherProfile()) return;
    const bool outer_original = MatchesCode(
            base, profile->pointer_handler_offset,
            profile->pointer_handler_prologue,
            profile->pointer_handler_prologue_size);
    const bool inner_original = MatchesCode(
            base, profile->touch_processor_offset,
            profile->touch_processor_prologue,
            profile->touch_processor_prologue_size);
    const bool stub_back_handler_original = MatchesCode(
            base, profile->side_handler_offset,
            profile->side_handler_prologue,
            profile->side_handler_prologue_size);
    const bool contextual_hook_expected =
            AtomicLoad(&g_contextual_long_press_hook_state) == uint32_t{3} &&
            profile->contextual_long_press_handler_offset != 0u;
    const bool contextual_handler_original = contextual_hook_expected &&
            MatchesCode(
                    base, profile->contextual_long_press_handler_offset,
                    profile->contextual_long_press_handler_prologue,
                    profile->contextual_long_press_handler_prologue_size);
    const bool drawer_hook_expected =
            AtomicLoad(&g_drawer_state_hook_state) == uint32_t{3} &&
            AtomicLoad(&g_original_drawer_state_handler) != nullptr &&
            profile->drawer_state_handler_offset != 0u;
    const bool drawer_handler_original = drawer_hook_expected &&
            MatchesCode(base, profile->drawer_state_handler_offset,
                        profile->drawer_state_handler_prologue,
                        profile->drawer_state_handler_prologue_size);
    const bool legacy = profile->business_topology ==
            miui_home_profiles::BusinessHookTopology::kLegacyThreeStage;
    if (!stub_back_handler_original &&
            (!legacy || (!outer_original && !inner_original)) &&
            !contextual_handler_original && !drawer_handler_original) {
        return;
    }
    if (legacy && (outer_original != inner_original ||
            outer_original != stub_back_handler_original)) {
        __atomic_store_n(&g_business_repair_stage, uint32_t{6},
                         __ATOMIC_RELEASE);
        __atomic_fetch_add(&g_business_repair_failure_count, uint32_t{1},
                           __ATOMIC_RELAXED);
        Log(ANDROID_LOG_ERROR,
            "refusing inconsistent one-sided Launcher business hook repair");
        return;
    }
    uint32_t expected_state = 3u;
    if (!__atomic_compare_exchange_n(&g_business_hook_state, &expected_state,
                                     uint32_t{1}, false,
                                     __ATOMIC_ACQ_REL, __ATOMIC_ACQUIRE)) {
        return;
    }
    __atomic_fetch_add(&g_business_repair_attempt_count, uint32_t{1},
                       __ATOMIC_RELAXED);
    __atomic_store_n(&g_business_repair_stage, uint32_t{1}, __ATOMIC_RELEASE);
    const int stub_back_handler_unhook = RemoveInlineHook(
            base + profile->side_handler_offset);
    const int inner_unhook = legacy ? RemoveInlineHook(
            base + profile->touch_processor_offset) : kHookSuccess;
    const int outer_unhook = legacy ? RemoveInlineHook(
            base + profile->pointer_handler_offset) : kHookSuccess;
    const int contextual_unhook = contextual_hook_expected
            ? RemoveInlineHook(
                    base + profile->contextual_long_press_handler_offset)
            : kHookSuccess;
    const int drawer_unhook = drawer_hook_expected
            ? RemoveInlineHook(base + profile->drawer_state_handler_offset)
            : kHookSuccess;
    if (stub_back_handler_unhook != kHookSuccess || inner_unhook != kHookSuccess ||
            outer_unhook != kHookSuccess || contextual_unhook != kHookSuccess ||
            drawer_unhook != kHookSuccess) {
        __atomic_store_n(&g_business_repair_stage, uint32_t{4},
                         __ATOMIC_RELEASE);
        AtomicStore(&g_business_hook_state, uint32_t{7});
        __atomic_fetch_add(&g_business_repair_failure_count, uint32_t{1},
                           __ATOMIC_RELAXED);
        Log(ANDROID_LOG_ERROR,
            "failed to unregister stale Launcher business hooks");
        return;
    }
    __atomic_store_n(&g_business_repair_stage, uint32_t{2}, __ATOMIC_RELEASE);
    AtomicStore(&g_original_gesture_back_touch_processor,
                static_cast<void*>(nullptr));
    AtomicStore(&g_original_gesture_stub_back_handler,
                static_cast<void*>(nullptr));
    AtomicStore(&g_original_gesture_stub_pointer_handler,
                static_cast<void*>(nullptr));
    AtomicStore(&g_original_contextual_long_press_handler,
                static_cast<void*>(nullptr));
    AtomicStore(&g_contextual_search_invoke, static_cast<void*>(nullptr));
    AtomicStore(&g_original_drawer_state_handler, static_cast<void*>(nullptr));
    if (profile->contextual_long_press_handler_offset != 0u) {
        __atomic_store_n(&g_contextual_long_press_hook_state, uint32_t{0},
                         __ATOMIC_RELEASE);
    }
    if (profile->drawer_state_handler_offset != 0u) {
        __atomic_store_n(&g_drawer_state_hook_state, uint32_t{0},
                         __ATOMIC_RELEASE);
    }
    const bool repaired = InstallClaimedBusinessHooksForProfile(
            base + profile->entry_offset, true);
    __atomic_store_n(&g_business_repair_stage,
                     repaired ? uint32_t{3} : uint32_t{5},
                     __ATOMIC_RELEASE);
    __atomic_fetch_add(repaired ? &g_business_repair_success_count
                               : &g_business_repair_failure_count,
                       uint32_t{1}, __ATOMIC_RELAXED);
}

}  // namespace miui_home_hook::detail
