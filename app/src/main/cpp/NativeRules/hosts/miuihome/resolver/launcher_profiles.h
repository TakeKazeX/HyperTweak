#pragma once

#include <stddef.h>
#include <stdint.h>

namespace miui_home_profiles {

// The runtime-resolved launcher profile (and the Dart feature profile copied from
// it) carries the side-boundary business hook. The zero-initialized
// broadcast-only profile reads as kNone.
enum class BusinessHookTopology : uint8_t {
    kNone,
    kSideBoundaryOnly,
};

struct CodeFingerprint {
    uintptr_t offset;
    const uint8_t* bytes;
    size_t size;
};

struct LauncherProfile {
    const char* id;
    const char* version_name;
    uintptr_t image_span;
    uintptr_t entry_offset;
    const CodeFingerprint* identity_fingerprints;
    size_t identity_fingerprint_count;

    BusinessHookTopology business_topology;
    uintptr_t side_handler_offset;
    const uint8_t* side_handler_prologue;
    size_t side_handler_prologue_size;
    uintptr_t side_edge_field_offset;

    uintptr_t dart_snapshot_instructions_offset;
    uintptr_t dart_snapshot_build_id_offset;
    const uint8_t* dart_snapshot_build_id;
    size_t dart_snapshot_build_id_size;
    uintptr_t dart_drawer_progress_end_offset;
    const uint8_t* dart_drawer_progress_end_prologue;
    size_t dart_drawer_progress_end_prologue_size;
    uintptr_t dart_drawer_transition_complete_offset;
    const uint8_t* dart_drawer_transition_complete_prologue;
    size_t dart_drawer_transition_complete_prologue_size;
    uintptr_t dart_all_apps_state_slot_offset;
    uintptr_t dart_home_state_slot_offset;
    uintptr_t dart_overview_enter_offset;
    const uint8_t* dart_overview_enter_prologue;
    size_t dart_overview_enter_prologue_size;
    uintptr_t dart_overview_exit_offset;
    const uint8_t* dart_overview_exit_prologue;
    size_t dart_overview_exit_prologue_size;
    uintptr_t dart_editing_query_offset;
    const uint8_t* dart_editing_query_prologue;
    size_t dart_editing_query_prologue_size;
    uintptr_t dart_editing_query_return_offset_a;
    uintptr_t dart_editing_query_return_offset_b;

    uintptr_t contextual_long_press_handler_offset;
    const uint8_t* contextual_long_press_handler_prologue;
    size_t contextual_long_press_handler_prologue_size;
    uintptr_t contextual_search_invoke_offset;
    const uint8_t* contextual_search_invoke_prologue;
    size_t contextual_search_invoke_prologue_size;

    // Optional runtime-only XiaoAi visibility observer. This is the return
    // address of the uniquely resolved Bundle_get_boolean("isEnter") call,
    // not a version/profile offset supplied by the manifest.
    uintptr_t xiaoai_bundle_bool_return_offset;

    uintptr_t rstring_vtable_offset;
    uintptr_t runtime_pointer_offset;
    uintptr_t runtime_state_offset;

    // Dynamically resolved Dart AOT observation sites. These point to exact
    // four-instruction return epilogues; no Dart function entry is replaced.
    uintptr_t dart_drawer_transition_epilogue_offset;
    uintptr_t dart_overview_enter_epilogue_offset;
    uintptr_t dart_overview_exit_epilogue_offset;
    uintptr_t dart_home_surface_notify_offset;
    const uint8_t* dart_home_surface_notify_code;
    size_t dart_home_surface_notify_code_size;
    uintptr_t dart_home_surface_inactive_epilogue_offset;
    uintptr_t dart_home_surface_published_epilogue_offset;
    uint32_t dart_home_surface_interactable_offset;
    uint32_t dart_home_surface_type_from_offset;
    uint32_t contextual_long_press_completion_external;
};

}  // namespace miui_home_profiles
