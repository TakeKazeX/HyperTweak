// SPDX-License-Identifier: Apache-2.0
namespace {
// PhoneCellSizeHandler.calVariableValues, the tail that publishes the phone grid
// geometry. Its closure context (x0) holds the computed values; it builds
//   padding = currentPadding.copyWith(top: top + extraTop, bottom: -dockBottom)
// with Insets.copyWith. GridController.hotSeatsMarginBottom reads |padding.bottom|
// and places the hotseat layer (Dock icons and the search button) from it; the
// workspace grid starts at padding.top.
//
//   ldur  d6, [x1, #top]       current padding top
//   ldur  d7, [x0, #extra]     extra top space
//   fadd  d8, d6, d7           padding.top            <- padding window starts here
//   fneg  d6, d1               padding.bottom (d1 = Dock bottom margin)
//   ...   box d8 and d6, bl Insets.copyWith
//   ldur  x0, [x29, #ctx]
//   ldur  d0, [x0, #search]    search bar bottom margin (ComputeContext.copyWith)
//
// The trailing words only anchor the match. Field and frame displacements, pool
// slots, calls and branch offsets are masked. Register numbers are exact: the
// shim adds to d7 and d1.
constexpr uint32_t kLauncherMarginWords[] = {
    0xb8413043u, 0x8b1c8063u, 0xf81d83a3u, 0xfc40b003u, 0xfc1c03a3u, 0xfc413004u,
    0xfc1c83a4u, 0xf847b004u, 0xf81e03a4u, 0xfc41b005u, 0xfc1d03a5u, 0xb843b061u,
    0x8b1c8021u, 0xfc40f026u, 0xfc453007u, 0x1e6728c8u, 0x1e614026u, 0xa9461b45u,
    0x910040a5u, 0xeb0500dfu, 0x540013a9u, 0xf9003345u, 0xd1003ca5u, 0xd29c2b86u,
    0xf2a00066u, 0xf81ff0a6u, 0xfc0070a8u, 0xa9461f46u, 0x910040c6u, 0xeb0600ffu,
    0x54001489u, 0xf9003346u, 0xd1003cc6u, 0xd29c2b87u, 0xf2a00067u, 0xf81ff0c7u,
    0xfc0070c6u, 0xa90015e6u, 0x9140e764u, 0xf940e484u, 0x97fff472u, 0xaa0003e2u,
    0xf85f83a0u, 0xfc433000u, 0xfc5c03a1u, 0xa9460343u, 0x91004063u, 0xeb03001fu,
};
constexpr uint32_t kLauncherMarginMask[] = {
    0xffe00fffu, 0xffffffffu, 0xffe00fffu, 0xffe00fffu, 0xffe00fffu, 0xffe00fffu,
    0xffe00fffu, 0xffe00fffu, 0xffe00fffu, 0xffe00fffu, 0xffe00fffu, 0xffe00fffu,
    0xffffffffu, 0xffe00fffu, 0xffe00fffu, 0xffffffffu, 0xffffffffu, 0xffffffffu,
    0xffffffffu, 0xffffffffu, 0xff00001fu, 0xffffffffu, 0xffffffffu, 0xffffffffu,
    0xffffffffu, 0xffe00fffu, 0xffe00fffu, 0xffffffffu, 0xffffffffu, 0xffffffffu,
    0xff00001fu, 0xffffffffu, 0xffffffffu, 0xffffffffu, 0xffffffffu, 0xffe00fffu,
    0xffe00fffu, 0xffffffffu, 0xffc003ffu, 0xffc003ffu, 0xfc000000u, 0xffffffffu,
    0xffe00fffu, 0xffe00fffu, 0xffe00fffu, 0xffffffffu, 0xffffffffu, 0xffffffffu,
};
static_assert(sizeof(kLauncherMarginWords) == sizeof(kLauncherMarginMask));
const BytePattern kLauncherMarginPattern{
    reinterpret_cast<const uint8_t*>(kLauncherMarginWords),
    reinterpret_cast<const uint8_t*>(kLauncherMarginMask), sizeof(kLauncherMarginWords)};
// GridController.hotSeatsMarginBottom: |currentConfig.padding.bottom| plus
// screenMarginBottom. Every hotseat consumer (Dock, its search button, hit tests,
// the page indicator) calls it; no caller inlines the absolute value.
//   ldur  w1, [x0, #padding]; add x1, x1, x28, lsl #32
//   ldur  d0, [x1, #0x1f]      Insets.bottom (stock values are <= 0)
//   ... abs(d0) ...
//   stur  d0, [x29, #-0x10]; bl screenMarginBottom
//   ldur  d1, [x29, #-0x10]                           <- Dock window starts here
//   fadd  d2, d1, d0; mov v0, v2; mov x15, x29
//   ldp   x29, x30, [x15], #0x10; ret                 <- shim resumes here
constexpr uint32_t kHotseatMarginWords[] = {
    0xb842f001u, 0x8b1c8021u, 0x943fe896u, 0xb843b001u, 0x8b1c8021u, 0xfc41f020u,
    0x6e211c21u, 0x1e612000u, 0x54000061u, 0x6e201c00u, 0x14000005u, 0x1e602020u,
    0x5400006du, 0x1e614001u, 0x4ea11c20u, 0xf85f83a1u, 0xfc1f03a0u, 0x94000007u,
    0xfc5f03a1u, 0x1e602822u, 0x4ea21c40u, 0xaa1d03efu, 0xa8c179fdu, 0xd65f03c0u,
};
constexpr uint32_t kHotseatMarginMask[] = {
    0xffe00fffu, 0xffffffffu, 0xfc000000u, 0xffe00fffu, 0xffffffffu, 0xffffffffu,
    0xffffffffu, 0xffffffffu, 0xffffffffu, 0xffffffffu, 0xffffffffu, 0xffffffffu,
    0xffffffffu, 0xffffffffu, 0xffffffffu, 0xffe00fffu, 0xffffffffu, 0xfc000000u,
    0xffffffffu, 0xffffffffu, 0xffffffffu, 0xffffffffu, 0xffffffffu, 0xffffffffu,
};
static_assert(sizeof(kHotseatMarginWords) == sizeof(kHotseatMarginMask));
const BytePattern kHotseatMarginPattern{
    reinterpret_cast<const uint8_t*>(kHotseatMarginWords),
    reinterpret_cast<const uint8_t*>(kHotseatMarginMask), sizeof(kHotseatMarginWords)};
const SiteSpec kLauncherMarginSites[] = {
    {"phone_cell_padding", kLauncherMarginPattern, nullptr, true, kLauncherMarginPattern, 0u},
    {"hotseat_margin", kHotseatMarginPattern, nullptr, true, kHotseatMarginPattern, 0u},
};
constexpr size_t kHotseatWordCount = sizeof(kHotseatMarginWords) / sizeof(uint32_t);
constexpr size_t kHotseatScreenCall = 17u;  // bl screenMarginBottom
constexpr size_t kHotseatWindow = 18u;      // ldur d1, [x29, #-0x10]
static_assert(kHotseatWindow + 6u == kHotseatWordCount);

constexpr size_t kMarginWordCount = sizeof(kLauncherMarginWords) / sizeof(uint32_t);
constexpr size_t kPaddingWindow = 15u;   // fadd d8, d6, d7
constexpr size_t kInsetsCall = 40u;      // bl Insets.copyWith
static_assert(kPaddingWindow + 4u <= kInsetsCall);

constexpr uint32_t kDartPrologue = 0xa9bf79fdu;  // stp x29, x30, [x15, #-0x10]!
constexpr uint32_t kDartFrame = 0xaa0f03fdu;     // mov x29, x15
constexpr uintptr_t kMaxPrologueDistance = 0x1000u;
constexpr size_t kMaxBodyBytes = 0x2000u;

uint32_t Imm9(uint32_t w) { return (w >> 12u) & 0x1ffu; }

// The nearest Dart prologue at or before `site`, or 0.
uintptr_t EnclosingDartBody(const Image& image, uintptr_t site) {
    for (uintptr_t at = site; at >= 4u && site - at < kMaxPrologueDistance; at -= 4u) {
        uint32_t pair[2]{};
        if (ReadInsns(image, at - 4u, pair, 2u) && pair[0] == kDartPrologue && pair[1] == kDartFrame) return at - 4u;
    }
    return 0u;
}

// True when no local branch in [function, function + span) lands strictly inside the 16-byte window.
bool WindowUnentered(const Image& image, uintptr_t function, size_t span, uintptr_t window) {
    for (uintptr_t at = function; at < function + span; at += 4u) {
        uint32_t insn = 0;
        uintptr_t target = 0;
        if (!ReadInsn(image, at, &insn) || !DecodeLocalBranch(at, insn, &target)) continue;
        if (target > window && target < window + 16u) return false;
    }
    return true;
}
}  // namespace

