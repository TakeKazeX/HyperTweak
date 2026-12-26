// SPDX-License-Identifier: Apache-2.0
// Link with dart_image, dart_target_spec and dart_targets. Pass a launcher libapp.so.
#include "launcher_shortcut_management_rule.cpp"

#include <cassert>
#include <cstdio>
#include <cstring>
#include <fstream>
#include <iterator>
#include <vector>

using namespace hypertweak::native;

namespace {
std::vector<uint8_t> bytes;
dart::TargetResult resolved{};
unsigned writes, fail_at;

uint32_t& Word(uintptr_t at) {
    return *reinterpret_cast<uint32_t*>(bytes.data() + at);
}

uintptr_t Branch(uintptr_t at) {
    uintptr_t target{};
    assert(dart::DecodeLocalBranch(at, Word(at), &target));
    return target;
}
}  // namespace

bool ReplaceNativeInstruction(uint32_t* target, uint32_t expected, uint32_t replacement) {
    if (++writes == fail_at || *target != expected) return false;
    *target = replacement;
    return true;
}

namespace hypertweak::native {
void LogInfo(const char*, ...) {}
void LogError(const char*, ...) {}

bool PrepareDartTargetSet(void*, const dart::TargetSpec* const* specs,
                          DartResolution* result, size_t count) {
    assert(count == 1 && specs[0] == &dart::kLauncherShortcutManagementTarget);
    result->base = bytes.data();
    result->site_count = specs[0]->site_count;
    for (size_t i = 0; i < result->site_count; ++i) {
        const auto& spec = specs[0]->sites[i];
        result->sites[i] = {spec.name, reinterpret_cast<uintptr_t>(bytes.data()) + resolved.sites[i].offset,
                            true, spec.verify, spec.verify_delta};
    }
    return true;
}

uintptr_t DartResolution::Find(const char* name) const {
    for (size_t i = 0; i < site_count; ++i)
        if (!strcmp(name, sites[i].name)) return sites[i].address;
    return 0;
}

bool DartResolution::MatchVerify(const char* name) const {
    for (size_t i = 0; i < site_count; ++i)
        if (!strcmp(name, sites[i].name))
            return dart::MatchPatternAtAddress(sites[i].address, sites[i].verify);
    return false;
}
}  // namespace hypertweak::native

int main(int argc, char** argv) {
    assert(argc == 2);
    std::ifstream file(argv[1], std::ios::binary);
    bytes.assign(std::istreambuf_iterator<char>(file), {});
    dart::Image image{};
    assert(dart::ParseImage(bytes.data(), &image));
    const auto& target = dart::kLauncherShortcutManagementTarget;
    resolved = dart::ResolveTarget(image, target);
    printf("eligibility=%u notifications=%u\n", resolved.sites[0].candidates, resolved.sites[1].candidates);
    assert(resolved.resolved && resolved.verified);
    const auto eligibility = resolved.sites[0].offset;
    const auto notifications = resolved.sites[1].offset;
    const auto original = bytes;
    void* handle = bytes.data();

    SetLauncherShortcutManagementEnabled(true);
    assert(LauncherShortcutManagementNeedsPreparation(handle));
    // Missing prohibited-activity test or redirected notification exit.
    for (auto site : {eligibility + 19 * 4, notifications + 9 * 4}) {
        Word(site) ^= 0x20;
        assert(!dart::ResolveTarget(image, target).resolved);
        PrepareLauncherShortcutManagementRule(handle);
        assert(writes == 0);
        Word(site) ^= 0x20;
    }
    // A metadata call still looks like a BL, but no longer reads a boolean.
    Word(eligibility + 8) ^= 1;
    PrepareLauncherShortcutManagementRule(handle);
    assert(writes == 0);
    Word(eligibility + 8) ^= 1;

    fail_at = 2;
    PrepareLauncherShortcutManagementRule(handle);
    assert(writes == 3 && bytes == original && LauncherShortcutManagementNeedsPreparation(handle));
    PrepareLauncherShortcutManagementRule(handle);
    assert(writes == 5 && !LauncherShortcutManagementNeedsPreparation(handle));

    // Both regional rejects now join the existing success edges. The second
    // false return still rejects prohibited components. The other patch
    // follows the original false edge to async completion without a call.
    const auto reject = Branch(eligibility + 4 * 4);
    assert(reject == eligibility + 8 * 4);
    assert(Branch(reject) == Branch(eligibility + 3 * 4));
    assert(Branch(reject) == Branch(eligibility + 7 * 4));
    assert(Word(eligibility + 20 * 4) == 0x9100c2c0);
    const auto notification = notifications + 9 * 4;
    assert((Word(notification) & 0xfc000000) == 0x14000000);
    assert(Branch(notification) == notifications + 16 * 4);
    SetLauncherShortcutManagementEnabled(false);
    PrepareLauncherShortcutManagementRule(handle);
    assert(bytes == original && !LauncherShortcutManagementNeedsPreparation(handle));
    puts("shortcut management: branches, mutation rejection, rollback and restoration passed");
}
