// SPDX-License-Identifier: Apache-2.0
#include "launcher_small_window_rule.h"

#include "dart_rule_support.h"
#include "dart_targets.h"
#include "logging.h"
#include "lsposed_hook_backend.h"

namespace hypertweak::native {
namespace {

struct Gate {
    const char* name;
    size_t instruction_index;
    uint32_t stock;
    uint32_t branch;
};

constexpr uint32_t JumpForward(uint32_t words) {
    return 0x14000000u | words;
}

constexpr Gate kGates[] = {
    {"system_blacklist", 12u, 0x372002a0u, JumpForward(21u)},
    {"suggestion_gate", 8u, 0x54000260u, JumpForward(19u)},
    {"laptop_gate", 3u, 0xf9403f40u, JumpForward(18u)},
    {"phone_gate", 1u, 0xf9403f40u, JumpForward(18u)},
};
constexpr size_t kGateCount = sizeof(kGates) / sizeof(kGates[0]);

// Written by the settings receiver, read by the preparation worker. Everything
// else is owned by the single preparation worker. A forked child inherits both
// the patched pages and this record, so they stay consistent without a reset.
int g_requested = 0;
void* g_installed_handle = nullptr;
uint32_t* g_instructions[kGateCount]{};

bool Requested() { return __atomic_load_n(&g_requested, __ATOMIC_ACQUIRE) != 0; }

// Restores the first `count` gates. A word that no longer holds our branch was
// replaced by a remap or another writer and is left alone.
void Restore(size_t count) {
    while (count > 0) {
        --count;
        const auto& gate = kGates[count];
        uint32_t* instruction = g_instructions[count];
        if (instruction == nullptr ||
            __atomic_load_n(instruction, __ATOMIC_ACQUIRE) != gate.branch) continue;
        if (!ReplaceNativeInstruction(instruction, gate.branch, gate.stock)) {
            LogError("launcher small window menu restore failed: %s", gate.name);
        }
    }
}

bool Install(void* handle) {
    const dart::TargetSpec* targets[] = {&dart::kLauncherSmallWindowTarget};
    DartResolution result{};
    if (!PrepareDartTargetSet(handle, targets, &result, 1u)) return false;

    const auto phone = result.Find("phone_gate");
    const auto laptop = result.Find("laptop_gate");
    const auto suggestion = result.Find("suggestion_gate");
    const auto blacklist = result.Find("system_blacklist");
    if (!phone || laptop <= phone || suggestion <= laptop ||
        suggestion - phone > 1024u || !blacklist) return false;

    dart::Image image{};
    if (!dart::ParseImage(result.base, &image)) return false;
    const auto base = reinterpret_cast<uintptr_t>(result.base);
    // The validator's call after the recommendation branch must reach the
    // same set-lookup helper that matched the blacklist contract.
    const auto call = suggestion - base + 29u * sizeof(uint32_t);
    uint32_t call_instruction = 0;
    uintptr_t callee = 0;
    if (!dart::ReadInsn(image, call, &call_instruction) ||
        !dart::DecodeBlTarget(call, call_instruction, &callee) ||
        callee != blacklist - base) return false;

    for (size_t i = 0; i < kGateCount; ++i) {
        const auto& gate = kGates[i];
        g_instructions[i] = reinterpret_cast<uint32_t*>(result.Find(gate.name)) + gate.instruction_index;
        if (!result.MatchVerify(gate.name) ||
            __atomic_load_n(g_instructions[i], __ATOMIC_ACQUIRE) != gate.stock) return false;
    }

    size_t applied = 0;
    for (; applied < kGateCount; ++applied) {
        const auto& gate = kGates[applied];
        if (!ReplaceNativeInstruction(g_instructions[applied], gate.stock, gate.branch)) break;
    }
    if (applied == kGateCount) return true;
    Restore(applied);
    return false;
}

}  // namespace

void SetLauncherSmallWindowEnabled(bool enabled) {
    __atomic_store_n(&g_requested, enabled ? 1 : 0, __ATOMIC_RELEASE);
}

bool LauncherSmallWindowNeedsPreparation(void* handle) {
    const bool installed = g_installed_handle != nullptr;
    return Requested() ? !installed || g_installed_handle != handle : installed;
}

void PrepareLauncherSmallWindowRule(void* handle) {
    if (g_installed_handle != nullptr && g_installed_handle != handle) {
        // A replaced Dart image no longer contains our words, and the old
        // mapping may be gone: forget it without touching it, then resolve afresh.
        g_installed_handle = nullptr;
    }
    if (!Requested()) {
        if (g_installed_handle == nullptr) return;
        Restore(kGateCount);
        g_installed_handle = nullptr;
        LogInfo("launcher small window menu gates restored");
        return;
    }
    if (g_installed_handle != nullptr || handle == nullptr) return;
    if (Install(handle)) {
        g_installed_handle = handle;
        LogInfo("launcher small window menu device and package-list gates installed");
    } else {
        LogWarn("launcher small window menu gates could not be installed");
    }
}

}  // namespace hypertweak::native
