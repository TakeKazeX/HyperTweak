// SPDX-License-Identifier: Apache-2.0
#include "title_alias_heap.h"
#include "dart_rule_support.h"
#include "desktop_grid_rule.h"
#include "logging.h"
#include "native_rule_runtime.h"
#include "owned_inline_hook.h"
#include "scoped_mutex.h"
#include <pthread.h>

extern "C" {
__attribute__((visibility("hidden"))) uintptr_t hypertweak_title_next[3]{};
__attribute__((visibility("hidden"))) uint32_t hypertweak_title_active = 0;
__attribute__((visibility("hidden"))) uint32_t hypertweak_title_field = 0;
__attribute__((visibility("hidden"), used)) uint64_t hypertweak_title_hits[2]{};
void HyperTweakTitleText();
void HyperTweakTitleShadow();
void HyperTweakTitleWrapper();
}

namespace hypertweak::native {
namespace {
pthread_mutex_t lock = PTHREAD_MUTEX_INITIALIZER;
uint32_t requested = 0;
const char* reason = "disabled";
uint8_t* base = nullptr;
uint8_t* rejected = nullptr;
dart::TitleAliasLayout layout{};
OwnedInlineHook hooks[3]{};

void Deactivate() { __atomic_store_n(&hypertweak_title_active, 0u, __ATOMIC_RELEASE); }
bool Fail(const char* value) {
    Deactivate();
    const auto previous = __atomic_exchange_n(&reason, value, __ATOMIC_ACQ_REL);
    if (strcmp(previous, value) && strcmp(value, "dart_preparation_pending"))
        LogWarn("title alias not installed: %s", value);
    return false;
}
bool Install() {
    void (*const replacements[])() = {HyperTweakTitleText, HyperTweakTitleShadow, HyperTweakTitleWrapper};
    bool install[3]{};
    for (size_t i = 0; i < 3; ++i) {
        auto* target = base + layout.sites[i];
        const auto check = RevalidateOwnedInlineHook(&hooks[i], target, true);
        if (check == InlineHookCheck::kPatched) continue;
        if (check != InlineHookCheck::kAbsent || memcmp(target, layout.original[i], 16))
            return Fail("foreign_patch_detected");
        install[i] = true;
    }
    for (size_t i = 0; i < 3; ++i) {
        if (!install[i]) continue;
        Deactivate();
        if (!InstallOwnedInlineHook(&hooks[i], base + layout.sites[i], reinterpret_cast<void*>(replacements[i]))) {
            bool rolled_back = true;
            for (size_t j = i + 1; j > 0; --j)
                if (install[j - 1]) rolled_back = RemoveOwnedInlineHook(&hooks[j - 1]) && rolled_back;
            return Fail(rolled_back ? "hook_failed" : "rollback_failed");
        }
    }
    return true;
}
}  // namespace

void SetTitleAliasEnabled(bool enabled) {
    __atomic_store_n(&requested, enabled ? 1u : 0u, __ATOMIC_RELEASE);
    if (!enabled) Deactivate();
}
bool TitleAliasRequested() { return __atomic_load_n(&requested, __ATOMIC_ACQUIRE) != 0; }
bool TitleAliasNeedsPreparation() {
    return TitleAliasRequested() && !__atomic_load_n(&hypertweak_title_active, __ATOMIC_ACQUIRE);
}
const char* TitleAliasRuleReason() { return __atomic_load_n(&reason, __ATOMIC_ACQUIRE); }
void ResetTitleAliasAfterFork() {
    pthread_mutex_t fresh = PTHREAD_MUTEX_INITIALIZER;
    lock = fresh;
    Deactivate();
}

bool PrepareTitleAliasTargets(void* handle) {
    if (!TitleAliasRequested() || !handle) return true;
    const dart::TargetSpec* specs[] = {&dart::kTitleAliasTarget};
    DartResolution result{};
    if (!PrepareDartTargetSet(handle, specs, &result, 1)) return Fail(result.reason);
    pthread_mutex_lock(&lock);
    MutexUnlock unlock{&lock};
    if (base) return base == result.base || Fail("image_change_rejected");
    const auto bias = reinterpret_cast<uintptr_t>(result.base);
    uintptr_t sites[kMaxResolvedDartSites]{};
    for (size_t i = 0; i < result.site_count; ++i)
        sites[i] = result.Find(specs[0]->sites[i].name) - bias;
    dart::Image image{};
    if (rejected == result.base || !dart::ParseImage(result.base, &image) ||
        !dart::DecodeTitleAliasLayout(image, sites, &layout)) {
        rejected = result.base;
        return Fail("layout_rejected");
    }
    base = result.base;
    hypertweak_title_field = layout.title;
    for (unsigned i = 0; i < 3; ++i)
        hypertweak_title_next[i] = bias + layout.sites[i] + 16;
    return true;
}

bool ApplyTitleAliasRule(void* handle) {
    if (pthread_mutex_trylock(&lock)) return false;
    MutexUnlock unlock{&lock};
    if (!TitleAliasRequested()) {
        Deactivate();
        __atomic_store_n(&reason, "disabled", __ATOMIC_RELEASE);
        return true;
    }
    DartResolution result{};
    if (!ResolveDartSites(handle, dart::kTitleAliasTarget, &result)) return Fail(result.reason);
    if (rejected == result.base) return Fail("layout_rejected");
    if (!base) return Fail("dart_preparation_pending");
    if (result.base != base) return Fail("image_change_rejected");
    if (!Install()) return false;
    __atomic_store_n(&reason, "installed", __ATOMIC_RELEASE);
    if (!__atomic_exchange_n(&hypertweak_title_active, 1u, __ATOMIC_ACQ_REL)) {
        LogInfo("title alias installed: model=0x%x title=0x%x app=0x%x+%u",
                layout.model, layout.title, layout.app_cid, layout.app_span);
        RequestDesktopGridReload();
        (void)TryNotifyDesktopGridPreparation();
    }
    return true;
}

extern "C" uintptr_t HyperTweakTitleAliasApply(uintptr_t controller, uintptr_t pool, uintptr_t heap,
                                              uintptr_t null_object, uintptr_t thread) {
    if (!TitleAliasRequested()) return 0;
    __atomic_fetch_add(&hypertweak_title_hits[0], 1u, __ATOMIC_RELAXED);
    const auto alias = title_alias::ReadAlias(layout, controller, pool, heap, null_object, thread);
    if (alias) __atomic_fetch_add(&hypertweak_title_hits[1], 1u, __ATOMIC_RELAXED);
    return alias;
}
}  // namespace hypertweak::native
