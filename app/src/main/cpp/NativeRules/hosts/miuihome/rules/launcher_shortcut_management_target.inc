// SPDX-License-Identifier: Apache-2.0
namespace {
// ShortcutManagementController._isAppHideable. Both region-specific metadata
// tests share one false exit. Their true edges lead to the prohibited-activity
// check, whose separate false exit must remain intact.
constexpr uint32_t kShortcutEligibility[] = {
    0x372000a1, 0xf85f83a1, 0x94000000, 0x36200120,
    0x14000004, 0xf85f83a1, 0x94000000, 0x362000a0,
    0x9100c2c0, 0xaa1d03ef, 0xa8c179fd, 0xd65f03c0,
    0xf85f83a1, 0x94000000, 0x6b16001f, 0x54000120,
    0xaa0003e1, 0xf85f03a2, 0x94000000, 0x372000a0,
    0x9100c2c0, 0xaa1d03ef, 0xa8c179fd, 0xd65f03c0,
    0x910082c0, 0xaa1d03ef, 0xa8c179fd, 0xd65f03c0,
};
constexpr uint32_t kShortcutEligibilityMask[] = {
    ~0u, ~0u, 0xfc000000, ~0u,
    ~0u, ~0u, 0xfc000000, ~0u,
    ~0u, ~0u, ~0u, ~0u,
    ~0u, 0xfc000000, ~0u, ~0u,
    ~0u, ~0u, 0xfc000000, ~0u,
    ~0u, ~0u, ~0u, ~0u,
    ~0u, ~0u, ~0u, ~0u,
};

// _hideApp updates the visible-state map, reads the notification preference
// from the list item, then optionally awaits closeHiddenAppNotifications.
// The false edge returns null via the normal async completion stub.
constexpr uint32_t kShortcutNotification[] = {
    0xaa0103f0, 0xaa0203e1, 0xaa1003e2, 0xd2800003,
    0x94000000, 0xf85e83a0, 0xb8400001, 0x8b1c8021,
    0x94000000, 0x372000e0, 0xf85d83a1, 0xd2800002,
    0x94000000, 0xaa0003e1, 0xf81f03a1, 0x94000000,
    0xaa1603e0, 0x14000000,
};
constexpr uint32_t kShortcutNotificationMask[] = {
    ~0u, ~0u, ~0u, ~0u,
    0xfc000000, ~0u, 0xffe00fff, ~0u,
    0xfc000000, ~0u, ~0u, ~0u,
    0xfc000000, ~0u, ~0u, 0xfc000000,
    ~0u, 0xfc000000,
};
static_assert(sizeof(kShortcutEligibility) == sizeof(kShortcutEligibilityMask));
static_assert(sizeof(kShortcutNotification) == sizeof(kShortcutNotificationMask));
const BytePattern kShortcutEligibilityPattern{
    reinterpret_cast<const uint8_t*>(kShortcutEligibility),
    reinterpret_cast<const uint8_t*>(kShortcutEligibilityMask), sizeof(kShortcutEligibility)};
const BytePattern kShortcutNotificationPattern{
    reinterpret_cast<const uint8_t*>(kShortcutNotification),
    reinterpret_cast<const uint8_t*>(kShortcutNotificationMask), sizeof(kShortcutNotification)};
const SiteSpec kShortcutManagementSites[] = {
    {"shortcut_eligibility", kShortcutEligibilityPattern, nullptr, true, kShortcutEligibilityPattern, 0u},
    {"shortcut_notifications", kShortcutNotificationPattern, nullptr, true, kShortcutNotificationPattern, 0u},
};
}  // namespace

const TargetSpec kLauncherShortcutManagementTarget{
    "launcher_shortcut_management", "libapp.so", kShortcutManagementSites, 2u};
