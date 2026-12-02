// SPDX-License-Identifier: Apache-2.0
//
// Launcher entry: native_init, the LSPosed library-load callback, launcher
// profile resolution, Dart owner lifecycle and the shared state the split groups
// (runtime/*_hooks.cpp, runtime/back_gesture_bridge.cpp,
// transport/broadcast_bridge.cpp) use through miui_home_hook_internal.h.
#include "miui_home_hook_internal.h"

extern "C" {

// These hidden symbols are shared with broadcast_options_tail_hook.S.  The
// hook must remain a raw AArch64 tail call: the private Rust method returns a
// 16-byte Result through x8, which cannot be expressed as an equivalent C++
// aggregate return without changing the platform ABI.
__attribute__((visibility("hidden")))
void* miui_home_hyos_broadcast_original = nullptr;
__attribute__((visibility("hidden")))
uintptr_t miui_home_hyos_broadcast_option_thread = 0u;
__attribute__((visibility("hidden")))
void* miui_home_hyos_broadcast_option_bundle = nullptr;
__attribute__((visibility("hidden")))
uint32_t miui_home_hyos_broadcast_option_state = 0u;

__attribute__((visibility("hidden")))
void MiuiHomeHyosBroadcastOptionsTailHook();

__attribute__((visibility("hidden")))
void MiuiHomeHyosInputMonitorPilferHook();

__attribute__((visibility("hidden")))
void MiuiHomeHyosDartDrawerTransitionEpilogueHook();

__attribute__((visibility("hidden")))
void MiuiHomeHyosDartOverviewEnterEpilogueHook();

__attribute__((visibility("hidden")))
void MiuiHomeHyosDartOverviewExitEpilogueHook();

__attribute__((visibility("hidden")))
void MiuiHomeHyosDartHomeSurfaceInactiveEpilogueHook();

__attribute__((visibility("hidden")))
void MiuiHomeHyosDartHomeSurfacePublishedEpilogueHook();

__attribute__((visibility("hidden")))
void MiuiHomeHyosInputMonitorPilferImpl(void* monitor, uintptr_t return_pc);

__attribute__((visibility("hidden")))
void* miui_home_hyos_dart_drawer_epilogue_original = nullptr;

__attribute__((visibility("hidden")))
void* miui_home_hyos_dart_overview_enter_epilogue_original = nullptr;

__attribute__((visibility("hidden")))
void* miui_home_hyos_dart_overview_exit_epilogue_original = nullptr;

__attribute__((visibility("hidden")))
void* miui_home_hyos_dart_editing_epilogue_original[2] = {};

// Dart AOT hooks update these cells directly in assembly.  Keep the symbols
// hidden so ADRP/ADD can address them without a GOT lookup, while C++ owns all
// publication and status-query reads outside the Dart thread.
// Dart observations are packed as (owner epoch << 2) | state, where state is
// 1=false and 2=true.  Publishing value and owner identity in one release
// store prevents a retired AOT mapping from being mistaken for the current
// launcher owner.
__attribute__((used, visibility("hidden")))
volatile uint64_t g_dart_state_owner_epoch = 1;
__attribute__((used, visibility("hidden")))
volatile int32_t g_dart_state_owner_pid = 0;
__attribute__((used, visibility("hidden")))
volatile uint64_t g_drawer_state_observation = 0;
__attribute__((used, visibility("hidden")))
volatile uint64_t g_overview_state_observation = 0;
__attribute__((used, visibility("hidden")))
volatile uint32_t g_overview_dart_enter_count = 0;
__attribute__((used, visibility("hidden")))
volatile uint32_t g_overview_dart_exit_count = 0;
__attribute__((used, visibility("hidden")))
volatile uint64_t g_editing_state_observation = 0;
__attribute__((used, visibility("hidden")))
volatile uint32_t g_editing_dart_observe_count = 0;
__attribute__((used, visibility("hidden")))
volatile uint32_t g_dart_state_publish_pending = 0;
__attribute__((used, visibility("hidden")))
volatile uint32_t g_dart_drawer_active_count = 0;
__attribute__((used, visibility("hidden")))
volatile uint32_t g_dart_overview_enter_active_count = 0;
__attribute__((used, visibility("hidden")))
volatile uint32_t g_dart_overview_exit_active_count = 0;
__attribute__((used, visibility("hidden")))
volatile uint32_t g_dart_editing_active_count = 0;
__attribute__((used, visibility("hidden")))
volatile uint32_t g_dart_drawer_retiring = 0;
__attribute__((used, visibility("hidden")))
volatile uint32_t g_dart_overview_enter_retiring = 0;
__attribute__((used, visibility("hidden")))
volatile uint32_t g_dart_overview_exit_retiring = 0;
__attribute__((used, visibility("hidden")))
volatile uint32_t g_dart_editing_retiring = 0;
__attribute__((used)) volatile uint32_t g_dart_remap_pending_mask = 0;
__attribute__((used)) volatile uint32_t g_dart_remap_repair_in_flight = 0;
__attribute__((used, visibility("hidden")))
volatile int32_t g_dart_state_publish_event_fd = -1;
__attribute__((used, visibility("hidden")))
volatile uint64_t g_dart_state_publish_callback_epoch = 0;
__attribute__((used, visibility("hidden")))
volatile uint64_t g_dart_state_publish_failure_epoch = 0;
__attribute__((used, visibility("hidden")))
volatile uint32_t g_dart_state_atfork_state = 0;
__attribute__((used, visibility("hidden")))
volatile uint32_t g_dart_state_publish_dispatcher_state = 0;

// Immutable per-mapping Dart action-site configuration. The observer performs
// no Dart/C++ calls and reads the authenticated preference only after ready.
__attribute__((visibility("hidden"))) void MiuiHomeHyosDartContextualActionHook();
__attribute__((used, visibility("hidden"))) volatile uint32_t g_contextual_home_preference = 0;
__attribute__((used, visibility("hidden"))) volatile uint32_t g_contextual_home_action_ready = 0;
__attribute__((used, visibility("hidden"))) volatile uint32_t g_contextual_home_action_retiring = 1;
__attribute__((used, visibility("hidden"))) volatile uint32_t g_contextual_home_action_active_count = 0;
__attribute__((used, visibility("hidden"))) volatile uint32_t g_contextual_home_action_count = 0;
__attribute__((used, visibility("hidden"))) volatile uint64_t g_contextual_home_action_owner_epoch = 0;
__attribute__((visibility("hidden"))) intptr_t g_contextual_home_context_frame_offset = 0;
__attribute__((visibility("hidden"))) intptr_t g_contextual_home_result_frame_offset = 0;
__attribute__((visibility("hidden"))) uintptr_t g_contextual_home_cts_pool_offset = 0;
__attribute__((visibility("hidden"))) uintptr_t g_contextual_home_action_resume = 0;

}  // extern "C"

