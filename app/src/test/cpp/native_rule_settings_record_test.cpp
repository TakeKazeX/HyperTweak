// SPDX-License-Identifier: Apache-2.0
#include "native_rule_settings_record.h"
#include <assert.h>
#include <stdio.h>
#include <initializer_list>
using namespace hypertweak::native;
int main() {
    for (uint32_t schema = 1; schema <= 6; ++schema) {
        NativeRuleSettingsRecord record{schema, 1, 5, (1u << schema) - 1u, 0};
        record.checksum = NativeRuleSettingsChecksum(record);
        bool migrated = false;
        assert(RestoreNativeRuleSettings(&record, &migrated));
        assert(record.schema == kNativeRuleSettingsSchema && migrated);
        assert(record.hidden == 1 && record.columns == 5);
        assert((record.options & 8u) == (schema >= 4 ? 8u : 0u));
        assert((record.options & 16u) == (schema >= 5 ? 16u : 0u));
        assert((record.options & 32u) == (schema == 6 ? 32u : 0u));
        assert(record.checksum == NativeRuleSettingsChecksum(record));
        assert(RestoreNativeRuleSettings(&record, &migrated) && !migrated);
    }
    NativeRuleSettingsRecord good{6, 0, 3, 0, 0};
    good.checksum = NativeRuleSettingsChecksum(good);
    for (unsigned field = 0; field < 5; ++field) {
        auto broken = good;
        switch (field) {
            case 0: broken.schema = kNativeRuleSettingsSchema + 1; break;
            case 1: broken.hidden = 2; break;
            case 2: broken.columns = 6; break;
            case 3: broken.options = 64; break;
            default: broken.checksum ^= 1u; break;
        }
        if (field != 4) broken.checksum = NativeRuleSettingsChecksum(broken);
        bool migrated = false;
        assert(!RestoreNativeRuleSettings(&broken, &migrated));
    }
    NativeRuleSettingsRecord oldWithNewBit{3, 0, 3, 8, 0};
    oldWithNewBit.checksum = NativeRuleSettingsChecksum(oldWithNewBit);
    bool migrated = false;
    assert(!RestoreNativeRuleSettings(&oldWithNewBit, &migrated));
    for (unsigned percent : {50u,100u,150u,175u,200u}) {
        NativeRuleSettingsRecord record{7,0,3,63u | ((percent+1u)<<6u),0};
        record.checksum=NativeRuleSettingsChecksum(record);
        assert(RestoreNativeRuleSettings(&record,&migrated) && migrated && record.schema==kNativeRuleSettingsSchema);
        auto corrupt=record; corrupt.options ^= 1u<<12u;
        assert(!RestoreNativeRuleSettings(&corrupt,&migrated));
    }
    for (unsigned percent : {49u,201u,254u}) {
        NativeRuleSettingsRecord record{9,0,3,(percent+1u)<<6u,0};
        record.checksum=NativeRuleSettingsChecksum(record);
        assert(!RestoreNativeRuleSettings(&record,&migrated));
    }
    for(unsigned grid=0;grid<=12;++grid){
        NativeRuleSettingsRecord record{8,0,3,63u|(101u<<6u)|(grid<<14u),0};record.checksum=NativeRuleSettingsChecksum(record);
        assert(RestoreNativeRuleSettings(&record,&migrated)&&migrated);
        record.options|=1u<<31u;record.checksum=NativeRuleSettingsChecksum(record);assert(!RestoreNativeRuleSettings(&record,&migrated));
    }
    for(unsigned mode=0;mode<=4;++mode) for(unsigned refresh=0;refresh<=1;++refresh) {
        NativeRuleSettingsRecord r{9,1,5,63u|(101u<<6u)|(12u<<14u)|(mode<<18u)|(refresh<<21u),0};
        r.checksum=NativeRuleSettingsChecksum(r);
        assert(RestoreNativeRuleSettings(&r, &migrated) && migrated);
        assert(!(r.options & ((1u << 21u) | kNativePadDockOption)));
        auto bad=r;bad.options=(bad.options&~(7u<<18u))|(5u<<18u);bad.checksum=NativeRuleSettingsChecksum(bad);
        assert(!RestoreNativeRuleSettings(&bad,&migrated));
    }
    NativeRuleSettingsRecord native_dock{9, 0, 3, kNativePadDockOption, 0};
    native_dock.checksum = NativeRuleSettingsChecksum(native_dock);
    assert(!RestoreNativeRuleSettings(&native_dock, &migrated));
    native_dock.schema = kNativeRuleSettingsSchema;
    native_dock.checksum = NativeRuleSettingsChecksum(native_dock);
    assert(RestoreNativeRuleSettings(&native_dock, &migrated) && !migrated);
    assert(native_dock.options == kNativePadDockOption);
    // The small-window menu bit is new in schema 11; an older record carrying it is corrupt.
    NativeRuleSettingsRecord small_window{10, 0, 3, kLauncherSmallWindowOption, 0};
    small_window.checksum = NativeRuleSettingsChecksum(small_window);
    assert(!RestoreNativeRuleSettings(&small_window, &migrated));
    small_window.schema = 11;
    small_window.checksum = NativeRuleSettingsChecksum(small_window);
    assert(RestoreNativeRuleSettings(&small_window, &migrated) && migrated && small_window.options == kLauncherSmallWindowOption);
    // The share-app menu bit is new in schema 12; an older record carrying it is corrupt.
    NativeRuleSettingsRecord share_app{11, 0, 3, kLauncherShareAppOption, 0};
    share_app.checksum = NativeRuleSettingsChecksum(share_app);
    assert(!RestoreNativeRuleSettings(&share_app, &migrated));
    share_app.schema = 12;
    share_app.checksum = NativeRuleSettingsChecksum(share_app);
    assert(RestoreNativeRuleSettings(&share_app, &migrated) && migrated && share_app.options == kLauncherShareAppOption);
    // Workspace loop scrolling is new in schema 13; an older record carrying it is corrupt.
    NativeRuleSettingsRecord loop{12, 0, 3, kWorkspaceLoopOption, 0};
    loop.checksum = NativeRuleSettingsChecksum(loop);
    assert(!RestoreNativeRuleSettings(&loop, &migrated));
    loop.schema = 13;
    loop.checksum = NativeRuleSettingsChecksum(loop);
    assert(RestoreNativeRuleSettings(&loop, &migrated) && migrated && loop.options == kWorkspaceLoopOption);
    // The recents header mode is new in schema 14; an older record carrying it is corrupt.
    NativeRuleSettingsRecord header{13, 0, 3, kRecentsHeaderOptionMask, 0};
    header.checksum = NativeRuleSettingsChecksum(header);
    assert(!RestoreNativeRuleSettings(&header, &migrated));
    header.schema = 14;
    header.checksum = NativeRuleSettingsChecksum(header);
    assert(RestoreNativeRuleSettings(&header, &migrated) && migrated && header.options == kRecentsHeaderOptionMask);
    // Badge colours following the icon are new in schema 15; an older record carrying them is corrupt.
    NativeRuleSettingsRecord badge{14, 0, 3, kBadgeColorOption | kRecentsHeaderOptionMask, 0};
    badge.checksum = NativeRuleSettingsChecksum(badge);
    assert(!RestoreNativeRuleSettings(&badge, &migrated));
    badge.schema = 15;
    badge.checksum = NativeRuleSettingsChecksum(badge);
    assert(RestoreNativeRuleSettings(&badge, &migrated) && migrated &&
           badge.options == (kBadgeColorOption | kRecentsHeaderOptionMask));
    // Closing the folder on app launch is new in schema 16; an older record carrying it is corrupt.
    NativeRuleSettingsRecord folder_close{15, 0, 3, kFolderLaunchCloseOption | kBadgeColorOption, 0};
    folder_close.checksum = NativeRuleSettingsChecksum(folder_close);
    assert(!RestoreNativeRuleSettings(&folder_close, &migrated));
    folder_close.schema = kNativeRuleSettingsSchema;
    folder_close.checksum = NativeRuleSettingsChecksum(folder_close);
    assert(RestoreNativeRuleSettings(&folder_close, &migrated) && !migrated &&
           folder_close.options == (kFolderLaunchCloseOption | kBadgeColorOption));
    auto beyond = folder_close; beyond.options |= 1u << 31u; beyond.checksum = NativeRuleSettingsChecksum(beyond);
    assert(!RestoreNativeRuleSettings(&beyond, &migrated));
    NativeRuleSettingsRecord dock_v10{10, 0, 3, kNativePadDockOption, 0};
    dock_v10.checksum = NativeRuleSettingsChecksum(dock_v10);
    assert(RestoreNativeRuleSettings(&dock_v10, &migrated) && migrated && dock_v10.options == kNativePadDockOption);
    // Dock glass geometry: every byte below 128, and the checksum covers it.
    const uint32_t geometry = 72u | (16u << 8u) | (8u << 16u) | (24u << 24u);
    NativeDockGlassRecord glass{kNativeDockGlassSchema, geometry, 0u};
    glass.checksum = NativeDockGlassChecksum(glass);
    assert(RestoreNativeDockGlass(glass) && ValidNativeDockGlassGeometry(kNativeDockGlassDefault));
    auto tampered = glass; tampered.geometry ^= 1u; assert(!RestoreNativeDockGlass(tampered));
    auto future = glass; future.schema = kNativeDockGlassSchema + 1u;
    future.checksum = NativeDockGlassChecksum(future); assert(!RestoreNativeDockGlass(future));
    assert(NativeDockGlassHeight(0x7fu) == 127u && ValidNativeDockGlassGeometry(0x7fu));
    for (uint32_t legacy : {0x8000u, 0x8080u, 0x8016u, 0x8096u}) {
        auto oversized = glass; oversized.geometry = geometry & ~0xffu;
        oversized.geometry |= legacy;
        oversized.checksum = NativeDockGlassChecksum(oversized);
        assert(RestoreNativeDockGlass(oversized) && NativeDockGlassHeight(oversized.geometry) == 127u);
    }
    assert(!ValidNativeDockGlassGeometry(0x8097u));
    for (uint32_t bit : {23u, 31u}) {
        auto wide = glass; wide.geometry |= 1u << bit; wide.checksum = NativeDockGlassChecksum(wide);
        assert(!RestoreNativeDockGlass(wide) && !ValidNativeDockGlassGeometry(geometry | (1u << bit)));
    }
    // Bit 7 of the height byte is the adaptive width flag.
    auto adaptive = glass; adaptive.geometry |= kNativeDockGlassAdaptive;
    adaptive.checksum = NativeDockGlassChecksum(adaptive);
    assert(kNativeDockGlassAdaptive == 0x80u && RestoreNativeDockGlass(adaptive));
    auto stale = adaptive; stale.checksum = glass.checksum; assert(!RestoreNativeDockGlass(stale));
    assert(!ValidNativeDockGlassGeometry(-1) && ValidNativeDockGlassGeometry(0x7f7f7fff) &&
           !ValidNativeDockGlassGeometry(0x7f7f807f));
    // Launcher layout margins: two signed bytes in range, nothing above them.
    const uint32_t margins = static_cast<uint8_t>(-12) | (40u << 8u);
    LauncherLayoutMarginsRecord layout{kLauncherLayoutMarginsSchema, margins, 0u};
    layout.checksum = LauncherLayoutMarginsChecksum(layout);
    assert(RestoreLauncherLayoutMargins(layout) && LauncherLayoutTop(margins) == -12 && LauncherLayoutBottom(margins) == 40);
    auto moved = layout; moved.packed ^= 1u; assert(!RestoreLauncherLayoutMargins(moved));
    auto later = layout; later.schema = kLauncherLayoutMarginsSchema + 1u;
    later.checksum = LauncherLayoutMarginsChecksum(later); assert(!RestoreLauncherLayoutMargins(later));
    assert(ValidLauncherLayoutMargins(0) && ValidLauncherLayoutMargins(120u | (96u << 8u)) &&
           ValidLauncherLayoutMargins(static_cast<uint8_t>(-48) | (static_cast<uint32_t>(static_cast<uint8_t>(-32)) << 8u)));
    assert(!ValidLauncherLayoutMargins(121) && !ValidLauncherLayoutMargins(static_cast<uint8_t>(-49)) &&
           !ValidLauncherLayoutMargins(97u << 8u) && !ValidLauncherLayoutMargins(static_cast<uint32_t>(static_cast<uint8_t>(-33)) << 8u) && !ValidLauncherLayoutMargins(1u << 16u) && !ValidLauncherLayoutMargins(-1));
    puts("native snapshots: schemas 1-9 migrate, native Pad Dock persists in schema 10, small-window menu in schema 11, share-app menu in schema 12, workspace loop in schema 13, recents header mode in schema 14, badge colour in schema 15, folder close on launch in schema 16, Dock glass geometry record with adaptive flag, launcher layout margins record");
}
