// SPDX-License-Identifier: Apache-2.0
// Desktop workspace loop scrolling. NoSwipeRightAtFirstPagePhysics builds the
// out-of-range spring after _tryReverseFlingSimulation declines: the target is
// maxScrollExtent past the last page, otherwise minScrollExtent. The rule hooks
// that choice. The host's own user-driven-scroll predicate supplies the
// activity field and class IDs, PageController.createScrollPosition supplies
// the position class. Every field, class ID and branch comes from this image.
namespace {
constexpr uint32_t kLoopFull = 0xffffffffu;
constexpr uint32_t kLoopImm9 = 0xffe00fffu;   // ldur/stur: masked signed displacement
constexpr uint32_t kLoopCall = 0xfc000000u;   // bl
constexpr uint32_t kLoopCond = 0xff00001fu;   // b.cond: masked target
constexpr uint32_t kLoopMovzMask = 0xffe0001fu;   // movz: masked immediate

// From `bl _tryReverseFlingSimulation` to the velocity read of the spring.
constexpr uint32_t kLoopBlock[] = {
    0x94000000u, 0x6b16001fu, 0x54000080u, 0xaa1d03efu, 0xa8c179fdu, 0xd65f03c0u,
    0xf85e83a0u, 0xb8413001u, 0x8b1c8021u, 0xb843f022u, 0x8b1c8042u, 0x6b16005fu,
    0x54000000u, 0xb8433023u, 0x8b1c8063u, 0x6b16007fu, 0x54000000u, 0xfc407040u,
    0xfc1d03a0u, 0xfc407061u, 0x1e612000u, 0x540000ccu, 0xb842f022u, 0x8b1c8042u,
    0x6b16005fu, 0x54000000u, 0xfc407041u, 0xfc1d83a1u, 0xb8417001u, 0x8b1c8021u,
    0xfc407022u,
};
constexpr uint32_t kLoopBlockMask[] = {
    kLoopCall, kLoopFull, kLoopFull, kLoopFull, kLoopFull, kLoopFull,
    kLoopImm9, kLoopImm9, kLoopFull, kLoopImm9, kLoopFull, kLoopFull,
    kLoopCond, kLoopImm9, kLoopFull, kLoopFull, kLoopCond, kLoopFull,
    kLoopImm9, kLoopFull, kLoopFull, kLoopFull, kLoopImm9, kLoopFull,
    kLoopFull, kLoopCond, kLoopFull, kLoopImm9, kLoopImm9, kLoopFull,
    kLoopFull,
};
static_assert(sizeof(kLoopBlock) == sizeof(kLoopBlockMask));
constexpr size_t kLoopMetrics = 7u, kLoopPixels = 9u, kLoopMaxLoad = 13u;
constexpr size_t kLoopHook = 20u;        // fcmp d0, d1
static_assert(kLoopHook * 4u == kWorkspaceLoopHookDelta);
constexpr size_t kLoopMinLoad = 22u, kLoopTarget = 27u, kLoopVelocity = 28u;
const size_t kLoopEqBranches[] = {12u, 16u, 25u};

// WorkspaceGetxController._isUserDrivenScroll: positions.single._activity is
// DragScrollActivity or BallisticScrollActivity. Only the drag class is a user
// release; goBallistic below proves which of the two is ballistic.
constexpr uint32_t kUserDriven[] = {
    0xa9bf79fdu, 0xaa0f03fdu, 0xb843b041u, 0x8b1c8021u, 0xb840b020u, 0x350000a0u,
    0x9100c2c0u, 0xaa1d03efu, 0xa8c179fdu, 0xd65f03c0u, 0x94000000u, 0xb8467001u,
    0x8b1c8021u, 0xf85ff022u, 0xd34c7c42u, 0xd2800011u, 0xeb11005fu, 0x54000061u,
    0x910082c0u, 0x14000007u, 0xd2800011u, 0xeb11005fu, 0x910082d0u, 0x9100c2d1u,
    0x9a910201u, 0xaa0103e0u, 0xaa1d03efu, 0xa8c179fdu, 0xd65f03c0u,
};
constexpr uint32_t kUserDrivenMask[] = {
    kLoopFull, kLoopFull, kLoopImm9, kLoopFull, kLoopImm9, kLoopFull,
    kLoopFull, kLoopFull, kLoopFull, kLoopFull, kLoopCall, kLoopImm9,
    kLoopFull, kLoopFull, kLoopFull, kLoopMovzMask, kLoopFull, kLoopFull,
    kLoopFull, kLoopFull, kLoopMovzMask, kLoopFull, kLoopFull, kLoopFull,
    kLoopFull, kLoopFull, kLoopFull, kLoopFull, kLoopFull,
};
static_assert(sizeof(kUserDriven) == sizeof(kUserDrivenMask));
constexpr size_t kUserActivity = 11u, kUserFirstCid = 15u, kUserSecondCid = 20u;

// ScrollPositionWithSingleContext.goBallistic after the physics call: the
// out-of-range test, the current _activity read, then the BallisticScrollActivity
// allocation handed to beginActivity.
constexpr uint32_t kGoBallistic[] = {
    0x94000000u, 0x36200000u, 0xf85f83a2u, 0xb8467041u, 0x8b1c8021u, 0x6b16003fu,
    0x54000061u, 0xaa1603e0u, 0x14000006u, 0xf85ff020u, 0xd34c7c00u, 0xd100001eu,
    0xf87e7abeu, 0xd63f03c0u, 0x6b16001fu, 0x54000081u, 0x910082c0u, 0x14000002u,
    0x9100c2c0u, 0xaa0003e6u, 0xf81e03a6u, 0x94000000u, 0xaa0003e1u, 0xf85f83a2u,
    0xf85e83a3u, 0xf85f03a5u, 0xf85e03a6u, 0xf81f03a0u, 0x94000000u, 0xf85f83a1u,
    0xf85f03a2u, 0x94000000u,
};
constexpr uint32_t kGoBallisticMask[] = {
    kLoopCall, 0xfff8001fu, kLoopImm9, kLoopImm9, kLoopFull, kLoopFull,
    kLoopFull, kLoopFull, kLoopFull, kLoopFull, kLoopFull, 0xffc003ffu,
    kLoopFull, kLoopFull, kLoopFull, kLoopFull, kLoopFull, kLoopFull,
    kLoopFull, kLoopFull, kLoopImm9, kLoopCall, kLoopFull, kLoopImm9,
    kLoopImm9, kLoopImm9, kLoopImm9, kLoopImm9, kLoopCall, kLoopImm9,
    kLoopImm9, kLoopCall,
};
static_assert(sizeof(kGoBallistic) == sizeof(kGoBallisticMask));
constexpr size_t kBallisticActivity = 3u, kBallisticAllocate = 21u;

// PageController.createScrollPosition: reads the controller's viewport
// fraction behind a class-ID test, then allocates the page position.
constexpr uint32_t kPositionFactory[] = {
    0xa9bf79fdu, 0xaa0f03fdu, 0xd100a1efu, 0xaa0203e6u, 0xf81f03a2u, 0xaa0303e2u,
    0xf81e83a3u, 0xf81e03a5u, 0xf843f023u, 0xf81f83a3u, 0xf85ff020u, 0xd34c7c00u,
    0xd2800011u, 0xeb11001fu, 0x54000061u, 0xfc40b020u, 0x14000002u, 0xfc403020u,
    0xfc1d83a0u, 0x94000000u, 0xaa0003e1u, 0xf85e83a2u, 0xf85f83a3u, 0xf85e03a5u,
    0xf85f03a6u, 0xfc5d83a0u, 0xf81f03a0u, 0x94000000u, 0xf85f03a0u, 0xaa1d03efu,
    0xa8c179fdu, 0xd65f03c0u,
};
constexpr uint32_t kPositionFactoryMask[] = {
    kLoopFull, kLoopFull, kLoopFull, kLoopFull, kLoopFull, kLoopFull,
    kLoopFull, kLoopFull, kLoopImm9, kLoopFull, kLoopFull, kLoopFull,
    kLoopMovzMask, kLoopFull, kLoopFull, kLoopImm9, kLoopFull, kLoopImm9,
    kLoopFull, kLoopCall, kLoopFull, kLoopFull, kLoopFull, kLoopFull,
    kLoopFull, kLoopFull, kLoopFull, kLoopCall, kLoopFull, kLoopFull,
    kLoopFull, kLoopFull,
};
static_assert(sizeof(kPositionFactory) == sizeof(kPositionFactoryMask));
constexpr size_t kFactoryControllerCid = 12u, kFactoryAllocate = 19u;

// Inside _tryReverseFlingSimulation: page extent = viewportDimension * fraction.
constexpr uint32_t kViewportRead[] = {
    0xb8400260u, 0x8b1c8000u, 0xb8400001u, 0x8b1c8021u, 0x6b16003fu, 0x54000000u,
    0xfc407022u, 0x1e610843u,
};
constexpr uint32_t kViewportReadMask[] = {
    kLoopImm9, kLoopFull, kLoopImm9, kLoopFull, kLoopFull, kLoopCond, kLoopFull, kLoopFull,
};
static_assert(sizeof(kViewportRead) == sizeof(kViewportReadMask));

const BytePattern kLoopBlockPattern{reinterpret_cast<const uint8_t*>(kLoopBlock),
    reinterpret_cast<const uint8_t*>(kLoopBlockMask), sizeof(kLoopBlock)};
const BytePattern kUserDrivenPattern{reinterpret_cast<const uint8_t*>(kUserDriven),
    reinterpret_cast<const uint8_t*>(kUserDrivenMask), sizeof(kUserDriven)};
const BytePattern kPositionFactoryPattern{reinterpret_cast<const uint8_t*>(kPositionFactory),
    reinterpret_cast<const uint8_t*>(kPositionFactoryMask), sizeof(kPositionFactory)};
const BytePattern kGoBallisticPattern{reinterpret_cast<const uint8_t*>(kGoBallistic),
    reinterpret_cast<const uint8_t*>(kGoBallisticMask), sizeof(kGoBallistic)};
const BytePattern kViewportReadPattern{reinterpret_cast<const uint8_t*>(kViewportRead),
    reinterpret_cast<const uint8_t*>(kViewportReadMask), sizeof(kViewportRead)};
// The four words the inline hook replaces: fcmp, b.gt, the min load and its decompression.
const BytePattern kLoopHookVerify{reinterpret_cast<const uint8_t*>(kLoopBlock + kLoopHook),
    reinterpret_cast<const uint8_t*>(kLoopBlockMask + kLoopHook), 16u};

uint32_t LoopWord(const Image& image, uintptr_t at) {
    uint32_t word = 0u; return ReadInsn(image, at, &word) ? word : 0u;
}
bool LoopMatch(const Image& image, uintptr_t at, const BytePattern& pattern) {
    return Contains(image, at, pattern.size, kFlagRead | kFlagExec) &&
        MatchPatternAtAddress(reinterpret_cast<uintptr_t>(image.base) + at, pattern);
}
// Signed ldur/stur displacement. Compressed fields are tagged (offset & 3 == 3).
int32_t LoopImm9(uint32_t word) {
    int32_t value = static_cast<int32_t>((word >> 12u) & 0x1ffu);
    return value & 0x100 ? value - 0x200 : value;
}
bool LoopField(uint32_t word, uint32_t* out) {
    const int32_t value = LoopImm9(word);
    if (value < 7 || (value & 3) != 3) return false;
    *out = static_cast<uint32_t>(value); return true;
}
uint32_t LoopMovz(uint32_t word) { return (word >> 5u) & 0xffffu; }
// Class ID of an allocation stub `movz x2, #lo; movk x2, #hi, lsl #16; b <allocate>`.
bool LoopAllocatedCid(const Image& image, uintptr_t call, uint32_t* cid) {
    uintptr_t stub = 0u; uint32_t allocate[3]{};
    if (!DecodeBlTarget(call, LoopWord(image, call), &stub) || !ReadInsns(image, stub, allocate, 3u) ||
        (allocate[0] & 0xffe0001fu) != 0xd2800002u || (allocate[1] & 0xffe0001fu) != 0xf2a00002u ||
        (allocate[2] & 0xfc000000u) != 0x14000000u) return false;
    *cid = (LoopMovz(allocate[1]) << 16u | LoopMovz(allocate[0])) >> 12u;
    return *cid != 0u;
}

// The enclosing Dart body: the nearest preceding frame prologue whose body
// spans the block. No branch of that body may land inside the hooked words.
bool LoopWindowIsPrivate(const Image& image, uintptr_t block, uintptr_t hook) {
    for (uintptr_t back = 4u; back <= 0x1000u && back <= block; back += 4u) {
        const uintptr_t fn = block - back;
        if (LoopWord(image, fn) != 0xa9bf79fdu || LoopWord(image, fn + 4u) != 0xaa0f03fdu) continue;
        const size_t span = DartBodySpan(image, fn, 0x4000u);
        if (span == 0u || fn + span < block + sizeof(kLoopBlock)) return false;
        for (uintptr_t pc = fn; pc < fn + span; pc += 4u) {
            uintptr_t target = 0u;
            if (DecodeLocalBranch(pc, LoopWord(image, pc), &target) && target > hook && target < hook + 16u) return false;
        }
        return true;
    }
    return false;
}

bool DecodeLoop(const Image& image, uintptr_t block, uintptr_t user, uintptr_t factory,
                uintptr_t ballistic, WorkspaceLoopLayout* out) {
    if (!out || !LoopMatch(image, block, kLoopBlockPattern) || !LoopMatch(image, user, kUserDrivenPattern) ||
        !LoopMatch(image, factory, kPositionFactoryPattern) || !LoopMatch(image, ballistic, kGoBallisticPattern)) return false;
    const auto word = [&](size_t index) { return LoopWord(image, block + index * 4u); };
    uint32_t metrics = 0u, pixels = 0u, max = 0u, min = 0u, velocity = 0u;
    if (!LoopField(word(kLoopMetrics), &metrics) || !LoopField(word(kLoopPixels), &pixels) ||
        !LoopField(word(kLoopMaxLoad), &max) || !LoopField(word(kLoopMinLoad), &min) ||
        !LoopField(word(kLoopVelocity), &velocity)) return false;
    // ScrollPosition declares min/max extents adjacently, then pixels and viewportDimension.
    if (max != min + 4u || pixels <= max || metrics == velocity) return false;
    // The null checks leave the block for out-of-line throw stubs.
    for (size_t index : kLoopEqBranches) {
        uintptr_t target = 0u;
        if (!DecodeTestBranchTarget(block + index * 4u, word(index), &target) ||
            target < block + sizeof(kLoopBlock)) return false;
    }
    const uintptr_t hook = block + kLoopHook * 4u;
    if (!LoopWindowIsPrivate(image, block, hook)) return false;

    // viewportDimension is the field after pixels; its reader in the reverse
    // fling helper must agree.
    uintptr_t reverse = 0u;
    if (!DecodeBlTarget(block, word(0), &reverse)) return false;
    const size_t reverse_span = DartBodySpan(image, reverse, 0x2000u);
    if (reverse_span == 0u) return false;
    uintptr_t viewport_at = 0u; uint32_t viewport_hits = 0u;
    for (uintptr_t pc = reverse; pc + sizeof(kViewportRead) <= reverse + reverse_span; pc += 4u) {
        if (LoopMatch(image, pc, kViewportReadPattern)) { viewport_at = pc; ++viewport_hits; }
    }
    uint32_t viewport = 0u;
    if (viewport_hits != 1u || !LoopField(LoopWord(image, viewport_at + 8u), &viewport) ||
        viewport != pixels + 4u) return false;

    uint32_t activity = 0u, ballistic_activity = 0u, ballistic_cid = 0u;
    const uint32_t drag = LoopMovz(LoopWord(image, user + kUserFirstCid * 4u));
    const uint32_t second = LoopMovz(LoopWord(image, user + kUserSecondCid * 4u));
    if (!LoopField(LoopWord(image, user + kUserActivity * 4u), &activity) || activity <= viewport ||
        drag == 0u || second == 0u || drag == second) return false;
    // goBallistic reads the same _activity field and allocates the predicate's
    // second class, so the first one is the drag activity.
    if (!LoopField(LoopWord(image, ballistic + kBallisticActivity * 4u), &ballistic_activity) ||
        ballistic_activity != activity ||
        !LoopAllocatedCid(image, ballistic + kBallisticAllocate * 4u, &ballistic_cid) ||
        ballistic_cid != second) return false;

    // The factory's allocation stub carries the position's class ID; the
    // controller class it tests is the one this physics block also tests.
    uint32_t position = 0u;
    if (!LoopAllocatedCid(image, factory + kFactoryAllocate * 4u, &position)) return false;
    const uint32_t controller = LoopMovz(LoopWord(image, factory + kFactoryControllerCid * 4u));
    if (controller == 0u || position == controller || position == drag || position == second) return false;
    bool tests_controller = false;
    for (uintptr_t pc = block + sizeof(kLoopBlock); pc < block + 0x1000u && !tests_controller; pc += 4u) {
        const uint32_t movz = LoopWord(image, pc);
        tests_controller = (movz & 0xffe0001fu) == 0xd2800011u && LoopMovz(movz) == controller &&
            (LoopWord(image, pc + 4u) & 0xfffffc1fu) == 0xeb11001fu;
    }
    if (!tests_controller) return false;

    *out = {hook, hook + 16u, block + kLoopTarget * 4u, min, viewport, velocity, activity, drag, second, position};
    return true;
}

const SiteSpec kWorkspaceLoopSites[] = {
    {"overscroll_target", kLoopBlockPattern, nullptr, true, kLoopHookVerify, kLoopHook * 4u},
    {"user_driven", kUserDrivenPattern, nullptr, true, kUserDrivenPattern, 0u},
    {"page_position", kPositionFactoryPattern, nullptr, true, kPositionFactoryPattern, 0u},
    {"go_ballistic", kGoBallisticPattern, nullptr, true, kGoBallisticPattern, 0u},
};
}  // namespace

bool DecodeWorkspaceLoopLayout(const Image& image, uintptr_t block, uintptr_t user,
                               uintptr_t factory, uintptr_t ballistic, WorkspaceLoopLayout* out) {
    return DecodeLoop(image, block, user, factory, ballistic, out);
}
const TargetSpec kWorkspaceLoopTarget{"workspace_loop", "libapp.so", kWorkspaceLoopSites, 4u};
