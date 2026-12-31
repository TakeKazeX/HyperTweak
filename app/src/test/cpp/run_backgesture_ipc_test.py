#!/usr/bin/env python3
"""Exercise production arbiter admission with colliding standalone-module extras."""
from pathlib import Path
from native_test_paths import entry_source
import re
import subprocess
import tempfile

root = Path(__file__).resolve().parents[2]
source = entry_source(root / "main/cpp/NativeRules/hosts/miuihome/miui_home_native_hook.cpp")
java = root / "main/java/com/takekazex/hypertweak/hook/rules/backgesture"
core = (java / "hooks/core/HookRuntimeCore.java").read_text()
protocol = (java / "NativeHookStatusProtocol.java").read_text()
native_actions = set(re.findall(r'"(com\.takekazex\.hypertweak\.backgesture\.action\.[A-Z_]+)"', source))
java_actions = set(re.findall(r'"(com\.takekazex\.hypertweak\.backgesture\.action\.[A-Z_]+)"', core + protocol))
expected_actions = {
    "CONTEXTUAL_SEARCH_TRIGGERED", "MIUI_HOME_OPEN_BREAK", "MIUI_HOME_INPUT_ARBITER_QUERY",
    "SYSTEMUI_INPUT_ARBITER_STATE", "CONTEXTUAL_SEARCH_REQUEST", "RUNTIME_STATUS_QUERY",
    "MIUI_OVERVIEW_STATE_CHANGE", "RUNTIME_STATUS_REPLY",
}
assert java_actions == {"com.takekazex.hypertweak.backgesture.action." + name for name in expected_actions}
assert native_actions < java_actions
assert "dev.codex.miuibackgesturehook.action." not in source + core + protocol
key = re.search(r'kInputArbiterGenerationExtra\[\]\s*=\s*"([^"]+)"', source)[1]
assert re.search(r'EXTRA_INPUT_ARBITER_GENERATION\s*=\s*"([^"]+)"', core)[1] == key

observe = source[source.index("void ObserveArbiterStateIntent("):source.index("bool IntentActionEquals(")]
marker = source[source.index("bool HasArbiterStateMarker("):source.index("__attribute__((noinline))", source.index("bool HasArbiterStateMarker("))]
records = (re.search(r"pthread_mutex_t g_return_home_handoff_lock = [^;]*;", source)[0] + "\n" +
           "return_home::Record g_return_home_handoff{};\nreturn_home::Preview g_return_home_preview{};\n")
