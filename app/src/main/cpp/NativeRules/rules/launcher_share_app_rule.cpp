// SPDX-License-Identifier: Apache-2.0
#include "launcher_share_app_rule.h"

#include "dart_rule_support.h"
#include "dart_targets.h"
#include "logging.h"
#include "lsposed_hook_backend.h"

namespace hypertweak::native {
namespace {

// Word indexes inside the matched sites.
constexpr size_t kOwnUserStore = 102u;    // stur x2, [x29, #-0xf0] after the own-user csel
constexpr size_t kOwnUserNext = 103u;     // ldr x1, [x26, #0x78]
constexpr size_t kClassReturn = 25u;      // b <async return> after the class-ID gate
constexpr size_t kFalseReturn = 137u;     // b <async return> after add x0, x22, #0x30
constexpr size_t kFileGate = 54u;         // ldur x0, [x29, #-8] before the File field read
constexpr size_t kDisclaimerRead = 65u;   // first word of the disclaimer preference read

constexpr uint32_t kMovX0X2 = 0xaa0203e0u;
constexpr uint32_t kStockOwnUserStore = 0xf81103a2u;
constexpr uint32_t kStockOwnUserNext = 0xf9403f41u;
constexpr uint32_t kStockFileGate = 0xf85f83a0u;

constexpr uint32_t Jump(uintptr_t from, uintptr_t to) {
    return 0x14000000u | (static_cast<uint32_t>((static_cast<intptr_t>(to) - static_cast<intptr_t>(from)) >> 2) & 0x3ffffffu);
}

struct Gate {
    const char* name;
    uint32_t* instruction;
    uint32_t stock;
    uint32_t patched;
};

// Install order matters: the validator returns the own-user boolean only once
// both of its words are present, so the move lands before the branch. Restore
// runs in reverse.
constexpr size_t kGateCount = 3u;

// Written by the settings receiver, read by the preparation worker. Everything
// else is owned by the single preparation worker. A forked child inherits both
// the patched pages and this record, so they stay consistent without a reset.
int g_requested = 0;
void* g_installed_handle = nullptr;
Gate g_gates[kGateCount]{};

bool Requested() { return __atomic_load_n(&g_requested, __ATOMIC_ACQUIRE) != 0; }

// Restores the first `count` gates. A word that no longer holds our value was
// replaced by a remap or another writer and is left alone.
void Restore(size_t count) {
    while (count > 0) {
        --count;
        const Gate& gate = g_gates[count];
        if (gate.instruction == nullptr ||
            __atomic_load_n(gate.instruction, __ATOMIC_ACQUIRE) != gate.patched) continue;
        if (!ReplaceNativeInstruction(gate.instruction, gate.patched, gate.stock)) {
            LogError("launcher share app restore failed: %s", gate.name);
        }
    }
}

bool Install(void* handle) {
    const dart::TargetSpec* targets[] = {&dart::kLauncherShareAppTarget};
    DartResolution result{};
    if (!PrepareDartTargetSet(handle, targets, &result, 1u)) return false;
    const auto validator = result.Find("share_validator");
    const auto click = result.Find("share_click");
    if (!validator || !click || !result.MatchVerify("share_validator") ||
        !result.MatchVerify("share_click")) return false;

    dart::Image image{};
    if (!dart::ParseImage(result.base, &image)) return false;
    const auto base = reinterpret_cast<uintptr_t>(result.base);
    // Both validator returns must reach the same async return stub; the patched
    // own-user path joins it with the boolean the host computed.
    const auto class_return = validator - base + kClassReturn * sizeof(uint32_t);
    const auto false_return = validator - base + kFalseReturn * sizeof(uint32_t);
    uint32_t word = 0;
    uintptr_t class_target = 0, false_target = 0;
    if (!dart::ReadInsn(image, class_return, &word) || !dart::DecodeLocalBranch(class_return, word, &class_target) ||
        !dart::ReadInsn(image, false_return, &word) || !dart::DecodeLocalBranch(false_return, word, &false_target) ||
        class_target != false_target) return false;

    auto* store = reinterpret_cast<uint32_t*>(validator) + kOwnUserStore;
    auto* next = reinterpret_cast<uint32_t*>(validator) + kOwnUserNext;
    auto* file_gate = reinterpret_cast<uint32_t*>(click) + kFileGate;
    const uintptr_t next_offset = validator - base + kOwnUserNext * sizeof(uint32_t);
    const uintptr_t gate_offset = click - base + kFileGate * sizeof(uint32_t);
    const uintptr_t read_offset = click - base + kDisclaimerRead * sizeof(uint32_t);
    g_gates[0] = {"own_user_result", store, kStockOwnUserStore, kMovX0X2};
    g_gates[1] = {"own_user_return", next, kStockOwnUserNext, Jump(next_offset, false_target)};
    g_gates[2] = {"file_gate", file_gate, kStockFileGate, Jump(gate_offset, read_offset)};
    for (const Gate& gate : g_gates) {
        if (__atomic_load_n(gate.instruction, __ATOMIC_ACQUIRE) != gate.stock) return false;
    }

    size_t applied = 0;
    for (; applied < kGateCount; ++applied) {
        const Gate& gate = g_gates[applied];
        if (!ReplaceNativeInstruction(gate.instruction, gate.stock, gate.patched)) break;
    }
    if (applied == kGateCount) return true;
    Restore(applied);
    return false;
}

}  // namespace

void SetLauncherShareAppEnabled(bool enabled) {
    __atomic_store_n(&g_requested, enabled ? 1 : 0, __ATOMIC_RELEASE);
}

bool LauncherShareAppNeedsPreparation(void* handle) {
    const bool installed = g_installed_handle != nullptr;
    return Requested() ? !installed || g_installed_handle != handle : installed;
}

void PrepareLauncherShareAppRule(void* handle) {
    if (g_installed_handle != nullptr && g_installed_handle != handle) {
        // A replaced Dart image no longer contains our words, and the old
        // mapping may be gone: forget it without touching it, then resolve afresh.
        g_installed_handle = nullptr;
    }
    if (!Requested()) {
        if (g_installed_handle == nullptr) return;
        Restore(kGateCount);
        g_installed_handle = nullptr;
        LogInfo("launcher share app gates restored");
        return;
    }
    if (g_installed_handle != nullptr || handle == nullptr) return;
    if (Install(handle)) {
        g_installed_handle = handle;
        LogInfo("launcher share app validator and file gates installed");
    } else {
        LogWarn("launcher share app gates could not be installed");
    }
}

}  // namespace hypertweak::native
