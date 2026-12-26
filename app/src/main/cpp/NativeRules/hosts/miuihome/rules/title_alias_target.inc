// SPDX-License-Identifier: Apache-2.0
// ShortcutIconWidget._buildTextWidget reads the controller title separately for
// the Text, its shadow, and the title wrapper. Only intercept those reads.
namespace {
constexpr uint32_t kAliasText[] = {
    0xf85e83a4, 0xb8400085, 0x8b1c80a5, 0xf85d03a6, 0xf81c03a5, 0xf10004df, 0x5400006d};
constexpr uint32_t kAliasTextMask[] = {
    ~0u, 0xffe00fff, ~0u, ~0u, ~0u, ~0u, ~0u};
constexpr uint32_t kAliasShadow[] = {
    0xf85e83a5, 0xfc1983a2, 0xd2800011, 0xb87168a1, 0x8b1c8021, 0xf8400026,
    0xf10000df, 0x910082d0, 0x9100c2d1, 0x9a91c201, 0xf90001e1, 0xf85d83a1,
    0xf9400364, 0x94000000, 0x37200000, 0xf85e83a1, 0xb8400020, 0x8b1c8000, 0xf81c83a0};
constexpr uint32_t kAliasShadowMask[] = {
    ~0u, ~0u, 0xffe0001f, ~0u, ~0u, 0xffe00fff, ~0u, ~0u, ~0u, ~0u, ~0u, ~0u,
    0xffc003ff, 0xfc000000, 0xfff8001f, ~0u, 0xffe00fff, ~0u, ~0u};
constexpr uint32_t kAliasWrapper[] = {
    0xf85e83a0, 0xb8400001, 0x8b1c8021, 0xf81c83a1, 0x94000000, 0xaa0003e3,
    0xf85c03a0, 0xf81b83a3, 0xb8000060, 0xf85f83a0, 0xb8000060, 0xf85d83a0,
    0xb8000060, 0xf85c83a0, 0xb8000060};
constexpr uint32_t kAliasWrapperMask[] = {
    ~0u, 0xffe00fff, ~0u, ~0u, 0xfc000000, ~0u, ~0u, ~0u, 0xffe00fff,
    ~0u, 0xffe00fff, ~0u, 0xffe00fff, ~0u, 0xffe00fff};

// checkAppLabel resolves an activity label only for itemType == 0. It checks
// getClassName twice, then passes package, class and user to _resolveActivityLabel.
constexpr uint32_t kAliasApp[] = {
    0xf85e83a2, 0xf8400040, 0xb5000000, 0xf85ff040, 0xd34c7c00, 0xaa0203e1,
    0xd100001e, 0xf87e7abe, 0xd63f03c0, 0x6b16001f, 0x54000000, 0xf85e83a2,
    0xb8400043, 0x8b1c8063, 0xf81e03a3, 0xf85ff040, 0xd34c7c00, 0xaa0203e1,
    0xd100001e, 0xf87e7abe, 0xd63f03c0, 0x6b16001f, 0x54000000, 0xf85e83a4,
    0xf8400085, 0xf85f03a1, 0xf85e03a2, 0xaa0003e3, 0x94000000};
constexpr uint32_t kAliasAppMask[] = {
    ~0u, 0xffe00fff, 0xff00001f, ~0u, ~0u, ~0u, 0xffc003ff, ~0u, ~0u, ~0u, 0xff00001f, ~0u,
    0xffe00fff, ~0u, ~0u, ~0u, ~0u, ~0u, 0xffc003ff, ~0u, ~0u, ~0u, 0xff00001f, ~0u,
    0xffe00fff, ~0u, ~0u, ~0u, 0xfc000000};
// ShortcutInfoModel.packageUserKey inserts getPackageName() and the unboxed
// user handle into the first and third interpolation slots.
constexpr uint32_t kAliasKey[] = {
    0xf81f83a1, 0x94000000, 0xaa1603e1, 0xd28000c2, 0xf81f03a0, 0x94000000,
    0xaa0003e2, 0xf85f03a0, 0xb800f040, 0xf9400370, 0xb8013050, 0xf85f83a0,
    0xf8400003, 0x937f7860, 0xeb80047f, 0x54000060, 0x94000000, 0xf8007003, 0xb8017040};
constexpr uint32_t kAliasKeyMask[] = {
    ~0u, 0xfc000000, ~0u, ~0u, ~0u, 0xfc000000, ~0u, ~0u, ~0u, 0xffc003ff,
    ~0u, ~0u, 0xffe00fff, ~0u, ~0u, ~0u, 0xfc000000, ~0u, ~0u};
// getClassName must traverse the same intent and component as getComponentName.
constexpr uint32_t kAliasClass[] = {
    0xb8400022, 0x8b1c8042, 0xf9400370, 0x6b10005f, 0x54000160, 0xb8400041,
    0x8b1c8021, 0x6b16003f, 0x54000061, 0xaa1603e0, 0x14000004,
    0xb8400022, 0x8b1c8042, 0xaa0203e0, 0xd65f03c0};
constexpr uint32_t kAliasClassMask[] = {
    0xffe00fff, ~0u, 0xffc003ff, ~0u, ~0u, 0xffe00fff, ~0u, ~0u, ~0u, ~0u,
    ~0u, 0xffe00fff, ~0u, ~0u, ~0u};

// The string allocation intrinsics take a Smi length. Only the Latin-1 path
// halves it before computing the aligned size. Both must agree on the TLAB,
// the header format and length stores, with different class IDs.
constexpr uint32_t kAliasLatin[] = {
    0xf94001e2, 0x93407c42, 0x37000382, 0xb27b37f1, 0x6b11005f, 0x54000328,
    0xaa0203e6, 0x93417c42, 0x91007c42, 0x927cec42, 0xf9400340, 0xab020001};
constexpr uint32_t kAliasLatinMask[] = {
    ~0u, ~0u, ~0u, ~0u, ~0u, ~0u, ~0u, ~0u, ~0u, ~0u, 0xffc003ff, ~0u};
constexpr uint32_t kAliasWide[] = {0xaa0203e6, 0x91007c42, 0x927cec42, 0xf9400340, 0xab020001};
constexpr uint32_t kAliasWideMask[] = {~0u, ~0u, ~0u, 0xffc003ff, ~0u};
constexpr uint32_t kAliasAllocate[] = {
    0xf9400340, 0xab020001, 0x54000242, 0xf9400347, 0xeb07003f, 0x540001e2,
    0xf9000341, 0x91000400, 0xa93f7c3f, 0xf103c05f, 0xd37cec42, 0x9a9f9042,
    0xd2800010, 0xf2a00010, 0xaa100042, 0xf81ff002, 0xf800701f, 0xb8007006,
    0x14000001, 0xd65f03c0};
constexpr uint32_t kAliasAllocateMask[] = {
    0xffc003ff, ~0u, ~0u, 0xffc003ff, ~0u, ~0u, 0xffc003ff, ~0u, ~0u, ~0u,
    ~0u, ~0u, 0xffe0001f, 0xffe0001f, ~0u, ~0u, ~0u, ~0u, ~0u, ~0u};

bool AliasNext(const Image& image, uintptr_t begin, size_t bytes, BytePattern pattern, uintptr_t* at) {
    uint32_t count = 0;
    return CountBytes(image, begin, begin + bytes, pattern, &count) && count == 1 &&
           FindBytesForward(image, begin, bytes, pattern, at);
}

bool AliasTextSites(const Image& image, uintptr_t text, TitleAliasLayout* l) {
    uintptr_t shadow = 0, wrapper = 0;
    if (!MatchBytes(image, text, BdgPattern(kAliasText, kAliasTextMask), kFlagExec) ||
        !AliasNext(image, text, 0x180, BdgPattern(kAliasShadow, kAliasShadowMask), &shadow) ||
        !AliasNext(image, shadow, 0x400, BdgPattern(kAliasWrapper, kAliasWrapperMask), &wrapper)) return false;
    // The no-shadow branch skips the call taking the spilled title as x1.
    const uintptr_t branch = shadow + 14 * 4;
    const uintptr_t skip = branch + ((InsnAt(image, branch) >> 5) & 0x3fff) * 4;
    if (skip <= shadow + sizeof(kAliasShadow) || skip >= wrapper ||
        InsnAt(image, skip - 24) != 0xf85c83a1 || !IsBl(InsnAt(image, skip - 8)) ||
        InsnAt(image, skip - 4) != 0x14000002 ||
        !DecodeTaggedFieldOffset(BdgWord(image, text, 1), &l->title) ||
        !DecodeTaggedFieldOffset(BdgWord(image, shadow, 5), &l->container)) return false;
    l->model = MovWideImm16(BdgWord(image, shadow, 2));
    // isInHotseat reads the same controller model and tests its container
    // against the host's negative Dock container IDs.
    unsigned hotseat = 0;
    for (uintptr_t pc = skip; pc < wrapper; pc += 4) {
        uintptr_t target = 0;
        if (!BdgCall(image, pc, 0, &target) || InsnAt(image, target) != BdgWord(image, shadow, 2) ||
            BdgWord(image, target, 1) != 0xb8716822 || BdgWord(image, target, 2) != 0x8b1c8042 ||
            BdgWord(image, target, 3) != (0xf8400041 | (l->container << 12)) ||
            BdgWord(image, target, 4) != 0xb101943f || BdgWord(image, target, 6) != 0xb101983f) continue;
        ++hotseat;
    }
    if (hotseat != 1) return false;
    l->sites[0] = text;
    l->sites[1] = shadow + 15 * 4;
    l->sites[2] = wrapper;
    for (unsigned i = 0; i < 3; ++i) {
        if (!ReadInsns(image, l->sites[i], l->original[i], 4) ||
            Imm9Raw(l->original[i][1]) != l->title) return false;
    }
    return true;
}
bool FindAliasText(const Image& image, uintptr_t* at, uint32_t* count) {
    TitleAliasLayout layout{};
    return FindUniqueBytes(image, BdgPattern(kAliasText, kAliasTextMask), at, count) &&
           AliasTextSites(image, *at, &layout);
}
template <size_t N>
SiteSpec AliasSite(const char* name, const uint32_t (&code)[N], const uint32_t (&mask)[N]) {
    const auto pattern = BdgPattern(code, mask);
    return {name, pattern, nullptr, true, pattern, 0};
}
const SiteSpec kAliasSites[] = {
    {"text", {}, FindAliasText, true, BdgPattern(kAliasText, kAliasTextMask), 0},
    AliasSite("model", kItemPackageName, kItemPackageNameMask),
    AliasSite("component", kGetComponentName, kGetComponentNameMask),
    AliasSite("key", kAliasKey, kAliasKeyMask),
    AliasSite("activity", kAliasClass, kAliasClassMask),
    AliasSite("latin", kAliasLatin, kAliasLatinMask),
    AliasSite("wide", kAliasWide, kAliasWideMask),
    AliasSite("app", kAliasApp, kAliasAppMask),
};
}  // namespace

