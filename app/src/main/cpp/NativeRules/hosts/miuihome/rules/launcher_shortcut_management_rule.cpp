// SPDX-License-Identifier: Apache-2.0
#include "launcher_shortcut_management_rule.h"

#include "dart_rule_support.h"
#include "dart_targets.h"
#include "logging.h"
#include "lsposed_hook_backend.h"

namespace hypertweak::native {
namespace {

// The three ThirdApplicationConfig getters read distinct keys from the same
// nullable metadata field and dispatch to the same boolean lookup.
struct MetadataKey {
    uint32_t field;
    uint32_t key;
    uintptr_t lookup;
};

bool ReadKey(const dart::Image& image, uintptr_t call, MetadataKey* result) {
    uint32_t branch, words[13];
    uintptr_t getter;
    dart::PoolRef pool{};
    if (!dart::ReadInsn(image, call, &branch) || !dart::DecodeBlTarget(call, branch, &getter) ||
        !dart::ReadInsns(image, getter, words, 13) || !dart::IsDartPrologue(image, getter) ||
        (words[2] & 0xffe00fffu) != 0xb8400020u || words[3] != 0x8b1c8000u ||
        words[4] != 0x6b16001fu || words[5] != 0x54000160u || words[6] != 0xaa0003e1u ||
        !dart::DecodePoolRef(words[7], words[8], &pool) || pool.base_reg != 27 || pool.dest_reg != 2 ||
        !dart::DecodeBlTarget(getter + 36, words[9], &result->lookup) ||
        words[10] != 0x6b16001fu || words[11] != 0x54000041u || words[12] != 0x9100c2c0u)
        return false;
    result->field = (words[2] >> 12) & 0x1ffu;
    result->key = pool.add_bytes + pool.ldr_offset;
    return true;
}

bool CheckConfig(const dart::Image& image, uintptr_t eligibility, uintptr_t notifications) {
    MetadataKey global{}, local{}, close{};
    return ReadKey(image, eligibility + 8, &global) && ReadKey(image, eligibility + 24, &local) &&
           ReadKey(image, notifications + 32, &close) &&
           global.lookup == local.lookup && local.lookup == close.lookup &&
           global.field == local.field && local.field == close.field &&
           global.key != local.key && global.key != close.key && local.key != close.key;
}

// Install notification protection first. Lift only the shared metadata
// rejection, retaining the host's checks for each prohibited component.
struct Gate {
    uint32_t* word;
    uint32_t stock;
    uint32_t replacement;
};
Gate g_notification{}, g_eligibility{};
void* g_handle = nullptr;
bool g_requested = false;

bool Requested() { return __atomic_load_n(&g_requested, __ATOMIC_ACQUIRE); }

bool Restore(const Gate& gate) {
    return __atomic_load_n(gate.word, __ATOMIC_ACQUIRE) != gate.replacement ||
           ReplaceNativeInstruction(gate.word, gate.replacement, gate.stock);
}

bool Install(void* handle) {
    const dart::TargetSpec* specs[] = {&dart::kLauncherShortcutManagementTarget};
    DartResolution resolution{};
    if (!PrepareDartTargetSet(handle, specs, &resolution, 1u)) return false;

    const auto eligibility = resolution.Find("shortcut_eligibility");
    const auto notifications = resolution.Find("shortcut_notifications");
    const auto base = reinterpret_cast<uintptr_t>(resolution.base);
    dart::Image image{};
    if (!eligibility || !notifications || !resolution.MatchVerify("shortcut_eligibility") ||
        !resolution.MatchVerify("shortcut_notifications") || !dart::ParseImage(resolution.base, &image) ||
        !CheckConfig(image, eligibility - base, notifications - base)) return false;

    // tbnz w0,#4,done -> b done. add x0,x22,#false -> b check_prohibited.
    g_notification = {reinterpret_cast<uint32_t*>(notifications) + 9, 0x372000e0u, 0x14000007u};
    g_eligibility = {reinterpret_cast<uint32_t*>(eligibility) + 8, 0x9100c2c0u, 0x14000004u};
    if (!ReplaceNativeInstruction(g_notification.word, g_notification.stock, g_notification.replacement))
        return false;
    if (ReplaceNativeInstruction(g_eligibility.word, g_eligibility.stock, g_eligibility.replacement))
        return true;
    if (!Restore(g_notification)) LogError("launcher shortcut management rollback failed");
    return false;
}

}  // namespace

void SetLauncherShortcutManagementEnabled(bool enabled) {
    __atomic_store_n(&g_requested, enabled, __ATOMIC_RELEASE);
}

bool LauncherShortcutManagementNeedsPreparation(void* handle) {
    return Requested() ? !g_handle || g_handle != handle : g_handle != nullptr;
}

void PrepareLauncherShortcutManagementRule(void* handle) {
    if (g_handle != handle) g_handle = nullptr;
    if (!Requested()) {
        if (!g_handle) return;
        if (!Restore(g_eligibility) || !Restore(g_notification)) {
            LogError("launcher shortcut management restore failed");
            return;
        }
        g_handle = nullptr;
        LogInfo("launcher shortcut management restored");
        return;
    }
    if (g_handle || !handle) return;
    if (!Install(handle)) {
        LogError("launcher shortcut management rejected");
        return;
    }
    g_handle = handle;
    LogInfo("launcher shortcut management installed");
}

}  // namespace hypertweak::native
