package com.reelguard.core.allowance

import com.reelguard.core.checkpoint.CheckpointProgress
import com.reelguard.core.checkpoint.CheckpointRules
import com.reelguard.core.checkpoint.CheckpointSettings
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class AllowanceAndCheckpointTest {
    private val today = LocalDate.of(2026, 12, 22)
    private val settings = CheckpointSettings("Finish my exam preparation", "Read 5 pages", taskMinutes = 5)
    private val reflection = "I want to watch a cooking series tonight."
    private val now = 10_000_000L

    private fun completeProgress(minutes: Int = 45) = CheckpointProgress(
        requestedMinutes = minutes,
        pinVerified = true,
        taskStartedAtMillis = now - 5 * 60_000,
        taskConfirmed = true,
        reflection = reflection,
        pauseStartedAtMillis = now - 15_000,
    )

    @Test
    fun initialAllowanceMustBeInRange() {
        assertTrue(AllowanceRules.isValid(30))
        assertTrue(!AllowanceRules.isValid(0))
        assertTrue(!AllowanceRules.isValid(24 * 60 + 1))
    }

    @Test
    fun reducingIsImmediateAndCancelsAScheduledRaise() {
        val plan = AllowancePlan(30, ScheduledAllowance(60, today.plusDays(1)))
        assertEquals(AllowancePlan(20), AllowanceRules.reduce(plan, 20))
        assertThrows(IllegalArgumentException::class.java) { AllowanceRules.reduce(AllowancePlan(30), 40) }
    }

    @Test
    fun checkpointIssuesAPassOnlyWhenEveryStepIsDone() {
        val pass = CheckpointRules.tryPass(settings, completeProgress(), 15, now)
        assertNotNull(pass)
        assertEquals(45, pass!!.approvedMinutes)

        val incomplete = listOf(
            completeProgress().copy(pinVerified = false),
            completeProgress().copy(taskConfirmed = false),
            completeProgress().copy(taskStartedAtMillis = now - 4 * 60_000),
            completeProgress().copy(reflection = "because"),
            completeProgress().copy(pauseStartedAtMillis = now - 14_000),
            completeProgress().copy(pauseStartedAtMillis = null),
        )
        incomplete.forEach { assertNull(it.toString(), CheckpointRules.tryPass(settings, it, 15, now)) }
    }

    @Test
    fun aCheckpointWithoutATaskStillNeedsReflectionAndPause() {
        val noTask = CheckpointSettings("Sleep earlier", "", 0)
        val progress = completeProgress().copy(taskStartedAtMillis = null, taskConfirmed = false)
        assertNotNull(CheckpointRules.tryPass(noTask, progress, 15, now))
        assertNull(CheckpointRules.tryPass(noTask, progress.copy(reflection = ""), 15, now))
    }

    @Test
    fun increaseNeedsAPassAndFollowsTheChosenTiming() {
        val pass = CheckpointRules.tryPass(settings, completeProgress(45), 15, now)!!
        assertEquals(
            AllowancePlan(45),
            AllowanceRules.increase(AllowancePlan(30), pass, IncreaseTiming.IMMEDIATE, today),
        )
        val scheduled = AllowanceRules.increase(AllowancePlan(30), pass, IncreaseTiming.NEXT_DAY, today)
        assertEquals(AllowancePlan(30, ScheduledAllowance(45, today.plusDays(1))), scheduled)
        assertEquals(scheduled, AllowanceRules.rollOver(scheduled, today))
        assertEquals(AllowancePlan(45), AllowanceRules.rollOver(scheduled, today.plusDays(1)))
    }

    @Test
    fun repeatedRequestsAndAdaptiveAnalysisLengthenThePauseWithinLimits() {
        assertEquals(15, CheckpointRules.pauseSeconds(0, 0))
        assertEquals(45, CheckpointRules.pauseSeconds(1, 0))
        assertEquals(75, CheckpointRules.pauseSeconds(1, 30))
        assertEquals(180, CheckpointRules.pauseSeconds(10, 500))
    }

    @Test
    fun makingTheCheckpointEasierIsDetected() {
        assertTrue(settings.isWeakenedBy(settings.copy(taskMinutes = 1)))
        assertTrue(settings.isWeakenedBy(settings.copy(task = "")))
        assertTrue(!settings.isWeakenedBy(settings.copy(taskMinutes = 10, task = "Read 10 pages")))
        assertTrue(!settings.isWeakenedBy(settings.copy(ambition = "Run a marathon")))
    }
}
