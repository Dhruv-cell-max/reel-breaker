package com.reelguard.app.security

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import com.reelguard.app.data.ClockSource
import com.reelguard.app.data.SettingsStore
import com.reelguard.core.security.LockoutPolicy
import com.reelguard.core.security.LockoutState
import com.reelguard.core.security.Pepper
import com.reelguard.core.security.PinHasher
import com.reelguard.core.security.PinRecovery
import com.reelguard.core.security.PinRules
import com.reelguard.core.security.PinValidation
import java.security.KeyStore
import javax.crypto.KeyGenerator
import javax.crypto.Mac
import javax.crypto.SecretKey
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

sealed interface PinCheck {
    data object Ok : PinCheck
    data class Wrong(val triesBeforeLock: Int) : PinCheck
    data class Locked(val remainingMillis: Long) : PinCheck
}

class PinManager(
    private val settings: SettingsStore,
    private val hasher: PinHasher,
    private val clock: ClockSource,
    private val dispatcher: CoroutineDispatcher = Dispatchers.Default,
) {
    suspend fun set(pin: String) {
        require(PinRules.validate(pin) == PinValidation.OK) { "Invalid PIN length" }
        val record = withContext(dispatcher) { hasher.hash(pin.toCharArray()) }
        settings.update { it.copy(pin = record, lockout = LockoutState(), pinRecoveryRequestedAt = null) }
    }

    suspend fun verify(pin: String): PinCheck {
        val locked = lockRemainingMillis()
        if (locked > 0) return PinCheck.Locked(locked)
        val record = settings.current.pin ?: return PinCheck.Wrong(0)
        // A Keystore failure must never let a wrong PIN through.
        val ok = withContext(dispatcher) { runCatching { hasher.verify(pin.toCharArray(), record) }.getOrDefault(false) }
        if (ok) {
            settings.update { it.copy(lockout = LockoutState(), pinRecoveryRequestedAt = null) }
            return PinCheck.Ok
        }
        val next = LockoutPolicy.afterFailure(settings.current.lockout, clock.wallMillis())
        settings.update { it.copy(lockout = next) }
        val wait = lockRemainingMillis()
        return if (wait > 0) PinCheck.Locked(wait) else PinCheck.Wrong(LockoutPolicy.FREE_ATTEMPTS - next.failures)
    }

    fun lockRemainingMillis(): Long = LockoutPolicy.remainingMillis(settings.current.lockout, clock.wallMillis())

    fun requestRecovery() {
        if (settings.current.pinRecoveryRequestedAt == null) {
            settings.update { it.copy(pinRecoveryRequestedAt = clock.wallMillis()) }
        }
    }

    fun cancelRecovery() {
        settings.update { it.copy(pinRecoveryRequestedAt = null) }
    }

    /** Null when no reset was requested; 0 when a new PIN may be chosen. */
    fun recoveryRemainingMillis(): Long? =
        settings.current.pinRecoveryRequestedAt?.let { PinRecovery.remainingMillis(it, clock.wallMillis()) }
}

/** HMAC key that never leaves the Android Keystore. */
class KeystorePepper : Pepper {
    override fun apply(input: ByteArray): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(key())
        return mac.doFinal(input)
    }

    private fun key(): SecretKey {
        val keyStore = KeyStore.getInstance(PROVIDER).apply { load(null) }
        (keyStore.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_HMAC_SHA256, PROVIDER)
        generator.init(KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_SIGN).build())
        return generator.generateKey()
    }

    private companion object {
        const val PROVIDER = "AndroidKeyStore"
        const val ALIAS = "reelguard.pin.pepper"
    }
}
