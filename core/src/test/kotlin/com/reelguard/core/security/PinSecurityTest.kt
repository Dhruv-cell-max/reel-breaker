package com.reelguard.core.security

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PinSecurityTest {
    private val pepper = Pepper { input -> input.map { (it + 1).toByte() }.toByteArray() }
    private val hasher = PinHasher(pepper, iterations = 1_000)

    @Test
    fun correctPinVerifiesAndWrongPinDoesNot() {
        val record = hasher.hash("2580".toCharArray())
        assertTrue(hasher.verify("2580".toCharArray(), record))
        assertFalse(hasher.verify("2581".toCharArray(), record))
        assertFalse("2580" in record.hash)
    }

    @Test
    fun saltsDifferAndThePepperMatters() {
        val a = hasher.hash("2580".toCharArray())
        val b = hasher.hash("2580".toCharArray())
        assertNotEquals(a.hash, b.hash)
        assertFalse(PinHasher(Pepper.NONE, iterations = 1_000).verify("2580".toCharArray(), a))
    }

    @Test
    fun corruptRecordsNeverVerify() {
        assertFalse(hasher.verify("2580".toCharArray(), PinRecord("***", "", 1_000)))
    }

    @Test
    fun pinLengthRules() {
        assertEquals(PinValidation.TOO_SHORT, PinRules.validate("123"))
        assertEquals(PinValidation.OK, PinRules.validate("1234"))
        assertEquals(PinValidation.TOO_LONG, PinRules.validate("1".repeat(65)))
    }

    @Test
    fun lockoutStartsAfterFiveFailuresAndGrows() {
        var state = LockoutState()
        repeat(4) { state = LockoutPolicy.afterFailure(state, 0) }
        assertEquals(0L, LockoutPolicy.remainingMillis(state, 0))
        state = LockoutPolicy.afterFailure(state, 0)
        assertEquals(30_000L, LockoutPolicy.remainingMillis(state, 0))
        state = LockoutPolicy.afterFailure(state, 30_000)
        assertEquals(60_000L, LockoutPolicy.remainingMillis(state, 30_000))
        repeat(20) { state = LockoutPolicy.afterFailure(state, 0) }
        assertEquals(15 * 60_000L, LockoutPolicy.remainingMillis(state, 0))
    }

    @Test
    fun recoveryTakesADay() {
        assertEquals(PinRecovery.WAIT_MILLIS, PinRecovery.remainingMillis(1_000, 1_000))
        assertEquals(0L, PinRecovery.remainingMillis(1_000, 1_000 + PinRecovery.WAIT_MILLIS))
    }
}
