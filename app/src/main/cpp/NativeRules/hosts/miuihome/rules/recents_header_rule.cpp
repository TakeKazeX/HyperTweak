// SPDX-License-Identifier: Apache-2.0
#include "recents_header_rule.h"

#include "dart_rule_support.h"
#include "dart_targets.h"
#include "logging.h"
#include "lsposed_hook_backend.h"

#include <pthread.h>
#include <string.h>

extern "C" {
__attribute__((visibility("hidden"))) uint32_t hypertweak_recents_header_requested = 0u;
__attribute__((visibility("hidden"))) uint32_t hypertweak_recents_header_ready = 0u;
__attribute__((visibility("hidden"))) uintptr_t hypertweak_recents_header_row_cid = 0u;
__attribute__((visibility("hidden"))) uintptr_t hypertweak_recents_header_flexible_cid = 0u;
__attribute__((visibility("hidden"))) uintptr_t hypertweak_recents_header_flexible_child_field = 0u;
__attribute__((visibility("hidden"))) uintptr_t hypertweak_recents_header_main_field = 0u;
__attribute__((visibility("hidden"))) uintptr_t hypertweak_recents_header_start_pool = 0u;
__attribute__((visibility("hidden"))) uintptr_t hypertweak_recents_header_empty_pool = 0u;
__attribute__((visibility("hidden"))) uintptr_t
    hypertweak_recents_header_center_pools[hypertweak::native::dart::kRecentsHeaderCenterCandidates] = {};
__attribute__((visibility("hidden"))) uintptr_t hypertweak_recents_header_center_count = 0u;
// Pool slot of MainAxisAlignment.center once the shim has identified it; 0 until then.
__attribute__((visibility("hidden"))) uintptr_t hypertweak_recents_header_center_slot = 0u;
__attribute__((visibility("hidden"))) uint64_t hypertweak_recents_header_hits = 0u;
__attribute__((visibility("hidden"))) uint64_t hypertweak_recents_header_hidden = 0u;
__attribute__((visibility("hidden"))) uint64_t hypertweak_recents_header_centered = 0u;
__attribute__((visibility("hidden"))) uint64_t hypertweak_recents_header_title_centered = 0u;
// Title centring: the gap SizedBox, its boxed Double, the unboxed Flex.spacing field,
// and per builder the x29-relative frame slots {gap, icon size}.
__attribute__((visibility("hidden"))) uintptr_t hypertweak_recents_header_sizedbox_cid = 0u;
__attribute__((visibility("hidden"))) uintptr_t hypertweak_recents_header_sizedbox_width_field = 0u;
__attribute__((visibility("hidden"))) uintptr_t hypertweak_recents_header_double_cid = 0u;
__attribute__((visibility("hidden"))) uintptr_t hypertweak_recents_header_spacing_field = 0u;
__attribute__((visibility("hidden"))) intptr_t hypertweak_recents_header_card_slots[2] = {};
__attribute__((visibility("hidden"))) intptr_t hypertweak_recents_header_flight_slots[2] = {};
void HyperTweakRecentsHeaderCardHook();
void HyperTweakRecentsHeaderFlightHook();
}

