// SPDX-License-Identifier: Apache-2.0
#pragma once

namespace hypertweak::native {

void SetLauncherSmallWindowEnabled(bool enabled);
// True while the installed state differs from the request for this Dart image.
bool LauncherSmallWindowNeedsPreparation(void* handle);
// Installs the gates when requested and restores the stock words otherwise.
// Runs only on the preparation worker.
void PrepareLauncherSmallWindowRule(void* handle);

}  // namespace hypertweak::native