bool DecodeLauncherMargin(const Image& image, uintptr_t site, LauncherMarginLayout* out) {
    if (out == nullptr) return false;
    uint32_t w[kMarginWordCount]{};
    if (!ReadInsns(image, site, w, kMarginWordCount)) return false;
    for (size_t i = 0; i < kMarginWordCount; ++i)
        if ((w[i] & kLauncherMarginMask[i]) != (kLauncherMarginWords[i] & kLauncherMarginMask[i])) return false;
    uintptr_t insets = 0;
    if (!DecodeBlTarget(site + kInsetsCall * 4u, w[kInsetsCall], &insets)) return false;
    // The enclosing body starts at the nearest Dart prologue before the site.
    const uintptr_t function = EnclosingDartBody(image, site);
    const size_t span = function != 0u ? DartBodySpan(image, function, kMaxBodyBytes) : 0u;
    if (span == 0u || function + span < site + kMarginWordCount * 4u) return false;
    // The 16-byte window may not be entered from a branch anywhere in the body,
    // including its out-of-line allocation paths: the trampoline replays it.
    const uintptr_t window = site + kPaddingWindow * 4u;
    if (!WindowUnentered(image, function, span, window)) return false;
    out->function = function;
    out->padding_window = window;
    out->insets_copy = insets;
    out->extra_top_field = Imm9(w[kPaddingWindow - 1u]);
    return true;
}

