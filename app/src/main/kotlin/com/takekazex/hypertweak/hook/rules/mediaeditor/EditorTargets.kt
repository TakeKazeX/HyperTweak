package com.takekazex.hypertweak.hook.rules.mediaeditor

import com.takekazex.hypertweak.hook.base.dex.DexContractMembers
import com.takekazex.hypertweak.settings.contract.PlatformSettingsKeys as Keys
import java.lang.reflect.Constructor
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import org.luckypray.dexkit.DexKitBridge
import org.luckypray.dexkit.result.MethodData

internal val editorKeys = listOf(
    Keys.KEY_EDITOR_DEBLUR, Keys.KEY_EDITOR_COMPOSITION, Keys.KEY_EDITOR_AGENT,
    Keys.KEY_EDITOR_IMAGE_VIDEO, Keys.KEY_EDITOR_ID_PHOTO, Keys.KEY_EDITOR_LEGEND,
    Keys.KEY_EDITOR_FILTERS,
)

internal data class ModuleFields(val catalog: Field, val model: Field, val supported: Field)

internal class EditorTargets(
    val gates: Map<String, Method>,
    val callers: List<Method>,
    val filters: List<Constructor<*>>,
    val localMenus: List<Method>,
    val lcc: Method?,
    val modules: ModuleFields?,
) {
    fun encode() = DexContractMembers.encode(
        "menus" to localMenus, "lcc" to lcc,
        "callers" to callers, "filters" to filters, "catalog" to modules?.catalog,
        "model" to modules?.model, "supported" to modules?.supported,
        *editorKeys.map { it to gates[it] }.toTypedArray(),
    )

    companion object {
        fun decode(data: DexContractMembers): EditorTargets {
            val gates = editorKeys.mapNotNull { key -> data.optionalMethod(key)?.let { key to it } }.toMap()
            require(gates.values.all { Modifier.isStatic(it.modifiers) && it.parameterCount == 0 &&
                it.returnType == Boolean::class.javaPrimitiveType })
            val filters = data.executables("filters").map { it as Constructor<*> }
            require(filters.all { deviceListIndex(it.parameterTypes.map { type -> type.name }) != null })
            val modules = if (data.text("catalog").isEmpty()) null else {
                ModuleFields(data.field("catalog"), data.field("model"), data.field("supported"))
            }
            return EditorTargets(gates, data.methods("callers"), filters, data.methods("menus"), data.optionalMethod("lcc"), modules)
        }

        // Both repository DTOs take business, allow and deny lists followed by a time window.
        fun deviceListIndex(types: List<String>): Int? {
            val list = List::class.java.name
            val index = types.indexOf(list)
            if (index < 0 || types.count { it == list } != 3 ||
                types.drop(index).take(5) != listOf(list, list, list, "long", "long")) return null
            return index + 1
        }
    }
}

internal class EditorResolver(private val loader: ClassLoader) {
    // The menu builder and the module registry use the same encoded route/model literals.
    private fun encoded(value: String) = value.map { (it.code xor 0x8be4).toChar() }.joinToString("")
    private fun MethodData.gates() = invokes.filter {
        it.paramCount == 0 && it.returnTypeName == "boolean" && Modifier.isStatic(it.modifiers)
    }.distinctBy { it.descriptor }

