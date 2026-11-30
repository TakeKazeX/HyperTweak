// SPDX-License-Identifier: Apache-2.0
// Launcher margin contract against an externally stored libapp.so. Every
// sample must resolve one padding block whose window is not a branch target;
// the mutations below must each be rejected. Fixture offsets are evidence only.
#include "dart_targets.h"
#include <assert.h>
#include <fstream>
#include <iterator>
#include <stdio.h>
#include <string.h>
#include <vector>
using namespace hypertweak::native::dart;
namespace {
uint32_t Word(const std::vector<uint8_t>& b, uintptr_t at) { uint32_t w; memcpy(&w, b.data() + at, 4); return w; }
void Put(std::vector<uint8_t>& b, uintptr_t at, uint32_t w) { memcpy(b.data() + at, &w, 4); }
bool Decode(std::vector<uint8_t>& b, LauncherMarginLayout* out, HotseatMarginLayout* dock = nullptr) {
    Image image{};
    assert(ParseImage(b.data(), &image));
    const auto r = ResolveTarget(image, kLauncherMarginTarget);
    if (!r.resolved || r.sites[0].candidates != 1u || r.sites[1].candidates != 1u) return false;
    HotseatMarginLayout unused{};
    return DecodeLauncherMargin(image, r.sites[0].offset, out) &&
           DecodeHotseatMargin(image, r.sites[1].offset, dock ? dock : &unused);
}
bool Rejects(std::vector<uint8_t> b) { LauncherMarginLayout l{}; return !Decode(b, &l); }
}  // namespace
int main(int argc, char** argv) {
    assert(argc == 2);
    std::ifstream f(argv[1], std::ios::binary);
    const std::vector<uint8_t> original{std::istreambuf_iterator<char>(f), {}};
    assert(!original.empty());
    auto b = original;
    LauncherMarginLayout l{};
    HotseatMarginLayout h{};
    assert(Decode(b, &l, &h));
    printf("hotseat getter=0x%zx window=0x%zx resume=0x%zx screen=0x%zx\n", static_cast<size_t>(h.function),
           static_cast<size_t>(h.window), static_cast<size_t>(h.resume), static_cast<size_t>(h.screen_margin));
    assert(h.resume == h.window + 16u && Word(b, h.window) == 0xfc5f03a1u && Word(b, h.resume + 4u) == 0xd65f03c0u);
    printf("function=0x%zx padding=0x%zx insets=0x%zx extra=0x%x\n", static_cast<size_t>(l.function),
           static_cast<size_t>(l.padding_window), static_cast<size_t>(l.insets_copy), l.extra_top_field);
    assert(l.function < l.padding_window && Word(b, l.padding_window) == 0x1e6728c8u);
    // An installed patch is not a resolvable site: install reads stock words only.
    { auto m = original; Put(m, l.padding_window, 0x58000050u); assert(Rejects(m)); }
    // The shim adds to d7 and d1: other source registers are a different contract.
    { auto m = original; Put(m, l.padding_window, 0x1e6628c8u); assert(Rejects(m)); }
    { auto m = original; Put(m, l.padding_window + 4u, 0x1e614046u); assert(Rejects(m)); }
    // No branch in the body may land inside the window the trampoline replays.
    { auto m = original;
      uintptr_t at = 0;
      for (uintptr_t p = l.padding_window + 16u; p < l.padding_window + 0x200u && !at; p += 4u)
          if ((Word(m, p) & 0xff000010u) == 0x54000000u) at = p;
      assert(at);
      const int64_t words = (static_cast<int64_t>(l.padding_window + 8u) - static_cast<int64_t>(at)) / 4;
      Put(m, at, (Word(m, at) & 0xff00001fu) | ((static_cast<uint32_t>(words) & 0x7ffffu) << 5u));
      assert(Rejects(m)); }
    // The block must call Insets.copyWith from the expected slot.
    { auto m = original; Put(m, l.padding_window + 25u * 4u, 0xd503201fu); assert(Rejects(m)); }
    // The getter: an installed patch, a dropped absolute value, a different spill
    // slot and a longer body are each a different contract.
    { auto m = original; Put(m, h.window, 0x58000050u); assert(Rejects(m)); }
    { auto m = original; Put(m, h.window - 7u * 4u, 0xd503201fu); assert(Rejects(m)); }
    { auto m = original; Put(m, h.window, 0xfc5e83a1u); assert(Rejects(m)); }
    { auto m = original; Put(m, h.resume + 4u, 0xd503201fu); assert(Rejects(m)); }
    puts("launcher margin: unique padding block and hotseat getter decoded; 9 mutations rejected");
}
