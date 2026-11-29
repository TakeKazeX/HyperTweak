// SPDX-License-Identifier: Apache-2.0
namespace {
// AppIconRemoteClick.handleRemoteClick, laptop-mode folder close. The window
// starts at the laptop-mode gate:
//   ldur x1, [x29, #slot]; bl RxObjectMixin.value; tbnz w0, #4, resume
// followed by the static-field guard and the paired
// Inst.isRegistered/Inst.find<FolderClingGetxController> calls, which share one
// type-argument pool reference. Calls, pool/static slots, frame slots and
// branch offsets are masked; the rest of the block is decoded by role below,
// because its isOpen field read changes shape with the field displacement
// (9239: ldur w1, [x0, #imm]; 801030308: mov x17, #0x103; ldr w1, [x0, x17]).
constexpr uint32_t kFolderLaunchCloseHead[] = {
    0xf85e03a1u, 0x940f03e5u, 0x372006e0u, 0xf9403f40u, 0xf94ef000u,
    0xf9402370u, 0x6b10001fu, 0x54000061u, 0xf97cc762u, 0x941e5b50u,
    0x91402f70u, 0xf941b210u, 0xf90001f0u, 0xf9402b64u, 0x97ced1b2u,
    0x37200540u, 0xf9403f40u, 0xf95c9400u, 0x6b16001fu, 0x540000c1u,
    0x91402f70u, 0xf941b210u, 0xf90001f0u, 0xf9402b64u, 0x97d941a4u,
};
constexpr uint32_t kFolderLaunchCloseHeadMask[] = {
    0xffe00fffu, 0xfc000000u, 0xfff8001fu, 0xffc003ffu, 0xffc003ffu,
    0xffc003ffu, 0xffffffffu, 0xff00001fu, 0xffc003ffu, 0xfc000000u,
    0xffc003ffu, 0xffc003ffu, 0xffc003ffu, 0xffc003ffu, 0xfc000000u,
    0xfff8001fu, 0xffc003ffu, 0xffc003ffu, 0xffffffffu, 0xff00001fu,
    0xffc003ffu, 0xffc003ffu, 0xffc003ffu, 0xffc003ffu, 0xfc000000u,
};
static_assert(sizeof(kFolderLaunchCloseHead) == sizeof(kFolderLaunchCloseHeadMask));
const BytePattern kFolderLaunchClosePattern{
    reinterpret_cast<const uint8_t*>(kFolderLaunchCloseHead),
    reinterpret_cast<const uint8_t*>(kFolderLaunchCloseHeadMask), sizeof(kFolderLaunchCloseHead)};
const SiteSpec kFolderLaunchCloseSites[] = {
    {"remote_click_laptop_gate", kFolderLaunchClosePattern, nullptr, true, kFolderLaunchClosePattern, 0u},
};

constexpr uint32_t kTbnzW0Bit4 = 0x37200000u;  // tbnz w0, #4 (Dart false has bit 4 set)
constexpr uint32_t kTbnzW0Bit4Mask = 0xfff8001fu;
constexpr uint32_t kAddX2X22True = 0x910082c2u;  // add x2, x22, #0x20 -> true
constexpr size_t kHeadWords = sizeof(kFolderLaunchCloseHead) / sizeof(uint32_t);
constexpr size_t kRegisteredTest = 15u;          // tbnz after Inst.isRegistered
constexpr size_t kMaxBlockWords = 128u;

bool IsTbnzW0Bit4(uint32_t w) { return (w & kTbnzW0Bit4Mask) == kTbnzW0Bit4; }
}  // namespace

bool DecodeFolderLaunchCloseGate(const Image& image, uintptr_t site, FolderLaunchCloseGate* out) {
    if (out == nullptr) return false;
    uint32_t head[kHeadWords]{};
    if (!ReadInsns(image, site, head, kHeadWords)) return false;
    uintptr_t rx_value = 0, resume = 0, target = 0;
    const uintptr_t gate = site + 8u;
    if (!DecodeBlTarget(site + 4u, head[1], &rx_value) || !IsTbnzW0Bit4(head[2]) ||
        !DecodeLocalBranch(gate, head[2], &resume) || resume <= gate ||
        resume - gate > kMaxBlockWords * 4u) return false;
    // isRegistered and find use the same FolderClingGetxController type argument,
    // and a missing controller skips straight to the resume point.
    if (head[10] != head[20] || head[11] != head[21] || !IsTbnzW0Bit4(head[kRegisteredTest]) ||
        !DecodeLocalBranch(site + kRegisteredTest * 4u, head[kRegisteredTest], &target) || target != resume)
        return false;
    // Every local branch in the block jumps forward and stays inside it: only
    // the resume point continues the original laptop-mode path.
    uintptr_t open_test = 0;
    size_t open_tests = 0;
    for (uintptr_t at = gate + 4u; at < resume; at += 4u) {
        uint32_t w = 0;
        if (!ReadInsn(image, at, &w)) return false;
        if (!DecodeLocalBranch(at, w, &target)) continue;
        if (target <= at || target > resume) return false;
        // isOpen, after the find call: the controller's Rx<bool> field is read
        // into w1 and passed to the same RxObjectMixin.value as the laptop gate.
        uint32_t call = 0, load = 0;
        uintptr_t callee = 0;
        if (at < site + kHeadWords * 4u || !IsTbnzW0Bit4(w) || target != resume ||
            !ReadInsn(image, at - 4u, &call) || !DecodeBlTarget(at - 4u, call, &callee) || callee != rx_value ||
            !ReadInsn(image, at - 12u, &load)) continue;
        const bool ldur_field = (load & 0xffe00fffu) == 0xb8400001u;    // ldur w1, [x0, #imm]
        const bool indexed_field = load == 0xb8716801u;                  // ldr w1, [x0, x17]
        if (!ldur_field && !indexed_field) continue;
        open_test = at;
        ++open_tests;
    }
    if (open_tests != 1u) return false;
    // The close call ends the block: handleFolderClingClose(controller, true).
    uint32_t close = 0, flag = 0, again[3]{};
    uintptr_t close_target = 0, again_value = 0;
    if (!ReadInsn(image, resume - 4u, &close) || !DecodeBlTarget(resume - 4u, close, &close_target) ||
        !ReadInsn(image, resume - 12u, &flag) || flag != kAddX2X22True || resume - 12u <= open_test)
        return false;
    // The resume point re-reads the same laptop-mode Rx, so after closing the
    // folder the host still chooses its laptop or normal launch by real state.
    if (!ReadInsns(image, resume, again, 3u) || again[0] != head[0] ||
        !DecodeBlTarget(resume + 4u, again[1], &again_value) || again_value != rx_value ||
        !IsTbnzW0Bit4(again[2]) || !DecodeLocalBranch(resume + 8u, again[2], &target) || target <= resume + 8u)
        return false;
    out->gate = gate;
    out->resume = resume;
    out->open_test = open_test;
    out->close_call = resume - 4u;
    out->close_target = close_target;
    return true;
}

const TargetSpec kFolderLaunchCloseTarget{
    "folder_launch_close", "libapp.so", kFolderLaunchCloseSites, 1u};
