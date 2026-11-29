// SPDX-License-Identifier: Apache-2.0
#pragma once

namespace hypertweak::native {

void SetFolderLaunchCloseEnabled(bool enabled);
// True while the installed state differs from the request for this Dart image.
bool FolderLaunchCloseNeedsPreparation(void* handle);
// Opens the host's laptop-mode folder close for every launch when requested and
// restores the stock gate otherwise. Runs only on the preparation worker.
void PrepareFolderLaunchCloseRule(void* handle);

}  // namespace hypertweak::native
