// SPDX-License-Identifier: Apache-2.0
// Included in the shared Dart target registry and the runtime rule. Verification matches
// individual instruction roles. Lengths and register assignments are part of the hook ABI.
constexpr uint32_t kCornerFrame = 0xa9bf79fdu; // stp fp, lr, [dart_sp, #-16]!
constexpr uint32_t kCornerSetFrame = 0xaa0f03fdu;
constexpr uint32_t kCornerLoadReceiver = 0xf85f83a0u; // ldur x0, [fp, #-8]
constexpr uint32_t kCornerLoadWidth = 0xfc400001u; // ldur d1, [x0, #imm9]
constexpr uint32_t kCornerSaveDownX = 0xfc000020u; // stur d0, [x1, #imm9], register mask below

bool DecodeCornerAdmission(const Image& image, uintptr_t geometry, BottomCornerLayout* out) {
    uint32_t checks[15]{};
    if (!ReadInsns(image, geometry, checks, 15u)) return false;
    // The down handler compares X to both corner edges, with a Y bound in
    // between. Decode the width field from the same object passed to the gate.
    if ((checks[0] & 0xffe00fffu) != (kCornerLoadWidth & 0xffe00fffu) ||
        checks[2] != 0x6e231c63u || checks[3] != 0x1e622060u ||
        checks[7] != 0xfc5e03a3u || checks[8] != 0x1e632040u ||
        checks[10] != 0x1e623824u || checks[11] != 0x1e642060u) return false;
    uintptr_t regular = 0;
    // The edit-mode check is a separate path; leave it under host control.
    uint32_t edit[5]{};
    uintptr_t edit_check = 0;
    if (!DecodeLocalBranch(geometry + 36u, checks[9], &edit_check) ||
        !ReadInsns(image, edit_check, edit, 5u) || !IsBl(edit[3]) ||
        (edit[4] & 0xfff8001fu) != 0x37200000u ||
        !DecodeLocalBranch(edit_check + 16u, edit[4], &regular) ||
        regular <= edit_check || regular - edit_check > 0x100u) return false;

    uint32_t entry[13]{};
    if (!ReadInsns(image, regular, entry, 13u) || entry[0] != kCornerLoadReceiver ||
        entry[1] != 0xfc5e03a0u || entry[2] != 0xfc5d83a1u || !IsBl(entry[4]) ||
        (entry[5] & 0xfff8001fu) != 0x36200000u ||
        entry[6] != 0x9100c2c0u || entry[7] != 0xaa1d03efu ||
        entry[8] != 0xa8c179fdu || entry[9] != 0xd65f03c0u ||
        entry[10] != 0xf85f83a2u || entry[12] != 0xfc5e03a0u) return false;
    uintptr_t accepted = 0;
    if (!DecodeLocalBranch(regular + 20u, entry[5], &accepted) || accepted != regular + 40u) return false;

    uint32_t save[18]{};
    if (!ReadInsns(image, accepted, save, 18u) || save[13] != 0xf85f83a1u ||
        save[15] != 0xfc5e03a0u ||
        (save[16] & 0xffe00fffu) != (kCornerSaveDownX & 0xffe00fffu)) return false;
    const uint32_t width = (checks[0] >> 12u) & 0x1ffu;
    const uint32_t x = (save[16] >> 12u) & 0x1ffu;
    if (width >= 0x100u || x >= 0x100u || width == x || (width & 7u) != 7u || (x & 7u) != 3u) return false;
    *out = {regular + 20u, 0, accepted, x, width};
    return true;
}

// Values are Dart Smis here; the compiled wrapper's argument registers are
// ignored because AOT constant-folded both values into these stores.
constexpr uint32_t kCornerSerializeWords[] = {0xd2800041u, 0xb8013061u, 0xd28014c1u, 0xb8017061u};
constexpr uint32_t kCornerWrapperWords[] = {0x8b1c8000u, 0xaa0003e1u, 0xd2800022u, 0xd2800a63u};

