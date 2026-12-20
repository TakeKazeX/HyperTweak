import unittest
from check_architecture import (native_failures, native_violations,
                                discarded_run_catching, dispatcher_violations, executor_violations, first_match_violation, hook_unit,
                                hook_violations, host_name_violations, renderer_violations, violations,
                                window_scan_violations)


class ArchitectureGuardTest(unittest.TestCase):
    def test_discarded_run_catching_counts_only_dropped_results(self):
        dropped = ("runCatching { a() }\n"
                   "if (x) runCatching { b() }\n"
                   "after { param -> runCatching { c() } }\n")
        kept = ("val r = runCatching { a() }\n"
                "runCatching { b() }.onFailure { log(it) }\n"
                "return runCatching { c() }\n"
                "foo(runCatching { d() })\n"
                "// runCatching { e() }\n")
        self.assertEqual(3, discarded_run_catching(dropped))
        self.assertEqual(0, discarded_run_catching(kept))
        ignored = ("ignoreFailure { a() }\n"
                   "list.forEach { ignoreFailure { it.close() } }\n"
                   "ignoreFailure(rule::close)\n"
                   "// ignoreFailure { b() }\n")
        self.assertEqual(3, discarded_run_catching(ignored))

    def test_declared_member_first_match_only_shrinks(self):
        pick = "val m = type.declaredMethods.firstOrNull { it.name == \"x\" }\n"
        nullable = "val f = type?.declaredFields?.first { true }\n"
        self.assertEqual(1, first_match_violation("hook/rules/new/NewHooker.kt", pick))
        self.assertEqual(1, first_match_violation("hook/rules/new/NewHooker.kt", nullable))
        self.assertIsNone(first_match_violation("hook/rules/new/NewHooker.kt", "// declaredMethods.firstOrNull\n"))
        self.assertIsNone(first_match_violation("hook/rules/new/NewHooker.kt",
                                                "HostSelect.method(type) { name(\"x\") }\n"))
        allowed = "hook/rules/system/ForceDarkAppListHooker.kt"
        self.assertIsNone(first_match_violation(allowed, pick))
        self.assertEqual(2, first_match_violation(allowed, pick * 2))

    def test_import_alias_wildcard_and_fully_qualified_bypasses(self):
        for code in ("import com.takekazex.hypertweak.hook.Preferences as Store",
                     "import com.takekazex.hypertweak.hook.*;",
                     "val services: com.takekazex.hypertweak.hook.Manager"):
            self.assertEqual([(1, "hook")], violations("ui", code))

    def test_comments_literals_and_documentation_do_not_create_dependencies(self):
        source = '''// com.takekazex.hypertweak.hook.Preferences
/* com.takekazex.hypertweak.hook.Preferences */
val a = "com.takekazex.hypertweak.hook.Preferences"
val b = """com.takekazex.hypertweak.hook.Preferences"""
import com.takekazex.hypertweak.hook.Preferences
'''
        self.assertEqual([(5, "hook")], violations("ui", source))

    def test_contracts_are_independent_but_composition_can_wire_implementations(self):
        self.assertEqual([(1, "util")], violations("settings", "import com.takekazex.hypertweak.util.RestartUtils"))
        self.assertEqual([], violations("app", "import com.takekazex.hypertweak.hook.Preferences"))
        self.assertEqual([], violations("ui", "import com.takekazex.hypertweak.settings.contract.SettingsValues"))


