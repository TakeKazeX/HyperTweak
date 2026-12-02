// SPDX-License-Identifier: Apache-2.0
#include "badge_color_rule.h"

#include "dart_rule_support.h"
#include "dart_targets.h"
#include "logging.h"
#include "lsposed_hook_backend.h"

#include <pthread.h>
#include <string.h>
#include <sys/uio.h>
#include <unistd.h>

extern "C" {
// Absolute return address of the virtual withAlpha call in _buildDecoration; 0 while
// the rule is not ready, so the shim's single compare never matches.
__attribute__((visibility("hidden"))) uintptr_t hypertweak_badge_color_consume = 0u;
// Diagnostics for `launcher-kit mem`: [0] badge builds looked up, [1] colours written.
__attribute__((visibility("default"), used)) uint64_t hypertweak_badge_color_hits[2] = {};
void HyperTweakBadgeColorHook();
}

namespace hypertweak::native {
namespace {

pthread_mutex_t g_lock = PTHREAD_MUTEX_INITIALIZER;
const char* g_reason = "disabled";
uint32_t g_requested = 0u;
uint8_t* g_base = nullptr;
void* g_target = nullptr;
uint8_t g_original[16]{};
uint8_t g_patch[16]{};

pthread_mutex_t g_prepare_lock = PTHREAD_MUTEX_INITIALIZER;
uint8_t* g_prepared_base = nullptr;
uint8_t* g_rejected_base = nullptr;
dart::BadgeColorLayout g_layout{};

// Read by the Dart UI thread once `hypertweak_badge_color_consume` is published.
dart::BadgeColorLayout g_live{};
uintptr_t g_live_builder_return = 0u;
// Tagged-pointer offset of a OneByteString's first character, learned from the
// known update-id string; 0 until learned, UINT32_MAX when it could not be.
uint32_t g_string_data = 0u;

// Package colour table: `fnv1a32(package) << 32 | argb`, strictly ascending. Written by
// the receiver thread under a seqlock and read lock-free by the Dart UI thread, which
// gives up on a concurrent write (the next rebuild reads the settled table).
constexpr size_t kTableCapacity = 1024u;
uint64_t g_table[kTableCapacity]{};
uint32_t g_table_count = 0u;
uint32_t g_table_sequence = 0u;
pthread_mutex_t g_table_lock = PTHREAD_MUTEX_INITIALIZER;

constexpr char kMessageId[] = "shortcut_icon_controller_message_id";
constexpr size_t kMaxPackage = 255u;

uint32_t Fnv1a32(const char* text, size_t length) {
    uint32_t hash = 0x811c9dc5u;
    for (size_t index = 0; index < length; ++index) {
        hash ^= static_cast<uint8_t>(text[index]);
        hash *= 0x01000193u;
    }
    return hash;
}
bool LookupColor(uint32_t hash, uint32_t* argb) {
    const uint32_t before = __atomic_load_n(&g_table_sequence, __ATOMIC_ACQUIRE);
    if ((before & 1u) != 0u) return false;
    size_t low = 0u, high = __atomic_load_n(&g_table_count, __ATOMIC_RELAXED);
    if (high > kTableCapacity) return false;
    uint64_t found = 0u;
    while (low < high) {
        const size_t middle = low + (high - low) / 2u;
        const uint64_t entry = __atomic_load_n(&g_table[middle], __ATOMIC_RELAXED);
        const uint32_t key = static_cast<uint32_t>(entry >> 32u);
        if (key == hash) { found = entry; break; }
        if (key < hash) low = middle + 1u; else high = middle;
    }
    __atomic_thread_fence(__ATOMIC_ACQUIRE);
    if (found == 0u || __atomic_load_n(&g_table_sequence, __ATOMIC_RELAXED) != before) return false;
    *argb = static_cast<uint32_t>(found);
    return true;
}

void Reason(const char* value) {
    const char* previous = __atomic_exchange_n(&g_reason, value, __ATOMIC_ACQ_REL);
    if (previous == value || strcmp(value, "installed") == 0 || strcmp(value, "disabled") == 0 ||
        strcmp(value, "dart_preparation_pending") == 0) return;
    LogWarn("badge colour not installed: %s", value);
}
void SetReady(uintptr_t consume) { __atomic_store_n(&hypertweak_badge_color_consume, consume, __ATOMIC_RELEASE); }
bool Prepared(uint8_t* base, dart::BadgeColorLayout* out) {
    pthread_mutex_lock(&g_prepare_lock);
    const bool ok = g_prepared_base == base && base != nullptr;
    if (ok) *out = g_layout;
    pthread_mutex_unlock(&g_prepare_lock);
    return ok;
}

// Fault-free reads: every pointer below comes from Dart heap or stack memory whose
// shape is only checked, not trusted, so a wrong guess must not crash the host.
bool Read(uintptr_t address, void* out, size_t size) {
    iovec local{out, size};
    iovec remote{reinterpret_cast<void*>(address), size};
    return process_vm_readv(getpid(), &local, 1, &remote, 1, 0) == static_cast<ssize_t>(size);
}
bool Read64(uintptr_t address, uint64_t* out) { return Read(address, out, sizeof(*out)); }
bool Read32(uintptr_t address, uint32_t* out) { return Read(address, out, sizeof(*out)); }

struct Heap {
    uint64_t base;  // x28 << 32
    uint64_t null_object;
    bool Object(uint64_t value) const { return (value & 1u) != 0u && value != null_object; }
    // Compressed field of a tagged object; false for a Smi or null.
    bool Field(uint64_t object, uint32_t field, uint64_t* out) const {
        uint32_t raw = 0u;
        if (!Object(object) || !Read32(object + field, &raw)) return false;
        *out = base + raw;
        return Object(*out);
    }
    bool Cid(uint64_t object, uint32_t* out) const {
        uint64_t header = 0u;
        if (!Object(object) || !Read64(object - 1u, &header)) return false;
        *out = static_cast<uint32_t>((header >> 12u) & 0xfffffu);
        return true;
    }
    bool IsClass(uint64_t object, uint32_t cid) const {
        uint32_t actual = 0u;
        return Cid(object, &actual) && actual == cid;
    }
};

// Length and characters of a OneByteString with the same class as `reference`.
bool ReadString(const Heap& heap, uint64_t string, uint32_t string_cid, char* out, size_t* length) {
    uint32_t cid = 0u, smi = 0u;
    if (!heap.Cid(string, &cid) || cid != string_cid || !Read32(string + 7u, &smi) || (smi & 1u) != 0u) return false;
    const size_t size = smi >> 1u;
    const uint32_t data = __atomic_load_n(&g_string_data, __ATOMIC_ACQUIRE);
    if (size == 0u || size > kMaxPackage || data == 0u || data == UINT32_MAX || !Read(string + data, out, size)) return false;
    out[size] = '\0';
    *length = size;
    return true;
}
// Learns where characters start from the update-id string, whose text is known.
bool LearnStringLayout(const Heap& heap, uint64_t id, uint32_t* string_cid) {
    uint32_t smi = 0u;
    if (!heap.Cid(id, string_cid) || !Read32(id + 7u, &smi) || (smi >> 1u) != sizeof(kMessageId) - 1u) return false;
    uint32_t data = __atomic_load_n(&g_string_data, __ATOMIC_ACQUIRE);
    if (data == UINT32_MAX) return false;
    if (data != 0u) return true;
    uint32_t found = 0u;
    const uint32_t candidates[] = {0xbu, 0xfu};
    for (uint32_t candidate : candidates) {
        char text[sizeof(kMessageId)]{};
        if (Read(id + candidate, text, sizeof(kMessageId) - 1u) && memcmp(text, kMessageId, sizeof(kMessageId) - 1u) == 0)
            found = found == 0u ? candidate : UINT32_MAX;
    }
    if (found == 0u) found = UINT32_MAX;
    __atomic_store_n(&g_string_data, found, __ATOMIC_RELEASE);
    if (found == UINT32_MAX) LogWarn("badge colour: string layout not recognised");
    return found != UINT32_MAX;
}

// Resolves the badge being built to its app's package. Every hop is checked.
bool ResolvePackage(const dart::BadgeColorLayout& l, uint64_t fp, uint64_t pool, const Heap& heap,
                    char* package, size_t* length) {
    uint64_t returned = 0u, caller = 0u, closure = 0u, context = 0u, box_spill = 0u;
    if (!Read64(fp + 8u, &returned) || returned != g_live_builder_return || !Read64(fp, &caller) ||
        !Read64(caller + l.closure_slot, &closure) || !Read64(caller + l.context_slot, &context) ||
        !Read64(fp + l.box_slot, &box_spill)) return false;
    uint64_t closure_context = 0u, box = 0u;
    if (!heap.Field(closure, l.closure_context, &closure_context) ||
        !heap.Field(closure_context, l.context_box, &box) || box != box_spill || !heap.IsClass(box, l.box_cid))
        return false;
    // ValueListenableBuilder element -> box element -> middle builder element -> GetBuilder element.
    uint64_t box_element = 0u, widget = 0u, middle_element = 0u, middle = 0u, get_element = 0u, get_builder = 0u;
    if (!heap.Field(context, l.parent_field, &box_element) || !heap.Field(box_element, l.widget_field, &widget) ||
        widget != box || !heap.Field(box_element, l.parent_field, &middle_element) ||
        !heap.Field(middle_element, l.widget_field, &middle) || !heap.IsClass(middle, l.middle_cid) ||
        !heap.Field(middle_element, l.parent_field, &get_element) ||
        !heap.Field(get_element, l.widget_field, &get_builder) || !heap.IsClass(get_builder, l.get_builder_cid))
        return false;
    uint64_t id_entry = 0u, id = 0u;
    uint32_t id_raw = 0u, string_cid = 0u;
    if (!Read64(pool + l.id_pool, &id_entry) || !Read32(get_builder + l.get_builder_id, &id_raw) ||
        static_cast<uint32_t>(id_entry) != id_raw || !heap.Field(get_builder, l.get_builder_id, &id) ||
        !LearnStringLayout(heap, id, &string_cid)) return false;
    // The GetBuilder state's controller is the one the middle builder captured.
    uint64_t state = 0u, state_widget = 0u, controller = 0u, middle_closure = 0u, middle_context = 0u,
             captured = 0u, model = 0u;
    uint32_t model_cid = 0u;
    if (!heap.Field(get_element, l.state_field, &state) || !heap.Field(state, l.state_widget, &state_widget) ||
        state_widget != get_builder || !heap.Field(state, l.state_controller, &controller) ||
        !heap.Field(middle, l.middle_builder, &middle_closure) ||
        !heap.Field(middle_closure, l.closure_context, &middle_context) ||
        !heap.Field(middle_context, l.controller_context, &captured) || captured != controller ||
        !heap.Field(controller, l.controller_model, &model) || !heap.Cid(model, &model_cid) ||
        model_cid - l.app_cid_low > l.app_cid_span) return false;
    // ShortcutInfoModel.getPackageName: the component's package, else the model's own.
    uint64_t sentinel = 0u, string = 0u;
    uint32_t flag = 0u;
    if (!Read64(pool + l.sentinel_pool, &sentinel) || !Read32(model + l.component_flag, &flag)) return false;
    if ((flag & 0x10u) == 0u) {
        uint32_t intent_raw = 0u;
        uint64_t intent = 0u, component = 0u;
        if (Read32(model + l.model_intent, &intent_raw) && intent_raw != static_cast<uint32_t>(sentinel) &&
            heap.Field(model, l.model_intent, &intent) && heap.Field(intent, l.intent_component, &component) &&
            heap.Field(component, l.component_package, &string) &&
            ReadString(heap, string, string_cid, package, length)) {
            return true;
        }
    }
    if (!heap.Field(model, l.model_package, &string) || !ReadString(heap, string, string_cid, package, length))
        return false;
    return true;
}

bool Install(void* hook, uint8_t* base) {
    if (g_target != nullptr) {
        if (g_base != base || g_target != hook) { Reason("image_change_rejected"); return false; }
        if (memcmp(hook, g_patch, 16) == 0) return true;
        if (memcmp(hook, g_original, 16) != 0) { Reason("foreign_patch_detected"); return false; }
        if (RemoveInlineHook(hook) != kHookSuccess && memcmp(hook, g_original, 16) != 0) {
            Reason("unhook_failed"); return false;
        }
        g_target = nullptr;
    }
    uint8_t original[16];
    memcpy(original, hook, 16);
    void* backup = nullptr;
    const int status = InstallInlineHook(hook, reinterpret_cast<void*>(HyperTweakBadgeColorHook), &backup);
    if (status == kHookSuccess || memcmp(original, hook, 16) != 0) {
        g_target = hook; g_base = base;
        memcpy(g_original, original, 16); memcpy(g_patch, hook, 16);
    }
    if (status != kHookSuccess || backup == nullptr) {
        if (g_target != nullptr && RemoveInlineHook(hook) == kHookSuccess) g_target = nullptr;
        Reason(g_target == nullptr ? "hook_failed" : "rollback_failed");
        return false;
    }
    return true;
}

}  // namespace

void SetBadgeColorEnabled(bool enabled) {
    __atomic_store_n(&g_requested, enabled ? 1u : 0u, __ATOMIC_RELEASE);
    if (!enabled) SetReady(0u);
}
bool BadgeColorRequested() { return __atomic_load_n(&g_requested, __ATOMIC_ACQUIRE) != 0u; }
bool BadgeColorNeedsPreparation() {
    return BadgeColorRequested() && __atomic_load_n(&hypertweak_badge_color_consume, __ATOMIC_ACQUIRE) == 0u;
}
const char* BadgeColorRuleReason() { return __atomic_load_n(&g_reason, __ATOMIC_ACQUIRE); }
void ResetBadgeColorAfterFork() {
    pthread_mutex_t fresh = PTHREAD_MUTEX_INITIALIZER;
    g_lock = fresh;
    pthread_mutex_t fresh_prepare = PTHREAD_MUTEX_INITIALIZER;
    g_prepare_lock = fresh_prepare;
    pthread_mutex_t fresh_table = PTHREAD_MUTEX_INITIALIZER;
    g_table_lock = fresh_table;
    // A fork during a table write leaves the sequence odd; drop that half-written table.
    if ((g_table_sequence & 1u) != 0u) { g_table_count = 0u; ++g_table_sequence; }
    // The inherited patch stays owned; the next apply re-validates it.
    SetReady(0u);
}

bool SetBadgeColorTable(const uint64_t* entries, size_t count) {
    if (count > kTableCapacity || (count != 0u && entries == nullptr)) return false;
    for (size_t index = 0; index < count; ++index) {
        // Strictly ascending keys: a duplicate hash is ambiguous and the sender drops it.
        if (static_cast<uint32_t>(entries[index]) >> 24u != 0xffu ||
            (index != 0u && entries[index] >> 32u <= entries[index - 1u] >> 32u)) return false;
    }
    pthread_mutex_lock(&g_table_lock);
    bool changed = __atomic_load_n(&g_table_count, __ATOMIC_RELAXED) != count;
    for (size_t index = 0; !changed && index < count; ++index) changed = g_table[index] != entries[index];
    if (changed) {
        __atomic_store_n(&g_table_sequence, g_table_sequence + 1u, __ATOMIC_RELAXED);
        __atomic_thread_fence(__ATOMIC_RELEASE);
        for (size_t index = 0; index < count; ++index) __atomic_store_n(&g_table[index], entries[index], __ATOMIC_RELAXED);
        __atomic_store_n(&g_table_count, static_cast<uint32_t>(count), __ATOMIC_RELAXED);
        __atomic_store_n(&g_table_sequence, g_table_sequence + 1u, __ATOMIC_RELEASE);
    }
    pthread_mutex_unlock(&g_table_lock);
    if (changed) LogInfo("badge colour table applied entries=%zu", count);
    return true;
}
uint32_t BadgeColorTableSize() { return __atomic_load_n(&g_table_count, __ATOMIC_RELAXED); }

bool PrepareBadgeColorTargets(void* handle) {
    if (!BadgeColorRequested() || handle == nullptr) return true;
    const dart::TargetSpec* targets[] = {&dart::kBadgeColorTarget};
    DartResolution result{};
    if (!PrepareDartTargetSet(handle, targets, &result, 1u)) {
        LogWarn("badge colour targets rejected: %s site=%s", result.reason,
                result.failing_site ? result.failing_site : "-");
        return false;
    }
    pthread_mutex_lock(&g_prepare_lock);
    const bool known = g_prepared_base == result.base || g_rejected_base == result.base;
    pthread_mutex_unlock(&g_prepare_lock);
    if (known) return true;
    const char* const names[] = {"with_alpha", "build_decoration", "value_builder", "wrap_with_message",
                                 "message_builder", "message_box_builder", "get_builder_build",
                                 "update_message_model"};
    const auto bias = reinterpret_cast<uintptr_t>(result.base);
    uintptr_t sites[8]{};
    bool found = true;
    for (size_t index = 0; index < 8u; ++index) {
        const uintptr_t at = result.Find(names[index]);
        found = found && at != 0u;
        sites[index] = at ? at - bias : 0u;
    }
    dart::Image image{};
    dart::BadgeColorLayout layout{};
    const bool decoded = found && dart::ParseImage(result.base, &image) &&
        dart::DecodeBadgeColorLayout(image, sites, &layout) && dart::DecodeBadgeColorModel(image, &layout);
    pthread_mutex_lock(&g_prepare_lock);
    if (decoded) { g_layout = layout; g_prepared_base = result.base; }
    else g_rejected_base = result.base;
    pthread_mutex_unlock(&g_prepare_lock);
    if (!decoded) { LogWarn("badge colour layout rejected"); return false; }
    return true;
}

bool ApplyBadgeColorRule(void* handle) {
    if (pthread_mutex_trylock(&g_lock) != 0) return false;
    struct Unlock { ~Unlock() { pthread_mutex_unlock(&g_lock); } } unlock;
    if (!BadgeColorRequested()) { SetReady(0u); Reason("disabled"); return true; }
    DartResolution resolution{};
    if (!ResolveDartSites(handle, dart::kBadgeColorTarget, &resolution)) { Reason(resolution.reason); return false; }
    if (g_rejected_base == resolution.base) { Reason("layout_rejected"); return false; }
    dart::BadgeColorLayout layout{};
    if (!Prepared(resolution.base, &layout)) { SetReady(0u); Reason("dart_preparation_pending"); return false; }
    const auto bias = reinterpret_cast<uintptr_t>(resolution.base);
    void* hook = reinterpret_cast<void*>(bias + layout.hook);
    if (g_target == nullptr && !resolution.MatchVerify("with_alpha")) { Reason("foreign_patch_detected"); return false; }
    if (__atomic_load_n(&hypertweak_badge_color_consume, __ATOMIC_ACQUIRE) == 0u) {
        // Publish the contract before the address that lets the shim act on it.
        g_live = layout;
        g_live_builder_return = bias + layout.builder_return;
    }
    if (!Install(hook, resolution.base)) { SetReady(0u); return false; }
    SetReady(bias + layout.consume_return);
    if (strcmp(BadgeColorRuleReason(), "installed") != 0)
        LogInfo("badge colour installed: color=0x%x box=0x%x middle=0x%x getbuilder=0x%x id=pp+0x%x model=0x%x "
                "app=0x%x+%u parent=0x%x widget=0x%x state=0x%x",
                layout.color_cid, layout.box_cid, layout.middle_cid, layout.get_builder_cid, layout.id_pool,
                layout.controller_model, layout.app_cid_low, layout.app_cid_span, layout.parent_field,
                layout.widget_field, layout.state_field);
    Reason("installed");
    return true;
}

}  // namespace hypertweak::native

