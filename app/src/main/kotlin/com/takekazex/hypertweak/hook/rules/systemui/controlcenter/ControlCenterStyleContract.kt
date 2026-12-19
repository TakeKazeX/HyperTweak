package com.takekazex.hypertweak.hook.rules.systemui.controlcenter

import com.takekazex.hypertweak.hook.base.dex.DexOperandIndex
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

/**
 * Structural contract for SystemUI's control-center style lock.
 *
 * `ControlCenterSettingsRepositoryImpl.<init>` reads `config_use_control_panel_setting_default`
 * and `use_control_panel`, and stores the device lock in its single boolean instance field
 * (`forceUseControlCenter`). Its `emit(Object, Continuation)` collector reads both the outer
 * repository reference and that boolean field on every `use_control_panel` change.
 */
internal class ControlCenterStyleContract private constructor(
    val constructor: MethodReference,
    val forceField: FieldReference,
    val mapEmit: MethodReference,
    val mapOwnerField: FieldReference,
) {
    companion object {
        private const val KEY_DEFAULT = "config_use_control_panel_setting_default"
        private const val KEY_USE_CONTROL_PANEL = "use_control_panel"
        private val EMIT_PARAMS = listOf("Ljava/lang/Object;", "Lkotlin/coroutines/Continuation;")

        fun resolve(index: DexOperandIndex): ControlCenterStyleContract? {
            val matches = index.strings(KEY_DEFAULT, KEY_USE_CONTROL_PANEL)
                .filter { it.name == "<init>" }
                .mapNotNull { init ->
                    val owner = init.definingClass
                    val forceField = index.code(init).writes.map { it.first }
                        .filter { it.definingClass == owner && it.type == "Z" }
                        .distinctBy { it.name }
                        .singleOrNull() ?: return@mapNotNull null

                    val emitMatches = index.strings(KEY_USE_CONTROL_PANEL)
                        .filter { method ->
                            method.name == "emit" &&
                                method.parameterTypes == EMIT_PARAMS &&
                                method.returnType == "Ljava/lang/Object;"
                        }
                        .mapNotNull { emit ->
                            val reads = index.code(emit).reads
                            val readsForce = reads.any {
                                it.definingClass == owner && it.name == forceField.name && it.type == "Z"
                            }
                            if (!readsForce) return@mapNotNull null
                            val ownerField = reads
                                .filter { it.definingClass == emit.definingClass && it.type == owner }
                                .distinctBy { it.name }
                                .singleOrNull() ?: return@mapNotNull null
                            emit to ownerField
                        }
                    val (mapEmit, mapOwnerField) = emitMatches.singleOrNull() ?: return@mapNotNull null
                    ControlCenterStyleContract(init, forceField, mapEmit, mapOwnerField)
                }
            return matches.singleOrNull()
        }
    }
}
