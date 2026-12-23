package com.reelguard.app

import com.reelguard.app.security.PinCheck
import com.reelguard.core.allowance.IncreaseTiming
import com.reelguard.core.tracking.Screen
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Everything that protects the limit must survive the app being killed or the phone restarting. */
@RunWith(RobolectricTestRunner::class)
class RestartRecoveryTest {
    private lateinit var install: TestInstall

    @Before
    fun setUp() {
        install = TestInstall()
    }

    @After
    fun tearDown() = install.close()

    @Test
    fun usageSettingsAndPinSurvive() {
        install.completeSetup(minutes = 10)
        Tracker(install).watch(Screen.REELS_TAB, 30)

        install.restart()

        val settings = install.container.settings.current
        assertTrue(settings.setupComplete)
        assertEquals(10, settings.allowanceMinutes)
        assertEquals("Clear my exam", settings.ambition)
        assertEquals(30_000L, install.usedMillis)
        assertEquals(PinCheck.Ok, onMain { install.container.pins.verify("2468") })
        val sessions = onMain { install.container.repository.history().sessions }
        assertEquals(listOf(30_000L), sessions.map { it.durationMillis })
    }

    @Test
    fun restrictionIsStillInForce() {
        install.completeSetup(minutes = 1)
        Tracker(install).watch(Screen.REELS_TAB, 70)

        install.restart()
        val tracker = Tracker(install)
        tracker.watch(Screen.REELS_TAB, 1)

        assertNotNull(tracker.overlay.restriction)
        assertEquals(60_000L, install.usedMillis)
        assertTrue("warnings are not repeated", tracker.notifier.warnings.isEmpty())
    }

    @Test
    fun aRaiseInProgressKeepsItsTaskTimer() {
        install.completeSetup(minutes = 10)
        install.container.allowances.beginRaise(20)
        install.container.allowances.startTask()
        val startedAt = install.clock.now

        install.clock.advance(60_000)
        install.restart()

        val pending = requireNotNull(install.container.settings.current.pendingRaise)
        assertEquals(20, pending.minutes)
        assertEquals(startedAt, pending.taskStartedAtMillis)
        assertEquals(10, install.container.settings.current.allowanceMinutes)
    }

    @Test
    fun aScheduledRaiseAppliesOnlyFromTheNextDay() {
        install.completeSetup(minutes = 10, timing = IncreaseTiming.NEXT_DAY)
        install.container.allowances.beginRaise(20)
        val accepted = install.container.allowances.completeRaise(
            checkpointPass(20, install.clock),
            IncreaseTiming.NEXT_DAY,
        )
        assertTrue(accepted)

        install.restart()
        assertEquals(10, install.container.settings.current.allowanceMinutes)

        install.clock.advance(24 * 60 * 60_000L)
        install.restart()
        assertEquals(20, install.container.settings.current.allowanceMinutes)
        assertNull(install.container.settings.current.scheduled)
        assertEquals(0L, install.usedMillis)
    }

    @Test
    fun aPinLockoutCannotBeResetByRestarting() {
        install.completeSetup()
        repeat(5) { onMain { install.container.pins.verify("0000") } }

        install.restart()

        val result = onMain { install.container.pins.verify("2468") }
        assertTrue(result is PinCheck.Locked)
    }
}
