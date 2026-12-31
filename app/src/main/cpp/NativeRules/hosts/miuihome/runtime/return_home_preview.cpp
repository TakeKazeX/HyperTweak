// SPDX-License-Identifier: Apache-2.0
//
// Return-to-Home preview drawn by the launcher itself, and the start pose of its local
// close flights (widget, dynamic island). Both hooks sit on Dart code: the preview hook
// calls Dart from the interrupt closure, the island hooks only rewrite a fresh spring.
#include "miui_home_hook_internal.h"
#include "return_home_blur_resolver.h"

using miui_home_dart_profile::IslandSpringSite;
using return_home::IslandPose;

// Read by dart_state_hooks.S and island_spring_hook.S. Everything named g_rhp_* and
// g_island_site is written once, before the hook that reads it is installed.
#define HT_ASM_CELL __attribute__((used, visibility("hidden")))
extern "C" {
__attribute__((visibility("hidden"))) void MiuiHomeHyosIslandSpringHook();
__attribute__((visibility("hidden"))) void MiuiHomeHyosIslandStartHook();
__attribute__((visibility("hidden"))) void MiuiHomeHyosReturnHomePreviewHook();
__attribute__((visibility("hidden"))) void MiuiHomeHyosPopStaleAppRouteHook();
HT_ASM_CELL volatile uint32_t g_return_home_preview_retiring = 1;
HT_ASM_CELL volatile uint32_t g_return_home_preview_active_count = 0;
HT_ASM_CELL volatile uint32_t g_return_home_preview_pending_cmd = 0;
HT_ASM_CELL volatile uint32_t g_return_home_preview_synthetic_wakeups = 0;
HT_ASM_CELL volatile uint64_t g_return_home_preview_guard_until_cntvct = 0;
HT_ASM_CELL uint32_t g_rhp_mgr_slot = 0;
HT_ASM_CELL uint32_t g_rhp_detector_slot = 0;
HT_ASM_CELL uint32_t g_rhp_getx_slot = 0;
HT_ASM_CELL uint32_t g_rhp_getx_key_off = 0;
HT_ASM_CELL uint32_t g_rhp_getx_arg_off = 0;
HT_ASM_CELL uint32_t g_rhp_arg_desc_off = 0;
HT_ASM_CELL uint32_t g_rhp_home_scene_off = 0;
HT_ASM_CELL uint32_t g_rhp_app_scene_off = 0;
HT_ASM_CELL uint32_t g_rhp_open_signal_off = 0;
HT_ASM_CELL uint32_t g_rhp_close_signal_off = 0;
HT_ASM_CELL uintptr_t g_rhp_getx_find_fn = 0;
HT_ASM_CELL uintptr_t g_rhp_detect_fn = 0;
HT_ASM_CELL uintptr_t g_rhp_resume_addr = 0;
HT_ASM_CELL uintptr_t g_rhp_blur_app_params_fn = 0;
HT_ASM_CELL uintptr_t g_rhp_blur_set_to_fn = 0;
HT_ASM_CELL uint32_t g_rhp_blur_ctrl_slot = 0;
HT_ASM_CELL uint32_t g_rhp_blur_ctrl_key_off = 0;
HT_ASM_CELL uint32_t g_rhp_blur_mode_recents_off = 0;
HT_ASM_CELL uint32_t g_rhp_pop_stale_frame_size = 0;
HT_ASM_CELL uintptr_t g_rhp_pop_stale_resume_addr = 0;
// The first word is the continuation PC.
HT_ASM_CELL IslandSpringSite g_island_site{};
HT_ASM_CELL IslandPose g_island_pose{};
}
#undef HT_ASM_CELL

static_assert(offsetof(IslandSpringSite, element_pool) == 8 &&
              offsetof(IslandSpringSite, manager_slot) == 16 &&
              offsetof(IslandSpringSite, start_offset) == 24 &&
              offsetof(IslandSpringSite, builder_return) == 32 &&
              offsetof(IslandSpringSite, cache_slot) == 40 &&
              offsetof(IslandSpringSite, home_pool) == 48);

