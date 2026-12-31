// Return-home targets on a real launcher: the preview driver, frame-0 blur, the local close
// spring and the Rust wake signal. Mutations must reject the whole contract, never part of it.
#include "return_home_blur_resolver.h"
#include "runtime_profile_resolver.h"
#include <cassert>
#include <cstdio>
#include <cstring>
#include <elf.h>
#include <fstream>
#include <iterator>
#include <vector>

using namespace miui_home_dart_profile;

static std::vector<uint8_t> mapped(const char* path) {
    std::ifstream input(path, std::ios::binary);
    std::vector<uint8_t> file((std::istreambuf_iterator<char>(input)), {});
    Elf64_Ehdr header{};
    assert(file.size() >= sizeof(header));
    memcpy(&header, file.data(), sizeof(header));
    std::vector<uint8_t> result(0x4000000);
    for (uint16_t i = 0; i < header.e_phnum; ++i) {
        Elf64_Phdr p{};
        memcpy(&p, file.data() + header.e_phoff + i * sizeof(p), sizeof(p));
        if (p.p_type != PT_LOAD) continue;
        assert(p.p_vaddr + p.p_memsz <= result.size() && p.p_offset + p.p_filesz <= file.size());
        memcpy(result.data() + p.p_vaddr, file.data() + p.p_offset, p.p_filesz);
    }
    return result;
}

template <typename Check>
static void WithoutWord(std::vector<uint8_t>& image, uintptr_t offset, Check check) {
    uint32_t saved = 0;
    memcpy(&saved, image.data() + offset, 4);
    memset(image.data() + offset, 0, 4);
    check();
    memcpy(image.data() + offset, &saved, 4);
}

int main(int argc, char** argv) {
    assert(argc == 3);
    auto launcher = mapped(argv[1]);
    miui_home_runtime_profile::SceneSignalEmitLayout signal{};
    assert(miui_home_runtime_profile::ResolveSceneSignalEmit(launcher.data(), &signal));
    WithoutWord(launcher, signal.interrupt_offset + 12u, [&] {
        miui_home_runtime_profile::SceneSignalEmitLayout rejected{};
        assert(!miui_home_runtime_profile::ResolveSceneSignalEmit(launcher.data(), &rejected));
        assert(rejected.interrupt_offset == 0);
    });

    auto dart = mapped(argv[2]);
    IslandSpringSite island{};
    assert(ResolveIslandSpringSite(dart.data(), &island) && island.manager_slot != 0);
    for (uintptr_t word : {island.offset, island.offset + 8u, island.start_offset, island.builder_return - 4u}) {
        WithoutWord(dart, word, [&] {
            IslandSpringSite rejected{};
            assert(!ResolveIslandSpringSite(dart.data(), &rejected) && rejected.offset == 0);
        });
    }

    ReturnHomePreviewSite site{};
    assert(ResolveReturnHomePreviewSite(dart.data(), &site));
    assert(site.manager_slot_offset != 0 && site.pop_stale_route_offset != 0);
    WithoutWord(dart, site.interrupt_wrapper_offset + 4u, [&] {
        ReturnHomePreviewSite rejected{};
        assert(!ResolveReturnHomePreviewSite(dart.data(), &rejected));
    });
    const bool local_blur = site.blur_set_to_fn_offset == 0;
    if (local_blur) {
        const ReturnHomePreviewSite unresolved = site;
        assert(ResolveTwoArgumentBlurSetTo(dart.data(), &site));
        for (uintptr_t word : {site.blur_set_to_fn_offset + 20u, site.blur_app_params_fn_offset + 32u}) {
            WithoutWord(dart, word, [&] {
                ReturnHomePreviewSite rejected = unresolved;
                assert(!ResolveTwoArgumentBlurSetTo(dart.data(), &rejected));
                assert(memcmp(&rejected, &unresolved, sizeof(rejected)) == 0);
            });
        }
    }
    printf("return-home targets: signal=%zx island=%zx/%zx preview=%zx detect=%zx popStale=%zx "
           "blur=%zx/%zx mode=%x (%s)\n",
           signal.interrupt_offset, island.offset, island.start_offset, site.interrupt_wrapper_offset,
           site.detect_fn_offset, site.pop_stale_route_offset, site.blur_app_params_fn_offset,
           site.blur_set_to_fn_offset, site.blur_mode_recents_pool_offset,
           local_blur ? "two-argument setTo" : "upstream setTo");
}
