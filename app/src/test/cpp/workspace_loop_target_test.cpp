// SPDX-License-Identifier: Apache-2.0
// Workspace loop scrolling contract against an externally stored, verified
// libapp.so (801030308 or 9239). Fixture values are evidence only.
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
uint32_t WithImm9(uint32_t w, uint32_t imm) { return (w & ~0x1ff000u) | ((imm & 0x1ffu) << 12u); }
TargetResult Resolve(std::vector<uint8_t>& b) { Image i{}; assert(ParseImage(b.data(), &i)); return ResolveTarget(i, kWorkspaceLoopTarget); }
bool Decode(std::vector<uint8_t>& b, const TargetResult& r, WorkspaceLoopLayout* out) {
    Image i{}; assert(ParseImage(b.data(), &i));
    return DecodeWorkspaceLoopLayout(i, r.sites[0].offset, r.sites[1].offset, r.sites[2].offset, r.sites[3].offset, out);
}
}  // namespace
int main(int argc, char** argv) {
    assert(argc == 2);
    std::ifstream f(argv[1], std::ios::binary);
    const std::vector<uint8_t> original{std::istreambuf_iterator<char>(f), {}};
    assert(!original.empty());
    auto b = original;
    const auto result = Resolve(b);
    assert(result.resolved && result.verified);
    for (const auto& s : result.sites) if (s.name) assert(s.candidates == 1u);
    const uintptr_t block = result.sites[0].offset, user = result.sites[1].offset;
    WorkspaceLoopLayout layout{};
    assert(Decode(b, result, &layout));
    // Same shape on both stored builds; class IDs differ per build.
    assert(layout.hook == block + kWorkspaceLoopHookDelta && layout.native_return == layout.hook + 16u &&
           layout.target_return == layout.hook + 28u);
    assert(layout.min_field == 0x2fu && layout.viewport_field == 0x43u && layout.velocity_field == 0x17u &&
           layout.activity_field == 0x67u);
    assert(layout.drag_cid == layout.ballistic_cid + 1u && layout.position_cid > layout.drag_cid);
    printf("decoded hook=0x%zx cids drag=0x%x ballistic=0x%x position=0x%x\n", static_cast<size_t>(layout.hook),
           layout.drag_cid, layout.ballistic_cid, layout.position_cid);

    // Structure: the conditional that picks maxScrollExtent must be present.
    b = original; Put(b, block + 21u * 4u, 0x540000cdu); assert(!Resolve(b).resolved);       // b.le
    b = original; Put(b, block + 20u * 4u, 0x1e602020u); assert(!Resolve(b).resolved);       // fcmp d1, d0
    // Operands: moving min alone breaks the adjacent-extent contract.
    b = original; Put(b, block + 22u * 4u, WithImm9(Word(b, block + 22u * 4u), 0x27u));
    { auto r = Resolve(b); assert(r.resolved); WorkspaceLoopLayout l{}; assert(!Decode(b, r, &l)); }
    // Moving both extents together decodes the new min field.
    b = original;
    Put(b, block + 22u * 4u, WithImm9(Word(b, block + 22u * 4u), 0x27u));
    Put(b, block + 13u * 4u, WithImm9(Word(b, block + 13u * 4u), 0x2bu));
    { auto r = Resolve(b); assert(r.resolved); WorkspaceLoopLayout l{}; assert(Decode(b, r, &l) && l.min_field == 0x27u); }
    // An untagged field displacement is rejected.
    b = original; Put(b, block + 22u * 4u, WithImm9(Word(b, block + 22u * 4u), 0x2cu));
    { auto r = Resolve(b); assert(r.resolved); WorkspaceLoopLayout l{}; assert(!Decode(b, r, &l)); }
    // The activity field and class IDs follow the user-driven predicate.
    b = original;
    Put(b, user + 11u * 4u, WithImm9(Word(b, user + 11u * 4u), 0x6bu));
    Put(b, user + 15u * 4u, (Word(b, user + 15u * 4u) & ~0x1fffe0u) | (0x1234u << 5u));
    { auto r = Resolve(b); assert(r.resolved); WorkspaceLoopLayout l{}; assert(!Decode(b, r, &l));  // goBallistic disagrees
      const uintptr_t go = r.sites[3].offset;
      Put(b, go + 3u * 4u, WithImm9(Word(b, go + 3u * 4u), 0x6bu));
      assert(Decode(b, r, &l) && l.activity_field == 0x6bu && l.drag_cid == 0x1234u); }
    // The ballistic class must be the predicate's second class.
    b = original; Put(b, user + 20u * 4u, (Word(b, user + 20u * 4u) & ~0x1fffe0u) | (0x1235u << 5u));
    { auto r = Resolve(b); assert(r.resolved); WorkspaceLoopLayout l{}; assert(!Decode(b, r, &l)); }
    b = original; Put(b, user + 20u * 4u, Word(b, user + 15u * 4u));                         // equal CIDs
    { auto r = Resolve(b); assert(r.resolved); WorkspaceLoopLayout l{}; assert(!Decode(b, r, &l)); }
    // viewportDimension must be the field after pixels, as the reverse fling reads it.
    b = original; Put(b, block + 9u * 4u, WithImm9(Word(b, block + 9u * 4u), 0x47u));
    { auto r = Resolve(b); assert(r.resolved); WorkspaceLoopLayout l{}; assert(!Decode(b, r, &l)); }
    // A branch landing inside the stolen window makes the hook unsafe.
    {
        b = original;
        Image image{}; assert(ParseImage(b.data(), &image));
        uintptr_t fn = 0u;
        for (uintptr_t back = 4u; back <= 0x1000u; back += 4u)
            if (Word(b, block - back) == 0xa9bf79fdu && Word(b, block - back + 4u) == 0xaa0f03fdu) { fn = block - back; break; }
        assert(fn);
        uintptr_t site = 0u;
        for (uintptr_t pc = fn; pc < block; pc += 4u) if ((Word(b, pc) & 0xff000010u) == 0x54000000u) { site = pc; break; }
        assert(site);
        const int32_t delta = static_cast<int32_t>((layout.hook + 4u - site) / 4u);
        Put(b, site, (Word(b, site) & 0xff00001fu) | ((static_cast<uint32_t>(delta) & 0x7ffffu) << 5u));
        auto r = Resolve(b); assert(r.resolved); WorkspaceLoopLayout l{}; assert(!Decode(b, r, &l));
    }
    // A duplicated block is ambiguous and rejected.
    {
        b = original;
        Image image{}; assert(ParseImage(b.data(), &image));
        uintptr_t spare = 0u;
        for (size_t i = 0; i < image.load_count; ++i)
            if ((image.loads[i].flags & 5u) == 5u) { spare = image.loads[i].start + 8192u; break; }
        assert(spare && Contains(image, spare, 128u, 5u));
        memcpy(b.data() + spare, b.data() + block, 124u);
        auto r = Resolve(b); assert(!r.resolved && r.sites[0].candidates == 2u);
    }
    puts("PASS workspace loop: unique block/predicate/factory, adaptive fields and CIDs, ballistic cross-check, branch/compare/extent/viewport/window rejection and ambiguity");
}
