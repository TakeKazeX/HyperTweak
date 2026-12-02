// SPDX-License-Identifier: Apache-2.0
//
// The loaded Dart AOT image as the host payload validated it. Rules and rule
// support use these instead of their own ELF scanner, so they cannot disagree with
// the host about what a valid snapshot is. Each host defines them (the launcher's
// in hosts/miuihome/runtime/dart_mapped_image.cpp).
#pragma once

#include <stddef.h>
#include <stdint.h>

// Image base and snapshot build ID for the host's Dart AOT handle. False when the
// handle is not a mapped Dart snapshot.
bool HostResolveDartImage(void* dart_handle, uint8_t** base_out,
                          const uint8_t** build_id_out);
// True when [offset, offset+size) lies in one mapped segment with every flag.
bool HostDartRangeHasFlags(const uint8_t* base, uintptr_t offset,
                           size_t size, uint32_t required_flags);
// The Dart handle last observed by the host's library-load callback.
void* HostCurrentDartHandle();
