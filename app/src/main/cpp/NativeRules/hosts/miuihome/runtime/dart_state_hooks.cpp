// SPDX-License-Identifier: Apache-2.0
//
// Dart state hooks (drawer, overview, editing and the contextual home action): epilogue install, remap detection and repair, and observer retirement.
// Split from miui_home_native_hook.cpp; shared declarations are in
// miui_home_hook_internal.h.
#include "miui_home_hook_internal.h"

namespace miui_home_hook::detail {

constexpr uint32_t kDartReturnX22Epilogue[] = {
        0xaa1603e0u, 0xaa1d03efu, 0xa8c179fdu, 0xd65f03c0u};

bool MatchesDartEpilogue(
        uint8_t* dart_base, uintptr_t offset, const uint32_t* words) {
    return dart_base != nullptr && offset != 0u && words != nullptr &&
            DartMappedRangeHasFlags(
                    dart_base, offset, sizeof(uint32_t) * 4u, PF_R | PF_X) &&
            MatchesCode(dart_base, offset,
                        reinterpret_cast<const uint8_t*>(words),
                        sizeof(uint32_t) * 4u);
}

bool ResolveDartProfileBase(
        void* dart_handle,
        const miui_home_profiles::LauncherProfile* profile,
        uint8_t** dart_base_out) {
    if (dart_handle == nullptr || profile == nullptr ||
            dart_base_out == nullptr) {
        return false;
    }
    void* instructions = dlsym(dart_handle, kDartSnapshotInstructionsSymbol);
    void* build_id = dlsym(dart_handle, kDartSnapshotBuildIdSymbol);
    Dl_info info{};
    auto* dart_base =
            instructions != nullptr && build_id != nullptr &&
                    dladdr(instructions, &info) != 0 &&
                    info.dli_fbase != nullptr && IsDartLibraryPath(info.dli_fname)
            ? static_cast<uint8_t*>(info.dli_fbase)
            : nullptr;
    const bool valid = dart_base != nullptr &&
            instructions == dart_base +
                    profile->dart_snapshot_instructions_offset &&
            build_id == dart_base + profile->dart_snapshot_build_id_offset &&
            profile->dart_snapshot_build_id != nullptr &&
            profile->dart_snapshot_build_id_size != 0u &&
            DartMappedRangeHasFlags(
                    dart_base, profile->dart_snapshot_instructions_offset,
                    sizeof(uint32_t), PF_R | PF_X) &&
            DartMappedRangeHasFlags(
                    dart_base, profile->dart_snapshot_build_id_offset,
                    profile->dart_snapshot_build_id_size, PF_R) &&
            memcmp(build_id, profile->dart_snapshot_build_id,
                   profile->dart_snapshot_build_id_size) == 0;
    if (valid) *dart_base_out = dart_base;
    return valid;
}

bool TryInstallDartContextualHomeAction(
        void* dart_handle, const miui_home_profiles::LauncherProfile* profile) {
    if (dart_handle == nullptr || profile == nullptr) return false;
    uint32_t expected = 0u;
    if (!__atomic_compare_exchange_n(&g_contextual_home_install_in_flight, &expected,
            uint32_t{1}, false, __ATOMIC_ACQ_REL, __ATOMIC_ACQUIRE)) return false;
    auto finish = [](bool value) {
        AtomicStore(&g_contextual_home_install_in_flight, uint32_t{0});
        return value;
    };
    uint8_t* base = nullptr;
    if (!ResolveDartProfileBase(dart_handle, profile, &base)) return finish(false);
    if (g_contextual_home_base != nullptr && g_contextual_home_base != base) {
        // Keep the old observer's continuation immutable if an unrelated AOT
        // owner replaces it. A fresh process can resolve that owner normally.
        AtomicStore(&g_contextual_home_action_ready, uint32_t{0});
        return finish(false);
    }
    if (g_contextual_home_hook_state == 5u) return finish(false);
    if (g_contextual_home_hook_state == 3u) {
        const auto offset = g_contextual_home_site.offset;
        if (!DartMappedRangeHasFlags(base, offset, 16u, PF_R | PF_X)) return finish(false);
        if (memcmp(base + offset, g_contextual_home_patched, 16u) == 0) {
            if (AtomicLoad(&g_contextual_home_action_owner_epoch)
                    != AtomicLoad(&g_dart_state_owner_epoch)) {
                AtomicStore(&g_contextual_home_action_retiring, uint32_t{1});
                if (AtomicLoad(&g_contextual_home_action_active_count) != 0u) return finish(false);
                AtomicStore(&g_contextual_home_action_owner_epoch, AtomicLoad(&g_dart_state_owner_epoch));
                AtomicStore(&g_contextual_home_action_retiring, uint32_t{0});
            }
            return finish(true);
        }
        AtomicStore(&g_contextual_home_action_retiring, uint32_t{1});
        AtomicStore(&g_contextual_home_action_ready, uint32_t{0});
        if (AtomicLoad(&g_contextual_home_action_active_count) != 0u) return finish(false);
        if (memcmp(base + offset, g_contextual_home_site.displaced, 16u) != 0
                || RemoveInlineHook(base + offset) != kHookSuccess) {
            g_contextual_home_hook_state = 5u;
            return finish(false);
        }
        g_contextual_home_original = nullptr;
        g_contextual_home_hook_state = 0u;
    }
    miui_home_dart_profile::ContextualActionSite site{};
    if (!miui_home_dart_profile::ResolveContextualActionSite(base, &site)) {
        g_contextual_home_hook_state = 5u;
        Log(ANDROID_LOG_WARN, "Dart contextual action graph unavailable; preserving Home action");
        return finish(false);
    }
    // All cells used by the pure assembly observer are initialized before it
    // can execute, and remain immutable through same-image remap repairs.
    g_contextual_home_base = base;
    g_contextual_home_site = site;
    g_contextual_home_context_frame_offset = site.context_frame_offset;
    g_contextual_home_result_frame_offset = site.result_frame_offset;
    g_contextual_home_cts_pool_offset = site.cts_pool_offset;
    g_contextual_home_action_resume = reinterpret_cast<uintptr_t>(base) + site.offset + 16u;
    AtomicStore(&g_contextual_home_action_owner_epoch, AtomicLoad(&g_dart_state_owner_epoch));
    if (InstallInlineHook(base + site.offset,
            reinterpret_cast<void*>(MiuiHomeHyosDartContextualActionHook),
            &g_contextual_home_original) != kHookSuccess || g_contextual_home_original == nullptr) {
        g_contextual_home_hook_state = 5u;
        Log(ANDROID_LOG_WARN, "Dart contextual action hook unavailable; preserving Home action");
        return finish(false);
    }
    memcpy(g_contextual_home_patched, base + site.offset, 16u);
    AtomicStore(&g_dart_app_handle, dart_handle);
    AtomicStore(&g_dart_app_base, base);
    g_contextual_home_hook_state = 3u;
    AtomicStore(&g_contextual_home_action_ready, uint32_t{1});
    AtomicStore(&g_contextual_home_action_retiring, uint32_t{0});
    __android_log_print(ANDROID_LOG_INFO, kLogTag,
            "installed native Home NavLongPress action selector at=0x%" PRIxPTR,
            site.offset);
    return finish(true);
}

bool InstallDartEpilogue(
        uint8_t* dart_base, uintptr_t offset, const uint32_t* words,
        void* replacement, void** original) {
    if (!MatchesDartEpilogue(dart_base, offset, words) ||
            replacement == nullptr || original == nullptr) {
        return false;
    }
    *original = nullptr;
    return InstallInlineHook(dart_base + offset, replacement, original) ==
                    kHookSuccess &&
            *original != nullptr;
}

void RemoveDartEpilogueRange(
        uint8_t* dart_base, const uintptr_t* offsets, size_t count) {
    if (dart_base == nullptr || offsets == nullptr) return;
    for (size_t index = 0u; index < count; ++index) {
        if (offsets[index] != 0u) {
            RemoveInlineHook(dart_base + offsets[index]);
        }
    }
}

bool TryInstallDartDrawerStateHook(
        void* dart_handle,
        const miui_home_profiles::LauncherProfile* profile) {
    if (dart_handle == nullptr || profile == nullptr) return false;
    if (AtomicLoad(&g_drawer_state_hook_state) == uint32_t{3}) {
        if (AtomicLoad(&g_overview_state_hook_state) == uint32_t{1}) {
            TryInstallDartOverviewStateHook(dart_handle, profile);
        }
        return true;
    }
    uint32_t expected = 0u;
    if (!__atomic_compare_exchange_n(
                &g_dart_drawer_install_in_flight, &expected, uint32_t{1},
                false, __ATOMIC_ACQ_REL, __ATOMIC_ACQUIRE)) {
        return AtomicLoad(&g_drawer_state_hook_state) == uint32_t{3};
    }
    AtomicStore(&g_drawer_state_hook_state, uint32_t{1});

    uint8_t* dart_base = nullptr;
    const bool valid = ResolveDartProfileBase(
                               dart_handle, profile, &dart_base) &&
            profile->dart_drawer_progress_end_offset != 0u &&
            profile->dart_drawer_progress_end_prologue != nullptr &&
            profile->dart_drawer_progress_end_prologue_size != 0u &&
            profile->dart_drawer_transition_complete_offset != 0u &&
            profile->dart_drawer_transition_complete_prologue != nullptr &&
            profile->dart_drawer_transition_complete_prologue_size != 0u &&
            profile->dart_drawer_transition_epilogue_offset != 0u &&
            profile->dart_all_apps_state_slot_offset != 0u &&
            profile->dart_home_state_slot_offset != 0u &&
            MatchesCode(dart_base,
                        profile->dart_drawer_progress_end_offset,
                        profile->dart_drawer_progress_end_prologue,
                        profile->dart_drawer_progress_end_prologue_size) &&
            MatchesCode(
                    dart_base,
                    profile->dart_drawer_transition_complete_offset,
                    profile->dart_drawer_transition_complete_prologue,
                    profile->dart_drawer_transition_complete_prologue_size) &&
            MatchesDartEpilogue(
                    dart_base,
                    profile->dart_drawer_transition_epilogue_offset,
                    kDartReturnX22Epilogue);
    if (!valid) {
        AtomicStore(&g_drawer_state_hook_state, uint32_t{5});
        AtomicStore(&g_dart_drawer_install_in_flight, uint32_t{0});
        Log(ANDROID_LOG_ERROR,
            "Dart ALL_APPS route rejected snapshot graph or return epilogue");
        return false;
    }

    AtomicStore(&g_dart_drawer_retiring, uint32_t{1});
    if (!InstallDartEpilogue(
                dart_base,
                profile->dart_drawer_transition_epilogue_offset,
                kDartReturnX22Epilogue,
                reinterpret_cast<void*>(
                        MiuiHomeHyosDartDrawerTransitionEpilogueHook),
                &miui_home_hyos_dart_drawer_epilogue_original)) {
        AtomicStore(&miui_home_hyos_dart_drawer_epilogue_original,
                    static_cast<void*>(nullptr));
        AtomicStore(&g_drawer_state_hook_state, uint32_t{6});
        AtomicStore(&g_dart_drawer_install_in_flight, uint32_t{0});
        Log(ANDROID_LOG_ERROR, "Dart ALL_APPS return-epilogue hook failed");
        return false;
    }
    AtomicStore(&g_dart_app_handle, dart_handle);
    AtomicStore(&g_dart_app_base, dart_base);
    AtomicStore(&g_drawer_state_hook_state, uint32_t{3});
    AtomicStore(&g_dart_drawer_retiring, uint32_t{0});
    AtomicStore(&g_dart_drawer_install_in_flight, uint32_t{0});
    Log(ANDROID_LOG_INFO,
        "installed post-publication Dart ALL_APPS state bridge");
    if (AtomicLoad(&g_overview_state_hook_state) == uint32_t{1}) {
        TryInstallDartOverviewStateHook(dart_handle, profile);
    }
    return true;
}

bool TryInstallDartOverviewStateHook(
        void* dart_handle,
        const miui_home_profiles::LauncherProfile* profile) {
    if (dart_handle == nullptr || profile == nullptr) return false;
    if (AtomicLoad(&g_overview_state_hook_state) == uint32_t{3}) return true;
    uint32_t expected = 0u;
    if (!__atomic_compare_exchange_n(
                &g_dart_overview_install_in_flight, &expected, uint32_t{1},
                false, __ATOMIC_ACQ_REL, __ATOMIC_ACQUIRE)) {
        return AtomicLoad(&g_overview_state_hook_state) == uint32_t{3};
    }
    AtomicStore(&g_overview_state_hook_state, uint32_t{1});

    uint8_t* dart_base = nullptr;
    const bool valid = ResolveDartProfileBase(
                               dart_handle, profile, &dart_base) &&
            profile->dart_overview_enter_offset != 0u &&
            profile->dart_overview_enter_prologue != nullptr &&
            profile->dart_overview_enter_prologue_size != 0u &&
            profile->dart_overview_exit_offset != 0u &&
            profile->dart_overview_exit_prologue != nullptr &&
            profile->dart_overview_exit_prologue_size != 0u &&
            profile->dart_overview_enter_epilogue_offset != 0u &&
            profile->dart_overview_exit_epilogue_offset != 0u &&
            MatchesCode(dart_base, profile->dart_overview_enter_offset,
                        profile->dart_overview_enter_prologue,
                        profile->dart_overview_enter_prologue_size) &&
            MatchesCode(dart_base, profile->dart_overview_exit_offset,
                        profile->dart_overview_exit_prologue,
                        profile->dart_overview_exit_prologue_size) &&
            MatchesDartEpilogue(
                    dart_base, profile->dart_overview_enter_epilogue_offset,
                    kDartReturnX22Epilogue) &&
            MatchesDartEpilogue(
                    dart_base, profile->dart_overview_exit_epilogue_offset,
                    kDartReturnX22Epilogue);
    if (!valid) {
        AtomicStore(&g_overview_state_hook_state, uint32_t{5});
        AtomicStore(&g_dart_overview_install_in_flight, uint32_t{0});
        Log(ANDROID_LOG_ERROR,
            "Dart Overview route rejected snapshot graph or return epilogue");
        return false;
    }

    AtomicStore(&g_dart_overview_enter_retiring, uint32_t{1});
    AtomicStore(&g_dart_overview_exit_retiring, uint32_t{1});
    if (!InstallDartEpilogue(
                dart_base, profile->dart_overview_enter_epilogue_offset,
                kDartReturnX22Epilogue,
                reinterpret_cast<void*>(
                        MiuiHomeHyosDartOverviewEnterEpilogueHook),
                &miui_home_hyos_dart_overview_enter_epilogue_original)) {
        AtomicStore(&g_overview_state_hook_state, uint32_t{6});
        AtomicStore(&g_dart_overview_install_in_flight, uint32_t{0});
        Log(ANDROID_LOG_ERROR, "Dart Overview enter epilogue hook failed");
        return false;
    }
    if (!InstallDartEpilogue(
                dart_base, profile->dart_overview_exit_epilogue_offset,
                kDartReturnX22Epilogue,
                reinterpret_cast<void*>(
                        MiuiHomeHyosDartOverviewExitEpilogueHook),
                &miui_home_hyos_dart_overview_exit_epilogue_original)) {
        RemoveInlineHook(
                dart_base + profile->dart_overview_enter_epilogue_offset);
        AtomicStore(&miui_home_hyos_dart_overview_enter_epilogue_original,
                    static_cast<void*>(nullptr));
        AtomicStore(&miui_home_hyos_dart_overview_exit_epilogue_original,
                    static_cast<void*>(nullptr));
        AtomicStore(&g_overview_state_hook_state, uint32_t{6});
        AtomicStore(&g_dart_overview_install_in_flight, uint32_t{0});
        Log(ANDROID_LOG_ERROR, "Dart Overview exit epilogue hook failed");
        return false;
    }
    AtomicStore(&g_dart_app_handle, dart_handle);
    AtomicStore(&g_dart_app_base, dart_base);
    AtomicStore(&g_overview_state_hook_state, uint32_t{3});
    AtomicStore(&g_dart_overview_enter_retiring, uint32_t{0});
    AtomicStore(&g_dart_overview_exit_retiring, uint32_t{0});
    AtomicStore(&g_dart_overview_install_in_flight, uint32_t{0});
    Log(ANDROID_LOG_INFO,
        "installed post-publication Dart Overview state bridge");
    return true;
}

bool TryInstallDartEditingStateHook(
        void* dart_handle,
        const miui_home_profiles::LauncherProfile* profile) {
    if (dart_handle == nullptr || profile == nullptr) return false;
    if (AtomicLoad(&g_editing_state_hook_state) == uint32_t{3}) return true;
    uint32_t expected = 0u;
    if (!__atomic_compare_exchange_n(
                &g_dart_editing_install_in_flight, &expected, uint32_t{1},
                false, __ATOMIC_ACQ_REL, __ATOMIC_ACQUIRE)) {
        return AtomicLoad(&g_editing_state_hook_state) == uint32_t{3};
    }
    AtomicStore(&g_editing_state_hook_state, uint32_t{1});
    uint8_t* dart_base = nullptr;
    const uintptr_t sites[] = {
            profile->dart_home_surface_inactive_epilogue_offset,
            profile->dart_home_surface_published_epilogue_offset};
    bool valid = ResolveDartProfileBase(dart_handle, profile, &dart_base) &&
            profile->dart_home_surface_notify_offset != 0u &&
            profile->dart_home_surface_notify_code != nullptr &&
            profile->dart_home_surface_notify_code_size == 113u * 4u &&
            sites[0] == profile->dart_home_surface_notify_offset + 53u * 4u &&
            sites[1] == profile->dart_home_surface_notify_offset + 109u * 4u &&
            MatchesCode(dart_base, profile->dart_home_surface_notify_offset,
                        profile->dart_home_surface_notify_code,
                        profile->dart_home_surface_notify_code_size) &&
            profile->dart_editing_query_return_offset_a >= 4u &&
            profile->dart_editing_query_return_offset_b >= 4u &&
            MatchesCode(dart_base, profile->dart_editing_query_offset,
                        profile->dart_editing_query_prologue,
                        profile->dart_editing_query_prologue_size) &&
            DartBlTargets(dart_base,
                    profile->dart_editing_query_return_offset_a - 4u,
                    profile->dart_editing_query_offset) &&
            DartBlTargets(dart_base,
                    profile->dart_editing_query_return_offset_b - 4u,
                    profile->dart_editing_query_offset);
    for (uintptr_t site : sites) {
        valid = valid && MatchesDartEpilogue(dart_base, site, kDartReturnX22Epilogue);
    }
    if (!valid) {
        AtomicStore(&g_editing_state_hook_state, uint32_t{5});
        AtomicStore(&g_dart_editing_install_in_flight, uint32_t{0});
        Log(ANDROID_LOG_ERROR,
            "Dart Home-surface route rejected complete notify frame");
        return false;
    }
    void* hooks[] = {
            reinterpret_cast<void*>(MiuiHomeHyosDartHomeSurfaceInactiveEpilogueHook),
            reinterpret_cast<void*>(MiuiHomeHyosDartHomeSurfacePublishedEpilogueHook)};
    AtomicStore(&g_dart_editing_retiring, uint32_t{1});
    size_t installed = 0u;
    for (size_t index = 0u; index < 2u; ++index) {
        if (!InstallDartEpilogue(dart_base, sites[index], kDartReturnX22Epilogue,
                    hooks[index], &miui_home_hyos_dart_editing_epilogue_original[index])) {
            break;
        }
        ++installed;
    }
    if (installed != 2u) {
        RemoveDartEpilogueRange(dart_base, sites, 2u);
        memset(miui_home_hyos_dart_editing_epilogue_original, 0,
               sizeof(miui_home_hyos_dart_editing_epilogue_original));
        AtomicStore(&g_editing_state_hook_state, uint32_t{6});
        AtomicStore(&g_dart_editing_install_in_flight, uint32_t{0});
        Log(ANDROID_LOG_ERROR, "Dart Home-surface epilogue installation failed");
        return false;
    }
    AtomicStore(&g_dart_app_handle, dart_handle);
    AtomicStore(&g_dart_app_base, dart_base);
    AtomicStore(&g_editing_state_hook_state, uint32_t{3});
    AtomicStore(&g_dart_editing_retiring, uint32_t{0});
    AtomicStore(&g_dart_editing_install_in_flight, uint32_t{0});
    Log(ANDROID_LOG_INFO, "installed complete Dart Home-surface state epilogues");
    return true;
}

uint32_t DetectDartStateHookRemapMask(
        const miui_home_profiles::LauncherProfile* profile) {
    auto* dart_base = static_cast<uint8_t*>(AtomicLoad(&g_dart_app_base));
    if (profile == nullptr || dart_base == nullptr ||
            profile != CurrentDartFeatureProfile()) {
        return 0u;
    }
    const bool drawer =
            AtomicLoad(&g_drawer_state_hook_state) == uint32_t{3} &&
            MatchesDartEpilogue(
                    dart_base,
                    profile->dart_drawer_transition_epilogue_offset,
                    kDartReturnX22Epilogue);
    const bool overview_installed =
            AtomicLoad(&g_overview_state_hook_state) == uint32_t{3};
    const bool enter_original = overview_installed &&
            MatchesDartEpilogue(
                    dart_base, profile->dart_overview_enter_epilogue_offset,
                    kDartReturnX22Epilogue);
    const bool exit_original = overview_installed &&
            MatchesDartEpilogue(
                    dart_base, profile->dart_overview_exit_epilogue_offset,
                    kDartReturnX22Epilogue);
    const bool editing = AtomicLoad(&g_editing_state_hook_state) == uint32_t{3} &&
            (MatchesDartEpilogue(dart_base,
                    profile->dart_home_surface_inactive_epilogue_offset,
                    kDartReturnX22Epilogue) ||
             MatchesDartEpilogue(dart_base,
                    profile->dart_home_surface_published_epilogue_offset,
                    kDartReturnX22Epilogue));
    return (drawer ? kDartDrawerRemapped : 0u) |
            (enter_original ? kDartOverviewEnterRemapped : 0u) |
            (exit_original ? kDartOverviewExitRemapped : 0u) |
            (editing ? kDartEditingRemapped : 0u);
}

namespace {
miui_home_dart_state::ObserverRetirement g_observer_retirement({{
    {kDartDrawerRemapped, &g_dart_drawer_retiring, &g_dart_drawer_active_count, &g_drawer_state_hook_state},
    {kDartOverviewEnterRemapped | kDartOverviewExitRemapped, &g_dart_overview_enter_retiring, &g_dart_overview_enter_active_count, &g_overview_state_hook_state},
    {kDartOverviewEnterRemapped | kDartOverviewExitRemapped, &g_dart_overview_exit_retiring, &g_dart_overview_exit_active_count, &g_overview_state_hook_state},
    {kDartEditingRemapped, &g_dart_editing_retiring, &g_dart_editing_active_count, &g_editing_state_hook_state},
}});
}  // namespace

bool PrepareDartStateHookRetirement(uint32_t remap_mask) {
    if (g_observer_retirement.Prepare(remap_mask)) return true;
    Log(ANDROID_LOG_WARN, "deferred Dart epilogue repair while an observer is active");
    return false;
}

void FinishDartStateHookRetirement(uint32_t remap_mask) {
    g_observer_retirement.Finish(remap_mask);
}

void ClearRetiredDartObservation(
        volatile uint64_t* observation, uint64_t owner_epoch) {
    uint64_t current = AtomicLoad(observation);
    while (DartStateObservationEpoch(current) < owner_epoch) {
        if (__atomic_compare_exchange_n(
                    observation, &current, uint64_t{0}, false,
                    __ATOMIC_ACQ_REL, __ATOMIC_ACQUIRE)) {
            return;
        }
    }
}

void InvalidateDartStateOwnerForRemap() {
    const uint64_t owner_epoch = __atomic_add_fetch(
            &g_dart_state_owner_epoch, uint64_t{1}, __ATOMIC_ACQ_REL);
    ClearRetiredDartObservation(&g_drawer_state_observation, owner_epoch);
    ClearRetiredDartObservation(&g_overview_state_observation, owner_epoch);
    ClearRetiredDartObservation(&g_editing_state_observation, owner_epoch);
    __atomic_fetch_or(&g_dart_state_publish_pending, kDartOwnerPending,
                      __ATOMIC_RELEASE);
    __android_log_print(ANDROID_LOG_INFO, kLogTag,
                        "invalidated retired Dart state owner epoch=%llu",
                        static_cast<unsigned long long>(owner_epoch));
    WakeDartStatePublisher();
}

bool RetireDartEpilogue(uint8_t* dart_base, uintptr_t offset) {
    return dart_base != nullptr && offset != 0u &&
            RemoveInlineHook(dart_base + offset) == kHookSuccess;
}

void RepairDartDrawerStateHookIfRemapped(
        const miui_home_profiles::LauncherProfile* profile,
        bool remap_detected) {
    if (!remap_detected || profile == nullptr ||
            AtomicLoad(&g_drawer_state_hook_state) != uint32_t{3}) {
        return;
    }
    auto* dart_base = static_cast<uint8_t*>(AtomicLoad(&g_dart_app_base));
    void* dart_handle = AtomicLoad(&g_dart_app_handle);
    __atomic_fetch_add(&g_dart_drawer_repair_attempt_count, uint32_t{1},
                       __ATOMIC_RELAXED);
    AtomicStore(&g_dart_drawer_repair_stage, uint32_t{2});
    uint32_t expected = 3u;
    if (dart_base == nullptr || dart_handle == nullptr ||
            !__atomic_compare_exchange_n(
                    &g_drawer_state_hook_state, &expected, uint32_t{0},
                    false, __ATOMIC_ACQ_REL, __ATOMIC_ACQUIRE) ||
            !RetireDartEpilogue(
                    dart_base,
                    profile->dart_drawer_transition_epilogue_offset)) {
        AtomicStore(&g_drawer_state_hook_state, uint32_t{6});
        AtomicStore(&g_dart_drawer_repair_stage, uint32_t{5});
        __atomic_fetch_add(&g_dart_drawer_repair_failure_count, uint32_t{1},
                           __ATOMIC_RELAXED);
        return;
    }
    AtomicStore(&miui_home_hyos_dart_drawer_epilogue_original,
                static_cast<void*>(nullptr));
    const bool installed =
            TryInstallDartDrawerStateHook(dart_handle, profile);
    AtomicStore(&g_dart_drawer_repair_stage,
                installed ? uint32_t{3} : uint32_t{6});
    __atomic_fetch_add(
            installed ? &g_dart_drawer_repair_success_count
                      : &g_dart_drawer_repair_failure_count,
            uint32_t{1}, __ATOMIC_RELAXED);
    Log(installed ? ANDROID_LOG_INFO : ANDROID_LOG_ERROR,
        installed ? "repaired remapped Dart ALL_APPS epilogue"
                  : "failed to repair remapped Dart ALL_APPS epilogue");
}

void RepairDartEditingStateHookIfRemapped(
        const miui_home_profiles::LauncherProfile* profile,
        bool remap_detected) {
    if (!remap_detected || profile == nullptr ||
            AtomicLoad(&g_editing_state_hook_state) != uint32_t{3}) {
        return;
    }
    auto* dart_base = static_cast<uint8_t*>(AtomicLoad(&g_dart_app_base));
    void* dart_handle = AtomicLoad(&g_dart_app_handle);
    __atomic_fetch_add(&g_editing_dart_repair_attempt_count, uint32_t{1},
                       __ATOMIC_RELAXED);
    AtomicStore(&g_editing_dart_repair_stage, uint32_t{2});
    uint32_t expected = 3u;
    bool retired = dart_base != nullptr && dart_handle != nullptr &&
            __atomic_compare_exchange_n(
                    &g_editing_state_hook_state, &expected, uint32_t{0},
                    false, __ATOMIC_ACQ_REL, __ATOMIC_ACQUIRE);
    const uintptr_t sites[] = {
            profile->dart_home_surface_inactive_epilogue_offset,
            profile->dart_home_surface_published_epilogue_offset};
    for (uintptr_t site : sites) {
        retired = retired && RetireDartEpilogue(dart_base, site);
    }
    if (!retired) {
        AtomicStore(&g_editing_state_hook_state, uint32_t{6});
        AtomicStore(&g_editing_dart_repair_stage, uint32_t{5});
        __atomic_fetch_add(&g_editing_dart_repair_failure_count, uint32_t{1},
                           __ATOMIC_RELAXED);
        return;
    }
    memset(miui_home_hyos_dart_editing_epilogue_original, 0,
           sizeof(miui_home_hyos_dart_editing_epilogue_original));
    const bool installed =
            TryInstallDartEditingStateHook(dart_handle, profile);
    AtomicStore(&g_editing_dart_repair_stage,
                installed ? uint32_t{3} : uint32_t{6});
    __atomic_fetch_add(
            installed ? &g_editing_dart_repair_success_count
                      : &g_editing_dart_repair_failure_count,
            uint32_t{1}, __ATOMIC_RELAXED);
    Log(installed ? ANDROID_LOG_INFO : ANDROID_LOG_ERROR,
        installed ? "repaired remapped Dart Home-surface epilogues"
                  : "failed to repair remapped Dart Home-surface epilogues");
}

void RepairDartOverviewStateHookIfRemapped(
        const miui_home_profiles::LauncherProfile* profile,
        uint32_t remap_mask) {
    const uint32_t overview_mask = remap_mask &
            (kDartOverviewEnterRemapped | kDartOverviewExitRemapped);
    if (overview_mask == 0u || profile == nullptr ||
            AtomicLoad(&g_overview_state_hook_state) != uint32_t{3}) {
        return;
    }
    auto* dart_base = static_cast<uint8_t*>(AtomicLoad(&g_dart_app_base));
    void* dart_handle = AtomicLoad(&g_dart_app_handle);
    __atomic_fetch_add(&g_overview_dart_repair_attempt_count, uint32_t{1},
                       __ATOMIC_RELAXED);
    AtomicStore(&g_overview_dart_repair_stage, uint32_t{2});
    uint32_t expected = 3u;
    const bool retired = dart_base != nullptr && dart_handle != nullptr &&
            __atomic_compare_exchange_n(
                    &g_overview_state_hook_state, &expected, uint32_t{0},
                    false, __ATOMIC_ACQ_REL, __ATOMIC_ACQUIRE) &&
            RetireDartEpilogue(
                    dart_base,
                    profile->dart_overview_enter_epilogue_offset) &&
            RetireDartEpilogue(
                    dart_base,
                    profile->dart_overview_exit_epilogue_offset);
    if (!retired) {
        AtomicStore(&g_overview_state_hook_state, uint32_t{6});
        AtomicStore(&g_overview_dart_repair_stage, uint32_t{5});
        __atomic_fetch_add(&g_overview_dart_repair_failure_count, uint32_t{1},
                           __ATOMIC_RELAXED);
        return;
    }
    AtomicStore(&miui_home_hyos_dart_overview_enter_epilogue_original,
                static_cast<void*>(nullptr));
    AtomicStore(&miui_home_hyos_dart_overview_exit_epilogue_original,
                static_cast<void*>(nullptr));
    const bool installed =
            TryInstallDartOverviewStateHook(dart_handle, profile);
    AtomicStore(&g_overview_dart_repair_stage,
                installed ? uint32_t{3} : uint32_t{6});
    __atomic_fetch_add(
            installed ? &g_overview_dart_repair_success_count
                      : &g_overview_dart_repair_failure_count,
            uint32_t{1}, __ATOMIC_RELAXED);
    __android_log_print(installed ? ANDROID_LOG_INFO : ANDROID_LOG_ERROR,
                        kLogTag, "%s Dart Overview epilogues mask=0x%x",
                        installed ? "repaired remapped"
                                  : "failed to repair remapped",
                        overview_mask);
}

void TryInstallLoadedDartDrawerStateHook(
        const miui_home_profiles::LauncherProfile* profile) {
    if (profile == nullptr) return;
    const bool drawer_pending =
            profile->dart_drawer_progress_end_offset != 0u &&
            AtomicLoad(&g_drawer_state_hook_state) == uint32_t{1};
    const bool overview_pending =
            profile->dart_overview_enter_offset != 0u &&
            AtomicLoad(&g_overview_state_hook_state) == uint32_t{1};
    const bool editing_pending =
            profile->dart_editing_query_offset != 0u &&
            AtomicLoad(&g_editing_state_hook_state) == uint32_t{1};
    if (!drawer_pending && !overview_pending && !editing_pending) return;
    // Flutter's engine can load the AOT image below libapp_launcher's own
    // dlopen boundary. RTLD_NOLOAD only acquires the already-loaded image; it
    // must never manufacture a second AOT owner during input readiness.
    void* dart_handle = dlopen(kDartLibraryName, RTLD_NOW | RTLD_NOLOAD);
    if (dart_handle == nullptr) return;
    bool retained = false;
    if (drawer_pending) {
        retained = TryInstallDartDrawerStateHook(dart_handle, profile);
    }
    if (AtomicLoad(&g_overview_state_hook_state) == uint32_t{1}) {
        retained = TryInstallDartOverviewStateHook(dart_handle, profile) ||
                retained;
    }
    if (AtomicLoad(&g_editing_state_hook_state) == uint32_t{1}) {
        retained = TryInstallDartEditingStateHook(dart_handle, profile) ||
                retained;
        retained = TryInstallDartContextualHomeAction(dart_handle, profile) || retained;
    }
    if (!retained) {
        dlclose(dart_handle);
    }
}

void TryResolveAndInstallLoadedDartProfile(bool retry_rejected) {
    // Acquire only an existing AOT mapping. Resolution is performed after the
    // loader has published both Dart snapshot symbols and never loads a second
    // copy merely to search it.
    void* dart_handle = dlopen(kDartLibraryName, RTLD_NOW | RTLD_NOLOAD);
    if (dart_handle == nullptr) return;
    const auto* profile = ResolveDartFeatureProfile(dart_handle,
                                                    retry_rejected);
    bool retained = false;
    if (profile != nullptr) {
        retained = TryInstallDartDrawerStateHook(dart_handle, profile);
        retained = TryInstallDartOverviewStateHook(dart_handle, profile) ||
                retained;
        retained = TryInstallDartEditingStateHook(dart_handle, profile) ||
                retained;
        retained = TryInstallDartContextualHomeAction(dart_handle, profile) || retained;
    }
    if (profile == nullptr) {
        const auto* launcher = CurrentLauncherProfile();
        const uint32_t dart_stage = AtomicLoad(&g_dart_profile_resolve_state);
        if (launcher != nullptr && g_launcher_base != nullptr &&
                StringsEqual(launcher->id, "runtime-side-v1") &&
                dart_stage >= static_cast<uint32_t>(
                        miui_home_dart_profile::ResolveStage::kRejectedElf)) {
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
    if (!retained) dlclose(dart_handle);
}

bool InstallDrawerStateHook(
        uint8_t* base,
        const miui_home_profiles::LauncherProfile* profile) {
    if (base == nullptr || profile == nullptr) return false;
    const bool has_dart_route =
            profile->dart_snapshot_instructions_offset != 0u ||
            profile->dart_snapshot_build_id_offset != 0u ||
            profile->dart_snapshot_build_id != nullptr ||
            profile->dart_snapshot_build_id_size != 0u ||
            profile->dart_drawer_progress_end_offset != 0u ||
            profile->dart_drawer_progress_end_prologue != nullptr ||
            profile->dart_drawer_progress_end_prologue_size != 0u ||
            profile->dart_drawer_transition_complete_offset != 0u ||
            profile->dart_drawer_transition_complete_prologue != nullptr ||
            profile->dart_drawer_transition_complete_prologue_size != 0u ||
            profile->dart_all_apps_state_slot_offset != 0u ||
            profile->dart_home_state_slot_offset != 0u;
    if (has_dart_route) {
        const bool complete =
                profile->dart_snapshot_instructions_offset != 0u &&
                profile->dart_snapshot_build_id_offset != 0u &&
                profile->dart_snapshot_build_id != nullptr &&
                profile->dart_snapshot_build_id_size != 0u &&
                profile->dart_drawer_progress_end_offset != 0u &&
                profile->dart_drawer_progress_end_prologue != nullptr &&
                profile->dart_drawer_progress_end_prologue_size != 0u &&
                profile->dart_drawer_transition_complete_offset != 0u &&
                profile->dart_drawer_transition_complete_prologue != nullptr &&
                profile->dart_drawer_transition_complete_prologue_size != 0u &&
                profile->dart_all_apps_state_slot_offset != 0u &&
                profile->dart_home_state_slot_offset != 0u;
        if (!complete) {
            __atomic_store_n(&g_drawer_state_hook_state, uint32_t{5},
                             __ATOMIC_RELEASE);
            Log(ANDROID_LOG_ERROR,
                "Dart ALL_APPS route rejected incomplete mixed profile");
            return false;
        }
        if (AtomicLoad(&g_dart_loader_hook_state) != uint32_t{3}) {
            __atomic_store_n(&g_drawer_state_hook_state, uint32_t{6},
                             __ATOMIC_RELEASE);
            Log(ANDROID_LOG_ERROR,
                "Dart ALL_APPS route missing launcher-local loader hook");
            return false;
        }
        // Launcher text and Flutter AOT can receive their final APK-backed
        // remap together. Preserve an already-installed AOT lifecycle here;
        // HookMotionGetActionForSlot performs the exact remap check immediately
        // after the Launcher business repair and adopts the fallback boundary.
        if (AtomicLoad(&g_drawer_state_hook_state) == uint32_t{3}) {
            return true;
        }
        __atomic_store_n(&g_drawer_state_hook_state, uint32_t{1},
                         __ATOMIC_RELEASE);
        void* dart_handle = AtomicLoad(&g_dart_app_handle);
        return dart_handle == nullptr ||
                TryInstallDartDrawerStateHook(dart_handle, profile);
    }
    const bool absent = profile->drawer_state_handler_offset == 0u &&
            profile->drawer_state_handler_prologue == nullptr &&
            profile->drawer_state_handler_prologue_size == 0u;
    if (absent) {
        __atomic_store_n(&g_drawer_state_hook_state, uint32_t{2},
                         __ATOMIC_RELEASE);
        return true;
    }
    if (profile->drawer_state_handler_offset == 0u ||
            profile->drawer_state_handler_prologue == nullptr ||
            profile->drawer_state_handler_prologue_size == 0u ||
            !MatchesCode(base, profile->drawer_state_handler_offset,
                         profile->drawer_state_handler_prologue,
                         profile->drawer_state_handler_prologue_size)) {
        __atomic_store_n(&g_drawer_state_hook_state, uint32_t{5},
                         __ATOMIC_RELEASE);
        Log(ANDROID_LOG_ERROR,
            "native drawer-state route rejected profile fingerprint");
        return false;
    }
    __atomic_store_n(&g_drawer_state_hook_state, uint32_t{1},
                     __ATOMIC_RELEASE);
    if (InstallInlineHook(
                base + profile->drawer_state_handler_offset,
                reinterpret_cast<void*>(HookDrawerStateHandler),
                &g_original_drawer_state_handler) != kHookSuccess ||
            AtomicLoad(&g_original_drawer_state_handler) == nullptr) {
        __atomic_store_n(&g_drawer_state_hook_state, uint32_t{6},
                         __ATOMIC_RELEASE);
        Log(ANDROID_LOG_ERROR, "native drawer-state hook failed");
        return false;
    }
    __atomic_store_n(&g_drawer_state_hook_state, uint32_t{3},
                     __ATOMIC_RELEASE);
    Log(ANDROID_LOG_INFO, "installed exact native ALL_APPS state bridge");
    return true;
}

bool InstallOverviewStateHook(
        uint8_t* base,
        const miui_home_profiles::LauncherProfile* profile) {
    if (base == nullptr || profile == nullptr) return false;
    const bool has_dart_route =
            profile->dart_overview_enter_offset != 0u ||
            profile->dart_overview_enter_prologue != nullptr ||
            profile->dart_overview_enter_prologue_size != 0u ||
            profile->dart_overview_exit_offset != 0u ||
            profile->dart_overview_exit_prologue != nullptr ||
            profile->dart_overview_exit_prologue_size != 0u;
    if (has_dart_route) {
        const bool complete =
                profile->dart_snapshot_instructions_offset != 0u &&
                profile->dart_snapshot_build_id_offset != 0u &&
                profile->dart_snapshot_build_id != nullptr &&
                profile->dart_snapshot_build_id_size != 0u &&
                profile->dart_overview_enter_offset != 0u &&
                profile->dart_overview_enter_prologue != nullptr &&
                profile->dart_overview_enter_prologue_size != 0u &&
                profile->dart_overview_exit_offset != 0u &&
                profile->dart_overview_exit_prologue != nullptr &&
                profile->dart_overview_exit_prologue_size != 0u;
        if (!complete || AtomicLoad(&g_dart_loader_hook_state) != uint32_t{3}) {
            __atomic_store_n(&g_overview_state_hook_state, uint32_t{5},
                             __ATOMIC_RELEASE);
            Log(ANDROID_LOG_ERROR,
                "Dart Overview route rejected incomplete mixed profile");
            return false;
        }
        if (AtomicLoad(&g_overview_state_hook_state) == uint32_t{3}) {
            return true;
        }
        __atomic_store_n(&g_overview_state_hook_state, uint32_t{1},
                         __ATOMIC_RELEASE);
        void* dart_handle = AtomicLoad(&g_dart_app_handle);
        return dart_handle == nullptr ||
                TryInstallDartOverviewStateHook(dart_handle, profile);
    }
    if (NeedsDartFeatureResolution(profile) &&
            AtomicLoad(&g_dart_profile_resolve_state) <
                    static_cast<uint32_t>(
                            miui_home_dart_profile::ResolveStage::kComplete)) {
        __atomic_store_n(&g_overview_state_hook_state, uint32_t{1},
                         __ATOMIC_RELEASE);
        return true;
    }
    __atomic_store_n(&g_overview_state_hook_state, uint32_t{2},
                     __ATOMIC_RELEASE);
    return true;
}

}  // namespace miui_home_hook::detail