class NativeLayerTest(unittest.TestCase):
    index = {
        "native_store.h": ["platform/native_store.h"],
        "dart_image.h": ["dart/dart_image.h"],
        "native_rule_registry.h": ["host_runtime/native_rule_registry.h"],
        "launcher_profiles.h": ["hosts/miuihome/resolver/launcher_profiles.h"],
        "gallery_rules.h": ["hosts/gallery/gallery_rules.h"],
        "twice.h": ["dart/twice.h", "hosts/miuihome/twice.h"],
    }

    def messages(self, relative, source):
        return [message for _, message in native_violations(relative, source, self.index)]

    def test_shared_layers_include_downward_only(self):
        self.assertEqual([], self.messages("host_runtime/a.cpp", '#include "native_store.h"\n#include "dart_image.h"\n'))
        self.assertEqual(1, len(self.messages("platform/a.cpp", '#include "dart_image.h"\n')))
        self.assertEqual(1, len(self.messages("dart/a.cpp", '#include "native_rule_registry.h"\n')))
        self.assertEqual(1, len(self.messages("host_runtime/a.cpp", '#include "launcher_profiles.h"\n')))

    def test_hosts_reach_shared_layers_but_not_each_other(self):
        source = '#include "native_store.h"\n#include "native_rule_registry.h"\n#include "launcher_profiles.h"\n'
        self.assertEqual([], self.messages("hosts/miuihome/rules/a.cpp", source))
        self.assertEqual(1, len(self.messages("hosts/miuihome/a.cpp", '#include "gallery_rules.h"\n')))
        self.assertEqual([], self.messages("tools/dart_probe.cpp", '#include "launcher_profiles.h"\n'))

    def test_ambiguous_basename_fails(self):
        self.assertEqual(1, len(self.messages("hosts/miuihome/a.cpp", '#include "twice.h"\n')))

    def test_dart_layer_stays_host_compilable(self):
        self.assertEqual(1, len(self.messages("dart/a.cpp", "#include <android/log.h>\n")))
        self.assertEqual([], self.messages("dart/a.cpp", "#include <string.h>\n"))
        self.assertEqual([], self.messages("host_runtime/a.cpp", "#include <android/log.h>\n"))

    def test_host_names_stay_out_of_shared_code(self):
        self.assertEqual(1, len(self.messages("host_runtime/a.cpp", "bool MiuiHomeHyosThing();\n")))
        self.assertEqual([], self.messages("host_runtime/a.cpp", "// defined in hosts/miuihome (MiuiHome)\n"))
        self.assertEqual([], self.messages("hosts/miuihome/a.cpp", "bool MiuiHomeHyosThing();\n"))
        self.assertEqual([], self.messages("platform/lsposed_hook_backend.cpp", 'constexpr char kTag[] = "MiuiHomeHyosMadvise";\n'))
        self.assertEqual(1, len(self.messages("platform/other.cpp", 'constexpr char kTag[] = "MiuiHomeHyosMadvise";\n')))

    def test_current_tree_passes(self):
        self.assertEqual([], native_failures())


class HookBoundaryTest(unittest.TestCase):
    def test_units_follow_hook_directories(self):
        self.assertEqual("root", hook_unit(("HookEntry.kt",)))
        self.assertEqual("base", hook_unit(("base", "dex", "DexRuntime.kt")))
        self.assertEqual("rules.systemui", hook_unit(("rules", "systemui", "aod", "AODHooker.kt")))

    def test_infrastructure_and_entry_files_reach_features_only_through_bootstrap(self):
        feature = "import com.takekazex.hypertweak.hook.rules.systemui.aod.AODHooker"
        self.assertEqual([(1, "rules.systemui")], hook_violations("root", feature))
        self.assertEqual([(1, "rules.system")], hook_violations(
            "preferences", "val x = com.takekazex.hypertweak.hook.rules.system.Policy.enabled()"))
        self.assertEqual([(1, "rules")], hook_violations("base", "import com.takekazex.hypertweak.hook.rules.*"))
        self.assertEqual([(1, "bootstrap")], hook_violations(
            "runtime", "import com.takekazex.hypertweak.hook.bootstrap.SystemUiHookPlan"))
        self.assertEqual([], hook_violations("root", "import com.takekazex.hypertweak.hook.bootstrap.ProcessLifecycleHooks"))
        self.assertEqual([], hook_violations("bootstrap", feature))
        self.assertEqual([], hook_violations("runtime", "import com.takekazex.hypertweak.hook.Preferences"))

    def test_feature_families_use_shared_capabilities_or_declared_collaborations(self):
        self.assertEqual([(1, "rules.systemui")], hook_violations(
            "rules.aod", "import com.takekazex.hypertweak.hook.rules.systemui.AODHooker"))
        self.assertEqual([(1, "rules.bluetooth")], hook_violations(
            "rules.shared", "import com.takekazex.hypertweak.hook.rules.bluetooth.AirPodsScope"))
        self.assertEqual([(1, "bootstrap")], hook_violations(
            "rules.camera", "import com.takekazex.hypertweak.hook.bootstrap.SystemUiHookPlan"))
        self.assertEqual([], hook_violations("rules.settings", "import com.takekazex.hypertweak.hook.rules.shared.AirPodsScope"))
        self.assertEqual([], hook_violations("rules.freeform", "import com.takekazex.hypertweak.hook.rules.aicr.AicrCopyDirectAction"))
        self.assertEqual([], hook_violations("rules.systemui", "import com.takekazex.hypertweak.hook.rules.systemui.icon.Duo"))
        self.assertEqual([], hook_violations("rules.camera", "import com.takekazex.hypertweak.hook.base.BaseHooker"))
        self.assertEqual([], hook_violations("rules.camera", "// com.takekazex.hypertweak.hook.rules.systemui.X"))


