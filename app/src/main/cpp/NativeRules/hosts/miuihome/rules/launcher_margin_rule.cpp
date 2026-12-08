// SPDX-License-Identifier: Apache-2.0
#include "launcher_margin_rule.h"

#include <cstddef>
#include <cstring>

#include "dart_rule_support.h"
#include "logging.h"
#include "lsposed_hook_backend.h"

extern "C" {
// Read by launcher_margin_hook.S. The offsets are published before the patch
// goes live, and the backup is written by LSPosed through InstallInlineHook.
// The bottom offset is split by sign: lifting goes into the grid padding,
// lowering into the hotseat margin getter (see launcher_margin_hook.S).
struct LauncherMarginState {
    double top;
    double lift;
    void* backup;
    double drop;
    uintptr_t dock_resume;
    double seen_dock;  // last host hotSeatsMarginBottom, before the offset
};
static_assert(offsetof(LauncherMarginState, lift) == 8u);
static_assert(offsetof(LauncherMarginState, backup) == 16u);
static_assert(offsetof(LauncherMarginState, drop) == 24u);
static_assert(offsetof(LauncherMarginState, dock_resume) == 32u);
static_assert(offsetof(LauncherMarginState, seen_dock) == 40u);
__attribute__((visibility("hidden"))) LauncherMarginState hypertweak_launcher_margin{};
void HyperTweakLauncherMarginTopHook();
void HyperTweakLauncherMarginDockHook();
}

