// SPDX-License-Identifier: Apache-2.0
#include "title_alias_heap.h"
#include <cassert>
#include <cstdio>
#include <cstring>
#include <fstream>
#include <iterator>
#include <vector>

using namespace hypertweak::native::dart;

size_t hypertweak::native::LookupTitleAlias(const char* package, const char* activity, char16_t* out, size_t) {
    if (strcmp(package, "com.test") || strcmp(activity, "com.test.Home")) return 0;
    constexpr char16_t alias[] = u"桌面🌟";
    memcpy(out, alias, sizeof(alias));
    return 4;
}

static void HeapTest(const TitleAliasLayout& l) {
    using namespace hypertweak::native::title_alias;
    alignas(16) uint8_t storage[4096]{};
    const auto thread = reinterpret_cast<uintptr_t>(storage);
    const auto pool = thread + 256, controller = thread + 513, model = thread + 1025;
    const auto intent = thread + 1537, component = thread + 1793;
    const auto title = thread + 2049, next = thread + 3072;
    const auto put = [](uintptr_t at, auto value) { memcpy(reinterpret_cast<void*>(at), &value, sizeof(value)); };
    put(thread + l.top, title - 1);
    put(thread + l.end, next);
    put(controller + l.model, uint32_t(model));
    put(model - 1, l.app_cid << 12);
    put(model + l.intent, uint32_t(intent));
    put(intent + l.component, uint32_t(component));
    put(model + l.container, int64_t{-100});
    const auto package = NewString(l, thread, u"com.test", 8);
    const auto activity = NewString(l, thread, u"com.test.Home", 13);
    assert(!memcmp(reinterpret_cast<void*>(package + 15), "com.test", 8));
    put(component + l.package, uint32_t(package));
    put(component + l.activity, uint32_t(activity));
    const auto lookup = [&]() { return ReadAlias(l, controller, pool, thread >> 32, thread + 1, thread); };
    const auto alias = lookup();
    assert(alias && Word(alias - 1) == (l.tags[1] | 0x200));
    assert(Word(alias + 7) == 8 && !memcmp(reinterpret_cast<void*>(alias + 15), u"桌面🌟", 8));
    assert(Word(alias + 23) == 0);
    const auto top = Word(thread + l.top);
    put(model + l.user, int64_t{999});
    assert(!lookup());
    put(model + l.user, int64_t{0});
    put(model + l.container, int64_t{-1});
    assert(!lookup());
    put(model + l.container, int64_t{123});
    put(model + l.item_type, int64_t{1});
    assert(!lookup());
    put(model + l.item_type, int64_t{0});
    put(component + l.activity, uint32_t(package));
    assert(!lookup());
    put(component + l.activity, uint32_t(activity));
    put(thread + l.end, top + 32);
    assert(!lookup() && Word(thread + l.top) == top);
}

int main(int argc, char** argv) {
    assert(argc == 2);
    std::ifstream file(argv[1], std::ios::binary);
    std::vector<uint8_t> data{std::istreambuf_iterator<char>(file), {}};
    Image image{};
    assert(!data.empty() && ParseImage(data.data(), &image));
    const auto result = ResolveTarget(image, kTitleAliasTarget);
    uintptr_t offsets[8]{};
    for (size_t i = 0; i < result.site_count; ++i) {
        const auto& s = result.sites[i];
        fprintf(stderr, "%s=%zx candidates=%u\n", s.name, s.offset, s.candidates);
        offsets[i] = s.offset;
    }
    assert(result.resolved && result.verified);
    TitleAliasLayout l{}, changed{};
    assert(DecodeTitleAliasLayout(image, offsets, &l));
    HeapTest(l);
    fprintf(stderr, "model=%x cid=%x+%u title=%x container=%x user=%x tags=%x/%x\n",
            l.model, l.app_cid, l.app_span, l.title, l.container, l.user, l.tags[0], l.tags[1]);
    auto flip = [&](uintptr_t at, uint32_t bits) {
        uint32_t word;
        memcpy(&word, data.data() + at, 4);
        word ^= bits;
        memcpy(data.data() + at, &word, 4);
    };
    // Each title consumer must agree. Moving all three reads updates the decoded layout.
    for (uintptr_t site : l.sites) {
        flip(site + 4, 4u << 12);
        assert(!DecodeTitleAliasLayout(image, offsets, &changed));
        flip(site + 4, 4u << 12);
    }
    for (uintptr_t site : l.sites) flip(site + 4, 4u << 12);
    assert(DecodeTitleAliasLayout(image, offsets, &changed) && changed.title == (l.title ^ 4));
    for (uintptr_t site : l.sites) flip(site + 4, 4u << 12);
    // Broken package getter, changed intent traversal, allocator top/end mismatch, wrong user.
    for (uintptr_t at : {offsets[1] + 11 * 4, offsets[4] + 5 * 4, offsets[6] + 6 * 4, offsets[7] + 24 * 4}) {
        flip(at, 1u << 14);
        assert(!DecodeTitleAliasLayout(image, offsets, &changed));
        flip(at, 1u << 14);
    }
}
