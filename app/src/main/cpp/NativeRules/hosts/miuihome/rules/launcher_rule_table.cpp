// SPDX-License-Identifier: Apache-2.0
//
// The launcher's (com.miui.home) native rules, as the shared runtime sees them.
// Lifecycle dispatch (prepare, apply, pending check, maintenance, library-load,
// config refresh, post-fork resets) and settings (wire extras, validation,
// persistence ids, legacy migration) come only from here.
#include "native_rule_registry.h"
#include "native_rule_runtime.h"
#include "native_rule_settings_record.h"
#include "native_store.h"

#include "assistant_widget_rule.h"
#include "badge_color_rule.h"
#include "bottom_corner_rule.h"
#include "clear_button_rule.h"
#include "dart_rule_support.h"
#include "dart_targets.h"
#include "desktop_grid_rule.h"
#include "dock_native_rule.h"
#include "folder_columns_rule.h"
#include "folder_launch_close_rule.h"
#include "folder_stack_rule.h"
#include "icon_scale_policy.h"
#include "icon_scale_rule.h"
#include "icon_theme_rule.h"
#include "launcher_margin_rule.h"
#include "launcher_share_app_rule.h"
#include "launcher_shortcut_management_rule.h"
#include "title_alias_rule.h"
#include "launcher_small_window_rule.h"
#include "recents_haptic_rule.h"
#include "recents_header_rule.h"
#include "widget_clock_rule.h"
#include "widget_stack_rule.h"
#include "workspace_loop_rule.h"
#include "xiaoai_gesture_rule.h"

extern "C" void HyperTweakSetContextualSearchLongPress(bool enabled);
extern "C" bool HyperTweakIsLauncherProcess();

