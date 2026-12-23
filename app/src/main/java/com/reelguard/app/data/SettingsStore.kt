package com.reelguard.app.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.reelguard.app.BuildConfig
import com.reelguard.core.allowance.AllowancePlan
import com.reelguard.core.allowance.IncreaseTiming
import com.reelguard.core.allowance.ScheduledAllowance
import com.reelguard.core.checkpoint.CheckpointSettings
import com.reelguard.core.detection.DetectionHealthMonitor
import com.reelguard.core.security.LockoutState
import com.reelguard.core.security.PinRecord
import com.reelguard.core.tracking.EnforcementConfig
import com.reelguard.core.tracking.RestrictionScope
import java.time.LocalDate
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first

val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

enum class ThemeMode { SYSTEM, LIGHT, DARK }

/** An unfinished request to raise the limit; kept so a task timer survives app restarts. */
data class PendingRaise(val requestedAtMillis: Long, val minutes: Int, val taskStartedAtMillis: Long? = null)

data class Settings(
    val setupComplete: Boolean = false,
    val disclosureAccepted: Boolean = false,
    val allowanceMinutes: Int = 0,
    val scheduled: ScheduledAllowance? = null,
    val cycleDate: LocalDate? = null,
    val ambition: String = "",
    val task: String = "",
    val taskMinutes: Int = 0,
    val increaseTiming: IncreaseTiming = IncreaseTiming.NEXT_DAY,
    val scope: RestrictionScope = RestrictionScope.REELS_SECTION,
    val countViewerOpenedElsewhere: Boolean = true,
    val warningNotifications: Boolean = true,
    val theme: ThemeMode = ThemeMode.SYSTEM,
    val pin: PinRecord? = null,
    val lockout: LockoutState = LockoutState(),
    val pinRecoveryRequestedAt: Long? = null,
    val pendingRaise: PendingRaise? = null,
    val analysisEnabled: Boolean = false,
    val analysisEndpoint: String = BuildConfig.ANALYSIS_ENDPOINT,
    val analysisJson: String? = null,
    val analysisAt: Long? = null,
    val analysisError: String? = null,
    val detectionHealth: DetectionHealthMonitor.Health = DetectionHealthMonitor.Health.OK,
    val detectionHealthVersion: Long = 0,
) {
    val plan: AllowancePlan get() = AllowancePlan(allowanceMinutes, scheduled)
    val checkpoint: CheckpointSettings get() = CheckpointSettings(ambition, task, taskMinutes)
    val enforcement: EnforcementConfig get() = EnforcementConfig(countViewerOpenedElsewhere, scope)

    fun withPlan(plan: AllowancePlan): Settings = copy(allowanceMinutes = plan.minutes, scheduled = plan.scheduled)
}

/**
 * Settings with a synchronous in-memory view: the accessibility service needs values immediately,
 * and persistence follows through [WriteQueue]. Mutate from the main thread only.
 */
class SettingsStore(private val dataStore: DataStore<Preferences>, private val writes: WriteQueue) {
    private val _state = MutableStateFlow(Settings())
    val state: StateFlow<Settings> = _state
    val current: Settings get() = _state.value

    suspend fun load() {
        _state.value = read(dataStore.data.first())
    }

    fun update(transform: (Settings) -> Settings): Settings {
        val next = transform(_state.value)
        if (next != _state.value) {
            _state.value = next
            writes.enqueue { dataStore.edit { write(next, it) } }
        }
        return next
    }

    private object Keys {
        val setupComplete = booleanPreferencesKey("setup_complete")
        val disclosureAccepted = booleanPreferencesKey("disclosure_accepted")
        val allowance = intPreferencesKey("allowance_minutes")
        val scheduledMinutes = intPreferencesKey("scheduled_minutes")
        val scheduledOn = longPreferencesKey("scheduled_on")
        val cycleDate = longPreferencesKey("cycle_date")
        val ambition = stringPreferencesKey("ambition")
        val task = stringPreferencesKey("task")
        val taskMinutes = intPreferencesKey("task_minutes")
        val increaseTiming = stringPreferencesKey("increase_timing")
        val scope = stringPreferencesKey("restriction_scope")
        val countElsewhere = booleanPreferencesKey("count_elsewhere")
        val warningNotifications = booleanPreferencesKey("warning_notifications")
        val theme = stringPreferencesKey("theme")
        val pinSalt = stringPreferencesKey("pin_salt")
        val pinHash = stringPreferencesKey("pin_hash")
        val pinIterations = intPreferencesKey("pin_iterations")
        val pinFailures = intPreferencesKey("pin_failures")
        val pinLockedUntil = longPreferencesKey("pin_locked_until")
        val pinRecoveryAt = longPreferencesKey("pin_recovery_at")
        val raiseAt = longPreferencesKey("raise_at")
        val raiseMinutes = intPreferencesKey("raise_minutes")
        val raiseTaskAt = longPreferencesKey("raise_task_at")
        val analysisEnabled = booleanPreferencesKey("analysis_enabled")
        val analysisEndpoint = stringPreferencesKey("analysis_endpoint")
        val analysisJson = stringPreferencesKey("analysis_json")
        val analysisAt = longPreferencesKey("analysis_at")
        val analysisError = stringPreferencesKey("analysis_error")
        val health = stringPreferencesKey("detection_health")
        val healthVersion = longPreferencesKey("detection_health_version")
    }