// Called by the shim on the Dart UI thread with the fresh Color in `color`, the
// _buildDecoration frame, the pool pointer, x28 and the null object. Reads only;
// writes nothing but the three channels of that fresh Color.
extern "C" void HyperTweakBadgeColorApply(uint64_t color, uint64_t fp, uint64_t pool, uint64_t heap_high,
                                          uint64_t null_object) {
    using namespace hypertweak::native;
    // Cheap exits first: the walk below runs once per animation frame while a badge fades.
    if (!BadgeColorRequested() || __atomic_load_n(&g_table_count, __ATOMIC_RELAXED) == 0u) return;
    const dart::BadgeColorLayout& l = g_live;
    const Heap heap{heap_high << 32u, null_object};
    uint64_t input = 0u;
    if (!heap.IsClass(color, l.color_cid) || !Read64(fp + l.color_slot, &input) || input == color) return;
    char package[kMaxPackage + 1u];
    size_t length = 0u;
    __atomic_fetch_add(&hypertweak_badge_color_hits[0], 1u, __ATOMIC_RELAXED);
    uint32_t argb = 0u;
    if (!ResolvePackage(l, fp, pool, heap, package, &length) || !LookupColor(Fnv1a32(package, length), &argb))
        return;
    // Only the hue changes; the host keeps animating the fresh Color's alpha.
    const double channels[3] = {((argb >> 16u) & 0xffu) / 255.0, ((argb >> 8u) & 0xffu) / 255.0, (argb & 0xffu) / 255.0};
    memcpy(reinterpret_cast<void*>(color + l.red_field), &channels[0], sizeof(double));
    memcpy(reinterpret_cast<void*>(color + l.green_field), &channels[1], sizeof(double));
    memcpy(reinterpret_cast<void*>(color + l.blue_field), &channels[2], sizeof(double));
    __atomic_fetch_add(&hypertweak_badge_color_hits[1], 1u, __ATOMIC_RELAXED);
}
