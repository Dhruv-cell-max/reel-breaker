package com.reelguard.core.detection

import com.reelguard.core.detection.DetectionHealthMonitor.Health
import org.junit.Assert.assertEquals
import org.junit.Test

class DetectionHealthMonitorTest {
    private val playerMissing = Classification.Uncertain(UncertainReason.PLAYER_NOT_RECOGNIZED)
    private val nothing = Classification.Uncertain(UncertainReason.SCREEN_NOT_RECOGNIZED)

    @Test
    fun aBriefLoadingScreenIsNotAProblem() {
        val monitor = DetectionHealthMonitor()
        monitor.record(playerMissing, 0)
        monitor.record(playerMissing, 3_000)
        assertEquals(Health.OK, monitor.record(Classification.Reels(true), 4_000))
    }

    @Test
    fun persistentlyMissingPlayerIsReportedAndClearsWhenRecognised() {
        val monitor = DetectionHealthMonitor()
        for (t in 0..9) monitor.record(playerMissing, t * 1_000L)
        assertEquals(Health.PLAYER_NOT_RECOGNIZED, monitor.health)
        monitor.record(Classification.NotReels(Section.HOME), 10_000)
        assertEquals("leaving the tab does not fix it", Health.PLAYER_NOT_RECOGNIZED, monitor.health)
        assertEquals(Health.OK, monitor.record(Classification.Reels(true), 11_000))
    }

    @Test
    fun unrecognisedScreensAccumulateOnlyWhileInstagramIsInFront() {
        val monitor = DetectionHealthMonitor()
        for (t in 0..20) monitor.record(nothing, t * 1_000L)
        monitor.pause()
        for (t in 0..5) monitor.record(nothing, 3_600_000 + t * 1_000L)
        assertEquals(Health.OK, monitor.health)
        for (t in 6..12) monitor.record(nothing, 3_600_000 + t * 1_000L)
        assertEquals(Health.SCREEN_NOT_RECOGNIZED, monitor.health)
    }
}
