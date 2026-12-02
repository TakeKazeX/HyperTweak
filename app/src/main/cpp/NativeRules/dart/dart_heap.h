// SPDX-License-Identifier: Apache-2.0
//
// Live Dart heap reads for rule callbacks, on arm64 with compressed pointers.
//
// A field holds 32 bits: a tagged heap reference (low bit set) relative to the
// isolate heap base, or a Smi. The base is the upper half of x28 (passed in as
// `heap`). An object's class ID is bits 12..31 of its header word.
//
// These are the primitives only. Whether a Smi in a given field means "absent",
// a value to keep, or a contract violation is the calling rule's decision, so
// each rule keeps its own small `Field()` wrapper on top of these.
//
// The caller must already know `tagged` is a live heap object; nothing here
// validates addresses.
#pragma once

#include <stddef.h>
#include <stdint.h>
#include <string.h>

namespace hypertweak::native::dart_heap {

inline uint32_t LoadCompressed(uintptr_t object, size_t offset) {
    uint32_t value = 0u;
    memcpy(&value, reinterpret_cast<const void*>(object + offset), sizeof(value));
    return value;
}

inline bool IsHeapReference(uint32_t compressed) { return (compressed & 1u) != 0u; }

// A compressed reference widened to a full tagged pointer.
inline uintptr_t Decompress(uint32_t compressed, uintptr_t heap) {
    return (heap << 32u) + compressed;
}

// A compressed field widened the way the VM does it: references get the heap
// base, Smis are sign-extended.
inline uintptr_t DecompressAny(uint32_t compressed, uintptr_t heap) {
    return IsHeapReference(compressed)
            ? Decompress(compressed, heap)
            : static_cast<uintptr_t>(static_cast<int64_t>(static_cast<int32_t>(compressed)));
}

inline uint32_t ObjectCid(uintptr_t tagged) {
    uint32_t header = 0u;
    memcpy(&header, reinterpret_cast<const void*>(tagged - 1u), sizeof(header));
    return header >> 12u;
}

}  // namespace hypertweak::native::dart_heap
