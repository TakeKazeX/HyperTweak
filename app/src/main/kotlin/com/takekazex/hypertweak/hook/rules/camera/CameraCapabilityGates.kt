package com.takekazex.hypertweak.hook.rules.camera

import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.takekazex.hypertweak.hook.base.dex.DexOperandIndex

/** Bytecode contracts of the capability gates in [CameraCapabilityHooker]; each list must be unique. */
internal object CameraCapabilityGates {
    /** Picture-style generation; 2 and above selects the filter panel with the colour pad. */
    fun styleVersion(dex: DexOperandIndex): List<Method> =
        dex.strings("camera.feature.styleVersion").filter { it.returnType == "I" && it.parameterTypes.isEmpty() }

    /** `static boolean(CameraCapabilities)`: whether depth expansion also covers the main camera. */
    fun wideDepthExpand(dex: DexOperandIndex): List<Method> =
        dex.strings("isSupportDepthExpandForWide : ").filter {
            it.returnType == "Z" && it.parameterTypes.size == 1 && isStatic(it)
        }

    /**
     * The smart-scene bit mask: the only `int()` of the capabilities type read by the scene
     * component's static per-mode checks. Bit 0 is photo, bit 2 is video. Camera 6.8 dropped the
     * per-mode bits, so nothing resolves there and the host decides.
     */
    fun smartSceneMask(dex: DexOperandIndex): List<MethodReference> {
        val capabilities = wideDepthExpand(dex).singleOrNull()?.parameterTypes?.single()?.toString()
            ?: return emptyList()
        return dex.strings("ComponentRunningSmartScene")
            .filter { it.name == "getTag" }
            .flatMap { dex.declared(it.definingClass) }
            .filter { isStatic(it) && it.returnType == "Z" && it.parameterTypes.map(CharSequence::toString) == listOf("I") }
            .flatMap { dex.code(it).calls }.map { it.method }
            .filter { DexOperandIndex.isInstanceGetter(it, capabilities, "I") }
            .distinctBy(DexOperandIndex::descriptor)
    }

    private fun isStatic(method: Method) = AccessFlags.STATIC.isSet(method.accessFlags)
}
