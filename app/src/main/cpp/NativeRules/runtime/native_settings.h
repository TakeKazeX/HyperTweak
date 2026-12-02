// SPDX-License-Identifier: Apache-2.0
//
// Host settings as a table of keys instead of fixed record fields.
//
// A host declares each setting once (NativeSettingSpec): its permanent id, the
// carrier extra it arrives in, its type, default and validity, and the call that
// hands it to a rule. The runtime receives, compares, persists and applies values
// by walking that table, so it names no setting.
//
// Ids are permanent. A retired id is never reused, because a persisted record
// from an older payload may still carry it. Table position is free to change;
// only the id identifies a value on disk.
#pragma once

#include <stddef.h>
#include <stdint.h>
#include <string.h>

namespace hypertweak::native {

enum class NativeSettingType : uint8_t { kBool, kInt32 };

// What a present but out-of-range value does to the snapshot carrying it.
enum class NativeInvalidSetting : uint8_t {
    kRejectSnapshot,  // the whole snapshot is refused
    kUseDefault,      // this one key falls back to its default
};

struct NativeSettingSpec {
    uint16_t id;          // permanent; never reused once retired
    const char* name;     // for logs
    const char* extra;    // carrier extra name; part of the SystemUI wire format
    NativeSettingType type;
    bool required;        // a carrier without it is rejected
    int32_t default_value;
    bool (*valid)(int32_t value);  // null: any value of the type
    NativeInvalidSetting invalid;
    void (*apply)(int32_t value);
};

constexpr size_t kMaxNativeSettings = 32u;

// Values in host-table order. `present` has one bit per table position: a value
// that was actually delivered or restored, as opposed to filled with a default.
struct NativeSettingValues {
    int32_t value[kMaxNativeSettings]{};
    uint32_t present = 0u;
};

constexpr bool ValidNativeSettingValue(const NativeSettingSpec& spec, int32_t value) {
    if (spec.type == NativeSettingType::kBool && value != 0 && value != 1) return false;
    return spec.valid == nullptr || spec.valid(value);
}

// Fills absent values with defaults and applies each key's invalid-value policy.
// False when a present value must reject the whole snapshot.
inline bool NormalizeNativeSettings(const NativeSettingSpec* specs, size_t count,
                                    NativeSettingValues* values) {
    for (size_t index = 0u; index < count; ++index) {
        const auto& spec = specs[index];
        const bool present = (values->present >> index) & 1u;
        if (present && ValidNativeSettingValue(spec, values->value[index])) continue;
        if (present && spec.invalid == NativeInvalidSetting::kRejectSnapshot) return false;
        values->value[index] = spec.default_value;
    }
    return true;
}

constexpr bool ValidNativeSettingSpecs(const NativeSettingSpec* specs, size_t count) {
    if (count > kMaxNativeSettings) return false;
    for (size_t index = 0u; index < count; ++index) {
        const auto& spec = specs[index];
        // Default validity calls the validators, which need not be constexpr;
        // NativeSettingDefaultsValid checks it at run time (host tests).
        if (spec.id == 0u || spec.apply == nullptr || spec.extra == nullptr || spec.name == nullptr) return false;
        for (size_t other = 0u; other < index; ++other) {
            if (specs[other].id == spec.id) return false;
        }
    }
    return true;
}

inline bool NativeSettingDefaultsValid(const NativeSettingSpec* specs, size_t count) {
    for (size_t index = 0u; index < count; ++index) {
        if (!ValidNativeSettingValue(specs[index], specs[index].default_value)) return false;
    }
    return true;
}

// Persisted form: entries keyed by id, fixed size so the store's exact-size read
// applies. Unused entries are zero.
constexpr uint32_t kNativeSettingsRecordMagic = 0x4b535448u;  // "HTSK"
constexpr uint32_t kNativeSettingsRecordSchema = 1u;
struct NativeSettingsRecordEntry {
    uint16_t id;
    uint16_t reserved;
    int32_t value;
};
struct NativeSettingsRecord {
    uint32_t magic;
    uint32_t schema;
    uint32_t count;
    NativeSettingsRecordEntry entries[kMaxNativeSettings];
    uint32_t checksum;
};
static_assert(sizeof(NativeSettingsRecord) == 12u + 8u * kMaxNativeSettings + 4u);

inline uint32_t NativeSettingsRecordChecksum(const NativeSettingsRecord& record) {
    uint32_t hash = 0x811c9dc5u;
    const auto* bytes = reinterpret_cast<const uint8_t*>(&record);
    for (size_t index = 0u; index < offsetof(NativeSettingsRecord, checksum); ++index) {
        hash = (hash ^ bytes[index]) * 0x01000193u;
    }
    return hash;
}

inline NativeSettingsRecord EncodeNativeSettings(const NativeSettingSpec* specs, size_t count,
                                                 const NativeSettingValues& values) {
    NativeSettingsRecord record{};
    record.magic = kNativeSettingsRecordMagic;
    record.schema = kNativeSettingsRecordSchema;
    // Only present values: a key that was never delivered or restored stays
    // absent on disk, so restoring never applies a default it did not have.
    uint32_t used = 0u;
    for (size_t index = 0u; index < count && index < kMaxNativeSettings; ++index) {
        if (((values.present >> index) & 1u) == 0u) continue;
        record.entries[used++] = {specs[index].id, 0u, values.value[index]};
    }
    record.count = used;
    record.checksum = NativeSettingsRecordChecksum(record);
    return record;
}

// Keys in the record come back present; a key it lacks (never delivered, or
// added after it was written) takes its default and stays absent, so it is not
// applied on restore. Ids the table does not know are ignored, for records
// written by a newer payload. Anything malformed, a duplicate id or an invalid
// value of a known key rejects the record.
inline bool DecodeNativeSettings(const NativeSettingSpec* specs, size_t count,
                                 const NativeSettingsRecord& record, NativeSettingValues* out) {
    if (record.magic != kNativeSettingsRecordMagic || record.schema != kNativeSettingsRecordSchema ||
            record.count > kMaxNativeSettings || count > kMaxNativeSettings ||
            record.checksum != NativeSettingsRecordChecksum(record)) return false;
    NativeSettingValues values{};
    uint32_t seen = 0u;
    for (uint32_t entry = 0u; entry < kMaxNativeSettings; ++entry) {
        const auto& item = record.entries[entry];
        if (entry >= record.count) {
            if (item.id != 0u || item.reserved != 0u || item.value != 0) return false;
            continue;
        }
        if (item.id == 0u || item.reserved != 0u) return false;
        for (uint32_t other = 0u; other < entry; ++other) {
            if (record.entries[other].id == item.id) return false;
        }
        for (size_t index = 0u; index < count; ++index) {
            if (specs[index].id != item.id) continue;
            if (!ValidNativeSettingValue(specs[index], item.value)) return false;
            values.value[index] = item.value;
            seen |= 1u << index;
        }
    }
    for (size_t index = 0u; index < count; ++index) {
        if (((seen >> index) & 1u) == 0u) values.value[index] = specs[index].default_value;
    }
    values.present = seen;
    *out = values;
    return true;
}

}  // namespace hypertweak::native
