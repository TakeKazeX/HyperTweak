package com.takekazex.hypertweak.hook.rules.flip

import com.takekazex.hypertweak.hook.base.dex.DexFeature
import com.takekazex.hypertweak.hook.base.dex.DexOperandIndex

/**
 * FlipHome's outer-screen app allow list. One method of the launcher's app model asks the
 * `continuity` service for the `app_intercept_component_allowlist` (components) and the
 * `app_intercept_allowlist` (packages) and fills two `Set` fields with them. A second method of the
 * same class filters each user's launcher activities into the "can add" map: an activity that is in
 * neither set is logged as an invalid app and dropped.
 */
internal object FlipHomeAllAppsContract : DexFeature {
    override val id = "fliphome.outer_screen_all_apps"
    override val schema = 2

    const val PACKAGES = "app_intercept_allowlist"
    const val COMPONENTS = "app_intercept_component_allowlist"
    const val INVALID = " is invalid app!"
    private const val SET = "Ljava/util/Set;"
    private const val SET_ADD = "Ljava/util/Set;->add(Ljava/lang/Object;)Z"
    private const val UNFLATTEN = "Landroid/content/ComponentName;->unflattenFromString(Ljava/lang/String;)Landroid/content/ComponentName;"
    private const val STATIC = 0x8

    /**
     * Roles: `loader` (fills both sets, `(Z)Z`, the argument forces a reload), `packages` (the
     * package-name set field), `filter` (`(List, UserHandle)V`, builds the "can add" map) and
     * `reload` (`()HashMap`, the full refresh that clears the map and forces the loader).
     */
    fun resolve(index: DexOperandIndex): Map<String, String> {
        val loader = index.strings(PACKAGES, COMPONENTS).single { method ->
            method.accessFlags and STATIC == 0 && method.returnType == "Z" &&
                method.parameterTypes.map(CharSequence::toString) == listOf("Z")
        }
        val owner = loader.definingClass
        // Both sets are filled with Set.add on an owner field; the component set receives parsed
        // ComponentNames, the package set receives the service's strings unchanged.
        val adds = index.code(loader).calls.filter { DexOperandIndex.descriptor(it.method) == SET_ADD }
            .mapNotNull { site ->
                val field = (site.arguments.getOrNull(0) as? DexOperandIndex.Value.Field)?.field
                    ?.takeIf { it.definingClass == owner && it.type == SET } ?: return@mapNotNull null
                val element = site.arguments.getOrNull(1) as? DexOperandIndex.Value.Call
                field to (element != null && DexOperandIndex.descriptor(element.method) == UNFLATTEN)
            }
        check(adds.map { it.first }.distinct().size == 2) { "allow list loader does not fill two owner sets" }
        val packages = adds.filterNot { it.second }.map { it.first }.distinct().single()
        check(adds.any { it.second && it.first != packages }) { "component set is not filled from parsed names" }

        val filter = index.strings(INVALID).single { method ->
            method.definingClass == owner && method.accessFlags and STATIC == 0 && method.returnType == "V" &&
                method.parameterTypes.map(CharSequence::toString) == listOf("Ljava/util/List;", "Landroid/os/UserHandle;")
        }
        check(packages in index.code(filter).reads) { "filter does not consult the package set" }
        val loaderKey = DexOperandIndex.descriptor(loader)
        val reload = index.declared(owner).single { method ->
            method.accessFlags and STATIC == 0 && method.parameterTypes.isEmpty() &&
                method.returnType == "Ljava/util/HashMap;" &&
                index.code(method).calls.any { DexOperandIndex.descriptor(it.method) == loaderKey }
        }
        return mapOf(
            "loader" to DexOperandIndex.descriptor(loader),
            "packages" to com.takekazex.hypertweak.hook.base.dex.MethodDescriptorCodec.descriptor(packages),
            "filter" to DexOperandIndex.descriptor(filter),
            "reload" to DexOperandIndex.descriptor(reload),
        )
    }
}
