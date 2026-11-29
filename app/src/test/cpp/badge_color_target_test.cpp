// SPDX-License-Identifier: Apache-2.0
// Badge colour contract against an externally stored, verified libapp.so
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
TargetResult Resolve(std::vector<uint8_t>& b) { Image i{}; assert(ParseImage(b.data(), &i)); return ResolveTarget(i, kBadgeColorTarget); }
bool Decode(std::vector<uint8_t>& b, const TargetResult& r, BadgeColorLayout* out) {
    Image i{}; assert(ParseImage(b.data(), &i));
    uintptr_t sites[8]{};
    for (size_t s = 0; s < 8u; ++s) sites[s] = r.sites[s].offset;
    return DecodeBadgeColorLayout(i, sites, out) && DecodeBadgeColorModel(i, out);
}
bool Rejects(std::vector<uint8_t>& b) {
    auto r = Resolve(b); if (!r.resolved) return true;
    BadgeColorLayout l{}; return !Decode(b, r, &l);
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
    for (size_t s = 0; s < result.site_count; ++s) assert(result.sites[s].candidates == 1u);
    const uintptr_t alpha = result.sites[0].offset, deco = result.sites[1].offset, vlb = result.sites[2].offset;
    BadgeColorLayout l{};
    assert(Decode(b, result, &l));
    printf("hook=0x%zx consume=0x%zx builder=0x%zx slots box=%d color=%d closure=0x%x context=0x%x\n",
           (size_t)l.hook, (size_t)l.consume_return, (size_t)l.builder_return, l.box_slot, l.color_slot,
           l.closure_slot, l.context_slot);
    printf("cids color=0x%x box=0x%x middle=0x%x getbuilder=0x%x app=0x%x+%u id=pp+0x%x\n", l.color_cid,
           l.box_cid, l.middle_cid, l.get_builder_cid, l.app_cid_low, l.app_cid_span, l.id_pool);
    printf("fields rgb=0x%x/0x%x/0x%x ctx=0x%x box=0x%x middle.builder=0x%x ctl.ctx=0x%x id=0x%x "
           "state.widget=0x%x state.ctl=0x%x model=0x%x parent=0x%x widget=0x%x state=0x%x "
           "flag=0x%x intent=0x%x component=0x%x pkg=0x%x/0x%x\n",
           l.red_field, l.green_field, l.blue_field, l.closure_context, l.context_box, l.middle_builder,
           l.controller_context, l.get_builder_id, l.state_widget, l.state_controller, l.controller_model,
           l.parent_field, l.widget_field, l.state_field, l.component_flag, l.model_intent, l.intent_component,
           l.component_package, l.model_package);
    // Every sample: the decoded contract is self-consistent.
    assert(l.hook == alpha + 49u * 4u && l.consume_return > deco && l.consume_return < vlb + 0x400u);
    assert(l.builder_return > vlb && l.color_cid != 0u && l.box_cid != l.middle_cid && l.app_cid_span != 0u);
    assert(l.parent_field != l.widget_field && l.widget_field != l.state_field);
    if (deco != 0x1592ca8u) { puts("badge colour target: ok (no fixture values for this sample)"); return 0; }
    // Fixture values and fixed-address mutations: 801030308 only.
    assert(alpha == 0x188cd7cu && vlb == 0x159303cu);
    assert(l.hook == 0x188ce40u && l.consume_return == 0x1592df8u && l.builder_return == 0x1593070u);
    assert(l.box_slot == -0x18 && l.color_slot == -0x20 && l.closure_slot == 0x28u && l.context_slot == 0x20u);
    assert(l.closure_context == 0x17u && l.context_box == 0xfu);
    assert(l.color_cid == 0x253du && l.red_field == 0xfu && l.green_field == 0x17u && l.blue_field == 0x1fu);
    assert(l.box_cid == 0x20efu && l.middle_cid == 0x23a0u && l.get_builder_cid == 0x2350u);
    assert(l.middle_builder == 0xfu && l.controller_context == 0xfu && l.get_builder_id == 0x17u && l.id_pool == 0x1db20u);
    assert(l.state_widget == 0xbu && l.state_controller == 0x13u && l.controller_model == 0x157u);
    assert(l.app_cid_low == 0x8a2u && l.app_cid_span == 0xbu);
    assert(l.parent_field == 0x7u && l.widget_field == 0x17u && l.state_field == 0x3fu);
    assert(l.component_flag == 0x107u && l.model_intent == 0xbbu && l.intent_component == 0x1fu);
    assert(l.component_package == 0x7u && l.model_package == 0xc3u && l.sentinel_pool == 0x40u);

    // The tail must still be the stock four words before anything is written.
    b = original; Put(b, l.hook + 4u, 0xd503201fu);
    { auto r = Resolve(b); assert(!r.verified || !r.resolved); }
    // A different colour slot for the virtual call's receiver is rejected.
    b = original; Put(b, deco + 77u * 4u, WithImm9(Word(b, deco + 77u * 4u), 0x1f0u));
    assert(Rejects(b));
    // The builder closure must call _buildDecoration.
    b = original; Put(b, vlb + 12u * 4u, Word(b, vlb + 12u * 4u) + 1u);
    assert(Rejects(b));
    // The middle builder must read the controller from the field the GetBuilder closure wrote.
    b = original; { const uintptr_t inner = result.sites[5].offset;
        Put(b, inner + 6u * 4u, WithImm9(Word(b, inner + 6u * 4u), 0x13u)); }
    assert(Rejects(b));
    // GetBuilderState must hand the builder field wrapWithMessage stores into.
    b = original; { const uintptr_t state = result.sites[6].offset;
        Put(b, state + 12u * 4u, WithImm9(Word(b, state + 12u * 4u), 0x13u)); }
    assert(Rejects(b));
    // A moved model field is decoded, not assumed.
    b = original; { const uintptr_t update = result.sites[7].offset;
        Put(b, update + 11u * 4u, (Word(b, update + 11u * 4u) & ~(0xffffu << 5u)) | (0x15fu << 5u));
        auto r = Resolve(b); BadgeColorLayout moved{}; assert(r.resolved && Decode(b, r, &moved));
        assert(moved.controller_model == 0x15fu); }
    // The ShortcutInfoModel range is only trusted when its guarded call is getPackageName.
    b = original; Put(b, 0x1a493a4u + 11u * 4u, Word(b, 0x1a493a4u + 11u * 4u) + 1u);
    assert(Rejects(b));
    puts("badge colour target: ok");
    return 0;
}
