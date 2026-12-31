// SPDX-License-Identifier: Apache-2.0
#pragma once

#include "dart_runtime_resolver.h"

namespace miui_home_dart_profile {

// Fills the blur_* fields that upstream's ResolveReturnHomePreviewSite leaves zero on
// launchers whose LauncherBlurGetxController.setTo takes only (mode, params). `site` must
// already be resolved; it is untouched on failure, and the preview then opens without the
// frame-0 blur.
bool ResolveTwoArgumentBlurSetTo(const uint8_t* base, ReturnHomePreviewSite* site);

}  // namespace miui_home_dart_profile