handoff = source[source.index("int64_t MonotonicMillis() {"):source.index("int64_t CaptureRuntimeStatusQuery(void* intent) {")]
preamble = r'''
#include "contextual_motion_gate.h"
#include "return_home_handoff.h"
#include <cassert>
#include <cstdint>
#include <cstring>
#include <iostream>
#include <map>
#include <string>
#include <type_traits>
#include <vector>
#include <pthread.h>
#include <time.h>
constexpr int ANDROID_LOG_WARN = 1, ANDROID_LOG_INFO = 2;
constexpr char kLogTag[] = "test", kSystemUiPackage[] = "com.android.systemui";
struct BorrowedROptionRString { unsigned tag; const char* data; size_t length; };
struct Intent {
    const char* sender = kSystemUiPackage;
    std::map<std::string, int64_t> extras;
};
using IntentGetSenderPackageFn = BorrowedROptionRString(*)(void*);
using IntentGetExtrasFn = void*(*)(void*);
BorrowedROptionRString Sender(void* p) {
    const auto s = static_cast<Intent*>(p)->sender;
    return {0, s, std::strlen(s)};
}
void* Extras(void* p) { return &static_cast<Intent*>(p)->extras; }
template<class T> T ResolveLauncherSymbol(const char* name) {
    if constexpr (std::is_same_v<T, IntentGetExtrasFn>) {
        assert(std::strcmp(name, "Intent_get_extras") == 0); return &Extras;
    } else {
        assert(std::strcmp(name, "Intent_get_sender_package_name") == 0); return &Sender;
    }
}
bool ReadNativeI64(void* p, const char* key, int64_t* out) {
    const auto& extras = *static_cast<std::map<std::string, int64_t>*>(p);
    auto it = extras.find(key);
    if (it == extras.end()) return false;
    *out = it->second; return true;
}
bool ReadNativeI32(void* p, const char* key, int32_t* out) {
    int64_t value; if (!ReadNativeI64(p, key, &value)) return false;
    *out = static_cast<int32_t>(value); return true;
}
bool ReadNativeBool(void* p, const char* key, bool* out) {
    int64_t value; if (!ReadNativeI64(p, key, &value)) return false;
    *out = value != 0; return true;
}
bool VerifySystemUiUid(int32_t uid) { return uid == 1000; }
size_t ConstStringLength(const char* s) { return std::strlen(s); }
template<class T> T AtomicLoad(T* p) { return *p; }
template<class T> void AtomicStore(T* p, T v) { *p = v; }
void Log(int, const char*) {}
template<class... T> void __android_log_print(T...) {}
int64_t g_systemui_arbiter_generation = 0;
uint32_t g_systemui_arbiter_ready = 0, g_contextual_search_enabled = 1, g_contextual_home_preference = 0;
miui_home_contextual::MotionGate g_contextual_motion_gate;
uint32_t g_return_home_preview_ready = 1;
uint64_t g_dart_state_owner_epoch = 7;
return_home::IslandPose g_island_pose{};
uint64_t route_guard = 0;
bool island_ready = true;
std::vector<return_home::PreviewCommand> commands;
bool IslandSpringReady() { return island_ready; }
uint64_t ReturnHomePoseDeadline() { return 99; }
void ArmReturnHomeRouteGuard(uint64_t ms) { route_guard = ms; }
void ClearReturnHomeRouteGuard() { route_guard = 0; }
void DispatchReturnHomePreview(return_home::PreviewCommand command) {
    if (command != return_home::PreviewCommand::None) commands.push_back(command);
}
'''
tests = r'''
int main() {
    Intent foreign;
    foreign.extras = {{"input_arbiter_generation", 999999},
                      {"input_arbiter_ready", 1}, {"sender_uid", 1000}};
    assert(!HasArbiterStateMarker(&foreign));
    ObserveArbiterStateIntent(&foreign);
    assert(g_systemui_arbiter_generation == 0);
    Intent own;
    own.extras = {{kInputArbiterGenerationExtra, 100},
                  {"input_arbiter_ready", 1}, {"sender_uid", 1000},
                  {"contextual_search_enabled", 0}};
    assert(HasArbiterStateMarker(&own));
    ObserveArbiterStateIntent(&own);
    assert(g_systemui_arbiter_generation == 100 && g_systemui_arbiter_ready == 1);
    assert(g_contextual_search_enabled == 1);
    ObserveArbiterStateIntent(&foreign);
    assert(g_systemui_arbiter_generation == 100 && g_systemui_arbiter_ready == 1);
    own.extras[kInputArbiterGenerationExtra] = 101;
    own.extras["input_arbiter_ready"] = 0;
    own.sender = "dev.codex.miuibackgesturehook";
    ObserveArbiterStateIntent(&own);
    assert(g_systemui_arbiter_generation == 100);
    own.sender = kSystemUiPackage;
    own.extras["sender_uid"] = 12345;
    ObserveArbiterStateIntent(&own);
    assert(g_systemui_arbiter_generation == 100);
    own.extras["sender_uid"] = 1000;
    own.extras[kInputArbiterGenerationExtra] = 99;
    ObserveArbiterStateIntent(&own);
    assert(g_systemui_arbiter_generation == 100 && g_systemui_arbiter_ready == 1);
    own.extras[kInputArbiterGenerationExtra] = 101;
    ObserveArbiterStateIntent(&own);
    assert(g_systemui_arbiter_generation == 101 && g_systemui_arbiter_ready == 0);
    own.extras[kInputArbiterGenerationExtra] = 0;
    assert(!HasArbiterStateMarker(&own));
    assert(!HasArbiterStateMarker(nullptr));
    ObserveArbiterStateIntent(nullptr);
    g_systemui_arbiter_generation = 200;
    g_systemui_arbiter_ready = 1;
    Intent pose;
    pose.extras = {{"hypertweak_return_home_handoff", 1}, {"sender_uid", 1000},
        {kInputArbiterGenerationExtra, 200}, {"hypertweak_return_home_sequence", 1},
        {"hypertweak_return_home_task_id", 42}, {"hypertweak_return_home_left_x100", 100},
        {"hypertweak_return_home_top_x100", 200}, {"hypertweak_return_home_right_x100", 10000},
        {"hypertweak_return_home_bottom_x100", 20000}};
    assert(HandleReturnHomeHandoff(&pose));
    assert(g_return_home_handoff.valid && g_return_home_handoff.task_id == 42 && g_return_home_handoff.generation == 200);
    pose.extras["hypertweak_return_home_task_id"] = 43;
    HandleReturnHomeHandoff(&pose); // same-generation replay cannot replace an accepted pose
    assert(g_return_home_handoff.task_id == 42);
    pose.extras["hypertweak_return_home_sequence"] = 2;
    pose.extras[kInputArbiterGenerationExtra] = 199;
    HandleReturnHomeHandoff(&pose);
    assert(g_return_home_handoff.sequence == 1);
    pose.extras[kInputArbiterGenerationExtra] = 200;
    pose.sender = "untrusted";
    HandleReturnHomeHandoff(&pose);
    assert(g_return_home_handoff.sequence == 1);
    pose.sender = kSystemUiPackage;
    g_systemui_arbiter_ready = 0;
    HandleReturnHomeHandoff(&pose);
    assert(g_return_home_handoff.sequence == 1);
    g_systemui_arbiter_ready = 1;
    pose.extras["hypertweak_return_home_right_x100"] = 0;
    HandleReturnHomeHandoff(&pose);
    assert(g_return_home_handoff.sequence == 1);
    pose.extras["hypertweak_return_home_right_x100"] = 10000;
    HandleReturnHomeHandoff(&pose);
    assert(g_return_home_handoff.sequence == 2 && g_return_home_handoff.task_id == 43);

    using return_home::IslandPose;
    using C = return_home::PreviewCommand;
    // The wrapper layer binds only the exact pending pose, once.
    Intent layer = pose;
    layer.extras.erase("hypertweak_return_home_handoff");
    layer.extras["hypertweak_return_home_layer_id"] = 9;
    layer.extras["hypertweak_return_home_width"] = 200;
    layer.extras["hypertweak_return_home_height"] = 400;
    layer.extras["hypertweak_return_home_task_id"] = 42;
    HandleReturnHomeHandoff(&layer);
    assert(g_island_pose.phase == IslandPose::Retired);
    layer.extras["hypertweak_return_home_task_id"] = 43;
    layer.extras["hypertweak_return_home_width"] = 50;  // narrower than the frozen pose
    HandleReturnHomeHandoff(&layer);
    assert(g_island_pose.phase == IslandPose::Retired);
    layer.extras["hypertweak_return_home_width"] = 200;
    island_ready = false;
    HandleReturnHomeHandoff(&layer);
    assert(g_island_pose.phase == IslandPose::Retired);
    island_ready = true;
    HandleReturnHomeHandoff(&layer);
    assert(g_island_pose.phase == IslandPose::Bound && g_island_pose.layer == 9 && g_island_pose.task == 43);
    assert(g_island_pose.owner == 7 && g_island_pose.deadline == 99 && g_island_pose.lock == 0);
    assert(g_island_pose.width == 99.0 / 200 && g_island_pose.cy == 202.0 / 800);
    g_island_pose.phase = IslandPose::Applied;
    HandleReturnHomeHandoff(&layer);
    assert(g_island_pose.phase == IslandPose::Applied);

    // Preview session: one Open per sequence, heartbeats renew the guard, cancel closes once.
    Intent preview;
    preview.extras = {{"hypertweak_return_home_preview", 1}, {"sender_uid", 1000},
        {kInputArbiterGenerationExtra, 200}, {"hypertweak_return_home_sequence", 3},
        {"hypertweak_return_home_preview_active", 1}};
    HandleReturnHomeHandoff(&preview);
    HandleReturnHomeHandoff(&preview);
    assert((commands == std::vector<C>{C::Open}) && route_guard == 1200);
    preview.extras["sender_uid"] = 12345;
    preview.extras["hypertweak_return_home_preview_active"] = 0;
    HandleReturnHomeHandoff(&preview);
    assert(commands.size() == 1);
    preview.extras["sender_uid"] = 1000;
    HandleReturnHomeHandoff(&preview);
    HandleReturnHomeHandoff(&preview);
    assert((commands == std::vector<C>{C::Open, C::Close}) && route_guard == 0);
    // A new SystemUI generation closes the orphan and drops the pending pose.
    preview.extras["hypertweak_return_home_sequence"] = 4;
    preview.extras["hypertweak_return_home_preview_active"] = 1;
    HandleReturnHomeHandoff(&preview);
    pose.extras["hypertweak_return_home_sequence"] = 5;
    HandleReturnHomeHandoff(&pose);
    assert(g_return_home_handoff.valid && commands.size() == 3);
    own.extras[kInputArbiterGenerationExtra] = 201;
    ObserveArbiterStateIntent(&own);
    assert(!g_return_home_handoff.valid && commands.size() == 4 && commands.back() == C::Close);
    std::cout << "production arbiter namespace, ownership and generation fencing passed\n";
}
'''
with tempfile.TemporaryDirectory(prefix="ht-backgesture-ipc-") as temp:
    cpp, binary = Path(temp) / "test.cpp", Path(temp) / "test"
    cpp.write_text(preamble + f'constexpr char kInputArbiterGenerationExtra[] = "{key}";\n' + records + observe + marker + handoff + tests)
    subprocess.run(["clang++", "-std=c++17", "-Wall", "-Wextra", "-Werror",
                    "-fsanitize=address,undefined", "-I", str(root / "main/cpp/NativeRules/hosts/miuihome/runtime"), str(cpp), "-o", str(binary)], check=True)
    subprocess.run([str(binary)], check=True)
