// SPDX-License-Identifier: Apache-2.0
//
// The loaded Dart AOT image as the upstream payload validated it. Rules and rule
// support use these instead of their own ELF scanner, so they cannot disagree with
// the framework about what a valid snapshot is. The names keep the upstream ABI.
#pragma once

#include <stddef.h>
#include <stdint.h>

// Image base and snapshot build ID for the `libapp.so` handle. False when the
// handle is not a mapped Dart snapshot. Defined in dart_mapped_image.cpp.
bool MiuiHomeHyosResolveDartImage(void* dart_handle, uint8_t** base_out,
                                  const uint8_t** build_id_out);
// True when [offset, offset+size) lies in one mapped segment with every flag.
bool MiuiHomeHyosDartRangeHasFlags(const uint8_t* base, uintptr_t offset,
                                   size_t size, uint32_t required_flags);
// The Dart handle last observed by the upstream library-load callback.
void* MiuiHomeHyosCurrentDartHandle();
