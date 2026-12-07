// SPDX-License-Identifier: Apache-2.0
#include "widget_clock_rule.h"
#include "dart_heap.h"
#include "dart_rule_support.h"
#include "dart_targets.h"
#include "logging.h"
#include "lsposed_hook_backend.h"
#include <atomic>
#include <cstring>
#include <string_view>

namespace miui_home_hook::detail {
bool WakeDartStatePublisher();
bool EnsureDartStatePublisherThread();
}

extern "C" {
__attribute__((visibility("hidden"))) uint32_t g_clock_active = 0;
__attribute__((visibility("hidden"))) void* g_clock_resume = nullptr;
__attribute__((visibility("hidden"))) void* g_clock_pause = nullptr;
void ClockResumeHook();
void ClockPauseHook();
}

namespace hypertweak::native {
namespace {
std::atomic<bool> requested{false};
std::atomic<void*> installed{nullptr};
std::atomic<int> pending{-1};
std::atomic<bool> visible{false};
std::atomic<uint32_t> generation{0};
uint32_t stringCid;

void Queue(bool value) {
    pending.store(value ? 1 : 0);
    miui_home_hook::detail::WakeDartStatePublisher();
}

bool ContextMatches(const dart::Image& image, uintptr_t at) {
    // Both guard methods allocate the same five-slot context. The two named
    // string arguments are copied from the frame before the pending check.
    constexpr uint32_t stores[] = {
        0xaa0003e2u, 0xf85e03a0u, 0xf81d03a2u, 0xb800f040u,
        0xf85d83a5u, 0xb8013045u, 0xf85e83a1u, 0xb8017041u,
        0xf85f03a1u, 0xb801b041u, 0xf85f83a3u, 0xb801f043u};
    uint32_t words[12]{};
    unsigned matches = 0;
    for (unsigned i = 12; i <= 64 && at >= i * 4u; ++i) {
        if (dart::ReadInsns(image, at - i * 4u, words, 12) &&
            !memcmp(words, stores, sizeof(stores))) ++matches;
    }
    return matches == 1;
}

bool Install(void* handle) {
    const dart::TargetSpec* specs[] = {&dart::kWidgetClockTarget};
    DartResolution r{};
    if (!PrepareDartTargetSet(handle, specs, &r, 1u) || !r.MatchVerify("resume") ||
        !r.MatchVerify("pause") || !r.MatchVerify("strings")) return false;
    dart::Image image{};
    if (!dart::ParseImage(r.base, &image)) return false;
    const auto base = reinterpret_cast<uintptr_t>(r.base);
    const auto resume = r.Find("resume"), pause = r.Find("pause");
    if (!ContextMatches(image, resume - base) || !ContextMatches(image, pause - base)) return false;
    // Closure allocation, logging and sendAction must converge pairwise.
    auto sameCall = [](uintptr_t a, uintptr_t b) {
        uintptr_t x = 0, y = 0;
        return dart::DecodeBlTarget(a, *reinterpret_cast<uint32_t*>(a), &x) &&
               dart::DecodeBlTarget(b, *reinterpret_cast<uint32_t*>(b), &y) && x == y;
    };
    if (!sameCall(resume + 16, pause + 16) || !sameCall(resume + 32, pause + 32) ||
        !sameCall(resume + 88, pause + 72)) return false;
    const auto* strings = reinterpret_cast<const uint32_t*>(r.Find("strings"));
    stringCid = (strings[2] >> 10) & 4095u;
    if (!stringCid || ((strings[20] >> 10) & 4095u) != stringCid * 2) return false;
    if (!miui_home_hook::detail::EnsureDartStatePublisherThread()) return false;
    // Leave a partial installation inert. Never free a trampoline under a live Dart frame.
    if (g_clock_resume || g_clock_pause) return false;
    return InstallInlineHook(reinterpret_cast<void*>(resume), reinterpret_cast<void*>(ClockResumeHook),
                             &g_clock_resume) == kHookSuccess && g_clock_resume &&
           InstallInlineHook(reinterpret_cast<void*>(pause), reinterpret_cast<void*>(ClockPauseHook),
                             &g_clock_pause) == kHookSuccess && g_clock_pause;
}

uintptr_t Field(uintptr_t ctx, unsigned offset, uintptr_t heap) {
    auto ref = dart_heap::LoadCompressed(ctx, offset);
    return dart_heap::IsHeapReference(ref) ? dart_heap::Decompress(ref, heap) : 0;
}
bool ClockTitle(uintptr_t title) {
    if (!title) return false;
    const auto cid = dart_heap::ObjectCid(title);
    if (cid != stringCid && cid != stringCid + 1) return false;
    const auto length = dart_heap::LoadCompressed(title, 7) >> 1;
    if (!length || length > 256) return false;
    if (cid == stringCid) {
        std::string_view s(reinterpret_cast<const char*>(title + 15), length);
        return s.find("Clock") != s.npos || s.find("clock") != s.npos;
    }
    std::u16string_view s(reinterpret_cast<const char16_t*>(title + 15), length);
    return s.find(u"时钟") != s.npos || s.find(u"時鐘") != s.npos ||
           s.find(u"Clock") != s.npos || s.find(u"clock") != s.npos;
}
}  // namespace

extern "C" void HyperTweakObserveWidgetClock(uintptr_t ctx, uintptr_t heap, bool resume) {
    const auto tag = Field(ctx, 23, heap);
    if (!tag || dart_heap::ObjectCid(tag) != stringCid) return;
    const auto length = dart_heap::LoadCompressed(tag, 7) >> 1;
    if (length < 24 || length > 100) return;
    std::string_view s(reinterpret_cast<const char*>(tag + 15), length);
    if (s.substr(0, 8) != "maml_id-" || s.substr(length - 16) != "_thumbnail-false") return;
    uint32_t id = 0;
    size_t i = 8;
    for (; i < length && s[i] >= '0' && s[i] <= '9'; ++i) {
        if (id > 214748363u) return;
        id = id * 10 + (s[i] - '0');
    }
    if (!id || s.substr(i, 2) != "_v") return;
    // The Flutter UI isolate owns this set. Never retain a moving heap reference.
    struct State { uint32_t epoch; uint32_t ids[32]; };
    thread_local State state{};
    const auto epoch = generation.load();
    if (state.epoch != epoch) state = State{epoch, {}};
    uint32_t* empty = nullptr;
    for (auto& slot : state.ids) {
        if (slot == id) {
            if (resume) return;
            slot = 0;
        } else if (!slot) empty = &slot;
    }
    if (resume && empty && ClockTitle(Field(ctx, 27, heap))) *empty = id;
    bool any = false;
    for (auto slot : state.ids) any |= slot != 0;
    if (visible.exchange(any) != any) Queue(any);
}

void SetWidgetClockEnabled(bool enabled) {
    if (requested.exchange(enabled) == enabled) return;
    if (!enabled) {
        __atomic_store_n(&g_clock_active, 0u, __ATOMIC_RELEASE);
        ++generation;
        visible.store(false);
        Queue(false);
    } else if (installed.load()) __atomic_store_n(&g_clock_active, 1u, __ATOMIC_RELEASE);
}
bool WidgetClockNeedsPreparation(void* handle) {
    return requested.load() && handle && installed.load() != handle;
}
bool PrepareWidgetClock(void* handle, bool wanted) {
    if (!wanted || !WidgetClockNeedsPreparation(handle)) return true;
    __atomic_store_n(&g_clock_active, 0u, __ATOMIC_RELEASE);
    if (!Install(handle)) {
        LogError("widget clock guard rejected");
        return false;
    }
    installed.store(handle);
    if (requested.load()) __atomic_store_n(&g_clock_active, 1u, __ATOMIC_RELEASE);
    LogInfo("widget clock guards installed stringCid=%u", stringCid);
    return true;
}
void ReplayWidgetClock() {
    if (requested.load() && installed.load()) Queue(visible.load());
}
int TakeWidgetClock() { return pending.exchange(-1); }
}  // namespace hypertweak::native
