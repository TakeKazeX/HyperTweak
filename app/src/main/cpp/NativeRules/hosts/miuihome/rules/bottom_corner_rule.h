// SPDX-License-Identifier: Apache-2.0
#pragma once
#include <stdint.h>

namespace hypertweak::native {
bool ValidBottomCornerActions(int32_t packed);
void SetBottomCornerActions(int32_t packed);
bool BottomCornerActionsRequested();
bool ApplyBottomCornerActions(void* handle);
const char* BottomCornerActionsReason();
void ResetBottomCornerActionsAfterFork();
}
