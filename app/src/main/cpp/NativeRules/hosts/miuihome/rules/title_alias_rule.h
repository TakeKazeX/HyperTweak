// SPDX-License-Identifier: Apache-2.0
#pragma once

#include "dart_target_spec.h"

namespace hypertweak::native {
size_t LookupTitleAlias(const char* package_name, const char* activity, char16_t* out, size_t capacity);
void SetTitleAliasEnabled(bool enabled);
bool TitleAliasRequested();
bool TitleAliasNeedsPreparation();
bool PrepareTitleAliasTargets(void* handle);
bool ApplyTitleAliasRule(void* handle);
const char* TitleAliasRuleReason();
void ResetTitleAliasAfterFork();

namespace dart {
extern const TargetSpec kTitleAliasTarget;
struct TitleAliasLayout {
    uintptr_t sites[3];
    uint32_t original[3][4];
    uint32_t title, model, container, user, item_type, app_cid, app_span;
    uint32_t component_flag, intent, component, package, activity, sentinel_pool;
    uint32_t top, end, tags[2];
};
bool DecodeTitleAliasLayout(const Image&, const uintptr_t* sites, TitleAliasLayout*);
}
}  // namespace hypertweak::native
