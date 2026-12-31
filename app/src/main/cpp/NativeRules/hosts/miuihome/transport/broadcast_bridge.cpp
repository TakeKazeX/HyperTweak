// SPDX-License-Identifier: Apache-2.0
//
// SystemUI broadcast bridge: the receiver hook, settings carrier and badge capture, the broadcast options GOT, native sends and Dart state publication.
// Split from miui_home_native_hook.cpp; shared declarations are in
// miui_home_hook_internal.h.
#include "miui_home_hook_internal.h"
#include "widget_clock_rule.h"
#include "title_alias_table.h"
#include "title_alias_rule.h"
#include "desktop_grid_rule.h"
#include <stdlib.h>

namespace miui_home_hook::detail {

constexpr uint32_t kDartDrawerPending = uint32_t{1} << 0u;
constexpr uint32_t kDartOverviewPending = uint32_t{1} << 1u;
constexpr uint32_t kDartEditingPending = uint32_t{1} << 2u;
struct NativeI64Option {
    uint64_t tag;
    int64_t value;
};

constexpr uint32_t kDartAllStatePending = kDartDrawerPending |
        kDartOverviewPending | kDartEditingPending | kDartOwnerPending;
using IntentGetActionFn = BorrowedROptionRString (*)(void*);
using BroadcastReceiverOnReceiveFn = void (*)(void*, void*, void*);
using IntentDefaultFn = void* (*)();
using IntentDropFn = void (*)(void*);
using IntentSetStringFn = void (*)(void*, ROptionRString*);
using IntentSetExtrasFn = void (*)(void*, void*);
using BundleDropFn = void (*)(void*);
using BundleInsertBoolFn = void (*)(void*, RString*, uint8_t);
using BundleInsertI32Fn = void (*)(void*, RString*, int32_t);
using BundleInsertI64Fn = void (*)(void*, RString*, int64_t);
using BundleGetI32Fn = uint64_t (*)(void*, const char*, size_t);
using BundleGetI64Fn = NativeI64Option (*)(void*, const char*, size_t);
using RuntimeStrongFn = void (*)(void*);
using PackageManagerGetApplicationInfoFn = NativeResult (*)(
        const char*, size_t, uint64_t);
using ApplicationInfoGetUidFn = int32_t (*)(void*);
using ApplicationInfoDropFn = void (*)(void*);
constexpr char kArbiterStateAction[] =
        "com.takekazex.hypertweak.backgesture.action.SYSTEMUI_INPUT_ARBITER_STATE";
constexpr char kArbiterStateCarrierAction[] = "com.android.systemui.fsgesture";
static void** g_broadcast_intent_with_feature_slot = nullptr;
static volatile uint32_t g_xiaoai_published_state = 0;
static volatile int64_t g_xiaoai_published_generation = 0;
static uint32_t g_xiaoai_state_publish_in_flight = 0;
static void* g_last_broadcast_runtime = nullptr;
static uint32_t g_rule_broadcast_installing = 0u;

bool IsExactCallbackName(const char* value, size_t length,
                         const char* expected) {
    if (value == nullptr || expected == nullptr) return false;
    const size_t expected_length = ConstStringLength(expected);
    return length == expected_length &&
            memcmp(value, expected, expected_length) == 0;
}

bool MakeOwnedRString(const char* source, RString* output) {
    const auto* profile = CurrentBroadcastProfile();
    const void* vtable = g_launcher_base != nullptr && profile != nullptr && profile->rstring_vtable_offset != 0u
            ? g_launcher_base + profile->rstring_vtable_offset : nullptr;
    return hypertweak::native::broadcast::MakeString(source, output, vtable);
}

bool IsNativeSuccess(const NativeResult& result) {
    return (result.bytes[0] & uint8_t{1}) == 0u;
}

bool ReadNativeBool(void* bundle, const char* key, bool* output) {
    BundleGetBoolFn get = ResolveLauncherSymbol<BundleGetBoolFn>(
            "Bundle_get_boolean");
    if (bundle == nullptr || key == nullptr || output == nullptr || get == nullptr) {
        return false;
    }
    const uint64_t encoded = get(bundle, key, ConstStringLength(key));
    if ((encoded & uint64_t{1}) != 0u) return false;
    *output = ((encoded >> 8u) & uint64_t{1}) != 0u;
    return true;
}

bool ReadNativeI32(void* bundle, const char* key, int32_t* output) {
    BundleGetI32Fn get = ResolveLauncherSymbol<BundleGetI32Fn>("Bundle_get_i32");
    if (bundle == nullptr || key == nullptr || output == nullptr || get == nullptr) {
        return false;
    }
    const uint64_t encoded = get(bundle, key, ConstStringLength(key));
    if ((encoded & uint64_t{1}) != 0u) return false;
    *output = static_cast<int32_t>(encoded >> 32u);
    return true;
}

bool ReadNativeI64(void* bundle, const char* key, int64_t* output) {
    BundleGetI64Fn get = ResolveLauncherSymbol<BundleGetI64Fn>("Bundle_get_i64");
    if (bundle == nullptr || key == nullptr || output == nullptr || get == nullptr) {
        return false;
    }
    const NativeI64Option result = get(bundle, key, ConstStringLength(key));
    if ((result.tag & uint64_t{1}) != 0u) return false;
    *output = result.value;
    return true;
}

bool VerifySystemUiUid(int32_t claimed_uid) {
    PackageManagerGetApplicationInfoFn get_info =
            ResolveLauncherSymbol<PackageManagerGetApplicationInfoFn>(
                    "PackageManager_get_application_info");
    ApplicationInfoGetUidFn get_uid =
            ResolveLauncherSymbol<ApplicationInfoGetUidFn>(
                    "ApplicationInfo_get_uid");
    ApplicationInfoDropFn drop = ResolveLauncherSymbol<ApplicationInfoDropFn>(
            "ApplicationInfo_drop");
    if (claimed_uid < 0 || get_info == nullptr || get_uid == nullptr ||
            drop == nullptr) {
        return false;
    }
    NativeResult result = get_info(kSystemUiPackage,
                                   ConstStringLength(kSystemUiPackage), 0u);
    if (!IsNativeSuccess(result)) return false;
    void* application_info = nullptr;
    memcpy(&application_info, result.bytes + 8u, sizeof(application_info));
    if (application_info == nullptr) return false;
    const int32_t actual_uid = get_uid(application_info);
    drop(application_info);
    return actual_uid == claimed_uid;
}

void ObserveArbiterStateIntent(void* intent) {
    IntentGetSenderPackageFn get_sender =
            ResolveLauncherSymbol<IntentGetSenderPackageFn>(
                    "Intent_get_sender_package_name");
    IntentGetExtrasFn get_extras = ResolveLauncherSymbol<IntentGetExtrasFn>(
            "Intent_get_extras");
    if (intent == nullptr || get_sender == nullptr || get_extras == nullptr) return;

    const BorrowedROptionRString sender = get_sender(intent);
    const bool correct_sender = sender.tag == 0u &&
            sender.data != nullptr &&
            sender.length == ConstStringLength(kSystemUiPackage) &&
            memcmp(sender.data, kSystemUiPackage, sender.length) == 0;
    if (!correct_sender) {
        Log(ANDROID_LOG_WARN, "rejected arbiter state from non-SystemUI sender");
        return;
    }

    void* extras = get_extras(intent);
    bool ready = false;
    int32_t sender_uid = -1;
    int64_t generation = 0;
    // The contextual-search gate is deliberately NOT read from here.
    //
    // It used to be, when the sender was this module's own SystemUI side: the gate
    // travelled with the arbiter readiness update. That sender was part of the OS3
    // back-gesture route, which this module no longer carries — but the broadcast
    // itself is still sent on this device by the *upstream* companion module
    // (`dev.codex.miuibackgesturehook`), which is independently installed and
    // publishes its own `contextual_search_enabled` (false whenever its own switch is
    // off). Accepting that value made the launcher rule work exactly once after a
    // launcher restart — the module's push set it, the first foreign broadcast after
    // the first long press cleared it — and every later long press fell through to
    // Xiaomi's stock route. Observed on OS4.0.0.30:
    //   handler trigger_mode=1 enabled=1 -> invoked result=1
    //   native arbiter ready=1 contextual_search=0 ... uid=10228
    //   handler trigger_mode=1 enabled=0 -> passthrough
    //
    // The launcher-side switch is owned by this module's preference, which reaches
    // the payload through JNI (nativeApplyRuleSwitches) and, at boot, through the
    // shared config file. Nothing else may overwrite it. Arbiter readiness stays
    // here: that part of the broadcast is the module's own arbitration state and is
    // not a feature switch.
    if (!ReadNativeBool(extras, "input_arbiter_ready", &ready) ||
            !ReadNativeI32(extras, "sender_uid", &sender_uid) ||
            !ReadNativeI64(extras, kInputArbiterGenerationExtra, &generation) ||
            generation <= 0 || !VerifySystemUiUid(sender_uid)) {
        Log(ANDROID_LOG_WARN, "rejected invalid SystemUI arbiter state");
        return;
    }
    pthread_mutex_lock(&g_return_home_handoff_lock);
    const int64_t current = AtomicLoad(&g_systemui_arbiter_generation);
    if (generation < current) {
        pthread_mutex_unlock(&g_return_home_handoff_lock);
        return;
    }
    if (generation != current || !ready ||
            AtomicLoad(&g_contextual_search_enabled) !=
                    (AtomicLoad(&g_contextual_search_enabled) != 0u ? uint32_t{1} : uint32_t{0}))
        g_contextual_motion_gate.invalidate();
    auto preview_command = return_home::PreviewCommand::None;
    if (generation > current) {
        // The SystemUI generation that owned the preview can no longer cancel it.
        return_home::invalidate(g_return_home_handoff, g_island_pose);
        preview_command = return_home::abandonPreview(g_return_home_preview);
        ClearReturnHomeRouteGuard();
        AtomicStore(&g_systemui_arbiter_generation, generation);
    }
    pthread_mutex_unlock(&g_return_home_handoff_lock);
    DispatchReturnHomePreview(preview_command);
    AtomicStore(&g_systemui_arbiter_ready, ready ? uint32_t{1} : uint32_t{0});
    AtomicStore(&g_contextual_home_preference,
            ready && AtomicLoad(&g_contextual_search_enabled) != 0u ? uint32_t{1} : uint32_t{0});
    __android_log_print(ANDROID_LOG_INFO, kLogTag,
                        "native arbiter ready=%u generation=%lld uid=%d "
                        "contextual_search=%u (module-owned)",
                        ready ? 1u : 0u,
                        static_cast<long long>(generation), sender_uid,
                        AtomicLoad(&g_contextual_search_enabled));
}

bool IntentActionEquals(void* intent, const char* expected) {
    IntentGetActionFn get_action = ResolveLauncherSymbol<IntentGetActionFn>(
            "Intent_get_action");
    if (intent == nullptr || expected == nullptr || get_action == nullptr) {
        return false;
    }
    const BorrowedROptionRString action = get_action(intent);
    const bool matches = action.tag == 0u && action.data != nullptr &&
            action.length == ConstStringLength(expected) &&
            memcmp(action.data, expected, action.length) == 0;
    return matches;
}

extern "C" void MiuiHomeHyosCaptureBroadcastRuntime(void* runtime) {
    void* holder = runtime;
    void* shared = nullptr;
    if (reinterpret_cast<uintptr_t>(holder) >= 0x100000000ull) {
        shared = *reinterpret_cast<void**>(holder);
    }
    __android_log_print(ANDROID_LOG_INFO, kLogTag,
                        "private broadcast send runtime_holder=%p shared=%p",
                        holder, shared);
    // The private bridge occasionally invokes this symbol for an error path
    // with a small tagged value in x0.  Never retain such a value as an Arc
    // object; raw_inc_strong would deliberately trap on it.
    if (reinterpret_cast<uintptr_t>(shared) >= 0x100000000ull) {
        __atomic_store_n(&g_last_broadcast_runtime, shared,
                         __ATOMIC_RELEASE);
    }
}

bool HasArbiterStateMarker(void* intent) {
    IntentGetExtrasFn get_extras = ResolveLauncherSymbol<IntentGetExtrasFn>(
            "Intent_get_extras");
    if (intent == nullptr || get_extras == nullptr) return false;
    void* extras = get_extras(intent);
    int64_t generation = 0;
    return ReadNativeI64(extras, kInputArbiterGenerationExtra, &generation) &&
            generation > 0;
}

__attribute__((noinline))
bool TryCallOriginalBroadcastReceiverOnReceive(void* receiver, void* context,
                                               void* intent) {
    // Reload immediately before the indirect branch.  Hot reload can retire
    // the trampoline between two callbacks; keeping a function pointer live
    // across the observer/publisher calls would turn that window into a null
    // branch in the Release build.
    BroadcastReceiverOnReceiveFn original =
            reinterpret_cast<BroadcastReceiverOnReceiveFn>(
                    AtomicLoad(&g_original_broadcast_receiver_on_receive));
    if (original == nullptr) return false;
    original(receiver, context, intent);
    return true;
}

void HookBroadcastReceiverOnReceive(void* receiver, void* context, void* intent) {
    if (IsLauncherProcess() &&
            !EnsureDartStateOwnerForCurrentProcess()) {
        (void)TryCallOriginalBroadcastReceiverOnReceive(
                receiver, context, intent);
        return;
    }
    if (intent == nullptr) {
        (void)TryCallOriginalBroadcastReceiverOnReceive(receiver, context, intent);
        return;
    }
    const bool arbiter_action = IntentActionEquals(intent, kArbiterStateAction) ||
            IntentActionEquals(intent, kArbiterStateCarrierAction);
    if (arbiter_action && HasArbiterStateMarker(intent)) {
        ObserveArbiterStateIntent(intent);
        // Xiaomi may consume the borrowed Intent. Retain only the authenticated
        // primitive query identity before forwarding; readiness is evaluated afterwards.
        const int64_t status_nonce = CaptureRuntimeStatusQuery(intent);
        (void)HandleReturnHomeHandoff(intent);
        // Android 17 reuses Xiaomi's protected fsgesture receiver as the
        // carrier. Its native callback owns launcher-side FSG-region refresh;
        // consuming the marked broadcast here leaves later app gestures
        // redirected before GesturesBackTouchProcessor. Authentication only
        // observes module state, then the original receiver must see the exact
        // unchanged intent and keep Xiaomi's native state machine intact.
        if (!TryCallOriginalBroadcastReceiverOnReceive(receiver, context, intent)) {
            // The trampoline may be retired between callbacks during hot
            // reload.  Without the Xiaomi receiver having run, none of the
            // mirrored or pending Dart state is authenticated for this
            // broadcast, so fail closed and wait for the next one.
            return;
        }
        // Make the dispatcher the sole pending-state consumer. Queue every
        // generation-bound value so a transient send failure remains owned by
        // its retry loop instead of depending on another receiver callback.
        __atomic_fetch_or(&g_dart_state_publish_pending,
                          kDartAllStatePending,
                          __ATOMIC_RELEASE);
        EnsureDartStatePublisherThread();
        PublishXiaoAiStateForCurrentGeneration();
        // A status query deliberately rides this authenticated action. Reply
        // after the original receiver and publisher setup so readiness covers
        // the actual safe drain boundary.
        if (status_nonce > 0) HandleRuntimeStatusQuery(status_nonce);
        return;
    }
    (void)TryCallOriginalBroadcastReceiverOnReceive(receiver, context, intent);
}

// Settings transport uses the receiver *dispatch PLT*, not the upstream's
// receiver inline hook or private send GOT. Forwarding stays intact regardless
// of whether the independently installed upstream hooks the callee before/after us.
void* g_native_rule_receiver_original = nullptr;
uint32_t g_native_rule_bridge_state = 0u;

uint32_t g_native_rule_dispatch_count = 0u;
uint32_t g_native_rule_carrier_count = 0u;
uint32_t g_native_rule_capture_rejections = 0u;
bool RejectNativeRuleSnapshot(uint32_t stage) {
    const uint32_t bit = uint32_t{1} << stage;
    if ((__atomic_fetch_or(&g_native_rule_capture_rejections, bit, __ATOMIC_RELAXED) & bit) == 0u) {
        __android_log_print(ANDROID_LOG_WARN, kLogTag, "native settings capture rejected stage=%u", stage);
    }
    return false;
}
// Package colour table for badges: `hypertweak_badge_<i>` = fnv1a32(package) << 32 | argb.
// Same SystemUI authentication as the settings carrier; any malformed entry drops the table.
void CaptureBadgeColorTable(void* intent, void* extras, IntentGetSenderPackageFn get_sender, int32_t schema) {
    constexpr int32_t kMaxEntries = 1024;
    static uint64_t entries[kMaxEntries];
    int32_t uid = -1, count = -1;
    if (schema != 1) { RejectNativeRuleSnapshot(6u); return; }
    const auto sender = get_sender(intent);
    if (sender.tag != 0u || sender.data == nullptr || sender.length != ConstStringLength(kSystemUiPackage) ||
        memcmp(sender.data, kSystemUiPackage, sender.length) != 0) { RejectNativeRuleSnapshot(3u); return; }
    if (!ReadNativeI32(extras, "sender_uid", &uid) || !VerifySystemUiUid(uid)) { RejectNativeRuleSnapshot(4u); return; }
    if (!ReadNativeI32(extras, "hypertweak_badge_count", &count) || count < 0 || count > kMaxEntries) {
        RejectNativeRuleSnapshot(7u); return;
    }
    char key[40];
    for (int32_t index = 0; index < count; ++index) {
        int64_t value = 0;
        snprintf(key, sizeof(key), "hypertweak_badge_%d", index);
        if (!ReadNativeI64(extras, key, &value)) { RejectNativeRuleSnapshot(7u); return; }
        entries[index] = static_cast<uint64_t>(value);
    }
    if (!hypertweak::native::SetBadgeColorTable(entries, static_cast<size_t>(count))) RejectNativeRuleSnapshot(8u);
}
struct LauncherSnapshot : hypertweak::native::NativeRuleSettingsSnapshot {
    char16_t* titles = nullptr;
    size_t title_units = 0;
    ~LauncherSnapshot() { free(titles); }
};

bool CaptureTitles(void* extras, LauncherSnapshot* output) {
    int32_t size;
    if (!ReadNativeI32(extras, "hypertweak_title_units", &size) || size <= 0 ||
        size > static_cast<int32_t>(hypertweak::native::kMaxTitleUnits)) return false;
    const auto get = ResolveLauncherSymbol<BundleGetI64Fn>("Bundle_get_i64");
    if (!get) return false;
    output->title_units = static_cast<size_t>(size);
    output->titles = static_cast<char16_t*>(malloc(output->title_units * sizeof(char16_t)));
    if (!output->titles) return false;
    for (int32_t i = 0; i < size; i += 4) {
        char key[32];
        const int length = snprintf(key, sizeof(key), "hypertweak_title_%d", i / 4);
        const NativeI64Option word = get(extras, key, length);
        if (word.tag & 1u) return false;
        for (int j = 0; j < 4 && i + j < size; ++j)
            output->titles[i + j] = static_cast<char16_t>(static_cast<uint64_t>(word.value) >> (16 * j));
    }
    return hypertweak::native::ValidTitleAliases(output->titles, output->title_units);
}

bool CaptureNativeRuleSettingsIntent(void* intent, LauncherSnapshot* output) {
    __atomic_fetch_add(&g_native_rule_dispatch_count, uint32_t{1}, __ATOMIC_RELAXED);
    if (!HyperTweakIsLauncherProcess() || output == nullptr) return false;
    hypertweak::native::NativeRuleLibraryQuery internal;
    if (intent == nullptr || !IntentActionEquals(intent, kArbiterStateCarrierAction)) return false;
    __atomic_fetch_add(&g_native_rule_carrier_count, uint32_t{1}, __ATOMIC_RELAXED);
    const auto get_sender = ResolveLauncherSymbol<IntentGetSenderPackageFn>("Intent_get_sender_package_name");
    const auto get_extras = ResolveLauncherSymbol<IntentGetExtrasFn>("Intent_get_extras");
    if (get_sender == nullptr || get_extras == nullptr) return RejectNativeRuleSnapshot(1u);
    void* extras = get_extras(intent);
    int32_t schema = 0, uid = -1;
    // The badge colour table shares the carrier but never the settings snapshot.
    if (ReadNativeI32(extras, "hypertweak_badge_schema", &schema)) {
        CaptureBadgeColorTable(intent, extras, get_sender, schema);
        return false;
    }
    // The carrier is also used by Xiaomi and the input arbiter. Missing module
    // schema is normal and must not produce rejection logs for unrelated state.
    if (!ReadNativeI32(extras, "hypertweak_rule_schema", &schema)) return false;
    if (schema != 3 && schema != 4) return RejectNativeRuleSnapshot(2u);
    const auto sender = get_sender(intent);
    if (sender.tag != 0u || sender.data == nullptr || sender.length != ConstStringLength(kSystemUiPackage) ||
        memcmp(sender.data, kSystemUiPackage, sender.length) != 0) return RejectNativeRuleSnapshot(3u);
    if (!ReadNativeI32(extras, "sender_uid", &uid) || !VerifySystemUiUid(uid)) return RejectNativeRuleSnapshot(4u);
    // Extras come from the host's settings table: the wire format stays the
    // table's names and types. Schema 3 predates most keys, so optional ones may
    // be absent; a present but malformed optional value is treated as absent.
    if (!ReadNativeI64(extras, "hypertweak_rule_revision", &output->revision) ||
        output->revision <= 0) return RejectNativeRuleSnapshot(5u);
    const auto& host = hypertweak::native::CurrentNativeHostRules();
    for (size_t index = 0u; index < host.setting_count; ++index) {
        const auto& spec = host.settings[index];
        bool read = false;
        if (spec.type == hypertweak::native::NativeSettingType::kBool) {
            bool value = false;
            read = ReadNativeBool(extras, spec.extra, &value);
            if (read) output->values.value[index] = value ? 1 : 0;
        } else {
            read = ReadNativeI32(extras, spec.extra, &output->values.value[index]);
        }
        if (read && output->values.value[index] && strcmp(spec.extra, "hypertweak_rule_title_alias") == 0 &&
            !CaptureTitles(extras, output)) return RejectNativeRuleSnapshot(9u);
        if (read) output->values.present |= 1u << index;
        else if (spec.required) return RejectNativeRuleSnapshot(5u);
    }
    (void)ReadNativeI64(extras, "hypertweak_grid_nonce", &output->grid_nonce);
    return true;
}

extern "C" bool HyperTweakNotifyNativeRulePrepared() {
    return SendNativeBroadcast("com.takekazex.hypertweak.action.NATIVE_RULE_PREPARED", nullptr);
}
void AcceptNativeRuleSettings(const LauncherSnapshot& snapshot) {
    if (hypertweak::native::ReceiveNativeRuleSettings(snapshot.values, snapshot.revision)) {
        if (hypertweak::native::ReplaceTitleAliases(snapshot.titles, snapshot.title_units, snapshot.revision) &&
            !hypertweak::native::TitleAliasNeedsPreparation()) {
            hypertweak::native::RequestDesktopGridReload();
            hypertweak::native::TryNotifyDesktopGridPreparation();
        }
        hypertweak::native::ApplyPreparedNativeRules();
        hypertweak::native::ReplayWidgetClock();
        static int64_t grid_nonce_handled=0;
        if (snapshot.grid_nonce > grid_nonce_handled && hypertweak::native::TryNotifyDesktopGridPreparation()) grid_nonce_handled=snapshot.grid_nonce;
        if (snapshot.grid_nonce > 0) {
            const auto make = ResolveLauncherSymbol<BundleDefaultFn>("Bundle_default");
            void* extras = make ? make() : nullptr;
            if (extras) {
                const bool valid = AddBundleI64(extras,"nonce",snapshot.grid_nonce) &&
                    AddBundleI64(extras,"stage",hypertweak::native::DesktopGridStage()) &&
                    AddBundleI64(extras,"requested",hypertweak::native::DesktopGridRequested()) &&
                    AddBundleI64(extras,"observed",hypertweak::native::DesktopGridObserved());
                if (valid) SendNativeBroadcast("com.takekazex.hypertweak.action.DESKTOP_GRID_NATIVE_STATE",extras);
                else if (const auto drop=ResolveLauncherSymbol<BundleDropFn>("Bundle_drop")) drop(extras);
            }
        }
    }
}
void HookNativeRuleReceiverDispatch(void* receiver, void* context, void* intent) {
    const auto original = reinterpret_cast<BroadcastReceiverOnReceiveFn>(
            __atomic_load_n(&g_native_rule_receiver_original, __ATOMIC_ACQUIRE));
    hypertweak::native::DispatchNativeRuleSettings(receiver, context, intent,
            CaptureNativeRuleSettingsIntent, original, AcceptNativeRuleSettings);
}
void TryInstallNativeRuleSettingsBridge() {
    if (!IsLauncherHookProcess() || AtomicLoad(&g_native_rule_bridge_state) == 3u) return;
    uint32_t expected = 0u;
    if (!__atomic_compare_exchange_n(&g_native_rule_bridge_state, &expected, 1u, false,
                                     __ATOMIC_ACQ_REL, __ATOMIC_ACQUIRE)) return;
    hypertweak::native::NativeRuleLibraryQuery internal;
    auto* resolver = NewNativeSymbolResolver(kBroadcastPrivatePath, nullptr);
    void* base = resolver == nullptr ? nullptr : GetNativeBaseAddress(resolver);
    void** slot = resolver == nullptr ? nullptr : LookupNativePltSlot(resolver, kBroadcastReceiverOnReceiveSymbol);
    const bool installed = base != nullptr && slot != nullptr &&
            InstallPltHook(base, kBroadcastReceiverOnReceiveSymbol,
                           reinterpret_cast<void*>(HookNativeRuleReceiverDispatch),
                           &g_native_rule_receiver_original) == kHookSuccess &&
            g_native_rule_receiver_original != nullptr;
    if (resolver != nullptr) FreeNativeSymbolResolver(resolver);
    AtomicStore(&g_native_rule_bridge_state, installed ? uint32_t{3} : uint32_t{0});
    if (installed) Log(ANDROID_LOG_INFO, "installed independent native rule settings receiver dispatch");
}

bool AddBundleBool(void* bundle, const char* key, bool value) {
    BundleInsertBoolFn insert = ResolveLauncherSymbol<BundleInsertBoolFn>(
            "Bundle_insert_boolean");
    RString owned{};
    if (insert == nullptr || !MakeOwnedRString(key, &owned)) return false;
    insert(bundle, &owned, value ? uint8_t{1} : uint8_t{0});
    return true;
}

bool AddBundleI32(void* bundle, const char* key, int32_t value) {
    BundleInsertI32Fn insert = ResolveLauncherSymbol<BundleInsertI32Fn>(
            "Bundle_insert_i32");
    RString owned{};
    if (insert == nullptr || !MakeOwnedRString(key, &owned)) return false;
    insert(bundle, &owned, value);
    return true;
}

bool AddBundleI64(void* bundle, const char* key, int64_t value) {
    BundleInsertI64Fn insert = ResolveLauncherSymbol<BundleInsertI64Fn>(
            "Bundle_insert_i64");
    RString owned{};
    if (insert == nullptr || !MakeOwnedRString(key, &owned)) return false;
    insert(bundle, &owned, value);
    return true;
}

extern "C" bool HyperTweakSendRecentsHaptic() {
    timespec now{};
    if (clock_gettime(CLOCK_BOOTTIME, &now) != 0 || now.tv_sec < 0 || now.tv_nsec < 0) return false;
    const uint64_t event = static_cast<uint64_t>(now.tv_sec)*1000000000u + static_cast<uint64_t>(now.tv_nsec);
    static uint64_t last_event = 0;
    uint64_t previous = __atomic_load_n(&last_event, __ATOMIC_ACQUIRE);
    if (event <= previous || event - previous < 70000000u) return true;
    if (!__atomic_compare_exchange_n(&last_event,&previous,event,false,__ATOMIC_ACQ_REL,__ATOMIC_ACQUIRE)) return true;
    const auto create = ResolveLauncherSymbol<BundleDefaultFn>("Bundle_default");
    const auto drop = ResolveLauncherSymbol<BundleDropFn>("Bundle_drop");
    if (!create || !drop) return false;
    void* extras = create();
    if (!extras) return false;
    if (!AddBundleI64(extras,"hypertweak_haptic_event_time_nanos",static_cast<int64_t>(event))) {
        drop(extras);return false;
    }
    return SendNativeBroadcast("com.takekazex.hypertweak.action.RECENTS_CARD_HAPTIC",extras);
}

constexpr uintptr_t kBroadcastOptionArmReserved = ~uintptr_t{0};

uintptr_t CurrentThreadPointer() {
    uintptr_t thread_pointer = 0u;
    asm volatile("mrs %0, tpidr_el0" : "=r"(thread_pointer));
    return thread_pointer;
}

bool ArmBroadcastOptions(void* options, uintptr_t* owner_thread) {
    if (options == nullptr || owner_thread == nullptr ||
            AtomicLoad(&g_broadcast_intent_with_feature_slot) == nullptr ||
            AtomicLoad(&miui_home_hyos_broadcast_original) == nullptr) {
        return false;
    }
    const uintptr_t thread = CurrentThreadPointer();
    if (thread == 0u || thread == kBroadcastOptionArmReserved) return false;

    uintptr_t expected = 0u;
    if (!__atomic_compare_exchange_n(
            &miui_home_hyos_broadcast_option_thread, &expected,
            kBroadcastOptionArmReserved, false,
            __ATOMIC_ACQ_REL, __ATOMIC_ACQUIRE)) {
        return false;
    }
    AtomicStore(&miui_home_hyos_broadcast_option_state, uint32_t{0});
    AtomicStore(&miui_home_hyos_broadcast_option_bundle, options);
    AtomicStore(&miui_home_hyos_broadcast_option_thread, thread);
    *owner_thread = thread;
    return true;
}

bool DisarmBroadcastOptions(uintptr_t owner_thread) {
    if (owner_thread == 0u ||
            AtomicLoad(&miui_home_hyos_broadcast_option_thread) !=
                    owner_thread) {
        return false;
    }
    const uint32_t state =
            AtomicLoad(&miui_home_hyos_broadcast_option_state);
    AtomicStore(&miui_home_hyos_broadcast_option_bundle,
                static_cast<void*>(nullptr));
    AtomicStore(&miui_home_hyos_broadcast_option_state, uint32_t{0});
    uintptr_t expected = owner_thread;
    const bool released = __atomic_compare_exchange_n(
            &miui_home_hyos_broadcast_option_thread, &expected,
            uintptr_t{0}, false, __ATOMIC_ACQ_REL, __ATOMIC_ACQUIRE);
    return released && state == 1u;
}

bool SetBroadcastPrivateGotWritable(void** slot, int protection) {
    const long page_size = sysconf(_SC_PAGESIZE);
    if (slot == nullptr || page_size <= 0 ||
            (page_size & (page_size - 1)) != 0) {
        return false;
    }
    const uintptr_t page = reinterpret_cast<uintptr_t>(slot) &
            ~static_cast<uintptr_t>(page_size - 1);
    return mprotect(reinterpret_cast<void*>(page),
                    static_cast<size_t>(page_size), protection) == 0;
}

bool RestoreBroadcastIntentWithFeatureGot() {
    void** slot = AtomicLoad(&g_broadcast_intent_with_feature_slot);
    void* original = AtomicLoad(&miui_home_hyos_broadcast_original);
    if (slot == nullptr || original == nullptr ||
            !SetBroadcastPrivateGotWritable(slot, PROT_READ | PROT_WRITE)) {
        return false;
    }
    void* expected = reinterpret_cast<void*>(
            MiuiHomeHyosBroadcastOptionsTailHook);
    const bool restored = __atomic_compare_exchange_n(
            slot, &expected, original, false,
            __ATOMIC_ACQ_REL, __ATOMIC_ACQUIRE);
    const bool protected_again = SetBroadcastPrivateGotWritable(slot, PROT_READ);
    if (restored) {
        AtomicStore(&g_broadcast_intent_with_feature_slot,
                    static_cast<void**>(nullptr));
    }
    return restored && protected_again;
}

bool InstallBroadcastIntentWithFeatureGot(void* resolved, void* expected_base,
                                          void** slot, bool allow_upstream_chain) {
    AtomicStore(&g_native_receiver_state, uint32_t{100});
    Dl_info image{};
    if (resolved == nullptr || dladdr(resolved, &image) == 0 ||
            image.dli_fbase == nullptr || image.dli_fname == nullptr ||
            !StringsEqual(image.dli_fname, kBroadcastPrivatePath) ||
            image.dli_fbase != expected_base) {
        AtomicStore(&g_native_receiver_state, uint32_t{102});
        return false;
    }
    if (slot == nullptr) {
        AtomicStore(&g_native_receiver_state, uint32_t{103});
        return false;
    }
    void* forward = AtomicLoad(slot);
    Dl_info upstream{};
    const bool upstream_chain = allow_upstream_chain && forward != nullptr &&
            dladdr(forward, &upstream) != 0 &&
            hypertweak::native::IsStandaloneGestureImage(upstream.dli_fname);
    if ((allow_upstream_chain && !upstream_chain) ||
            (!allow_upstream_chain && forward != resolved)) {
        AtomicStore(&g_native_receiver_state, uint32_t{104});
        return false;
    }
    if (!SetBroadcastPrivateGotWritable(slot, PROT_READ | PROT_WRITE)) {
        AtomicStore(&g_native_receiver_state, uint32_t{105});
        return false;
    }

    // Publish the callable original before changing the live slot: another
    // launcher thread may enter the hook immediately after the atomic swap.
    AtomicStore(&miui_home_hyos_broadcast_original, forward);
    AtomicStore(&g_broadcast_intent_with_feature_slot, slot);
    void* expected = forward;
    const bool replaced = __atomic_compare_exchange_n(
            slot, &expected,
            reinterpret_cast<void*>(MiuiHomeHyosBroadcastOptionsTailHook),
            false,
            __ATOMIC_ACQ_REL, __ATOMIC_ACQUIRE);
    const bool protected_again = SetBroadcastPrivateGotWritable(slot, PROT_READ);
    if (replaced && protected_again) {
        AtomicStore(&g_native_receiver_state, uint32_t{109});
        const uintptr_t image_base = reinterpret_cast<uintptr_t>(
                image.dli_fbase);
        __android_log_print(
                ANDROID_LOG_INFO, kLogTag,
                "resolved broadcastIntentWithFeature PLT slot dynamically "
                "symbol_offset=0x%" PRIxPTR " slot_offset=0x%" PRIxPTR,
                reinterpret_cast<uintptr_t>(resolved) - image_base,
                reinterpret_cast<uintptr_t>(slot) - image_base);
        return true;
    }

    if (replaced) {
        // Best-effort rollback while the page is unexpectedly still writable.
        void* hook = reinterpret_cast<void*>(
                MiuiHomeHyosBroadcastOptionsTailHook);
        __atomic_compare_exchange_n(slot, &hook, forward, false,
                                    __ATOMIC_ACQ_REL, __ATOMIC_ACQUIRE);
        SetBroadcastPrivateGotWritable(slot, PROT_READ);
    }
    AtomicStore(&g_broadcast_intent_with_feature_slot,
                static_cast<void**>(nullptr));
    AtomicStore(&g_native_receiver_state,
                replaced ? uint32_t{107} : uint32_t{106});
    return false;
}

bool EnsureRuleBroadcastOptions() {
    void** slot = AtomicLoad(&g_broadcast_intent_with_feature_slot);
    if (slot != nullptr) return AtomicLoad(slot) ==
            reinterpret_cast<void*>(MiuiHomeHyosBroadcastOptionsTailHook);
    if (AtomicLoad(&g_rule_broadcast_state) != 3u) return false;
    uint32_t expected = 0u;
    if (!__atomic_compare_exchange_n(&g_rule_broadcast_installing, &expected, 1u, false,
                                    __ATOMIC_ACQ_REL, __ATOMIC_ACQUIRE)) return false;
    // Upstream must install its strict original-only GOT bridge first. Chain
    // only its verified loaded image, preserving the existing callable entry.
    hypertweak::native::NativeRuleLibraryQuery internal;
    auto* resolver = NewNativeSymbolResolver(kBroadcastPrivatePath, nullptr);
    void* base = resolver == nullptr ? nullptr : GetNativeBaseAddress(resolver);
    void* resolved = resolver == nullptr ? nullptr : LookupNativeSymbol(
            resolver, kBroadcastIntentWithFeatureSymbol, false, nullptr);
    slot = resolver == nullptr ? nullptr : LookupNativePltSlot(resolver, kBroadcastIntentWithFeatureSymbol);
    const bool ready = base != nullptr && resolved != nullptr && slot != nullptr &&
            InstallBroadcastIntentWithFeatureGot(resolved, base, slot, true);
    if (resolver != nullptr) FreeNativeSymbolResolver(resolver);
    AtomicStore(&g_rule_broadcast_installing, uint32_t{0});
    return ready;
}

bool SendNativeBroadcast(const char* action, void* extras) {
    using namespace hypertweak::native::broadcast;
    const auto* profile = CurrentBroadcastProfile();
    void* captured = __atomic_load_n(&g_last_broadcast_runtime, __ATOMIC_ACQUIRE);
    const bool valid = g_launcher_base != nullptr && profile != nullptr;
    const uint32_t runtime_state = valid ? AtomicLoad(reinterpret_cast<uint32_t*>(
        g_launcher_base + profile->runtime_state_offset)) : 0u;
    const Api api{
        ResolveLauncherSymbol<IntentDefaultFn>("Intent_default"),
        ResolveLauncherSymbol<IntentDropFn>("Intent_drop"),
        ResolveLauncherSymbol<IntentSetStringFn>("Intent_set_action"),
        ResolveLauncherSymbol<IntentSetStringFn>("Intent_set_package"),
        ResolveLauncherSymbol<IntentSetExtrasFn>("Intent_set_extras"),
        ResolveLauncherSymbol<BroadcastSendFn>("Broadcast_send_broadcast"),
        ResolveLauncherSymbol<RuntimeStrongFn>("Runtime_inc_strong"),
        ResolveLauncherSymbol<RuntimeStrongFn>("Runtime_dec_strong"),
        ResolveLauncherSymbol<BundleDefaultFn>("Bundle_default"),
        ResolveLauncherSymbol<BundleDropFn>("Bundle_drop"),
        EnsureRuleBroadcastOptions, AddBundleI32, ArmBroadcastOptions, DisarmBroadcastOptions
    };
    const Context context{api, valid, runtime_state, 0u, captured,
        valid ? reinterpret_cast<void**>(g_launcher_base + profile->runtime_pointer_offset) : nullptr,
        valid && profile->rstring_vtable_offset ? g_launcher_base + profile->rstring_vtable_offset : nullptr};
    const uint32_t kind = StringsEqual(action, kArbiterQueryAction) ? 1u :
        (StringsEqual(action, kAcceptedStateAction) ? 2u : 3u);
    const bool sent = g_broadcast_transport.Send(context, action, extras, kind);
    if (!sent) {
        const uint32_t state = AtomicLoad(&g_broadcast_transport.diagnostics.state);
        const int priority = state == 8u || state == 9u || state == 12u ? ANDROID_LOG_ERROR : ANDROID_LOG_WARN;
        __android_log_print(priority, kLogTag, "native broadcast failed: state=%u runtime=0x%x", state, runtime_state);
    }
    return sent;
}

bool SendDartState(miui_home_dart_state::Publisher::Channel channel, uint32_t state,
                   int64_t generation, uint64_t owner_epoch) {
    BundleDefaultFn bundle_default = ResolveLauncherSymbol<BundleDefaultFn>("Bundle_default");
    void* extras = bundle_default == nullptr ? nullptr : bundle_default();
    const char* keys[] = {"drawer_visible", "overview_visible", "launcher_home_surface_visible"};
    return extras != nullptr &&
        (channel == miui_home_dart_state::Publisher::Owner
                ? AddBundleBool(extras, "hypertweak_return_home_launcher_owned_scrim", state != 0u)
                : AddBundleBool(extras, keys[channel], state == 2u)) &&
        AddBundleI64(extras, kLauncherStateOwnerEpochExtra, static_cast<int64_t>(owner_epoch)) &&
        AddBundleI64(extras, kInputArbiterGenerationExtra, generation) &&
        SendNativeBroadcast(kAcceptedStateAction, extras);
}
void ReportDartState(miui_home_dart_state::Publisher::Channel channel, bool sent,
                     uint32_t state, int64_t generation) {
    const char* names[] = {"drawer", "Overview", "Home surface", "Dart owner reset"};
    if (sent) __android_log_print(ANDROID_LOG_INFO, kLogTag,
        "published native %s visible=%u generation=%lld", names[channel], state == 2u ? 1u : 0u,
        static_cast<long long>(generation));
    else __android_log_print(ANDROID_LOG_WARN, kLogTag, "native %s state broadcast failed", names[channel]);
}

uint64_t PackDartStateObservation(uint64_t owner_epoch, uint32_t state) {
    return (owner_epoch << 2u) | state;
}

uint64_t DartStateObservationEpoch(uint64_t observation) {
    return observation >> 2u;
}

void PublishPendingDartStates(uint64_t owner_epoch) {
    g_state_publications.Drain(owner_epoch);
    const int clock = hypertweak::native::TakeWidgetClock();
    if (clock < 0) return;
    const auto create = ResolveLauncherSymbol<BundleDefaultFn>("Bundle_default");
    const auto drop = ResolveLauncherSymbol<BundleDropFn>("Bundle_drop");
    timespec now{};
    if (!create || !drop || clock_gettime(CLOCK_BOOTTIME, &now) != 0) return;
    void* extras = create();
    if (!extras) return;
    if (!AddBundleBool(extras, "visible", clock != 0) ||
        !AddBundleI64(extras, "event", now.tv_sec * 1000000000LL + now.tv_nsec)) {
        drop(extras);
        return;
    }
    const bool sent = SendNativeBroadcast("com.takekazex.hypertweak.action.WIDGET_CLOCK", extras);
    __android_log_print(ANDROID_LOG_INFO, kLogTag, "widget clock visible=%d sent=%d", clock, sent);
}

bool WakeDartStatePublisher() { return g_state_worker.Wake(); }

bool EnsureDartStatePublisherThread() {
    return EnsureDartStateOwnerForCurrentProcess() && g_state_worker.Ensure();
}

void PublishXiaoAiStateForCurrentGeneration() {
    const uint32_t observed = AtomicLoad(&g_xiaoai_state_observed);
    const int64_t generation = AtomicLoad(&g_systemui_arbiter_generation);
    if ((observed != 1u && observed != 2u) || generation <= 0 ||
            (AtomicLoad(&g_xiaoai_published_state) == observed &&
             AtomicLoad(&g_xiaoai_published_generation) == generation)) {
        return;
    }
    uint32_t expected = 0u;
    if (!__atomic_compare_exchange_n(
                &g_xiaoai_state_publish_in_flight, &expected, uint32_t{1},
                false, __ATOMIC_ACQ_REL, __ATOMIC_ACQUIRE)) {
        return;
    }
    BundleDefaultFn bundle_default = ResolveLauncherSymbol<BundleDefaultFn>(
            "Bundle_default");
    void* extras = bundle_default == nullptr ? nullptr : bundle_default();
    const bool sent = extras != nullptr &&
            AddBundleBool(extras, "xiaoai_visible", observed == 2u) &&
            AddBundleI64(extras, kInputArbiterGenerationExtra, generation) &&
            SendNativeBroadcast(kAcceptedStateAction, extras);
    if (sent && AtomicLoad(&g_xiaoai_state_observed) == observed &&
            AtomicLoad(&g_systemui_arbiter_generation) == generation) {
        __atomic_store_n(&g_xiaoai_published_state, observed,
                         __ATOMIC_RELEASE);
        __atomic_store_n(&g_xiaoai_published_generation, generation,
                         __ATOMIC_RELEASE);
        __android_log_print(ANDROID_LOG_INFO, kLogTag,
                            "published native XiaoAi visible=%u generation=%lld",
                            observed == 2u ? 1u : 0u,
                            static_cast<long long>(generation));
    } else if (!sent) {
        Log(ANDROID_LOG_WARN, "native XiaoAi state broadcast failed");
    }
    AtomicStore(&g_xiaoai_state_publish_in_flight, uint32_t{0});
}

}  // namespace miui_home_hook::detail
