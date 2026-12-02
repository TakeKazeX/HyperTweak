// SPDX-License-Identifier: Apache-2.0
//
// Back-gesture arbitration with SystemUI: return-home handoff, runtime status query, the arbiter bridge, the back-stream identity of the current touch, input-monitor pilfer and the gesture stub handlers.
// Split from miui_home_native_hook.cpp; shared declarations are in
// miui_home_hook_internal.h.
#include "miui_home_hook_internal.h"

namespace miui_home_hook::detail {

namespace {

// Per input thread: the edge DOWN being considered, whether SystemUI owns the
// current back stream, and the last MotionEvent the launcher read an action from.
thread_local PendingDownIdentity g_pending_down{};
thread_local bool g_systemui_owns_back_stream = false;
thread_local OwnedBackStreamIdentity g_owned_back_stream{};
thread_local uintptr_t g_last_motion_event = 0u;

}  // namespace

// Zero means this is not an authenticated status request. Ordinary arbiter/settings
// publications share the carrier and must neither reply nor log a query rejection.
int64_t MonotonicMillis() {
    timespec now{};
    clock_gettime(CLOCK_MONOTONIC, &now);
    return static_cast<int64_t>(now.tv_sec) * 1000 + now.tv_nsec / 1000000;
}

bool HandleReturnHomeHandoff(void* intent) {
    IntentGetSenderPackageFn get_sender =
            ResolveLauncherSymbol<IntentGetSenderPackageFn>(
                    "Intent_get_sender_package_name");
    IntentGetExtrasFn get_extras = ResolveLauncherSymbol<IntentGetExtrasFn>(
            "Intent_get_extras");
    if (intent == nullptr || get_sender == nullptr || get_extras == nullptr) {
        return false;
    }
    void* extras = get_extras(intent);
    bool handoff = false;
    if (!ReadNativeBool(extras, "hypertweak_return_home_handoff", &handoff) || !handoff) {
        return false;
    }
    const BorrowedROptionRString sender = get_sender(intent);
    int32_t sender_uid = -1;
    int64_t sequence = 0, generation = 0;
    int32_t task_id = -1;
    int32_t left = 0, top = 0, right = 0, bottom = 0;
    if (sender.tag != 0u || sender.data == nullptr ||
            sender.length != ConstStringLength(kSystemUiPackage) ||
            memcmp(sender.data, kSystemUiPackage, sender.length) != 0 ||
            !ReadNativeI32(extras, "sender_uid", &sender_uid) ||
            !VerifySystemUiUid(sender_uid) ||
            !ReadNativeI64(extras, kInputArbiterGenerationExtra, &generation) || generation <= 0 ||
            generation != AtomicLoad(&g_systemui_arbiter_generation) ||
            AtomicLoad(&g_systemui_arbiter_ready) == 0u ||
            !ReadNativeI64(extras, "hypertweak_return_home_sequence", &sequence) || sequence <= 0 ||
            !ReadNativeI32(extras, "hypertweak_return_home_task_id", &task_id) || task_id <= 0 ||
            !ReadNativeI32(extras, "hypertweak_return_home_left_x100", &left) ||
            !ReadNativeI32(extras, "hypertweak_return_home_top_x100", &top) ||
            !ReadNativeI32(extras, "hypertweak_return_home_right_x100", &right) ||
            !ReadNativeI32(extras, "hypertweak_return_home_bottom_x100", &bottom) ||
            right <= left || bottom <= top) {
        Log(ANDROID_LOG_WARN, "rejected RETURN_TO_HOME handoff");
        return true;
    }
    pthread_mutex_lock(&g_return_home_handoff_lock);
    if (g_return_home_handoff.generation == generation && sequence <= g_return_home_handoff.sequence) {
        pthread_mutex_unlock(&g_return_home_handoff_lock);
        return true;
    }
    g_return_home_handoff = {true, task_id, sequence, MonotonicMillis(), generation,
            left / 100.0f, top / 100.0f, right / 100.0f, bottom / 100.0f};
    pthread_mutex_unlock(&g_return_home_handoff_lock);
    __android_log_print(ANDROID_LOG_INFO, kLogTag,
            "accepted RETURN_TO_HOME handoff task=%d sequence=%lld rect=%d,%d,%d,%d (x100)",
            task_id, static_cast<long long>(sequence), left, top, right, bottom);
    return true;
}

int64_t CaptureRuntimeStatusQuery(void* intent) {
    const auto get_extras = ResolveLauncherSymbol<IntentGetExtrasFn>("Intent_get_extras");
    if (intent == nullptr || get_extras == nullptr) return 0;
    void* extras = get_extras(intent);
    bool query = false;
    if (!ReadNativeBool(extras, kRuntimeStatusQueryExtra, &query) || !query) return 0;
    const auto get_sender = ResolveLauncherSymbol<IntentGetSenderPackageFn>(
            "Intent_get_sender_package_name");
    if (get_sender == nullptr) {
        Log(ANDROID_LOG_WARN, "runtime status query rejected: sender API unavailable");
        return 0;
    }
    const BorrowedROptionRString sender = get_sender(intent);
    if (sender.tag != 0u || sender.data == nullptr ||
            sender.length != ConstStringLength(kSystemUiPackage) ||
            memcmp(sender.data, kSystemUiPackage, sender.length) != 0) {
        Log(ANDROID_LOG_WARN, "runtime status query rejected: sender package");
        return 0;
    }
    int32_t sender_uid = -1;
    int64_t nonce = 0;
    if (!ReadNativeI32(extras, "sender_uid", &sender_uid) ||
            !ReadNativeI64(extras, kRuntimeStatusNonceExtra, &nonce) ||
            nonce <= 0 || !VerifySystemUiUid(sender_uid)) {
        __android_log_print(ANDROID_LOG_WARN, kLogTag,
                "runtime status query rejected: uid=%d nonce=%lld",
                sender_uid, static_cast<long long>(nonce));
        return 0;
    }
    return nonce;
}

bool HandleRuntimeStatusQuery(int64_t nonce) {
    if (nonce <= 0) return false;
    __atomic_fetch_add(&g_runtime_status_query_count, uint32_t{1},
                       __ATOMIC_RELAXED);
    __atomic_store_n(&g_runtime_status_last_nonce,
                     static_cast<uint64_t>(nonce), __ATOMIC_RELEASE);
    // A Xiaomi desktop update can remap Flutter's libapp.so inside the
    // framework-owned HYOS process without recreating the native entry.  If
    // the first scan ran against an intermediate image, retry once from the
    // already-loaded image when the module asks for status.  The resolver
    // still requires the complete structural family and never loads a second
    // Dart owner.
    const uint32_t dart_stage = AtomicLoad(&g_dart_profile_resolve_state);
    if (dart_stage >= static_cast<uint32_t>(
                              miui_home_dart_profile::ResolveStage::
                                      kRejectedElf) &&
            AtomicLoad(&g_resolved_dart_profile) == nullptr) {
        TryResolveAndInstallLoadedDartProfile(true);
    }
    const auto* profile = CurrentLauncherProfile();
    const bool profile_resolved = profile != nullptr && g_launcher_base != nullptr;
    const bool dynamic_profile = profile_resolved &&
            StringsEqual(profile->id, "runtime-side-v1");
    const bool contextual_dynamic = profile_resolved &&
            profile->contextual_long_press_handler_offset != 0u &&
            profile->contextual_search_invoke_offset != 0u &&
            dynamic_profile;
    const uint32_t business_state = AtomicLoad(&g_business_hook_state);
    const uint32_t bridge_state = AtomicLoad(&g_arbiter_bridge_hook_state);
    const auto* feature_profile = CurrentDartFeatureProfile();
    if (feature_profile == nullptr) feature_profile = profile;
    const bool dart_features_required =
            NeedsDartFeatureResolution(profile);
    const bool drawer_required = profile_resolved &&
            (dart_features_required ||
             feature_profile->drawer_state_handler_offset != 0u ||
             feature_profile->dart_drawer_transition_complete_offset != 0u);
    const bool overview_required = profile_resolved &&
            (dart_features_required ||
             feature_profile->dart_overview_enter_offset != 0u);
    const bool editing_required = profile_resolved &&
            (dart_features_required ||
             feature_profile->dart_editing_query_offset != 0u);
    const bool dart_scheduler_required = profile_resolved &&
            (dart_features_required ||
             feature_profile->dart_drawer_transition_complete_offset != 0u ||
             feature_profile->dart_overview_enter_offset != 0u ||
             feature_profile->dart_editing_query_offset != 0u);
    const uint64_t dart_owner_epoch = AtomicLoad(&g_dart_state_owner_epoch);
    const bool dart_repair_ready =
            AtomicLoad(&g_dart_remap_pending_mask) == 0u &&
            AtomicLoad(&g_dart_remap_repair_in_flight) == 0u &&
            AtomicLoad(&g_dart_drawer_retiring) == 0u &&
            AtomicLoad(&g_dart_overview_enter_retiring) == 0u &&
            AtomicLoad(&g_dart_overview_exit_retiring) == 0u &&
            AtomicLoad(&g_dart_editing_retiring) == 0u;
    const bool dart_scheduler_ready = !dart_scheduler_required ||
            (AtomicLoad(&g_dart_state_atfork_state) == uint32_t{3} &&
             dart_repair_ready &&
             AtomicLoad(&g_dart_state_publish_pending) == 0u &&
             AtomicLoad(&g_dart_state_publish_dispatcher_state) ==
                     uint32_t{3} &&
             AtomicLoad(&g_dart_state_publish_event_fd) >= 0 &&
             AtomicLoad(&g_dart_state_publish_callback_epoch) ==
                     dart_owner_epoch &&
             AtomicLoad(&g_dart_state_publish_failure_epoch) !=
                     dart_owner_epoch);
    const bool drawer_ready = profile_resolved &&
            (!drawer_required ||
             (AtomicLoad(&g_drawer_state_hook_state) == uint32_t{3} &&
              dart_scheduler_ready));
    const bool overview_ready = profile_resolved &&
            (!overview_required ||
             (AtomicLoad(&g_overview_state_hook_state) == uint32_t{3} &&
              dart_scheduler_ready));
    const bool editing_ready = profile_resolved &&
            (!editing_required ||
             (AtomicLoad(&g_editing_state_hook_state) == uint32_t{3} &&
              dart_scheduler_ready));
    const bool native_ready = profile_resolved &&
            AtomicLoad(&g_dart_state_atfork_state) == uint32_t{3} &&
            business_state == 3u &&
            bridge_state == 3u && drawer_ready && overview_ready &&
            editing_ready;
    __android_log_print(ANDROID_LOG_INFO, kLogTag,
            "runtime status query accepted: nonce=%lld profile=%u native=%u business=%u bridge=%u drawer=%u overview=%u editing=%u",
            static_cast<long long>(nonce), profile_resolved ? 1u : 0u,
            native_ready ? 1u : 0u, business_state, bridge_state,
            drawer_ready ? 1u : 0u, overview_ready ? 1u : 0u,
            editing_ready ? 1u : 0u);
    BundleDefaultFn bundle_default = ResolveLauncherSymbol<BundleDefaultFn>(
            "Bundle_default");
    if (bundle_default == nullptr) {
        __atomic_store_n(&g_runtime_status_last_state, uint32_t{2},
                         __ATOMIC_RELEASE);
        return false;
    }
    void* response = bundle_default();
    if (response == nullptr ||
            !AddBundleBool(response, "status_native_ready", native_ready) ||
            !AddBundleBool(response, "status_native_profile_resolved",
                           profile_resolved) ||
            !AddBundleBool(response, "status_native_profile_dynamic",
                           dynamic_profile) ||
            !AddBundleBool(response, "status_native_contextual_dynamic",
                           contextual_dynamic) ||
            !AddBundleBool(response, "status_native_drawer_state_ready",
                           drawer_ready) ||
            !AddBundleBool(response, "status_native_overview_state_ready",
                           overview_ready) ||
            !AddBundleBool(response, "status_native_editing_state_ready",
                           editing_ready) ||
            !AddBundleBool(response, "status_native_xiaoai_state_ready",
                           AtomicLoad(&g_xiaoai_state_hook_state) ==
                                   uint32_t{3}) ||
            !AddBundleI64(response, kRuntimeStatusNonceExtra, nonce) ||
            !AddBundleI64(response, "status_native_profile_entry_offset",
                          profile_resolved
                                  ? static_cast<int64_t>(profile->entry_offset)
                                  : 0) ||
            !AddBundleI64(response, "status_native_side_offset",
                          profile_resolved
                                  ? static_cast<int64_t>(
                                          profile->side_handler_offset)
                                  : 0) ||
            !AddBundleI32(response, "status_native_runtime_profile_stage",
                          AtomicLoad(&g_dynamic_profile_state)) ||
            !AddBundleI32(response, "status_native_dart_resolver_stage",
                          AtomicLoad(&g_dart_profile_resolve_state)) ||
            !AddBundleI32(response, "status_native_dart_drawer_candidates",
                          AtomicLoad(&g_dart_drawer_candidate_count)) ||
            !AddBundleI32(response,
                          "status_native_dart_transition_candidates",
                          AtomicLoad(&g_dart_transition_candidate_count)) ||
            !AddBundleI32(response,
                          "status_native_dart_overview_enter_candidates",
                          AtomicLoad(&g_dart_overview_enter_candidate_count)) ||
            !AddBundleI32(response,
                          "status_native_dart_overview_exit_candidates",
                          AtomicLoad(&g_dart_overview_exit_candidate_count)) ||
            !AddBundleI32(response,
                          "status_native_dart_editing_candidates",
                          AtomicLoad(&g_dart_editing_candidate_count)) ||
            !AddBundleI32(response, "status_native_business_state",
                          business_state) ||
            !AddBundleI32(response, "status_native_bridge_state", bridge_state) ||
            !AddBundleI32(response, "status_native_drawer_state_hook",
                          AtomicLoad(&g_drawer_state_hook_state)) ||
            !AddBundleI32(response, "status_native_overview_state_hook",
                          AtomicLoad(&g_overview_state_hook_state)) ||
            !AddBundleI32(response, "status_native_editing_state_hook",
                          AtomicLoad(&g_editing_state_hook_state)) ||
            !AddBundleI32(response, "status_native_xiaoai_state_hook",
                          AtomicLoad(&g_xiaoai_state_hook_state)) ||
            !AddBundleI32(response, "status_native_xiaoai_candidates",
                          AtomicLoad(&g_dynamic_xiaoai_candidate_count)) ||
            !AddBundleI32(response, "status_native_receiver_state",
                          AtomicLoad(&g_native_receiver_state))) {
        __atomic_store_n(&g_runtime_status_last_state, uint32_t{3},
                         __ATOMIC_RELEASE);
        return false;
    }
    const bool sent = SendNativeBroadcast(kRuntimeStatusResponseAction,
                                           response);
    __atomic_store_n(&g_runtime_status_last_state,
                     sent ? uint32_t{1} : uint32_t{4}, __ATOMIC_RELEASE);
    if (sent) {
        __atomic_fetch_add(&g_runtime_status_response_count, uint32_t{1},
                           __ATOMIC_RELAXED);
    }
    __android_log_print(sent ? ANDROID_LOG_INFO : ANDROID_LOG_ERROR, kLogTag,
            "runtime status response sent=%u nonce=%lld state=%u send_state=%u result=%u options=%u",
            sent ? 1u : 0u, static_cast<long long>(nonce),
            AtomicLoad(&g_runtime_status_last_state),
            AtomicLoad(&g_broadcast_transport.diagnostics.state),
            AtomicLoad(&g_broadcast_transport.diagnostics.result_tag),
            AtomicLoad(&g_broadcast_transport.diagnostics.options_consumed));
    return sent;
}

bool TryQuerySystemUiArbiter(uint32_t maximum_attempts) {
    if (AtomicLoad(&g_systemui_arbiter_generation) > 0) return true;
    uint32_t attempts = AtomicLoad(&g_arbiter_query_attempts);
    while (attempts < maximum_attempts) {
        const uint32_t next = attempts + 1u;
        if (__atomic_compare_exchange_n(
                    &g_arbiter_query_attempts, &attempts, next, false,
                    __ATOMIC_ACQ_REL, __ATOMIC_ACQUIRE)) {
            const bool sent = SendNativeBroadcast(kArbiterQueryAction, nullptr);
            __android_log_print(sent ? ANDROID_LOG_INFO : ANDROID_LOG_ERROR,
                                kLogTag,
                                "SystemUI arbiter query attempt=%u sent=%u "
                                "state=%u tag=%u consumed=%u",
                                next, sent ? 1u : 0u,
                                AtomicLoad(&g_broadcast_transport.diagnostics.state),
                                AtomicLoad(&g_broadcast_transport.diagnostics.result_tag),
                                AtomicLoad(&g_broadcast_transport.diagnostics.options_consumed));
            return sent;
        }
    }
    return false;
}

void TryInstallArbiterBridge() {
    if (!IsLauncherHookProcess() ||
            AtomicLoad(&g_business_hook_state) != uint32_t{3}) {
        return;
    }
    uint32_t state = AtomicLoad(&g_arbiter_bridge_hook_state);
    if (state == 3u || state == 4u) return;
    uint32_t expected = state == 2u ? uint32_t{2} : uint32_t{0};
    if (!__atomic_compare_exchange_n(
            &g_arbiter_bridge_hook_state, &expected, uint32_t{1}, false,
            __ATOMIC_ACQ_REL, __ATOMIC_ACQUIRE)) {
        return;
    }

    NativeSymbolResolver* resolver = NewNativeSymbolResolver(
            kBroadcastPrivatePath, nullptr);
    size_t receiver_size = 0u;
    size_t broadcast_size = 0u;
    size_t send_size = 0u;
    void* receiver_on_receive = resolver == nullptr ? nullptr
            : LookupNativeSymbol(resolver, kBroadcastReceiverOnReceiveSymbol,
                                 false, &receiver_size);
    void* broadcast_intent_with_feature = resolver == nullptr ? nullptr
            : LookupNativeSymbol(resolver, kBroadcastIntentWithFeatureSymbol,
                                 false, &broadcast_size);
    void* broadcast_send = resolver == nullptr ? nullptr
            : LookupNativeSymbol(resolver, kBroadcastSendSymbol, false,
                                 &send_size);
    void* broadcast_image_base = resolver == nullptr ? nullptr
            : GetNativeBaseAddress(resolver);
    void** broadcast_intent_with_feature_slot = resolver == nullptr ? nullptr
            : LookupNativePltSlot(resolver,
                                  kBroadcastIntentWithFeatureSymbol);
    if (receiver_on_receive == nullptr || broadcast_intent_with_feature == nullptr ||
            broadcast_send == nullptr || receiver_size == 0u ||
            broadcast_size == 0u || send_size == 0u) {
        if (resolver != nullptr) FreeNativeSymbolResolver(resolver);
        // The broadcast dylib is not a guaranteed dependency at launcher
        // entry. HookDlopen/HookDlsym will retry after later native loading.
        AtomicStore(&g_native_receiver_state, uint32_t{98});
        AtomicStore(&g_arbiter_bridge_hook_state, uint32_t{2});
        return;
    }
    // Installation is process-local. A normal MiuiHome replacement forked by
    // the same injected spawner must install its own bridge; the atomic state
    // above already prevents duplicate mutation inside one process. Exact
    // process, resolved image and symbol address, GOT address/value, and
    // the launcher profile's code fingerprints remain the fail-closed guards.
    const bool broadcast_got_installed = InstallBroadcastIntentWithFeatureGot(
            broadcast_intent_with_feature, broadcast_image_base,
            broadcast_intent_with_feature_slot, false);
    FreeNativeSymbolResolver(resolver);
    if (!broadcast_got_installed) {
        AtomicStore(&g_arbiter_bridge_hook_state,
                AtomicLoad(&g_native_receiver_state) == uint32_t{102}
                        ? uint32_t{2} : uint32_t{4});
        return;
    }
    if (AtomicLoad(&g_original_broadcast_send) == nullptr) {
        if (InstallInlineHook(
                    broadcast_send,
                    reinterpret_cast<void*>(MiuiHomeHyosBroadcastSendHook),
                    &g_original_broadcast_send) != kHookSuccess ||
                AtomicLoad(&g_original_broadcast_send) == nullptr) {
            RestoreBroadcastIntentWithFeatureGot();
            AtomicStore(&g_native_receiver_state, uint32_t{107});
            AtomicStore(&g_arbiter_bridge_hook_state, uint32_t{4});
            return;
        }
        Log(ANDROID_LOG_INFO,
            "capturing private broadcast runtime from send_broadcast");
    }
    if (InstallInlineHook(
                receiver_on_receive,
                reinterpret_cast<void*>(HookBroadcastReceiverOnReceive),
                &g_original_broadcast_receiver_on_receive) != kHookSuccess ||
            AtomicLoad(&g_original_broadcast_receiver_on_receive) == nullptr) {
        RestoreBroadcastIntentWithFeatureGot();
        AtomicStore(&g_native_receiver_state, uint32_t{108});
        AtomicStore(&g_arbiter_bridge_hook_state, uint32_t{4});
        return;
    }
    AtomicStore(&g_native_receiver_state, uint32_t{110});
    AtomicStore(&g_arbiter_bridge_hook_state, uint32_t{3});
    Log(ANDROID_LOG_INFO,
        "SystemUI input-arbiter bridge installed without receiver registration");
    if (TryQuerySystemUiArbiter(1u)) {
        Log(ANDROID_LOG_INFO,
            "queried SystemUI input arbiter with shared identity");
    } else {
        Log(ANDROID_LOG_ERROR,
            "failed to query SystemUI input arbiter with shared identity");
    }
}

bool PublishAcceptedDown(uint32_t edge) {
    if (!EnsureDartStateOwnerForCurrentProcess()) return false;
    const int64_t generation = AtomicLoad(&g_systemui_arbiter_generation);
    if (!g_pending_down.valid || edge > 1u || generation <= 0 ||
            AtomicLoad(&g_systemui_arbiter_ready) == 0u) {
        return false;
    }
    BundleDefaultFn bundle_default = ResolveLauncherSymbol<BundleDefaultFn>(
            "Bundle_default");
    if (bundle_default == nullptr) return false;
    void* extras = bundle_default();
    if (extras == nullptr ||
            !AddBundleBool(extras, "input_accepted", true) ||
            !AddBundleI32(extras, "input_event_id", g_pending_down.event_id) ||
            !AddBundleI64(extras, "input_down_time", g_pending_down.down_time) ||
            !AddBundleI32(extras, "input_device_id", g_pending_down.device_id) ||
            !AddBundleI32(extras, "input_source", g_pending_down.source) ||
            !AddBundleI32(extras, "input_display_id", 0) ||
            !AddBundleI32(extras, "input_edge", static_cast<int32_t>(edge)) ||
            !AddBundleI64(extras, kLauncherStateOwnerEpochExtra,
                          static_cast<int64_t>(AtomicLoad(
                                  &g_dart_state_owner_epoch))) ||
            !AddBundleI64(extras, kInputArbiterGenerationExtra, generation)) {
        return false;
    }
    return SendNativeBroadcast(kAcceptedStateAction, extras);
}

bool SameDownIdentity(const PendingDownIdentity& first,
                      const PendingDownIdentity& second) {
    return first.valid && second.valid &&
            first.event_id == second.event_id &&
            first.down_time == second.down_time &&
            first.device_id == second.device_id &&
            first.source == second.source && first.edge == second.edge;
}

bool CurrentMotionMatchesOwnedStream(void* monitor) {
    if (!g_systemui_owns_back_stream || !g_owned_back_stream.valid ||
            monitor == nullptr || g_last_motion_event == 0u) {
        return false;
    }
    MotionEventLongFn get_down_time = reinterpret_cast<MotionEventLongFn>(
            AtomicLoad(&g_motion_get_down_time));
    MotionEventIntFn get_device_id = reinterpret_cast<MotionEventIntFn>(
            AtomicLoad(&g_motion_get_device_id));
    MotionEventIntFn get_source = reinterpret_cast<MotionEventIntFn>(
            AtomicLoad(&g_motion_get_source));
    if (get_down_time == nullptr || get_device_id == nullptr ||
            get_source == nullptr) {
        return false;
    }
    void* event = reinterpret_cast<void*>(g_last_motion_event);
    const PendingDownIdentity& down = g_owned_back_stream.down;
    // MotionEvent.getId() identifies one MotionEvent object, not the whole
    // pointer stream. MOVE/UP/CANCEL therefore have different event IDs from
    // the authenticated DOWN. Stream continuity is the immutable downTime,
    // device and source tuple; eventId remains part of DOWN authentication
    // only.
    const bool same_stream = get_down_time(event) == down.down_time &&
            get_device_id(event) == down.device_id &&
            get_source(event) == down.source;
    if (!same_stream) return false;
    const uintptr_t monitor_identity = reinterpret_cast<uintptr_t>(monitor);
    if (g_owned_back_stream.monitor == 0u) {
        g_owned_back_stream.monitor = monitor_identity;
    }
    return g_owned_back_stream.monitor == monitor_identity;
}

bool CurrentEventMatchesOwnedStream(void* event) {
    if (!g_systemui_owns_back_stream || !g_owned_back_stream.valid ||
            event == nullptr) {
        return false;
    }
    MotionEventLongFn get_down_time = reinterpret_cast<MotionEventLongFn>(
            AtomicLoad(&g_motion_get_down_time));
    MotionEventIntFn get_device_id = reinterpret_cast<MotionEventIntFn>(
            AtomicLoad(&g_motion_get_device_id));
    MotionEventIntFn get_source = reinterpret_cast<MotionEventIntFn>(
            AtomicLoad(&g_motion_get_source));
    if (get_down_time == nullptr || get_device_id == nullptr ||
            get_source == nullptr) {
        return false;
    }
    const PendingDownIdentity& down = g_owned_back_stream.down;
    return get_down_time(event) == down.down_time &&
            get_device_id(event) == down.device_id &&
            get_source(event) == down.source;
}

void HandleInputMonitorPilfer(void* monitor, uintptr_t return_pc) {
    uintptr_t caller_base = 0u;
    const miui_home_profiles::LauncherProfile* caller_profile = nullptr;
    InputMonitorPilferFn original = nullptr;
    for (uint32_t index = 0u; index < kLauncherInputSlotCount; ++index) {
        LauncherInputHookSlot& slot = g_launcher_input_slots[index];
        const uintptr_t base = AtomicLoad(&slot.base);
        const auto* profile = AtomicLoad(&slot.profile);
        if (AtomicLoad(&slot.state) == uint32_t{3} && profile != nullptr &&
                return_pc >= base &&
                return_pc - base < profile->image_span) {
            caller_base = base;
            caller_profile = profile;
            original = reinterpret_cast<InputMonitorPilferFn>(
                    AtomicLoad(&slot.original_pilfer));
            break;
        }
    }
    if (original == nullptr) {
        original = reinterpret_cast<InputMonitorPilferFn>(
                AtomicLoad(&g_original_input_monitor_pilfer));
    }
    __atomic_fetch_add(&g_pilfer_hook_count, uint32_t{1}, __ATOMIC_RELAXED);
    const uintptr_t offset_base = caller_base != 0u
            ? caller_base : reinterpret_cast<uintptr_t>(g_launcher_base);
    if (caller_profile == nullptr) caller_profile = CurrentLauncherProfile();
    const intptr_t return_offset = offset_base == 0u
            ? intptr_t{-1}
            : static_cast<intptr_t>(return_pc - offset_base);

    const bool exact_primary_return = offset_base != 0u &&
            caller_profile != nullptr &&
            caller_profile->accepted_pilfer_return_offset != 0u &&
            return_offset == static_cast<intptr_t>(
                    caller_profile->accepted_pilfer_return_offset);
    const bool exact_caller_fingerprint = caller_profile != nullptr &&
            caller_profile->accepted_pilfer_caller != nullptr &&
            caller_profile->accepted_pilfer_caller_size != 0u &&
            return_pc >= 8u &&
            memcmp(reinterpret_cast<const void*>(return_pc - 8u),
                   caller_profile->accepted_pilfer_caller,
                   caller_profile->accepted_pilfer_caller_size) == 0;
    const bool ordinary_back_boundary = exact_primary_return ||
            exact_caller_fingerprint;
    if ((ordinary_back_boundary ||
            (caller_profile != nullptr &&
             caller_profile->home_pilfer_return_offset != 0u &&
             return_offset == static_cast<intptr_t>(
                    caller_profile->home_pilfer_return_offset))) &&
            CurrentMotionMatchesOwnedStream(monitor)) {
        __atomic_fetch_add(&g_owned_stream_pilfer_suppressed_count,
                           uint32_t{1}, __ATOMIC_RELAXED);
        return;
    }
    if (original != nullptr) original(monitor);
}

void HookGestureStubBackHandler(void* stub_window, void* event) {
    GestureStubBackHandlerFn original =
            reinterpret_cast<GestureStubBackHandlerFn>(
                    AtomicLoad(&g_original_gesture_stub_back_handler));
    MotionEventIntFn get_action_masked =
            reinterpret_cast<MotionEventIntFn>(
                    AtomicLoad(&g_original_motion_get_action_masked));
    const int32_t action = event != nullptr && get_action_masked != nullptr
            ? get_action_masked(event) : -1;
    __atomic_fetch_add(&g_stub_back_handler_count, uint32_t{1},
                       __ATOMIC_RELAXED);
    __atomic_store_n(&g_stub_back_action_last,
                     static_cast<uint32_t>(action), __ATOMIC_RELAXED);
    uint32_t stub_edge = 0xffffffffu;
    const auto* profile = CurrentLauncherProfile();
    if (stub_window != nullptr && profile != nullptr &&
            profile->side_edge_field_offset != 0u) {
        stub_edge = static_cast<uint32_t>(
                *reinterpret_cast<const uint8_t*>(
                reinterpret_cast<const uint8_t*>(stub_window) +
                profile->side_edge_field_offset));
        __atomic_store_n(&g_stub_back_edge_last, stub_edge, __ATOMIC_RELAXED);
    }
    volatile uint32_t* counter = nullptr;
    switch (action) {
        case 0: counter = &g_stub_back_down_count; break;
        case 1: counter = &g_stub_back_up_count; break;
        case 2: counter = &g_stub_back_move_count; break;
        case 3: counter = &g_stub_back_cancel_count; break;
        default: break;
    }
    if (counter != nullptr) {
        __atomic_fetch_add(counter, uint32_t{1}, __ATOMIC_RELAXED);
    }
    if (action < 0 || event == nullptr) {
        if (original != nullptr) original(stub_window, event);
        return;
    }

    if (action == 0) {
        // This is the exact side-only GestureStubView accepted-DOWN boundary.
        // Re-capture the immutable identity here instead of relying on an
        // earlier shared GestureInputMonitor call on the same thread.
        CaptureMotionAction(event, action);
        __atomic_fetch_add(&g_accepted_processor_down_count,
                           uint32_t{1}, __ATOMIC_RELAXED);
        if (!g_pending_down.valid || stub_edge > 1u ||
                g_pending_down.edge != stub_edge) {
            if (original != nullptr) original(stub_window, event);
            return;
        }
        if (AtomicLoad(&g_arbiter_bridge_hook_state) == uint32_t{3} &&
                (AtomicLoad(&g_systemui_arbiter_generation) <= 0 ||
                 AtomicLoad(&g_systemui_arbiter_ready) == 0u)) {
            // A readiness warmup is always Xiaomi-native. Never suppress its
            // DOWN while the SystemUI spy has no matching ready generation.
            if (original != nullptr) original(stub_window, event);
            TryQuerySystemUiArbiter(2u);
            return;
        }
        if (PublishAcceptedDown(stub_edge)) {
            __atomic_fetch_add(&g_accepted_processor_publish_count,
                               uint32_t{1}, __ATOMIC_RELAXED);
            g_systemui_owns_back_stream = true;
            g_owned_back_stream.monitor = 0u;
            g_owned_back_stream.motion_event =
                    reinterpret_cast<uintptr_t>(event);
            g_owned_back_stream.generation =
                    AtomicLoad(&g_systemui_arbiter_generation);
            g_owned_back_stream.down = g_pending_down;
            g_owned_back_stream.valid = true;
            g_pending_down.valid = false;
            Log(ANDROID_LOG_INFO,
                "published GestureStubView accepted Back DOWN");
        }
    }

    const bool owned_current = CurrentEventMatchesOwnedStream(event);
    if (g_systemui_owns_back_stream && !owned_current) {
        // Replacement or stale input cannot inherit an older accepted token.
        g_systemui_owns_back_stream = false;
        g_owned_back_stream.valid = false;
    }
    if (!owned_current) {
        if (original != nullptr) original(stub_window, event);
        return;
    }

    // Returning to UiWindow::on_window_motion_event preserves its native
    // cleanup while preventing only GestureInputBackHelper::on_touch_event,
    // Xiaomi's arrow, injection, and direct OPEN-break path for this exact
    // SystemUI-owned physical stream.
    __atomic_fetch_add(&g_gesture_processor_suppressed_count,
                       uint32_t{1}, __ATOMIC_RELAXED);
    __atomic_fetch_add(&g_gesture_processor_boundary_return_count,
                       uint32_t{1}, __ATOMIC_RELAXED);
    if (action == 1 || action == 3) {
        g_systemui_owns_back_stream = false;
        g_owned_back_stream.valid = false;
    }
}

void HookGestureStubPointerHandler(void* stub, void* event,
                                   void* state, uint32_t mode) {
    __atomic_fetch_add(&g_gesture_processor_entry_count, uint32_t{1},
                       __ATOMIC_RELAXED);
    GestureStubPointerHandlerFn original =
            reinterpret_cast<GestureStubPointerHandlerFn>(
                    AtomicLoad(&g_original_gesture_stub_pointer_handler));
    MotionEventIntFn get_action_masked =
            reinterpret_cast<MotionEventIntFn>(
                    AtomicLoad(&g_original_motion_get_action_masked));
    const int32_t action = event != nullptr && get_action_masked != nullptr
            ? get_action_masked(event) : -1;

    if (action == 0) {
        // This outer routine is the shared GestureInputMonitor dispatcher,
        // not a side-only GestureStub entry. It sees Home as well as Back.
        // Retain transparent classification evidence and identity continuity,
        // but never claim from this shared path. The side-only GestureStubView
        // handler owns publication. Always run the unified Rust borrow unlock.
        CaptureMotionAction(event, action);
    }

    if (original != nullptr) original(stub, event, state, mode);
    if (action == 0 && state != nullptr) {
        const uint32_t post_type = *reinterpret_cast<const uint32_t*>(
                reinterpret_cast<const uint8_t*>(state) + 0x140u);
        __atomic_store_n(&g_outer_down_post_type_last, post_type,
                         __ATOMIC_RELAXED);
        volatile uint32_t* counter = nullptr;
        switch (post_type) {
            case 0u: counter = &g_outer_down_post_type_0_count; break;
            case 1u: counter = &g_outer_down_post_type_1_count; break;
            case 2u: counter = &g_outer_down_post_type_2_count; break;
            case 3u: counter = &g_outer_down_post_type_3_count; break;
            default: break;
        }
        if (counter != nullptr) {
            __atomic_fetch_add(counter, uint32_t{1}, __ATOMIC_RELAXED);
        }
    }
    if (AtomicLoad(&g_arbiter_bridge_hook_state) == uint32_t{3} &&
            AtomicLoad(&g_systemui_arbiter_generation) <= 0) {
        TryQuerySystemUiArbiter(2u);
    }
}

void HookGestureBackTouchProcessor(void* processor, void* event, void* state) {
    GestureBackTouchProcessorFn original =
            reinterpret_cast<GestureBackTouchProcessorFn>(
                    AtomicLoad(&g_original_gesture_back_touch_processor));
    const auto* profile = CurrentLauncherProfile();
    const uint32_t gesture_type = processor == nullptr || profile == nullptr ||
            profile->gesture_type_field_offset == 0u
            ? uint32_t{0}
            : *reinterpret_cast<const uint32_t*>(
                    reinterpret_cast<const uint8_t*>(processor) +
                    profile->gesture_type_field_offset);
    __atomic_store_n(&g_inner_gesture_type_last, gesture_type,
                     __ATOMIC_RELAXED);
    if (gesture_type == 1u) {
        __atomic_fetch_add(&g_inner_gesture_type_1_count, uint32_t{1},
                           __ATOMIC_RELAXED);
    } else if (gesture_type == 2u) {
        __atomic_fetch_add(&g_inner_gesture_type_2_count, uint32_t{1},
                           __ATOMIC_RELAXED);
    }

    // The shared trigger_gesture dispatcher is Home/monitoring state, not the
    // accepted side Back boundary. Keep it fully native even for an owned
    // GestureStubView stream.
    if (original != nullptr) original(processor, event, state);
}

// The MotionEvent the launcher's action getters read last on this thread; the
// pilfer path uses it. Only the getters record it, not the gesture stub paths
// that also call CaptureMotionAction.
void RecordLastMotionEvent(void* event) {
    g_last_motion_event = reinterpret_cast<uintptr_t>(event);
}

void CaptureMotionAction(void* event, int32_t action) {
    if ((action & 0xff) != 0 || event == nullptr) return;
    MotionEventIntFn get_id = reinterpret_cast<MotionEventIntFn>(
            AtomicLoad(&g_motion_get_id));
    MotionEventLongFn get_down_time = reinterpret_cast<MotionEventLongFn>(
            AtomicLoad(&g_motion_get_down_time));
    MotionEventIntFn get_device_id = reinterpret_cast<MotionEventIntFn>(
            AtomicLoad(&g_motion_get_device_id));
    MotionEventIntFn get_source = reinterpret_cast<MotionEventIntFn>(
            AtomicLoad(&g_motion_get_source));
    MotionEventFloatFn get_raw_x = reinterpret_cast<MotionEventFloatFn>(
            AtomicLoad(&g_motion_get_raw_x));
    MotionEventFloatFn get_raw_y = reinterpret_cast<MotionEventFloatFn>(
            AtomicLoad(&g_motion_get_raw_y));
    PendingDownIdentity candidate{};
    candidate.valid = get_id != nullptr && get_down_time != nullptr &&
            get_device_id != nullptr && get_source != nullptr &&
            get_raw_x != nullptr &&
            (get_raw_y != nullptr || AtomicLoad(&g_motion_get_y) != nullptr);
    if (!candidate.valid) {
        g_systemui_owns_back_stream = false;
        g_owned_back_stream.valid = false;
        g_pending_down.valid = false;
        return;
    }
    const float raw_x = get_raw_x(event);
    // This exact 4371 branch is reached only for a physical left/right edge
    // stream. 256px is outside both native edge bands and therefore separates
    // them without depending on orientation-specific display width.
    if (!(raw_x >= 0.0f && raw_x <= 16384.0f)) {
        g_systemui_owns_back_stream = false;
        g_owned_back_stream.valid = false;
        g_pending_down.valid = false;
        return;
    }
    candidate.event_id = get_id(event);
    candidate.down_time = get_down_time(event);
    candidate.device_id = get_device_id(event);
    candidate.source = get_source(event);
    candidate.edge = raw_x <= 256.0f ? uint32_t{0} : uint32_t{1};
    candidate.raw_y = ReadMotionY(event);
    const bool repeated_owned_down = g_systemui_owns_back_stream &&
            g_owned_back_stream.valid &&
            SameDownIdentity(candidate, g_owned_back_stream.down);
    if (!repeated_owned_down) {
        g_systemui_owns_back_stream = false;
        g_owned_back_stream.valid = false;
    }
    g_pending_down = candidate;
}

}  // namespace miui_home_hook::detail
