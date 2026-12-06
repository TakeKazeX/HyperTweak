// SPDX-License-Identifier: Apache-2.0
#pragma once
#include <stdint.h>
namespace hypertweak::native {
constexpr uint32_t kNativeRuleSettingsSchema = 16u;
constexpr uint32_t kNativePadDockOption = 1u << 22u;
constexpr uint32_t kLauncherSmallWindowOption = 1u << 23u;
constexpr uint32_t kLauncherShareAppOption = 1u << 24u;
constexpr uint32_t kWorkspaceLoopOption = 1u << 25u;
// Recents header mode (center, hide icon, hide title), three bits from 26 (schema 14).
constexpr uint32_t kRecentsHeaderOptionShift = 26u;
constexpr uint32_t kRecentsHeaderOptionMask = 7u << kRecentsHeaderOptionShift;
// Notification badges follow the app icon colour (bit 29, schema 15).
constexpr uint32_t kBadgeColorOption = 1u << 29u;
// Close the open folder when an app is launched from it (bit 30, schema 16).
constexpr uint32_t kFolderLaunchCloseOption = 1u << 30u;
struct NativeRuleSettingsRecord {
    uint32_t schema;
    uint32_t hidden;
    int32_t columns;
    // Contextual search, Android widgets, card haptics, stacked folder preview, widget stack, XiaoAI options,
    // icon percent, grid, icon theme, native Dock (bit 22, schema 10), small-window menu (bit 23, schema 11)
    // share-app menu (bit 24, schema 12), workspace loop scrolling (bit 25, schema 13) and the recents
    // header mode (bits 26-28, schema 14) and badge colours following the icon (bit 29, schema 15) and
    // closing the open folder on app launch (bit 30, schema 16).
    uint32_t options;
    uint32_t checksum;
};
static_assert(sizeof(NativeRuleSettingsRecord) == 20u);
// Native Dock glass geometry, packed as height | margin << 8 | bottom << 16 |
// radius << 24 in logical pixels. Bit 7 selects adaptive width. Bit 15 is legacy input only.
constexpr uint32_t kNativeDockGlassSchema = 1u;
constexpr uint32_t kNativeDockGlassAdaptive = 0x80u;
constexpr uint32_t kNativeDockGlassDefault = 95u | (5u << 8u) | (5u << 16u) | (24u << 24u);  // NativeDockGlassGeometry.DEFAULT
struct NativeDockGlassRecord {
    uint32_t schema;
    uint32_t geometry;
    uint32_t checksum;
};
static_assert(sizeof(NativeDockGlassRecord) == 12u);
constexpr uint32_t StoredNativeDockGlassHeight(uint32_t packed) {
    return (packed & 0x7fu) | ((packed >> 8u) & 0x80u);
}
constexpr uint32_t NativeDockGlassHeight(uint32_t packed) {
    const uint32_t height = StoredNativeDockGlassHeight(packed);
    return height > 127u ? 127u : height;
}
inline bool ValidNativeDockGlassGeometry(int64_t packed) {
    return packed >= 0 && packed <= 0x7f7fffff && (static_cast<uint32_t>(packed) & 0x80800000u) == 0u &&
           StoredNativeDockGlassHeight(static_cast<uint32_t>(packed)) <= 150u;
}
inline uint32_t NativeDockGlassChecksum(const NativeDockGlassRecord& record) {
    return 0x48544447u ^ record.schema ^ (record.geometry * 0x9e3779b9u);
}
inline bool RestoreNativeDockGlass(const NativeDockGlassRecord& record) {
    return record.schema == kNativeDockGlassSchema && ValidNativeDockGlassGeometry(record.geometry) &&
           record.checksum == NativeDockGlassChecksum(record);
}
// Launcher layout offsets in logical pixels (LauncherLayoutMargins): the workspace top
// offset in the low byte and the bottom area offset in the next, each a signed byte.
constexpr uint32_t kLauncherLayoutMarginsSchema = 1u;
constexpr int32_t kLauncherLayoutTopMin = -48, kLauncherLayoutTopMax = 120;
constexpr int32_t kLauncherLayoutBottomMin = -32, kLauncherLayoutBottomMax = 96;
struct LauncherLayoutMarginsRecord {
    uint32_t schema;
    uint32_t packed;
    uint32_t checksum;
};
static_assert(sizeof(LauncherLayoutMarginsRecord) == 12u);
inline int32_t LauncherLayoutTop(uint32_t packed) { return static_cast<int8_t>(packed & 0xffu); }
inline int32_t LauncherLayoutBottom(uint32_t packed) { return static_cast<int8_t>((packed >> 8u) & 0xffu); }
inline bool ValidLauncherLayoutMargins(int64_t packed) {
    if (packed < 0 || packed > 0xffff) return false;
    const auto value = static_cast<uint32_t>(packed);
    const int32_t top = LauncherLayoutTop(value), bottom = LauncherLayoutBottom(value);
    return top >= kLauncherLayoutTopMin && top <= kLauncherLayoutTopMax &&
           bottom >= kLauncherLayoutBottomMin && bottom <= kLauncherLayoutBottomMax;
}
inline uint32_t LauncherLayoutMarginsChecksum(const LauncherLayoutMarginsRecord& record) {
    return 0x48544c4du ^ record.schema ^ (record.packed * 0x9e3779b9u);
}
inline bool RestoreLauncherLayoutMargins(const LauncherLayoutMarginsRecord& record) {
    return record.schema == kLauncherLayoutMarginsSchema && ValidLauncherLayoutMargins(record.packed) &&
           record.checksum == LauncherLayoutMarginsChecksum(record);
}
inline uint32_t NativeRuleSettingsChecksum(const NativeRuleSettingsRecord& record) {
    return 0x48545231u ^ record.schema ^ (record.hidden << 8u) ^
           (static_cast<uint32_t>(record.columns) << 16u) ^ (record.schema < 7u ? record.options << 24u : record.options * 0x9e3779b9u);
}
// Validate the old format before migrating. Missing extension bits stay disabled.
inline bool RestoreNativeRuleSettings(NativeRuleSettingsRecord* record, bool* migrated) {
    *migrated = false;
    if (record->schema < 1u || record->schema > kNativeRuleSettingsSchema ||
        record->hidden > 1u || record->columns < 3 || record->columns > 5 ||
        (record->schema < 7u ? record->options > ((1u << record->schema) - 1u) :
         ((((record->options >> 6u)&255u) != 0u && (((record->options >> 6u)&255u) < 51u || ((record->options >> 6u)&255u) > 201u)) ||
          (record->schema == 7u ? record->options >> 14u :
           (record->schema == 8u ? (record->options >> 14u)>12u :
            (((record->options >> 14u)&15u)>12u || ((record->options >> 18u)&7u)>4u || (record->options >> (record->schema >= 16u ? 31u : record->schema >= 15u ? 30u : record->schema >= 14u ? 29u : record->schema >= 13u ? 26u : record->schema >= 12u ? 25u : record->schema >= 11u ? 24u : record->schema >= 10u ? 23u : 22u)) != 0u))))) ||
        record->checksum != NativeRuleSettingsChecksum(*record)) return false;
    // Bit 21 belonged to the removed automatic night refresh feature.
    if (record->schema != kNativeRuleSettingsSchema || (record->options & (1u << 21u))) {
        record->options &= ~(1u << 21u);
        record->schema = kNativeRuleSettingsSchema;
        record->checksum = NativeRuleSettingsChecksum(*record);
        *migrated = true;
    }
    return true;
}
}
