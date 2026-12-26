// SPDX-License-Identifier: Apache-2.0
#include "title_alias_table.h"
#include "title_alias_rule.h"
#include <pthread.h>
#include <string.h>

namespace hypertweak::native {
namespace {
pthread_mutex_t table_lock = PTHREAD_MUTEX_INITIALIZER;
char16_t table[kMaxTitleUnits];
size_t units = 0;
int64_t last_revision = 0;

bool Matches(const char16_t* key, size_t size, const char* package, const char* activity) {
    size_t pos = 0;
    auto consume = [&](const char* text) {
        while (*text) {
            if (pos == size || key[pos++] != static_cast<unsigned char>(*text++)) return false;
        }
        return true;
    };
    return consume(package) && consume("/") && (*activity != '.' || consume(package)) &&
           consume(activity) && pos == size;
}
}  // namespace

bool ValidTitleAliases(const char16_t* data, size_t size) {
    if (size > kMaxTitleUnits) return false;
    size_t start = 0, slash = 0, title = 0;
    for (size_t i = 0; i < size; ++i) {
        const char16_t ch = data[i];
        if (ch == '\n') {
            if (!title || title == i || i + 1 == size) return false;
            start = i + 1;
            slash = title = 0;
        } else if (title) {
            if (ch < ' ' || i - title >= 64) return false;
        } else if (ch == '/') {
            if (slash || i == start) return false;
            slash = i;
        } else if (ch == '\t') {
            if (!slash || i == slash + 1) return false;
            title = i + 1;
        } else if (ch <= ' ') return false;
    }
    return size == 0 || (title && title < size);
}

bool ReplaceTitleAliases(const char16_t* data, size_t size, int64_t revision) {
    pthread_mutex_lock(&table_lock);
    bool changed = false;
    if (revision > last_revision) {
        last_revision = revision;
        changed = units != size || (size && memcmp(table, data, size * sizeof(char16_t)) != 0);
        if (changed) {
            if (size) memcpy(table, data, size * sizeof(char16_t));
            units = size;
        }
    }
    pthread_mutex_unlock(&table_lock);
    return changed;
}

size_t LookupTitleAlias(const char* package, const char* activity, char16_t* out, size_t capacity) {
    pthread_mutex_lock(&table_lock);
    size_t count = 0;
    for (size_t i = 0; i < units; ++i) {
        const size_t start = i;
        while (table[i] != '\t') ++i;
        const size_t title = ++i;
        while (i < units && table[i] != '\n') ++i;
        if (!Matches(table + start, title - start - 1, package, activity)) continue;
        if (i - title <= capacity) {
            count = i - title;
            memcpy(out, table + title, count * sizeof(char16_t));
        }
        break;
    }
    pthread_mutex_unlock(&table_lock);
    return count;
}
}  // namespace hypertweak::native
