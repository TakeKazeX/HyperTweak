package com.takekazex.hypertweak.hook.rules.joyose

import android.os.Message
import com.takekazex.hypertweak.hook.Preferences
import com.takekazex.hypertweak.hook.base.InstallPolicy
import com.takekazex.hypertweak.hook.base.StaticHooker
import com.takekazex.hypertweak.hook.base.dex.DexRuntime
import com.takekazex.hypertweak.hook.runtime.settings.hookSetting
import com.takekazex.hypertweak.settings.contract.GameEnhanceCutoffs
import com.takekazex.hypertweak.settings.contract.GameEnhanceKeys
import com.takekazex.hypertweak.util.logging.DebugLog
import java.lang.reflect.Method

/**
 * Per-game overrides for Joyose's frame interpolation and super-resolution path:
 * - replaces the body temperature at which enhancement turns off (`game_enhance_cutoffs`);
 * - raises the 40→120 fallback (`OTHER`) to 60→120 (`game_enhance_double_rate_games`).
 *
 * Joyose repeats the temperature check every 10 seconds and reads the thresholds each time, so
 * changing or removing a cutoff, and retiring this generation, take effect at the next check.
 * Games without their own entry share one config object: its arrays are copied, never written.
 * Only the last level stops the enhancement; earlier levels, balanced mode, the display chip's
 * own limit and power saving stay native. The 60→120 input override rewrites `DynamicFPS` and the
 * `DUALDPU_GAMEMEMC` command per call, taking effect on the next enhancement start.
 */
internal object GameEnhanceCutoffHooker : StaticHooker() {
    private const val TAG = "GameEnhanceCutoff"

    private val cutoffs by hookSetting(emptyMap<String, Int>()) {
        GameEnhanceCutoffs.parse(Preferences.getString(GameEnhanceKeys.KEY_CUTOFFS))
    }
    private val doubleRateGames by hookSetting(emptySet<String>()) {
        Preferences.getStringSet(GameEnhanceKeys.KEY_DOUBLE_RATE_GAMES)
    }

    override val installPolicy = InstallPolicy.WHEN_ENABLED
    override fun isFeatureEnabled() = cutoffs.isNotEmpty() || doubleRateGames.isNotEmpty()

    private data class Targets(
        val close: Method,
        val recover: Method,
        val checks: List<Method>,
        val doubleRate: DoubleRate?,
    )

    private data class DoubleRate(val dfpsWriter: Method, val commandSender: Method)

    /** Cutoff of the game whose check is running on this thread. */
    private val checking = ThreadLocal<Int>()

    override fun onHook() {
        val apk = hookParam.appInfo?.sourceDir ?: return
        prepareDexTargets(TAG, resolve = {
            val index = DexRuntime.operands(apk)
            val contract = GameEnhanceContract.resolve(index) ?: return@prepareDexTargets null
            Targets(
                close = index.method(contract.close, classLoader) ?: return@prepareDexTargets null,
                recover = index.method(contract.recover, classLoader) ?: return@prepareDexTargets null,
                checks = contract.checks.map { index.method(it, classLoader) ?: return@prepareDexTargets null },
                doubleRate = contract.doubleRate?.let {
                    DoubleRate(
                        dfpsWriter = index.method(it.dfpsWriter, classLoader) ?: return@let null,
                        commandSender = index.method(it.commandSender, classLoader) ?: return@let null,
                    )
                },
            )
        }) { targets ->
            targets.checks.forEach { check ->
                // The getters are small enough for ART to inline into the check.
                if (!deoptimize(check)) DebugLog.w(TAG, "caller stays optimized: $check")
                check.hook("game_enhance_check") {
                    intercept { chain ->
                        val game = (chain.args.firstOrNull() as? Message)?.obj as? String
                        val cutoff = if (generationRetired) null else cutoffs[game]
                        if (cutoff == null) return@intercept chain.proceed()
                        checking.set(cutoff)
                        try {
                            chain.proceed()
                        } finally {
                            checking.remove()
                        }
                    }
                }
            }
            replaceLast(targets.close, "game_enhance_close", GameEnhanceCutoffs::closeAt)
            replaceLast(targets.recover, "game_enhance_recover", GameEnhanceCutoffs::recoverAt)
            targets.doubleRate?.let(::hookDoubleRate)
                ?: DebugLog.w(TAG, "60->120 targets not resolved; input rate stays native")
            DebugLog.hookRegistered(TAG, "game enhancement cutoff ready")
        }
    }

    private fun hookDoubleRate(targets: DoubleRate) {
        targets.dfpsWriter.hook("game_enhance_dfps") {
            before { param ->
                if (generationRetired) return@before
                val game = param.args.getOrNull(1) as? String ?: return@before
                if (game !in doubleRateGames) return@before
                val dfps = param.args.getOrNull(2) as? Float ?: return@before
                val reason = param.args.getOrNull(3) as? Int ?: return@before
                val raised = GameEnhanceCutoffs.raiseDfps(dfps, reason)
                if (raised != dfps) {
                    DebugLog.i(TAG, "double-rate dfps $game: $dfps -> $raised (reason=$reason)")
                    param.args[2] = raised
                }
            }
        }
        targets.commandSender.hook("game_enhance_cmd") {
            before { param ->
                if (generationRetired) return@before
                val game = param.args.getOrNull(1) as? String ?: return@before
                if (game !in doubleRateGames) return@before
                val command = param.args.getOrNull(2) as? String ?: return@before
                val raised = GameEnhanceCutoffs.raiseCommandInputFps(command)
                if (raised != command) {
                    DebugLog.i(TAG, "double-rate cmd $game: $command -> $raised")
                    param.args[2] = raised
                }
            }
        }
    }

    private fun replaceLast(getter: Method, id: String, threshold: (Int) -> Float) {
        getter.hook(id) {
            after { param ->
                val cutoff = checking.get() ?: return@after
                val native = param.result as? FloatArray ?: return@after
                val replaced = native.copyOf()
                replaced[replaced.lastIndex] = threshold(cutoff)
                DebugLog.d(TAG) { "$id ${native.contentToString()} -> ${replaced.contentToString()}" }
                param.result = replaced
            }
        }
    }
}
