// SPDX-License-Identifier: Apache-2.0
// Compile with dart_image.cpp/dart_target_spec.cpp/dart_targets.cpp and ASan/UBSan; pass verified libapp.so.
#include "../../main/cpp/NativeRules/hosts/miuihome/rules/widget_clock_rule.cpp"
#include <assert.h>
#include <fstream>
#include <vector>
#include <iterator>
using namespace hypertweak::native;
namespace {
std::vector<uint8_t> image_bytes;
unsigned installs = 0;
bool prepared = true;
dart::TargetResult resolved{};
}
extern "C" void ClockResumeHook() {}
extern "C" void ClockPauseHook() {}
namespace miui_home_hook::detail {
bool EnsureDartStatePublisherThread() { return true; }
bool WakeDartStatePublisher() { return true; }
}
namespace hypertweak::native {
void LogInfo(const char*, ...) {}
void LogError(const char*, ...) {}
bool ResolveDartSites(void*, const dart::TargetSpec& spec, DartResolution* out) {
    *out = {}; out->base = image_bytes.data();
    if (!prepared) { out->reason = "dart_preparation_pending"; return false; }
    out->located = resolved.resolved; out->site_count = spec.site_count;
    for (size_t i = 0; i < spec.site_count; ++i) {
        out->sites[i] = {spec.sites[i].name,
            reinterpret_cast<uintptr_t>(out->base) + resolved.sites[i].offset,
            true, spec.sites[i].verify, spec.sites[i].verify_delta};
    }
    return out->located;
}
uintptr_t DartResolution::Find(const char* name) const {
    for (size_t i = 0; i < site_count; ++i) if (!strcmp(name, sites[i].name)) return sites[i].address;
    return 0;
}
bool DartResolution::MatchVerify(const char* name) const {
    for (size_t i = 0; i < site_count; ++i) if (!strcmp(name, sites[i].name))
        return dart::MatchPatternAtAddress(sites[i].address, sites[i].verify);
    return false;
}
}
int InstallInlineHook(void* at, void*, void** backup) {
    ++installs; memset(at, 0xa5, 16); *backup = reinterpret_cast<void*>(1); return 0;
}

namespace hypertweak::native {
bool PrepareDartTargetSet(void* handle, const dart::TargetSpec* const* specs,
                          DartResolution* results, size_t count) {
    return count == 1 && ResolveDartSites(handle, *specs[0], results);
}
}
int main(int argc, char** argv) {
    assert(argc == 2);
    std::ifstream file(argv[1], std::ios::binary);
    image_bytes.assign(std::istreambuf_iterator<char>(file), {});
    dart::Image image{};
    assert(dart::ParseImage(image_bytes.data(), &image));
    resolved = dart::ResolveTarget(image, dart::kWidgetClockTarget);
    assert(resolved.resolved && resolved.verified);
    // A duplicated reload would read the action flag as the widget title.
    for (unsigned site : {1u, 2u}) {
        const auto at = resolved.sites[site].offset;
        bool mutated = false;
        for (unsigned i = 12; i <= 64; ++i) {
            uint32_t words[12]{};
            assert(dart::ReadInsns(image, at-i*4, words, 12));
            if (words[9] != 0xb801b041u || words[11] != 0xb801f043u) continue;
            auto* title = image_bytes.data() + at-i*4+32;
            const uint32_t duplicate = (words[10] & ~31u) | 1u;
            memcpy(title, &duplicate, 4);
            assert(!dart::VerifyClockContext(image,at));
            memcpy(title, &words[8], 4);
            mutated = true;
        }
        assert(mutated);
    }
    void* handle = image_bytes.data();
    SetWidgetClockEnabled(true);
    assert(PrepareWidgetClock(handle, true) && installs == 2 && g_clock_active);
    // Model a compressed heap with a live five-slot guard context and two strings.
    alignas(16) uint8_t data[1024]{};
    uintptr_t heap = reinterpret_cast<uintptr_t>(data) >> 32;
    auto put = [&](size_t at, uint32_t value) { memcpy(data + at, &value, 4); };
    put(24, reinterpret_cast<uintptr_t>(data + 129));
    put(28, reinterpret_cast<uintptr_t>(data + 513));
    put(128, stringCid << 12);
    put(512, (stringCid + 1) << 12);
    auto observe = [&](const char* tag, const char16_t* title, bool on) {
        put(136, strlen(tag) * 2);
        memcpy(data + 144, tag, strlen(tag));
        auto n = std::char_traits<char16_t>::length(title) * 2;
        put(520, n);
        memcpy(data + 528, title, n);
        HyperTweakObserveWidgetClock(reinterpret_cast<uintptr_t>(data + 1), heap, on);
        return TakeWidgetClock();
    };
    const char* first = "maml_id-263_v0_thumbnail-false";
    const char* other = "maml_id-264_v0_thumbnail-false";
    assert(observe("maml_id-263_v0_thumbnail-true", u"时钟", true) == -1);
    assert(observe(first, u"日历", true) == -1);
    assert(observe(first, u"默认经典时钟（与锁屏同步）", true) == 1);
    assert(observe(other, u"時鐘", true) == -1);
    assert(observe(first, u"", false) == -1);
    assert(observe(other, u"", false) == 0);
    assert(observe(other, u"時鐘", true) == 1);
    SetWidgetClockEnabled(false);
    assert(!g_clock_active && TakeWidgetClock() == 0);
    SetWidgetClockEnabled(true);
    assert(g_clock_active && observe(first, u"时钟", true) == 1);
    assert(observe(first, u"", false) == 0);
}
