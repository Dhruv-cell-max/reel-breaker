package com.reelguard.core.stats

import java.time.LocalDate
import kotlin.math.roundToInt

/** One day of history as recorded on the device. */
data class DayUsage(
    val date: LocalDate,
    val usedMillis: Long,
    val allowanceMillis: Long,
    val limitReached: Boolean,
    /** Whether the tracking service was running at any point that day. */
    val protectionSeen: Boolean,
    val sessions: Int = 0,
    val longestSessionMillis: Long = 0,
    val blockedAttempts: Int = 0,
    val warned80: Boolean = false,
    val warned95: Boolean = false,
) {
    /** Days without any tracking are unknown, not zero. */
    val hasData: Boolean get() = protectionSeen || usedMillis > 0
}

enum class ChangeType {
    INITIAL,
    REDUCTION,
    INCREASE,
    SCHEDULED_INCREASE,
    CANCELLED_INCREASE,
    SUGGESTION_REDUCTION,
}

data class AllowanceChange(
    val date: LocalDate,
    val atMillis: Long,
    val fromMinutes: Int?,
    val toMinutes: Int,
    val type: ChangeType,
    val effectiveOn: LocalDate,
)

enum class AttemptOutcome { IN_PROGRESS, COMPLETED, ABANDONED }

data class IncreaseAttempt(
    val date: LocalDate,
    val requestedMinutes: Int,
    val outcome: AttemptOutcome,
)

/** Measured facts only; recommendations come from adaptive analysis and are shown separately. */
data class ProgressSummary(
    val averageLast7Millis: Long?,
    val averagePrevious7Millis: Long?,
    val trendPercent: Int?,
    val daysTrackedLast7: Int,
    val daysWithinLimitLast7: Int,
    val currentStreakDays: Int,
    val reductionsLast28: Int,
    val increasesLast28: Int,
    val increaseRequestsLast7: Int,
    val requestsSteppedBackFromLast7: Int,
    val blockedAttemptsLast7: Int,
)

object Statistics {
    /**
     * Summaries cover completed days only (today is still in progress), except the request and
     * blocked-attempt counts, which include today.
     */
    fun summarize(
        days: List<DayUsage>,
        changes: List<AllowanceChange>,
        attempts: List<IncreaseAttempt>,
        today: LocalDate,
    ): ProgressSummary {
        val byDate = days.filter { it.hasData }.associateBy { it.date }
        fun window(from: Long, to: Long): List<DayUsage> =
            (from..to).mapNotNull { byDate[today.minusDays(it)] }

        val last7 = window(1, 7)
        val previous7 = window(8, 14)
        val average = last7.averageOrNull()
        val previousAverage = previous7.averageOrNull()
        val trend = if (average != null && previousAverage != null && previousAverage > 0) {
            ((average - previousAverage) * 100.0 / previousAverage).roundToInt()
        } else {
            null
        }

        var streak = 0
        var day = today.minusDays(1)
        while (byDate[day]?.let { !it.limitReached } == true) {
            streak++
            day = day.minusDays(1)
        }

        val recentChanges = changes.filter { it.date > today.minusDays(28) }
        val recentAttempts = attempts.filter { it.date > today.minusDays(7) }
        return ProgressSummary(
            averageLast7Millis = average,
            averagePrevious7Millis = previousAverage,
            trendPercent = trend,
            daysTrackedLast7 = last7.size,
            daysWithinLimitLast7 = last7.count { !it.limitReached },
            currentStreakDays = streak,
            reductionsLast28 = recentChanges.count {
                it.type == ChangeType.REDUCTION || it.type == ChangeType.SUGGESTION_REDUCTION
            },
            increasesLast28 = recentChanges.count {
                it.type == ChangeType.INCREASE || it.type == ChangeType.SCHEDULED_INCREASE
            },
            increaseRequestsLast7 = recentAttempts.size,
            requestsSteppedBackFromLast7 = recentAttempts.count { it.outcome == AttemptOutcome.ABANDONED },
            blockedAttemptsLast7 = (0L..6L).sumOf { byDate[today.minusDays(it)]?.blockedAttempts ?: 0 },
        )
    }

    private fun List<DayUsage>.averageOrNull(): Long? =
        if (isEmpty()) null else sumOf { it.usedMillis } / size
}