namespace miui_home_hook::detail {

pthread_mutex_t g_return_home_handoff_lock = PTHREAD_MUTEX_INITIALIZER;
return_home::Record g_return_home_handoff{};
return_home::Preview g_return_home_preview{};
volatile uint32_t g_return_home_preview_ready = 0;

namespace {

using SceneSignalInterruptFn = int32_t (*)();

// 0 untried, 1 installing, 3 installed, 5 unavailable.
uint32_t g_island_install_state = 0;
uint32_t g_preview_install_state = 0;
SceneSignalInterruptFn g_scene_signal_interrupt = nullptr;
uint8_t* g_preview_entry = nullptr;
uint8_t g_preview_patched[16]{};

// The mutator reads the same architectural counter without a call or safepoint.
uint64_t CounterDeadline(uint64_t duration_ms) {
    uint64_t ticks, frequency;
    asm volatile("mrs %0, cntfrq_el0\n\tisb\n\tmrs %1, cntvct_el0"
                 : "=r"(frequency), "=r"(ticks));
    return ticks + frequency * duration_ms / 1000u;
}

bool ClaimInstall(uint32_t* state) {
    uint32_t expected = 0u;
    return __atomic_compare_exchange_n(state, &expected, uint32_t{1}, false,
                                       __ATOMIC_ACQ_REL, __ATOMIC_ACQUIRE);
}

bool InstallDartEntry(uint8_t* entry, void (*replacement)()) {
    void* original = nullptr;
    return InstallInlineHook(entry, reinterpret_cast<void*>(replacement), &original) ==
                    kHookSuccess &&
            original != nullptr;
}

// Ready means the owner may advertise a launcher-drawn background to SystemUI.
void UpdateReturnHomePreviewReady() {
    if (AtomicLoad(&g_scene_signal_interrupt) == nullptr ||
            AtomicLoad(&g_preview_install_state) != 3u ||
            __atomic_exchange_n(&g_return_home_preview_ready, uint32_t{1},
                                __ATOMIC_ACQ_REL) != 0u) {
        return;
    }
    __atomic_fetch_or(&g_dart_state_publish_pending, kDartOwnerPending, __ATOMIC_RELEASE);
    WakeDartStatePublisher();
    Log(ANDROID_LOG_INFO, "return-home Dart preview ready; advertising owned scrim");
}

void ResolveSceneSignal(uint8_t* launcher_base) {
    if (AtomicLoad(&g_scene_signal_interrupt) != nullptr) return;
    miui_home_runtime_profile::SceneSignalEmitLayout signal{};
    if (!miui_home_runtime_profile::ResolveSceneSignalEmit(launcher_base, &signal)) {
        Log(ANDROID_LOG_WARN, "scene signal interrupt unresolved; owned scrim disabled");
        return;
    }
    AtomicStore(&g_scene_signal_interrupt,
                reinterpret_cast<SceneSignalInterruptFn>(launcher_base + signal.interrupt_offset));
    __android_log_print(ANDROID_LOG_INFO, kLogTag,
            "resolved scene signal interrupt=0x%" PRIxPTR " emit=0x%" PRIxPTR " size=%u",
            signal.interrupt_offset, signal.emit_offset, signal.signal_size);
}

void InstallIslandSpring(uint8_t* base) {
    if (!ClaimInstall(&g_island_install_state)) return;
    IslandSpringSite site{};
    if (!miui_home_dart_profile::ResolveIslandSpringSite(base, &site)) {
        AtomicStore(&g_island_install_state, uint32_t{5});
        Log(ANDROID_LOG_WARN, "Dart island spring layout unresolved");
        return;
    }
    g_island_site = site;
    g_island_site.offset = reinterpret_cast<uintptr_t>(base + site.offset + 16u);
    g_island_site.start_offset = reinterpret_cast<uintptr_t>(base + site.start_offset + 16u);
    g_island_site.builder_return = reinterpret_cast<uintptr_t>(base + site.builder_return);
    // A lone builder hook is inert: only the start hook can stage a pose for it.
    const bool installed =
            InstallDartEntry(base + site.offset, MiuiHomeHyosIslandSpringHook) &&
            InstallDartEntry(base + site.start_offset, MiuiHomeHyosIslandStartHook);
    AtomicStore(&g_island_install_state, installed ? uint32_t{3} : uint32_t{5});
    __android_log_print(installed ? ANDROID_LOG_INFO : ANDROID_LOG_WARN, kLogTag,
            "%s Dart island spring hook builder=0x%" PRIxPTR " start=0x%" PRIxPTR,
            installed ? "installed" : "failed to install", site.offset, site.start_offset);
}

void InstallPreview(uint8_t* base) {
    if (!ClaimInstall(&g_preview_install_state)) return;
    miui_home_dart_profile::ReturnHomePreviewSite site{};
    if (!miui_home_dart_profile::ResolveReturnHomePreviewSite(base, &site)) {
        AtomicStore(&g_preview_install_state, uint32_t{5});
        Log(ANDROID_LOG_WARN, "return-home Dart preview layout unresolved");
        return;
    }
    if (site.blur_set_to_fn_offset == 0u &&
            !miui_home_dart_profile::ResolveTwoArgumentBlurSetTo(base, &site)) {
        Log(ANDROID_LOG_WARN, "return-home preview opens without its frame-0 blur");
    }
    const auto address = [base](uintptr_t offset) {
        return offset == 0u ? uintptr_t{0} : reinterpret_cast<uintptr_t>(base) + offset;
    };
    g_rhp_mgr_slot = site.manager_slot_offset;
    g_rhp_detector_slot = site.detector_slot_offset;
    g_rhp_getx_slot = site.getx_slot_offset;
    g_rhp_getx_key_off = site.detector_getx_key_pool_offset;
    g_rhp_getx_arg_off = site.getx_arg_desc_pool_offset;
    g_rhp_arg_desc_off = site.arg_desc_pool_offset;
    g_rhp_home_scene_off = site.home_scene_pool_offset;
    g_rhp_app_scene_off = site.app_scene_pool_offset;
    g_rhp_open_signal_off = site.open_signal_pool_offset;
    g_rhp_close_signal_off = site.close_signal_pool_offset;
    g_rhp_getx_find_fn = address(site.getx_find_fn_offset);
    g_rhp_detect_fn = address(site.detect_fn_offset);
    g_rhp_resume_addr = address(site.interrupt_wrapper_offset) + 16u;
    g_rhp_blur_app_params_fn = address(site.blur_app_params_fn_offset);
    g_rhp_blur_set_to_fn = address(site.blur_set_to_fn_offset);
    g_rhp_blur_ctrl_slot = site.blur_ctrl_slot_offset;
    g_rhp_blur_ctrl_key_off = site.blur_ctrl_key_pool_offset;
    g_rhp_blur_mode_recents_off = site.blur_mode_recents_pool_offset;
    uint8_t* const entry = base + site.interrupt_wrapper_offset;
    if (!InstallDartEntry(entry, MiuiHomeHyosReturnHomePreviewHook)) {
        AtomicStore(&g_preview_install_state, uint32_t{5});
        Log(ANDROID_LOG_WARN, "return-home Dart preview hook install failed");
        return;
    }
    memcpy(g_preview_patched, entry, sizeof(g_preview_patched));
    g_preview_entry = entry;
    bool pop_stale = false;
    if (site.pop_stale_route_offset != 0u) {
        g_rhp_pop_stale_frame_size = site.pop_stale_route_frame_size;
        g_rhp_pop_stale_resume_addr = address(site.pop_stale_route_offset) + 16u;
        pop_stale = InstallDartEntry(base + site.pop_stale_route_offset,
                                     MiuiHomeHyosPopStaleAppRouteHook);
    }
    if (!pop_stale) Log(ANDROID_LOG_WARN, "return-home stale-route guard unavailable");
    AtomicStore(&g_return_home_preview_retiring, uint32_t{0});
    AtomicStore(&g_preview_install_state, uint32_t{3});
    __android_log_print(ANDROID_LOG_INFO, kLogTag,
            "installed return-home Dart preview hook wrapper=0x%" PRIxPTR " detect=0x%" PRIxPTR
            " open=0x%x close=0x%x blurSetTo=0x%" PRIxPTR " popStale=0x%" PRIxPTR,
            site.interrupt_wrapper_offset, site.detect_fn_offset, site.open_signal_pool_offset,
            site.close_signal_pool_offset, site.blur_set_to_fn_offset,
            pop_stale ? site.pop_stale_route_offset : uintptr_t{0});
}

}  // namespace

void InstallReturnHomeDartHooks(uint8_t* dart_base) {
    InstallIslandSpring(dart_base);
    InstallPreview(dart_base);
    UpdateReturnHomePreviewReady();
}

void PrepareReturnHomeSceneSignal(uint8_t* launcher_base) {
    ResolveSceneSignal(launcher_base);
    UpdateReturnHomePreviewReady();
}

void ResetReturnHomePreviewAfterFork() {
    AtomicStore(&g_return_home_preview_active_count, uint32_t{0});
    AtomicStore(&g_return_home_preview_pending_cmd, uint32_t{0});
    AtomicStore(&g_return_home_preview_synthetic_wakeups, uint32_t{0});
    AtomicStore(&g_return_home_preview_guard_until_cntvct, uint64_t{0});
    g_return_home_preview = {};
    g_island_pose = {};
    g_return_home_handoff = {};
}

bool IslandSpringReady() {
    return AtomicLoad(&g_island_install_state) == 3u;
}

uint64_t ReturnHomePoseDeadline() {
    return CounterDeadline(return_home::kMaxAgeMs);
}

void ArmReturnHomeRouteGuard(uint64_t duration_ms) {
    AtomicStore(&g_return_home_preview_guard_until_cntvct, CounterDeadline(duration_ms));
}

void ClearReturnHomeRouteGuard() {
    AtomicStore(&g_return_home_preview_guard_until_cntvct, uint64_t{0});
}

void DispatchReturnHomePreview(return_home::PreviewCommand command) {
    if (command == return_home::PreviewCommand::None ||
            AtomicLoad(&g_return_home_preview_ready) == 0u) {
        return;
    }
    // The wakeup is Xiaomi's own interrupt signal. If libapp.so was remapped and the hook is
    // gone, it would reach Xiaomi's handler, so stop advertising instead.
    if (memcmp(g_preview_entry, g_preview_patched, sizeof(g_preview_patched)) != 0) {
        AtomicStore(&g_return_home_preview_ready, uint32_t{0});
        __atomic_fetch_or(&g_dart_state_publish_pending, kDartOwnerPending, __ATOMIC_RELEASE);
        WakeDartStatePublisher();
        Log(ANDROID_LOG_WARN, "return-home Dart preview hook lost; owned scrim withdrawn");
        return;
    }
    AtomicStore(&g_return_home_preview_pending_cmd, static_cast<uint32_t>(command));
    __atomic_fetch_add(&g_return_home_preview_synthetic_wakeups, uint32_t{1}, __ATOMIC_ACQ_REL);
    g_scene_signal_interrupt();
    __android_log_print(ANDROID_LOG_INFO, kLogTag,
            "dispatched RETURN_TO_HOME Dart preview command=%u", static_cast<uint32_t>(command));
}

}  // namespace miui_home_hook::detail
