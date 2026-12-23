package com.reelguard.core.checkpoint

/**
 * Proof that the PIN and the commitment checkpoint were completed for [approvedMinutes].
 * The constructor is internal so that no code outside this module can skip the checkpoint.
 */
class CheckpointPass internal constructor(val approvedMinutes: Int)

/**
 * The user's own checkpoint, written during setup.
 *
 * @param ambition what they want their attention for, in their words.
 * @param task a small commitment to do before raising the limit, e.g. "Read 5 pages".
 * @param taskMinutes how long the task takes; 0 means reflection and pause only.
 */
data class CheckpointSettings(
    val ambition: String,
    val task: String,
    val taskMinutes: Int,
) {
    val requiresTask: Boolean get() = task.isNotBlank() && taskMinutes > 0

    /** True when switching to [other] would make raising the limit easier. */
    fun isWeakenedBy(other: CheckpointSettings): Boolean =
        (requiresTask && !other.requiresTask) || other.taskMinutes < taskMinutes

    companion object {
        const val MAX_TASK_MINUTES = 60
    }
}

/** Progress of one attempt to raise the limit. Timestamps are wall-clock so they survive restarts. */
data class CheckpointProgress(
    val requestedMinutes: Int,
    val pinVerified: Boolean = false,
    val taskStartedAtMillis: Long? = null,
    val taskConfirmed: Boolean = false,
    val reflection: String = "",
    val pauseStartedAtMillis: Long? = null,
)

object CheckpointRules {
    const val MIN_REFLECTION_CHARS = 20
    const val BASE_PAUSE_SECONDS = 15
    const val MAX_PAUSE_SECONDS = 180

    /**
     * A short, growing pause. Repeated requests on the same day wait longer, plus any extra pause
     * suggested by adaptive analysis. Never more than three minutes: a checkpoint, not a punishment.
     */
    fun pauseSeconds(priorRequestsToday: Int, adaptiveExtraSeconds: Int): Int {
        val repeatExtra = (priorRequestsToday.coerceAtLeast(0) * 30).coerceAtMost(120)
        val adaptive = adaptiveExtraSeconds.coerceIn(0, 120)
        return (BASE_PAUSE_SECONDS + repeatExtra + adaptive).coerceAtMost(MAX_PAUSE_SECONDS)
    }

    fun reflectionAccepted(text: String): Boolean = text.trim().length >= MIN_REFLECTION_CHARS

    fun taskRemainingMillis(settings: CheckpointSettings, progress: CheckpointProgress, nowMillis: Long): Long {
        if (!settings.requiresTask) return 0
        val total = settings.taskMinutes * 60_000L
        val started = progress.taskStartedAtMillis ?: return total
        return (total - (nowMillis - started)).coerceIn(0, total)
    }

    fun taskComplete(settings: CheckpointSettings, progress: CheckpointProgress, nowMillis: Long): Boolean =
        !settings.requiresTask ||
            (progress.taskConfirmed && taskRemainingMillis(settings, progress, nowMillis) == 0L)

    fun pauseRemainingMillis(progress: CheckpointProgress, pauseSeconds: Int, nowMillis: Long): Long {
        val total = pauseSeconds * 1000L
        val started = progress.pauseStartedAtMillis ?: return total
        return (total - (nowMillis - started)).coerceIn(0, total)
    }

    /** Returns a pass only when every step is genuinely complete. */
    fun tryPass(
        settings: CheckpointSettings,
        progress: CheckpointProgress,
        pauseSeconds: Int,
        nowMillis: Long,
    ): CheckpointPass? {
        if (!progress.pinVerified) return null
        if (!taskComplete(settings, progress, nowMillis)) return null
        if (!reflectionAccepted(progress.reflection)) return null
        if (pauseRemainingMillis(progress, pauseSeconds, nowMillis) > 0) return null
        return CheckpointPass(progress.requestedMinutes)
    }
}
