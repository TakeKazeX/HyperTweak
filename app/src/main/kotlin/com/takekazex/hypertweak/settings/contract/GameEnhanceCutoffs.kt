package com.takekazex.hypertweak.settings.contract

/** Per-game body temperature at which Joyose turns frame interpolation and super-resolution off. */
object GameEnhanceCutoffs {
    /** Stored instead of a temperature: body heat never turns the enhancement off. */
    const val NEVER = 0

    /** What Xiaomi's config uses for games without their own entry, in performance mode. */
    const val DEFAULT = 45
    val RANGE = 43..50

    /** Enhancement comes back this far below the cutoff, as in Xiaomi's own entries. */
    const val RECOVERY_GAP = 2

    /** `DynamicFPS` cap used by Joyose's own 60→120 entries (e.g. `61#120#60,120,...`). */
    const val DOUBLE_RATE_DFPS = 61f

    /** `MiDFUtils` reason code for NovaTek frame interpolation / super-resolution. */
    const val REASON_ENHANCE_DFPS = 4

    private val inputFpsPattern = Regex("""\bInputFPS:(\d+)\b""")

    fun parse(value: String): Map<String, Int> = value.split(';').mapNotNull { entry ->
        val pkg = entry.substringBeforeLast(':', "")
        val cutoff = entry.substringAfterLast(':').toIntOrNull() ?: return@mapNotNull null
        if (pkg.isEmpty() || cutoff != NEVER && cutoff !in RANGE) null else pkg to cutoff
    }.toMap()

    fun format(cutoffs: Map<String, Int>): String =
        cutoffs.entries.sortedBy { it.key }.joinToString(";") { "${it.key}:${it.value}" }

    fun closeAt(cutoff: Int): Float = if (cutoff == NEVER) Float.MAX_VALUE else cutoff.toFloat()

    fun recoverAt(cutoff: Int): Float = if (cutoff == NEVER) Float.MAX_VALUE else (cutoff - RECOVERY_GAP).toFloat()

    fun raiseDfps(dfps: Float, reason: Int): Float =
        if (reason == REASON_ENHANCE_DFPS && dfps > 0f && dfps < DOUBLE_RATE_DFPS) DOUBLE_RATE_DFPS else dfps

    /** Raises `InputFPS` to 60 for 120 Hz MEMC commands while leaving other fields untouched. */
    fun raiseCommandInputFps(command: String): String {
        if (!command.contains("TargetFPS:120") || !command.contains("MEMC:1")) return command
        return inputFpsPattern.replace(command) { match ->
            val current = match.groupValues[1].toIntOrNull() ?: return@replace match.value
            if (current in 1 until 60) "InputFPS:60" else match.value
        }
    }
}
