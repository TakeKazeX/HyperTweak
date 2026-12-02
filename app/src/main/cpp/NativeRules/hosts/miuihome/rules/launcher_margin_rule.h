// SPDX-License-Identifier: Apache-2.0
#pragma once

#include <stddef.h>
#include <stdint.h>

#include "dart_targets.h"

namespace hypertweak::native {

// Offsets in logical pixels: the workspace top (down is positive) and the
// hotseat bottom, the Dock with its search button (up is positive). Zero keeps
// the host layout. The host reads them when it next computes the grid.
void SetLauncherMargins(int top, int bottom);
// True while the request needs the hook that this Dart image does not have yet.
bool LauncherMarginNeedsPreparation(void* handle);
// Installs the padding shim once an offset is requested. Runs only on the
// preparation worker. The shim stays installed afterwards: with both offsets
// zero it reproduces the host values exactly.
void PrepareLauncherMarginRule(void* handle);
// True once for each offset change published to an installed shim: the host
// must recompute its grid to show it. Preparation worker only.
bool LauncherMarginTakeReload();
// The installed patch windows in the image at base, with their original bytes,
// for decoders that verify the whole enclosing body. Preparation worker only.
size_t LauncherMarginOwnedWindows(const void* base, dart::OwnedCodeWindow* out, size_t capacity);

}  // namespace hypertweak::native
