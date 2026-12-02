// SPDX-License-Identifier: Apache-2.0
//
// The launcher's (com.miui.home) native rules, as the shared runtime sees them.
// Lifecycle dispatch (prepare, apply, pending check, maintenance, library-load,
// config refresh, post-fork resets) comes only from here. Settings still reach
// each rule through the runtime's own Set* calls.
#include "native_rule_registry.h"

#include "assistant_widget_rule.h"
#include "badge_color_rule.h"
#include "clear_button_rule.h"
#include "dart_rule_support.h"
#include "dart_targets.h"
#include "desktop_grid_rule.h"
#include "dock_native_rule.h"
#include "folder_columns_rule.h"
#include "folder_launch_close_rule.h"
#include "folder_stack_rule.h"
#include "icon_scale_rule.h"
#include "icon_theme_rule.h"
#include "launcher_margin_rule.h"
#include "launcher_share_app_rule.h"
#include "launcher_small_window_rule.h"
#include "recents_haptic_rule.h"
#include "recents_header_rule.h"
#include "widget_stack_rule.h"
#include "workspace_loop_rule.h"
#include "xiaoai_gesture_rule.h"

namespace hypertweak::native {
namespace {

// The grid bridge also forces icon-scale preparation: the icon frame hook
// carries the grid's frame boundary.
inline bool GridBridge() { return DesktopGridNeedsPreparation() || DesktopGridBridgeWanted(); }

// Resolves one spec on the worker when the rule wants it; idle rules are ready.
template <const dart::TargetSpec& kSpec>
bool ResolveWhenWanted(void* handle, bool wanted) {
    return !wanted || PrepareDartRuleTarget(handle, kSpec);
}
template <bool (*kApply)(void*)>
void ApplyIgnoringResult(void* handle) { (void)kApply(handle); }

// Table order is the apply order. Rows with no apply step go last.
constexpr NativeRuleDescriptor kRules[] = {
    {"recents_clear_button",
     [](void*) { return ClearButtonHiddenRequested(); }, true,
     ResolveWhenWanted<dart::kRecentsClearButtonTarget>, true,
     [](void* h) { return ApplyClearButtonRule(h); }, ClearButtonRuleReason,
     MaintainClearButtonRuleOnActionDown, true,
     OnClearButtonLibraryLoaded, RefreshClearButtonConfig,
     nullptr, ResetClearButtonStateAfterFork},
    {"folder_columns",
     [](void*) { return FolderColumnsRequested() != 3; }, true,
     ResolveWhenWanted<dart::kFolderColumnsTarget>, true,
     [](void* h) { return ApplyFolderColumnsRule(h); }, FolderColumnsRuleReason,
     MaintainFolderColumnsRuleOnActionDown, true,
     OnFolderColumnsLibraryLoaded, RefreshFolderColumnsConfig,
     nullptr, ResetFolderColumnsStateAfterFork},
    {"assistant_android_widgets",
     [](void*) { return AssistantWidgetAllowedRequested(); }, true,
     ResolveWhenWanted<dart::kAssistantWidgetTarget>, true,
     [](void* h) { return ApplyAssistantWidgetRule(h); }, AssistantWidgetRuleReason,
     MaintainAssistantWidgetRuleOnActionDown, false,
     OnAssistantWidgetLibraryLoaded, RefreshAssistantWidgetConfig,
     nullptr, ResetAssistantWidgetStateAfterFork},
    {"native_dock",
     [](void*) { return NativeDockRequested(); }, false,
     [](void* h, bool wanted) { return !wanted || PrepareNativeDockRule(h); }, true,
     ApplyNativeDockRule, NativeDockRuleReason,
     nullptr, false, nullptr, nullptr,
     ResetNativeDockAfterFork, nullptr},
    {"recents_card_haptic",
     [](void*) { return RecentsHapticRequested(); }, false,
     ResolveWhenWanted<dart::kRecentsHapticTarget>, true,
     ApplyRecentsHapticRule, RecentsHapticRuleReason,
     ApplyIgnoringResult<ApplyRecentsHapticRule>, false, nullptr, nullptr,
     ResetRecentsHapticAfterFork, nullptr},
    {"folder_stack_preview",
     [](void*) { return FolderStackRequested(); }, false,
     ResolveWhenWanted<dart::kFolderStackTarget>, true,
     ApplyFolderStackRule, FolderStackRuleReason,
     ApplyIgnoringResult<ApplyFolderStackRule>, false, nullptr, nullptr,
     ResetFolderStackAfterFork, nullptr},
    {"android_widget_stack",
     [](void*) { return AndroidWidgetStackRequested(); }, false,
     ResolveWhenWanted<dart::kWidgetStackTarget>, true,
     ApplyAndroidWidgetStackRule, AndroidWidgetStackRuleReason,
     ApplyIgnoringResult<ApplyAndroidWidgetStackRule>, false, nullptr, nullptr,
     ResetAndroidWidgetStackAfterFork, nullptr},
    {"xiaoai_gesture_options",
     [](void*) { return XiaoaiGestureOptionsRequested(); }, false,
     ResolveWhenWanted<dart::kXiaoaiGestureOptionsTarget>, true,
     ApplyXiaoaiGestureOptionsRule, XiaoaiGestureOptionsReason,
     nullptr, false, nullptr, nullptr,
     ResetXiaoaiGestureOptionsAfterFork, nullptr},
    {"workspace_loop",
     [](void*) { return WorkspaceLoopNeedsPreparation(); }, false,
     [](void* h, bool) { return PrepareWorkspaceLoopTargets(h); }, true,
     ApplyWorkspaceLoopRule, WorkspaceLoopRuleReason,
     ApplyIgnoringResult<ApplyWorkspaceLoopRule>, false, nullptr, nullptr,
     ResetWorkspaceLoopAfterFork, nullptr},
    {"recents_header",
     [](void*) { return RecentsHeaderNeedsPreparation(); }, false,
     [](void* h, bool) { return PrepareRecentsHeaderTargets(h); }, true,
     ApplyRecentsHeaderRule, RecentsHeaderRuleReason,
     ApplyIgnoringResult<ApplyRecentsHeaderRule>, false, nullptr, nullptr,
     ResetRecentsHeaderAfterFork, nullptr},
    {"badge_color",
     [](void*) { return BadgeColorNeedsPreparation(); }, false,
     [](void* h, bool) { return PrepareBadgeColorTargets(h); }, true,
     ApplyBadgeColorRule, BadgeColorRuleReason,
     ApplyIgnoringResult<ApplyBadgeColorRule>, false, nullptr, nullptr,
     ResetBadgeColorAfterFork, nullptr},
    {"desktop_icon_theme",
     [](void*) { return IconThemeNeedsPreparation(); }, false,
     ResolveWhenWanted<dart::kIconThemeTarget>, true,
     ApplyIconThemeRule, IconThemeReason,
     nullptr, false, nullptr, nullptr,
     ResetIconThemeAfterFork, nullptr},
    // Not in the pending check: the grid reports its own staged progress.
    {"desktop_grid_pipeline",
     [](void*) { return GridBridge(); }, false,
     [](void* h, bool wanted) {
         return !wanted || (PrepareDartRuleTarget(h, dart::kDesktopGridTarget) &&
                            PrepareDesktopGridLayout(h));
     }, true,
     ApplyDesktopGridRule, nullptr,
     nullptr, false, nullptr, nullptr,
     ResetDesktopGridAfterFork, nullptr},
    {"desktop_icon_scale",
     [](void*) { return DesktopIconScaleNeedsPreparation() || GridBridge(); }, false,
     ResolveWhenWanted<dart::kIconScaleTarget>, true,
     ApplyDesktopIconScaleRule, DesktopIconScaleReason,
     nullptr, false, nullptr, nullptr,
     ResetDesktopIconScaleAfterFork, nullptr},
    // Menu and layout gates install while preparing; they have no apply step and
    // their own install state, so preparation does not wait on them.
    {"launcher_small_window",
     LauncherSmallWindowNeedsPreparation, false,
     [](void* h, bool) { PrepareLauncherSmallWindowRule(h); return true; }, false,
     nullptr, nullptr, nullptr, false, nullptr, nullptr, nullptr, nullptr},
    {"launcher_share_app",
     LauncherShareAppNeedsPreparation, false,
     [](void* h, bool) { PrepareLauncherShareAppRule(h); return true; }, false,
     nullptr, nullptr, nullptr, false, nullptr, nullptr, nullptr, nullptr},
    {"folder_launch_close",
     FolderLaunchCloseNeedsPreparation, false,
     [](void* h, bool) { PrepareFolderLaunchCloseRule(h); return true; }, false,
     nullptr, nullptr, nullptr, false, nullptr, nullptr, nullptr, nullptr},
    {"launcher_margin",
     LauncherMarginNeedsPreparation, false,
     [](void* h, bool) {
         PrepareLauncherMarginRule(h);
         // New margins reach the host through a grid reload on the frame bridge.
         if (LauncherMarginTakeReload()) RequestDesktopGridReload();
         return true;
     }, false,
     nullptr, nullptr, nullptr, false, nullptr, nullptr, nullptr, nullptr},
};
constexpr size_t kRuleCount = sizeof(kRules) / sizeof(kRules[0]);

constexpr const NativeRuleDescriptor* Rule(const char* id) {
    for (const auto& rule : kRules) {
        const char* a = rule.id;
        const char* b = id;
        while (*a != '\0' && *a == *b) { ++a; ++b; }
        if (*a == *b) return &rule;
    }
    return nullptr;
}

// Standalone gates first, then the scanned contracts; the grid prepares after
// icon scale (whose frame hook carries the grid boundary) and the Dock last.
constexpr const NativeRuleDescriptor* kPrepareOrder[] = {
    Rule("launcher_small_window"), Rule("launcher_share_app"),
    Rule("folder_launch_close"), Rule("launcher_margin"),
    Rule("workspace_loop"), Rule("recents_header"), Rule("badge_color"),
    Rule("recents_clear_button"), Rule("folder_columns"),
    Rule("assistant_android_widgets"), Rule("recents_card_haptic"),
    Rule("folder_stack_preview"), Rule("xiaoai_gesture_options"),
    Rule("android_widget_stack"), Rule("desktop_icon_theme"),
    Rule("desktop_icon_scale"), Rule("desktop_grid_pipeline"), Rule("native_dock"),
};
// Icon scale releases its frame hook before the grid and theme state it reads.
constexpr const NativeRuleDescriptor* kResetOrder[] = {
    Rule("native_dock"), Rule("recents_card_haptic"), Rule("folder_stack_preview"),
    Rule("android_widget_stack"), Rule("xiaoai_gesture_options"),
    Rule("workspace_loop"), Rule("recents_header"), Rule("badge_color"),
    Rule("desktop_icon_scale"), Rule("desktop_grid_pipeline"), Rule("desktop_icon_theme"),
};

bool PollGridStorage() {
    const int before = DesktopGridStage();
    PrepareDesktopGridStorage();
    return DesktopGridStage() != before;
}

constexpr NativeHostRules kLauncherRules = {
    "com.miui.home", kRules, kRuleCount,
    kPrepareOrder, sizeof(kPrepareOrder) / sizeof(kPrepareOrder[0]),
    kResetOrder, sizeof(kResetOrder) / sizeof(kResetOrder[0]),
    PrepareDesktopGridStorage, DesktopGridReadbackDelay, PollGridStorage,
};
static_assert(ValidNativeHostRules(kLauncherRules),
              "every rule with a prepare/reset step must appear once in that phase's order");

}  // namespace

const NativeHostRules& CurrentNativeHostRules() { return kLauncherRules; }

}  // namespace hypertweak::native