bool DecodeHotseatMargin(const Image& image, uintptr_t site, HotseatMarginLayout* out) {
    if (out == nullptr) return false;
    uint32_t w[kHotseatWordCount]{};
    if (!ReadInsns(image, site, w, kHotseatWordCount)) return false;
    for (size_t i = 0; i < kHotseatWordCount; ++i)
        if ((w[i] & kHotseatMarginMask[i]) != (kHotseatMarginWords[i] & kHotseatMarginMask[i])) return false;
    // The result is the absolute bottom spilled before the call, plus the call's result.
    uintptr_t screen = 0;
    if (!DecodeBlTarget(site + kHotseatScreenCall * 4u, w[kHotseatScreenCall], &screen) ||
        !IsDartPrologue(image, screen)) return false;
    const uintptr_t function = EnclosingDartBody(image, site);
    const size_t span = function != 0u ? DartBodySpan(image, function, kMaxBodyBytes) : 0u;
    // The getter ends with the matched ret; a longer body is a different shape.
    if (span == 0u || function + span != site + kHotseatWordCount * 4u) return false;
    const uintptr_t window = site + kHotseatWindow * 4u;
    if (!WindowUnentered(image, function, span, window)) return false;
    out->function = function;
    out->window = window;
    out->resume = window + 16u;
    out->screen_margin = screen;
    return true;
}

const TargetSpec kLauncherMarginTarget{
    "launcher_margin", "libapp.so", kLauncherMarginSites, 2u};
