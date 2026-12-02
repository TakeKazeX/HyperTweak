// SPDX-License-Identifier: Apache-2.0
#pragma once
#include <stddef.h>

namespace hypertweak::native {
// The host app's own DE files (/data/user_de/<user>/<package>/hypertweak-native),
// never the module's inaccessible Android/media path. The host payload names its
// package through HyperTweakNativeStorePackage(); without one nothing is read or
// written.
bool ReadNativeRecord(const char* name, void* data, size_t size);
bool WriteNativeRecord(const char* name, const void* data, size_t size);
void DeleteNativeRecord(const char* name);
}
