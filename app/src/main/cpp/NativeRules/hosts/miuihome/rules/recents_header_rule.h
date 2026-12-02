// SPDX-License-Identifier: Apache-2.0
#pragma once

#include <stdint.h>

namespace hypertweak::native {

// Request bits, as carried by native option bits 26..28.
constexpr uint32_t kRecentsHeaderCenter = 1u;
constexpr uint32_t kRecentsHeaderHideIcon = 2u;
constexpr uint32_t kRecentsHeaderHideTitle = 4u;
constexpr uint32_t kRecentsHeaderMask = 7u;

void SetRecentsHeaderMode(uint32_t mode);
uint32_t RecentsHeaderMode();
// True while the request still needs its targets scanned and decoded on the worker.
bool RecentsHeaderNeedsPreparation();
// Worker only: scans the targets and decodes the header contract for this image.
bool PrepareRecentsHeaderTargets(void* handle);
// Apply boundaries: consumes the prepared contract, installs both passive tail
// hooks once and publishes readiness. Clearing every bit only clears readiness.
bool ApplyRecentsHeaderRule(void* handle);
const char* RecentsHeaderRuleReason();
void ResetRecentsHeaderAfterFork();

}  // namespace hypertweak::native