    fun scan(bridge: DexKitBridge): EditorTargets? {
        fun find(vararg tags: String) = bridge.findMethod {
            matcher { usingStrings(*tags) }
        }.toList()
        val menu = find(encoded("/deblur/provider"), encoded("/agent/provider")).singleOrNull {
            it.paramTypeNames == listOf(ArrayList::class.java.name) && it.returnTypeName == "void" &&
                it.invokes.any { call -> call.className == "java.util.ListIterator" && call.methodName == "remove" }
        }
        val registry = find(encoded("aigc_image_edgecloud_deblur"), encoded("ai_composition"))
            .singleOrNull { it.methodName == "<clinit>" }
        val options = find("photo_ai_composition").singleOrNull()
        val provider = find("method_is_xm_legend_available", "method_is_id_photo_available")
            .singleOrNull { it.returnTypeName == "android.os.Bundle" }
        val candidates = menu?.gates().orEmpty()
        fun MethodData.calledBy(method: MethodData?) = method?.invokes?.any { it.descriptor == descriptor } == true
        fun MethodData.readsSet() = usingFields.any { it.field.typeName == Set::class.java.name }
        val local = find("filter/leica/sepia.png", "filter/leica/vivid.png")
            .filter { it.returnTypeName == ArrayList::class.java.name && it.paramCount == 0 }
        val cloud = find("leica_support_devices", "portrait_support_devices", "renderType")
            .singleOrNull { it.returnTypeName == "boolean" && it.paramCount == 0 }
        val lcc = local.flatMap { it.gates() }.distinctBy { it.descriptor }.singleOrNull { gate ->
            gate.calledBy(cloud) && gate.calledBy(provider) && local.all { gate.calledBy(it) } &&
                gate.usingFields.any { Modifier.isStatic(it.field.modifiers) }
        }
        val legend = provider?.gates()?.singleOrNull { gate ->
            gate.readsSet() && gate.callers.any { it.className.startsWith("com.miui.mediaeditor.legendary.") }
        }
        val gates = mapOf(
            Keys.KEY_EDITOR_DEBLUR to candidates.singleOrNull {
                it.calledBy(registry) && it.readsSet() && "ro.miui.build.region" in it.usingStrings && "ru" in it.usingStrings
            },
            Keys.KEY_EDITOR_COMPOSITION to candidates.singleOrNull { it.calledBy(registry) && it.calledBy(options) && it.readsSet() },
            Keys.KEY_EDITOR_AGENT to candidates.singleOrNull { it.readsSet() && encoded("com.miui.voiceassist") in it.usingStrings },
            Keys.KEY_EDITOR_ID_PHOTO to candidates.singleOrNull {
                it.readsSet() && it.callers.any { caller -> caller.className.endsWith(".idphoto.CertificatesGuideActivity") }
            },
            Keys.KEY_EDITOR_IMAGE_VIDEO to candidates.singleOrNull {
                it.calledBy(options) && it.readsSet() && it.gates().any { check -> "ro.miui.build.region" in check.usingStrings }
            },
            Keys.KEY_EDITOR_LEGEND to legend,
            Keys.KEY_EDITOR_FILTERS to local.flatMap { it.gates() }.distinctBy { it.descriptor }.singleOrNull { gate ->
                gate.calledBy(cloud) && local.all { gate.calledBy(it) } &&
                    gate.usingFields.any { access -> access.field.typeName == "java.lang.String[]" ||
                        access.field.typeName == "[Ljava.lang.String;" }
            },
        ).mapNotNull { (key, data) -> data?.let { key to it.getMethodInstance(loader) } }.toMap()
        val filters = listOf("photoExtra", "videoExtra").mapNotNull { kind ->
            find("mediaeditor_filter_config_v2", kind).singleOrNull()?.invokes
                ?.filter { it.isConstructor && EditorTargets.deviceListIndex(it.paramTypeNames) != null }
                ?.distinctBy { it.descriptor }?.singleOrNull()?.getConstructorInstance(loader)
        }
        if (gates.isEmpty() && filters.isEmpty()) return null
        val callers = listOfNotNull(menu, options, provider, cloud).map { it.getMethodInstance(loader) }
        return EditorTargets(gates, callers, filters, local.map { it.getMethodInstance(loader) },
            lcc?.getMethodInstance(loader), registry?.let(::moduleFields))
    }

    private fun moduleFields(registry: MethodData): ModuleFields? {
        val list = registry.usingFields.map { it.field }.singleOrNull {
            it.declaredClassName == registry.className && it.typeName == List::class.java.name && Modifier.isStatic(it.modifiers)
        } ?: return null
        val dto = registry.invokes.firstOrNull { it.isConstructor && "modelKey" in it.usingStrings } ?: return null
        val builder = list.readers.singleOrNull { reader ->
            reader.returnTypeName == ArrayList::class.java.name && reader.usingFields.any { it.field.declaredClassName == dto.className }
        } ?: return null
        val reads = builder.usingFields.filter { it.usingType.isRead() }.map { it.field }
            .filter { it.declaredClassName == dto.className }.distinctBy { it.descriptor }
        val model = reads.singleOrNull { it.typeName == String::class.java.name } ?: return null
        val supported = reads.singleOrNull { it.typeName == "boolean" } ?: return null
        return ModuleFields(list.getFieldInstance(loader), model.getFieldInstance(loader), supported.getFieldInstance(loader))
    }
}
