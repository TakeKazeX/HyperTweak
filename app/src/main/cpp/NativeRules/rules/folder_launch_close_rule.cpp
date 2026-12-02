// SPDX-License-Identifier: Apache-2.0
#include "folder_launch_close_rule.h"

#include "dart_rule_support.h"
#include "dart_targets.h"
#include "logging.h"
#include "lsposed_hook_backend.h"

namespace hypertweak::native {
namespace {

constexpr uint32_t kNop = 0xd503201fu;

// AppIconRemoteClick.handleRemoteClick already closes an open folder before a
// launch, but only in laptop mode. One word is replaced: the laptop-mode
// `tbnz w0, #4, resume` in front of that block becomes a nop. The host block
// still checks that FolderClingGetxController is registered and open, calls
// handleFolderClingClose(controller, true), then re-reads laptop mode and
// launches through its normal or laptop path by the real state.
//
// Written by the settings receiver, read by the preparation worker. Everything
// else is owned by the single preparation worker. A forked child inherits both
// the patched page and this record, so they stay consistent without a reset.
int g_requested = 0;
void* g_installed_handle = nullptr;
uint32_t* g_gate = nullptr;
uint32_t g_stock = 0u;

bool Requested() { return __atomic_load_n(&g_requested, __ATOMIC_ACQUIRE) != 0; }

void Restore() {
    // A word that no longer holds our nop was replaced by a remap or another
    // writer and is left alone.
    if (g_gate == nullptr || __atomic_load_n(g_gate, __ATOMIC_ACQUIRE) != kNop) return;
    if (!ReplaceNativeInstruction(g_gate, kNop, g_stock)) LogError("folder launch close restore failed");
}

bool Install(void* handle) {
    const dart::TargetSpec* targets[] = {&dart::kFolderLaunchCloseTarget};
    DartResolution result{};
    if (!PrepareDartTargetSet(handle, targets, &result, 1u)) return false;
    const auto site = result.Find("remote_click_laptop_gate");
    if (!site || !result.MatchVerify("remote_click_laptop_gate")) return false;
    dart::Image image{};
    if (!dart::ParseImage(result.base, &image)) return false;
    const auto base = reinterpret_cast<uintptr_t>(result.base);
    dart::FolderLaunchCloseGate contract{};
    if (!dart::DecodeFolderLaunchCloseGate(image, site - base, &contract)) return false;
    auto* gate = reinterpret_cast<uint32_t*>(base + contract.gate);
    // The decoded stock tbnz carries a build-specific branch offset: capture it, never assume it.
    const uint32_t stock = __atomic_load_n(gate, __ATOMIC_ACQUIRE);
    if ((stock & 0xfff8001fu) != 0x37200000u || !ReplaceNativeInstruction(gate, stock, kNop)) return false;
    g_gate = gate;
    g_stock = stock;
    LogInfo("folder launch close gate installed gate=0x%zx open=0x%zx close=0x%zx resume=0x%zx",
            static_cast<size_t>(contract.gate), static_cast<size_t>(contract.open_test),
            static_cast<size_t>(contract.close_call), static_cast<size_t>(contract.resume));
    return true;
}

}  // namespace

void SetFolderLaunchCloseEnabled(bool enabled) {
    __atomic_store_n(&g_requested, enabled ? 1 : 0, __ATOMIC_RELEASE);
}

bool FolderLaunchCloseNeedsPreparation(void* handle) {
    const bool installed = g_installed_handle != nullptr;
    return Requested() ? !installed || g_installed_handle != handle : installed;
}

void PrepareFolderLaunchCloseRule(void* handle) {
    if (g_installed_handle != nullptr && g_installed_handle != handle) {
        // A replaced Dart image no longer contains our word, and the old
        // mapping may be gone: forget it without touching it, then resolve afresh.
        g_installed_handle = nullptr;
        g_gate = nullptr;
    }
    if (!Requested()) {
        if (g_installed_handle == nullptr) return;
        Restore();
        g_installed_handle = nullptr;
        g_gate = nullptr;
        LogInfo("folder launch close gate restored");
        return;
    }
    if (g_installed_handle != nullptr || handle == nullptr) return;
    if (Install(handle)) {
        g_installed_handle = handle;
    } else {
        LogWarn("folder launch close gate could not be installed");
    }
}

}  // namespace hypertweak::native