namespace miui_home_hook::detail {

void* g_launcher_handle = nullptr;
void* g_original_motion_get_action = nullptr;
void* g_original_motion_get_action_masked = nullptr;
void* g_original_input_monitor_pilfer = nullptr;
void* g_original_gesture_stub_pointer_handler = nullptr;
void* g_original_gesture_back_touch_processor = nullptr;
void* g_original_gesture_stub_back_handler = nullptr;
void* g_original_contextual_long_press_handler = nullptr;
void* g_original_sf_anim_start = nullptr;
miui_home_runtime_profile::SfAnimStartLayout g_sf_anim_start_layout{};
pthread_mutex_t g_return_home_handoff_lock = PTHREAD_MUTEX_INITIALIZER;
ReturnHomeHandoffRecord g_return_home_handoff{};
void* g_original_drawer_state_handler = nullptr;
void* g_dart_app_handle = nullptr;
uint8_t* g_dart_app_base = nullptr;
uint32_t g_dart_drawer_install_in_flight = 0;
uint32_t g_dart_overview_install_in_flight = 0;
uint32_t g_dart_editing_install_in_flight = 0;
uint32_t g_contextual_home_install_in_flight = 0;
uint32_t g_contextual_home_hook_state = 0;
uint32_t g_contextual_home_logged_count = 0;
uint8_t* g_contextual_home_base = nullptr;
miui_home_dart_profile::ContextualActionSite g_contextual_home_site{};
uint8_t g_contextual_home_patched[16]{};
void* g_contextual_home_original = nullptr;
__attribute__((used)) volatile uint32_t g_dart_loader_hook_state = 0;
void* g_contextual_search_invoke = nullptr;
void* g_original_broadcast_receiver_on_receive = nullptr;
void** g_broadcast_intent_with_feature_slot = nullptr;
void* g_motion_get_id = nullptr;
void* g_motion_get_down_time = nullptr;
void* g_motion_get_device_id = nullptr;
void* g_motion_get_source = nullptr;
void* g_motion_get_raw_x = nullptr;
void* g_motion_get_raw_y = nullptr;
void* g_motion_get_y = nullptr;
uint8_t* g_launcher_base = nullptr;
const miui_home_profiles::LauncherProfile* g_launcher_profile = nullptr;
miui_home_runtime_profile::ResolutionStorage g_dynamic_profile_storage{};
miui_home_dart_profile::ResolutionStorage g_dart_profile_storage{};
__attribute__((used)) miui_home_dart_profile::ResolutionDiagnostics
        g_dart_profile_diagnostics{};
const miui_home_profiles::LauncherProfile* g_resolved_dart_profile = nullptr;
__attribute__((used)) volatile uint32_t g_dart_profile_resolve_state = 0;
__attribute__((used)) volatile uint32_t g_dart_drawer_candidate_count = 0;
__attribute__((used)) volatile uint32_t g_dart_transition_candidate_count = 0;
__attribute__((used)) volatile uint32_t g_dart_overview_enter_candidate_count = 0;
__attribute__((used)) volatile uint32_t g_dart_overview_exit_candidate_count = 0;
__attribute__((used)) volatile uint32_t g_dart_editing_candidate_count = 0;
__attribute__((used)) volatile uintptr_t g_dart_drawer_resolved_offset = 0;
__attribute__((used)) volatile uintptr_t g_dart_transition_resolved_offset = 0;
__attribute__((used)) volatile uintptr_t g_dart_overview_enter_resolved_offset = 0;
__attribute__((used)) volatile uintptr_t g_dart_overview_exit_resolved_offset = 0;
__attribute__((used)) volatile uintptr_t g_dart_editing_resolved_offset = 0;
uint32_t g_native_receiver_state = 0;
int64_t g_systemui_arbiter_generation = 0;
uint32_t g_systemui_arbiter_ready = 0;
__attribute__((used)) volatile uint32_t g_contextual_search_enabled = 0;
uint32_t g_entry_reported = 0;
uint32_t g_business_hook_state = 0;
uint32_t g_arbiter_bridge_hook_state = 0;
// Specialization callbacks run post-fork. These values are consequently
// process-local in the final launcher and provide ordering evidence without
// retaining any callback-owned string pointer.
__attribute__((used)) volatile uint32_t g_hyos_specialize_count = 0;
__attribute__((used)) volatile uint32_t g_hyos_launcher_specialized = 0;
__attribute__((used)) volatile uint64_t g_hyos_lifecycle_sequence = 0;
__attribute__((used)) volatile uint64_t g_hyos_specialize_sequence = 0;
__attribute__((used)) volatile uint32_t g_launcher_library_observed_count = 0;
__attribute__((used)) volatile uint32_t
        g_launcher_library_after_specialize_count = 0;
__attribute__((used)) volatile uint64_t
        g_launcher_library_observed_sequence = 0;
__attribute__((used)) volatile uint32_t g_launcher_entry_observed_count = 0;
__attribute__((used)) volatile uint32_t
        g_launcher_entry_after_specialize_count = 0;
__attribute__((used)) volatile uint64_t g_launcher_entry_observed_sequence = 0;
hypertweak::native::broadcast::Transport g_broadcast_transport;
__attribute__((used)) uint32_t g_arbiter_query_attempts = 0;
__attribute__((used)) volatile uint32_t g_arbiter_state_marked_count = 0;
__attribute__((used)) volatile uint32_t g_arbiter_state_passthrough_count = 0;
__attribute__((used)) volatile uint32_t g_accepted_processor_down_count = 0;
__attribute__((used)) volatile uint32_t g_accepted_processor_publish_count = 0;
__attribute__((used)) volatile uint32_t g_gesture_processor_suppressed_count = 0;
__attribute__((used)) volatile uint32_t g_gesture_processor_entry_count = 0;
__attribute__((used)) volatile uint32_t g_inner_gesture_type_last = 0;
__attribute__((used)) volatile uint32_t g_inner_gesture_type_1_count = 0;
__attribute__((used)) volatile uint32_t g_inner_gesture_type_2_count = 0;
__attribute__((used)) volatile uint32_t g_outer_down_post_type_last = 0;
__attribute__((used)) volatile uint32_t g_outer_down_post_type_0_count = 0;
__attribute__((used)) volatile uint32_t g_outer_down_post_type_1_count = 0;
__attribute__((used)) volatile uint32_t g_outer_down_post_type_2_count = 0;
__attribute__((used)) volatile uint32_t g_outer_down_post_type_3_count = 0;
// HyperTweak is the sole native owner of the upstream input pipeline.
// Takeover remains gated by authenticated SystemUI readiness and exact DOWN identity.
__attribute__((used)) volatile uint32_t g_stub_back_handler_count = 0;
__attribute__((used)) volatile uint32_t g_stub_back_action_last = 0xffffffffu;
__attribute__((used)) volatile uint32_t g_stub_back_down_count = 0;
__attribute__((used)) volatile uint32_t g_stub_back_move_count = 0;
__attribute__((used)) volatile uint32_t g_stub_back_up_count = 0;
__attribute__((used)) volatile uint32_t g_stub_back_cancel_count = 0;
__attribute__((used)) volatile uint32_t g_stub_back_edge_last = 0xffffffffu;
__attribute__((used)) volatile uint32_t
        g_gesture_processor_boundary_return_count = 0;
__attribute__((used)) volatile uint32_t g_pilfer_hook_count = 0;
__attribute__((used)) volatile uint32_t
        g_owned_stream_pilfer_suppressed_count = 0;
__attribute__((used)) volatile uint32_t g_motion_down_capture_count = 0;
__attribute__((used)) volatile uint32_t g_contextual_feature_hook_state = 0;
__attribute__((used)) volatile uint32_t g_contextual_feature_query_count = 0;
__attribute__((used)) volatile uint32_t g_contextual_feature_override_count = 0;
__attribute__((used)) volatile uint32_t
        g_contextual_long_press_hook_state = 0;
__attribute__((used)) volatile uint32_t
        g_contextual_long_press_trigger_count = 0;
__attribute__((used)) volatile uint32_t
        g_contextual_long_press_passthrough_count = 0;
__attribute__((used)) volatile uint32_t
        g_contextual_search_invoke_count = 0;
__attribute__((used)) volatile uint32_t
        g_contextual_search_invoke_last_result = 0;
__attribute__((used)) volatile uint32_t
        g_contextual_long_press_upward_cancel_count = 0;
miui_home_contextual::MotionGate g_contextual_motion_gate;
// Drawer visibility encoding: 0 unknown, 1 Home/not-all-apps, 2 ALL_APPS.
__attribute__((used)) volatile uint32_t g_drawer_state_hook_state = 0;
__attribute__((used)) volatile uint32_t g_overview_state_hook_state = 0;
// Home-surface encoding: 0 unknown, 1 inactive, 2 native Home child callback.
// Keep the legacy editing readiness group and retirement counters as lifecycle keys.
__attribute__((used)) volatile uint32_t g_editing_state_hook_state = 0;
__attribute__((used)) volatile uint32_t g_editing_dart_repair_attempt_count = 0;
__attribute__((used)) volatile uint32_t g_editing_dart_repair_success_count = 0;
__attribute__((used)) volatile uint32_t g_editing_dart_repair_failure_count = 0;
__attribute__((used)) volatile uint32_t g_editing_dart_repair_stage = 0;
__attribute__((used)) volatile uint32_t g_overview_dart_repair_attempt_count = 0;
__attribute__((used)) volatile uint32_t g_overview_dart_repair_success_count = 0;
__attribute__((used)) volatile uint32_t g_overview_dart_repair_failure_count = 0;
__attribute__((used)) volatile uint32_t g_overview_dart_repair_stage = 0;
// XiaoAi visibility encoding: 0 unknown, 1 hidden, 2 visible.
__attribute__((used)) volatile uint32_t g_xiaoai_state_hook_state = 0;
__attribute__((used)) volatile uint32_t g_xiaoai_state_observed = 0;
__attribute__((used)) volatile uint32_t g_xiaoai_published_state = 0;
__attribute__((used)) volatile int64_t g_xiaoai_published_generation = 0;
__attribute__((used)) volatile uint32_t g_xiaoai_state_observe_count = 0;
__attribute__((used)) volatile uint32_t g_xiaoai_state_publish_count = 0;
__attribute__((used)) volatile uint32_t g_dart_drawer_repair_attempt_count = 0;
__attribute__((used)) volatile uint32_t g_dart_drawer_repair_success_count = 0;
__attribute__((used)) volatile uint32_t g_dart_drawer_repair_failure_count = 0;
__attribute__((used)) volatile uint32_t g_dart_drawer_repair_stage = 0;
uint32_t g_xiaoai_state_publish_in_flight = 0;
__attribute__((used)) volatile uint32_t g_business_repair_attempt_count = 0;
__attribute__((used)) volatile uint32_t g_business_repair_success_count = 0;
__attribute__((used)) volatile uint32_t g_business_repair_failure_count = 0;
__attribute__((used)) volatile uint32_t g_business_repair_stage = 0;
__attribute__((used)) volatile uint32_t g_runtime_status_query_count = 0;
__attribute__((used)) volatile uint32_t g_runtime_status_response_count = 0;
__attribute__((used)) volatile uint64_t g_runtime_status_last_nonce = 0;
__attribute__((used)) volatile uint32_t g_runtime_status_last_state = 0;
// Captured from the private Rust send_broadcast ABI (the Shared holder in x1).  The launcher no
// longer publishes this singleton through a stable global, so retain the
// live object observed on a legitimate native send and reuse it with the
// existing strong-count guard.
__attribute__((used)) void* g_last_broadcast_runtime = nullptr;
extern "C" __attribute__((used, visibility("default")))
        void* g_original_broadcast_send = nullptr;
// Runtime profile state is the numeric ResolveStage value. It is published
// last, after the immutable offsets and candidate counts below.
__attribute__((used)) volatile uint32_t g_dynamic_profile_state = 0;
__attribute__((used)) volatile uint32_t g_dynamic_side_candidate_count = 0;
__attribute__((used)) volatile uint32_t
        g_dynamic_runtime_confirmation_count = 0;
__attribute__((used)) volatile uint32_t g_dynamic_rstring_candidate_count = 0;
__attribute__((used)) volatile uint32_t
        g_dynamic_contextual_support_candidate_count = 0;
__attribute__((used)) volatile uint32_t
        g_dynamic_contextual_invoke_candidate_count = 0;
__attribute__((used)) volatile uint32_t
        g_dynamic_contextual_long_press_candidate_count = 0;
__attribute__((used)) volatile uint32_t
        g_dynamic_contextual_resolved = 0;
__attribute__((used)) volatile uint32_t
        g_dynamic_xiaoai_candidate_count = 0;
__attribute__((used)) volatile uint32_t g_dynamic_xiaoai_resolved = 0;
__attribute__((used)) volatile uintptr_t g_dynamic_side_handler_offset = 0;
__attribute__((used)) volatile uintptr_t g_dynamic_runtime_pointer_offset = 0;
__attribute__((used)) volatile uintptr_t g_dynamic_runtime_state_offset = 0;
__attribute__((used)) volatile uintptr_t g_dynamic_rstring_vtable_offset = 0;
__attribute__((used)) volatile uintptr_t
        g_dynamic_contextual_search_invoke_offset = 0;
__attribute__((used)) volatile uintptr_t
        g_dynamic_contextual_long_press_handler_offset = 0;
__attribute__((used)) volatile uintptr_t
        g_dynamic_xiaoai_bundle_bool_return_offset = 0;
__attribute__((used)) volatile uint32_t g_launcher_input_slot_count = 0;
__attribute__((used)) LauncherInputHookSlot
        g_launcher_input_slots[kLauncherInputSlotCount]{};

miui_home_dart_state::Publisher g_state_publications(
    {&g_dart_state_owner_epoch, &g_systemui_arbiter_generation, &g_dart_state_publish_pending,
     {&g_drawer_state_observation, &g_overview_state_observation, &g_editing_state_observation}},
    {SendDartState, ReportDartState});
miui_home_dart_state::EventWorker g_state_worker(
    {&g_dart_state_owner_epoch, &g_dart_state_publish_callback_epoch,
     &g_dart_state_publish_failure_epoch, &g_dart_state_publish_pending,
     &g_dart_state_publish_dispatcher_state, &g_dart_state_publish_event_fd},
    PublishPendingDartStates);

uint64_t NextHyosLifecycleSequence() {
    return __atomic_add_fetch(&g_hyos_lifecycle_sequence, uint64_t{1},
                              __ATOMIC_ACQ_REL);
}

void ResetDartStateOwnerForProcess(int32_t process_pid) {
    AtomicStore(&g_contextual_home_preference, uint32_t{0});
    AtomicStore(&g_contextual_home_action_active_count, uint32_t{0});
    AtomicStore(&g_contextual_home_install_in_flight, uint32_t{0});
    g_state_worker.CloseInherited();
    timespec now{};
    const uint64_t inherited_epoch = AtomicLoad(&g_dart_state_owner_epoch);
    uint64_t owner_epoch = inherited_epoch + 1u;
    if (clock_gettime(CLOCK_BOOTTIME, &now) == 0 && now.tv_sec >= 0 &&
            now.tv_nsec >= 0) {
        const uint64_t clock_epoch = static_cast<uint64_t>(now.tv_sec) *
                uint64_t{1000000000} + static_cast<uint64_t>(now.tv_nsec);
        if (clock_epoch > owner_epoch) owner_epoch = clock_epoch;
    }
    if (owner_epoch == 0u) owner_epoch = 1u;
    __atomic_store_n(&g_dart_state_owner_epoch, owner_epoch,
                     __ATOMIC_RELEASE);
    __atomic_store_n(&g_drawer_state_observation, uint64_t{0},
                     __ATOMIC_RELEASE);
    __atomic_store_n(&g_overview_state_observation, uint64_t{0},
                     __ATOMIC_RELEASE);
    __atomic_store_n(&g_editing_state_observation, uint64_t{0},
                     __ATOMIC_RELEASE);
    __atomic_store_n(&g_dart_state_publish_pending, kDartOwnerPending,
                     __ATOMIC_RELEASE);
    __atomic_store_n(&g_dart_drawer_active_count, uint32_t{0},
                     __ATOMIC_RELEASE);
    __atomic_store_n(&g_dart_overview_enter_active_count, uint32_t{0},
                     __ATOMIC_RELEASE);
    __atomic_store_n(&g_dart_overview_exit_active_count, uint32_t{0},
                     __ATOMIC_RELEASE);
    __atomic_store_n(&g_dart_editing_active_count, uint32_t{0},
                     __ATOMIC_RELEASE);
    __atomic_store_n(&g_dart_drawer_retiring, uint32_t{0},
                     __ATOMIC_RELEASE);
    __atomic_store_n(&g_dart_overview_enter_retiring, uint32_t{0},
                     __ATOMIC_RELEASE);
    __atomic_store_n(&g_dart_overview_exit_retiring, uint32_t{0},
                     __ATOMIC_RELEASE);
    __atomic_store_n(&g_dart_editing_retiring, uint32_t{0},
                     __ATOMIC_RELEASE);
    __atomic_store_n(&g_dart_remap_pending_mask, uint32_t{0},
                     __ATOMIC_RELEASE);
    __atomic_store_n(&g_dart_remap_repair_in_flight, uint32_t{0},
                     __ATOMIC_RELEASE);
    g_state_publications.ResetOwner();
    g_state_worker.ResetAfterFork();
    ResetActionDownMaintenanceForThread();
    hypertweak::native::ResetNativeRuleRuntimeAfterFork();
    __atomic_store_n(&g_dart_state_owner_pid, process_pid, __ATOMIC_RELEASE);
}

void ResetDartStateOwnerAfterFork() {
    ResetDartStateOwnerForProcess(static_cast<int32_t>(getpid()));
    hypertweak::native::ResetNativeRulesInForkChild();
}

bool EnsureDartStateOwnerForCurrentProcess() {
    const int32_t process_pid = static_cast<int32_t>(getpid());
    if (process_pid <= 0) return false;
    int32_t owner_pid = AtomicLoad(&g_dart_state_owner_pid);
    if (owner_pid == process_pid) return true;

    for (;;) {
        if (owner_pid == process_pid) return true;
        if (owner_pid == -process_pid) {
            sched_yield();
            owner_pid = AtomicLoad(&g_dart_state_owner_pid);
            continue;
        }
        int32_t expected = owner_pid;
        if (__atomic_compare_exchange_n(
                    &g_dart_state_owner_pid, &expected, -process_pid, false,
                    __ATOMIC_ACQ_REL, __ATOMIC_ACQUIRE)) {
            break;
        }
        owner_pid = expected;
    }
    ResetDartStateOwnerForProcess(process_pid);
    return true;
}

void RecordFirstLifecycleSequence(volatile uint64_t* target,
                                  uint64_t sequence) {
    uint64_t expected = 0u;
    __atomic_compare_exchange_n(target, &expected, sequence, false,
                                __ATOMIC_RELEASE, __ATOMIC_RELAXED);
}

void Log(int priority, const char* message) {
    __android_log_write(priority, kLogTag, message);
}

float ReadMotionY(void* event) {
    if (event == nullptr) return 0.0f;
    MotionEventFloatFn get_raw_y = reinterpret_cast<MotionEventFloatFn>(
            AtomicLoad(&g_motion_get_raw_y));
    const float raw_y = get_raw_y == nullptr ? 0.0f : get_raw_y(event);
    // HyperOS 5436 exposes the raw-Y import but returns the zero default for
    // the native MotionEvent wrapper used by the launcher long-press path.
    // Its ordinary local-Y leaf is the same event coordinate in this
    // non-transformed launcher window, so use it only when raw-Y is absent or
    // reports that zero sentinel.
    if (raw_y != 0.0f) return raw_y;
    MotionEventFloatFn get_y = reinterpret_cast<MotionEventFloatFn>(
            AtomicLoad(&g_motion_get_y));
    return get_y == nullptr ? raw_y : get_y(event);
}

void MarkLsposedLauncherSpecialized() {
    if (__atomic_exchange_n(&g_hyos_launcher_specialized, uint32_t{1},
                            __ATOMIC_ACQ_REL) != 0u) {
        return;
    }
    __atomic_fetch_add(&g_hyos_specialize_count, uint32_t{1},
                       __ATOMIC_RELAXED);
    RecordFirstLifecycleSequence(&g_hyos_specialize_sequence,
                                 NextHyosLifecycleSequence());
}

const miui_home_profiles::LauncherProfile* ResolveLauncherProfile(
        void* app_entry_point, uint8_t** resolved_base) {
    Dl_info info{};
    if (resolved_base != nullptr) *resolved_base = nullptr;
    if (app_entry_point == nullptr || dladdr(app_entry_point, &info) == 0 ||
            info.dli_fbase == nullptr) {
        return nullptr;
    }
    auto* base = static_cast<uint8_t*>(info.dli_fbase);
    const miui_home_profiles::LauncherProfile* matched = nullptr;
    // Every launcher goes through the structural resolver, including previously known
    // builds. The resulting fingerprints protect ownership; they are not version gates.
    const auto* current = AtomicLoad(&g_launcher_profile);
    if (matched == nullptr && current == nullptr) {
        uint32_t expected_state = static_cast<uint32_t>(
                miui_home_runtime_profile::ResolveStage::kNotStarted);
        if (__atomic_compare_exchange_n(
                    &g_dynamic_profile_state, &expected_state,
                    static_cast<uint32_t>(
                            miui_home_runtime_profile::ResolveStage::
                                    kParsingElf),
                    false, __ATOMIC_ACQ_REL, __ATOMIC_ACQUIRE)) {
            miui_home_runtime_profile::ResolutionDiagnostics diagnostics{};
            const bool resolved =
                    miui_home_runtime_profile::ResolveSideBoundaryProfile(
                            base, app_entry_point,
                            &g_dynamic_profile_storage, &diagnostics);
            __atomic_store_n(&g_dynamic_side_candidate_count,
                    diagnostics.side_candidate_count, __ATOMIC_RELAXED);
            __atomic_store_n(&g_dynamic_runtime_confirmation_count,
                    diagnostics.runtime_confirmation_count,
                    __ATOMIC_RELAXED);
            __atomic_store_n(&g_dynamic_rstring_candidate_count,
                    diagnostics.rstring_candidate_count, __ATOMIC_RELAXED);
            __atomic_store_n(&g_dynamic_contextual_support_candidate_count,
                    diagnostics.contextual_support_candidate_count,
                    __ATOMIC_RELAXED);
            __atomic_store_n(&g_dynamic_contextual_invoke_candidate_count,
                    diagnostics.contextual_invoke_candidate_count,
                    __ATOMIC_RELAXED);
            __atomic_store_n(
                    &g_dynamic_contextual_long_press_candidate_count,
                    diagnostics.contextual_long_press_candidate_count,
                    __ATOMIC_RELAXED);
            __atomic_store_n(&g_dynamic_contextual_resolved,
                    diagnostics.contextual_resolved, __ATOMIC_RELAXED);
            __atomic_store_n(&g_dynamic_xiaoai_candidate_count,
                    diagnostics.xiaoai_candidate_count, __ATOMIC_RELAXED);
            __atomic_store_n(&g_dynamic_xiaoai_resolved,
                    diagnostics.xiaoai_resolved, __ATOMIC_RELAXED);
            __atomic_store_n(&g_dynamic_side_handler_offset,
                    diagnostics.side_handler_offset, __ATOMIC_RELAXED);
            __atomic_store_n(&g_dynamic_runtime_pointer_offset,
                    diagnostics.runtime_pointer_offset, __ATOMIC_RELAXED);
            __atomic_store_n(&g_dynamic_runtime_state_offset,
                    diagnostics.runtime_state_offset, __ATOMIC_RELAXED);
            __atomic_store_n(&g_dynamic_rstring_vtable_offset,
                    diagnostics.rstring_vtable_offset, __ATOMIC_RELAXED);
            __atomic_store_n(&g_dynamic_contextual_search_invoke_offset,
                    diagnostics.contextual_search_invoke_offset,
                    __ATOMIC_RELAXED);
            __atomic_store_n(
                    &g_dynamic_contextual_long_press_handler_offset,
                    diagnostics.contextual_long_press_handler_offset,
                    __ATOMIC_RELAXED);
            __atomic_store_n(
                    &g_dynamic_xiaoai_bundle_bool_return_offset,
                    diagnostics.xiaoai_bundle_bool_return_offset,
                    __ATOMIC_RELAXED);
            __atomic_store_n(&g_dynamic_profile_state,
                    static_cast<uint32_t>(diagnostics.stage),
                    __ATOMIC_RELEASE);
            if (resolved) {
                matched = &g_dynamic_profile_storage.profile;
                Log(ANDROID_LOG_INFO,
                    "resolved unique runtime side-boundary launcher profile");
            } else {
                __android_log_print(
                        ANDROID_LOG_ERROR, kLogTag,
                        "runtime side-boundary launcher profile rejected: "
                        "stage=%u side=%u runtime=%u rstring=%u "
                        "contextual=%u/%u/%u xiaoai=%u",
                        static_cast<uint32_t>(diagnostics.stage),
                        diagnostics.side_candidate_count,
                        diagnostics.runtime_confirmation_count,
                        diagnostics.rstring_candidate_count,
                        diagnostics.contextual_support_candidate_count,
                        diagnostics.contextual_invoke_candidate_count,
                        diagnostics.contextual_long_press_candidate_count,
                        diagnostics.xiaoai_candidate_count);
            }
        }
    }
    if (matched == nullptr && current == &g_dynamic_profile_storage.profile &&
            __atomic_load_n(&g_dynamic_profile_state, __ATOMIC_ACQUIRE) ==
                    static_cast<uint32_t>(
                            miui_home_runtime_profile::ResolveStage::
                                    kComplete) &&
            MatchesLauncherProfile(base, app_entry_point,
                                   g_dynamic_profile_storage.profile)) {
        matched = &g_dynamic_profile_storage.profile;
    }
    if (matched == nullptr || (current != nullptr && current != matched)) {
        return nullptr;
    }
    if (current == nullptr) AtomicStore(&g_launcher_profile, matched);
    if (resolved_base != nullptr) *resolved_base = base;
    return matched;
}

const miui_home_profiles::LauncherProfile* CurrentLauncherProfile() {
    return AtomicLoad(&g_launcher_profile);
}

miui_home_runtime_profile::ResolutionStorage g_rule_broadcast_profile{};
uint32_t g_rule_broadcast_state = 0u;
uint32_t g_rule_broadcast_installing = 0u;
const miui_home_profiles::LauncherProfile* CurrentBroadcastProfile() {
    const auto* profile = CurrentLauncherProfile();
    if (profile != nullptr) return profile;
    return AtomicLoad(&g_rule_broadcast_state) == 3u ? &g_rule_broadcast_profile.profile : nullptr;
}

bool NeedsDartFeatureResolution(
        const miui_home_profiles::LauncherProfile* profile) {
    return profile != nullptr &&
            profile->business_topology ==
                    miui_home_profiles::BusinessHookTopology::
                            kSideBoundaryOnly &&
            (StringsEqual(profile->id, "runtime-side-v1") ||
             (
            profile->drawer_state_handler_offset == 0u &&
            profile->drawer_state_handler_prologue == nullptr &&
            profile->drawer_state_handler_prologue_size == 0u));
}

const miui_home_profiles::LauncherProfile* CurrentDartFeatureProfile() {
    const auto* resolved = AtomicLoad(&g_resolved_dart_profile);
    if (resolved != nullptr) return resolved;
    const auto* launcher = CurrentLauncherProfile();
    return launcher != nullptr &&
                    launcher->dart_drawer_progress_end_offset != 0u
            ? launcher : nullptr;
}






void RecordLauncherLibraryObservation() {
    const uint64_t sequence = NextHyosLifecycleSequence();
    __atomic_fetch_add(&g_launcher_library_observed_count, uint32_t{1},
                       __ATOMIC_RELAXED);
    if (__atomic_load_n(&g_hyos_launcher_specialized, __ATOMIC_ACQUIRE) != 0u) {
        __atomic_fetch_add(&g_launcher_library_after_specialize_count,
                           uint32_t{1}, __ATOMIC_RELAXED);
    }
    RecordFirstLifecycleSequence(&g_launcher_library_observed_sequence,
                                 sequence);
}

void RecordLauncherEntryObservation() {
    const uint64_t sequence = NextHyosLifecycleSequence();
    __atomic_fetch_add(&g_launcher_entry_observed_count, uint32_t{1},
                       __ATOMIC_RELAXED);
    if (__atomic_load_n(&g_hyos_launcher_specialized, __ATOMIC_ACQUIRE) != 0u) {
        __atomic_fetch_add(&g_launcher_entry_after_specialize_count,
                           uint32_t{1}, __ATOMIC_RELAXED);
    }
    RecordFirstLifecycleSequence(&g_launcher_entry_observed_sequence,
                                 sequence);
}

void ObserveLauncherHandle(const char* filename, void* result) {
    if (result != nullptr && IsLauncherLibraryPath(filename) &&
            IsLauncherHookProcess()) {
        RecordLauncherLibraryObservation();
        void* previous = AtomicLoad(&g_launcher_handle);
        AtomicStore(&g_launcher_handle, result);
        // A RTLD_NOLOAD lookup reports the same handle on every call. HYOS apps can
        // issue those lookups in tight loops, so log the identity only when the
        // launcher image actually changes instead of once per library notification.
        if (previous != result) {
            Log(ANDROID_LOG_INFO, "matched MiuiHome libapp_launcher.so");
        }
    }
}

void ObserveLauncherSymbol(void* handle, const char* symbol, void* result) {
    if (result != nullptr && handle == AtomicLoad(&g_launcher_handle) &&
            symbol != nullptr &&
            strcmp(symbol, kLauncherEntrySymbol) == 0 &&
            __atomic_exchange_n(&g_entry_reported, uint32_t{1},
                                __ATOMIC_ACQ_REL) == 0u) {
        RecordLauncherEntryObservation();
        Log(ANDROID_LOG_INFO, "resolved MiuiHome app_entry_point");
    }
}

void PrepareRuleBroadcastSupport(void* handle) {
    uint32_t expected = 0u;
    if (!__atomic_compare_exchange_n(&g_rule_broadcast_state, &expected, 1u, false,
                                    __ATOMIC_ACQ_REL, __ATOMIC_ACQUIRE)) return;
    void* entry = dlsym(handle, kLauncherEntrySymbol);
    Dl_info image{};
    const bool resolved = entry != nullptr && dladdr(entry, &image) != 0 &&
            image.dli_fbase != nullptr && IsLauncherLibraryPath(image.dli_fname) &&
            miui_home_runtime_profile::ResolveBroadcastSupportProfile(
                    static_cast<uint8_t*>(image.dli_fbase), entry, &g_rule_broadcast_profile);
    const auto send = ResolveLauncherSymbol<BroadcastSendFn>("Broadcast_send_broadcast");
    Dl_info public_image{};
    // Observe the public wrapper's private-call import. The upstream inline
    // target is forwarded unchanged, so it can keep its own runtime capture.
    const bool wrapper = send != nullptr && dladdr(reinterpret_cast<void*>(send), &public_image) != 0 &&
            public_image.dli_fbase != nullptr &&
            StringsEqual(public_image.dli_fname, "/system_ext/lib64/libhyper_os_broadcast_public.so");
    if (!resolved || !wrapper || InstallPltHook(public_image.dli_fbase, kBroadcastSendSymbol,
            reinterpret_cast<void*>(MiuiHomeHyosBroadcastSendHook),
            &g_original_broadcast_send) != kHookSuccess ||
            AtomicLoad(&g_original_broadcast_send) == nullptr) {
        AtomicStore(&g_rule_broadcast_state, uint32_t{4});
        Log(ANDROID_LOG_WARN, "independent native rule broadcast support unresolved");
        return;
    }
    g_launcher_base = static_cast<uint8_t*>(image.dli_fbase);
    AtomicStore(&g_rule_broadcast_state, uint32_t{3});
    Log(ANDROID_LOG_INFO, "independent native rule broadcast metadata and public send observer ready");
}

bool StandaloneGestureOwnerLoaded() {
    // Only queried at library boundaries, never on a motion/frame hot path.
    // Do not cache a negative result: LSPosed can initialize us before upstream.
    bool found = false;
    dl_iterate_phdr([](dl_phdr_info* info, size_t, void* data) {
        if (!hypertweak::native::IsStandaloneGestureImage(info->dlpi_name)) return 0;
        for (ElfW(Half) i = 0u; i < info->dlpi_phnum; ++i) {
            if (info->dlpi_phdr[i].p_type == PT_LOAD &&
                    (info->dlpi_phdr[i].p_flags & PF_X) != 0u) {
                *static_cast<bool*>(data) = true;
                return 1;
            }
        }
        return 0;
    }, &found);
    return found;
}

// The HYOS launcher can preload its native images before LSPosed invokes the
// module's native_init entry.  LSPosed's on-library-loaded callback only
// covers subsequent loads, so explicitly replay the small set of library
// identities used by this payload.  RTLD_NOLOAD is intentional: this must not
// cause any new native dependency to be loaded merely because the module was
// initialized.
void BackfillLoadedLibrary(const char* name) {
    if (name == nullptr) return;
    void* handle = dlopen(name, RTLD_NOW | RTLD_NOLOAD);
    if (handle == nullptr) return;
    __android_log_print(ANDROID_LOG_INFO, kLogTag,
                        "backfilling already-loaded native image: %s", name);
    OnLsposedLibraryLoaded(name, handle);
    dlclose(handle);
}

void BackfillLoadedLibraries() {
    if (!IsLauncherHookProcess()) return;
    BackfillLoadedLibrary("libapp_launcher.so");
    BackfillLoadedLibrary(kHyperRuntimeName);
    BackfillLoadedLibrary("libapp.so");
    BackfillLoadedLibrary(kBroadcastPrivatePath);
}

void OnLsposedLibraryLoaded(const char* name, void* handle) {
    if (hypertweak::native::NativeRuleLibraryQueryActive()) return;
    if (name == nullptr || handle == nullptr) return;
    const bool standalone_owner = StandaloneGestureOwnerLoaded();
    if (standalone_owner && IsLauncherLibraryPath(name)) {
        Log(ANDROID_LOG_INFO,
            "standalone gesture owner loaded; leaving shared input, contextual-search and Dart-state hooks untouched");
    }
    if (IsLauncherProcess() &&
            !EnsureDartStateOwnerForCurrentProcess()) {
        Log(ANDROID_LOG_ERROR,
            "launcher child rejected without a process-local Dart owner");
        return;
    }

    if (EndsWith(name, kHyperRuntimeName)) {
        EnsureLsposedMadviseGuard(name);
    }
    ObserveLauncherHandle(name, handle);
    if (standalone_owner && IsLauncherLibraryPath(name)) PrepareRuleBroadcastSupport(handle);
    if (!standalone_owner && IsLauncherLibraryPath(name) && IsLauncherHookProcess()) {
        if (!EnsureLsposedMadviseGuard()) {
            Log(ANDROID_LOG_ERROR,
                "LSPosed launcher hooks rejected without madvise guard");
            return;
        }
        void* app_entry_point = dlsym(handle, kLauncherEntrySymbol);
        ObserveLauncherSymbol(handle, kLauncherEntrySymbol, app_entry_point);
        if (app_entry_point != nullptr) {
            AtomicStore(&g_launcher_handle, handle);
            if (InstallLauncherInputHooksForProfile(app_entry_point)) {
                InstallBusinessHooksForProfile(app_entry_point);
            } else {
                Log(ANDROID_LOG_ERROR,
                    "LSPosed callback rejected launcher input hook setup");
            }
        }
    }

    if (IsDartLibraryPath(name) && IsLauncherHookProcess()) {
        // Independent rules still need the current Dart handle when shared
        // state observers are owned by upstream. No foreign patch is removed.
        AtomicStore(&g_dart_app_handle, handle);
        const auto* profile = standalone_owner ? nullptr : ResolveDartFeatureProfile(handle);
        if (profile != nullptr) {
            TryInstallDartDrawerStateHook(handle, profile);
            TryInstallDartOverviewStateHook(handle, profile);
            TryInstallDartEditingStateHook(handle, profile);
            TryInstallDartContextualHomeAction(handle, profile);
        }
    }
    if (IsDartLibraryPath(name)) hypertweak::native::ObserveNativeRuleDartLibrary(handle);
    if (IsLauncherHookProcess() && (StringsEqual(name, kBroadcastPrivatePath) ||
        EndsWith(name, "/libhyper_os_broadcast_private.dylib.so") ||
        IsLauncherLibraryPath(name))) TryInstallNativeRuleSettingsBridge();
    hypertweak::native::NotifyNativeRulesLibraryLoaded(name, handle);
    if (!standalone_owner) TryInstallArbiterBridge();
}

}  // namespace miui_home_hook::detail

