// SPDX-License-Identifier: Apache-2.0
// Every branch of the shared owned-inline-hook primitives, against a scripted backend.
#include "owned_inline_hook.h"

#include <assert.h>
#include <stdio.h>
#include <string.h>

using namespace hypertweak::native;

namespace {
enum class Install { kOk, kOkNoBackup, kFailUnchanged, kFailChanged };
Install g_install = Install::kOk;
bool g_remove_ok = true;
bool g_remove_restores = true;
bool g_remove_scribbles = false;
int g_installs = 0, g_removes = 0;
uint8_t g_stock[16];

void Patch(void* target) { memset(target, 0xa5, 16); }
}  // namespace

int InstallInlineHook(void* target, void*, void** original) {
    ++g_installs;
    *original = nullptr;
    switch (g_install) {
        case Install::kOk: Patch(target); *original = target; return kHookSuccess;
        case Install::kOkNoBackup: Patch(target); return kHookSuccess;
        case Install::kFailUnchanged: return kHookFailed;
        case Install::kFailChanged: Patch(target); return kHookFailed;
    }
    return kHookFailed;
}

int RemoveInlineHook(void* target) {
    ++g_removes;
    if (g_remove_restores) memcpy(target, g_stock, 16);
    if (g_remove_scribbles) memset(target, 0x33, 16);
    return g_remove_ok ? kHookSuccess : kHookFailed;
}

namespace {
void Reset(uint8_t* site) {
    for (int i = 0; i < 16; ++i) g_stock[i] = static_cast<uint8_t>(0x10 + i);
    memcpy(site, g_stock, 16);
    g_install = Install::kOk; g_remove_ok = true; g_remove_restores = true; g_remove_scribbles = false;
    g_installs = g_removes = 0;
}
void* Replacement() { return reinterpret_cast<void*>(&Reset); }
}  // namespace

int main() {
    uint8_t site[16], other[16];
    memset(other, 0, sizeof(other));

    // Fresh install records stock and patch bytes; revalidation then sees it as ours.
    Reset(site);
    OwnedInlineHook hook{};
    assert(RevalidateOwnedInlineHook(&hook, site, true) == InlineHookCheck::kAbsent);
    assert(InstallOwnedInlineHook(&hook, site, Replacement()));
    assert(hook.target == site && memcmp(hook.original, g_stock, 16) == 0 && memcmp(hook.patch, site, 16) == 0);
    assert(InlineHookPatched(hook) && InlineHookOwnedOrOriginal(hook));
    assert(RevalidateOwnedInlineHook(&hook, site, true) == InlineHookCheck::kPatched);

    // Another image or address is rejected without touching the backend.
    assert(RevalidateOwnedInlineHook(&hook, site, false) == InlineHookCheck::kImageChanged);
    assert(RevalidateOwnedInlineHook(&hook, other, true) == InlineHookCheck::kImageChanged);
    assert(g_removes == 0);

    // Foreign bytes are neither ours nor stock.
    memset(site, 0x77, 16);
    assert(!InlineHookOwnedOrOriginal(hook));
    assert(RevalidateOwnedInlineHook(&hook, site, true) == InlineHookCheck::kForeign);

    // Stock bytes again (remapped text): the record is dropped for reinstall.
    memcpy(site, g_stock, 16);
    assert(InlineHookOwnedOrOriginal(hook) && !InlineHookPatched(hook));
    assert(RevalidateOwnedInlineHook(&hook, site, true) == InlineHookCheck::kAbsent);
    assert(hook.target == nullptr && g_removes == 1);

    // Stock bytes but the backend refuses: still accepted, because the bytes are stock.
    Reset(site);
    hook = OwnedInlineHook{};
    assert(InstallOwnedInlineHook(&hook, site, Replacement()));
    memcpy(site, g_stock, 16);
    g_remove_ok = false;
    assert(RevalidateOwnedInlineHook(&hook, site, true) == InlineHookCheck::kAbsent);

    // Backend refuses and leaves non-stock bytes behind: reported, record kept.
    Reset(site);
    hook = OwnedInlineHook{};
    assert(InstallOwnedInlineHook(&hook, site, Replacement()));
    memcpy(site, g_stock, 16);
    g_remove_ok = false; g_remove_restores = false; g_remove_scribbles = true;
    assert(RevalidateOwnedInlineHook(&hook, site, true) == InlineHookCheck::kUnhookFailed);
    assert(hook.target == site);
    g_remove_scribbles = false;

    // A failed install that left the bytes untouched records nothing.
    Reset(site);
    hook = OwnedInlineHook{};
    g_install = Install::kFailUnchanged;
    assert(!InstallOwnedInlineHook(&hook, site, Replacement()));
    assert(hook.target == nullptr);

    // A failed install that changed bytes is recorded so rollback still owns it.
    Reset(site);
    hook = OwnedInlineHook{};
    g_install = Install::kFailChanged;
    assert(!InstallOwnedInlineHook(&hook, site, Replacement()));
    assert(hook.target == site && memcmp(hook.original, g_stock, 16) == 0);
    assert(RemoveOwnedInlineHook(&hook) && hook.target == nullptr && memcmp(site, g_stock, 16) == 0);

    // Success without a backup is a failure, and stays recorded for rollback.
    Reset(site);
    hook = OwnedInlineHook{};
    g_install = Install::kOkNoBackup;
    assert(!InstallOwnedInlineHook(&hook, site, Replacement()));
    assert(hook.target == site);

    // Rollback failure keeps the record (reported as rollback_failed by callers).
    g_remove_ok = false;
    assert(!RemoveOwnedInlineHook(&hook) && hook.target == site);
    g_remove_ok = true;
    assert(RemoveOwnedInlineHook(&hook) && hook.target == nullptr);

    // Removing nothing is a no-op success.
    const int before = g_removes;
    assert(RemoveOwnedInlineHook(&hook) && g_removes == before);

    puts("PASS: owned inline hook install/record/rollback/revalidate branches");
    return 0;
}
