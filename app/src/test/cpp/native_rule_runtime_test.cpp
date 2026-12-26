// SPDX-License-Identifier: Apache-2.0
// Executes the actual Bionic worker with a simulated LSPosed dlopen callback.
#include "native_rule_runtime.h"
#include "native_rule_registry.h"
#include "native_rule_events.h"
#include "dart_targets.h"
#include <atomic>
#include <assert.h>
#include <stdio.h>
#include <unistd.h>
#include <string.h>
namespace {
std::atomic<bool> hidden{false}, recents_haptic{false}, folder_stack{false}, widget_stack{false}, xiaoai_options{false};
std::atomic<int32_t> columns{3}, icon_percent{-1}, icon_theme_mode{0};
std::atomic<unsigned> queries{0}, preparations{0}, saves{0}, ready{0};
std::atomic<int> grid_stage{0};
std::atomic<unsigned> readbacks{0};
std::atomic<bool> block{false}, entered{false};
std::atomic<bool> reject_optional{false};
std::atomic<int> grid_requested{0};
std::atomic<unsigned> grid_targets{0},grid_layouts{0};
void Wait(std::atomic<unsigned>& value, unsigned expected) {
    for (unsigned i = 0u; i < 200u && value.load() < expected; ++i) usleep(10000);
    assert(value.load() >= expected);
}
}
extern "C" bool HyperTweakIsLauncherProcess() { return true; }
extern "C" void HyperTweakSetContextualSearchLongPress(bool) {}
extern "C" bool HyperTweakNotifyNativeRulePrepared() {
    assert(!hypertweak::native::NativeRuleLibraryQueryActive());
    ++ready;
    hypertweak::native::ApplyPreparedNativeRules(); // Completion/replay cannot requeue itself.
    return true;
}
extern "C" void* __wrap_dlopen(const char*, int) {
    ++queries;
    assert(hypertweak::native::NativeRuleLibraryQueryActive());
    // Exactly the synchronous re-entry that produced the reported busy loop.
    hypertweak::native::ObserveNativeRuleDartLibrary(reinterpret_cast<void*>(1));
    hypertweak::native::RequestNativeRulePreparation();
    return reinterpret_cast<void*>(1);
}
extern "C" int __wrap_dlclose(void*) { return 0; }
namespace hypertweak::native {
void LogInfo(const char*, ...) {}
void LogWarn(const char*, ...) {}
void SetClearButtonHidden(bool value) { hidden.store(value); }
void SetFolderColumns(int32_t value) { columns.store(value); }
bool ClearButtonHiddenRequested() { return hidden.load(); }
int32_t FolderColumnsRequested() { return columns.load(); }
bool ApplyClearButtonRule(void*) { return true; }
void SetNativeDockEnabled(bool) {}
bool SetNativeDockGlassGeometry(uint32_t) { return true; }
bool NativeDockRequested() { return false; }
bool PrepareNativeDockRule(void*) { return true; }
bool ApplyNativeDockRule(void*) { return true; }
const char* NativeDockRuleReason() { return "disabled"; }
void ResetNativeDockAfterFork() {}
void SetAndroidWidgetStackEnabled(bool value) { widget_stack.store(value); }
bool AndroidWidgetStackRequested() { return widget_stack.load(); }
bool ApplyAndroidWidgetStackRule(void*) { return true; }
const char* AndroidWidgetStackRuleReason() { return "disabled"; }
void ResetAndroidWidgetStackAfterFork() {}
void SetIconTheme(int mode){icon_theme_mode.store(mode);}
bool IconThemeNeedsPreparation(){return icon_theme_mode.load()!=0;}
bool ApplyIconThemeRule(void*){return true;}
void ResetIconThemeAfterFork(){}
const char* IconThemeReason(){return "disabled";}
void SetDesktopGrid(int value) {grid_requested.store(value);}
void RequestDesktopGridReload() {}
void SetDesktopGridBridgeWanted(bool) {}
bool DesktopGridBridgeWanted() { return false; }
bool DesktopGridNeedsPreparation(){return grid_requested.load()!=0;}
bool PrepareDesktopGridLayout(void*){++grid_layouts;return true;}
void PrepareDesktopGridStorage(){if(grid_stage.load()==5 && ++readbacks==3)grid_stage.store(0);}
int DesktopGridReadbackDelay(){return grid_stage.load()==5?20:-1;}
int DesktopGridStage(){return grid_stage.load();}
bool ApplyDesktopGridRule(void*){return true;}
void ResetDesktopGridAfterFork(){}
void SetDesktopIconPercent(int v) { icon_percent.store(v); }
int DesktopIconPercentRequested() { return icon_percent.load(); }
bool DesktopIconScaleNeedsPreparation() { return icon_percent.load()!=-1; }
bool ApplyDesktopIconScaleRule(void*) { return true; }
const char* DesktopIconScaleReason() { return "disabled"; }
void ResetDesktopIconScaleAfterFork() {}
void SetXiaoaiGestureOptionsEnabled(bool v) { xiaoai_options.store(v); }
bool XiaoaiGestureOptionsRequested() { return xiaoai_options.load(); }
bool ApplyXiaoaiGestureOptionsRule(void*) { return true; }
const char* XiaoaiGestureOptionsReason() { return "disabled"; }
void ResetXiaoaiGestureOptionsAfterFork() {}
void SetLauncherSmallWindowEnabled(bool) {}
bool LauncherSmallWindowNeedsPreparation(void*) { return false; }
void PrepareLauncherSmallWindowRule(void*) {}
void SetLauncherShareAppEnabled(bool) {}
bool LauncherShareAppNeedsPreparation(void*) { return false; }
void PrepareLauncherShareAppRule(void*) {}
void SetLauncherShortcutManagementEnabled(bool) {}
bool LauncherShortcutManagementNeedsPreparation(void*) { return false; }
void PrepareLauncherShortcutManagementRule(void*) {}
void SetTitleAliasEnabled(bool) {}
bool TitleAliasNeedsPreparation() { return false; }
bool PrepareTitleAliasTargets(void*) { return true; }
bool ApplyTitleAliasRule(void*) { return true; }
const char* TitleAliasRuleReason() { return "disabled"; }
void ResetTitleAliasAfterFork() {}
void SetFolderLaunchCloseEnabled(bool) {}
bool FolderLaunchCloseNeedsPreparation(void*) { return false; }
void PrepareFolderLaunchCloseRule(void*) {}
void SetLauncherMargins(int, int) {}
bool LauncherMarginNeedsPreparation(void*) { return false; }
void PrepareLauncherMarginRule(void*) {}
bool LauncherMarginTakeReload() { return false; }
void SetWorkspaceLoopEnabled(bool) {}
bool WorkspaceLoopNeedsPreparation() { return false; }
// Every preparation pass runs this unconditional step exactly once, like the
// former bulk resolver; the worker counts and blocks here.
bool PrepareWorkspaceLoopTargets(void*) {
    ++preparations;
    entered.store(true);
    while (block.load()) usleep(1000);
    return !reject_optional.load();
}
bool ApplyWorkspaceLoopRule(void*) { return true; }
const char* WorkspaceLoopRuleReason() { return "disabled"; }
void ResetWorkspaceLoopAfterFork() {}
void SetRecentsHeaderMode(uint32_t) {}
uint32_t RecentsHeaderMode() { return 0u; }
bool RecentsHeaderNeedsPreparation() { return false; }
bool PrepareRecentsHeaderTargets(void*) { return true; }
bool ApplyRecentsHeaderRule(void*) { return true; }
const char* RecentsHeaderRuleReason() { return "disabled"; }
void ResetRecentsHeaderAfterFork() {}
void SetWidgetClockEnabled(bool) {}
bool WidgetClockNeedsPreparation(void*) { return false; }
bool PrepareWidgetClock(void*, bool) { return true; }
bool ValidBottomCornerActions(int32_t packed) { return packed == 0; }
void SetBottomCornerActions(int32_t) {}
bool BottomCornerActionsRequested() { return false; }
bool ApplyBottomCornerActions(void*) { return true; }
const char* BottomCornerActionsReason() { return "disabled"; }
void ResetBottomCornerActionsAfterFork() {}
void SetBadgeColorEnabled(bool) {}
bool BadgeColorRequested() { return false; }
bool BadgeColorNeedsPreparation() { return false; }
bool PrepareBadgeColorTargets(void*) { return true; }
bool ApplyBadgeColorRule(void*) { return true; }
const char* BadgeColorRuleReason() { return "disabled"; }
void ResetBadgeColorAfterFork() {}
bool SetBadgeColorTable(const uint64_t*, size_t) { return true; }
uint32_t BadgeColorTableSize() { return 0u; }
void SetFolderStackEnabled(bool value) { folder_stack.store(value); }
bool FolderStackRequested() { return folder_stack.load(); }
bool ApplyFolderStackRule(void*) { return true; }
const char* FolderStackRuleReason() { return "disabled"; }
void ResetFolderStackAfterFork() {}
void SetRecentsHapticEnabled(bool value) { recents_haptic.store(value); }
bool RecentsHapticRequested() { return recents_haptic.load(); }
bool ApplyRecentsHapticRule(void*) { return true; }
const char* RecentsHapticRuleReason() { return "disabled"; }
void ResetRecentsHapticAfterFork() {}
bool ApplyFolderColumnsRule(void*) { return true; }
void SetAssistantWidgetAllowed(bool) {}
bool AssistantWidgetAllowedRequested() { return false; }
bool ApplyAssistantWidgetRule(void*) { return true; }
const char* AssistantWidgetRuleReason() { return "disabled"; }
const char* ClearButtonRuleReason() { return "installed"; }
const char* FolderColumnsRuleReason() { return "installed"; }
void InvalidateFailedDartRuleTargets() {}
void ResetDartRulePreparationAfterFork() {}
void LockDartRulePreparationForFork() {}
void UnlockDartRulePreparationAfterFork() {}
namespace dart {
const TargetSpec kRecentsClearButtonTarget{"recents_clear_button", "", nullptr, 0};
const TargetSpec kFolderColumnsTarget{"folder_columns", "", nullptr, 0};
const TargetSpec kAssistantWidgetTarget{"assistant_android_widgets", "", nullptr, 0};
const TargetSpec kRecentsHapticTarget{"recents_card_haptic", "", nullptr, 0};
const TargetSpec kBottomCornerTarget{"bottom_corner_actions", "", nullptr, 0};
const TargetSpec kFolderStackTarget{"folder_stack_preview", "", nullptr, 0};
const TargetSpec kWidgetStackTarget{"android_widget_stack", "", nullptr, 0};
const TargetSpec kXiaoaiGestureOptionsTarget{"xiaoai_gesture_options", "", nullptr, 0};
const TargetSpec kIconThemeTarget{"desktop_icon_theme", "", nullptr, 0};
const TargetSpec kIconScaleTarget{"desktop_icon_scale", "", nullptr, 0};
const TargetSpec kDesktopGridTarget{"desktop_grid", "", nullptr, 0};
}
bool PrepareDartRuleTarget(void*, const dart::TargetSpec& spec) {
    if (&spec == &dart::kDesktopGridTarget) ++grid_targets;
    return true;
}
// Legacy rule entry points the launcher table also names.
void MaintainClearButtonRuleOnActionDown(void*) {}
void MaintainFolderColumnsRuleOnActionDown(void*) {}
void MaintainAssistantWidgetRuleOnActionDown(void*) {}
void OnClearButtonLibraryLoaded(const char*, void*) {}
void OnFolderColumnsLibraryLoaded(const char*, void*) {}
void OnAssistantWidgetLibraryLoaded(const char*, void*) {}
void ResetClearButtonStateAfterFork() {}
void ResetFolderColumnsStateAfterFork() {}
void ResetAssistantWidgetStateAfterFork() {}
bool ReadNativeRecord(const char*, void*, size_t) { return false; }
void DeleteNativeRecord(const char*) {}
bool WriteNativeRecord(const char*, const void*, size_t) { ++saves; return true; }
}
// A SystemUI carrier as the capture builds it: the positional fields the test
// grew up with, the rest absent.
bool Receive(bool hidden, int32_t columns, bool contextual, int64_t revision, bool widgets = false,
             bool haptic = false, bool stack = false, bool widget_stack = false, bool xiaoai = false,
             int32_t icon_percent = -1, int32_t grid = 0, int32_t theme = 0) {
    using namespace hypertweak::native;
    const auto& host = CurrentNativeHostRules();
    NativeSettingValues values{};
    auto put = [&](const char* extra, int32_t value) {
        for (size_t index = 0u; index < host.setting_count; ++index) {
            if (strcmp(host.settings[index].extra, extra) != 0) continue;
            values.value[index] = value;
            values.present |= 1u << index;
        }
    };
    put("hypertweak_rule_hide_clear", hidden); put("hypertweak_rule_folder_columns", columns);
    put("hypertweak_rule_contextual_search", contextual); put("hypertweak_rule_assistant_widgets", widgets);
    put("hypertweak_rule_recents_haptic", haptic); put("hypertweak_rule_folder_stack", stack);
    put("hypertweak_rule_widget_stack", widget_stack); put("hypertweak_rule_xiaoai_options", xiaoai);
    put("hypertweak_rule_icon_percent", icon_percent); put("hypertweak_rule_desktop_grid", grid);
    put("hypertweak_rule_icon_theme_mode", theme);
    return ReceiveNativeRuleSettings(values, revision);
}
int main() {
    {
        const auto& host = hypertweak::native::CurrentNativeHostRules();
        assert(hypertweak::native::NativeSettingDefaultsValid(host.settings, host.setting_count));
    }
    using namespace hypertweak::native;
    assert(Receive(true, 4, false, 100));
    Wait(preparations, 1);
    Wait(ready, 1);
    usleep(200000);
    for (unsigned i = 0u; i < 10000u; ++i) RequestNativeRulePreparation();
    usleep(200000);
    assert(queries.load() == 1u && preparations.load() == 1u && saves.load() == 1u);
    assert(!Receive(false, 3, false, 99));
    assert(!Receive(false, 3, false, 100));
    assert(Receive(true, 4, false, 100));
    usleep(100000);
    assert(preparations.load() == 1u && hidden.load() && columns.load() == 4);

    block.store(true); entered.store(false);
    assert(Receive(true, 5, false, 101));
    Wait(preparations, 2);
    assert(entered.load());
    assert(Receive(true, 4, false, 102));
    block.store(false);
    Wait(preparations, 3);
    usleep(200000);
    assert(preparations.load() == 3u && queries.load() == 1u && columns.load() == 4);
    for (unsigned i = 0u; i < 10000u; ++i) ApplyPreparedNativeRules();
    usleep(200000);
    assert(preparations.load() == 3u && queries.load() == 1u);
    assert(Receive(true, 4, false, 103, false, true));
    Wait(preparations, 4);
    assert(recents_haptic.load());
    assert(!Receive(true, 4, false, 103, false, false));
    assert(recents_haptic.load());
    assert(Receive(true, 4, false, 104, false, false));
    Wait(preparations, 5);
    assert(!recents_haptic.load());
    Wait(ready, 4);
    usleep(100000);
    assert(ready.load() == 4 && preparations.load() == 5);
    assert(Receive(true, 4, false, 105, false, false, true));
    Wait(preparations, 6); assert(folder_stack.load());
    assert(!Receive(true, 4, false, 105, false, false, false));
    assert(folder_stack.load());
    assert(Receive(true, 4, false, 106, false, false, false));
    Wait(preparations, 7); assert(!folder_stack.load());
    // The widget-stack bit rides the same schema and revision rules: an accepted
    // snapshot enables it, a stale revision is rejected without changing it.
    assert(Receive(true, 4, false, 107, false, false, false, true));
    Wait(preparations, 8); assert(widget_stack.load());
    assert(!Receive(true, 4, false, 107, false, false, false, false));
    assert(widget_stack.load());
    assert(Receive(true, 4, false, 108, false, false, false, false));
    Wait(preparations, 9); assert(!widget_stack.load());
    assert(Receive(true, 4, false, 109, false, false, false, false, true));
    Wait(preparations, 10); assert(xiaoai_options.load());
    assert(!Receive(true, 4, false, 109, false, false, false, false, false));
    assert(Receive(true, 4, false, 110, false, false, false, false, false));
    Wait(preparations, 11); assert(!xiaoai_options.load());
    usleep(200000);
    assert(Receive(true,4,false,111,false,false,false,false,false,-1,0,3));
    Wait(preparations,12);assert(icon_theme_mode.load()==3);
    assert(!Receive(true,4,false,111,false,false,false,false,false,-1,0,0));
    assert(icon_theme_mode.load()==3);
    assert(Receive(true,4,false,112,false,false,false,false,false,-1,0,0));
    Wait(preparations,13);assert(icon_theme_mode.load()==0);
    const auto before_wake=preparations.load(),before_ready=ready.load();
    assert(TryNotifyDesktopGridPreparation());
    Wait(preparations,before_wake+1);Wait(ready,before_ready+1);usleep(200000);
    assert(preparations.load()==before_wake+1);
    for(unsigned i=0;i<10000;++i)ApplyPreparedNativeRules();
    usleep(200000);assert(preparations.load()==before_wake+1);
    const auto poll_preparations=preparations.load(),poll_ready=ready.load();
    grid_stage.store(5);
    assert(TryNotifyDesktopGridPreparation());
    Wait(readbacks,3);Wait(ready,poll_ready+2);
    usleep(200000);
    assert(grid_stage.load()==0 && readbacks.load()==3);
    assert(preparations.load()==poll_preparations+1);
    assert(ready.load()==poll_ready+2);
    // A failed optional contract cannot short-circuit grid preparation or hide
    // the partial completion from apply boundaries. It must still sleep idle.
    reject_optional.store(true);
    const auto partial_preparations=preparations.load(),partial_ready=ready.load();
    assert(Receive(true,4,false,113,false,false,false,false,false,-1,8,1));
    Wait(preparations,partial_preparations+1);Wait(ready,partial_ready+1);
    assert(grid_targets.load()==1&&grid_layouts.load()==1);
    usleep(1200000);
    assert(preparations.load()==partial_preparations+1&&ready.load()==partial_ready+1);
    ApplyPreparedNativeRules(); // A real external boundary allows one bounded retry.
    Wait(preparations,partial_preparations+2);Wait(ready,partial_ready+2);
    assert(grid_targets.load()==2&&grid_layouts.load()==2);
    reject_optional.store(false);
    assert(Receive(true,4,false,114,false,false,false,false,false,-1,8,0));
    Wait(preparations,partial_preparations+3);Wait(ready,partial_ready+3);
    usleep(200000);
    for(unsigned i=0;i<10000;++i)ApplyPreparedNativeRules();
    usleep(200000);assert(preparations.load()==partial_preparations+3);
    puts("PASS: rejected optional feature leaves grid metadata and partial-completion ACK available; failure stays idle and retries only at an external boundary");
    puts("PASS: actual worker sleeps after self-callback, ready inputs stay idle, stale/conflicting revisions rejected, concurrent update drains once, recents haptic, folder stack and widget stack enable/conflict/disable; pending migration readback polls finitely without rescans and returns to idle");
}
