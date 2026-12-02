// SPDX-License-Identifier: Apache-2.0
//
// How a host app's native rules plug into the shared runtime.
//
// The runtime (native_rule_runtime.cpp) and the upstream entry TU dispatch every
// rule lifecycle phase through one table of descriptors, and receive, persist and
// apply settings through the host's NativeSettingSpec table (native_settings.h). A
// host lists each rule once, with the callbacks it takes part in; a null
// callback means "not in this phase".
//
// Phase order:
// - apply, the pending check, action-down maintenance, library-load,
//   config refresh and fork-child reset run in table order;
// - preparation and runtime reset have their own order arrays, because the
//   launcher's coupled icon/grid pipeline needs a different order there.
// `ValidNativeHostRules` checks at compile time that each order array covers
// exactly the rules taking part in that phase, so a new rule cannot be skipped.
#pragma once

#include "native_settings.h"

#include <stddef.h>

namespace hypertweak::native {

struct NativeRuleDescriptor {
    const char* id;

    // Whether this rule needs the preparation worker. Every predicate is
    // evaluated, without short-circuit, before any rule prepares, so it must be
    // side-effect free. `handle` is the current Dart handle and may be null.
    bool (*wants_preparation)(void* handle);
    // Evaluated while the runtime holds its settings lock, with the settings the
    // lock protects. Never set this for a predicate that takes another lock.
    bool wants_under_settings_lock;

    // Runs on the preparation worker once any rule wants preparation; it may
    // scan. `wanted` is this rule's own predicate result. Returns readiness.
    bool (*prepare)(void* handle, bool wanted);
    // Whether `prepare`'s result is part of the preparation's success.
    bool prepare_counts_toward_readiness;

    // Consumes prepared targets at an apply boundary; never scans.
    bool (*apply)(void* handle);
    // Non-null: the rule is "pending" while this reports "dart_preparation_pending".
    const char* (*reason)();

    // Remap/maintenance repair on the launcher's action-down boundary.
    void (*maintain)(void* handle);
    // Maintain with the upstream entry's own Dart handle instead of the runtime's.
    bool maintain_with_upstream_handle;

    void (*on_library_loaded)(const char* name, void* handle);
    // Reads the shared config channel once during native initialization.
    void (*refresh_config)();
    // Reset from the runtime's own post-fork reset.
    void (*reset_in_runtime)();
    // Reset from the fork child after the upstream owner reset.
    void (*reset_in_fork_child)();
};

struct NativeHostRules {
    const char* host;  // package name, for diagnostics
    // True only in the host's own app process (not its spawner or helpers).
    bool (*is_host_process)();
    // The Dart AOT library, for the dlopen(RTLD_NOLOAD) fallback when the image
    // loaded before the library observer.
    const char* dart_library_name;
    const NativeRuleDescriptor* rules;
    size_t count;
    const NativeRuleDescriptor* const* prepare_order;
    size_t prepare_count;
    const NativeRuleDescriptor* const* reset_order;
    size_t reset_count;
    // Host bookkeeping before preparation, under the runtime's settings lock.
    void (*before_preparation_locked)();
    // poll() timeout for the idle worker; -1 sleeps until woken.
    int (*idle_poll_delay_ms)();
    // Runs when that timeout expires; true when the host's state changed and the
    // preparation acknowledgement should be republished.
    bool (*poll_idle)();

    // Settings, in apply order. Persisted as the "rule_settings" record.
    const NativeSettingSpec* settings;
    size_t setting_count;
    // Fills `values` (with `present` bits) from records an older payload wrote,
    // used only while no "rule_settings" record exists. Returns true when the
    // main snapshot was among them, which makes the result worth persisting.
    bool (*restore_legacy_settings)(NativeSettingValues* values);
    // Removes those older records once their content is persisted in the new one,
    // so a downgraded payload waits for SystemUI instead of reviving them.
    void (*retire_legacy_settings)();
};

// The rules of the host this payload runs in.
const NativeHostRules& CurrentNativeHostRules();

// Upper bound on one host's rule table.
constexpr size_t kMaxNativeRules = 32u;

// True when the table fits and each order array lists exactly the rules with
// that phase's callback, each once. Hosts check their table with static_assert.
constexpr bool NativeRuleOrderCovers(const NativeHostRules& host,
                                     const NativeRuleDescriptor* const* order, size_t count,
                                     bool prepare_phase) {
    size_t expected = 0u;
    for (size_t index = 0u; index < host.count; ++index) {
        const auto& rule = host.rules[index];
        if (prepare_phase ? rule.prepare != nullptr : rule.reset_in_runtime != nullptr) ++expected;
    }
    if (count != expected) return false;
    for (size_t step = 0u; step < count; ++step) {
        const NativeRuleDescriptor* rule = order[step];
        if (rule == nullptr) return false;
        if (prepare_phase ? rule->prepare == nullptr : rule->reset_in_runtime == nullptr) return false;
        for (size_t other = 0u; other < step; ++other) {
            if (order[other] == rule) return false;
        }
    }
    return true;
}
constexpr bool ValidNativeHostRules(const NativeHostRules& host) {
    return host.is_host_process != nullptr && host.dart_library_name != nullptr &&
           host.dart_library_name[0] != '\0' && host.count <= kMaxNativeRules &&
           ValidNativeSettingSpecs(host.settings, host.setting_count) &&
           NativeRuleOrderCovers(host, host.prepare_order, host.prepare_count, true) &&
           NativeRuleOrderCovers(host, host.reset_order, host.reset_count, false);
}

// Phase dispatch for the upstream entry TU.
void NotifyNativeRulesLibraryLoaded(const char* name, void* handle);
void MaintainNativeRulesOnActionDown(void* upstream_dart_handle);
void RefreshNativeRuleConfigs();
void ResetNativeRulesInForkChild();

}  // namespace hypertweak::native
