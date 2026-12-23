package com.reelguard.core.security

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/** Salted, slow verifier. The PIN itself is never stored. */
data class PinRecord(val salt: String, val hash: String, val iterations: Int)

/**
 * A device-bound secret mixed into the hash (on Android, an HMAC key held in the Keystore), so the
 * stored record alone is not enough to brute-force a short PIN on another machine.
 */
fun interface Pepper {
    fun apply(input: ByteArray): ByteArray

    companion object {
        val NONE = Pepper { it }
    }
}

enum class PinValidation { OK, TOO_SHORT, TOO_LONG }

object PinRules {
    const val MIN_LENGTH = 4
    const val MAX_LENGTH = 64

    fun validate(pin: CharSequence): PinValidation = when {
        pin.length < MIN_LENGTH -> PinValidation.TOO_SHORT
        pin.length > MAX_LENGTH -> PinValidation.TOO_LONG
        else -> PinValidation.OK
    }
}

class PinHasher(
    private val pepper: Pepper,
    private val iterations: Int = DEFAULT_ITERATIONS,
    private val random: SecureRandom = SecureRandom(),
) {
    fun hash(pin: CharArray): PinRecord {
        val salt = ByteArray(16).also(random::nextBytes)
        val hash = derive(pin, salt, iterations)
        return PinRecord(salt.encode(), hash.encode(), iterations)
    }

    fun verify(pin: CharArray, record: PinRecord): Boolean {
        val expected = record.hash.decode() ?: return false
        val salt = record.salt.decode() ?: return false
        return MessageDigest.isEqual(expected, derive(pin, salt, record.iterations))
    }

    private fun derive(pin: CharArray, salt: ByteArray, rounds: Int): ByteArray {
        val spec = PBEKeySpec(pin, salt, rounds, 256)
        try {
            val key = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
            return pepper.apply(key)
        } finally {
            spec.clearPassword()
        }
    }

    private fun ByteArray.encode(): String = Base64.getEncoder().encodeToString(this)

    private fun String.decode(): ByteArray? =
        runCatching { Base64.getDecoder().decode(this) }.getOrNull()?.takeIf { it.isNotEmpty() }

    companion object {
        const val DEFAULT_ITERATIONS = 120_000
    }
}

data class LockoutState(val failures: Int = 0, val lockedUntilMillis: Long = 0)

/** Five free tries, then exponentially longer pauses (30 s doubling up to 15 min). */
object LockoutPolicy {
    const val FREE_ATTEMPTS = 5
    private const val FIRST_LOCK_MILLIS = 30_000L
    private const val MAX_LOCK_MILLIS = 15 * 60_000L

    fun afterFailure(state: LockoutState, nowMillis: Long): LockoutState {
        val failures = state.failures + 1
        if (failures < FREE_ATTEMPTS) return LockoutState(failures, 0)
        val doublings = (failures - FREE_ATTEMPTS).coerceAtMost(10)
        val lock = (FIRST_LOCK_MILLIS shl doublings).coerceAtMost(MAX_LOCK_MILLIS)
        return LockoutState(failures, nowMillis + lock)
    }

    fun remainingMillis(state: LockoutState, nowMillis: Long): Long =
        (state.lockedUntilMillis - nowMillis).coerceIn(0, MAX_LOCK_MILLIS)
}

/** A forgotten PIN can be replaced after a 24-hour cooling-off period (no accounts, no email). */
object PinRecovery {
    const val WAIT_MILLIS = 24 * 60 * 60_000L

    fun remainingMillis(requestedAtMillis: Long, nowMillis: Long): Long =
        (requestedAtMillis + WAIT_MILLIS - nowMillis).coerceIn(0, WAIT_MILLIS)
}
