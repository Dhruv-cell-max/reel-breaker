package com.reelguard.core.analysis

import com.reelguard.core.stats.AllowanceChange
import com.reelguard.core.stats.AttemptOutcome
import com.reelguard.core.stats.ChangeType
import com.reelguard.core.stats.DayUsage
import com.reelguard.core.stats.IncreaseAttempt
import java.time.LocalDate
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AnalysisContractTest {
    private val today = LocalDate.of(2026, 12, 22)

    private fun day(ago: Long, seen: Boolean = true) =
        DayUsage(today.minusDays(ago), 12 * 60_000L, 30 * 60_000L, false, seen, 3, 7 * 60_000L, 1)

    @Test
    fun payloadContainsOnlyAggregatesWithRelativeDays() {
        val payload = AnalysisPayload.build(
            days = listOf(day(0), day(1), day(2, seen = false).copy(usedMillis = 0), day(40)),
            changes = listOf(AllowanceChange(today, 1L, 45, 30, ChangeType.REDUCTION, today)),
            attempts = listOf(IncreaseAttempt(today.minusDays(1), 60, AttemptOutcome.COMPLETED)),
            currentAllowanceMinutes = 30,
            today = today,
        )
        assertEquals(setOf("schemaVersion", "currentAllowanceMinutes", "days"), payload.keys)
        val days = payload["days"]!!.jsonArray
        assertEquals("untracked and out-of-window days are left out", 2, days.size)
        val allowedKeys = setOf(
            "daysAgo", "weekday", "usedMinutes", "allowanceMinutes", "limitReached", "sessions",
            "longestSessionMinutes", "blockedAttempts", "increaseRequests", "increasesGranted", "reductions",
        )
        days.forEach { assertEquals(allowedKeys, (it as JsonObject).keys) }
        assertFalse("no calendar dates leave the device", "2026" in payload.toString())
        val yesterday = days[1].jsonObject
        assertEquals("1", yesterday["increaseRequests"]!!.jsonPrimitive.content)
        assertEquals("1", yesterday["increasesGranted"]!!.jsonPrimitive.content)
    }

    @Test
    fun responsesAreValidatedAndCannotRaiseTheLimit() {
        val result = AnalysisResponse.parse(
            """
            {"schemaVersion":1,
             "observations":[{"title":"Steady week","detail":"You stayed under your limit."},{"detail":"no title"}],
             "suggestion":{"minutes":45,"rationale":"raise it"},
             "checkpointExtraPauseSeconds":900}
            """,
            currentAllowanceMinutes = 30,
        ).getOrThrow()
        assertEquals(1, result.insights.size)
        assertNull("an upward suggestion is discarded", result.suggestion)
        assertEquals(120, result.extraPauseSeconds)
    }

    @Test
    fun aDownwardSuggestionIsKept() {
        val result = AnalysisResponse.parse(
            """{"schemaVersion":1,"observations":[],"suggestion":{"minutes":25,"rationale":"ok"}}""",
            currentAllowanceMinutes = 30,
        ).getOrThrow()
        assertEquals(25, result.suggestion!!.minutes)
        assertEquals(0, result.extraPauseSeconds)
    }

    @Test
    fun malformedResponsesFail() {
        for (body in listOf("", "[]", "{\"schemaVersion\":2}", "not json")) {
            assertTrue(body, AnalysisResponse.parse(body, 30).isFailure)
        }
    }

    @Test
    fun emptyHistoryProducesAnEmptyList() {
        val payload = AnalysisPayload.build(emptyList(), emptyList(), emptyList(), 30, today)
        assertTrue((payload["days"] as JsonArray).isEmpty())
    }
}