class IconRendererBoundaryTest(unittest.TestCase):
    icon = ("rules", "systemui", "icon")

    def test_renderers_stay_inside_their_owner(self):
        self.assertEqual([], renderer_violations(self.icon + ("duo", "DuoComposition.kt"), "DuoRenderer.TAG"))
        self.assertEqual([], renderer_violations(self.icon + ("StackedPanelMotion.kt",), "StackedRenderer.x"))
        self.assertEqual([(1, "LeftRenderer")], renderer_violations(
            self.icon + ("duo", "DuoNativeViews.kt"), "LeftRenderer.onDuoOwnershipChanged()"))
        self.assertEqual([(1, "CarrierRenderer")], renderer_violations(
            self.icon + ("SlotMaskApplier.kt",), "import com.takekazex.hypertweak.hook.rules.systemui.icon.carrier.CarrierRenderer"))

    def test_composition_root_comments_and_declared_collaborations_are_allowed(self):
        self.assertEqual([], renderer_violations(("bootstrap", "SystemUiIconPorts.kt"), "LeftRenderer.homeOwnedSlots()"))
        self.assertEqual([], renderer_violations(self.icon + ("SlotMaskApplier.kt",), "// CarrierRenderer owns rows"))
        self.assertEqual([], renderer_violations(("rules", "systemui", "aod", "AodStatusIconHooker.kt"), "DuoRenderer.createAodDuoView(c)"))
        self.assertEqual([(1, "LeftRenderer")], renderer_violations(
            ("rules", "systemui", "aod", "AodStatusIconHooker.kt"), "LeftRenderer.x"))


class HotReloadGuardTest(unittest.TestCase):
    def test_executor_factories_are_rejected(self):
        source = 'val a = 1\nprivate val w = Executors.newSingleThreadExecutor()\n// Executors.newFixedThreadPool(2)\n'
        self.assertEqual([2], executor_violations(source))
        self.assertEqual([], executor_violations("val w = HookExecutors.serial(\"x\")\n"))

    def test_feature_window_scans_are_rejected(self):
        source = ('WindowInspector.getGlobalWindowViews()\n// WindowInspector\n'
                  'Class.forName("android.view.WindowManagerGlobal")\n"com.android.server.wm.WindowManagerGlobalLock"\n')
        self.assertEqual([1, 3], window_scan_violations(source))

    def test_global_kotlinx_dispatchers_are_rejected_but_main_is_allowed(self):
        source = 'scope(Dispatchers.IO)\n/* Dispatchers.Default */\nwithContext(Dispatchers.Main)\nDispatchers . Default\n'
        self.assertEqual([1, 4], dispatcher_violations(source))

    def test_bundled_class_names_reach_reflection_only_through_host_class(self):
        rejected = ('Class.forName("kotlin.Unit", false, loader)\n'
                    'loader.loadClass("androidx.preference.Preference")\n'
                    'if (!p[2].getName().equals("kotlinx.coroutines.CoroutineScope")) return\n'
                    'it.returnType.name == "kotlinx.coroutines.flow.StateFlow"\n'
                    'private fun type(name: String) = Class.forName(name, false, loader)\n'
                    'private Class<?> type(String name) throws Exception { return Class.forName(name, false, loader); }\n')
        self.assertEqual([1, 2, 3, 4, 5, 6], host_name_violations(rejected))
        allowed = ('HostClass.forName("kotlin.Unit", loader)\n'
                   'HostClass.isNamed(type, "kotlinx.coroutines.flow.StateFlow")\n'
                   'Class.forName("com.android.systemui.Dependency", false, loader)\n'
                   'private fun type(name: String) = HostClass.forName(name, loader)\n'
                   '// Class.forName("kotlin.Unit", false, loader)\n'
                   'it.name.startsWith("kotlin.")\n')
        self.assertEqual([], host_name_violations(allowed))
