// SPDX-License-Identifier: Apache-2.0
// Recents header contract against an externally stored, verified libapp.so
// (801030308). Fixture values are evidence only.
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
TargetResult Resolve(std::vector<uint8_t>& b) { Image i{}; assert(ParseImage(b.data(), &i)); return ResolveTarget(i, kRecentsHeaderTarget); }
bool Decode(std::vector<uint8_t>& b, const TargetResult& r, RecentsHeaderLayout* out) {
    Image i{}; assert(ParseImage(b.data(), &i));
    return DecodeRecentsHeaderLayout(i, r.sites[0].offset, r.sites[1].offset, r.sites[2].offset, out);
}
bool Rejects(std::vector<uint8_t>& b) {
    auto r = Resolve(b); if (!r.resolved) return true;
    RecentsHeaderLayout l{}; return !Decode(b, r, &l);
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
    const uintptr_t card = result.sites[0].offset, flight = result.sites[1].offset, empty = result.sites[2].offset;
    RecentsHeaderLayout layout{};
    assert(Decode(b, result, &layout));
    assert(layout.card_hook == card + 100u && layout.flight_hook == flight + 608u);
    assert(layout.main_field == 0x13u && layout.flexible_child_field == 0xbu);
    assert(layout.row_cid != layout.flexible_cid && layout.center_count >= 1u);
    bool start_seen = false;
    for (uint32_t i = 0; i < layout.center_count; ++i) start_seen |= layout.center_pools[i] == layout.start_pool;
    assert(!start_seen);
    assert(layout.card_gap_slot < 0 && layout.card_icon_slot < 0 && layout.flight_gap_slot < 0 &&
           layout.flight_icon_slot < 0 && layout.card_gap_slot != layout.card_icon_slot);
    assert(layout.spacing_field == 0x2fu && layout.sizedbox_width_field == 0xfu);
    assert(layout.sizedbox_cid != layout.row_cid && layout.double_cid != layout.sizedbox_cid);
    printf("text centring: card gap/icon=%d/%d flight gap/icon=%d/%d sizedbox=0x%x double=0x%x spacing=0x%x\n",
           layout.card_gap_slot, layout.card_icon_slot, layout.flight_gap_slot, layout.flight_icon_slot,
           layout.sizedbox_cid, layout.double_cid, layout.spacing_field);
    printf("decoded card=0x%zx flight=0x%zx row=0x%x flexible=0x%x start=pp+0x%x empty=pp+0x%x candidates=",
           static_cast<size_t>(layout.card_hook), static_cast<size_t>(layout.flight_hook), layout.row_cid,
           layout.flexible_cid, layout.start_pool, layout.empty_pool);
    for (uint32_t i = 0; i < layout.center_count; ++i) printf("%spp+0x%x", i ? "," : "", layout.center_pools[i]);
    puts("");

    // The two tails must build the same Row class and alignment slots.
    b = original; Put(b, flight + 134u * 4u, (Word(b, flight + 134u * 4u) & ~0x3ffc00u) | (0x100u << 10u));
    assert(Rejects(b));
    // mainAxisAlignment moving in one tail only is rejected. Moving it in both
    // leaves no Row construction in the image to confirm a center slot.
    b = original; Put(b, card + 8u * 4u, WithImm9(Word(b, card + 8u * 4u), 0x17u)); assert(Rejects(b));
    b = original;
    Put(b, card + 8u * 4u, WithImm9(Word(b, card + 8u * 4u), 0x33u));
    Put(b, flight + 135u * 4u, WithImm9(Word(b, flight + 135u * 4u), 0x33u));
    assert(Rejects(b));
    // An untagged field and the children slot are not alignment fields.
    b = original; Put(b, card + 8u * 4u, WithImm9(Word(b, card + 8u * 4u), 0x14u));
    Put(b, flight + 135u * 4u, WithImm9(Word(b, flight + 135u * 4u), 0x14u)); assert(Rejects(b));
    // The Flexible child store must stay a tagged field.
    b = original; Put(b, flight + 108u * 4u, WithImm9(Word(b, flight + 108u * 4u), 0x10u)); assert(Rejects(b));
    // The empty widget must be loaded into x0.
    b = original; Put(b, empty + 32u * 4u, Word(b, empty + 32u * 4u) | 1u); assert(Rejects(b));
    // Text centring: the spacing field must agree across all three Row constructors,
    // the gap must be boxed in a Double before the SizedBox, and the card must use its
    // spilled gap slot to build that SizedBox.
    b = original; Put(b, card + 23u * 4u, WithImm9(Word(b, card + 23u * 4u), 0x37u)); assert(Rejects(b));
    b = original; Put(b, flight + 19u * 4u, WithImm9(Word(b, flight + 19u * 4u), 0xfu)); assert(Rejects(b));
    b = original; Put(b, empty + 19u * 4u, WithImm9(Word(b, empty + 19u * 4u), 0x1f0u)); assert(Rejects(b));
    b = original; Put(b, flight + 9u * 4u, Word(b, flight)); assert(Rejects(b));
    // The replaced tail is the install contract: located, but no longer verified.
    b = original; Put(b, card + 25u * 4u, 0xb800f001u);
    { auto r = Resolve(b); assert(r.resolved && !r.verified && !r.sites[0].verified); }
    // A branch into the replaced words makes the hook unsafe.
    {
        b = original;
        uintptr_t fn = 0u;
        for (uintptr_t back = 4u; back <= 0x2000u; back += 4u)
            if (Word(b, card - back) == 0xa9bf79fdu && Word(b, card - back + 4u) == 0xaa0f03fdu) { fn = card - back; break; }
        assert(fn);
        uintptr_t site = 0u;
        for (uintptr_t pc = empty + 36u * 4u; pc < card; pc += 4u) if ((Word(b, pc) & 0xff000010u) == 0x54000000u) { site = pc; break; }
        assert(site);
        const int32_t delta = static_cast<int32_t>((layout.card_hook + 4u - site) / 4u);
        Put(b, site, (Word(b, site) & 0xff00001fu) | ((static_cast<uint32_t>(delta) & 0x7ffffu) << 5u));
        assert(Rejects(b));
    }
    // `_Enum.index` must be an unboxed int64 field: without any boxing getter, reject.
    {
        b = original;
        Image image{}; assert(ParseImage(b.data(), &image));
        size_t getters = 0u;
        for (size_t i = 0; i < image.load_count; ++i) {
            if ((image.loads[i].flags & 5u) != 5u) continue;
            for (uintptr_t pc = (image.loads[i].start + 3u) & ~uintptr_t{3}; pc + 12u <= image.loads[i].end; pc += 4u) {
                const uint32_t load = Word(b, pc), box = Word(b, pc + 4u);
                if ((load & 0xfffffc00u) == 0xf8407000u && (box & 0xfffffc00u) == 0x937f7800u &&
                    ((box >> 5u) & 31u) == (load & 31u) &&
                    Word(b, pc + 8u) == (0xeb80041fu | (box & 31u) << 16u | (load & 31u) << 5u)) {
                    Put(b, pc + 8u, 0xd503201fu); ++getters;
                }
            }
        }
        printf("unboxed index getters=%zu\n", getters);
        assert(getters >= 1u && Rejects(b));
    }
    // A duplicated tail is ambiguous.
    {
        b = original;
        Image image{}; assert(ParseImage(b.data(), &image));
        uintptr_t spare = 0u;
        for (size_t i = 0; i < image.load_count; ++i)
            if ((image.loads[i].flags & 5u) == 5u) { spare = image.loads[i].start + 8192u; break; }
        assert(spare && Contains(image, spare, 512u, 5u));
        memcpy(b.data() + spare, b.data() + flight, 624u);
        auto r = Resolve(b); assert(!r.resolved && r.sites[1].candidates == 2u);
    }
    puts("PASS recents header: unique tails/empty return, shared Row/alignment contract, Flexible child, private hook window, text-centring slots/spacing/gap box, unboxed enum index, ambiguity");
}
