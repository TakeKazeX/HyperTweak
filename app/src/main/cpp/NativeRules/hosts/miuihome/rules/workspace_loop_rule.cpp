// SPDX-License-Identifier: Apache-2.0
#include "workspace_loop_rule.h"

#include "dart_rule_support.h"
#include "dart_targets.h"
#include "logging.h"
#include "lsposed_hook_backend.h"

#include <pthread.h>
#include <string.h>

extern "C" {
__attribute__((visibility("hidden"))) uint32_t hypertweak_workspace_loop_requested = 0u;
__attribute__((visibility("hidden"))) uint32_t hypertweak_workspace_loop_ready = 0u;
__attribute__((visibility("hidden"))) uintptr_t hypertweak_workspace_loop_min_field = 0u;
__attribute__((visibility("hidden"))) uintptr_t hypertweak_workspace_loop_viewport_field = 0u;
__attribute__((visibility("hidden"))) uintptr_t hypertweak_workspace_loop_velocity_field = 0u;
__attribute__((visibility("hidden"))) uintptr_t hypertweak_workspace_loop_activity_field = 0u;
__attribute__((visibility("hidden"))) uintptr_t hypertweak_workspace_loop_drag_cid = 0u;
__attribute__((visibility("hidden"))) uint64_t hypertweak_workspace_loop_overscrolls = 0u;
__attribute__((visibility("hidden"))) uint64_t hypertweak_workspace_loop_loops = 0u;
__attribute__((visibility("hidden"))) uintptr_t hypertweak_workspace_loop_position_cid = 0u;
__attribute__((visibility("hidden"))) uintptr_t hypertweak_workspace_loop_native_return = 0u;
__attribute__((visibility("hidden"))) uintptr_t hypertweak_workspace_loop_target_return = 0u;
// Overscroll past the last page, and forward release velocity per second, as
// fractions of the viewport. Either one loops a user release to the first page.
__attribute__((visibility("hidden"))) double hypertweak_workspace_loop_overscroll_fraction = 0.12;
__attribute__((visibility("hidden"))) double hypertweak_workspace_loop_velocity_fraction = 1.0;
void HyperTweakWorkspaceLoopHook();
}

