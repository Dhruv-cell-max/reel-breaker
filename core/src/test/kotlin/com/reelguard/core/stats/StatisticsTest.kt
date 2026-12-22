package com.reelguard.core.stats

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StatisticsTest {
    private val today = LocalDate.of(2026, 12, 22)

    private fun day(ago: Long, minutes: Int, limit: Boolean = false, seen: Boolean = true) = DayUsage(
        date = today.minusDays(ago),
        usedMillis = minutes * 60_000L,
        allowanceMillis = 30 * 60_000L,
        limitReached = limit,
        protectionSeen = seen,
    )

    @Test
    fun daysWithoutTrackingAreUnknownNotZero() {
        val summary = Statistics.summarize(
            listOf(day(1, 20), day(2, 0, seen = false), day(3, 10)),
            emptyList(),
            emptyList(),
            today,
        )
        assertEquals(15 * 60_000L, summary.averageLast7Millis)
        assertEquals(2, summary.daysTrackedLast7)
        assertEquals("a gap breaks the streak", 1, summary.currentStreakDays)
        assertNull(summary.averagePrevious7Millis)
        assertNull(summary.trendPercent)
    }

    @Test
    fun trendStreakAndLimitAdherence() {
        val days = (1L..7L).map { day(it, 20, limit = it == 4L) } + (8L..14L).map { day(it, 40, limit = true) }
        val summary = Statistics.summarize(days + day(0, 3), emptyList(), emptyList(), today)
        assertEquals(20 * 60_000L, summary.averageLast7Millis)
        assertEquals(-50, summary.trendPercent)
        assertEquals(6, summary.daysWithinLimitLast7)
        assertEquals(3, summary.currentStreakDays)
    }

    @Test
    fun countsChangesAndRequests() {
        fun change(ago: Long, type: ChangeType) =
            AllowanceChange(today.minusDays(ago), 0, 30, 20, type, today.minusDays(ago))
        val attempts = listOf(
            IncreaseAttempt(today, 40, AttemptOutcome.ABANDONED),
            IncreaseAttempt(today.minusDays(2), 40, AttemptOutcome.COMPLETED),
            IncreaseAttempt(today.minusDays(10), 40, AttemptOutcome.ABANDONED),
        )
        val changes = listOf(
            change(1, ChangeType.REDUCTION),
            change(3, ChangeType.SUGGESTION_REDUCTION),
            change(5, ChangeType.INCREASE),
            change(40, ChangeType.REDUCTION),
        )
        val summary = Statistics.summarize(emptyList(), changes, attempts, today)
        assertEquals(2, summary.reductionsLast28)
        assertEquals(1, summary.increasesLast28)
        assertEquals(2, summary.increaseRequestsLast7)
        assertEquals(1, summary.requestsSteppedBackFromLast7)
        assertNull(summary.averageLast7Millis)
    }
}
