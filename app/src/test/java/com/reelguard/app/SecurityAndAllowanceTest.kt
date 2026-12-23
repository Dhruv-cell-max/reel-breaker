package com.reelguard.app

import com.reelguard.app.security.PinCheck
import com.reelguard.core.allowance.IncreaseTiming
import com.reelguard.core.stats.AttemptOutcome
import com.reelguard.core.stats.ChangeType
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SecurityAndAllowanceTest {
    private lateinit var install: TestInstall

    @Before
    fun setUp() {
        install = TestInstall()
        install.completeSetup(minutes = 30, pin = "2468")
    }

    @After
    fun tearDown() = install.close()

    private fun verify(pin: String) = onMain { install.container.pins.verify(pin) }

    @Test
    fun thePinIsNeverStored() {
        install.flush()
        val stored = install.settingsFile.readBytes().decodeToString()
        assertFalse(stored.contains("2468"))
        assertTrue(stored.contains("pin_hash"))
    }

    @Test
    fun repeatedWrongPinsPauseFurtherTries() {
        repeat(4) { assertTrue(verify("0000") is PinCheck.Wrong) }
        assertTrue(verify("0000") is PinCheck.Locked)
        assertTrue("even the right PIN waits", verify("2468") is PinCheck.Locked)

        install.clock.advance(30_000)
        assertEquals(PinCheck.Ok, verify("2468"))
    }

    @Test
    fun aBrokenKeystoreNeverLetsAnyoneThrough() {
        install.pepper.broken = true
        assertTrue(verify("2468") is PinCheck.Wrong)
    }

    @Test
    fun aForgottenPinCanOnlyBeReplacedAfterADay() {
        val pins = install.container.pins
        assertNull(pins.recoveryRemainingMillis())
        pins.requestRecovery()
        assertEquals(24 * 60 * 60_000L, pins.recoveryRemainingMillis())
        install.clock.advance(24 * 60 * 60_000L)
        assertEquals(0L, pins.recoveryRemainingMillis())
    }

    @Test
    fun reducingIsImmediateAndNeedsNothing() {
        install.container.allowances.reduce(20)
        assertEquals(20, install.container.settings.current.allowanceMinutes)
        assertEquals(20 * 60_000L, install.container.repository.today.value?.allowanceMillis)
        val changes = onMain { install.container.repository.history().changes }
        assertTrue(changes.any { it.type == ChangeType.REDUCTION && it.toMinutes == 20 })
    }

    @Test
    fun anImmediateRaiseAppliesOnlyWithAMatchingPass() {
        val allowances = install.container.allowances
        allowances.beginRaise(45)
        assertFalse(
            "a pass for another amount is refused",
            allowances.completeRaise(checkpointPass(90, install.clock), IncreaseTiming.IMMEDIATE),
        )
        assertEquals(30, install.container.settings.current.allowanceMinutes)

        install.clock.advance(1_000)
        allowances.beginRaise(45)
        assertTrue(allowances.completeRaise(checkpointPass(45, install.clock), IncreaseTiming.IMMEDIATE))
        assertEquals(45, install.container.settings.current.allowanceMinutes)

        val attempts = onMain { install.container.repository.history().attempts }
        assertEquals(
            listOf(AttemptOutcome.COMPLETED, AttemptOutcome.ABANDONED),
            attempts.map { it.outcome },
        )
    }
}
