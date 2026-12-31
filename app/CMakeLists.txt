# HyperTweak native hook payload.
#
# The launcher lifecycle and native hook framework are the upstream
# MiuiBackGestureHook implementation. HyperTweak adds the clear-button rule and
# its module-side config/status bridge around that entry point.
#
# Host-side authoring tool (NOT part of this target):
#
#   dart_probe resolves the Dart target registry against a real libapp.so, so a new
#   hook can be developed and regression-tested without a device. It shares
#   dart_image.cpp and dart_targets.cpp with this payload, so its verdict is the
#   payload's verdict. Build it with the host compiler:
#
#     clang++ -std=c++17 -O2 -Wall -Wextra -Werror -o /tmp/dart_probe \
#       -I dart -I hosts/miuihome/resolver -I hosts/miuihome/rules tools/dart_probe.cpp dart/dart_image.cpp \
#       dart/dart_target_spec.cpp hosts/miuihome/resolver/dart_targets.cpp
#
#   dart_targets.cpp includes the per-feature *_target.inc files from rules/, so the
#   rules/ include directory is required in addition to resolver/.
#
#   Usage:
#     dart_probe <libapp.so>                      # resolve + report every site
#     dart_probe <libapp.so> --expect site=0xADDR # assert a known RVA
#     dart_probe <libapp.so> --mutate 0xADDR      # fail-closed negative control
#     dart_probe <libapp.so> --classes 0xADDR     # dump instruction-class sequence
#
#   It has a main() and reads files, so it is deliberately absent from the source
#   list below; dart_rule_support.cpp likewise calls the Android-only upstream
#   image resolver and is not part of the host build.

cmake_minimum_required(VERSION 3.22)

project(hypertweak_native LANGUAGES CXX ASM)

if(NOT ANDROID)
    message(FATAL_ERROR "hypertweak_native must use the Android NDK toolchain")
endif()

if(NOT "${ANDROID_ABI}" STREQUAL "arm64-v8a")
    message(FATAL_ERROR "Only arm64-v8a is supported; got '${ANDROID_ABI}'")
endif()

# LSPlt supplies the PLT/GOT hook used for the MADV_DONTNEED page guard. It must
# be the 16 KB page-size build: the payload patches pages that the framework can
# otherwise discard on any device booted with 16 KB pages.
find_package(lsplt REQUIRED CONFIG)

set(HYPERTWEAK_NATIVE_TARGET hypertweak_native)
set(HYPERTWEAK_NATIVE_DIR "${CMAKE_CURRENT_SOURCE_DIR}/src/main/cpp/NativeRules")

