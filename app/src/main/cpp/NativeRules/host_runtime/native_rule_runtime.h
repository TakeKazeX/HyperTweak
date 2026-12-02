// SPDX-License-Identifier: Apache-2.0
#pragma once
#include <stdint.h>
#include "native_settings.h"
namespace hypertweak::native {
void* NativeRuleCurrentDartHandle();
void ObserveNativeRuleDartLibrary(void* handle);
// Values in host-settings order with `present` bits; absent keys take defaults.
bool ReceiveNativeRuleSettings(const NativeSettingValues& values, int64_t revision);
void ApplyPreparedNativeRules();
void RequestNativeRulePreparation();
bool TryNotifyDesktopGridPreparation();
void MarkNativeRuntimeInitialized();
void ResetNativeRuleRuntimeAfterFork();
void PrepareNativeRulesForFork();
void ResumeNativeRulesAfterFork();
}
