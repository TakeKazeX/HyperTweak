// SPDX-License-Identifier: Apache-2.0
#pragma once

#include <stddef.h>
#include <stdint.h>

namespace hypertweak::native {

void SetBadgeColorEnabled(bool enabled);
bool BadgeColorRequested();
// True while the request still needs its targets scanned and decoded on the worker.
bool BadgeColorNeedsPreparation();
// Worker only: scans the targets and decodes the badge contract for this image.
bool PrepareBadgeColorTargets(void* handle);
// Apply boundaries: consumes the prepared contract and installs the passive
// Color.withAlpha tail hook once. Disabling only clears the request; the shim
// then leaves every colour untouched.
bool ApplyBadgeColorRule(void* handle);
const char* BadgeColorRuleReason();
void ResetBadgeColorAfterFork();
// Replaces the package colour table (`fnv1a32(package) << 32 | opaque argb`, keys strictly
// ascending). Rejects a malformed table whole and keeps the previous one.
bool SetBadgeColorTable(const uint64_t* entries, size_t count);
uint32_t BadgeColorTableSize();

}  // namespace hypertweak::native
