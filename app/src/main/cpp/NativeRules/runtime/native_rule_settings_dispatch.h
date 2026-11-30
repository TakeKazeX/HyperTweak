// SPDX-License-Identifier: Apache-2.0
#pragma once
#include <stdint.h>
namespace hypertweak::native {
struct NativeRuleSettingsSnapshot {
    bool hidden = false;
    int32_t columns = 3;
    bool contextual = false;
    bool widgets = false;
    int64_t revision = 0;
    bool recents_haptic = false;
    bool folder_stack = false;
    bool widget_stack = false;
    bool xiaoai_options = false;
    int32_t icon_percent = -1;
    int32_t desktop_grid = 0;
    int32_t icon_theme_mode = 0;
    int64_t grid_nonce = 0;
    bool native_pad_dock = false;
    int32_t dock_glass = -1;  // absent: the default geometry
    bool small_window_menu = false;
    bool share_app_menu = false;
    bool workspace_loop = false;
    int32_t recents_header = 0;
    bool badge_color = false;
    bool folder_launch_close = false;
    int32_t layout_margins = 0;  // absent: the host layout
};
// Intent/Context belong to the native receiver callback. Capture only primitive
// values before forwarding: the downstream receiver may consume its arguments.
// Never inspect the borrowed Intent after the original dispatch returns.
using CaptureRuleSettings = bool (*)(void*, NativeRuleSettingsSnapshot*);
using ForwardRuleReceiver = void (*)(void*, void*, void*);
using AcceptRuleSettings = void (*)(const NativeRuleSettingsSnapshot&);
inline void DispatchNativeRuleSettings(void* receiver, void* context, void* intent,
        CaptureRuleSettings capture, ForwardRuleReceiver original, AcceptRuleSettings accept) {
    if (original == nullptr) return;
    NativeRuleSettingsSnapshot snapshot{};
    const bool captured = capture != nullptr && capture(intent, &snapshot);
    original(receiver, context, intent);
    if (captured && accept != nullptr) accept(snapshot);
}
}
