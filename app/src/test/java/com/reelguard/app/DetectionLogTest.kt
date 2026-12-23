package com.reelguard.app

import com.reelguard.app.tracking.DetectionLog
import com.reelguard.app.tracking.ScreenSnapshot
import com.reelguard.core.detection.Classification
import com.reelguard.core.detection.NodeFact
import com.reelguard.core.detection.Section
import com.reelguard.core.tracking.Screen
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The diagnostic report is how a real Instagram layout gets from a phone back to a developer. */
class DetectionLogTest {
    private val log = DetectionLog()

    private fun homeScreen(vararg allNames: String) = ScreenSnapshot(
        Screen.INSTAGRAM_OTHER,
        Classification.NotReels(Section.HOME),
        layout = allNames.takeIf { it.isNotEmpty() }?.map { NodeFact(it, visible = true) },
    )

    @Test
    fun normallyOnlyAChangeOfRecognitionAddsAnEntry() {
        log.record(0, homeScreen())
        log.record(1_000, homeScreen())
        assertEquals(1, log.entries.value.size)
    }

    @Test
    fun whileRecordingEveryDistinctSetOfNamesIsKeptOnce() {
        log.record(0, homeScreen("feed_tab", "first_name"))
        log.record(1_000, homeScreen("feed_tab", "first_name"))
        log.record(2_000, homeScreen("feed_tab", "second_name"))
        log.record(3_000, homeScreen("feed_tab", "first_name"))

        assertEquals(2, log.entries.value.size)
        val report = log.report("header", ZoneOffset.UTC)
        assertTrue(report, "first_name" in report && "second_name" in report)
    }

    @Test
    fun recordingSwitchesItselfOff() {
        log.setCapture(true, nowMillis = 0)
        assertTrue(log.capturing(nowMillis = 9 * 60_000L))
        assertFalse(log.capturing(nowMillis = 10 * 60_000L))
        assertEquals(0L, log.captureEndsAt.value)
    }

    @Test
    fun theReportStaysSmallEnoughToPaste() {
        repeat(100) { screen ->
            log.record(screen * 1_000L, homeScreen(*Array(500) { "a_rather_long_element_name_${screen}_$it" }))
        }
        assertEquals(20, log.entries.value.size)
        assertTrue(log.report("header", ZoneOffset.UTC).length < 151_000)
    }
}