add_library(${HYPERTWEAK_NATIVE_TARGET} SHARED
    "${HYPERTWEAK_NATIVE_DIR}/platform/logging.cpp"
    "${HYPERTWEAK_NATIVE_DIR}/dart/dart_image.cpp"
    "${HYPERTWEAK_NATIVE_DIR}/dart/dart_target_spec.cpp"
    "${HYPERTWEAK_NATIVE_DIR}/hosts/miuihome/resolver/dart_targets.cpp"
    "${HYPERTWEAK_NATIVE_DIR}/hosts/miuihome/rules/dock_native_rule.cpp"
    "${HYPERTWEAK_NATIVE_DIR}/hosts/miuihome/rules/launcher_small_window_rule.cpp"
    "${HYPERTWEAK_NATIVE_DIR}/hosts/miuihome/rules/launcher_share_app_rule.cpp"
    "${HYPERTWEAK_NATIVE_DIR}/hosts/miuihome/rules/launcher_shortcut_management_rule.cpp"
    "${HYPERTWEAK_NATIVE_DIR}/hosts/miuihome/rules/title_alias_rule.cpp"
    "${HYPERTWEAK_NATIVE_DIR}/hosts/miuihome/rules/title_alias_table.cpp"
    "${HYPERTWEAK_NATIVE_DIR}/hosts/miuihome/rules/title_alias_hook.S"
    "${HYPERTWEAK_NATIVE_DIR}/hosts/miuihome/rules/workspace_loop_rule.cpp"
    "${HYPERTWEAK_NATIVE_DIR}/hosts/miuihome/rules/workspace_loop_hook.S"
    "${HYPERTWEAK_NATIVE_DIR}/hosts/miuihome/rules/recents_header_rule.cpp"
    "${HYPERTWEAK_NATIVE_DIR}/hosts/miuihome/rules/recents_header_hook.S"
    "${HYPERTWEAK_NATIVE_DIR}/hosts/miuihome/rules/badge_color_rule.cpp"
    "${HYPERTWEAK_NATIVE_DIR}/hosts/miuihome/rules/folder_launch_close_rule.cpp"
    "${HYPERTWEAK_NATIVE_DIR}/hosts/miuihome/rules/launcher_margin_rule.cpp"
    "${HYPERTWEAK_NATIVE_DIR}/hosts/miuihome/rules/launcher_margin_hook.S"
    "${HYPERTWEAK_NATIVE_DIR}/hosts/miuihome/rules/badge_color_hook.S"
    "${HYPERTWEAK_NATIVE_DIR}/hosts/miuihome/rules/dock_native_hook.S"
    "${HYPERTWEAK_NATIVE_DIR}/host_runtime/dart_rule_support.cpp"
    "${HYPERTWEAK_NATIVE_DIR}/host_runtime/dart_resolution_cache.cpp"
    "${HYPERTWEAK_NATIVE_DIR}/platform/native_store.cpp"
    "${HYPERTWEAK_NATIVE_DIR}/host_runtime/native_rule_runtime.cpp"
    "${HYPERTWEAK_NATIVE_DIR}/hosts/miuihome/rules/launcher_rule_table.cpp"
    "${HYPERTWEAK_NATIVE_DIR}/platform/lsposed_hook_backend.cpp"
    "${HYPERTWEAK_NATIVE_DIR}/hosts/miuihome/resolver/runtime_profile_resolver.cpp"
    "${HYPERTWEAK_NATIVE_DIR}/hosts/miuihome/resolver/dart_runtime_resolver.cpp"
    "${HYPERTWEAK_NATIVE_DIR}/hosts/miuihome/resolver/return_home_blur_resolver.cpp"
    "${HYPERTWEAK_NATIVE_DIR}/hosts/miuihome/miui_home_native_hook.cpp"
"${HYPERTWEAK_NATIVE_DIR}/hosts/miuihome/transport/broadcast_bridge.cpp"
"${HYPERTWEAK_NATIVE_DIR}/hosts/miuihome/runtime/dart_state_hooks.cpp"
"${HYPERTWEAK_NATIVE_DIR}/hosts/miuihome/runtime/input_hooks.cpp"
"${HYPERTWEAK_NATIVE_DIR}/hosts/miuihome/runtime/back_gesture_bridge.cpp"
"${HYPERTWEAK_NATIVE_DIR}/hosts/miuihome/runtime/return_home_preview.cpp"
"${HYPERTWEAK_NATIVE_DIR}/hosts/miuihome/runtime/launcher_hooks.cpp"
    "${HYPERTWEAK_NATIVE_DIR}/hosts/miuihome/runtime/dart_state_publisher.cpp"
    "${HYPERTWEAK_NATIVE_DIR}/hosts/miuihome/runtime/dart_state_worker.cpp"
    "${HYPERTWEAK_NATIVE_DIR}/hosts/miuihome/runtime/dart_observer_retirement.cpp"
    "${HYPERTWEAK_NATIVE_DIR}/hosts/miuihome/transport/broadcast_transport.cpp"
    "${HYPERTWEAK_NATIVE_DIR}/hosts/miuihome/runtime/launcher_process_identity.cpp"
    "${HYPERTWEAK_NATIVE_DIR}/hosts/miuihome/runtime/dart_mapped_image.cpp"
    "${HYPERTWEAK_NATIVE_DIR}/hosts/miuihome/rules/assistant_widget_rule.cpp"
    "${HYPERTWEAK_NATIVE_DIR}/hosts/miuihome/rules/bottom_corner_rule.cpp"
    "${HYPERTWEAK_NATIVE_DIR}/hosts/miuihome/rules/bottom_corner_hook.S"
    "${HYPERTWEAK_NATIVE_DIR}/hosts/miuihome/rules/assistant_widget_hook.S"
    "${HYPERTWEAK_NATIVE_DIR}/hosts/miuihome/rules/desktop_grid_rule.cpp"
    "${HYPERTWEAK_NATIVE_DIR}/hosts/miuihome/rules/desktop_grid_hook.S"
    "${HYPERTWEAK_NATIVE_DIR}/hosts/miuihome/rules/icon_scale_rule.cpp"
    "${HYPERTWEAK_NATIVE_DIR}/hosts/miuihome/rules/icon_scale_hook.S"
    "${HYPERTWEAK_NATIVE_DIR}/hosts/miuihome/rules/icon_scale_gate.cpp"
    "${HYPERTWEAK_NATIVE_DIR}/hosts/miuihome/rules/icon_scale_gate_hook.S"
    "${HYPERTWEAK_NATIVE_DIR}/hosts/miuihome/rules/icon_scale_scope.cpp"
    "${HYPERTWEAK_NATIVE_DIR}/hosts/miuihome/rules/icon_scale_scope_hook.S"
    "${HYPERTWEAK_NATIVE_DIR}/hosts/miuihome/rules/icon_theme_rule.cpp"
    "${HYPERTWEAK_NATIVE_DIR}/hosts/miuihome/rules/icon_theme_hook.S"
    "${HYPERTWEAK_NATIVE_DIR}/hosts/miuihome/rules/xiaoai_gesture_rule.cpp"
    "${HYPERTWEAK_NATIVE_DIR}/hosts/miuihome/rules/xiaoai_gesture_hook.S"
    "${HYPERTWEAK_NATIVE_DIR}/hosts/miuihome/rules/recents_haptic_rule.cpp"
    "${HYPERTWEAK_NATIVE_DIR}/hosts/miuihome/rules/recents_haptic_hook.S"
    "${HYPERTWEAK_NATIVE_DIR}/hosts/miuihome/rules/widget_clock_hook.S"
    "${HYPERTWEAK_NATIVE_DIR}/hosts/miuihome/rules/widget_clock_rule.cpp"
    "${HYPERTWEAK_NATIVE_DIR}/hosts/miuihome/rules/widget_stack_rule.cpp"
    "${HYPERTWEAK_NATIVE_DIR}/hosts/miuihome/rules/widget_stack_hook.S"
    "${HYPERTWEAK_NATIVE_DIR}/hosts/miuihome/rules/folder_stack_rule.cpp"
    "${HYPERTWEAK_NATIVE_DIR}/hosts/miuihome/rules/folder_stack_hook.S"
    "${HYPERTWEAK_NATIVE_DIR}/hosts/miuihome/rules/clear_button_rule.cpp"
    "${HYPERTWEAK_NATIVE_DIR}/hosts/miuihome/rules/clear_button_hook.S"
    "${HYPERTWEAK_NATIVE_DIR}/hosts/miuihome/rules/folder_columns_rule.cpp"
    "${HYPERTWEAK_NATIVE_DIR}/hosts/miuihome/rules/folder_columns_hook.S"
    "${HYPERTWEAK_NATIVE_DIR}/hosts/miuihome/transport/broadcast_options_tail_hook.S"
    "${HYPERTWEAK_NATIVE_DIR}/hosts/miuihome/transport/broadcast_send_capture_hook.S"
    "${HYPERTWEAK_NATIVE_DIR}/hosts/miuihome/runtime/dart_state_hooks.S"
    "${HYPERTWEAK_NATIVE_DIR}/hosts/miuihome/runtime/island_spring_hook.S"
    "${HYPERTWEAK_NATIVE_DIR}/hosts/miuihome/runtime/contextual_home_action_hook.S"
)

