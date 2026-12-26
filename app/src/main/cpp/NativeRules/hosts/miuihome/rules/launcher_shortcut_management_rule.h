// SPDX-License-Identifier: Apache-2.0
#pragma once

namespace hypertweak::native {
void SetLauncherShortcutManagementEnabled(bool enabled);
bool LauncherShortcutManagementNeedsPreparation(void* handle);
void PrepareLauncherShortcutManagementRule(void* handle);
}  // namespace hypertweak::native