namespace hypertweak::native {
namespace {

// Written by the settings receiver, read by the preparation worker.
int32_t g_requested[2]{};
// Bumped for each requested change; the worker reloads when it differs from
// the last generation it handed to the host.
uint32_t g_generation = 0;
uint32_t g_reloaded_generation = 0;
// Owned by the preparation worker. A forked child inherits the patched image
// and this record together, so they stay consistent without a reset.
void* g_installed_handle = nullptr;
uintptr_t g_installed_base = 0;
struct Window { uintptr_t offset = 0; uint8_t original[16]{}; } g_windows[2];

bool AnyRequested() {
    for (const auto& value : g_requested)
        if (__atomic_load_n(&value, __ATOMIC_ACQUIRE) != 0) return true;
    return false;
}

constexpr double kDropMark = 1.0 / 1048576.0;

void StoreOffset(double* slot, double offset) {
    // A racing compute reads either the old or the new offset, never a torn one.
    uint64_t bits = 0;
    memcpy(&bits, &offset, sizeof(bits));
    __atomic_store_n(reinterpret_cast<uint64_t*>(slot), bits, __ATOMIC_RELEASE);
}

void Publish() {
    const int32_t bottom = __atomic_load_n(&g_requested[1], __ATOMIC_ACQUIRE);
    StoreOffset(&hypertweak_launcher_margin.top, __atomic_load_n(&g_requested[0], __ATOMIC_ACQUIRE));
    // Lowering lives in the getter and leaves every GridConfig field unchanged, so
    // GridConfig.== would swallow the reload. A sub-pixel mark (2^-20 px per dp)
    // in padding.bottom makes each offset a distinct config; it is never negative.
    StoreOffset(&hypertweak_launcher_margin.lift, bottom > 0 ? bottom : -bottom * kDropMark);
    StoreOffset(&hypertweak_launcher_margin.drop, bottom < 0 ? bottom : 0);
}

bool Install(void* handle) {
    const dart::TargetSpec* targets_spec[] = {&dart::kLauncherMarginTarget};
    DartResolution result{};
    if (!PrepareDartTargetSet(handle, targets_spec, &result, 1u)) {
        LogWarn("launcher margin target rejected: %s", result.reason);
        return false;
    }
    const auto site = result.Find("phone_cell_padding");
    const auto getter = result.Find("hotseat_margin");
    if (!site || !getter || !result.MatchVerify("phone_cell_padding") || !result.MatchVerify("hotseat_margin")) {
        LogWarn("launcher margin site verification failed");
        return false;
    }
    dart::Image image{};
    if (!dart::ParseImage(result.base, &image)) return false;
    const auto base = reinterpret_cast<uintptr_t>(result.base);
    dart::LauncherMarginLayout layout{};
    dart::HotseatMarginLayout dock{};
    if (!dart::DecodeLauncherMargin(image, site - base, &layout) || !dart::DecodeHotseatMargin(image, getter - base, &dock)) {
        LogWarn("launcher margin contract rejected");
        return false;
    }
    const uintptr_t windows[] = {layout.padding_window, dock.window};
    void* shims[] = {reinterpret_cast<void*>(HyperTweakLauncherMarginTopHook),
                     reinterpret_cast<void*>(HyperTweakLauncherMarginDockHook)};
    Window installed[2]{};
    for (unsigned i = 0; i < 2u; ++i) {
        installed[i].offset = windows[i];
        memcpy(installed[i].original, reinterpret_cast<void*>(base + windows[i]), 16);
    }
    Publish();
    __atomic_store_n(&hypertweak_launcher_margin.dock_resume, base + dock.resume, __ATOMIC_RELEASE);
    void* dock_backup = nullptr;
    void** backups[] = {&hypertweak_launcher_margin.backup, &dock_backup};
    for (unsigned i = 0; i < 2u; ++i) {
        void* target = reinterpret_cast<void*>(base + windows[i]);
        const int status = InstallInlineHook(target, shims[i], backups[i]);
        if (status != kHookSuccess || *backups[i] == nullptr) {
            if (i == 1u) (void)RemoveInlineHook(reinterpret_cast<void*>(base + windows[0]));
            LogWarn("launcher margin hook %u could not be installed status=%d", i, status);
            return false;
        }
    }
    memcpy(g_windows, installed, sizeof(g_windows));
    g_installed_base = base;
    LogInfo("launcher margin hooks installed padding=0x%zx hotseat=0x%zx resume=0x%zx insets=0x%zx extra=0x%x",
            static_cast<size_t>(layout.padding_window), static_cast<size_t>(dock.window),
            static_cast<size_t>(dock.resume), static_cast<size_t>(layout.insets_copy), layout.extra_top_field);
    return true;
}

}  // namespace

void SetLauncherMargins(int top, int bottom) {
    const int previous_top = __atomic_exchange_n(&g_requested[0], top, __ATOMIC_ACQ_REL);
    const int previous_bottom = __atomic_exchange_n(&g_requested[1], bottom, __ATOMIC_ACQ_REL);
    if (previous_top == top && previous_bottom == bottom) return;
    // Publish the offsets before telling the worker to reload the layout.
    Publish();
    __atomic_add_fetch(&g_generation, 1u, __ATOMIC_RELEASE);
}

bool LauncherMarginNeedsPreparation(void* handle) {
    if (g_installed_handle != nullptr && g_installed_handle == handle)
        return __atomic_load_n(&g_generation, __ATOMIC_ACQUIRE) != g_reloaded_generation;
    return AnyRequested();
}

bool LauncherMarginTakeReload() {
    const uint32_t generation = __atomic_load_n(&g_generation, __ATOMIC_ACQUIRE);
    if (g_installed_handle == nullptr || generation == g_reloaded_generation) return false;
    g_reloaded_generation = generation;
    return true;
}

void PrepareLauncherMarginRule(void* handle) {
    if (g_installed_handle != nullptr && g_installed_handle != handle) {
        // A replaced Dart image no longer holds our patch: forget it, never touch it.
        g_installed_handle = nullptr;
        g_installed_base = 0;
        for (auto& window : g_windows) window = {};
    }
    if (g_installed_handle != nullptr || handle == nullptr || !AnyRequested()) return;
    if (!Install(handle)) return;
    // The first install also reports a reload: harmless on a cold start, and it
    // shows the offsets when the hook goes live in a running launcher.
    g_installed_handle = handle;
}

size_t LauncherMarginOwnedWindows(const void* base, dart::OwnedCodeWindow* out, size_t capacity) {
    if (out == nullptr || capacity == 0u || g_installed_base == 0 ||
        g_installed_base != reinterpret_cast<uintptr_t>(base)) return 0u;
    size_t count = 0;
    for (const auto& window : g_windows)
        if (count < capacity) out[count++] = {window.offset, window.original};
    return count;
}

}  // namespace hypertweak::native
