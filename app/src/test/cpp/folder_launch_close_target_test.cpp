// SPDX-License-Identifier: Apache-2.0
// Folder-close-on-launch contract against an externally stored libapp.so.
// Every sample must resolve uniquely and decode a self-consistent block; the
// mutations below must each be rejected. Fixture offsets are evidence only.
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
// Re-encodes a tbz/tbnz at `at` to branch to `to`.
uint32_t TestBranchTo(uint32_t w, uintptr_t at, uintptr_t to) {
    const int64_t words = (static_cast<int64_t>(to) - static_cast<int64_t>(at)) / 4;
    return (w & ~0x7ffe0u) | ((static_cast<uint32_t>(words) & 0x3fffu) << 5u);
}
bool Decode(std::vector<uint8_t>& b, FolderLaunchCloseGate* out) {
    Image image{};
    assert(ParseImage(b.data(), &image));
    const auto r = ResolveTarget(image, kFolderLaunchCloseTarget);
    if (!r.resolved || r.sites[0].candidates != 1u) return false;
    return DecodeFolderLaunchCloseGate(image, r.sites[0].offset, out);
}
bool Rejects(std::vector<uint8_t> b) { FolderLaunchCloseGate g{}; return !Decode(b, &g); }
}  // namespace
int main(int argc, char** argv) {
    assert(argc == 2);
    std::ifstream f(argv[1], std::ios::binary);
    const std::vector<uint8_t> original{std::istreambuf_iterator<char>(f), {}};
    assert(!original.empty());
    auto b = original;
    FolderLaunchCloseGate g{};
    assert(Decode(b, &g));
    printf("gate=0x%zx open=0x%zx close=0x%zx->0x%zx resume=0x%zx\n", static_cast<size_t>(g.gate),
           static_cast<size_t>(g.open_test), static_cast<size_t>(g.close_call),
           static_cast<size_t>(g.close_target), static_cast<size_t>(g.resume));
    assert(g.gate < g.open_test && g.open_test < g.close_call && g.close_call + 4u == g.resume);

    // The installed gate (nop) is not a resolvable site: install reads stock words only.
    { auto m = original; Put(m, g.gate, 0xd503201fu); assert(Rejects(m)); }
    // The laptop gate must skip exactly to the resume point.
    { auto m = original; Put(m, g.gate, TestBranchTo(Word(m, g.gate), g.gate, g.resume + 4u)); assert(Rejects(m)); }
    // The isOpen test must join the resume point, and must exist once.
    { auto m = original; Put(m, g.open_test, TestBranchTo(Word(m, g.open_test), g.open_test, g.resume - 8u)); assert(Rejects(m)); }
    { auto m = original; Put(m, g.open_test, 0xd503201fu); assert(Rejects(m)); }
    // The close call must pass true; false or another register is a different contract.
    { auto m = original; Put(m, g.close_call - 8u, 0x9100c2c2u); assert(Rejects(m)); }
    // The resume point must re-read the same laptop-mode frame slot.
    { auto m = original; Put(m, g.resume, Word(m, g.resume) ^ (1u << 12u)); assert(Rejects(m)); }
    // The resume point must re-test the laptop-mode value before launching.
    { auto m = original; Put(m, g.resume + 8u, 0xd503201fu); assert(Rejects(m)); }
    // No branch inside the block may leave it.
    { auto m = original; const uintptr_t at = g.gate + 4u * 15u - 8u;  // isRegistered test
      Put(m, at, TestBranchTo(Word(m, at), at, g.resume + 16u)); assert(Rejects(m)); }
    puts("folder launch close: unique gate, isOpen test, close(true) and laptop re-test decoded; 8 mutations rejected");
}
