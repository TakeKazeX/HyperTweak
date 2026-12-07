package com.takekazex.hypertweak.hook.rules.backgesture

import android.os.Looper
import com.takekazex.hypertweak.hook.base.dex.DexContractMembers
import com.takekazex.hypertweak.hook.base.dex.DexFeature
import com.takekazex.hypertweak.hook.base.dex.DexRuntime
import java.io.File
import java.lang.reflect.Method
import org.luckypray.dexkit.DexKitBridge

/** Upstream graph queries borrow the shared backend, persist contracts and finish on the worker. */
internal object BackGestureDexQueries {
    fun interface Query<T> {
        @Throws(Throwable::class)
        fun resolve(bridge: DexKitBridge): T
    }

    @JvmStatic
    @Throws(Throwable::class)
    fun <T> query(path: String, query: Query<T>): T {
        check(Looper.myLooper() != Looper.getMainLooper()) { "Back gesture DEX preparation requires a worker" }
        return requireNotNull(DexRuntime.query(path, "backgesture.upstream0130") { query.resolve(it) })
    }

    /**
     * Resolves and caches a list of [Method] contracts for [apkPath] under [featureId].
     *
     * Warm launches decode the descriptors from [cacheDir] without opening `libdexkit.so`; cold
     * launches or OTA updates run [query] once on the background worker and persist the result.
     */
    @JvmStatic
    @Throws(Throwable::class)
    fun resolveMethods(
        featureId: String,
        apkPath: String,
        cacheDir: File?,
        classLoader: ClassLoader,
        query: Query<List<Method>>,
    ): List<Method> {
        check(Looper.myLooper() != Looper.getMainLooper()) { "Back gesture DEX preparation requires a worker" }
        val feature = object : DexFeature {
            override val id = featureId
            override val schema = 1
        }
        val resolved = DexRuntime.resolve(
            feature = feature,
            apkPath = apkPath,
            cacheDir = cacheDir,
            compute = { session ->
                val methods = session.dexKit { bridge -> query.resolve(bridge) }
                    ?.takeIf { it.isNotEmpty() }
                    ?: return@resolve emptyMap()
                DexContractMembers.encode("methods" to methods)
            },
            decode = { values, _ ->
                if (values.isEmpty()) null
                else DexContractMembers(values, classLoader).methods("methods")
                    .takeIf { it.isNotEmpty() }
            },
        )
        return resolved ?: throw IllegalStateException("Back gesture DEX contract unavailable: $featureId")
    }
}
