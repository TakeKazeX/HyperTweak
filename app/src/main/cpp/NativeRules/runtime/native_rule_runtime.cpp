// SPDX-License-Identifier: Apache-2.0
#include "native_rule_runtime.h"
#include "native_rule_registry.h"
#include "native_rule_events.h"
#include "dart_rule_support.h"
#include "native_store.h"
#include "native_runtime_identity.h"
#include "logging.h"
#include <dlfcn.h>
#include <errno.h>
#include <pthread.h>
#include <poll.h>
#include <sys/eventfd.h>
#include <time.h>
#include <string.h>
#include <unistd.h>
#include <stdio.h>
#include <stdlib.h>

extern "C" void HyperTweakSetContextualSearchLongPress(bool enabled);
extern "C" bool HyperTweakIsLauncherProcess();
extern "C" bool HyperTweakNotifyNativeRulePrepared();
namespace hypertweak::native {
namespace {
uint64_t Now() {
    timespec time{};
    clock_gettime(CLOCK_MONOTONIC, &time);
    return static_cast<uint64_t>(time.tv_sec) * 1000000000ull + time.tv_nsec;
}
pthread_mutex_t g_settings_lock = PTHREAD_MUTEX_INITIALIZER;
// Last accepted or restored values, in host-table order.
NativeSettingValues g_values{};
// Set once older records were migrated; they are removed after the first save.
bool g_retire_legacy = false;
NativeRulePreparationGate g_gate{};
bool g_received_settings = false;
bool g_settings_dirty = false;
bool g_bootstrap_read = false;
int64_t g_systemui_revision = 0;
void* g_dart_handle = nullptr;
uint32_t g_worker_state = 0u;
int g_wakeup = -1;
const char* volatile g_source = "waiting_for_systemui";
bool g_runtime_initialized = false;
uint32_t g_identity_pid = 0u;

void PublishRuntimeIdentity() {
#ifdef HYPERTWEAK_NATIVE_VERSION
    if (!HyperTweakIsLauncherProcess() || getuid() < 10000u) return;
    pthread_mutex_lock(&g_settings_lock);
    if (g_runtime_initialized && g_identity_pid != static_cast<uint32_t>(getpid())) {
        char stat[2048]{};
        FILE* source = fopen("/proc/self/stat", "re");
        if (source != nullptr) { (void)fgets(stat, sizeof(stat), source); fclose(source); }
        char* field = strrchr(stat, ')');
        if (field != nullptr) {
            ++field;
            for (unsigned index = 3u; index < 22u; ++index) {
                while (*field == ' ') ++field;
                while (*field != '\0' && *field != ' ') ++field;
            }
        }
        const uint64_t start_ticks = field != nullptr ? strtoull(field, nullptr, 10) : 0u;
        const auto identity = RuntimeIdentity(HYPERTWEAK_NATIVE_VERSION, getpid(), start_ticks);
        if (start_ticks != 0u && WriteNativeRecord("runtime_identity", &identity, sizeof(identity))) {
            g_identity_pid = getpid();
        } else LogWarn("native runtime identity persistence failed");
    }
    pthread_mutex_unlock(&g_settings_lock);
#endif
}

// Hands each present value to its rule, in table order.
void ApplySettings(const NativeSettingValues& values) {
    const NativeHostRules& host = CurrentNativeHostRules();
    for (size_t index = 0u; index < host.setting_count; ++index) {
        if ((values.present >> index) & 1u) host.settings[index].apply(values.value[index]);
    }
}
bool SameSettings(const NativeHostRules& host, const NativeSettingValues& a, const NativeSettingValues& b) {
    for (size_t index = 0u; index < host.setting_count; ++index) {
        if (a.value[index] != b.value[index]) return false;
    }
    return true;
}
constexpr const char* kSettingsRecordName = "rule_settings";
bool Prepare() {
    NativeRuleLibraryQuery internal_query;
    // Specialization may have still been root at native_init. Existing event-driven work can
    // publish the acknowledgement once the real app uid/data directory is available.
    PublishRuntimeIdentity();
    pthread_mutex_lock(&g_settings_lock);
    if (!g_received_settings && !g_bootstrap_read) {
        g_bootstrap_read = true; // A missing file is not a reason to poll storage.
        const NativeHostRules& host = CurrentNativeHostRules();
        NativeSettingsRecord stored{};
        NativeSettingValues restored{};
        if (ReadNativeRecord(kSettingsRecordName, &stored, sizeof(stored))) {
            if (DecodeNativeSettings(host.settings, host.setting_count, stored, &restored)) {
                g_values = restored;
                ApplySettings(restored);
                __atomic_store_n(&g_source, "snapshot_restored", __ATOMIC_RELEASE);
                LogInfo("native rules restored last Preferences snapshot");
            } else {
                // Never fall back to older records: they predate this one.
                LogWarn("native settings record rejected; waiting for SystemUI");
            }
        } else if (host.restore_legacy_settings != nullptr) {
            const bool snapshot = host.restore_legacy_settings(&restored);
            // Each older record restores on its own, as before; only the keys
            // they carried are applied.
            ApplySettings(restored);
            if (snapshot) {
                // Defaults for comparison only; `present` keeps what is persisted.
                const uint32_t present = restored.present;
                (void)NormalizeNativeSettings(host.settings, host.setting_count, &restored);
                restored.present = present;
                g_values = restored;
                g_settings_dirty = true;
                g_retire_legacy = true;
                __atomic_store_n(&g_source, "snapshot_restored", __ATOMIC_RELEASE);
                LogInfo("native rules restored last Preferences snapshot (migrated)");
            }
        }
    }
    if (g_settings_dirty) {
        const NativeHostRules& host = CurrentNativeHostRules();
        const auto record = EncodeNativeSettings(host.settings, host.setting_count, g_values);
        const bool saved = WriteNativeRecord(kSettingsRecordName, &record, sizeof(record));
        if (saved && g_retire_legacy && host.retire_legacy_settings != nullptr) {
            host.retire_legacy_settings();
            g_retire_legacy = false;
        }
        // Persistence failure is reported, but must not create a retry loop.
        g_settings_dirty = false;
        LogInfo("native Preferences snapshot saved=%d", saved ? 1 : 0);
    }
    const NativeHostRules& host = CurrentNativeHostRules();
    if (host.before_preparation_locked != nullptr) host.before_preparation_locked();
    // Every predicate is evaluated, without short-circuit; they are side-effect
    // free. Those reading lock-protected settings run under the lock.
    bool wanted[kMaxNativeRules]{};
    void* handle = g_dart_handle;
    for (size_t index = 0u; index < host.count && index < kMaxNativeRules; ++index) {
        const auto& rule = host.rules[index];
        if (rule.wants_under_settings_lock && rule.wants_preparation != nullptr)
            wanted[index] = rule.wants_preparation(handle);
    }
    pthread_mutex_unlock(&g_settings_lock);
    bool any = false;
    for (size_t index = 0u; index < host.count && index < kMaxNativeRules; ++index) {
        const auto& rule = host.rules[index];
        if (!rule.wants_under_settings_lock && rule.wants_preparation != nullptr)
            wanted[index] = rule.wants_preparation(handle);
        any = any || wanted[index];
    }
    if (!any) return true;
    if (handle == nullptr) {
        // Fallback for an AOT image loaded before our observer. Keep this one
        // reference for the process lifetime; ready inputs never repeat dlopen.
        handle = dlopen("libapp.so", RTLD_NOW | RTLD_NOLOAD);
        if (handle == nullptr) return false;
        pthread_mutex_lock(&g_settings_lock);
        if (g_dart_handle == nullptr) g_dart_handle = handle;
        else { dlclose(handle); handle = g_dart_handle; }
        pthread_mutex_unlock(&g_settings_lock);
    }
    // Optional contracts fail independently: a rejected rule must not prevent the
    // others from preparing on this worker, so nothing short-circuits.
    bool ready = true;
    for (size_t step = 0u; step < host.prepare_count; ++step) {
        const NativeRuleDescriptor* rule = host.prepare_order[step];
        const size_t index = static_cast<size_t>(rule - host.rules);
        const bool prepared = rule->prepare(handle, index < kMaxNativeRules && wanted[index]);
        if (rule->prepare_counts_toward_readiness) ready = prepared && ready;
    }
    return ready;
}
void* Run(void*) {
    (void)pthread_setname_np(pthread_self(), "HT-RulePrepare");
    const int fd = __atomic_load_n(&g_wakeup, __ATOMIC_ACQUIRE);
    for (;;) {
        pollfd wake{fd, POLLIN, 0};
        const NativeHostRules& host = CurrentNativeHostRules();
        const int polled = poll(&wake, 1u,
                host.idle_poll_delay_ms != nullptr ? host.idle_poll_delay_ms() : -1);
        if (polled < 0) { if (errno == EINTR) continue; break; }
        if (polled == 0) {
            if (host.poll_idle != nullptr && host.poll_idle())
                (void)HyperTweakNotifyNativeRulePrepared();
            continue;
        }
        uint64_t events = 0u;
        const ssize_t count = read(fd, &events, sizeof(events));
        if (count < 0 && (errno == EINTR || errno == EAGAIN)) continue;
        if (count != sizeof(events)) break;
        pthread_mutex_lock(&g_settings_lock);
        g_gate.Begin();
        pthread_mutex_unlock(&g_settings_lock);
        const bool success = Prepare();
        pthread_mutex_lock(&g_settings_lock);
        const bool notify = g_gate.generation == g_gate.running_generation;
        g_gate.Complete(Now(), success);
        pthread_mutex_unlock(&g_settings_lock);
        // Publish partial completion too: apply boundaries independently reject
        // unavailable contracts. Aggregate failure must not starve ready rules.
        // One completion acknowledgement per preparation, outside the internal loader-query
        // scope. SystemUI replays its latest ACK on the existing receiver boundary so first
        // activation does not depend on another touch, arbitrary delay or host restart.
        // The broadcast-options arm is process-wide; the existing Dart-state publisher can
        // own it for a few microseconds. Retry finitely instead of dropping the only wake-up.
        if (notify) {
            for (unsigned attempt = 0u; attempt < 3u; ++attempt) {
                if (HyperTweakNotifyNativeRulePrepared()) break;
                usleep(20000u);
            }
        }
        // Only a newer external generation can immediately queue again.
        RequestNativeRulePreparation();
    }
    __atomic_store_n(&g_wakeup, -1, __ATOMIC_RELEASE);
    close(fd);
    __atomic_store_n(&g_worker_state, 0u, __ATOMIC_RELEASE);
    return nullptr;
}
}
const char* NativeRuleRuntimeSource() { return __atomic_load_n(&g_source, __ATOMIC_ACQUIRE); }
void MarkNativeRuntimeInitialized() {
    pthread_mutex_lock(&g_settings_lock);
    g_runtime_initialized = true;
    pthread_mutex_unlock(&g_settings_lock);
    PublishRuntimeIdentity();
}
void* NativeRuleCurrentDartHandle() {
    pthread_mutex_lock(&g_settings_lock);
    void* handle = g_dart_handle;
    pthread_mutex_unlock(&g_settings_lock);
    return handle;
}
void ObserveNativeRuleDartLibrary(void* handle) {
    if (handle == nullptr || NativeRuleLibraryQueryActive()) return;
    pthread_mutex_lock(&g_settings_lock);
    const bool changed = g_dart_handle != handle;
    if (changed) { g_dart_handle = handle; g_gate.Changed(); }
    pthread_mutex_unlock(&g_settings_lock);
    if (changed) { InvalidateFailedDartRuleTargets(); RequestNativeRulePreparation(); }
}
bool ReceiveNativeRuleSettings(const NativeSettingValues& values, int64_t revision) {
    const NativeHostRules& host = CurrentNativeHostRules();
    NativeSettingValues next = values;
    if (!HyperTweakIsLauncherProcess() || revision < 0 ||
        !NormalizeNativeSettings(host.settings, host.setting_count, &next)) return false;
    next.present = host.setting_count >= 32u ? ~0u : (1u << host.setting_count) - 1u;
    pthread_mutex_lock(&g_settings_lock);
    // JNI remains a fallback. The authenticated SystemUI publisher owns live
    // state once available; a stale launcher Java instance cannot overwrite it.
    if ((revision == 0 && g_systemui_revision > 0) || revision < g_systemui_revision) {
        pthread_mutex_unlock(&g_settings_lock);
        return false;
    }
    const bool changed = !g_received_settings || !SameSettings(host, next, g_values);
    if (revision > 0 && revision == g_systemui_revision && changed) {
        pthread_mutex_unlock(&g_settings_lock);
        return false;
    }
    char names[512]{};
    if (changed) {
        size_t used = 0u;
        for (size_t index = 0u; index < host.setting_count && used + 1u < sizeof(names); ++index) {
            if (g_received_settings && next.value[index] == g_values.value[index]) continue;
            const int wrote = snprintf(names + used, sizeof(names) - used, "%s%s=%d", used == 0u ? "" : ",",
                                       host.settings[index].name, next.value[index]);
            if (wrote < 0) break;
            used += static_cast<size_t>(wrote);
        }
    }
    g_systemui_revision = revision;
    g_received_settings = true;
    g_values = next;
    __atomic_store_n(&g_source, revision > 0 ? "systemui_live" : "preferences_jni", __ATOMIC_RELEASE);
    if (changed) {
        g_settings_dirty = true;
        ApplySettings(next);
        g_gate.Changed();
        LogInfo("native settings received revision=%lld source=%s %s",
                static_cast<long long>(revision), revision > 0 ? "SystemUI" : "JNI", names);
    }
    pthread_mutex_unlock(&g_settings_lock);
    if (changed) InvalidateFailedDartRuleTargets();
    RequestNativeRulePreparation();
    return true;
}
void ApplyPreparedNativeRules() {
    if (!HyperTweakIsLauncherProcess() || NativeRuleLibraryQueryActive()) return;
    void* handle = NativeRuleCurrentDartHandle();
    const NativeHostRules& host = CurrentNativeHostRules();
    for (size_t index = 0u; index < host.count; ++index)
        if (host.rules[index].apply != nullptr) (void)host.rules[index].apply(handle);
    bool missing = false;
    for (size_t index = 0u; index < host.count && !missing; ++index) {
        const auto reason = host.rules[index].reason;
        missing = reason != nullptr && strcmp(reason(), "dart_preparation_pending") == 0;
    }
    if (missing) {
        pthread_mutex_lock(&g_settings_lock);
        if (!g_gate.needed) g_gate.Changed(); // Same handle, new image identity.
        pthread_mutex_unlock(&g_settings_lock);
    }
    RequestNativeRulePreparation();
}
void RequestNativeRulePreparation() {
    if (NativeRuleLibraryQueryActive() || !HyperTweakIsLauncherProcess()) return;
    pthread_mutex_lock(&g_settings_lock);
    const bool queue = g_gate.Queue(Now());
    pthread_mutex_unlock(&g_settings_lock);
    if (!queue) return;
    if (__atomic_load_n(&g_worker_state, __ATOMIC_ACQUIRE) == 0u) {
        const int fd = eventfd(0u, EFD_CLOEXEC | EFD_NONBLOCK);
        pthread_t thread{};
        __atomic_store_n(&g_wakeup, fd, __ATOMIC_RELEASE);
        if (fd < 0 || pthread_create(&thread, nullptr, Run, nullptr) != 0) {
            if (fd >= 0) close(fd);
            __atomic_store_n(&g_wakeup, -1, __ATOMIC_RELEASE);
            pthread_mutex_lock(&g_settings_lock);
            g_gate.queued = false;
            pthread_mutex_unlock(&g_settings_lock);
            return;
        }
        pthread_detach(thread);
        __atomic_store_n(&g_worker_state, 1u, __ATOMIC_RELEASE);
    }
    const uint64_t event = 1u;
    const int fd = __atomic_load_n(&g_wakeup, __ATOMIC_ACQUIRE);
    if (fd >= 0) (void)write(fd, &event, sizeof(event));
}
bool TryNotifyDesktopGridPreparation() {
 const int fd=__atomic_load_n(&g_wakeup,__ATOMIC_ACQUIRE);
 if(fd<0||pthread_mutex_trylock(&g_settings_lock)!=0)return false;
 g_gate.Changed();const bool queue=g_gate.Queue(Now());pthread_mutex_unlock(&g_settings_lock);
 if(queue){const uint64_t event=1u;(void)write(fd,&event,sizeof(event));}
 return true;
}
void ResetNativeRuleRuntimeAfterFork() {
    const NativeHostRules& host = CurrentNativeHostRules();
    for (size_t step = 0u; step < host.reset_count; ++step) host.reset_order[step]->reset_in_runtime();
    if (g_wakeup >= 0) close(g_wakeup);
    g_wakeup = -1;
    g_worker_state = 0u;
    pthread_mutex_t fresh = PTHREAD_MUTEX_INITIALIZER;
    g_settings_lock = fresh;
    g_bootstrap_read = false;
    g_gate = NativeRulePreparationGate{};
    g_native_rule_query_depth = 0u;
    g_systemui_revision = 0;
    g_runtime_initialized = false;
    g_identity_pid = 0u;
    ResetDartRulePreparationAfterFork();
}
void PrepareNativeRulesForFork() { pthread_mutex_lock(&g_settings_lock); LockDartRulePreparationForFork(); }
void ResumeNativeRulesAfterFork() { UnlockDartRulePreparationAfterFork(); pthread_mutex_unlock(&g_settings_lock); }

void NotifyNativeRulesLibraryLoaded(const char* name, void* handle) {
    const NativeHostRules& host = CurrentNativeHostRules();
    for (size_t index = 0u; index < host.count; ++index)
        if (host.rules[index].on_library_loaded != nullptr) host.rules[index].on_library_loaded(name, handle);
}
void MaintainNativeRulesOnActionDown(void* upstream_dart_handle) {
    const NativeHostRules& host = CurrentNativeHostRules();
    for (size_t index = 0u; index < host.count; ++index) {
        const auto& rule = host.rules[index];
        if (rule.maintain == nullptr) continue;
        rule.maintain(rule.maintain_with_upstream_handle ? upstream_dart_handle
                                                         : NativeRuleCurrentDartHandle());
    }
}
void RefreshNativeRuleConfigs() {
    const NativeHostRules& host = CurrentNativeHostRules();
    for (size_t index = 0u; index < host.count; ++index)
        if (host.rules[index].refresh_config != nullptr) host.rules[index].refresh_config();
}
void ResetNativeRulesInForkChild() {
    const NativeHostRules& host = CurrentNativeHostRules();
    for (size_t index = 0u; index < host.count; ++index)
        if (host.rules[index].reset_in_fork_child != nullptr) host.rules[index].reset_in_fork_child();
}
}