namespace hypertweak::native {
namespace {

pthread_mutex_t g_lock = PTHREAD_MUTEX_INITIALIZER;
const char* g_reason = "disabled";
void* g_target = nullptr;
uint8_t* g_base = nullptr;
uint8_t g_original[16]{};
uint8_t g_patch[16]{};

uint8_t* g_rejected_base = nullptr;

// Apply runs on every touch-down: report each reason change once, not each call.
void Reason(const char* value) {
    const char* previous = __atomic_exchange_n(&g_reason, value, __ATOMIC_ACQ_REL);
    if (previous == value || strcmp(value, "installed") == 0 || strcmp(value, "disabled") == 0 ||
        strcmp(value, "dart_preparation_pending") == 0) return;
    LogWarn("workspace loop scroll not installed: %s", value);
}
void SetReady(bool ready) {
    __atomic_store_n(&hypertweak_workspace_loop_ready, ready ? 1u : 0u, __ATOMIC_RELEASE);
}
template <typename T> void Publish(T* cell, uintptr_t value) {
    __atomic_store_n(cell, static_cast<T>(value), __ATOMIC_RELEASE);
}

}  // namespace

void SetWorkspaceLoopEnabled(bool enabled) {
    __atomic_store_n(&hypertweak_workspace_loop_requested, enabled ? 1u : 0u, __ATOMIC_RELEASE);
}
bool WorkspaceLoopRequested() {
    return __atomic_load_n(&hypertweak_workspace_loop_requested, __ATOMIC_ACQUIRE) != 0u;
}
bool WorkspaceLoopNeedsPreparation() {
    return WorkspaceLoopRequested() && __atomic_load_n(&hypertweak_workspace_loop_ready, __ATOMIC_ACQUIRE) == 0u;
}
const char* WorkspaceLoopRuleReason() { return __atomic_load_n(&g_reason, __ATOMIC_ACQUIRE); }
void ResetWorkspaceLoopAfterFork() {
    pthread_mutex_t fresh = PTHREAD_MUTEX_INITIALIZER;
    g_lock = fresh;
    g_rejected_base = nullptr;
    // The inherited patch stays owned; the next apply re-validates it.
    SetReady(false);
}

bool PrepareWorkspaceLoopTargets(void* handle) {
    if (!WorkspaceLoopRequested() || handle == nullptr) return true;
    const dart::TargetSpec* targets[] = {&dart::kWorkspaceLoopTarget};
    DartResolution result{};
    if (PrepareDartTargetSet(handle, targets, &result, 1u)) return true;
    LogWarn("workspace loop scroll targets rejected: %s site=%s", result.reason,
            result.failing_site ? result.failing_site : "-");
    return false;
}

bool ApplyWorkspaceLoopRule(void* handle) {
    if (pthread_mutex_trylock(&g_lock) != 0) return false;
    struct Unlock { ~Unlock() { pthread_mutex_unlock(&g_lock); } } unlock;
    // The shim reads the request at each release, so disabling or resetting
    // needs no unhook of a trampoline that may be executing.
    if (!WorkspaceLoopRequested()) {
        SetReady(false); Reason("disabled"); return true;
    }
    DartResolution resolution{};
    if (!ResolveDartSites(handle, dart::kWorkspaceLoopTarget, &resolution)) {
        Reason(resolution.reason); return false;
    }
    const uintptr_t block = resolution.Find("overscroll_target");
    const uintptr_t user = resolution.Find("user_driven");
    const uintptr_t factory = resolution.Find("page_position");
    const uintptr_t ballistic = resolution.Find("go_ballistic");
    if (!block || !user || !factory || !ballistic) { Reason("dart_site_missing"); return false; }
    const auto bias = reinterpret_cast<uintptr_t>(resolution.base);
    void* hook = reinterpret_cast<void*>(block + dart::kWorkspaceLoopHookDelta);
    if (g_target != nullptr) {
        // A changed image or address never reuses old continuations.
        if (g_base != resolution.base || g_target != hook) { Reason("image_change_rejected"); return false; }
        if (memcmp(g_target, g_patch, 16) == 0) {
            SetReady(true); Reason("installed"); return true;
        }
        if (memcmp(g_target, g_original, 16) != 0) { Reason("foreign_patch_detected"); return false; }
        // Our record but stock bytes (remapped text): forget it and reinstall.
        if (RemoveInlineHook(g_target) != kHookSuccess && memcmp(g_target, g_original, 16) != 0) {
            Reason("unhook_failed"); return false;
        }
        g_target = nullptr;
    }
    // A rejected contract is not decoded again for the same image.
    if (g_rejected_base == resolution.base) return false;
    dart::Image image{};
    dart::WorkspaceLoopLayout layout{};
    if (!dart::ParseImage(resolution.base, &image) ||
        !dart::DecodeWorkspaceLoopLayout(image, block - bias, user - bias, factory - bias, ballistic - bias, &layout)) {
        g_rejected_base = resolution.base;
        Reason("layout_rejected"); return false;
    }
    if (!resolution.MatchVerify("overscroll_target") || layout.hook + bias != reinterpret_cast<uintptr_t>(hook)) {
        Reason("foreign_patch_detected"); return false;
    }
    Publish(&hypertweak_workspace_loop_min_field, layout.min_field);
    Publish(&hypertweak_workspace_loop_viewport_field, layout.viewport_field);
    Publish(&hypertweak_workspace_loop_velocity_field, layout.velocity_field);
    Publish(&hypertweak_workspace_loop_activity_field, layout.activity_field);
    Publish(&hypertweak_workspace_loop_drag_cid, layout.drag_cid);
    Publish(&hypertweak_workspace_loop_position_cid, layout.position_cid);
    Publish(&hypertweak_workspace_loop_native_return, bias + layout.native_return);
    Publish(&hypertweak_workspace_loop_target_return, bias + layout.target_return);
    uint8_t original[16];
    memcpy(original, hook, 16);
    void* backup = nullptr;
    const int status = InstallInlineHook(hook, reinterpret_cast<void*>(HyperTweakWorkspaceLoopHook), &backup);
    // Track even a failed install that changed bytes, so it is never forgotten.
    if (status == kHookSuccess || memcmp(original, hook, 16) != 0) {
        g_target = hook; g_base = resolution.base;
        memcpy(g_original, original, 16); memcpy(g_patch, hook, 16);
    }
    if (status != kHookSuccess || backup == nullptr) {
        if (g_target != nullptr && RemoveInlineHook(g_target) == kHookSuccess) g_target = nullptr;
        Reason(g_target == nullptr ? "hook_failed" : "rollback_failed");
        return false;
    }
    SetReady(true);
    Reason("installed");
    LogInfo("workspace loop scroll installed: min=0x%x viewport=0x%x velocity=0x%x activity=0x%x drag=%u ballistic=%u position=%u",
            layout.min_field, layout.viewport_field, layout.velocity_field, layout.activity_field,
            layout.drag_cid, layout.ballistic_cid, layout.position_cid);
    return true;
}

}  // namespace hypertweak::native
