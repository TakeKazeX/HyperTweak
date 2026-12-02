// SPDX-License-Identifier: Apache-2.0
#pragma once
#include <stdint.h>
#include "native_settings.h"
namespace hypertweak::native {
const char* NativeRuleRuntimeSource();
void* NativeRuleCurrentDartHandle();
void ObserveNativeRuleDartLibrary(void* handle);
// Values in host-settings order with `present` bits; absent keys take defaults.
bool ReceiveNativeRuleSettings(const NativeSettingValues& values, int64_t revision);
void ApplyPreparedNativeRules();
void UpdateNativeRuleSettings(bool hidden, int32_t columns, bool contextual_search, bool assistant_widgets = false, bool recents_haptic = false, bool folder_stack = false, bool widget_stack = false, bool xiaoai_options = false, int32_t icon_percent = -1, int32_t desktop_grid = 0, int32_t icon_theme_mode = 0);
void RequestNativeRulePreparation();
bool TryNotifyDesktopGridPreparation();
void MarkNativeRuntimeInitialized();
void ResetNativeRuleRuntimeAfterFork();
void PrepareNativeRulesForFork();
void ResumeNativeRulesAfterFork();
}