namespace hypertweak::native {
namespace {

// ---- Settings -------------------------------------------------------------
//
// Ids are permanent and persisted; never reuse one. 12 is retired (automatic
// night refresh, legacy option bit 21). Extra names and types are the SystemUI
// wire format (NativeRuleStatePublisher) and must not change independently.
enum LauncherSettingId : uint16_t {
    kHideClear = 1, kFolderColumns = 2, kContextualSearch = 3, kAssistantWidgets = 4,
    kRecentsHaptic = 5, kFolderStack = 6, kWidgetStack = 7, kXiaoaiOptions = 8,
    kIconPercent = 9, kDesktopGrid = 10, kIconThemeMode = 11, /* 12 retired */
    kNativePadDock = 13, kSmallWindowMenu = 14, kShareAppMenu = 15, kWorkspaceLoop = 16,
    kRecentsHeader = 17, kBadgeColor = 18, kFolderLaunchClose = 19, kDockGlass = 20,
    kLayoutMargins = 21, kWidgetClock = 22, kBottomCorners = 23,
    kShortcutManagement = 24, kTitleAlias = 25,
};

constexpr bool ValidColumns(int32_t value) { return value >= 3 && value <= 5; }
constexpr bool ValidThemeMode(int32_t value) { return value >= 0 && value <= 4; }
constexpr bool ValidHeaderMode(int32_t value) {
    return value >= 0 && value <= static_cast<int32_t>(kRecentsHeaderMask);
}
bool ValidPercent(int32_t value) { return ValidIconPercent(value); }
bool ValidGrid(int32_t value) { return ValidDesktopGrid(value); }
bool ValidGlass(int32_t value) { return ValidNativeDockGlassGeometry(value); }
bool ValidMargins(int32_t value) { return ValidLauncherLayoutMargins(value); }

void ApplyLayoutMargins(int32_t value) {
    const auto packed = static_cast<uint32_t>(value);
    SetLauncherMargins(LauncherLayoutTop(packed), LauncherLayoutBottom(packed));
    // Live changes reach the host through a GridController reload on the frame bridge.
    SetDesktopGridBridgeWanted(packed != 0u);
}

using T = NativeSettingType;
using I = NativeInvalidSetting;
// Apply order. Margins stay last: they toggle the grid bridge.
constexpr NativeSettingSpec kSettings[] = {
    {kHideClear, "hide_clear", "hypertweak_rule_hide_clear", T::kBool, true, 0, nullptr, I::kRejectSnapshot,
     [](int32_t v) { SetClearButtonHidden(v != 0); }},
    {kFolderColumns, "folder_columns", "hypertweak_rule_folder_columns", T::kInt32, true, 3, ValidColumns, I::kRejectSnapshot,
     [](int32_t v) { SetFolderColumns(v); }},
    {kContextualSearch, "contextual_search", "hypertweak_rule_contextual_search", T::kBool, true, 0, nullptr, I::kRejectSnapshot,
     [](int32_t v) { HyperTweakSetContextualSearchLongPress(v != 0); }},
    {kAssistantWidgets, "assistant_widgets", "hypertweak_rule_assistant_widgets", T::kBool, true, 0, nullptr, I::kRejectSnapshot,
     [](int32_t v) { SetAssistantWidgetAllowed(v != 0); }},
    {kRecentsHaptic, "recents_haptic", "hypertweak_rule_recents_haptic", T::kBool, false, 0, nullptr, I::kRejectSnapshot,
     [](int32_t v) { SetRecentsHapticEnabled(v != 0); }},
    {kFolderStack, "folder_stack", "hypertweak_rule_folder_stack", T::kBool, false, 0, nullptr, I::kRejectSnapshot,
     [](int32_t v) { SetFolderStackEnabled(v != 0); }},
    {kWidgetStack, "widget_stack", "hypertweak_rule_widget_stack", T::kBool, false, 0, nullptr, I::kRejectSnapshot,
     [](int32_t v) { SetAndroidWidgetStackEnabled(v != 0); }},
    {kXiaoaiOptions, "xiaoai_options", "hypertweak_rule_xiaoai_options", T::kBool, false, 0, nullptr, I::kRejectSnapshot,
     [](int32_t v) { SetXiaoaiGestureOptionsEnabled(v != 0); }},
    {kIconPercent, "icon_percent", "hypertweak_rule_icon_percent", T::kInt32, false, -1, ValidPercent, I::kRejectSnapshot,
     [](int32_t v) { SetDesktopIconPercent(v); }},
    {kDesktopGrid, "desktop_grid", "hypertweak_rule_desktop_grid", T::kInt32, false, 0, ValidGrid, I::kRejectSnapshot,
     [](int32_t v) { SetDesktopGrid(v); }},
    {kIconThemeMode, "icon_theme_mode", "hypertweak_rule_icon_theme_mode", T::kInt32, false, 0, ValidThemeMode, I::kRejectSnapshot,
     [](int32_t v) { SetIconTheme(v); }},
    {kNativePadDock, "native_pad_dock", "hypertweak_rule_native_pad_dock", T::kBool, false, 0, nullptr, I::kRejectSnapshot,
     [](int32_t v) { SetNativeDockEnabled(v != 0); }},
    {kSmallWindowMenu, "small_window_menu", "hypertweak_rule_small_window_menu", T::kBool, false, 0, nullptr, I::kRejectSnapshot,
     [](int32_t v) { SetLauncherSmallWindowEnabled(v != 0); }},
    {kShareAppMenu, "share_app_menu", "hypertweak_rule_share_app_menu", T::kBool, false, 0, nullptr, I::kRejectSnapshot,
     [](int32_t v) { SetLauncherShareAppEnabled(v != 0); }},
    {kShortcutManagement, "shortcut_management", "hypertweak_rule_shortcut_management", T::kBool, false, 0, nullptr, I::kRejectSnapshot,
     [](int32_t v) { SetLauncherShortcutManagementEnabled(v != 0); }},
    {kTitleAlias, "title_alias", "hypertweak_rule_title_alias", T::kBool, false, 0, nullptr, I::kRejectSnapshot,
     [](int32_t v) { SetTitleAliasEnabled(v != 0); }},
    {kWorkspaceLoop, "workspace_loop", "hypertweak_rule_workspace_loop", T::kBool, false, 0, nullptr, I::kRejectSnapshot,
     [](int32_t v) { SetWorkspaceLoopEnabled(v != 0); }},
    {kRecentsHeader, "recents_header", "hypertweak_rule_recents_header", T::kInt32, false, 0, ValidHeaderMode, I::kRejectSnapshot,
     [](int32_t v) { SetRecentsHeaderMode(static_cast<uint32_t>(v)); }},
    {kBadgeColor, "badge_color", "hypertweak_rule_badge_color", T::kBool, false, 0, nullptr, I::kRejectSnapshot,
     [](int32_t v) { SetBadgeColorEnabled(v != 0); }},
    {kWidgetClock, "widget_clock", "hypertweak_rule_clock_widget", T::kBool, false, 0, nullptr, I::kRejectSnapshot,
     [](int32_t v) { SetWidgetClockEnabled(v != 0); }},
    {kFolderLaunchClose, "folder_launch_close", "hypertweak_rule_folder_launch_close", T::kBool, false, 0, nullptr, I::kRejectSnapshot,
     [](int32_t v) { SetFolderLaunchCloseEnabled(v != 0); }},
    // Absent or malformed geometry is the default, never a partial update.
    {kDockGlass, "dock_glass", "hypertweak_rule_dock_glass", T::kInt32, false,
     static_cast<int32_t>(kNativeDockGlassDefault), ValidGlass, I::kUseDefault,
     [](int32_t v) { (void)SetNativeDockGlassGeometry(static_cast<uint32_t>(v)); }},
    {kBottomCorners, "bottom_corners", "hypertweak_rule_bottom_corners", T::kInt32, false, 0,
     ValidBottomCornerActions, I::kUseDefault, SetBottomCornerActions},
    {kLayoutMargins, "layout_margins", "hypertweak_rule_layout_margins", T::kInt32, false, 0, ValidMargins, I::kUseDefault,
     ApplyLayoutMargins},
};
constexpr size_t kSettingCount = sizeof(kSettings) / sizeof(kSettings[0]);

constexpr size_t SettingIndex(uint16_t id) {
    for (size_t index = 0u; index < kSettingCount; ++index) {
        if (kSettings[index].id == id) return index;
    }
    return kMaxNativeSettings;
}
void Put(NativeSettingValues* values, uint16_t id, int32_t value) {
    const size_t index = SettingIndex(id);
    if (index >= kSettingCount) return;
    values->value[index] = value;
    values->present |= 1u << index;
}

// Schema <= 16 payloads kept three records: "settings" (hidden, columns and an
// options word), "dock_glass" and "layout_margins". Each restores on its own.
bool RestoreLegacySettings(NativeSettingValues* values) {
    NativeRuleSettingsRecord record{};
    bool migrated = false;
    const bool snapshot = ReadNativeRecord("settings", &record, sizeof(record)) &&
                          RestoreNativeRuleSettings(&record, &migrated);
    if (snapshot) {
        const uint32_t options = record.options;
        Put(values, kHideClear, record.hidden != 0u);
        Put(values, kFolderColumns, record.columns);
        Put(values, kContextualSearch, (options & 1u) != 0u);
        Put(values, kAssistantWidgets, (options & 2u) != 0u);
        Put(values, kRecentsHaptic, (options & 4u) != 0u);
        Put(values, kFolderStack, (options & 8u) != 0u);
        Put(values, kWidgetStack, (options & 16u) != 0u);
        Put(values, kXiaoaiOptions, (options & 32u) != 0u);
        Put(values, kIconPercent, static_cast<int32_t>((options >> 6u) & 255u) - 1);
        Put(values, kDesktopGrid, static_cast<int32_t>((options >> 14u) & 15u));
        Put(values, kIconThemeMode, static_cast<int32_t>((options >> 18u) & 7u));
        Put(values, kNativePadDock, (options & kNativePadDockOption) != 0u);
        Put(values, kSmallWindowMenu, (options & kLauncherSmallWindowOption) != 0u);
        Put(values, kShareAppMenu, (options & kLauncherShareAppOption) != 0u);
        Put(values, kWorkspaceLoop, (options & kWorkspaceLoopOption) != 0u);
        Put(values, kRecentsHeader,
            static_cast<int32_t>((options & kRecentsHeaderOptionMask) >> kRecentsHeaderOptionShift));
        Put(values, kBadgeColor, (options & kBadgeColorOption) != 0u);
        Put(values, kFolderLaunchClose, (options & kFolderLaunchCloseOption) != 0u);
    }
    NativeDockGlassRecord glass{};
    if (ReadNativeRecord("dock_glass", &glass, sizeof(glass)) && RestoreNativeDockGlass(glass)) {
        Put(values, kDockGlass, static_cast<int32_t>(glass.geometry));
    }
    LauncherLayoutMarginsRecord margins{};
    if (ReadNativeRecord("layout_margins", &margins, sizeof(margins)) && RestoreLauncherLayoutMargins(margins)) {
        Put(values, kLayoutMargins, static_cast<int32_t>(margins.packed));
    }
    return snapshot;
}
void RetireLegacySettings() {
    DeleteNativeRecord("settings");
    DeleteNativeRecord("dock_glass");
    DeleteNativeRecord("layout_margins");
}

// ---- Rules ----------------------------------------------------------------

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
     OnClearButtonLibraryLoaded,
     nullptr, ResetClearButtonStateAfterFork},
    {"folder_columns",
     [](void*) { return FolderColumnsRequested() != 3; }, true,
     ResolveWhenWanted<dart::kFolderColumnsTarget>, true,
     [](void* h) { return ApplyFolderColumnsRule(h); }, FolderColumnsRuleReason,
     MaintainFolderColumnsRuleOnActionDown, true,
     OnFolderColumnsLibraryLoaded,
     nullptr, ResetFolderColumnsStateAfterFork},
    {"bottom_corner_actions",
     [](void*) { return BottomCornerActionsRequested(); }, false,
     ResolveWhenWanted<dart::kBottomCornerTarget>, true,
     ApplyBottomCornerActions, BottomCornerActionsReason,
     nullptr, false, nullptr, ResetBottomCornerActionsAfterFork, nullptr},
    {"assistant_android_widgets",
     [](void*) { return AssistantWidgetAllowedRequested(); }, true,
     ResolveWhenWanted<dart::kAssistantWidgetTarget>, true,
     [](void* h) { return ApplyAssistantWidgetRule(h); }, AssistantWidgetRuleReason,
     MaintainAssistantWidgetRuleOnActionDown, false,
     OnAssistantWidgetLibraryLoaded,
     nullptr, ResetAssistantWidgetStateAfterFork},
    {"native_dock",
     [](void*) { return NativeDockRequested(); }, false,
     [](void* h, bool wanted) { return !wanted || PrepareNativeDockRule(h); }, true,
     ApplyNativeDockRule, NativeDockRuleReason,
     nullptr, false, nullptr,
     ResetNativeDockAfterFork, nullptr},
    {"recents_card_haptic",
     [](void*) { return RecentsHapticRequested(); }, false,
     ResolveWhenWanted<dart::kRecentsHapticTarget>, true,
     ApplyRecentsHapticRule, RecentsHapticRuleReason,
     ApplyIgnoringResult<ApplyRecentsHapticRule>, false, nullptr,
     ResetRecentsHapticAfterFork, nullptr},
    {"folder_stack_preview",
     [](void*) { return FolderStackRequested(); }, false,
     ResolveWhenWanted<dart::kFolderStackTarget>, true,
     ApplyFolderStackRule, FolderStackRuleReason,
     ApplyIgnoringResult<ApplyFolderStackRule>, false, nullptr,
     ResetFolderStackAfterFork, nullptr},
    {"android_widget_stack",
     [](void*) { return AndroidWidgetStackRequested(); }, false,
     ResolveWhenWanted<dart::kWidgetStackTarget>, true,
     ApplyAndroidWidgetStackRule, AndroidWidgetStackRuleReason,
     ApplyIgnoringResult<ApplyAndroidWidgetStackRule>, false, nullptr,
     ResetAndroidWidgetStackAfterFork, nullptr},
    {"xiaoai_gesture_options",
     [](void*) { return XiaoaiGestureOptionsRequested(); }, false,
     ResolveWhenWanted<dart::kXiaoaiGestureOptionsTarget>, true,
     ApplyXiaoaiGestureOptionsRule, XiaoaiGestureOptionsReason,
     nullptr, false, nullptr,
     ResetXiaoaiGestureOptionsAfterFork, nullptr},
    {"workspace_loop",
     [](void*) { return WorkspaceLoopNeedsPreparation(); }, false,
     [](void* h, bool) { return PrepareWorkspaceLoopTargets(h); }, true,
     ApplyWorkspaceLoopRule, WorkspaceLoopRuleReason,
     ApplyIgnoringResult<ApplyWorkspaceLoopRule>, false, nullptr,
     ResetWorkspaceLoopAfterFork, nullptr},
    {"recents_header",
     [](void*) { return RecentsHeaderNeedsPreparation(); }, false,
     [](void* h, bool) { return PrepareRecentsHeaderTargets(h); }, true,
     ApplyRecentsHeaderRule, RecentsHeaderRuleReason,
     ApplyIgnoringResult<ApplyRecentsHeaderRule>, false, nullptr,
     ResetRecentsHeaderAfterFork, nullptr},
    {"badge_color",
     [](void*) { return BadgeColorNeedsPreparation(); }, false,
     [](void* h, bool) { return PrepareBadgeColorTargets(h); }, true,
     ApplyBadgeColorRule, BadgeColorRuleReason,
     ApplyIgnoringResult<ApplyBadgeColorRule>, false, nullptr,
     ResetBadgeColorAfterFork, nullptr},
    {"title_alias",
     [](void*) { return TitleAliasNeedsPreparation(); }, false,
     [](void* h, bool) { return PrepareTitleAliasTargets(h); }, true,
     ApplyTitleAliasRule, TitleAliasRuleReason,
     ApplyIgnoringResult<ApplyTitleAliasRule>, false, nullptr,
     ResetTitleAliasAfterFork, nullptr},
    {"desktop_icon_theme",
     [](void*) { return IconThemeNeedsPreparation(); }, false,
     ResolveWhenWanted<dart::kIconThemeTarget>, true,
     ApplyIconThemeRule, IconThemeReason,
     nullptr, false, nullptr,
     ResetIconThemeAfterFork, nullptr},
    // Not in the pending check: the grid reports its own staged progress.
    {"desktop_grid_pipeline",
     [](void*) { return GridBridge(); }, false,
     [](void* h, bool wanted) {
         return !wanted || (PrepareDartRuleTarget(h, dart::kDesktopGridTarget) &&
                            PrepareDesktopGridLayout(h));
     }, true,
     ApplyDesktopGridRule, nullptr,
     nullptr, false, nullptr,
     ResetDesktopGridAfterFork, nullptr},
    {"desktop_icon_scale",
     [](void*) { return DesktopIconScaleNeedsPreparation() || GridBridge(); }, false,
     ResolveWhenWanted<dart::kIconScaleTarget>, true,
     ApplyDesktopIconScaleRule, DesktopIconScaleReason,
     nullptr, false, nullptr,
     ResetDesktopIconScaleAfterFork, nullptr},
    // Menu and layout gates install while preparing; they have no apply step and
    // their own install state, so preparation does not wait on them.
    {"launcher_small_window",
     LauncherSmallWindowNeedsPreparation, false,
     [](void* h, bool) { PrepareLauncherSmallWindowRule(h); return true; }, false,
     nullptr, nullptr, nullptr, false, nullptr, nullptr, nullptr},
    {"launcher_share_app",
     LauncherShareAppNeedsPreparation, false,
     [](void* h, bool) { PrepareLauncherShareAppRule(h); return true; }, false,
     nullptr, nullptr, nullptr, false, nullptr, nullptr, nullptr},
    {"launcher_shortcut_management",
     LauncherShortcutManagementNeedsPreparation, false,
     [](void* h, bool) { PrepareLauncherShortcutManagementRule(h); return true; }, false,
     nullptr, nullptr, nullptr, false, nullptr, nullptr, nullptr},
    {"widget_clock", WidgetClockNeedsPreparation, false, PrepareWidgetClock, false,
     nullptr, nullptr, nullptr, false, nullptr, nullptr, nullptr},
    {"folder_launch_close",
     FolderLaunchCloseNeedsPreparation, false,
     [](void* h, bool) { PrepareFolderLaunchCloseRule(h); return true; }, false,
     nullptr, nullptr, nullptr, false, nullptr, nullptr, nullptr},
    {"launcher_margin",
     LauncherMarginNeedsPreparation, false,
     [](void* h, bool) {
         PrepareLauncherMarginRule(h);
         // New margins reach the host through a grid reload on the frame bridge.
         if (LauncherMarginTakeReload()) RequestDesktopGridReload();
         return true;
     }, false,
     nullptr, nullptr, nullptr, false, nullptr, nullptr, nullptr},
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
    Rule("launcher_small_window"), Rule("launcher_share_app"), Rule("launcher_shortcut_management"),
    Rule("widget_clock"), Rule("folder_launch_close"), Rule("launcher_margin"),
    Rule("workspace_loop"), Rule("recents_header"), Rule("badge_color"),
    Rule("title_alias"),
    Rule("recents_clear_button"), Rule("folder_columns"),
    Rule("assistant_android_widgets"), Rule("recents_card_haptic"), Rule("bottom_corner_actions"),
    Rule("folder_stack_preview"), Rule("xiaoai_gesture_options"),
    Rule("android_widget_stack"), Rule("desktop_icon_theme"),
    Rule("desktop_icon_scale"), Rule("desktop_grid_pipeline"), Rule("native_dock"),
};
// Icon scale releases its frame hook before the grid and theme state it reads.
constexpr const NativeRuleDescriptor* kResetOrder[] = {
    Rule("native_dock"), Rule("recents_card_haptic"), Rule("folder_stack_preview"), Rule("bottom_corner_actions"),
    Rule("android_widget_stack"), Rule("xiaoai_gesture_options"),
    Rule("workspace_loop"), Rule("recents_header"), Rule("badge_color"),
    Rule("title_alias"),
    Rule("desktop_icon_scale"), Rule("desktop_grid_pipeline"), Rule("desktop_icon_theme"),
};

bool PollGridStorage() {
    const int before = DesktopGridStage();
    PrepareDesktopGridStorage();
    return DesktopGridStage() != before;
}

constexpr NativeHostRules kLauncherRules = {
    "com.miui.home", HyperTweakIsLauncherProcess, "libapp.so", kRules, kRuleCount,
    kPrepareOrder, sizeof(kPrepareOrder) / sizeof(kPrepareOrder[0]),
    kResetOrder, sizeof(kResetOrder) / sizeof(kResetOrder[0]),
    PrepareDesktopGridStorage, DesktopGridReadbackDelay, PollGridStorage,
    kSettings, kSettingCount, RestoreLegacySettings, RetireLegacySettings,
};
static_assert(ValidNativeHostRules(kLauncherRules),
              "every rule with a prepare/reset step must appear once in that phase's order");

}  // namespace

const NativeHostRules& CurrentNativeHostRules() { return kLauncherRules; }

}  // namespace hypertweak::native

// The native store lives in the host's own DE directory.
extern "C" const char* HyperTweakNativeStorePackage() {
    return hypertweak::native::CurrentNativeHostRules().host;
}

namespace hypertweak::native {

}  // namespace hypertweak::native