using namespace miui_home_hook::detail;

void* HostCurrentDartHandle() {
    return g_dart_app_handle;
}

// The launcher-process predicate the rule table and the settings carrier use.
// Library-local: exports.map exports only native_init.
extern "C" bool HyperTweakIsLauncherProcess() {
    // Cache per PID: child specialization changes cmdline after fork.
    static int32_t cached_pid = 0;
    static uint32_t cached_launcher = 0u;
    const int32_t pid = static_cast<int32_t>(getpid());
    if (__atomic_load_n(&cached_pid, __ATOMIC_ACQUIRE) == pid &&
        __atomic_load_n(&cached_launcher, __ATOMIC_RELAXED) != 0u) return true;
    const bool launcher = IsLauncherProcess();
    if (launcher && !EnsureDartStateOwnerForCurrentProcess()) return false;
    if (launcher) {
        __atomic_store_n(&cached_launcher, 1u, __ATOMIC_RELAXED);
        __atomic_store_n(&cached_pid, pid, __ATOMIC_RELEASE);
    }
    return launcher;
}
// Applies the gesture-bar contextual-search long-press switch. The settings
// table (`contextual_search`) calls it with each SystemUI carrier and with the
// restored snapshot.
extern "C" void HyperTweakSetContextualSearchLongPress(bool enabled) {
    if ((AtomicLoad(&g_contextual_search_enabled) != 0u) != enabled)
        g_contextual_motion_gate.invalidate();
    AtomicStore(&g_contextual_home_preference,
            enabled && AtomicLoad(&g_systemui_arbiter_ready) != 0u ? uint32_t{1} : uint32_t{0});
    __atomic_store_n(&g_contextual_search_enabled,
                     enabled ? uint32_t{1} : uint32_t{0}, __ATOMIC_RELEASE);
    __android_log_print(ANDROID_LOG_INFO, kLogTag,
                        "contextual-search long press pushed by module: enabled=%d",
                        enabled ? 1 : 0);
}

