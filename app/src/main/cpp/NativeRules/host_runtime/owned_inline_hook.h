// SPDX-License-Identifier: Apache-2.0
//
// Ownership record for one 16-byte inline hook a rule installs in host code.
// The record keeps the stock bytes it replaced and the patch bytes it wrote, so a
// later apply can tell "still ours", "stock again (text was remapped)" and
// "someone else's patch" apart, and never forgets a site whose bytes it changed.
//
// These are primitives, not a policy: each rule keeps its own lock, image base,
// reason strings and multi-site ordering. Not thread-safe on their own.
#pragma once

#include "lsposed_hook_backend.h"

#include <stdint.h>
#include <string.h>

namespace hypertweak::native {

struct OwnedInlineHook {
    void* target = nullptr;
    uint8_t original[16]{};
    uint8_t patch[16]{};
};

// The recorded site still holds this module's patch.
inline bool InlineHookPatched(const OwnedInlineHook& hook) {
    return hook.target != nullptr && memcmp(hook.target, hook.patch, 16u) == 0;
}

// The recorded site holds either this module's patch or the stock bytes.
inline bool InlineHookOwnedOrOriginal(const OwnedInlineHook& hook) {
    return hook.target != nullptr && (memcmp(hook.target, hook.patch, 16u) == 0 ||
                                      memcmp(hook.target, hook.original, 16u) == 0);
}

// Installs `replacement` at `address`. The site is recorded when the backend
// succeeded or when it changed bytes despite failing, so a later rollback still
// owns it. True only for a successful install that returned a backup.
inline bool InstallOwnedInlineHook(OwnedInlineHook* hook, void* address, void* replacement) {
    uint8_t original[16];
    memcpy(original, address, 16u);
    void* backup = nullptr;
    const int status = InstallInlineHook(address, replacement, &backup);
    if (status == kHookSuccess || memcmp(original, address, 16u) != 0) {
        hook->target = address;
        memcpy(hook->original, original, 16u);
        memcpy(hook->patch, address, 16u);
    }
    return status == kHookSuccess && backup != nullptr;
}

// Removes a recorded hook through the backend. A failed removal keeps the record.
inline bool RemoveOwnedInlineHook(OwnedInlineHook* hook) {
    if (hook->target == nullptr) return true;
    if (RemoveInlineHook(hook->target) != kHookSuccess) return false;
    *hook = OwnedInlineHook{};
    return true;
}

enum class InlineHookCheck {
    kAbsent,        // nothing recorded (or a remapped record was forgotten): install
    kPatched,       // still ours at the same image/address: nothing to do
    kImageChanged,  // recorded for another image or address: reject
    kForeign,       // neither our patch nor the stock bytes: reject
    kUnhookFailed,  // stock bytes, but the backend kept its record: reject
};

// Revalidates the record against the site this apply resolved. A record whose
// bytes are stock again (remapped text) is dropped from the backend and from
// this record, so the caller reinstalls it.
inline InlineHookCheck RevalidateOwnedInlineHook(OwnedInlineHook* hook, void* address, bool same_image) {
    if (hook->target == nullptr) return InlineHookCheck::kAbsent;
    if (!same_image || hook->target != address) return InlineHookCheck::kImageChanged;
    if (memcmp(address, hook->patch, 16u) == 0) return InlineHookCheck::kPatched;
    if (memcmp(address, hook->original, 16u) != 0) return InlineHookCheck::kForeign;
    if (RemoveInlineHook(address) != kHookSuccess && memcmp(address, hook->original, 16u) != 0) {
        return InlineHookCheck::kUnhookFailed;
    }
    hook->target = nullptr;
    return InlineHookCheck::kAbsent;
}

}  // namespace hypertweak::native
