// SPDX-License-Identifier: Apache-2.0
//
// Upstream matches `setTo(mode, homeParams, true)`. Launchers around 8.01.03.1029 dropped the
// third argument, so the same call site has no `add x5, x22, #0x20`. This lives outside
// dart_runtime_resolver.cpp because that file stays byte-identical to upstream.
#include "return_home_blur_resolver.h"

#include "dart_image.h"

namespace miui_home_dart_profile {
namespace {

using namespace hypertweak::native::dart;

constexpr uint32_t kDartFramePush = 0xa9bf79fdu;   // stp x29, x30, [x15, #-0x10]!
constexpr uint32_t kDartFrameSet = 0xaa0f03fdu;    // mov x29, x15
constexpr uint32_t kMoveParams = 0xaa0003e3u;      // mov x3, x0
constexpr uint32_t kDartTrueInX5 = 0x910082c5u;    // add x5, x22, #0x20
constexpr uint32_t kMaxFactories = 8u;

struct ParamsFactory {
    uintptr_t entry;
    uintptr_t allocator;
    uint32_t damping_pool;
};

struct FactoryList {
    ParamsFactory items[kMaxFactories];
    uint32_t count;
    bool overflow;

    void Add(const ParamsFactory& factory) {
        if (count == kMaxFactories) overflow = true;
        else items[count++] = factory;
    }
};

struct BlurCallSite {
    uintptr_t home_params;
    uintptr_t set_to;
    uint32_t controller_slot;
    uint32_t controller_key;
};

template <typename Visitor>
void ForEachWord(const uint8_t* base, const Image& image, Visitor visitor) {
    for (size_t index = 0u; index < image.load_count; ++index) {
        const LoadSegment& load = image.loads[index];
        if ((load.flags & (kFlagRead | kFlagExec)) != (kFlagRead | kFlagExec)) continue;
        for (uintptr_t pc = (load.start + 3u) & ~uintptr_t{3}; pc + 4u <= load.end; pc += 4u) {
            visitor(pc, *reinterpret_cast<const uint32_t*>(base + pc));
        }
    }
}

// add xT, x27, #hi, lsl #12; ldr xD/dD, [xT, #lo]
bool PoolOffset(uint32_t add, uint32_t load, uint32_t temp, uint32_t load_shape, uint32_t* out) {
    if ((add & 0xff8003ffu) != (0x91000360u | temp) ||
            (load & 0xffc003ffu) != (load_shape | (temp << 5u))) {
        return false;
    }
    uint32_t high = (add >> 10u) & 0xfffu;
    if ((add & 0x00400000u) != 0u) high <<= 12u;
    *out = high + ((load >> 10u) & 0xfffu) * 8u;
    return *out != 0u;
}

bool ObjectPoolOffset(uint32_t add, uint32_t load, uint32_t reg, uint32_t* out) {
    return PoolOffset(add, load, reg, 0xf9400000u | reg, out);
}

bool DoublePoolOffset(uint32_t add, uint32_t load, uint32_t* out) {
    return PoolOffset(add, load, 17u, 0xfd400000u, out);
}

// ldr x4, [x27, #imm]
bool IsArgumentDescriptor(uint32_t instruction, uint32_t pool_offset) {
    return (instruction & 0xffc003ffu) == 0xf9400364u &&
            ((instruction >> 10u) & 0xfffu) * 8u == pool_offset;
}

// ldur x1, [x29, #-N]
bool IsFrameLoadX1(uint32_t instruction) {
    return (instruction & 0xffe00fffu) == 0xf84003a1u;
}

// BlurLayerParams(radius: 0, dimming: 0, scale: 0, damping, response)
bool MatchHomeParams(const Image& image, uintptr_t entry, ParamsFactory* out) {
    uint32_t c[15]{};
    uint32_t response = 0u;
    if (!ReadInsns(image, entry, c, 15u) || c[0] != kDartFramePush || c[1] != kDartFrameSet ||
            !DecodeBlTarget(entry + 8u, c[2], &out->allocator) ||
            c[3] != 0xf800701fu || c[4] != 0xf800f01fu || c[5] != 0xf801701fu ||
            !DoublePoolOffset(c[6], c[7], &out->damping_pool) || c[8] != 0xfc01f000u ||
            !DoublePoolOffset(c[9], c[10], &response) || c[11] != 0xfc027000u ||
            c[12] != kDartRestoreFrame || c[13] != kDartPopFrame || c[14] != kDartReturn) {
        return false;
    }
    out->entry = entry;
    return true;
}

// BlurLayerParams(radius: recentBlurRadius(), dimming: 1, scale: 0, damping, response)
bool MatchAppParams(const Image& image, uintptr_t entry, ParamsFactory* out) {
    uint32_t c[20]{};
    uint32_t response = 0u;
    uintptr_t radius = 0u;
    if (!ReadInsns(image, entry, c, 20u) || c[0] != kDartFramePush || c[1] != kDartFrameSet ||
            c[2] != 0xd10021efu || !DecodeBlTarget(entry + 12u, c[3], &radius) ||
            c[4] != 0xfc1f83a0u || !DecodeBlTarget(entry + 20u, c[5], &out->allocator) ||
            c[6] != 0xfc5f83a0u || c[7] != 0xfc007000u || c[8] != 0x1e6e1000u ||
            c[9] != 0xfc00f000u || c[10] != 0xf801701fu ||
            !DoublePoolOffset(c[11], c[12], &out->damping_pool) || c[13] != 0xfc01f000u ||
            !DoublePoolOffset(c[14], c[15], &response) || c[16] != 0xfc027000u ||
            c[17] != kDartRestoreFrame || c[18] != kDartPopFrame || c[19] != kDartReturn) {
        return false;
    }
    out->entry = entry;
    return true;
}

// The callee must spill exactly this, x1 and x2/x3, so the driver's extra x5 stays unread.
bool TakesModeAndParams(const Image& image, uintptr_t entry) {
    uint32_t c[7]{};
    return ReadInsns(image, entry, c, 7u) && c[0] == kDartFramePush && c[1] == kDartFrameSet &&
            (c[2] & 0xffc003ffu) == 0xd10001efu &&
            c[3] == 0xf81f83a1u && c[4] == 0xf81f03a2u && c[5] == 0xf81e83a3u &&
            (c[6] & 0xffe00c1fu) != 0xf8000005u;
}

// Inlined Get.find<LauncherBlurGetxController>() followed by setTo(mode, homeParams).
bool MatchSetToHome(const Image& image, uintptr_t pc, uint32_t call,
                    const ReturnHomePreviewSite& site, BlurCallSite* out) {
    uint32_t t[6]{};
    uint32_t mode = 0u;
    if (!DecodeBlTarget(pc, call, &out->home_params) || pc < 13u * 4u ||
            !ReadInsns(image, pc, t, 6u) || !IsFrameLoadX1(t[1]) || t[2] != kMoveParams ||
            !ObjectPoolOffset(t[3], t[4], 2u, &mode) ||
            !DecodeBlTarget(pc + 20u, t[5], &out->set_to)) {
        return false;
    }
    const uintptr_t start = pc - 13u * 4u;
    uint32_t g[12]{};
    uintptr_t slot = 0u;
    uintptr_t find = 0u;
    if (!ReadInsns(image, start, g, 12u) || g[0] != 0xf9403f40u ||
            !IsLoadX0FromX0(g[1], &slot) || slot == 0u || g[2] != 0x6b16001fu ||
            g[3] != 0x54000101u ||                                      // b.ne start+0x2c
            !ObjectPoolOffset(g[4], g[5], 16u, &out->controller_key) || g[6] != 0xf90001f0u ||
            !IsArgumentDescriptor(g[7], site.getx_arg_desc_pool_offset) ||
            !DecodeBlTarget(start + 32u, g[8], &find) || find != site.getx_find_fn_offset ||
            g[9] != 0xaa0003e1u || g[10] != 0x14000002u || g[11] != 0xaa0003e1u) {
        return false;
    }
    out->controller_slot = static_cast<uint32_t>(slot);
    return true;
}

// setTo itself compares its mode with LauncherBlurMode.recents to pick the Dock glass.
bool ComparesMode(const Image& image, uintptr_t set_to, uint32_t mode_pool) {
    const size_t span = DartBodySpan(image, set_to, 0x800u);
    for (uintptr_t at = set_to; at + 12u <= set_to + span; at += 4u) {
        uint32_t c[3]{};
        uint32_t pool = 0u;
        if (ReadInsns(image, at, c, 3u) && ObjectPoolOffset(c[0], c[1], 16u, &pool) &&
                pool == mode_pool && (c[2] & 0xfffffc1fu) == 0x6b10001fu) {
            return true;
        }
    }
    return false;
}

}  // namespace

bool ResolveTwoArgumentBlurSetTo(const uint8_t* base, ReturnHomePreviewSite* site) {
    Image image{};
    if (!ParseImage(base, &image)) return false;

    FactoryList home{};
    FactoryList app{};
    BlurCallSite call{};
    uint32_t calls = 0u;
    ForEachWord(base, image, [&](uintptr_t pc, uint32_t word) {
        ParamsFactory factory{};
        BlurCallSite candidate{};
        if (word == kDartFramePush) {
            if (MatchHomeParams(image, pc, &factory)) home.Add(factory);
            else if (MatchAppParams(image, pc, &factory)) app.Add(factory);
        } else if (IsBl(word) && MatchSetToHome(image, pc, word, *site, &candidate) &&
                TakesModeAndParams(image, candidate.set_to)) {
            call = candidate;
            ++calls;
        }
    });
    if (home.overflow || app.overflow || calls != 1u) return false;

    const ParamsFactory* home_params = nullptr;
    for (uint32_t i = 0u; i < home.count; ++i) {
        if (home.items[i].entry == call.home_params) home_params = &home.items[i];
    }
    if (home_params == nullptr) return false;
    // getRecentStateParams has the same shape but its own damping.
    const ParamsFactory* app_params = nullptr;
    for (uint32_t i = 0u; i < app.count; ++i) {
        if (app.items[i].allocator != home_params->allocator ||
                app.items[i].damping_pool != home_params->damping_pool) continue;
        if (app_params != nullptr) return false;
        app_params = &app.items[i];
    }
    if (app_params == nullptr) return false;

    // toggleBlur(recents, appParams, true)
    uint32_t recents_mode = 0u;
    bool consistent = true;
    ForEachWord(base, image, [&](uintptr_t pc, uint32_t word) {
        uintptr_t target = 0u;
        uint32_t w[8]{};
        uint32_t mode = 0u;
        if (!DecodeBlTarget(pc, word, &target) || target != app_params->entry ||
                !ReadInsns(image, pc, w, 8u) || w[1] != kMoveParams || !IsFrameLoadX1(w[2]) ||
                !ObjectPoolOffset(w[3], w[4], 2u, &mode) || w[5] != kDartTrueInX5 ||
                !IsArgumentDescriptor(w[6], site->arg_desc_pool_offset) || !IsBl(w[7])) {
            return;
        }
        consistent = consistent && (recents_mode == 0u || recents_mode == mode);
        recents_mode = mode;
    });
    if (recents_mode == 0u || !consistent || !ComparesMode(image, call.set_to, recents_mode)) {
        return false;
    }

    site->blur_app_params_fn_offset = app_params->entry;
    site->blur_set_to_fn_offset = call.set_to;
    site->blur_ctrl_slot_offset = call.controller_slot;
    site->blur_ctrl_key_pool_offset = call.controller_key;
    site->blur_mode_recents_pool_offset = recents_mode;
    return true;
}

}  // namespace miui_home_dart_profile
