// SPDX-License-Identifier: Apache-2.0
namespace {
// Boolean branch over the phone rejection, its async false return, and the
// receiving shortcut-model dispatch. Pool slots and calls may be relocated.
constexpr uint32_t kPhoneGate[] = {
    0x37200260u, 0xf9403f40u, 0xf952dc00u, 0xf9402370u, 0x6b10001fu,
    0x54000061u, 0xf9403362u, 0x94000000u, 0x91400361u, 0xf9400021u,
    0xaa1603e2u, 0xf81c83a0u, 0x94000000u, 0xf85c83a1u, 0xaa0003e2u,
    0xf9403b64u, 0x94000000u, 0x9100c2c0u, 0x14000000u,
    0xf85e83a1u, 0xf85ff020u, 0xd34c7c00u, 0xd100001eu, 0xf87e7abeu, 0xd63f03c0u,
};
constexpr uint32_t kPhoneGateMask[] = {
    0xffffffffu, 0xffffffffu, 0xffc003ffu, 0xffffffffu, 0xffffffffu,
    0xffffffffu, 0xffffffffu, 0xfc000000u, 0xffc003ffu, 0xffc003ffu,
    0xffffffffu, 0xffffffffu, 0xfc000000u, 0xffffffffu, 0xffffffffu,
    0xffffffffu, 0xfc000000u, 0xffffffffu, 0xfc000000u,
    0xffffffffu, 0xffffffffu, 0xffffffffu, 0xffc003ffu, 0xffffffffu, 0xffffffffu,
};
static_assert(sizeof(kPhoneGate) == sizeof(kPhoneGateMask));
const BytePattern kPhoneGatePattern{
    reinterpret_cast<const uint8_t*>(kPhoneGate),
    reinterpret_cast<const uint8_t*>(kPhoneGateMask), sizeof(kPhoneGate)};
// The second shape reads the reactive desktop-mode flag, rejects, then
// resumes at the component read. Keep the PairShortcut check before it.
constexpr uint32_t kLaptopGate[] = {
    0xf85d83a1u, 0x94000000u, 0x37200260u, 0xf9403f40u, 0xf9400000u,
    0xf9402370u, 0x6b10001fu, 0x54000061u, 0xf9403362u, 0x94000000u,
    0x91400361u, 0xf9400021u, 0xaa1603e2u, 0xf81e83a0u, 0x94000000u,
    0xf85e83a1u, 0xaa0003e2u, 0xf9403b64u, 0x94000000u, 0x9100c2c0u,
    0x14000000u, 0xf85e03a3u, 0xb8417060u, 0x8b1c8000u,
};
constexpr uint32_t kLaptopGateMask[] = {
    0xffffffffu, 0xfc000000u, 0xffffffffu, 0xffffffffu, 0xffc003ffu,
    0xffffffffu, 0xffffffffu, 0xffffffffu, 0xffffffffu, 0xfc000000u,
    0xffc003ffu, 0xffc003ffu, 0xffffffffu, 0xffffffffu, 0xfc000000u,
    0xffffffffu, 0xffffffffu, 0xffffffffu, 0xfc000000u, 0xffffffffu,
    0xfc000000u, 0xffffffffu, 0xffffffffu, 0xffffffffu,
};
static_assert(sizeof(kLaptopGate) == sizeof(kLaptopGateMask));
const BytePattern kLaptopGatePattern{
    reinterpret_cast<const uint8_t*>(kLaptopGate),
    reinterpret_cast<const uint8_t*>(kLaptopGateMask), sizeof(kLaptopGate)};
// The recommendation branch and the system-package set-lookup helper.
constexpr uint32_t kSuggestion[] = {
    0xf85f03a1u, 0xf85e83a2u, 0x94000000u, 0xaa0003e1u, 0xf81d83a1u,
    0x94000000u, 0x910082d0u, 0x6b10001fu, 0x54000260u, 0xf9403f40u,
    0xf9400000u, 0xf9400370u, 0x6b10001fu, 0x54000061u, 0xf9400362u,
    0x94000000u, 0xf85c83a2u, 0x91400361u, 0xf944ec21u, 0xf81d83a0u,
    0x94000000u, 0xf85d83a1u, 0xaa0003e2u, 0xf9400364u, 0x94000000u,
    0x9100c2c0u, 0x14000000u, 0xf85f03a1u, 0xf85e83a2u, 0x94000000u,
    0x36200060u, 0x9100c2c0u, 0x14000000u, 0xf9403f40u, 0xf9400000u,
    0x372000a0u, 0xf9403f40u,
};
constexpr uint32_t kSuggestionMask[] = {
    0xffffffffu, 0xffffffffu, 0xfc000000u, 0xffffffffu, 0xffffffffu,
    0xfc000000u, 0xffffffffu, 0xffffffffu, 0xffffffffu, 0xffffffffu,
    0xffc003ffu, 0xffc003ffu, 0xffffffffu, 0xffffffffu, 0xffc003ffu,
    0xfc000000u, 0xffffffffu, 0xffc003ffu, 0xffffffffu, 0xffffffffu,
    0xfc000000u, 0xffffffffu, 0xffffffffu, 0xffc003ffu, 0xfc000000u,
    0xffffffffu, 0xfc000000u, 0xffffffffu, 0xffffffffu, 0xfc000000u,
    0xffffffffu, 0xffffffffu, 0xfc000000u, 0xffffffffu, 0xffc003ffu,
    0xffffffffu, 0xffffffffu,
};
static_assert(sizeof(kSuggestion) == sizeof(kSuggestionMask));
const BytePattern kSuggestionPattern{
    reinterpret_cast<const uint8_t*>(kSuggestion),
    reinterpret_cast<const uint8_t*>(kSuggestionMask), sizeof(kSuggestion)};
constexpr uint32_t kBlacklist[] = {
    0xa9bf79fdu, 0xaa0f03fdu, 0xd10041efu, 0xf81f83a2u, 0xd2800021u,
    0x94000000u, 0xf85f83a2u, 0xf81f03a0u, 0xb800f002u, 0x91400361u,
    0xf9454821u, 0x94000000u, 0x372002a0u, 0xf9403f40u, 0xf9400000u,
    0xf9400370u, 0x6b10001fu, 0x54000061u, 0xf9400362u, 0x94000000u,
    0xf85f03a2u, 0x91400361u, 0xf9454c21u, 0xf81f83a0u, 0x94000000u,
    0xf85f83a1u, 0xaa0003e2u, 0xf9400364u, 0x94000000u, 0x9100c2c0u,
    0xaa1d03efu, 0xa8c179fdu, 0xd65f03c0u, 0x910082c0u, 0xaa1d03efu,
    0xa8c179fdu, 0xd65f03c0u,
};
constexpr uint32_t kBlacklistMask[] = {
    0xffffffffu, 0xffffffffu, 0xffffffffu, 0xffffffffu, 0xffffffffu,
    0xfc000000u, 0xffffffffu, 0xffffffffu, 0xffffffffu, 0xffc003ffu,
    0xffffffffu, 0xfc000000u, 0xffffffffu, 0xffffffffu, 0xffc003ffu,
    0xffc003ffu, 0xffffffffu, 0xffffffffu, 0xffc003ffu, 0xfc000000u,
    0xffffffffu, 0xffc003ffu, 0xffffffffu, 0xffffffffu, 0xfc000000u,
    0xffffffffu, 0xffffffffu, 0xffc003ffu, 0xfc000000u, 0xffffffffu,
    0xffffffffu, 0xffffffffu, 0xffffffffu, 0xffffffffu, 0xffffffffu,
    0xffffffffu, 0xffffffffu,
};
static_assert(sizeof(kBlacklist) == sizeof(kBlacklistMask));
const BytePattern kBlacklistPattern{
    reinterpret_cast<const uint8_t*>(kBlacklist),
    reinterpret_cast<const uint8_t*>(kBlacklistMask), sizeof(kBlacklist)};
const SiteSpec kLauncherSmallWindowSites[] = {
    {"phone_gate", kPhoneGatePattern, nullptr, true, kPhoneGatePattern, 0u},
    {"laptop_gate", kLaptopGatePattern, nullptr, true, kLaptopGatePattern, 0u},
    {"suggestion_gate", kSuggestionPattern, nullptr, true, kSuggestionPattern, 0u},
    {"system_blacklist", kBlacklistPattern, nullptr, true, kBlacklistPattern, 0u},
};
}  // namespace

const TargetSpec kLauncherSmallWindowTarget{
    "launcher_small_window", "libapp.so", kLauncherSmallWindowSites, 4u};