    private fun read(p: Preferences): Settings {
        val defaults = Settings()
        return Settings(
            setupComplete = p[Keys.setupComplete] ?: false,
            disclosureAccepted = p[Keys.disclosureAccepted] ?: false,
            allowanceMinutes = p[Keys.allowance] ?: 0,
            scheduled = p[Keys.scheduledMinutes]?.let { minutes ->
                p[Keys.scheduledOn]?.let { ScheduledAllowance(minutes, LocalDate.ofEpochDay(it)) }
            },
            cycleDate = p[Keys.cycleDate]?.let(LocalDate::ofEpochDay),
            ambition = p[Keys.ambition].orEmpty(),
            task = p[Keys.task].orEmpty(),
            taskMinutes = p[Keys.taskMinutes] ?: 0,
            increaseTiming = enumOr(p[Keys.increaseTiming], defaults.increaseTiming),
            scope = enumOr(p[Keys.scope], defaults.scope),
            countViewerOpenedElsewhere = p[Keys.countElsewhere] ?: true,
            warningNotifications = p[Keys.warningNotifications] ?: true,
            theme = enumOr(p[Keys.theme], defaults.theme),
            pin = p[Keys.pinHash]?.let { hash ->
                PinRecord(p[Keys.pinSalt].orEmpty(), hash, p[Keys.pinIterations] ?: 0)
            },
            lockout = LockoutState(p[Keys.pinFailures] ?: 0, p[Keys.pinLockedUntil] ?: 0),
            pinRecoveryRequestedAt = p[Keys.pinRecoveryAt],
            pendingRaise = p[Keys.raiseAt]?.let { at ->
                PendingRaise(at, p[Keys.raiseMinutes] ?: 0, p[Keys.raiseTaskAt])
            },
            analysisEnabled = p[Keys.analysisEnabled] ?: false,
            analysisEndpoint = p[Keys.analysisEndpoint] ?: defaults.analysisEndpoint,
            analysisJson = p[Keys.analysisJson],
            analysisAt = p[Keys.analysisAt],
            analysisError = p[Keys.analysisError],
            detectionHealth = enumOr(p[Keys.health], defaults.detectionHealth),
            detectionHealthVersion = p[Keys.healthVersion] ?: 0,
        )
    }

    private fun write(s: Settings, p: MutablePreferences) {
        p[Keys.setupComplete] = s.setupComplete
        p[Keys.disclosureAccepted] = s.disclosureAccepted
        p[Keys.allowance] = s.allowanceMinutes
        p.setOrRemove(Keys.scheduledMinutes, s.scheduled?.minutes)
        p.setOrRemove(Keys.scheduledOn, s.scheduled?.effectiveOn?.toEpochDay())
        p.setOrRemove(Keys.cycleDate, s.cycleDate?.toEpochDay())
        p[Keys.ambition] = s.ambition
        p[Keys.task] = s.task
        p[Keys.taskMinutes] = s.taskMinutes
        p[Keys.increaseTiming] = s.increaseTiming.name
        p[Keys.scope] = s.scope.name
        p[Keys.countElsewhere] = s.countViewerOpenedElsewhere
        p[Keys.warningNotifications] = s.warningNotifications
        p[Keys.theme] = s.theme.name
        p.setOrRemove(Keys.pinSalt, s.pin?.salt)
        p.setOrRemove(Keys.pinHash, s.pin?.hash)
        p.setOrRemove(Keys.pinIterations, s.pin?.iterations)
        p[Keys.pinFailures] = s.lockout.failures
        p[Keys.pinLockedUntil] = s.lockout.lockedUntilMillis
        p.setOrRemove(Keys.pinRecoveryAt, s.pinRecoveryRequestedAt)
        p.setOrRemove(Keys.raiseAt, s.pendingRaise?.requestedAtMillis)
        p.setOrRemove(Keys.raiseMinutes, s.pendingRaise?.minutes)
        p.setOrRemove(Keys.raiseTaskAt, s.pendingRaise?.taskStartedAtMillis)
        p[Keys.analysisEnabled] = s.analysisEnabled
        p[Keys.analysisEndpoint] = s.analysisEndpoint
        p.setOrRemove(Keys.analysisJson, s.analysisJson)
        p.setOrRemove(Keys.analysisAt, s.analysisAt)
        p.setOrRemove(Keys.analysisError, s.analysisError)
        p[Keys.health] = s.detectionHealth.name
        p[Keys.healthVersion] = s.detectionHealthVersion
    }

    private fun <T> MutablePreferences.setOrRemove(key: Preferences.Key<T>, value: T?) {
        if (value == null) remove(key) else set(key, value)
    }

    private inline fun <reified E : Enum<E>> enumOr(name: String?, default: E): E =
        enumValues<E>().firstOrNull { it.name == name } ?: default
}
