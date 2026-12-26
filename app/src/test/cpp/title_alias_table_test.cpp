// SPDX-License-Identifier: Apache-2.0
#include "title_alias_table.h"
#include "title_alias_rule.h"
#include <assert.h>
#include <string.h>
using namespace hypertweak::native;

int main() {
    constexpr char16_t names[] = u"org.test/org.test.A\t音乐🎧\norg.test/org.test.B\tNotes";
    constexpr size_t n = sizeof(names) / sizeof(names[0]) - 1;
    assert(ValidTitleAliases(names, n));
    assert(!ValidTitleAliases(names, n - 5));
    assert(!ValidTitleAliases(u"bad\tx", 5));
    assert(!ValidTitleAliases(u"a/b\tx\n", 6));
    assert(!ValidTitleAliases(names, kMaxTitleUnits + 1));
    assert(ReplaceTitleAliases(names, n, 10));
    char16_t title[64];
    assert(LookupTitleAlias("org.test", ".A", title, 64) == 4);
    assert(!memcmp(title, u"音乐🎧", 8));
    assert(LookupTitleAlias("org.test", "org.test.B", title, 64) == 5);
    assert(!memcmp(title, u"Notes", 10));
    assert(!LookupTitleAlias("org.test", ".B", title, 4));
    assert(!LookupTitleAlias("org.test", ".C", title, 64));
    assert(!LookupTitleAlias("org", ".A", title, 64));
    assert(!ReplaceTitleAliases(nullptr, 0, 9));
    assert(!ReplaceTitleAliases(names, n, 11));
    assert(ReplaceTitleAliases(nullptr, 0, 12));
    assert(!LookupTitleAlias("org.test", ".A", title, 64));
}
