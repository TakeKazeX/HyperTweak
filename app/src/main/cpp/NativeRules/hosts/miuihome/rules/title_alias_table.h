// SPDX-License-Identifier: Apache-2.0
#pragma once
#include <stddef.h>
#include <stdint.h>

namespace hypertweak::native {
constexpr size_t kMaxTitleUnits = 16384;
bool ValidTitleAliases(const char16_t* data, size_t size);
bool ReplaceTitleAliases(const char16_t* data, size_t size, int64_t revision);
}
