// SPDX-License-Identifier: Apache-2.0
// Paired MamlLifecycleGuard transitions. Capture the live context before the
// closure allocation. Resume calls the controller before the optional action,
// pause calls it afterwards. BL and pool displacements are relocatable.
namespace {
constexpr uint32_t kClockResumeCode[] = {
    0xf85d03a2u, 0x9140c761u, 0xf9409821u, 0xf81f83a0u,
    0x94472636u, 0xf85f83a1u, 0xaa0003e2u, 0xf9403b64u,
    0x97f7a560u, 0xf85e03a0u, 0xb8407002u, 0x8b1c8042u,
    0xaa0203e1u, 0xf81f83a2u, 0x9400000du, 0xf85d03a0u,
    0xb841f001u, 0x8b1c8021u, 0x372000a1u, 0xf85f83a1u,
    0x9140c762u, 0xf9408042u, 0x97fffbdau, 0xaa1603e0u,
};
constexpr uint32_t kClockResumeMask[] = {
    0xffffffffu, 0xffc003ffu, 0xffc003ffu, 0xffffffffu,
    0xfc000000u, 0xffffffffu, 0xffffffffu, 0xffc003ffu,
    0xfc000000u, 0xffffffffu, 0xffffffffu, 0xffffffffu,
    0xffffffffu, 0xffffffffu, 0xfc000000u, 0xffffffffu,
    0xffffffffu, 0xffffffffu, 0xffffffffu, 0xffffffffu,
    0xffc003ffu, 0xffc003ffu, 0xfc000000u, 0xffffffffu,
};
const BytePattern kClockResume{reinterpret_cast<const uint8_t*>(kClockResumeCode),
    reinterpret_cast<const uint8_t*>(kClockResumeMask), sizeof(kClockResumeCode)};
constexpr uint32_t kClockPauseCode[] = {
    0xf85d03a2u, 0x9140c761u, 0xf9403821u, 0xf81f83a0u,
    0x94472ad2u, 0xf85f83a1u, 0xaa0003e2u, 0xf9403b64u,
    0x97f7a9fcu, 0xf85d03a0u, 0xb841f001u, 0x8b1c8021u,
    0x372000e1u, 0xf85e03a0u, 0xb8407001u, 0x8b1c8021u,
    0x9140c762u, 0xf9403c42u, 0x9400007au, 0xf85e03a0u,
    0xb8407001u, 0x8b1c8021u, 0x94000005u, 0xaa1603e0u,
};
constexpr uint32_t kClockPauseMask[] = {
    0xffffffffu, 0xffc003ffu, 0xffc003ffu, 0xffffffffu,
    0xfc000000u, 0xffffffffu, 0xffffffffu, 0xffc003ffu,
    0xfc000000u, 0xffffffffu, 0xffffffffu, 0xffffffffu,
    0xffffffffu, 0xffffffffu, 0xffffffffu, 0xffffffffu,
    0xffc003ffu, 0xffc003ffu, 0xfc000000u, 0xffffffffu,
    0xffffffffu, 0xffffffffu, 0xfc000000u, 0xffffffffu,
};
const BytePattern kClockPause{reinterpret_cast<const uint8_t*>(kClockPauseCode),
    reinterpret_cast<const uint8_t*>(kClockPauseMask), sizeof(kClockPauseCode)};
// String equality checks the CID pair and loads byte and UTF-16 data at tagged +15.
constexpr uint32_t kClockStringCode[] = {
    0xf85ff044u, 0xd34c7c84u, 0xd1017890u, 0xf100061fu,
    0x54000568u, 0xb8407064u, 0xb8407045u, 0x93417c86u,
    0x93417ca4u, 0xeb0400dfu, 0x540004a1u, 0xf85ff065u,
    0xd34c7ca5u, 0xd37ff8a5u, 0xf85ff047u, 0xd34c7ce7u,
    0xd37ff8e7u, 0xd2800008u, 0xeb06011fu, 0x5400034au,
    0x7102f0bfu, 0x54000081u, 0x8b080070u, 0x39403e09u,
    0x14000003u, 0x8b080470u, 0x7840f209u,
};
constexpr uint32_t kClockStringMask[] = {
    0xffffffffu, 0xffffffffu, 0xffc003ffu, 0xffffffffu,
    0xff00001fu, 0xffffffffu, 0xffffffffu, 0xffffffffu,
    0xffffffffu, 0xffffffffu, 0xff00001fu, 0xffffffffu,
    0xffffffffu, 0xffffffffu, 0xffffffffu, 0xffffffffu,
    0xffffffffu, 0xffffffffu, 0xffffffffu, 0xff00001fu,
    0xffc003ffu, 0xff00001fu, 0xffffffffu, 0xffffffffu,
    0xffffffffu, 0xffffffffu, 0xffffffffu,
};
const BytePattern kClockStrings{reinterpret_cast<const uint8_t*>(kClockStringCode),
    reinterpret_cast<const uint8_t*>(kClockStringMask), sizeof(kClockStringCode)};
// Both guards capture tag/title in the same context fields. Named argument
// parsing can exchange the final two frame slots, but they must stay distinct.
bool ClockContext(const Image& image, uintptr_t at) {
    constexpr uint32_t prefix[] = {
        0xaa0003e2u, 0xf85e03a0u, 0xf81d03a2u, 0xb800f040u,
        0xf85d83a5u, 0xb8013045u, 0xf85e83a1u, 0xb8017041u};
    uint32_t words[12]{};
    unsigned matches = 0;
    for (unsigned i = 12; i <= 64 && at >= i * 4u; ++i) {
        if (!ReadInsns(image, at - i * 4u, words, 12) || memcmp(words,prefix,sizeof(prefix)) ||
            words[9] != 0xb801b041u || words[11] != 0xb801f043u) continue;
        if ((words[8] == 0xf85f03a1u && words[10] == 0xf85f83a3u) ||
            (words[8] == 0xf85f83a1u && words[10] == 0xf85f03a3u)) ++matches;
    }
    return matches == 1;
}
template<const BytePattern& pattern>
bool FindClockGuard(const Image& image, uintptr_t* at, uint32_t* count) {
    return FindUniqueBytes(image,pattern,at,count) && ClockContext(image,*at);
}
const SiteSpec kWidgetClockSites[] = {
    {"strings", kClockStrings, nullptr, true, kClockStrings, 0u},
    {"resume", {}, FindClockGuard<kClockResume>, true, kClockResume, 0u},
    {"pause", {}, FindClockGuard<kClockPause>, true, kClockPause, 0u},
};
}
bool VerifyClockContext(const Image& image, uintptr_t at) { return ClockContext(image,at); }
const TargetSpec kWidgetClockTarget{"widget_clock", "libapp.so", kWidgetClockSites, 3u};
