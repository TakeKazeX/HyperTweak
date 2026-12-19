package com.takekazex.hypertweak.hook.rules.system

import com.takekazex.hypertweak.hook.base.dex.DexOperandIndex
import com.takekazex.hypertweak.hook.base.dex.MethodDescriptorCodec
import com.android.tools.smali.dexlib2.iface.Method as DexMethod
import java.lang.reflect.Method
import java.lang.reflect.Modifier

/**
 * HyperCeiler-parity extensions for the force-screenshot switch, narrowed to the Xiaomi OS4
 * framework signatures. Every role is verified against the current services.jar boot image by
 * [ForceScreenshotExtrasResolver]; the resolver never uses a build number, a version table or a
 * fixed code address.
 *
 * The extension is deliberately separate from the core display-capture contract: if one AOSP
 * signature changes, the core screenshot path keeps working and only the extension is rejected.
 */
internal data class ForceScreenshotExtras(
    val isSecureLocked: Method,
    val isSecureLockedCallers: List<Method>,
    val registerScreenCaptureObserver: Method,
    val registerScreenRecordingCallback: Method,
    val virtualDisplayCreators: List<Method>,
    val virtualDisplayLocked: Method,
    val virtualDisplayFlagsIndex: Int,
) {
    companion object {
        fun decode(values: Map<String, String>, loader: ClassLoader): ForceScreenshotExtras? {
            fun method(key: String): Method? = values[key]?.let { MethodDescriptorCodec.method(it, loader) }
            val isSecure = method("isSecureLocked") ?: return null
            val callers = values["isSecureLockedCallers"].orEmpty().lineSequence()
                .filter { it.isNotBlank() }
                .map { MethodDescriptorCodec.method(it, loader) }
                .toList()
            if (callers.any { it == null }) return null
            val callerMethods = callers.filterNotNull()
            val captureObserver = method("registerScreenCaptureObserver") ?: return null
            val recordingCallback = method("registerScreenRecordingCallback") ?: return null
            val creators = values["virtualDisplayCreators"].orEmpty().lineSequence()
                .filter { it.isNotBlank() }
                .map { MethodDescriptorCodec.method(it, loader) }
                .toList()
            if (creators.any { it == null }) return null
            val creatorMethods = creators.filterNotNull()
            val virtualDisplayLocked = method("virtualDisplayLocked") ?: return null
            val flagsIndex = values["virtualDisplayFlagsIndex"]?.toIntOrNull() ?: return null
            if (isSecure.parameterCount != 0 || isSecure.returnType != Boolean::class.javaPrimitiveType ||
                Modifier.isStatic(isSecure.modifiers)) return null
            if (captureObserver.parameterCount != 2 || captureObserver.returnType != Void.TYPE ||
                Modifier.isStatic(captureObserver.modifiers)) return null
            if (recordingCallback.parameterCount != 1 || recordingCallback.returnType != Boolean::class.javaPrimitiveType ||
                Modifier.isStatic(recordingCallback.modifiers)) return null
            if (creatorMethods.isEmpty() || creatorMethods.any { it.returnType != android.os.IBinder::class.java ||
                it.parameterCount < 2 || it.parameterTypes[0] != String::class.java ||
                it.parameterTypes[1] != Boolean::class.javaPrimitiveType }) return null
            if (Modifier.isStatic(virtualDisplayLocked.modifiers) ||
                flagsIndex !in 0 until virtualDisplayLocked.parameterCount ||
                virtualDisplayLocked.parameterTypes[flagsIndex] != Int::class.javaPrimitiveType) return null
            return ForceScreenshotExtras(isSecure, callerMethods, captureObserver, recordingCallback,
                creatorMethods, virtualDisplayLocked, flagsIndex)
        }
    }
}

/**
 * Locates the OS4 Hook targets from the actual services.jar bytecode:
 * - the single WindowState predicate that implements the real secure-window verdict;
 * - the ActivityTaskManagerService observer registration and the WindowManagerService
 *   recording-callback registration (AOSP signatures, no version table);
 * - both DisplayControl virtual-display factories and VirtualDisplayAdapter's locked factory,
 *   including the flags argument position.
 */
internal class ForceScreenshotExtrasResolver(private val dex: DexOperandIndex) {
    private fun key(method: DexMethod): String = DexOperandIndex.descriptor(method)