extern "C" __attribute__((visibility("hidden")))
void MiuiHomeHyosInputMonitorPilferImpl(void* monitor, uintptr_t return_pc) {
    HandleInputMonitorPilfer(monitor, return_pc);
}

extern "C" __attribute__((visibility("default"), unused))
NativeOnModuleLoaded native_init(const NativeAPIEntries* entries) {
    const bool backend_ready = InitializeLsposedHookBackend(entries);
    const bool hyos_process = IsHyosSpawnerProcessFamily();
    const bool launcher_process = IsLauncherProcess();
    __android_log_print(
            ANDROID_LOG_INFO, kLogTag,
            "native_init checks: entries=%u hook=%u unhook=%u backend=%u "
            "hyos_exe=%u launcher_cmdline=%u",
            entries != nullptr ? 1u : 0u,
            entries != nullptr && entries->hookFunc != nullptr ? 1u : 0u,
            entries != nullptr && entries->unhookFunc != nullptr ? 1u : 0u,
            backend_ready ? 1u : 0u, hyos_process ? 1u : 0u,
            launcher_process ? 1u : 0u);
    if (!backend_ready) {
        return nullptr;
    }
    if (!hyos_process) {
        Log(ANDROID_LOG_WARN,
            "LSPosed native entry rejected a non-launcher HYOS process");
        return nullptr;
    }
    Log(ANDROID_LOG_INFO, "full upstream back-gesture ownership enabled; takeover requires authenticated SystemUI readiness");
    uint32_t atfork_expected = 0u;
    if (__atomic_compare_exchange_n(
                &g_dart_state_atfork_state, &atfork_expected, uint32_t{1},
                false, __ATOMIC_ACQ_REL, __ATOMIC_ACQUIRE)) {
        const int atfork_result = pthread_atfork(
                hypertweak::native::PrepareNativeRulesForFork,
                hypertweak::native::ResumeNativeRulesAfterFork,
                ResetDartStateOwnerAfterFork);
        __atomic_store_n(&g_dart_state_atfork_state,
                         atfork_result == 0 ? uint32_t{3} : uint32_t{6},
                         __ATOMIC_RELEASE);
        if (atfork_result != 0) {
            __android_log_print(ANDROID_LOG_WARN, kLogTag,
                                "Dart owner atfork registration failed: %d",
                                atfork_result);
        }
    }
    MarkLsposedLauncherSpecialized();
    Log(ANDROID_LOG_INFO,
        "LSPosed native hook initialized in MiuiHome HYOS child");
    BackfillLoadedLibraries();
    if (launcher_process) hypertweak::native::MarkNativeRuntimeInitialized();
    return OnLsposedLibraryLoaded;
}