namespace hypertweak::native {
namespace {

constexpr size_t kSites = 2u;
const char* const kSiteNames[kSites] = {"card_header_tail", "flight_header_tail"};
void* const kReplacements[kSites] = {reinterpret_cast<void*>(HyperTweakRecentsHeaderCardHook),
                                     reinterpret_cast<void*>(HyperTweakRecentsHeaderFlightHook)};

pthread_mutex_t g_lock = PTHREAD_MUTEX_INITIALIZER;
const char* g_reason = "disabled";
uint8_t* g_base = nullptr;
void* g_targets[kSites]{};
uint8_t g_original[kSites][16]{};
uint8_t g_patch[kSites][16]{};

// Decoded on the worker for one image; Apply only consumes it.
pthread_mutex_t g_prepare_lock = PTHREAD_MUTEX_INITIALIZER;
uint8_t* g_prepared_base = nullptr;
uint8_t* g_rejected_base = nullptr;
dart::RecentsHeaderLayout g_layout{};

void Reason(const char* value) {
    const char* previous = __atomic_exchange_n(&g_reason, value, __ATOMIC_ACQ_REL);
    if (previous == value || strcmp(value, "installed") == 0 || strcmp(value, "disabled") == 0 ||
        strcmp(value, "dart_preparation_pending") == 0) return;
    LogWarn("recents header not installed: %s", value);
}
void SetReady(bool ready) {
    __atomic_store_n(&hypertweak_recents_header_ready, ready ? 1u : 0u, __ATOMIC_RELEASE);
}
template <typename T> void Publish(T* cell, uintptr_t value) {
    __atomic_store_n(cell, static_cast<T>(value), __ATOMIC_RELEASE);
}
bool Prepared(uint8_t* base, dart::RecentsHeaderLayout* out) {
    pthread_mutex_lock(&g_prepare_lock);
    const bool ok = g_prepared_base == base && base != nullptr;
    if (ok) *out = g_layout;
    pthread_mutex_unlock(&g_prepare_lock);
    return ok;
}
// Installs, or re-validates, one tail hook. Returns false on any doubt.
bool Install(size_t index, void* hook, uint8_t* base) {
    if (g_targets[index] != nullptr) {
        if (g_base != base || g_targets[index] != hook) { Reason("image_change_rejected"); return false; }
        if (memcmp(hook, g_patch[index], 16) == 0) return true;
        if (memcmp(hook, g_original[index], 16) != 0) { Reason("foreign_patch_detected"); return false; }
        // Our record but stock bytes (remapped text): forget it and reinstall.
        if (RemoveInlineHook(hook) != kHookSuccess && memcmp(hook, g_original[index], 16) != 0) {
            Reason("unhook_failed"); return false;
        }
        g_targets[index] = nullptr;
    }
    uint8_t original[16];
    memcpy(original, hook, 16);
    void* backup = nullptr;
    const int status = InstallInlineHook(hook, kReplacements[index], &backup);
    // Track even a failed install that changed bytes, so it is never forgotten.
    if (status == kHookSuccess || memcmp(original, hook, 16) != 0) {
        g_targets[index] = hook; g_base = base;
        memcpy(g_original[index], original, 16); memcpy(g_patch[index], hook, 16);
    }
    if (status != kHookSuccess || backup == nullptr) {
        if (g_targets[index] != nullptr && RemoveInlineHook(hook) == kHookSuccess) g_targets[index] = nullptr;
        Reason(g_targets[index] == nullptr ? "hook_failed" : "rollback_failed");
        return false;
    }
    return true;
}

}  // namespace

void SetRecentsHeaderMode(uint32_t mode) {
    __atomic_store_n(&hypertweak_recents_header_requested, mode & kRecentsHeaderMask, __ATOMIC_RELEASE);
}
uint32_t RecentsHeaderMode() {
    return __atomic_load_n(&hypertweak_recents_header_requested, __ATOMIC_ACQUIRE);
}
bool RecentsHeaderNeedsPreparation() {
    return RecentsHeaderMode() != 0u && __atomic_load_n(&hypertweak_recents_header_ready, __ATOMIC_ACQUIRE) == 0u;
}
const char* RecentsHeaderRuleReason() { return __atomic_load_n(&g_reason, __ATOMIC_ACQUIRE); }
void ResetRecentsHeaderAfterFork() {
    pthread_mutex_t fresh = PTHREAD_MUTEX_INITIALIZER;
    g_lock = fresh;
    pthread_mutex_t fresh_prepare = PTHREAD_MUTEX_INITIALIZER;
    g_prepare_lock = fresh_prepare;
    // The inherited patches stay owned; the next apply re-validates them.
    SetReady(false);
}

bool PrepareRecentsHeaderTargets(void* handle) {
    if (RecentsHeaderMode() == 0u || handle == nullptr) return true;
    const dart::TargetSpec* targets[] = {&dart::kRecentsHeaderTarget};
    DartResolution result{};
    if (!PrepareDartTargetSet(handle, targets, &result, 1u)) {
        LogWarn("recents header targets rejected: %s site=%s", result.reason,
                result.failing_site ? result.failing_site : "-");
        return false;
    }
    pthread_mutex_lock(&g_prepare_lock);
    const bool known = g_prepared_base == result.base || g_rejected_base == result.base;
    pthread_mutex_unlock(&g_prepare_lock);
    if (known) return true;
    const uintptr_t card = result.Find("card_header_tail");
    const uintptr_t flight = result.Find("flight_header_tail");
    const uintptr_t empty = result.Find("icon_layout_empty");
    const auto bias = reinterpret_cast<uintptr_t>(result.base);
    dart::Image image{};
    dart::RecentsHeaderLayout layout{};
    const bool decoded = card && flight && empty && dart::ParseImage(result.base, &image) &&
        dart::DecodeRecentsHeaderLayout(image, card - bias, flight - bias, empty - bias, &layout);
    pthread_mutex_lock(&g_prepare_lock);
    if (decoded) { g_layout = layout; g_prepared_base = result.base; }
    else g_rejected_base = result.base;
    pthread_mutex_unlock(&g_prepare_lock);
    if (!decoded) { LogWarn("recents header layout rejected"); return false; }
    return true;
}

bool ApplyRecentsHeaderRule(void* handle) {
    if (pthread_mutex_trylock(&g_lock) != 0) return false;
    struct Unlock { ~Unlock() { pthread_mutex_unlock(&g_lock); } } unlock;
    // The shim reads the request on every build, so clearing it needs no unhook
    // of a tail that may be executing.
    if (RecentsHeaderMode() == 0u) { SetReady(false); Reason("disabled"); return true; }
    DartResolution resolution{};
    if (!ResolveDartSites(handle, dart::kRecentsHeaderTarget, &resolution)) {
        Reason(resolution.reason); return false;
    }
    if (g_rejected_base == resolution.base) { Reason("layout_rejected"); return false; }
    dart::RecentsHeaderLayout layout{};
    if (!Prepared(resolution.base, &layout)) { SetReady(false); Reason("dart_preparation_pending"); return false; }
    const auto bias = reinterpret_cast<uintptr_t>(resolution.base);
    void* hooks[kSites] = {reinterpret_cast<void*>(bias + layout.card_hook),
                           reinterpret_cast<void*>(bias + layout.flight_hook)};
    for (size_t index = 0; index < kSites; ++index) {
        const ResolvedDartSite* site = nullptr;
        for (size_t at = 0; at < resolution.site_count; ++at)
            if (strcmp(resolution.sites[at].name, kSiteNames[index]) == 0) site = &resolution.sites[at];
        if (site == nullptr || site->address + site->verify_delta != reinterpret_cast<uintptr_t>(hooks[index])) {
            Reason("dart_site_missing"); return false;
        }
        // Not yet ours: the replaced words must still be the stock tail.
        if (g_targets[index] == nullptr && !resolution.MatchVerify(kSiteNames[index])) {
            Reason("foreign_patch_detected"); return false;
        }
    }
    if (g_targets[0] == nullptr || g_targets[1] == nullptr || g_base != resolution.base) {
        Publish(&hypertweak_recents_header_row_cid, layout.row_cid);
        Publish(&hypertweak_recents_header_flexible_cid, layout.flexible_cid);
        Publish(&hypertweak_recents_header_flexible_child_field, layout.flexible_child_field);
        Publish(&hypertweak_recents_header_main_field, layout.main_field);
        Publish(&hypertweak_recents_header_start_pool, layout.start_pool);
        Publish(&hypertweak_recents_header_empty_pool, layout.empty_pool);
        for (uint32_t at = 0; at < dart::kRecentsHeaderCenterCandidates; ++at)
            Publish(&hypertweak_recents_header_center_pools[at], at < layout.center_count ? layout.center_pools[at] : 0u);
        Publish(&hypertweak_recents_header_center_count, layout.center_count);
        Publish(&hypertweak_recents_header_center_slot, 0u);
        Publish(&hypertweak_recents_header_sizedbox_cid, layout.sizedbox_cid);
        Publish(&hypertweak_recents_header_sizedbox_width_field, layout.sizedbox_width_field);
        Publish(&hypertweak_recents_header_double_cid, layout.double_cid);
        Publish(&hypertweak_recents_header_spacing_field, layout.spacing_field);
        __atomic_store_n(&hypertweak_recents_header_card_slots[0], intptr_t{layout.card_gap_slot}, __ATOMIC_RELEASE);
        __atomic_store_n(&hypertweak_recents_header_card_slots[1], intptr_t{layout.card_icon_slot}, __ATOMIC_RELEASE);
        __atomic_store_n(&hypertweak_recents_header_flight_slots[0], intptr_t{layout.flight_gap_slot}, __ATOMIC_RELEASE);
        __atomic_store_n(&hypertweak_recents_header_flight_slots[1], intptr_t{layout.flight_icon_slot}, __ATOMIC_RELEASE);
    }
    // Each hook is complete on its own; a missing one only leaves that header stock.
    bool installed = true;
    for (size_t index = 0; index < kSites; ++index) installed = Install(index, hooks[index], resolution.base) && installed;
    SetReady(g_targets[0] != nullptr || g_targets[1] != nullptr);
    if (!installed) return false;
    if (strcmp(RecentsHeaderRuleReason(), "installed") != 0)
        LogInfo("recents header installed: mode=%u row=%u flexible=%u child=0x%x main=0x%x start=pp+0x%x "
                "empty=pp+0x%x centers=%u sizedbox=%u double=%u spacing=0x%x card=%d/%d flight=%d/%d",
                RecentsHeaderMode(), layout.row_cid, layout.flexible_cid, layout.flexible_child_field,
                layout.main_field, layout.start_pool, layout.empty_pool, layout.center_count, layout.sizedbox_cid,
                layout.double_cid, layout.spacing_field, layout.card_gap_slot, layout.card_icon_slot,
                layout.flight_gap_slot, layout.flight_icon_slot);
    Reason("installed");
    return true;
}

}  // namespace hypertweak::native
