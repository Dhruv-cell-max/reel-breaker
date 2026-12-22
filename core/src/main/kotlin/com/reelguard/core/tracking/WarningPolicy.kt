package com.reelguard.core.tracking

enum class WarningLevel { FIRST, FINAL }

/** Two gentle thresholds, each shown at most once per daily cycle. */
data class WarningPolicy(
    val firstPercent: Int = 80,
    val finalPercent: Int = 95,
) {
    fun thresholdMillis(level: WarningLevel, allowanceMillis: Long): Long = when (level) {
        WarningLevel.FIRST -> allowanceMillis * firstPercent / 100
        WarningLevel.FINAL -> allowanceMillis * finalPercent / 100
    }

    /**
     * The warning that should be shown now, if any. If usage jumped past both thresholds only the
     * final warning is shown. Nothing is due once the allowance is exhausted (restriction takes over).
     */
    fun dueLevel(state: CycleState): WarningLevel? = when {
        state.isExhausted -> null
        state.usedMillis >= thresholdMillis(WarningLevel.FINAL, state.allowanceMillis) ->
            WarningLevel.FINAL.takeUnless { state.warned95 }
        state.usedMillis >= thresholdMillis(WarningLevel.FIRST, state.allowanceMillis) ->
            WarningLevel.FIRST.takeUnless { state.warned80 }
        else -> null
    }
}
