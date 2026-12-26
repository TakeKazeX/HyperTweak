package com.takekazex.hypertweak.hook.rules.joyose

import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.takekazex.hypertweak.hook.base.dex.DexOperandIndex

/**
 * Joyose's temperature check for frame interpolation and super-resolution.
 *
 * The obfuscated config model prints its fields with readable labels, which identify the
 * performance-mode arrays. Their getters are read only by the handlers that run the check.
 */
internal class GameEnhanceContract private constructor(
    val close: Method,
    val recover: Method,
    /** `Handler.handleMessage` of each enhancement backend; the message carries the game's package. */
    val checks: List<Method>,
    /** Null unless both halves resolve: the game's cap and the chip's input rate must agree. */
    val doubleRate: DoubleRate?,
) {
    class DoubleRate(
        /** `MiDFUtils` writer that persists `<pkg> <dfps>` for `DynamicFPS`. */
        val dfpsWriter: Method,
        /** NovaTek helper that sends the `DUALDPU_GAMEMEMC` command string to the display chip. */
        val commandSender: Method,
    )

    companion object {
        private const val CLOSE_LABEL = ", tgameThresholds="
        private const val RECOVER_LABEL = ", tgameRecoveryThresholds="
        private const val DFPS_PATH = "/data/system/mcd/df"
        private const val DFPS_TAG = "SmartPhoneTag_MiDFUtils"
        private const val CMD_PREFIX = "\"Category:0,"
        private const val CMD_INPUT_FPS = "InputFPS"
        private const val APPEND = "Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;"
        private const val FLOATS_TO_STRING = "Ljava/util/Arrays;->toString([F)Ljava/lang/String;"

        private val DFPS_WRITER_PARAMS = listOf("Landroid/content/Context;", "Ljava/lang/String;", "F", "I")
        private val CMD_SENDER_PARAMS = listOf("Landroid/content/Context;", "Ljava/lang/String;", "Ljava/lang/String;", "I")

        fun resolve(index: DexOperandIndex): GameEnhanceContract? {
            val print = index.strings(CLOSE_LABEL, RECOVER_LABEL).singleOrNull { it.name == "toString" } ?: return null
            val fields = labelledArrays(index, print)
            val close = getter(index, fields[CLOSE_LABEL] ?: return null) ?: return null
            val recover = getter(index, fields[RECOVER_LABEL] ?: return null) ?: return null
            val checks = index.callers(listOf(DexOperandIndex.descriptor(close)))
            val recoverReaders = index.callers(listOf(DexOperandIndex.descriptor(recover)))
            val sameReaders = checks.map(DexOperandIndex::descriptor).toSet() ==
                recoverReaders.map(DexOperandIndex::descriptor).toSet()
            if (checks.isEmpty() || !sameReaders || !checks.all(::isMessageHandler)) return null
            return GameEnhanceContract(close, recover, checks, doubleRate(index))
        }

        private fun doubleRate(index: DexOperandIndex): DoubleRate? {
            val dfpsWriter = uniqueMethod(index, DFPS_PATH, DFPS_TAG, DFPS_WRITER_PARAMS) ?: return null
            val commandSender = uniqueMethod(index, CMD_PREFIX, CMD_INPUT_FPS, CMD_SENDER_PARAMS) ?: return null
            return DoubleRate(dfpsWriter, commandSender)
        }

        private fun uniqueMethod(
            index: DexOperandIndex,
            anchor: String,
            classTag: String,
            params: List<String>,
        ): Method? {
            val owners = index.strings(anchor).map { it.definingClass }.toSet()
            val tagged = index.strings(classTag).map { it.definingClass }.toSet()
            val owner = owners.intersect(tagged).singleOrNull() ?: return null
            return index.declared(owner).singleOrNull { method ->
                method.returnType == "V" && method.parameterTypes.map(CharSequence::toString) == params
            }
        }

        /** The float array printed right after each label. */
        private fun labelledArrays(index: DexOperandIndex, print: Method): Map<String, FieldReference> {
            var label: String? = null
            return buildMap {
                index.code(print).calls.forEach { call ->
                    when (DexOperandIndex.descriptor(call.method)) {
                        APPEND -> (call.arguments.getOrNull(1) as? DexOperandIndex.Value.Text)?.let { label = it.text }
                        FLOATS_TO_STRING -> {
                            val field = (call.arguments.firstOrNull() as? DexOperandIndex.Value.Field)?.field
                            if (field != null) label?.let { put(it, field) }
                        }
                    }
                }
            }
        }

        private fun getter(index: DexOperandIndex, field: FieldReference): Method? =
            index.declared(field.definingClass).singleOrNull { method ->
                method.returnType == "[F" && method.parameterTypes.isEmpty() &&
                    index.code(method).reads.singleOrNull()?.name == field.name
            }

        private fun isMessageHandler(method: Method) = method.name == "handleMessage" && method.returnType == "V" &&
            method.parameterTypes.map(CharSequence::toString) == listOf("Landroid/os/Message;")
    }
}
