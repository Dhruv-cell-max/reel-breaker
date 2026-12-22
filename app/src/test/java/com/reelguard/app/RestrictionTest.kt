package com.reelguard.app

import com.reelguard.core.tracking.RestrictionScope
import com.reelguard.core.tracking.Screen
import com.reelguard.core.tracking.WarningLevel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Time accounting, warnings and restriction, through the same controller the service uses. */
@RunWith(RobolectricTestRunner::class)
class RestrictionTest {
    private lateinit var install: TestInstall
    private lateinit var tracker: Tracker

    @Before
    fun setUp() {
        install = TestInstall()
        install.completeSetup(minutes = 1)
        tracker = Tracker(install)
    }

    @After
    fun tearDown() = install.close()

    @Test
    fun onlyTheReelsPlayerIsCounted() {
        tracker.watch(Screen.INSTAGRAM_OTHER, 30)
        tracker.watch(Screen.INSTAGRAM_UNCERTAIN, 30)
        tracker.watch(Screen.NOT_INSTAGRAM, 30)
        tracker.watch(Screen.SCREEN_OFF, 30)
        assertEquals(0L, install.usedMillis)

        tracker.watch(Screen.REELS_TAB, 20)
        assertEquals(20_000L, install.usedMillis)
    }

    @Test
    fun warnsTwiceThenCoversAndLeavesReels() {
        tracker.watch(Screen.REELS_TAB, 75)

        assertEquals(listOf(WarningLevel.FIRST, WarningLevel.FINAL), tracker.notifier.warnings)
        assertEquals(listOf(WarningLevel.FIRST, WarningLevel.FINAL), tracker.overlay.warningsShown)
        assertNull(tracker.overlay.warning)
        assertEquals("never counted past the limit", 60_000L, install.usedMillis)
        val restriction = requireNotNull(tracker.overlay.restriction)
        assertEquals(60_000L, restriction.allowanceMillis)
        assertFalse(restriction.wholeInstagram)
        assertTrue(tracker.actions.homeTabPresses >= 1)
    }

    @Test
    fun restOfInstagramStaysUsableAfterTheLimit() {
        tracker.watch(Screen.REELS_TAB, 70)
        tracker.controller.onRestrictionContinue()

        tracker.watch(Screen.INSTAGRAM_OTHER, 30)
        assertNull(tracker.overlay.restriction)

        tracker.watch(Screen.REELS_VIEWER, 1)
        assertNotNull(tracker.overlay.restriction)
        assertTrue(tracker.actions.backPresses >= 1)
    }

    @Test
    fun saysSoWhenReelsCannotBeLeft() {
        tracker.actions.homeTabWorks = false
        tracker.watch(Screen.REELS_TAB, 75)

        // The player is still on screen, so it stays covered and the screen explains why.
        assertTrue(requireNotNull(tracker.overlay.restriction).exitFailed)
        assertTrue(tracker.actions.backPresses >= 1)
    }

    @Test
    fun wholeAppModeCoversEveryInstagramScreenButNothingElse() {
        install.container.settings.update { it.copy(scope = RestrictionScope.WHOLE_INSTAGRAM) }
        tracker.watch(Screen.REELS_TAB, 70)

        tracker.watch(Screen.INSTAGRAM_OTHER, 2)
        assertTrue(requireNotNull(tracker.overlay.restriction).wholeInstagram)

        tracker.watch(Screen.NOT_INSTAGRAM, 2)
        assertNull(tracker.overlay.restriction)
    }

    @Test
    fun wholeAppModeStillLeavesThePlayerSoTheReelStops() {
        install.container.settings.update { it.copy(scope = RestrictionScope.WHOLE_INSTAGRAM) }
        tracker.watch(Screen.REELS_TAB, 70)
        assertTrue(tracker.actions.homeTabPresses >= 1)

        tracker.watch(Screen.INSTAGRAM_OTHER, 2)
        tracker.watch(Screen.REELS_VIEWER, 2)
        assertTrue(tracker.actions.backPresses >= 1)
        assertTrue(requireNotNull(tracker.overlay.restriction).wholeInstagram)
    }

    @Test
    fun aNewDayStartsAFreshAllowance() {
        tracker.watch(Screen.REELS_TAB, 70)
        tracker.controller.onRestrictionContinue()
        tracker.watch(Screen.SCREEN_OFF, 1)

        install.clock.advance(24 * 60 * 60_000L)
        tracker.watch(Screen.REELS_TAB, 5)

        assertEquals(5_000L, install.usedMillis)
        assertNull(tracker.overlay.restriction)
        val days = onMain { install.container.repository.history().days }
        assertEquals(listOf(5_000L, 60_000L), days.map { it.usedMillis })
    }

    @Test
    fun viewerOpenedFromElsewhereCanBeLeftOut() {
        install.container.settings.update { it.copy(countViewerOpenedElsewhere = false) }
        tracker.watch(Screen.REELS_VIEWER, 30)
        assertEquals(0L, install.usedMillis)
    }
}