    fun resolve(): Map<String, String> {
        val secure = findSecureLocked()
        val callers = dex.callers(listOf(key(secure)))
            .filter { it.implementation != null }
            .map { DexOperandIndex.descriptor(it) }
            .distinct()
            .sorted()

        val atm = dex.classDefinition("Lcom/android/server/wm/ActivityTaskManagerService;")
            ?: error("ActivityTaskManagerService missing")
        val captureObserver = atm.methods.singleOrNull { method ->
            method.name == "registerScreenCaptureObserver" &&
                method.parameterTypes.map { it.toString() } ==
                listOf("Landroid/os/IBinder;", "Landroid/app/IScreenCaptureObserver;") &&
                method.returnType == "V"
        } ?: error("Screen-capture observer registration missing or ambiguous")

        val wm = dex.classDefinition("Lcom/android/server/wm/WindowManagerService;")
            ?: error("WindowManagerService missing")
        val recordingCallback = wm.methods.singleOrNull { method ->
            method.name == "registerScreenRecordingCallback" &&
                method.parameterTypes.map { it.toString() } ==
                listOf("Landroid/window/IScreenRecordingCallback;") &&
                method.returnType == "Z"
        } ?: error("Screen-recording callback registration missing or ambiguous")

        val displayControl = dex.classDefinition("Lcom/android/server/display/DisplayControl;")
            ?: error("DisplayControl missing")
        val creators = displayControl.methods.filter { method ->
            method.name == "createVirtualDisplay" && (method.accessFlags and 0x8) != 0 &&
                method.returnType == "Landroid/os/IBinder;" && method.parameterTypes.size >= 2 &&
                method.parameterTypes[0].toString() == "Ljava/lang/String;" &&
                method.parameterTypes[1].toString() == "Z"
        }.sortedBy { it.parameterTypes.size }
        check(creators.isNotEmpty()) { "Virtual-display factories missing" }

        val adapter = dex.classDefinition("Lcom/android/server/display/VirtualDisplayAdapter;")
            ?: error("VirtualDisplayAdapter missing")
        val locked = adapter.methods.filter { method ->
            (method.accessFlags and 0x8) == 0 &&
                method.returnType == "Lcom/android/server/display/DisplayDevice;" &&
                method.parameterTypes.size == 8 &&
                method.parameterTypes[0].toString() == "Landroid/hardware/display/IVirtualDisplayCallback;" &&
                method.parameterTypes[1].toString() == "Landroid/media/projection/IMediaProjection;" &&
                method.parameterTypes[2].toString() == "I" &&
                method.parameterTypes[5].toString() == "Landroid/view/Surface;" &&
                method.parameterTypes[7].toString() == "Landroid/hardware/display/VirtualDisplayConfig;"
        }.singleOrNull() ?: error("Locked virtual-display factory missing or ambiguous")
        val flagsIndex = locked.parameterTypes.indices.lastOrNull {
            locked.parameterTypes[it].toString() == "I"
        } ?: error("Virtual-display flags argument missing")
        check(flagsIndex in 3 until locked.parameterTypes.size - 1) { "Virtual-display flags position changed" }

        return linkedMapOf(
            "isSecureLocked" to key(secure),
            "isSecureLockedCallers" to callers.joinToString("\n"),
            "registerScreenCaptureObserver" to DexOperandIndex.descriptor(captureObserver),
            "registerScreenRecordingCallback" to DexOperandIndex.descriptor(recordingCallback),
            "virtualDisplayCreators" to creators.joinToString("\n") { DexOperandIndex.descriptor(it) },
            "virtualDisplayLocked" to DexOperandIndex.descriptor(locked),
            "virtualDisplayFlagsIndex" to flagsIndex.toString(),
        )
    }

    private fun findSecureLocked(): DexMethod {
        val window = dex.classDefinition("Lcom/android/server/wm/WindowState;")
            ?: error("WindowState missing")
        val method = window.methods.singleOrNull {
            it.name == "isSecureLocked" && it.parameterTypes.isEmpty() && it.returnType == "Z" &&
                it.implementation != null
        } ?: error("WindowState secure predicate missing or ambiguous")
        val code = dex.code(method)
        check(code.reads.any { it.definingClass == "Landroid/view/WindowManager\$LayoutParams;" &&
            it.name == "flags" && it.type == "I" }) { "WindowState secure predicate does not read FLAG_SECURE" }
        check(code.calls.any { it.method.definingClass == "Lcom/android/server/wm/WindowManagerService;" &&
            it.method.name == "getDisableSecureWindows" }) { "WindowState secure predicate lost the global switch" }
        check(code.calls.any { it.method.name == "shouldBlockScreenCaptureForApp" } &&
            code.calls.any { it.method.name == "isScreenCaptureAllowed" }) {
            "WindowState secure predicate lost the sensitive-content/device-policy checks"
        }
        return method
    }
}
