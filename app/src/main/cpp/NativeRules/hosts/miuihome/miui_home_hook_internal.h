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
#include "return_home_handoff.h"
#include <unistd.h>

extern "C" {

extern __attribute__((visibility("hidden"))) void* miui_home_hyos_broadcast_original;
extern __attribute__((visibility("hidden"))) uintptr_t miui_home_hyos_broadcast_option_thread;
extern __attribute__((visibility("hidden"))) void* miui_home_hyos_broadcast_option_bundle;
extern __attribute__((visibility("hidden"))) uint32_t miui_home_hyos_broadcast_option_state;
__attribute__((visibility("hidden")))
void MiuiHomeHyosBroadcastOptionsTailHook();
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
extern __attribute__((visibility("hidden"))) uint32_t g_home_surface_interactable_offset;
extern __attribute__((visibility("hidden"))) uint32_t g_home_surface_type_from_offset;
extern __attribute__((visibility("hidden"))) return_home::IslandPose g_island_pose;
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
constexpr uint32_t kDartEditingRemapped = uint32_t{1} << 3u;
constexpr uint32_t kDartOwnerPending = uint32_t{1} << 3u;

constexpr char kLogTag[] = "MiuiHomeHyosLsp";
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
using DlopenFn = void* (*)(const char*, int);
using MotionEventIntFn = int32_t (*)(void*);
using MotionEventLongFn = int64_t (*)(void*);
using MotionEventFloatFn = float (*)(void*);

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
using IntentGetSenderPackageFn = BorrowedROptionRString (*)(void*);
extern "C" void MiuiHomeHyosBroadcastSendHook();
extern "C" void MiuiHomeHyosCaptureBroadcastRuntime(void* runtime);
using BroadcastSendFn = NativeResult (*)(void*, void*);
using IntentGetExtrasFn = void* (*)(void*);
using BundleDefaultFn = void* (*)();
using BundleGetBoolFn = uint64_t (*)(void*, const char*, size_t);
extern void* g_launcher_handle;
extern void* g_original_motion_get_action_masked;
extern void* g_original_gesture_stub_back_handler;
extern void* g_original_contextual_long_press_handler;
extern uint32_t g_contextual_long_press_completion_external;
// Guards the handoff, the preview session and every writer of g_island_pose. The frozen
// RETURN_TO_HOME pose SystemUI hands over at commit is consumed once, either by the matching
// task's SfAnim CLOSE_TO_HOME start or by the launcher's local close flight.
extern pthread_mutex_t g_return_home_handoff_lock;
extern return_home::Record g_return_home_handoff;
extern return_home::Preview g_return_home_preview;
extern volatile uint32_t g_return_home_preview_ready;
extern void* g_dart_app_handle;
extern uint32_t g_contextual_home_install_in_flight;
extern volatile uint32_t g_dart_loader_hook_state;
extern void* g_contextual_search_invoke;
extern void* g_original_broadcast_receiver_on_receive;
extern void* g_motion_get_id;
extern void* g_motion_get_down_time;
extern void* g_motion_get_device_id;
extern void* g_motion_get_source;
extern void* g_motion_get_raw_x;
extern void* g_motion_get_raw_y;
extern void* g_motion_get_y;
extern uint8_t* g_launcher_base;
extern const miui_home_profiles::LauncherProfile* g_resolved_dart_profile;
extern volatile uint32_t g_dart_profile_resolve_state;
extern volatile uint32_t g_dart_drawer_candidate_count;
extern volatile uint32_t g_dart_transition_candidate_count;
extern volatile uint32_t g_dart_overview_enter_candidate_count;
extern volatile uint32_t g_dart_overview_exit_candidate_count;
extern volatile uint32_t g_dart_editing_candidate_count;
extern uint32_t g_native_receiver_state;
extern int64_t g_systemui_arbiter_generation;
extern uint32_t g_systemui_arbiter_ready;
extern volatile uint32_t g_contextual_search_enabled;
extern uint32_t g_business_hook_state;
extern hypertweak::native::broadcast::Transport g_broadcast_transport;
extern volatile uint32_t g_contextual_long_press_hook_state;
extern miui_home_contextual::MotionGate g_contextual_motion_gate;
extern volatile uint32_t g_drawer_state_hook_state;
extern volatile uint32_t g_overview_state_hook_state;
extern volatile uint32_t g_editing_state_hook_state;
extern volatile uint32_t g_xiaoai_state_hook_state;
extern volatile uint32_t g_xiaoai_state_observed;
extern "C" __attribute__((visibility("default"))) void* g_original_broadcast_send;
extern volatile uint32_t g_dynamic_profile_state;
extern volatile uint32_t g_dynamic_xiaoai_candidate_count;

constexpr uint32_t kLauncherInputSlotCount = 4u;
// The per-slot trampolines input_hooks.cpp installs for one launcher image.
struct LauncherInputSlotHooks {
    int32_t (*action)(void*);
    int32_t (*action_masked)(void*);
    NativeResult (*has_system_feature)(void*, const char*, size_t, uint32_t);
    BundleGetBoolFn bundle_get_boolean;
    DlopenFn dlopen;
};
extern const LauncherInputSlotHooks kLauncherInputSlotHooks[kLauncherInputSlotCount];

struct LauncherInputHookSlot {
    uintptr_t base;
    const miui_home_profiles::LauncherProfile* profile;
    void* original_action;
    void* original_action_masked;
    void* original_contextual_input;
    uintptr_t contextual_input_entry;
    uint8_t contextual_input_prologue[32];
    void* original_has_system_feature;
    void* original_bundle_get_boolean;
    void* original_dlopen;
    uint32_t state;
    uint32_t contextual_search_state;
    uint32_t xiaoai_state;
};
extern LauncherInputHookSlot g_launcher_input_slots[kLauncherInputSlotCount];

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
bool EnsureDartStateOwnerForCurrentProcess();
void Log(int priority, const char* message);
float ReadMotionY(void* event);

constexpr char kSystemUiPackage[] = "com.android.systemui";
// The carrier action is shared with the standalone dev.codex.miuibackgesturehook
// module. A namespaced generation key keeps the two runtimes from adopting each
// other's arbiter state. Must match HookRuntimeCore.EXTRA_INPUT_ARBITER_GENERATION.
constexpr char kInputArbiterGenerationExtra[] =
        "hypertweak_input_arbiter_generation";
constexpr char kArbiterQueryAction[] =
        "com.takekazex.hypertweak.backgesture.action.MIUI_HOME_INPUT_ARBITER_QUERY";
constexpr char kAcceptedStateAction[] =
        "com.takekazex.hypertweak.backgesture.action.MIUI_OVERVIEW_STATE_CHANGE";
constexpr char kLauncherStateOwnerEpochExtra[] =
        "launcher_state_owner_epoch";
const miui_home_profiles::LauncherProfile* ResolveLauncherProfile(
        void* app_entry_point, uint8_t** resolved_base);
const miui_home_profiles::LauncherProfile* CurrentLauncherProfile();
extern uint32_t g_rule_broadcast_state;
const miui_home_profiles::LauncherProfile* CurrentBroadcastProfile();
bool NeedsDartFeatureResolution(
        const miui_home_profiles::LauncherProfile* profile);
const miui_home_profiles::LauncherProfile* CurrentDartFeatureProfile();

int64_t CaptureRuntimeStatusQuery(void* intent);
bool HandleRuntimeStatusQuery(int64_t nonce);
bool HandleReturnHomeHandoff(void* intent);
void InstallReturnHomeDartHooks(uint8_t* dart_base);
void PrepareReturnHomeSceneSignal(uint8_t* launcher_base);
void ResetReturnHomePreviewAfterFork();
bool IslandSpringReady();
uint64_t ReturnHomePoseDeadline();
void ArmReturnHomeRouteGuard(uint64_t duration_ms);
void ClearReturnHomeRouteGuard();
void DispatchReturnHomePreview(return_home::PreviewCommand command);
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

void HookGestureStubBackHandler(void* stub_window, void* event);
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

bool AddBundleBool(void* bundle, const char* key, bool value);
bool AddBundleI32(void* bundle, const char* key, int32_t value);
bool AddBundleI64(void* bundle, const char* key, int64_t value);
void CaptureMotionAction(void* event, int32_t action);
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

void TryInstallNativeRuleSettingsBridge();


}  // namespace miui_home_hook::detail