const TargetSpec kTitleAliasTarget{"title_alias", "libapp.so", kAliasSites, sizeof(kAliasSites)/sizeof(SiteSpec)};

bool DecodeTitleAliasLayout(const Image& image, const uintptr_t* s, TitleAliasLayout* out) {
    TitleAliasLayout l{};
    for (size_t i = 0; i < kTitleAliasTarget.site_count; ++i)
        if (!MatchBytes(image, s[i], kAliasSites[i].verify, kFlagExec)) return false;
    if (!AliasTextSites(image, s[0], &l)) return false;
    const uintptr_t model = s[1], component = s[2], key = s[3], activity = s[4];
    // A workspace icon can be a base ShortcutInfoModel as well as an AppInfoModel.
    // The CID guard selects the common layout, then item type selects applications.
    l.app_cid = BdgImm12(BdgWord(image, model, kItemLow));
    l.app_span = BdgImm12(BdgWord(image, model, kItemSpan));
    if ((l.model & 3) != 3 || !l.app_cid || !l.app_span || l.app_span > 64) return false;
    l.component_flag = MovWideImm16(InsnAt(image, component));
    l.sentinel_pool = BdgImm12(BdgWord(image, component, kComponentSentinel)) * 8;
    uintptr_t package = 0, getter = 0;
    if ((l.component_flag & 3) != 3 || !BdgCall(image, key, 1, &package) ||
        !BdgCall(image, model, kItemCall, &getter) || getter != package ||
        !DecodeTaggedFieldOffset(BdgWord(image, s[7], 1), &l.item_type) ||
        BdgWord(image, s[7], 6) != BdgWord(image, s[7], 18) ||
        Imm9Raw(BdgWord(image, s[7], 12)) != Imm9Raw(BdgWord(image, package, kPackageField)) ||
        Imm9Raw(BdgWord(image, s[7], 24)) != Imm9Raw(BdgWord(image, key, 12)) ||
        !MatchBytes(image, package, BdgPattern(kGetPackageName, kGetPackageNameMask), kFlagExec) ||
        !DecodeTaggedFieldOffset(BdgWord(image, package, kPackageComponent), &l.package) ||
        !DecodeTaggedFieldOffset(BdgWord(image, key, 12), &l.user) ||
        !DecodeTaggedFieldOffset(BdgWord(image, component, kComponentIntent), &l.intent) ||
        !DecodeTaggedFieldOffset(BdgWord(image, component, kComponentField), &l.component) ||
        !DecodeTaggedFieldOffset(BdgWord(image, activity, 11), &l.activity) ||
        l.activity == l.package || l.intent != Imm9Raw(InsnAt(image, activity)) ||
        l.component != Imm9Raw(BdgWord(image, activity, 5)) ||
        l.sentinel_pool != BdgImm12(BdgWord(image, activity, 2)) * 8) return false;
    for (unsigned i = 0; i < 2; ++i) {
        const uintptr_t alloc = s[5 + i] + (i == 0 ? 10 : 3) * 4;
        if (!MatchBytes(image, alloc, BdgPattern(kAliasAllocate, kAliasAllocateMask), kFlagExec)) return false;
        const uint32_t top = BdgImm12(InsnAt(image, alloc)) * 8;
        const uint32_t end = BdgImm12(BdgWord(image, alloc, 3)) * 8;
        if (!top || end != top + 8 || top != BdgImm12(BdgWord(image, alloc, 6)) * 8 ||
            (i && (top != l.top || end != l.end))) return false;
        l.top = top;
        l.end = end;
        l.tags[i] = MovWideImm16(BdgWord(image, alloc, 12)) | (MovWideImm16(BdgWord(image, alloc, 13)) << 16);
    }
    if ((l.tags[0] & 0xfff) != 0x5c || l.tags[1] != l.tags[0] + 0x1000) return false;
    *out = l;
    return true;
}
