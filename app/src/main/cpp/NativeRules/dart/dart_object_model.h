// SPDX-License-Identifier: Apache-2.0
//
// Dart AOT object-model decoding shared by every structural target.
//
// These are facts of the Dart VM's arm64 compressed-pointer code generation, not
// of any one host app: how an allocation stub encodes its class ID, and how a
// field displacement is encoded in a load or store. A target finder uses these
// instead of carrying its own copy, so a correction lands in one place.
//
// Only the decoding is shared. What counts as an acceptable field offset or class
// ID stays the caller's contract: a finder that needs a tagged-object field still
// checks that itself, because some contracts legitimately accept raw offsets.
//
// Header-only and free of Android dependencies, like dart_image.h, so the device
// payload, `dart_probe` and the host regression tests compile the same code.
#pragma once

#include "dart_image.h"

#include <stddef.h>
#include <stdint.h>

namespace hypertweak::native::dart {

// The instruction word at `offset`, or 0 (an invalid encoding no matcher accepts)
// when the range is not readable executable code.
inline uint32_t InsnAt(const Image& image, uintptr_t offset) {
    uint32_t word = 0u;
    return ReadInsn(image, offset, &word) ? word : 0u;
}

// Signed 9-bit displacement of `ldur/stur` (bits 12..20).
inline int32_t Imm9Signed(uint32_t word) {
    return static_cast<int32_t>(word << 11u) >> 23;
}
// The same nine bits, unsigned; callers comparing against encoded constants use this.
inline uint32_t Imm9Raw(uint32_t word) { return (word >> 12u) & 0x1ffu; }
// The displacement of a `ldur/stur` that addresses a field of a tagged heap
// object: positive, word aligned after removing the heap-object tag (offset & 3
// == 3) and past the header. False for a frame slot or an untagged access.
inline bool DecodeTaggedFieldOffset(uint32_t word, uint32_t* offset) {
    const int32_t value = Imm9Signed(word);
    if (value < 7 || (value & 3) != 3) return false;
    *offset = static_cast<uint32_t>(value);
    return true;
}
// 16-bit immediate of `movz/movk` (bits 5..20).
inline uint32_t MovWideImm16(uint32_t word) { return (word >> 5u) & 0xffffu; }

// A Dart allocation stub: `movz x2, #lo; movk x2, #hi, lsl #16; b <allocate>`.
// x2 carries the new object's header tags, whose class ID sits above bit 12.
// On success `cid` is non-zero and `branch_words` is the signed displacement of
// the trailing `b`, in instructions, relative to the third word.
inline bool DecodeAllocationStubWords(const uint32_t words[3], uint32_t* cid,
                                      int32_t* branch_words = nullptr) {
    if ((words[0] & 0xffe0001fu) != 0xd2800002u ||
            (words[1] & 0xffe0001fu) != 0xf2a00002u ||
            (words[2] & 0xfc000000u) != 0x14000000u) {
        return false;
    }
    const uint32_t tags = MovWideImm16(words[0]) | (MovWideImm16(words[1]) << 16u);
    *cid = tags >> 12u;
    if (branch_words != nullptr) {
        *branch_words = static_cast<int32_t>(words[2] << 6u) >> 6;
    }
    return *cid != 0u;
}

// The allocation stub at `stub`. `allocator` receives the allocate routine the
// stub branches to.
inline bool DecodeAllocationStubCid(const Image& image, uintptr_t stub, uint32_t* cid,
                                    uintptr_t* allocator = nullptr) {
    uint32_t words[3]{};
    int32_t branch = 0;
    if (!ReadInsns(image, stub, words, 3u) ||
            !DecodeAllocationStubWords(words, cid, &branch)) {
        return false;
    }
    if (allocator != nullptr) {
        *allocator = stub + 8u + static_cast<intptr_t>(branch) * 4;
    }
    return true;
}

// The class ID allocated by the `bl <stub>` at `call`.
inline bool DecodeAllocationCallCid(const Image& image, uintptr_t call, uint32_t* cid,
                                    uintptr_t* allocator = nullptr) {
    uint32_t word = 0u;
    uintptr_t stub = 0u;
    return ReadInsn(image, call, &word) && DecodeBlTarget(call, word, &stub) &&
           DecodeAllocationStubCid(image, stub, cid, allocator);
}

}  // namespace hypertweak::native::dart