bool DecodeCornerDispatch(const Image& image, uintptr_t arguments, uint32_t down_x, uintptr_t* out) {
    uint32_t code[17]{};
    if (arguments < 0x38u || !ReadInsns(image, arguments - 0x38u, code, 17u) ||
        code[0] != kCornerFrame || code[1] != kCornerSetFrame ||
        code[13] != 0xb8413020u || code[14] != 0x8b1c8000u ||
        code[15] != 0xaa0003e1u || code[16] != 0xd2800022u) return false;
    uintptr_t wrapper = arguments - 0x38u;
    uintptr_t bridge = 0;
    uint32_t call = 0;
    if (!ReadInsn(image, arguments + 16u, &call) ||
        !DecodeBlTarget(arguments + 16u, call, &bridge)) return false;

    // Confirm both fixed integer arguments flow to the bridge's serialized
    // request, and the wrapper is called only from the recognized move path.
    uint32_t serialization[15]{};
    if (!ReadInsns(image, bridge, serialization, 15u) ||
        serialization[0] != kCornerFrame || serialization[1] != kCornerSetFrame ||
        serialization[7] != 0xaa0003e3u ||
        memcmp(serialization + 11, kCornerSerializeWords, sizeof(kCornerSerializeWords)) != 0) return false;
    size_t callers = 0;
    for (size_t i = 0; i < image.load_count; ++i) {
        const auto& range = image.loads[i];
        if ((range.flags & kFlagExec) == 0) continue;
        for (uintptr_t pc = (range.start + 3u) & ~uintptr_t{3}; pc + 4u <= range.end; pc += 4u) {
            uint32_t insn;
            memcpy(&insn, image.base + pc, sizeof(insn));
            uintptr_t target = 0;
            if (!IsBl(insn) || !DecodeBlTarget(pc, insn, &target) || target != wrapper) continue;
            uint32_t tail[5]{};
            if (pc < 12u || !ReadInsns(image, pc - 12u, tail, 5u) ||
                tail[0] != 0xb802b002u || tail[1] != 0xb8017001u ||
                !IsBl(tail[2]) || (tail[4] & 0xfc000000u) != 0x14000000u) return false;
            // x29[-8] is a live spill of the recognizer (‘this’) in the caller.
            uintptr_t current = pc - 12u;
            uint32_t frame[8]{};
            while (current >= pc - 0x160u) {
                if (!ReadInsns(image, current, frame, 8u)) return false;
                if (frame[0] == kCornerFrame && frame[1] == kCornerSetFrame) break;
                current -= 4u;
            }
            if (current < pc - 0x160u || frame[3] != 0xaa0103e3u || frame[4] != 0xf81f83a1u ||
                (frame[6] & 0xffe00fffu) != 0xfc400060u ||
                ((frame[6] >> 12u) & 0x1ffu) != down_x ||
                frame[7] != 0xfc1e03a0u) return false;
            ++callers;
        }
    }
    if (callers != 1u) return false;
    *out = bridge + 11u * sizeof(uint32_t);
    return true;
}

constexpr uint32_t kCornerGeometryAnchor[] = {0x6e231c63u, 0x1e622060u};
// Three fixed argument writes precede the FRB call. The admission site has a
// relocation-sensitive conditional, followed by a complete stock false return.
constexpr uint32_t kCornerAdmissionWords[] = {0x36200000u, 0x9100c2c0u, 0xaa1d03efu, 0xa8c179fdu};
constexpr uint32_t kCornerAdmissionMask[] = {0xfff8001fu, 0xffffffffu, 0xffffffffu, 0xffffffffu};

bool FindCornerAdmissionLayout(const Image& image, BottomCornerLayout* out, uint32_t* count) {
    const BytePattern pattern{reinterpret_cast<const uint8_t*>(kCornerGeometryAnchor), nullptr, sizeof(kCornerGeometryAnchor)};
    uintptr_t candidates[32]{};
    size_t collected = 0;
    if (!CollectBytes(image, pattern, candidates, 32u, &collected, count) || *count != collected) return false;
    size_t matches = 0;
    BottomCornerLayout found{};
    for (size_t i = 0; i < collected; ++i) {
        BottomCornerLayout layout{};
        if (candidates[i] >= 8u && DecodeCornerAdmission(image, candidates[i] - 8u, &layout)) {
            ++matches;
            found = layout;
        }
    }
    *count = static_cast<uint32_t>(matches);
    if (matches != 1u) return false;
    *out = found;
    return true;
}

bool FindCornerAdmission(const Image& image, uintptr_t* out, uint32_t* count) {
    BottomCornerLayout layout{};
    if (!FindCornerAdmissionLayout(image, &layout, count)) return false;
    *out = layout.admit;
    return true;
}

bool FindCornerDispatch(const Image& image, uintptr_t* out, uint32_t* count) {
    const BytePattern pattern{reinterpret_cast<const uint8_t*>(kCornerWrapperWords), nullptr, sizeof(kCornerWrapperWords)};
    uintptr_t marker = 0;
    if (!FindUniqueBytes(image, pattern, &marker, count)) return false;
    BottomCornerLayout layout{};
    uint32_t admission_count = 0;
    if (!FindCornerAdmissionLayout(image, &layout, &admission_count) ||
        !DecodeCornerDispatch(image, marker, layout.down_x, out)) {
        *count = 0;
        return false;
    }
    return true;
}
