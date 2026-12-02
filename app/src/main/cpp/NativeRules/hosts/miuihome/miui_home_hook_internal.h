// SPDX-License-Identifier: Apache-2.0
//
// Internal declarations shared by the launcher entry (miui_home_native_hook.cpp)
// and the groups split out of it. Not a public interface: everything here has
// hidden, library-local linkage (exports.map exports only native_init), and
// definitions live in exactly one translation unit.
#pragma once

#include "desktop_grid_rule.h"
#include "lsposed_hook_backend.h"
#include "launcher_process_identity.h"
#include "dart_mapped_image.h"
#include "clear_button_rule.h"
#include "folder_columns_rule.h"
#include "assistant_widget_rule.h"
#include "recents_haptic_rule.h"
#include "folder_stack_rule.h"
#include "widget_stack_rule.h"
#include "workspace_loop_rule.h"
#include "recents_header_rule.h"
#include "badge_color_rule.h"
#include "native_rule_settings_dispatch.h"
#include "dart_runtime_resolver.h"
#include "dart_state_publisher.h"
#include "broadcast_transport.h"
#include "launcher_profiles.h"
#include "native_rule_runtime.h"
#include "native_rule_registry.h"
#include "native_rule_events.h"
#include "runtime_profile_resolver.h"
#include "standalone_gesture_owner.h"
#include "contextual_motion_gate.h"

#include <android/log.h>
#include <dlfcn.h>
#include <elf.h>
#include <errno.h>
#include <fcntl.h>
#include <inttypes.h>
#include <stdint.h>
#include <stdlib.h>
#include <string.h>
#include <time.h>
#include <sched.h>
#include <pthread.h>
#include <poll.h>
#include <link.h>
#include <sys/mman.h>
#include "dart_state_worker.h"
#include "dart_observer_retirement.h"
#include <unistd.h>

extern "C" {

extern __attribute__((visibility("hidden"))) void* miui_home_hyos_broadcast_original;
extern __attribute__((visibility("hidden"))) uintptr_t miui_home_hyos_broadcast_option_thread;
extern __attribute__((visibility("hidden"))) void* miui_home_hyos_broadcast_option_bundle;
extern __attribute__((visibility("hidden"))) uint32_t miui_home_hyos_broadcast_option_state;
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
extern __attribute__((visibility("hidden"))) void* miui_home_hyos_dart_drawer_epilogue_original;
extern __attribute__((visibility("hidden"))) void* miui_home_hyos_dart_overview_enter_epilogue_original;
extern __attribute__((visibility("hidden"))) void* miui_home_hyos_dart_overview_exit_epilogue_original;
extern __attribute__((visibility("hidden"))) void* miui_home_hyos_dart_editing_epilogue_original[2];
extern __attribute__((visibility("hidden"))) volatile uint64_t g_dart_state_owner_epoch;
extern __attribute__((visibility("hidden"))) volatile int32_t g_dart_state_owner_pid;
extern __attribute__((visibility("hidden"))) volatile uint64_t g_drawer_state_observation;
extern __attribute__((visibility("hidden"))) volatile uint64_t g_overview_state_observation;
extern __attribute__((visibility("hidden"))) volatile uint32_t g_overview_dart_enter_count;
extern __attribute__((visibility("hidden"))) volatile uint32_t g_overview_dart_exit_count;
extern __attribute__((visibility("hidden"))) volatile uint64_t g_editing_state_observation;
extern __attribute__((visibility("hidden"))) volatile uint32_t g_editing_dart_observe_count;
extern __attribute__((visibility("hidden"))) volatile uint32_t g_dart_state_publish_pending;
extern __attribute__((visibility("hidden"))) volatile uint32_t g_dart_drawer_active_count;
extern __attribute__((visibility("hidden"))) volatile uint32_t g_dart_overview_enter_active_count;
extern __attribute__((visibility("hidden"))) volatile uint32_t g_dart_overview_exit_active_count;
extern __attribute__((visibility("hidden"))) volatile uint32_t g_dart_editing_active_count;
extern __attribute__((visibility("hidden"))) volatile uint32_t g_dart_drawer_retiring;
extern __attribute__((visibility("hidden"))) volatile uint32_t g_dart_overview_enter_retiring;
extern __attribute__((visibility("hidden"))) volatile uint32_t g_dart_overview_exit_retiring;
extern __attribute__((visibility("hidden"))) volatile uint32_t g_dart_editing_retiring;
extern volatile uint32_t g_dart_remap_pending_mask;
extern volatile uint32_t g_dart_remap_repair_in_flight;
extern __attribute__((visibility("hidden"))) volatile int32_t g_dart_state_publish_event_fd;
extern __attribute__((visibility("hidden"))) volatile uint64_t g_dart_state_publish_callback_epoch;
extern __attribute__((visibility("hidden"))) volatile uint64_t g_dart_state_publish_failure_epoch;
extern __attribute__((visibility("hidden"))) volatile uint32_t g_dart_state_atfork_state;
extern __attribute__((visibility("hidden"))) volatile uint32_t g_dart_state_publish_dispatcher_state;
__attribute__((visibility("hidden"))) void MiuiHomeHyosDartContextualActionHook();
extern __attribute__((visibility("hidden"))) volatile uint32_t g_contextual_home_preference;
extern __attribute__((visibility("hidden"))) volatile uint32_t g_contextual_home_action_ready;
extern __attribute__((visibility("hidden"))) volatile uint32_t g_contextual_home_action_retiring;
extern __attribute__((visibility("hidden"))) volatile uint32_t g_contextual_home_action_active_count;
extern __attribute__((visibility("hidden"))) volatile uint32_t g_contextual_home_action_count;
extern __attribute__((visibility("hidden"))) volatile uint64_t g_contextual_home_action_owner_epoch;
extern __attribute__((visibility("hidden"))) intptr_t g_contextual_home_context_frame_offset;
extern __attribute__((visibility("hidden"))) intptr_t g_contextual_home_result_frame_offset;
extern __attribute__((visibility("hidden"))) uintptr_t g_contextual_home_cts_pool_offset;
extern __attribute__((visibility("hidden"))) uintptr_t g_contextual_home_action_resume;

}  // extern "C"

