// SPDX-License-Identifier: Apache-2.0
// The key-value settings record and its validation (native_settings.h), under ASan/UBSan.
#include "native_settings.h"
#include <assert.h>
#include <stdio.h>
using namespace hypertweak::native;
namespace {
int32_t applied[4]{};
bool ValidRange(int32_t value) { return value >= 3 && value <= 5; }
bool ValidPacked(int32_t value) { return value >= 0 && value <= 0xffff; }
constexpr NativeSettingSpec kSpecs[] = {
    {1, "flag", "x_flag", NativeSettingType::kBool, true, 0, nullptr, NativeInvalidSetting::kRejectSnapshot,
     [](int32_t v) { applied[0] = v; }},
    {2, "range", "x_range", NativeSettingType::kInt32, true, 3, ValidRange, NativeInvalidSetting::kRejectSnapshot,
     [](int32_t v) { applied[1] = v; }},
    {7, "optional", "x_optional", NativeSettingType::kBool, false, 0, nullptr, NativeInvalidSetting::kRejectSnapshot,
     [](int32_t v) { applied[2] = v; }},
    {9, "packed", "x_packed", NativeSettingType::kInt32, false, 0x0505, ValidPacked, NativeInvalidSetting::kUseDefault,
     [](int32_t v) { applied[3] = v; }},
};
constexpr size_t kCount = sizeof(kSpecs) / sizeof(kSpecs[0]);
static_assert(ValidNativeSettingSpecs(kSpecs, kCount));
constexpr NativeSettingSpec kDuplicate[] = {kSpecs[0], kSpecs[0]};
static_assert(!ValidNativeSettingSpecs(kDuplicate, 2));

NativeSettingValues Values(uint32_t present, int32_t a, int32_t b, int32_t c, int32_t d) {
    NativeSettingValues values{};
    values.value[0] = a; values.value[1] = b; values.value[2] = c; values.value[3] = d;
    values.present = present;
    return values;
}
NativeSettingsRecord Resign(NativeSettingsRecord record) {
    record.checksum = NativeSettingsRecordChecksum(record);
    return record;
}
}
int main() {
    assert(NativeSettingDefaultsValid(kSpecs, kCount));

    // Normalization: absent -> default; invalid -> reject or default by policy.
    auto values = Values(0x3u, 1, 4, 9, 9);
    assert(NormalizeNativeSettings(kSpecs, kCount, &values));
    assert(values.value[2] == 0 && values.value[3] == 0x0505);
    values = Values(0x3u, 1, 6, 0, 0);
    assert(!NormalizeNativeSettings(kSpecs, kCount, &values));
    values = Values(0x1u, 2, 0, 0, 0);
    assert(!NormalizeNativeSettings(kSpecs, kCount, &values));  // a bool is 0 or 1
    values = Values(0xbu, 1, 5, 0, 0x10000);
    assert(NormalizeNativeSettings(kSpecs, kCount, &values) && values.value[3] == 0x0505);

    // Round trip keeps exactly the present keys.
    const auto full = Values(0xfu, 1, 5, 1, 0x0102);
    NativeSettingValues decoded{};
    auto record = EncodeNativeSettings(kSpecs, kCount, full);
    assert(record.count == 4u);
    assert(DecodeNativeSettings(kSpecs, kCount, record, &decoded));
    assert(decoded.present == 0xfu && decoded.value[1] == 5 && decoded.value[3] == 0x0102);
    const auto partial = Values(0x9u, 1, 0, 0, 0x0203);
    record = EncodeNativeSettings(kSpecs, kCount, partial);
    assert(record.count == 2u);
    assert(DecodeNativeSettings(kSpecs, kCount, record, &decoded));
    assert(decoded.present == 0x9u && decoded.value[1] == 3 && decoded.value[3] == 0x0203);

    // Unknown ids (a newer payload) are ignored; known keys still restore.
    auto newer = EncodeNativeSettings(kSpecs, kCount, full);
    newer.entries[newer.count++] = {30u, 0u, 12345};
    assert(DecodeNativeSettings(kSpecs, kCount, Resign(newer), &decoded) && decoded.present == 0xfu);

    // Malformed records are rejected as a whole.
    const auto good = EncodeNativeSettings(kSpecs, kCount, full);
    auto bad = good; bad.checksum ^= 1u;
    assert(!DecodeNativeSettings(kSpecs, kCount, bad, &decoded));
    bad = good; bad.magic ^= 1u;
    assert(!DecodeNativeSettings(kSpecs, kCount, Resign(bad), &decoded));
    bad = good; bad.schema = kNativeSettingsRecordSchema + 1u;
    assert(!DecodeNativeSettings(kSpecs, kCount, Resign(bad), &decoded));
    bad = good; bad.count = kMaxNativeSettings + 1u;
    assert(!DecodeNativeSettings(kSpecs, kCount, Resign(bad), &decoded));
    bad = good; bad.entries[1].id = bad.entries[0].id;
    assert(!DecodeNativeSettings(kSpecs, kCount, Resign(bad), &decoded));
    bad = good; bad.entries[0].id = 0u;
    assert(!DecodeNativeSettings(kSpecs, kCount, Resign(bad), &decoded));
    bad = good; bad.entries[0].reserved = 1u;
    assert(!DecodeNativeSettings(kSpecs, kCount, Resign(bad), &decoded));
    bad = good; bad.entries[kMaxNativeSettings - 1u].value = 1;  // beyond count must be zero
    assert(!DecodeNativeSettings(kSpecs, kCount, Resign(bad), &decoded));
    bad = good; bad.entries[1].value = 6;  // invalid known value
    assert(!DecodeNativeSettings(kSpecs, kCount, Resign(bad), &decoded));
    bad = good; bad.entries[0].value = 2;  // a bool is 0 or 1
    assert(!DecodeNativeSettings(kSpecs, kCount, Resign(bad), &decoded));
    puts("PASS: settings normalization policies, present-only round trip, newer-id tolerance and malformed-record rejection");
}
