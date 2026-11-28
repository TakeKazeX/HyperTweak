package com.takekazex.hypertweak.hook.rules.shared

import org.luckypray.dexkit.result.MethodData
import java.lang.reflect.Executable

/**
 * Callers that may have inlined a small hook target. ART can inline a short factory or setter
 * into its callers, which then bypass the hook; deoptimizing those callers restores the call.
 * [depth] > 1 follows callers of callers, for targets reached through an equally small wrapper.
 */
internal object InliningCallers {
    fun of(target: MethodData, loader: ClassLoader, depth: Int = 1): List<Executable> {
        val found = LinkedHashMap<String, Executable>()
        var frontier = listOf(target)
        repeat(depth) {
            frontier = frontier.flatMap { it.callers }.filter { caller ->
                if (caller.isStaticInitializer || caller.descriptor in found) return@filter false
                val executable = runCatching {
                    if (caller.isConstructor) caller.getConstructorInstance(loader) else caller.getMethodInstance(loader)
                }.getOrNull() ?: return@filter false
                found[caller.descriptor] = executable
                true
            }
        }
        return found.values.toList()
    }

    /** The single candidate whose reflected method passes [valid], with its DexKit data. */
    fun unique(candidates: List<MethodData>, loader: ClassLoader, valid: (java.lang.reflect.Method) -> Boolean):
        Pair<java.lang.reflect.Method, MethodData>? =
        candidates.mapNotNull { data ->
            runCatching { data.getMethodInstance(loader) }.getOrNull()?.takeIf(valid)?.let { it to data }
        }.singleOrNull()
}