extern "C" bool HyperTweakIsLauncherProcess();

namespace miui_home_hook::detail {

using namespace hypertweak::native::identity;
using namespace hypertweak::native::mapped;

constexpr uint32_t kDartDrawerRemapped = uint32_t{1} << 0u;
constexpr uint32_t kDartOverviewEnterRemapped = uint32_t{1} << 1u;
constexpr uint32_t kDartOverviewExitRemapped = uint32_t{1} << 2u;
constexpr uint32_t kDartEditingRemapped = uint32_t{1} << 3u;
constexpr uint32_t kDartDrawerPending = uint32_t{1} << 0u;
constexpr uint32_t kDartOverviewPending = uint32_t{1} << 1u;
constexpr uint32_t kDartEditingPending = uint32_t{1} << 2u;
constexpr uint32_t kDartOwnerPending = uint32_t{1} << 3u;
constexpr uint32_t kDartAllStatePending = kDartDrawerPending |
        kDartOverviewPending | kDartEditingPending | kDartOwnerPending;

constexpr char kLogTag[] = "MiuiHomeHyosLsp";
// The first 4371 private-broadcast hook confused its 16-byte Rust x8 result
// with the public wrapper's 48-byte result and aborted in Scudo.  The raw tail
// shim preserves that ABI. Device validation remains bounded by LSPosed's
// module/scope state, the exact process, and immutable library IDs.
constexpr char kHyperRuntimeName[] = "libhyper_os_flutter.so";
constexpr char kBroadcastPrivatePath[] =
        "/system_ext/lib64/libhyper_os_broadcast_private.dylib.so";
constexpr char kBroadcastReceiverOnReceiveSymbol[] =
        "_RNvMs3_NtNtCslLvADlVgqlk_26hyper_os_broadcast_private13dyn_"
        "broadcast23BroadcastReceiver_traitINtB5_20BroadcastReceiver_TOINtNtNtNt"
        "Cs9Neji4M1weT_10abi_stable9std_types5boxed7private4RBoxuEE10on_receiveB9_";
constexpr char kBroadcastSendSymbol[] =
        "_RNvNtNtCslLvADlVgqlk_26hyper_os_broadcast_private5scene5impls14send_broadcast";
constexpr char kBroadcastIntentWithFeatureSymbol[] =
        "_RNvXs_NtCslLvADlVgqlk_26hyper_os_broadcast_private8sys_implNtB4_31"
        "ActivityManagerServiceProxyImplNtB4_27ActivityManagerServiceProxy26"
        "broadcastIntentWithFeature";
constexpr char kLauncherEntrySymbol[] = "app_entry_point";
using DlopenFn = void* (*)(const char*, int);
using MotionEventIntFn = int32_t (*)(void*);
using MotionEventLongFn = int64_t (*)(void*);
using ContextualLongPressInputFn = void (*)(void*, uintptr_t, void*, void*);
using MotionEventFloatFn = float (*)(void*);
using MotionEventIndexedFloatFn = float (*)(void*, int32_t);
using InputMonitorPilferFn = void (*)(void*);
using GestureStubPointerHandlerFn = void (*)(void*, void*, void*, uint32_t);
using GestureBackTouchProcessorFn = void (*)(void*, void*, void*);
using GestureStubBackHandlerFn = void (*)(void*, void*);
using ContextualLongPressHandlerFn = void (*)(void*, uint32_t);
using ContextualSearchInvokeFn = uint8_t (*)(uint32_t);
using DrawerStateHandlerFn = void (*)(int64_t, uint8_t*, uint32_t, uint32_t);

using hypertweak::native::broadcast::RString;
using hypertweak::native::broadcast::ROptionRString;
using hypertweak::native::broadcast::NativeResult;

struct BorrowedROptionRString {
    uint8_t tag;
    uint8_t padding[7];
    const char* data;
    uintptr_t length;
};

static_assert(sizeof(ROptionRString) == 40u);
static_assert(sizeof(BorrowedROptionRString) == 24u);

using PackageManagerHasSystemFeatureFn = NativeResult (*)(
        void*, const char*, size_t, uint32_t);

struct NativeI64Option {
    uint64_t tag;
    int64_t value;
};

using IntentGetActionFn = BorrowedROptionRString (*)(void*);
using IntentGetSenderPackageFn = BorrowedROptionRString (*)(void*);
using BroadcastReceiverOnReceiveFn = void (*)(void*, void*, void*);
extern "C" void MiuiHomeHyosBroadcastSendHook();
extern "C" void MiuiHomeHyosCaptureBroadcastRuntime(void* runtime);
using BroadcastSendFn = NativeResult (*)(void*, void*);
using IntentDefaultFn = void* (*)();
using IntentDropFn = void (*)(void*);
using IntentSetStringFn = void (*)(void*, ROptionRString*);
using IntentSetExtrasFn = void (*)(void*, void*);
using IntentGetExtrasFn = void* (*)(void*);
using BundleDefaultFn = void* (*)();
using BundleDropFn = void (*)(void*);
using BundleInsertBoolFn = void (*)(void*, RString*, uint8_t);
using BundleInsertI32Fn = void (*)(void*, RString*, int32_t);
using BundleInsertI64Fn = void (*)(void*, RString*, int64_t);
using BundleGetBoolFn = uint64_t (*)(void*, const char*, size_t);
using BundleGetI32Fn = uint64_t (*)(void*, const char*, size_t);
using BundleGetI64Fn = NativeI64Option (*)(void*, const char*, size_t);
using RuntimeStrongFn = void (*)(void*);
using PackageManagerGetApplicationInfoFn = NativeResult (*)(
        const char*, size_t, uint64_t);
using ApplicationInfoGetUidFn = int32_t (*)(void*);
using ApplicationInfoDropFn = void (*)(void*);
extern void* g_launcher_handle;
extern void* g_original_motion_get_action;
extern void* g_original_motion_get_action_masked;
extern void* g_original_input_monitor_pilfer;
extern void* g_original_gesture_stub_pointer_handler;
extern void* g_original_gesture_back_touch_processor;
extern void* g_original_gesture_stub_back_handler;
extern void* g_original_contextual_long_press_handler;
extern void* g_original_sf_anim_start;
extern miui_home_runtime_profile::SfAnimStartLayout g_sf_anim_start_layout;
// The frozen RETURN_TO_HOME preview pose SystemUI hands over at commit; consumed
// once by the matching task's CLOSE_TO_HOME start (report 028).
struct ReturnHomeHandoffRecord {
    bool valid;
    int32_t task_id;
    int64_t sequence;
    int64_t received_ms;
    int64_t generation;
    float left, top, right, bottom;
};
extern pthread_mutex_t g_return_home_handoff_lock;
extern ReturnHomeHandoffRecord g_return_home_handoff;
constexpr int64_t kReturnHomeHandoffMaxAgeMs = 1500;
extern void* g_original_drawer_state_handler;
extern void* g_dart_app_handle;
extern uint8_t* g_dart_app_base;
extern uint32_t g_dart_drawer_install_in_flight;
extern uint32_t g_dart_overview_install_in_flight;
extern uint32_t g_dart_editing_install_in_flight;
extern uint32_t g_contextual_home_install_in_flight;
extern uint32_t g_contextual_home_hook_state;
extern uint32_t g_contextual_home_logged_count;
extern uint8_t* g_contextual_home_base;
extern miui_home_dart_profile::ContextualActionSite g_contextual_home_site;
extern uint8_t g_contextual_home_patched[16];
extern void* g_contextual_home_original;
extern volatile uint32_t g_dart_loader_hook_state;
extern void* g_contextual_search_invoke;
extern void* g_original_broadcast_receiver_on_receive;
extern void** g_broadcast_intent_with_feature_slot;
extern void* g_motion_get_id;
extern void* g_motion_get_down_time;
extern void* g_motion_get_device_id;
extern void* g_motion_get_source;
extern void* g_motion_get_raw_x;
extern void* g_motion_get_raw_y;
extern void* g_motion_get_y;
extern uint8_t* g_launcher_base;
extern const miui_home_profiles::LauncherProfile* g_launcher_profile;
extern miui_home_runtime_profile::ResolutionStorage g_dynamic_profile_storage;
extern miui_home_dart_profile::ResolutionStorage g_dart_profile_storage;
extern miui_home_dart_profile::ResolutionDiagnostics g_dart_profile_diagnostics;
extern const miui_home_profiles::LauncherProfile* g_resolved_dart_profile;
extern volatile uint32_t g_dart_profile_resolve_state;
extern volatile uint32_t g_dart_drawer_candidate_count;
extern volatile uint32_t g_dart_transition_candidate_count;
extern volatile uint32_t g_dart_overview_enter_candidate_count;
extern volatile uint32_t g_dart_overview_exit_candidate_count;
extern volatile uint32_t g_dart_editing_candidate_count;
extern volatile uintptr_t g_dart_drawer_resolved_offset;
extern volatile uintptr_t g_dart_transition_resolved_offset;
extern volatile uintptr_t g_dart_overview_enter_resolved_offset;
extern volatile uintptr_t g_dart_overview_exit_resolved_offset;
extern volatile uintptr_t g_dart_editing_resolved_offset;
extern uint32_t g_native_receiver_state;
extern int64_t g_systemui_arbiter_generation;
extern uint32_t g_systemui_arbiter_ready;
extern volatile uint32_t g_contextual_search_enabled;
extern uint32_t g_entry_reported;
extern uint32_t g_business_hook_state;
extern uint32_t g_arbiter_bridge_hook_state;
extern volatile uint32_t g_hyos_specialize_count;
extern volatile uint32_t g_hyos_launcher_specialized;
extern volatile uint64_t g_hyos_lifecycle_sequence;
extern volatile uint64_t g_hyos_specialize_sequence;
extern volatile uint32_t g_launcher_library_observed_count;
extern volatile uint32_t g_launcher_library_after_specialize_count;
extern volatile uint64_t g_launcher_library_observed_sequence;
extern volatile uint32_t g_launcher_entry_observed_count;
extern volatile uint32_t g_launcher_entry_after_specialize_count;
extern volatile uint64_t g_launcher_entry_observed_sequence;
extern hypertweak::native::broadcast::Transport g_broadcast_transport;
extern uint32_t g_arbiter_query_attempts;
extern volatile uint32_t g_arbiter_state_marked_count;
extern volatile uint32_t g_arbiter_state_passthrough_count;
extern volatile uint32_t g_accepted_processor_down_count;
extern volatile uint32_t g_accepted_processor_publish_count;
extern volatile uint32_t g_gesture_processor_suppressed_count;
extern volatile uint32_t g_gesture_processor_entry_count;
extern volatile uint32_t g_inner_gesture_type_last;
extern volatile uint32_t g_inner_gesture_type_1_count;
extern volatile uint32_t g_inner_gesture_type_2_count;
extern volatile uint32_t g_outer_down_post_type_last;
extern volatile uint32_t g_outer_down_post_type_0_count;
extern volatile uint32_t g_outer_down_post_type_1_count;
extern volatile uint32_t g_outer_down_post_type_2_count;
extern volatile uint32_t g_outer_down_post_type_3_count;
extern volatile uint32_t g_stub_back_handler_count;
extern volatile uint32_t g_stub_back_action_last;
extern volatile uint32_t g_stub_back_down_count;
extern volatile uint32_t g_stub_back_move_count;
extern volatile uint32_t g_stub_back_up_count;
extern volatile uint32_t g_stub_back_cancel_count;
extern volatile uint32_t g_stub_back_edge_last;
extern volatile uint32_t g_gesture_processor_boundary_return_count;
extern volatile uint32_t g_pilfer_hook_count;
extern volatile uint32_t g_owned_stream_pilfer_suppressed_count;
extern volatile uint32_t g_motion_down_capture_count;
extern volatile uint32_t g_contextual_feature_hook_state;
extern volatile uint32_t g_contextual_feature_query_count;
extern volatile uint32_t g_contextual_feature_override_count;
extern volatile uint32_t g_contextual_long_press_hook_state;
extern volatile uint32_t g_contextual_long_press_trigger_count;
extern volatile uint32_t g_contextual_long_press_passthrough_count;
extern volatile uint32_t g_contextual_search_invoke_count;
extern volatile uint32_t g_contextual_search_invoke_last_result;
extern volatile uint32_t g_contextual_long_press_upward_cancel_count;
extern miui_home_contextual::MotionGate g_contextual_motion_gate;
extern volatile uint32_t g_drawer_state_hook_state;
extern volatile uint32_t g_overview_state_hook_state;
extern volatile uint32_t g_editing_state_hook_state;
extern volatile uint32_t g_editing_dart_repair_attempt_count;
extern volatile uint32_t g_editing_dart_repair_success_count;
extern volatile uint32_t g_editing_dart_repair_failure_count;
extern volatile uint32_t g_editing_dart_repair_stage;
extern volatile uint32_t g_overview_dart_repair_attempt_count;
extern volatile uint32_t g_overview_dart_repair_success_count;
extern volatile uint32_t g_overview_dart_repair_failure_count;
extern volatile uint32_t g_overview_dart_repair_stage;
extern volatile uint32_t g_xiaoai_state_hook_state;
extern volatile uint32_t g_xiaoai_state_observed;
extern volatile uint32_t g_xiaoai_published_state;
extern volatile int64_t g_xiaoai_published_generation;
extern volatile uint32_t g_xiaoai_state_observe_count;
extern volatile uint32_t g_xiaoai_state_publish_count;
extern volatile uint32_t g_dart_drawer_repair_attempt_count;
extern volatile uint32_t g_dart_drawer_repair_success_count;
extern volatile uint32_t g_dart_drawer_repair_failure_count;
extern volatile uint32_t g_dart_drawer_repair_stage;
extern uint32_t g_xiaoai_state_publish_in_flight;
extern volatile uint32_t g_business_repair_attempt_count;
extern volatile uint32_t g_business_repair_success_count;
extern volatile uint32_t g_business_repair_failure_count;
extern volatile uint32_t g_business_repair_stage;
extern volatile uint32_t g_runtime_status_query_count;
extern volatile uint32_t g_runtime_status_response_count;
extern volatile uint64_t g_runtime_status_last_nonce;
extern volatile uint32_t g_runtime_status_last_state;
extern void* g_last_broadcast_runtime;
extern "C" __attribute__((visibility("default"))) void* g_original_broadcast_send;
extern volatile uint32_t g_dynamic_profile_state;
extern volatile uint32_t g_dynamic_side_candidate_count;
extern volatile uint32_t g_dynamic_runtime_confirmation_count;
extern volatile uint32_t g_dynamic_rstring_candidate_count;
extern volatile uint32_t g_dynamic_contextual_support_candidate_count;
extern volatile uint32_t g_dynamic_contextual_invoke_candidate_count;
extern volatile uint32_t g_dynamic_contextual_long_press_candidate_count;
extern volatile uint32_t g_dynamic_contextual_resolved;
extern volatile uint32_t g_dynamic_xiaoai_candidate_count;
extern volatile uint32_t g_dynamic_xiaoai_resolved;
extern volatile uintptr_t g_dynamic_side_handler_offset;
extern volatile uintptr_t g_dynamic_runtime_pointer_offset;
extern volatile uintptr_t g_dynamic_runtime_state_offset;
extern volatile uintptr_t g_dynamic_rstring_vtable_offset;
extern volatile uintptr_t g_dynamic_contextual_search_invoke_offset;
extern volatile uintptr_t g_dynamic_contextual_long_press_handler_offset;
extern volatile uintptr_t g_dynamic_xiaoai_bundle_bool_return_offset;

constexpr uint32_t kLauncherInputSlotCount = 4u;
struct LauncherInputHookSlot {
    uintptr_t base;
    const miui_home_profiles::LauncherProfile* profile;
    void* original_action;
    void* original_action_masked;
    void* original_contextual_input;
    uintptr_t contextual_input_entry;
    uint8_t contextual_input_prologue[32];
    void* original_pilfer;
    void* original_has_system_feature;
    void* original_bundle_get_boolean;
    void* original_dlopen;
    uint32_t state;
    uint32_t contextual_search_state;
    uint32_t xiaoai_state;
};
extern volatile uint32_t g_launcher_input_slot_count;
extern LauncherInputHookSlot g_launcher_input_slots[kLauncherInputSlotCount];

struct PendingDownIdentity {
    int32_t event_id;
    int64_t down_time;
    int32_t device_id;
    int32_t source;
    uint32_t edge;
    float raw_y;
    bool valid;
};

struct OwnedBackStreamIdentity {
    uintptr_t monitor;
    uintptr_t motion_event;
    int64_t generation;
    PendingDownIdentity down;
    bool valid;
};

bool SendDartState(miui_home_dart_state::Publisher::Channel, uint32_t, int64_t, uint64_t);
void ReportDartState(miui_home_dart_state::Publisher::Channel, bool, uint32_t, int64_t);
extern miui_home_dart_state::Publisher g_state_publications;

void PublishPendingDartStates(uint64_t owner_epoch);
extern miui_home_dart_state::EventWorker g_state_worker;

template <typename T>
T AtomicLoad(const T* value) {
    return __atomic_load_n(value, __ATOMIC_ACQUIRE);
}

template <typename T>
void AtomicStore(T* target, T value) {
    __atomic_store_n(target, value, __ATOMIC_RELEASE);
}

template <typename T>
void AtomicStore(volatile T* target, T value) {
    __atomic_store_n(target, value, __ATOMIC_RELEASE);
}
template <typename T>
T ResolveLauncherSymbol(const char* symbol) {
    void* handle = AtomicLoad(&g_launcher_handle);
    return handle == nullptr ? nullptr : reinterpret_cast<T>(dlsym(handle, symbol));
}

uint64_t NextHyosLifecycleSequence();
void ResetDartStateOwnerForProcess(int32_t process_pid);
void ResetDartStateOwnerAfterFork();
bool EnsureDartStateOwnerForCurrentProcess();
void RecordFirstLifecycleSequence(volatile uint64_t* target,
                                  uint64_t sequence);
void Log(int priority, const char* message);
float ReadMotionY(void* event);
void MarkLsposedLauncherSpecialized();

constexpr char kSystemUiPackage[] = "com.android.systemui";
constexpr char kArbiterStateAction[] =
        "com.takekazex.hypertweak.backgesture.action.SYSTEMUI_INPUT_ARBITER_STATE";
constexpr char kArbiterStateCarrierAction[] = "com.android.systemui.fsgesture";
// The carrier action is shared with the standalone dev.codex.miuibackgesturehook
// module. A namespaced generation key keeps the two runtimes from adopting each
// other's arbiter state. Must match HookRuntimeCore.EXTRA_INPUT_ARBITER_GENERATION.
constexpr char kInputArbiterGenerationExtra[] =
        "hypertweak_input_arbiter_generation";
// `contextual_search_enabled` is intentionally not read from the arbiter broadcast;
// see ObserveArbiterStateIntent for why the launcher's switch is module-owned.
constexpr char kPlatformContextualSearchFeature[] =
        "android.software.contextualsearch";
constexpr char kGoogleContextualSearchFeature[] =
        "com.google.android.feature.CONTEXTUAL_SEARCH";
constexpr char kArbiterQueryAction[] =
        "com.takekazex.hypertweak.backgesture.action.MIUI_HOME_INPUT_ARBITER_QUERY";
constexpr char kRuntimeStatusResponseAction[] =
        "com.takekazex.hypertweak.backgesture.action.RUNTIME_STATUS_REPLY";
constexpr char kRuntimeStatusQueryExtra[] = "status_query";
constexpr char kRuntimeStatusNonceExtra[] = "status_nonce";
constexpr char kAcceptedStateAction[] =
        "com.takekazex.hypertweak.backgesture.action.MIUI_OVERVIEW_STATE_CHANGE";
constexpr char kLauncherStateOwnerEpochExtra[] =
        "launcher_state_owner_epoch";
const miui_home_profiles::LauncherProfile* ResolveLauncherProfile(
        void* app_entry_point, uint8_t** resolved_base);
const miui_home_profiles::LauncherProfile* CurrentLauncherProfile();
extern miui_home_runtime_profile::ResolutionStorage g_rule_broadcast_profile;
extern uint32_t g_rule_broadcast_state;
extern uint32_t g_rule_broadcast_installing;
const miui_home_profiles::LauncherProfile* CurrentBroadcastProfile();
bool NeedsDartFeatureResolution(
        const miui_home_profiles::LauncherProfile* profile);
const miui_home_profiles::LauncherProfile* CurrentDartFeatureProfile();

int64_t CaptureRuntimeStatusQuery(void* intent);
bool HandleRuntimeStatusQuery(int64_t nonce);
bool HandleReturnHomeHandoff(void* intent);
void PublishPendingDartStates(uint64_t owner_epoch);
bool EnsureDartStatePublisherThread();
bool WakeDartStatePublisher();
void PublishXiaoAiStateForCurrentGeneration();
bool TryInstallDartDrawerStateHook(
        void* dart_handle,
        const miui_home_profiles::LauncherProfile* profile);
bool TryInstallDartOverviewStateHook(
        void* dart_handle,
        const miui_home_profiles::LauncherProfile* profile);
bool TryInstallDartEditingStateHook(
        void* dart_handle,
        const miui_home_profiles::LauncherProfile* profile);
bool TryInstallDartContextualHomeAction(
        void* dart_handle, const miui_home_profiles::LauncherProfile* profile);
bool InstallDrawerStateHook(
        uint8_t* base,
        const miui_home_profiles::LauncherProfile* profile);
void TryInstallLoadedDartDrawerStateHook(
        const miui_home_profiles::LauncherProfile* profile);
const miui_home_profiles::LauncherProfile* ResolveDartFeatureProfile(
        void* dart_handle, bool retry_rejected = false);
void TryResolveAndInstallLoadedDartProfile(bool retry_rejected = false);
void RepairDartDrawerStateHookIfRemapped(
        const miui_home_profiles::LauncherProfile* profile,
        bool remap_detected);
void RepairDartOverviewStateHookIfRemapped(
        const miui_home_profiles::LauncherProfile* profile,
        uint32_t remap_mask);
void RepairDartEditingStateHookIfRemapped(
        const miui_home_profiles::LauncherProfile* profile,
        bool remap_detected);
uint32_t DetectDartStateHookRemapMask(
        const miui_home_profiles::LauncherProfile* profile);
bool PrepareDartStateHookRetirement(uint32_t remap_mask);
void FinishDartStateHookRetirement(uint32_t remap_mask);
void InvalidateDartStateOwnerForRemap();
void RecordLauncherLibraryObservation();
void RecordLauncherEntryObservation();
void ObserveLauncherHandle(const char* filename, void* result);
void ObserveLauncherSymbol(void* handle, const char* symbol, void* result);
void PrepareRuleBroadcastSupport(void* handle);
bool StandaloneGestureOwnerLoaded();
void BackfillLoadedLibrary(const char* name);
void BackfillLoadedLibraries();
void OnLsposedLibraryLoaded(const char* name, void* handle);

void HookGestureBackTouchProcessor(void* processor, void* event, void* state);
void HookGestureStubBackHandler(void* stub_window, void* event);
void HookGestureStubPointerHandler(void* stub, void* event,
                                   void* state, uint32_t mode);
void* HookLauncherDlopen0(const char* filename, int flags);
void* HookLauncherDlopen1(const char* filename, int flags);
void* HookLauncherDlopen2(const char* filename, int flags);
void* HookLauncherDlopen3(const char* filename, int flags);
int32_t HookMotionGetAction0(void* event);
int32_t HookMotionGetAction1(void* event);
int32_t HookMotionGetAction2(void* event);
int32_t HookMotionGetAction3(void* event);
int32_t HookMotionGetActionMasked0(void* event);
int32_t HookMotionGetActionMasked1(void* event);
int32_t HookMotionGetActionMasked2(void* event);
int32_t HookMotionGetActionMasked3(void* event);
NativeResult HookPackageManagerHasSystemFeature0(
        void* package_manager, const char* name, size_t name_length,
        uint32_t flags);
NativeResult HookPackageManagerHasSystemFeature1(
        void* package_manager, const char* name, size_t name_length,
        uint32_t flags);
NativeResult HookPackageManagerHasSystemFeature2(
        void* package_manager, const char* name, size_t name_length,
        uint32_t flags);
NativeResult HookPackageManagerHasSystemFeature3(
        void* package_manager, const char* name, size_t name_length,
        uint32_t flags);
void InstallBusinessHooksForProfile(void* app_entry_point);
bool InstallContextualLongPressInputForSlot(uint32_t index);
bool InstallContextualSearchLongPressHook(
        uint8_t* base,
        const miui_home_profiles::LauncherProfile* profile);
bool InstallLauncherInputHooksForProfile(void* app_entry_point);
bool InstallOverviewStateHook(
        uint8_t* base,
        const miui_home_profiles::LauncherProfile* profile);
bool InstallSfAnimStartHook(uint8_t* base);
void TryInstallArbiterBridge();

uint64_t HookBundleGetBoolean0(void* bundle, const char* key, size_t key_length);
uint64_t HookBundleGetBoolean1(void* bundle, const char* key, size_t key_length);
uint64_t HookBundleGetBoolean2(void* bundle, const char* key, size_t key_length);
uint64_t HookBundleGetBoolean3(void* bundle, const char* key, size_t key_length);

bool AddBundleBool(void* bundle, const char* key, bool value);
bool AddBundleI32(void* bundle, const char* key, int32_t value);
bool AddBundleI64(void* bundle, const char* key, int64_t value);
void CaptureMotionAction(void* event, int32_t action);
void RecordLastMotionEvent(void* event);
void HandleInputMonitorPilfer(void* monitor, uintptr_t return_pc);
void HookBroadcastReceiverOnReceive(void* receiver, void* context, void* intent);
bool InstallBroadcastIntentWithFeatureGot(void* resolved, void* expected_base,
                                          void** slot, bool allow_upstream_chain);
int64_t MonotonicMillis();
bool ReadNativeBool(void* bundle, const char* key, bool* output);
bool ReadNativeI32(void* bundle, const char* key, int32_t* output);
bool ReadNativeI64(void* bundle, const char* key, int64_t* output);
void RepairBusinessHooksIfRemapped(uint32_t slot_index);
bool RestoreBroadcastIntentWithFeatureGot();
bool SendNativeBroadcast(const char* action, void* extras);
bool VerifySystemUiUid(int32_t claimed_uid);

bool IsExactCallbackName(const char* value, size_t length,
                         const char* expected);
bool IsNativeSuccess(const NativeResult& result);
void ResetActionDownMaintenanceForThread();

uint64_t DartStateObservationEpoch(uint64_t observation);
void HookDrawerStateHandler(int64_t port, uint8_t* data, uint32_t length,
                            uint32_t capacity);

void TryInstallNativeRuleSettingsBridge();

}  // namespace miui_home_hook::detail
