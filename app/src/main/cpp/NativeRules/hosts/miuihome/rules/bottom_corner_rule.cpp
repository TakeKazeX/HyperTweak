// SPDX-License-Identifier: Apache-2.0
#include "bottom_corner_rule.h"
#include "dart_rule_support.h"
#include "dart_targets.h"
#include "logging.h"
#include "lsposed_hook_backend.h"
#include "scoped_mutex.h"

#include <pthread.h>
#include <string.h>

extern "C" {
#define CORNER_STATE(type, name) __attribute__((visibility("hidden"))) type hypertweak_corner_##name = 0
CORNER_STATE(uint32_t, actions);
CORNER_STATE(uint32_t, installed);
CORNER_STATE(uint32_t, down_x);
CORNER_STATE(uint32_t, width);
CORNER_STATE(uintptr_t, accept_pc);
CORNER_STATE(uintptr_t, dispatch_pc);
#undef CORNER_STATE
void HyperTweakCornerAdmissionHook();
void HyperTweakCornerDispatchHook();
}

namespace hypertweak::native {
namespace {
pthread_mutex_t lock = PTHREAD_MUTEX_INITIALIZER;
const char* reason = "disabled";

struct Patch {
    void* target = nullptr;
    uint8_t original[16]{};
    uint8_t installed[16]{};
};

Patch dispatch_patch;
Patch admit_patch;
dart::BottomCornerLayout layout;
uint8_t* image_base = nullptr;

bool SetReason(const char* value, bool good = false) {
    __atomic_store_n(&reason, value, __ATOMIC_RELEASE);
    return good;
}

bool Install(Patch& patch, void* site, void* replacement) {
    if (patch.target != nullptr) {
        if (patch.target != site) return false;
        if (memcmp(site, patch.installed, sizeof(patch.installed)) == 0) return true;
        if (memcmp(site, patch.original, sizeof(patch.original)) != 0) return false;
        if (RemoveInlineHook(site) != kHookSuccess) return false;
        patch.target = nullptr;
    }
    memcpy(patch.original, site, sizeof(patch.original));
    void* original = nullptr;
    if (InstallInlineHook(site, replacement, &original) != kHookSuccess || original == nullptr) return false;
    patch.target = site;
    memcpy(patch.installed, site, sizeof(patch.installed));
    return true;
}
}

bool ValidBottomCornerActions(int32_t packed) {
    return packed >= 0 && packed <= 63 && (packed & 7) <= 4 && (packed >> 3) <= 4;
}
void SetBottomCornerActions(int32_t packed) {
    __atomic_store_n(&hypertweak_corner_actions, static_cast<uint32_t>(packed), __ATOMIC_RELEASE);
}
bool BottomCornerActionsRequested() {
    return __atomic_load_n(&hypertweak_corner_actions, __ATOMIC_ACQUIRE) != 0;
}
const char* BottomCornerActionsReason() {
    return __atomic_load_n(&reason, __ATOMIC_ACQUIRE);
}
void ResetBottomCornerActionsAfterFork() {
    pthread_mutex_t fresh = PTHREAD_MUTEX_INITIALIZER;
    lock = fresh;
}

bool ApplyBottomCornerActions(void* handle) {
    if (!BottomCornerActionsRequested()) return SetReason("disabled", true);
    if (pthread_mutex_trylock(&lock) != 0) return false;
    MutexUnlock unlock{&lock};

    DartResolution resolution{};
    if (!ResolveDartSites(handle, dart::kBottomCornerTarget, &resolution)) {
        return SetReason(resolution.reason);
    }
    auto* admit = reinterpret_cast<void*>(resolution.Find("admit"));
    auto* dispatch = reinterpret_cast<void*>(resolution.Find("dispatch"));
    if (image_base != nullptr && image_base != resolution.base) return SetReason("remap_rejected");
    if (image_base == nullptr) {
        if (!resolution.MatchVerify("admit") || !resolution.MatchVerify("dispatch")) return SetReason("foreign_patch");
        dart::Image image{};
        const auto base = reinterpret_cast<uintptr_t>(resolution.base);
        if (!dart::ParseImage(resolution.base, &image) ||
            !dart::ReadBottomCornerLayout(image, resolution.Find("admit") - base,
                                          resolution.Find("dispatch") - base, &layout)) {
            return SetReason("layout_rejected");
        }
        image_base = resolution.base;
        hypertweak_corner_down_x = layout.down_x;
        hypertweak_corner_width = layout.width;
        hypertweak_corner_accept_pc = base + layout.accepted;
        // Resume after the argument stores; all managed calls keep their stock PCs.
        hypertweak_corner_dispatch_pc = base + layout.dispatch + 16u;
    }
    if (__atomic_load_n(&hypertweak_corner_installed, __ATOMIC_ACQUIRE) != 0u &&
        admit_patch.target == admit && dispatch_patch.target == dispatch &&
        memcmp(admit, admit_patch.installed, sizeof(admit_patch.installed)) == 0 &&
        memcmp(dispatch, dispatch_patch.installed, sizeof(dispatch_patch.installed)) == 0) {
        return SetReason("installed", true);
    }
    __atomic_store_n(&hypertweak_corner_installed, 0u, __ATOMIC_RELEASE);
    if (!Install(dispatch_patch, dispatch, reinterpret_cast<void*>(HyperTweakCornerDispatchHook)) ||
        !Install(admit_patch, admit, reinterpret_cast<void*>(HyperTweakCornerAdmissionHook))) {
        return SetReason("hook_failed");
    }
    __atomic_store_n(&hypertweak_corner_installed, 1u, __ATOMIC_RELEASE);
    LogInfo("bottom corner actions installed down_x=%u width=%u", layout.down_x, layout.width);
    return SetReason("installed", true);
}
}