target_include_directories(${HYPERTWEAK_NATIVE_TARGET} PRIVATE
    "${HYPERTWEAK_NATIVE_DIR}"
    "${HYPERTWEAK_NATIVE_DIR}/platform"
    "${HYPERTWEAK_NATIVE_DIR}/dart"
    "${HYPERTWEAK_NATIVE_DIR}/host_runtime"
    "${HYPERTWEAK_NATIVE_DIR}/hosts/miuihome"
    "${HYPERTWEAK_NATIVE_DIR}/hosts/miuihome/resolver"
    "${HYPERTWEAK_NATIVE_DIR}/hosts/miuihome/rules"
    "${HYPERTWEAK_NATIVE_DIR}/hosts/miuihome/runtime"
    "${HYPERTWEAK_NATIVE_DIR}/hosts/miuihome/transport"
)

target_compile_features(${HYPERTWEAK_NATIVE_TARGET} PRIVATE cxx_std_17)
target_compile_options(${HYPERTWEAK_NATIVE_TARGET} PRIVATE
    "$<$<AND:$<CONFIG:Release,RelWithDebInfo,MinSizeRel>,$<COMPILE_LANGUAGE:CXX>>:-Oz>"
    "$<$<AND:$<CONFIG:Release,RelWithDebInfo,MinSizeRel>,$<COMPILE_LANGUAGE:CXX>>:-flto=thin>"
    -fno-exceptions
    -fno-rtti
    -fno-threadsafe-statics
    -fvisibility=hidden
    -fvisibility-inlines-hidden
    -ffunction-sections
    -fdata-sections
    -mbranch-protection=standard
    -Wall
    -Wextra
    -Werror
)

target_link_options(${HYPERTWEAK_NATIVE_TARGET} PRIVATE
    "$<$<CONFIG:Release,RelWithDebInfo,MinSizeRel>:-Oz>"
    "$<$<CONFIG:Release,RelWithDebInfo,MinSizeRel>:-flto=thin>"
    "-Wl,--version-script=${HYPERTWEAK_NATIVE_DIR}/exports.map"
    -Wl,--gc-sections
    -Wl,--no-undefined
    -Wl,-z,relro
    -Wl,-z,now
    "-Wl,-rpath,$ORIGIN"
)

target_link_libraries(${HYPERTWEAK_NATIVE_TARGET} PRIVATE log dl lsplt::lsplt)

set_target_properties(${HYPERTWEAK_NATIVE_TARGET} PROPERTIES
    CXX_EXTENSIONS OFF
    OUTPUT_NAME "${HYPERTWEAK_NATIVE_TARGET}"
    LINK_DEPENDS "${HYPERTWEAK_NATIVE_DIR}/exports.map"
)

# HYPERTWEAK_DART_CACHE_KEY hashes the native sources (see app/build.gradle.kts). Persisted Dart
# offsets are invalidated when it changes, as well as on AOT identity.
target_compile_definitions(${HYPERTWEAK_NATIVE_TARGET} PRIVATE
    HYPERTWEAK_NATIVE_VERSION=${HYPERTWEAK_NATIVE_VERSION}
    HYPERTWEAK_DART_CACHE_KEY=${HYPERTWEAK_DART_CACHE_KEY}
)
