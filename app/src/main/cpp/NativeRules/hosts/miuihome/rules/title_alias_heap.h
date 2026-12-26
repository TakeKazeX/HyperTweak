// SPDX-License-Identifier: Apache-2.0
#pragma once
#include "title_alias_rule.h"
#include "dart_heap.h"

namespace hypertweak::native::title_alias {
using dart::TitleAliasLayout;

inline uint64_t Word(uintptr_t address) {
    uint64_t word;
    memcpy(&word, reinterpret_cast<void*>(address), sizeof(word));
    return word;
}

// Copy only an ASCII component key. No Dart reference outlives this invocation.
template <size_t N>
bool Key(const TitleAliasLayout& l, uintptr_t value, uintptr_t null_object, char (&out)[N]) {
    if (value == null_object || !(value & 1)) return false;
    const uint32_t cid = dart_heap::ObjectCid(value);
    const bool wide = cid == l.tags[1] >> 12;
    if (!wide && cid != l.tags[0] >> 12) return false;
    const uint32_t units = dart_heap::LoadCompressed(value, 7);
    if (!units || (units & 1) || units / 2 >= N) return false;
    const auto* bytes = reinterpret_cast<const uint8_t*>(value + 15);
    for (size_t i = 0; i < units / 2; ++i) {
        const uint8_t ch = bytes[wide ? i * 2 : i];
        if (!ch || ch > 127 || (wide && bytes[i * 2 + 1])) return false;
        out[i] = static_cast<char>(ch);
    }
    out[units / 2] = 0;
    return true;
}

// Mirror the verified fast path on the Dart mutator. Never call a slow allocator
// from a native frame (it could safepoint with Dart registers spilled on SP).
// The fresh string is returned to the original Dart load and rooted by its spill.
inline uintptr_t NewString(const TitleAliasLayout& l, uintptr_t thread, const char16_t* data, size_t size) {
    bool wide = false;
    for (size_t i = 0; i < size; ++i) wide |= data[i] > 255;
    const size_t bytes = (31 + (size << wide)) & ~size_t{15};
    const uintptr_t top = Word(thread + l.top), end = Word(thread + l.end);
    if (top >= end || end - top <= bytes) return 0;
    const uintptr_t next = top + bytes;
    const uint64_t header[] = {l.tags[wide] | (bytes << 4), size << 1};
    auto* object = reinterpret_cast<uint8_t*>(top);
    memset(object + bytes - 16, 0, 16);
    memcpy(object, header, sizeof(header));
    if (wide) memcpy(object + 16, data, size * 2);
    else for (size_t i = 0; i < size; ++i) object[16 + i] = static_cast<uint8_t>(data[i]);
    __atomic_store_n(reinterpret_cast<uintptr_t*>(thread + l.top), next, __ATOMIC_RELEASE);
    return top + 1;
}

inline uintptr_t ReadAlias(const TitleAliasLayout& l, uintptr_t controller, uintptr_t pool,
                           uintptr_t heap, uintptr_t null_object, uintptr_t thread) {
    using namespace dart_heap;
    const auto field = [heap](uintptr_t object, uint32_t offset) {
        return Decompress(LoadCompressed(object, offset), heap);
    };
    const auto absent = [null_object](uintptr_t ref) { return !(ref & 1) || ref == null_object; };
    const auto model = field(controller, l.model);
    if (absent(model) || ObjectCid(model) - l.app_cid > l.app_span ||
        Word(model + l.item_type) != 0 || Word(model + l.user) != 0 || Word(model + l.container) == UINT64_MAX ||
        (LoadCompressed(model, l.component_flag) & 0x10)) return 0;
    const auto intent = field(model, l.intent);
    if (absent(intent) || intent == Word(pool + l.sentinel_pool)) return 0;
    const auto component = field(intent, l.component);
    if (absent(component)) return 0;
    char package[256], activity[512];
    if (!Key(l, field(component, l.package), null_object, package) ||
        !Key(l, field(component, l.activity), null_object, activity)) return 0;
    char16_t alias[64];
    const size_t length = LookupTitleAlias(package, activity, alias, 64);
    return length ? NewString(l, thread, alias, length) : 0;
}
}  // namespace hypertweak::native::title_alias
