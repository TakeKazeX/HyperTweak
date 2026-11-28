// SPDX-License-Identifier: Apache-2.0
// Recents card header: centre the app name (icon beside it), or hide either part.
//
// Two widgets draw the header. The settled card builds it in
// _TaskHeaderWidgetState._buildIconLayout (single-task branch), the app <-> recents
// hero flight in _SingleTaskHeaderLayout.build. Both return
//   Row(start, min)[Flexible(loose, Row(start, min)[icon, SizedBox(gap), title]), lock...]
// inside a box that is already tight to the card width, so the outer Row's
// mainAxisAlignment alone decides the horizontal position. Both builders end with
// the same four words (children store, frame restore, pop, ret); the shim replaces
// them, edits the freshly built Rows and returns. The empty widget is the host's own
// "no icon" result of _buildIconLayout. To centre the name itself the shim also
// needs the icon size and gap, which both builders keep in frame slots: the card
// spills them on entry, the flight loads them before building the icon and the gap
// SizedBox. MainAxisAlignment.center is not referenced
// by either builder: every Row construction in the image contributes its
// mainAxisAlignment slot, and the shim picks the one whose class is that of `start`
// and whose index is 2. Every field, class ID and pool slot comes from this image.
namespace {
constexpr uint32_t kHdrFull = 0xffffffffu;
constexpr uint32_t kHdrImm9 = 0xffe00fffu;   // ldur/stur: masked signed displacement
constexpr uint32_t kHdrCall = 0xfc000000u;   // bl
constexpr uint32_t kHdrCond = 0xff00001fu;   // b.cond: masked target
constexpr uint32_t kHdrPool = 0xffc003ffu;   // add #imm, lsl #12 / ldr [xN, #imm]: masked immediate
constexpr uint32_t kHdrMovz = 0xffe0001fu;   // movz: masked immediate

// _buildIconLayout, single-task branch: List.addAll of the lock children, then the
// outer Row(direction, start, min, center, textDirection, down, none) and return.
constexpr uint32_t kCardTail[] = {
    0x97e4e11cu, 0xf85b03a1u, 0xf85b83a0u, 0x94241718u, 0xf96e9368u, 0xb800f008u,
    0x9141c369u, 0xf9453529u, 0xb8013009u, 0x9141c36au, 0xf945394au, 0xb801700au,
    0x9141c36bu, 0xf9453d6bu, 0xb801b00bu, 0xf85b03a1u, 0xb801f001u, 0x9141c36cu,
    0xf945418cu, 0xb802300cu, 0x9140476du, 0xf9450dadu, 0xb802b00du, 0xf802f01fu,
    0xf85b83a1u, 0xb800b001u, 0xaa1d03efu, 0xa8c179fdu, 0xd65f03c0u,
};
constexpr uint32_t kCardTailMask[] = {
    kHdrCall, kHdrImm9, kHdrImm9, kHdrCall, kHdrPool, kHdrImm9,
    kHdrPool, kHdrPool, kHdrImm9, kHdrPool, kHdrPool, kHdrImm9,
    kHdrPool, kHdrPool, kHdrImm9, kHdrImm9, kHdrImm9, kHdrPool,
    kHdrPool, kHdrImm9, kHdrPool, kHdrPool, kHdrImm9, kHdrImm9,
    kHdrImm9, kHdrImm9, kHdrFull, kHdrFull, kHdrFull,
};
static_assert(sizeof(kCardTail) == sizeof(kCardTailMask));
constexpr size_t kCardRowAlloc = 3u, kCardAxis = 4u, kCardStart = 6u, kCardMain = 8u, kCardSpacing = 23u,
                 kCardHook = 25u;

// _SingleTaskHeaderLayout.build, from the icon: the icon widget takes the icon size
// from a frame slot, the gap SizedBox takes a fresh Double of the gap slot, then the
// title, the inner Row (three children), Flexible(loose, flex 1, child: inner Row),
// the two-element children list and the same outer Row tail. The two- and
// multi-task layouts share the outer tail, not this prefix.
constexpr uint32_t kFlightTail[] = {
    0xfc5a83a0u, 0xfc00f020u, 0xf85e83a0u, 0xb8017020u, 0x941a8911u, 0xaa0003e1u,
    0xf85b83a0u, 0xf81d83a1u, 0xb800b020u, 0xfc5b03a0u, 0xa9460b40u, 0x91004000u,
    0xeb00005fu, 0x54001469u, 0xf9003340u, 0xd1003c00u, 0xd29c2b82u, 0xf2a00062u,
    0xf81ff002u, 0xfc007000u, 0xf81e83a0u, 0x94139b18u, 0xaa0003e2u, 0xf85e83a0u,
    0xf81b83a2u, 0xb800f040u, 0xf85f83a0u, 0x372001e0u, 0xf85e03a0u, 0x9141df61u,
    0xf940b021u, 0x94182a4bu, 0xaa0003e1u, 0xd2800020u, 0xf8013020u, 0x9141df63u,
    0xf940b463u, 0xb801b023u, 0xf85e03a2u, 0xb800b022u, 0xaa0103eau, 0x14000005u,
    0x9141df63u, 0xf940b463u, 0xd2800020u, 0xf85c03aau, 0xf85f03a6u, 0xf85d83a5u,
    0xf85b83a4u, 0xf85c83a7u, 0xf85d03a8u, 0xd28000c9u, 0xaa0903e2u, 0xf81f83aau,
    0xaa1603e1u, 0x941d4545u, 0xaa0003e2u, 0xf85d83a0u, 0xf81e83a2u, 0xb800f040u,
    0xf85b83a0u, 0xb8013040u, 0xf85f83a0u, 0xb8017040u, 0xf974a361u, 0x941d4108u,
    0xaa0003e1u, 0xf85e83a0u, 0xf81f83a1u, 0xb800f020u, 0xd28000c0u, 0xb800b020u,
    0x94181da2u, 0xaa0003e2u, 0xf96e9360u, 0xf81e83a2u, 0xb800f040u, 0x9141c363u,
    0xf9453463u, 0xb8013043u, 0x9141c364u, 0xf9453884u, 0xb8017044u, 0x9141c365u,
    0xf9453ca5u, 0xb801b045u, 0xf85d03a1u, 0xb801f041u, 0x9141c366u, 0xf94540c6u,
    0xb8023046u, 0x91404767u, 0xf9450ce7u, 0xb802b047u, 0xf802f05fu, 0xf85f83a1u,
    0xb800b041u, 0x9141df61u, 0xf940b021u, 0x94182a07u, 0xaa0003e3u, 0xd2800020u,
    0xf81e03a3u, 0xf8013060u, 0x9141df60u, 0xf940b400u, 0xb801b060u, 0xf85e83a0u,
    0xb800b060u, 0xf85f03a0u, 0xb842f004u, 0x8b1c8084u, 0xf81f83a4u, 0xaa1603e1u,
    0xd2800082u, 0x941d4509u, 0xaa0003e2u, 0xf85e03a0u, 0xf81f03a2u, 0xb800f040u,
    0xf85f83a0u, 0xb8013040u, 0xf974a361u, 0x941d40ceu, 0xaa0003e1u, 0xf85f03a0u,
    0xf81f83a1u, 0xb800f020u, 0xd2800080u, 0xb800b020u, 0x94181d68u, 0xf96e9361u,
    0xb800f001u, 0x9141c361u, 0xf9453421u, 0xb8013001u, 0x9141c361u, 0xf9453821u,
    0xb8017001u, 0x9141c361u, 0xf9453c21u, 0xb801b001u, 0xf85c83a1u, 0xb801f001u,
    0x9141c361u, 0xf9454021u, 0xb8023001u, 0x91404761u, 0xf9450c21u, 0xb802b001u,
    0xf802f01fu, 0xf85f83a1u, 0xb800b001u, 0xaa1d03efu, 0xa8c179fdu, 0xd65f03c0u,
};
constexpr uint32_t kFlightTailMask[] = {
    kHdrImm9, kHdrImm9, kHdrImm9, kHdrImm9, kHdrCall, kHdrFull,
    kHdrImm9, kHdrImm9, kHdrImm9, kHdrImm9, kHdrFull, kHdrFull,
    kHdrFull, kHdrCond, kHdrFull, kHdrFull, kHdrMovz, kHdrFull,
    kHdrImm9, kHdrImm9, kHdrImm9, kHdrCall, kHdrFull, kHdrImm9,
    kHdrImm9, kHdrImm9, kHdrImm9, kHdrFull, kHdrImm9, kHdrPool,
    kHdrPool, kHdrCall, kHdrFull, kHdrMovz, kHdrImm9, kHdrPool,
    kHdrPool, kHdrImm9, kHdrImm9, kHdrImm9, kHdrFull, kHdrCall,
    kHdrPool, kHdrPool, kHdrMovz, kHdrImm9, kHdrImm9, kHdrImm9,
    kHdrImm9, kHdrImm9, kHdrImm9, kHdrMovz, kHdrFull, kHdrImm9,
    kHdrFull, kHdrCall, kHdrFull, kHdrImm9, kHdrImm9, kHdrImm9,
    kHdrImm9, kHdrImm9, kHdrImm9, kHdrImm9, kHdrPool, kHdrCall,
    kHdrFull, kHdrImm9, kHdrImm9, kHdrImm9, kHdrMovz, kHdrImm9,
    kHdrCall, kHdrFull, kHdrPool, kHdrImm9, kHdrImm9, kHdrPool,
    kHdrPool, kHdrImm9, kHdrPool, kHdrPool, kHdrImm9, kHdrPool,
    kHdrPool, kHdrImm9, kHdrImm9, kHdrImm9, kHdrPool, kHdrPool,
    kHdrImm9, kHdrPool, kHdrPool, kHdrImm9, kHdrImm9, kHdrImm9,
    kHdrImm9, kHdrPool, kHdrPool, kHdrCall, kHdrFull, kHdrMovz,
    kHdrImm9, kHdrImm9, kHdrPool, kHdrPool, kHdrImm9, kHdrImm9,
    kHdrImm9, kHdrImm9, kHdrImm9, kHdrFull, kHdrImm9, kHdrFull,
    kHdrMovz, kHdrCall, kHdrFull, kHdrImm9, kHdrImm9, kHdrImm9,
    kHdrImm9, kHdrImm9, kHdrPool, kHdrCall, kHdrFull, kHdrImm9,
    kHdrImm9, kHdrImm9, kHdrMovz, kHdrImm9, kHdrCall, kHdrPool,
    kHdrImm9, kHdrPool, kHdrPool, kHdrImm9, kHdrPool, kHdrPool,
    kHdrImm9, kHdrPool, kHdrPool, kHdrImm9, kHdrImm9, kHdrImm9,
    kHdrPool, kHdrPool, kHdrImm9, kHdrPool, kHdrPool, kHdrImm9,
    kHdrImm9, kHdrImm9, kHdrImm9, kHdrFull, kHdrFull, kHdrFull,
};
static_assert(sizeof(kFlightTail) == sizeof(kFlightTailMask));
constexpr size_t kFlightIconLoad = 0u, kFlightIconStore = 1u, kFlightGapLoad = 9u, kFlightDoubleTag = 16u,
                 kFlightDoubleStore = 19u, kFlightGapAlloc = 21u, kFlightGapWidth = 25u;
constexpr size_t kFlightInnerAlloc = 72u, kFlightInnerAxis = 74u, kFlightInnerAxisStore = 76u, kFlightInnerStart = 77u,
                 kFlightInnerMain = 79u, kFlightInnerSpacing = 94u, kFlightInnerChildren = 96u, kFlightFlexAlloc = 99u,
                 kFlightFlexChild = 108u, kFlightRowAlloc = 130u, kFlightAxis = 131u, kFlightStart = 133u,
                 kFlightMain = 135u, kFlightSpacing = 150u, kFlightHook = 152u;

// _buildIconLayout from its entry: the double parameters are shuffled and spilled
// (the gap, then the icon size), and an empty icon list returns a constant widget.
constexpr uint32_t kEmptyReturn[] = {
    0xa9bf79fdu, 0xaa0f03fdu, 0xd102e1efu, 0xfc1783a0u, 0x4ea11c3fu, 0x4ea01c01u,
    0x4ebf1fe0u, 0x4ea21c5fu, 0x4ea11c22u, 0x4ebf1fe1u, 0x4ea41c9fu, 0x4ea21c44u,
    0x4ebf1fe2u, 0xaa0303e0u, 0xf81e03a3u, 0xaa0503e3u, 0xf81f03a1u, 0xf81e83a2u,
    0xf81d83a5u, 0xfc1703a0u, 0xfc1683a1u, 0xfc1603a3u, 0xfc1583a2u, 0xb840b024u,
    0x8b1c8084u, 0x6b16009fu, 0x54008f00u, 0xb840b085u, 0x8b1c80a5u, 0xf81f83a5u,
    0xb840b0a4u, 0x350000a4u, 0xf971eb60u, 0xaa1d03efu, 0xa8c179fdu, 0xd65f03c0u,
};
constexpr uint32_t kEmptyReturnMask[] = {
    kHdrFull, kHdrFull, kHdrPool, kHdrImm9, kHdrFull, kHdrFull,
    kHdrFull, kHdrFull, kHdrFull, kHdrFull, kHdrFull, kHdrFull,
    kHdrFull, kHdrFull, kHdrImm9, kHdrFull, kHdrImm9, kHdrImm9,
    kHdrImm9, kHdrImm9, kHdrImm9, kHdrImm9, kHdrImm9, kHdrImm9,
    kHdrFull, kHdrFull, kHdrCond, kHdrImm9, kHdrFull, kHdrImm9,
    kHdrImm9, kHdrFull, kHdrPool, kHdrFull, kHdrFull, kHdrFull,
};
static_assert(sizeof(kEmptyReturn) == sizeof(kEmptyReturnMask));
constexpr size_t kEmptyGapSpill = 19u, kEmptyIconSpill = 20u, kEmptyLoad = 32u;

// The four words each inline hook replaces.
constexpr uint32_t kHdrHookWords[] = {0xb800b001u, 0xaa1d03efu, 0xa8c179fdu, 0xd65f03c0u};
static_assert(sizeof(kHdrHookWords) == 16u);

const BytePattern kCardTailPattern{reinterpret_cast<const uint8_t*>(kCardTail),
    reinterpret_cast<const uint8_t*>(kCardTailMask), sizeof(kCardTail)};
const BytePattern kFlightTailPattern{reinterpret_cast<const uint8_t*>(kFlightTail),
    reinterpret_cast<const uint8_t*>(kFlightTailMask), sizeof(kFlightTail)};
const BytePattern kEmptyReturnPattern{reinterpret_cast<const uint8_t*>(kEmptyReturn),
    reinterpret_cast<const uint8_t*>(kEmptyReturnMask), sizeof(kEmptyReturn)};
const BytePattern kHdrHookVerify{reinterpret_cast<const uint8_t*>(kHdrHookWords), nullptr, 16u};

uint32_t HdrWord(const Image& image, uintptr_t at) {
    uint32_t word = 0u; return ReadInsn(image, at, &word) ? word : 0u;
}
bool HdrMatch(const Image& image, uintptr_t at, const BytePattern& pattern) {
    return Contains(image, at, pattern.size, kFlagRead | kFlagExec) &&
        MatchPatternAtAddress(reinterpret_cast<uintptr_t>(image.base) + at, pattern);
}
int32_t HdrImm9(uint32_t word) {
    int32_t value = static_cast<int32_t>((word >> 12u) & 0x1ffu);
    return value & 0x100 ? value - 0x200 : value;
}
// A compressed-pointer field displacement: tagged, word aligned (offset & 3 == 3).
bool HdrField(uint32_t word, uint32_t* out) {
    const int32_t value = HdrImm9(word);
    if (value < 7 || (value & 3) != 3) return false;
    *out = static_cast<uint32_t>(value); return true;
}
// Destination register of `stur wT, [xN, #imm]`, or 32 when the word is another instruction.
uint32_t HdrStoreValue(uint32_t word) { return (word & 0xffe00c00u) == 0xb8000000u ? word & 31u : 32u; }
uint32_t HdrStoreBase(uint32_t word) { return (word >> 5u) & 31u; }
uint32_t HdrMovz(uint32_t word) { return (word >> 5u) & 0xffffu; }
bool HdrAllocatedCid(const Image& image, uintptr_t call, uint32_t* cid) {
    uintptr_t stub = 0u; uint32_t allocate[3]{};
    if (!DecodeBlTarget(call, HdrWord(image, call), &stub) || !ReadInsns(image, stub, allocate, 3u) ||
        (allocate[0] & 0xffe0001fu) != 0xd2800002u || (allocate[1] & 0xffe0001fu) != 0xf2a00002u ||
        (allocate[2] & 0xfc000000u) != 0x14000000u) return false;
    *cid = (HdrMovz(allocate[1]) << 16u | HdrMovz(allocate[0])) >> 12u;
    return *cid != 0u;
}
// A pool load at `at`: `ldr xD, [x27, #imm]` (one word) or `add xT, x27, #hi, lsl #12;
// ldr xD, [xT, #lo]` (two words). Reports the destination, the byte slot and the length.
bool HdrPoolLoad(const Image& image, uintptr_t at, uint32_t* dest, uint32_t* slot, uint32_t* words) {
    const uint32_t first = HdrWord(image, at);
    uint8_t rt = 0u, rn = 0u; uint32_t imm = 0u;
    if (IsLdrImm(first, &rt, &rn, &imm) && rn == 27u) {
        *dest = rt; *slot = imm * 8u; *words = 1u; return true;
    }
    PoolRef ref{};
    if (DecodePoolRef(first, HdrWord(image, at + 4u), &ref) && ref.base_reg == 27u) {
        *dest = ref.dest_reg; *slot = ref.add_bytes + ref.ldr_offset; *words = 2u; return true;
    }
    return false;
}
// The Row alignment pair of a tail: axis load -> +0xf, start load -> +main, same object.
bool HdrRowAlignment(const Image& image, uintptr_t tail, size_t axis_at, size_t axis_store_at, size_t start_at,
                     size_t main_at, uint32_t row_reg, uint32_t* axis, uint32_t* start, uint32_t* main) {
    uint32_t axis_dest = 0u, axis_words = 0u, start_dest = 0u, start_words = 0u;
    if (!HdrPoolLoad(image, tail + axis_at * 4u, &axis_dest, axis, &axis_words) || axis_words != 1u ||
        !HdrPoolLoad(image, tail + start_at * 4u, &start_dest, start, &start_words) || start_words != 2u) return false;
    const uint32_t axis_store = HdrWord(image, tail + axis_store_at * 4u);
    const uint32_t main_store = HdrWord(image, tail + main_at * 4u);
    if (HdrStoreValue(axis_store) != axis_dest || HdrImm9(axis_store) != 0xf ||
        HdrStoreValue(main_store) != start_dest || HdrStoreBase(main_store) != HdrStoreBase(axis_store) ||
        HdrStoreBase(main_store) != row_reg || !HdrField(main_store, main) || *main == 0xbu || *main == 0xfu) return false;
    return *axis != *start;
}
// The Dart body around `site`: nearest preceding prologue whose span covers `cover`.
uintptr_t HdrEnclosing(const Image& image, uintptr_t site, uintptr_t cover, size_t* span_out) {
    for (uintptr_t back = 4u; back <= 0x2000u && back <= site; back += 4u) {
        const uintptr_t fn = site - back;
        if (HdrWord(image, fn) != 0xa9bf79fdu || HdrWord(image, fn + 4u) != 0xaa0f03fdu) continue;
        const size_t span = DartBodySpan(image, fn, 0x8000u);
        if (span == 0u || fn + span < cover) return 0u;
        *span_out = span; return fn;
    }
    return 0u;
}
// `ldur/stur dT, [x29, #imm]` (load or store): the frame slot, or false.
bool HdrFrameDouble(uint32_t word, bool load, uint32_t reg, int32_t* slot) {
    if ((word & 0xffe00fe0u) != (load ? 0xfc4003a0u : 0xfc0003a0u) || (word & 31u) != reg) return false;
    *slot = HdrImm9(word);
    return *slot < 0 && (*slot & 7) == 0;
}
// `stur xzr, [xN, #imm]`: an unboxed 8-byte field cleared by a constructor.
bool HdrZeroWide(uint32_t word, uint32_t base, uint32_t* field) {
    if ((word & 0xffe00c1fu) != 0xf800001fu || HdrStoreBase(word) != base) return false;
    const int32_t value = HdrImm9(word);
    if (value < 7 || (value & 3) != 3) return false;
    *field = static_cast<uint32_t>(value); return true;
}
// The card builds its gap SizedBox from the spilled gap: a load of `slot`, a boxed
// Double of it, then an allocation of `sizedbox`, all within a few words.
bool HdrCardGap(const Image& image, uintptr_t fn, size_t span, int32_t slot, uint32_t sizedbox) {
    for (uintptr_t pc = fn; pc + 4u < fn + span; pc += 4u) {
        const uint32_t load = HdrWord(image, pc);
        int32_t at = 0;
        if ((load & 0xffe00fe0u) != 0xfc4003a0u || !HdrFrameDouble(load, true, load & 31u, &at) || at != slot) continue;
        bool boxed = false;
        for (uintptr_t next = pc + 4u; next < pc + 128u && next < fn + span; next += 4u) {
            const uint32_t word = HdrWord(image, next);
            if ((word & 0xffe00c1fu) == (0xfc000000u | (load & 31u)) && HdrImm9(word) == 7) boxed = true;
            uint32_t cid = 0u;
            if (boxed && (word & 0xfc000000u) == 0x94000000u && HdrAllocatedCid(image, next, &cid) && cid == sizedbox) return true;
        }
    }
    return false;
}
// The card reads its spilled icon size somewhere in the body.
bool HdrFrameUse(const Image& image, uintptr_t fn, size_t span, int32_t slot) {
    for (uintptr_t pc = fn; pc < fn + span; pc += 4u) {
        const uint32_t word = HdrWord(image, pc);
        int32_t at = 0;
        if ((word & 0xffe00fe0u) == 0xfc4003a0u && HdrFrameDouble(word, true, word & 31u, &at) && at == slot) return true;
    }
    return false;
}
// No branch of the enclosing body may land inside the three replaced words after the first.
bool HdrPrivate(const Image& image, uintptr_t fn, size_t span, uintptr_t hook) {
    for (uintptr_t pc = fn; pc < fn + span; pc += 4u) {
        uintptr_t target = 0u;
        if (DecodeLocalBranch(pc, HdrWord(image, pc), &target) && target > hook && target < hook + 16u) return false;
    }
    return true;
}
// Every Row construction contributes the pool slot it stores as mainAxisAlignment.
// The most frequent eight distinct non-start slots are kept; the shim identifies
// `center` among them by class and index at run time.
bool HdrCenterCandidates(const Image& image, uint32_t axis, uint32_t start, uint32_t main,
                         RecentsHeaderLayout* out) {
    constexpr size_t kTrack = 32u;
    uint32_t slots[kTrack]{}, counts[kTrack]{}; size_t tracked = 0u;
    for (size_t index = 0; index < image.load_count; ++index) {
        const LoadSegment& load = image.loads[index];
        if ((load.flags & (kFlagRead | kFlagExec)) != (kFlagRead | kFlagExec)) continue;
        for (uintptr_t pc = (load.start + 3u) & ~uintptr_t{3}; pc + 20u <= load.end; pc += 4u) {
            uint32_t dest = 0u, slot = 0u, words = 0u;
            if (!HdrPoolLoad(image, pc, &dest, &slot, &words) || slot != axis) continue;
            const uint32_t axis_store = HdrWord(image, pc + words * 4u);
            if (HdrStoreValue(axis_store) != dest || HdrImm9(axis_store) != 0xf) continue;
            const uintptr_t next = pc + (words + 1u) * 4u;
            uint32_t value_dest = 0u, value = 0u, value_words = 0u;
            if (!HdrPoolLoad(image, next, &value_dest, &value, &value_words)) continue;
            const uint32_t main_store = HdrWord(image, next + value_words * 4u);
            if (HdrStoreValue(main_store) != value_dest || HdrStoreBase(main_store) != HdrStoreBase(axis_store) ||
                HdrImm9(main_store) != static_cast<int32_t>(main) || value == start || value == axis) continue;
            size_t at = 0u;
            while (at < tracked && slots[at] != value) ++at;
            if (at == tracked) {
                if (tracked == kTrack) continue;
                slots[tracked++] = value;
            }
            ++counts[at];
        }
    }
    out->center_count = 0u;
    for (size_t taken = 0; taken < kRecentsHeaderCenterCandidates && taken < tracked; ++taken) {
        size_t best = tracked;
        for (size_t at = 0; at < tracked; ++at)
            if (counts[at] != 0u && (best == tracked || counts[at] > counts[best])) best = at;
        if (best == tracked) break;
        out->center_pools[out->center_count++] = slots[best];
        counts[best] = 0u;
    }
    return out->center_count != 0u;
}

// The shim reads `_Enum.index` as a raw int64 at +7. Accept only an image compiled
// with unboxed int fields, shown by the getter shape that boxes one on read:
// `ldur xV, [xO, #7]; sbfiz xS, xV, #1, #31; cmp xV, xS, asr #1`. This is image-wide
// evidence. The shim's own check pins the enum: `start` must read a full zero
// int64 there, which a boxed layout (Smi then `_name`) never does.
bool HdrUnboxedEnumIndex(const Image& image) {
    for (size_t index = 0; index < image.load_count; ++index) {
        const LoadSegment& load = image.loads[index];
        if ((load.flags & (kFlagRead | kFlagExec)) != (kFlagRead | kFlagExec)) continue;
        for (uintptr_t pc = (load.start + 3u) & ~uintptr_t{3}; pc + 12u <= load.end; pc += 4u) {
            const uint32_t load_word = HdrWord(image, pc);
            if ((load_word & 0xfffffc00u) != 0xf8407000u) continue;  // ldur x, [x, #7]
            const uint32_t value = load_word & 31u;
            const uint32_t box = HdrWord(image, pc + 4u);
            if ((box & 0xfffffc00u) != 0x937f7800u || ((box >> 5u) & 31u) != value) continue;  // sbfiz #1, #31
            const uint32_t check = HdrWord(image, pc + 8u);
            if (check == (0xeb80041fu | (box & 31u) << 16u | value << 5u)) return true;  // cmp xV, xS, asr #1
        }
    }
    return false;
}

bool DecodeHeader(const Image& image, uintptr_t card, uintptr_t flight, uintptr_t empty, RecentsHeaderLayout* out) {
    if (!out || !HdrMatch(image, card, kCardTailPattern) || !HdrMatch(image, flight, kFlightTailPattern) ||
        !HdrMatch(image, empty, kEmptyReturnPattern)) return false;
    RecentsHeaderLayout layout{};
    uint32_t card_axis = 0u, card_start = 0u, card_main = 0u, flight_axis = 0u, flight_start = 0u, flight_main = 0u;
    uint32_t card_row = 0u, flight_row = 0u;
    uint32_t inner_axis = 0u, inner_start = 0u, inner_main = 0u, inner_row = 0u;
    if (!HdrRowAlignment(image, card, kCardAxis, kCardAxis + 1u, kCardStart, kCardMain, 0u, &card_axis, &card_start, &card_main) ||
        !HdrRowAlignment(image, flight, kFlightAxis, kFlightAxis + 1u, kFlightStart, kFlightMain, 0u,
                         &flight_axis, &flight_start, &flight_main) ||
        !HdrRowAlignment(image, flight, kFlightInnerAxis, kFlightInnerAxisStore, kFlightInnerStart, kFlightInnerMain,
                         HdrStoreBase(HdrWord(image, flight + kFlightInnerAxisStore * 4u)), &inner_axis, &inner_start, &inner_main) ||
        card_axis != flight_axis || card_start != flight_start || card_main != flight_main ||
        inner_axis != card_axis || inner_start != card_start || inner_main != card_main) return false;
    // The inner Row keeps its children in the same field the hooked tail stores.
    const uint32_t inner_children = HdrWord(image, flight + kFlightInnerChildren * 4u);
    if (HdrImm9(inner_children) != 0xb || HdrStoreValue(inner_children) == 32u ||
        HdrStoreBase(inner_children) != HdrStoreBase(HdrWord(image, flight + kFlightInnerAxisStore * 4u))) return false;
    if (!HdrAllocatedCid(image, card + kCardRowAlloc * 4u, &card_row) ||
        !HdrAllocatedCid(image, flight + kFlightRowAlloc * 4u, &flight_row) || card_row != flight_row ||
        !HdrAllocatedCid(image, flight + kFlightInnerAlloc * 4u, &inner_row) || inner_row != card_row ||
        !HdrAllocatedCid(image, flight + kFlightFlexAlloc * 4u, &layout.flexible_cid) ||
        layout.flexible_cid == card_row) return false;
    // Flexible(child: inner Row): the store of the inner Row into the Flexible.
    const uint32_t child_store = HdrWord(image, flight + kFlightFlexChild * 4u);
    if (!HdrField(child_store, &layout.flexible_child_field) || layout.flexible_child_field == 0x13u ||
        layout.flexible_child_field == 0x1bu) return false;
    uint32_t empty_dest = 0u, empty_words = 0u;
    if (!HdrPoolLoad(image, empty + kEmptyLoad * 4u, &empty_dest, &layout.empty_pool, &empty_words) ||
        empty_dest != 0u || empty_words != 1u) return false;
    // The empty return opens the same body as the card tail; both tails are
    // reached only by straight-line code within their bodies.
    layout.card_hook = card + kCardHook * 4u;
    layout.flight_hook = flight + kFlightHook * 4u;
    size_t card_span = 0u, flight_span = 0u, empty_span = 0u;
    // The empty site is the card builder's own entry.
    const uintptr_t card_fn = HdrEnclosing(image, card, layout.card_hook + 16u, &card_span);
    const uintptr_t empty_fn = empty;
    empty_span = DartBodySpan(image, empty, 0x8000u);
    const uintptr_t flight_fn = HdrEnclosing(image, flight, layout.flight_hook + 16u, &flight_span);
    if (!card_fn || card_fn != empty_fn || empty_span != card_span || !flight_fn || flight_fn == card_fn ||
        !HdrPrivate(image, card_fn, card_span, layout.card_hook) ||
        !HdrPrivate(image, flight_fn, flight_span, layout.flight_hook)) return false;
    // Text centring: the icon size and gap frame slots of both builders, the gap
    // SizedBox and its boxed Double, and Flex.spacing (an unboxed double).
    if (!HdrFrameDouble(HdrWord(image, empty + kEmptyGapSpill * 4u), false, 0u, &layout.card_gap_slot) ||
        !HdrFrameDouble(HdrWord(image, empty + kEmptyIconSpill * 4u), false, 1u, &layout.card_icon_slot) ||
        layout.card_gap_slot == layout.card_icon_slot ||
        !HdrFrameDouble(HdrWord(image, flight + kFlightIconLoad * 4u), true, 0u, &layout.flight_icon_slot) ||
        HdrImm9(HdrWord(image, flight + kFlightIconStore * 4u)) != 0xf ||
        !HdrFrameDouble(HdrWord(image, flight + kFlightGapLoad * 4u), true, 0u, &layout.flight_gap_slot) ||
        layout.flight_gap_slot == layout.flight_icon_slot) return false;
    const uint32_t tag_lo = HdrWord(image, flight + kFlightDoubleTag * 4u);
    const uint32_t tag_hi = HdrWord(image, flight + (kFlightDoubleTag + 1u) * 4u);
    layout.double_cid = (HdrMovz(tag_hi) << 16u | HdrMovz(tag_lo)) >> 12u;
    if (HdrImm9(HdrWord(image, flight + kFlightDoubleStore * 4u)) != 7 ||
        !HdrAllocatedCid(image, flight + kFlightGapAlloc * 4u, &layout.sizedbox_cid) ||
        !HdrField(HdrWord(image, flight + kFlightGapWidth * 4u), &layout.sizedbox_width_field) ||
        layout.double_cid == 0u || layout.sizedbox_cid == card_row || layout.sizedbox_cid == layout.flexible_cid ||
        layout.double_cid == card_row || layout.double_cid == layout.flexible_cid ||
        layout.double_cid == layout.sizedbox_cid) return false;
    uint32_t card_spacing = 0u, inner_spacing = 0u, outer_spacing = 0u;
    if (!HdrZeroWide(HdrWord(image, card + kCardSpacing * 4u), 0u, &card_spacing) ||
        !HdrZeroWide(HdrWord(image, flight + kFlightInnerSpacing * 4u),
                     HdrStoreBase(HdrWord(image, flight + kFlightInnerAxisStore * 4u)), &inner_spacing) ||
        !HdrZeroWide(HdrWord(image, flight + kFlightSpacing * 4u), 0u, &outer_spacing) ||
        card_spacing != inner_spacing || card_spacing != outer_spacing || card_spacing == card_main ||
        card_spacing == 0xbu || card_spacing == 0xfu) return false;
    layout.spacing_field = card_spacing;
    if (!HdrCardGap(image, card_fn, card_span, layout.card_gap_slot, layout.sizedbox_cid) ||
        !HdrFrameUse(image, card_fn, card_span, layout.card_icon_slot)) return false;
    layout.row_cid = card_row;
    layout.main_field = card_main;
    layout.start_pool = card_start;
    if (layout.empty_pool == layout.start_pool ||
        !HdrCenterCandidates(image, card_axis, card_start, card_main, &layout) ||
        !HdrUnboxedEnumIndex(image)) return false;
    *out = layout;
    return true;
}

const SiteSpec kRecentsHeaderSites[] = {
    {"card_header_tail", kCardTailPattern, nullptr, true, kHdrHookVerify, kCardHook * 4u},
    {"flight_header_tail", kFlightTailPattern, nullptr, true, kHdrHookVerify, kFlightHook * 4u},
    {"icon_layout_empty", kEmptyReturnPattern, nullptr, true, kEmptyReturnPattern, 0u},
};
}  // namespace

bool DecodeRecentsHeaderLayout(const Image& image, uintptr_t card, uintptr_t flight, uintptr_t empty,
                               RecentsHeaderLayout* out) {
    return DecodeHeader(image, card, flight, empty, out);
}
const TargetSpec kRecentsHeaderTarget{"recents_header", "libapp.so", kRecentsHeaderSites, 3u};
