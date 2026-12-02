// SPDX-License-Identifier: Apache-2.0
#include "dart_target_spec.h"

#include <string.h>

namespace hypertweak::native::dart {

const char* FindTierName(FindTier tier) {
    switch (tier) {
        case FindTier::kMaskedBytes:
            return "masked-bytes";
        case FindTier::kStructural:
            return "structural";
        case FindTier::kRejected:
        default:
            return "rejected";
    }
}

TargetResult ResolveTarget(const Image& image, const TargetSpec& spec) {
    TargetResult result{};
    result.id = spec.id;
    result.resolved = false;
    result.verified = false;
    result.reason = "not_attempted";
    result.failure = "none";
    if (spec.sites == nullptr || spec.site_count == 0u) {
        result.reason = "no_sites";
        return result;
    }
    if (spec.site_count > sizeof(result.sites) / sizeof(result.sites[0])) {
        result.reason = "too_many_sites";
        return result;
    }
    result.site_count = spec.site_count;
    // Every site is evaluated even after one fails, so a rejection names all the
    // sites that could not be resolved instead of only the first. A partial report
    // is what turns "the feature did not install" into a one-line diagnosis.
    bool required_failed = false;
    bool all_verified = true;
    const char* first_failure = nullptr;
    const char* failure = "none";
    for (size_t index = 0u; index < spec.site_count; ++index) {
        const SiteSpec& site = spec.sites[index];
        SiteResult& out = result.sites[index];
        out.name = site.name;
        out.offset = 0u;
        out.candidates = 0u;
        out.tier = FindTier::kRejected;
        out.found = false;
        out.verified = false;
        out.resolved = false;

        // T1: masked bytes, only when the site actually carries byte evidence.
        if (site.pattern.bytes != nullptr && site.pattern.size != 0u) {
            uintptr_t offset = 0u;
            uint32_t candidates = 0u;
            if (FindUniqueBytes(image, site.pattern, &offset, &candidates)) {
                out.offset = offset;
                out.candidates = 1u;
                out.tier = FindTier::kMaskedBytes;
                out.found = true;
            } else {
                out.candidates = candidates;
            }
        }

        // T2/T3: structural evidence, used only when T1 could not decide.
        if (site.structural != nullptr) {
            uintptr_t offset = 0u;
            uint32_t candidates = 0u;
            if (site.structural(image, &offset, &candidates)) {
                out.offset = offset;
                out.candidates = candidates;
                out.tier = FindTier::kStructural;
                out.found = true;
            } else if (candidates > out.candidates) {
                out.candidates = candidates;
            }
        }

        // Defence in depth. The finding evidence already observed these bytes,
        // but re-reading them here keeps the contract explicit and catches a
        // caller that resolved against a stale image view.
        if (out.found) {
            if (site.verify.bytes != nullptr && site.verify.size != 0u) {
                out.verified = MatchBytes(image,
                                          out.offset + site.verify_delta,
                                          site.verify,
                                          kFlagRead | kFlagExec);
            } else {
                out.verified = true;
            }
        }
        // A site is usable once it is located. Verification is recorded, not
        // enforced: see TargetResult for why.
        out.resolved = out.found;
        if (!out.verified) all_verified = false;

        if (!out.found) {
            if (first_failure == nullptr) {
                first_failure = site.name;
                failure = "not_found";
            }
            if (site.required) required_failed = true;
        }
    }
    result.resolved = !required_failed;
    result.verified = result.resolved && all_verified;
    result.reason = first_failure != nullptr ? first_failure : "resolved";
    result.failure = failure;
    return result;
}

}  // namespace hypertweak::native::dart
