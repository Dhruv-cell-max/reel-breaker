package com.reelguard.app.tracking

import com.reelguard.app.data.ClockSource
import com.reelguard.app.data.SettingsStore
import com.reelguard.app.data.UsageRepository
import com.reelguard.core.detection.Classification
import com.reelguard.core.detection.DetectionHealthMonitor
import com.reelguard.core.detection.NodeFact
import com.reelguard.core.tracking.Effect
import com.reelguard.core.tracking.EngineResult
import com.reelguard.core.tracking.Observation
import com.reelguard.core.tracking.RestrictTarget
import com.reelguard.core.tracking.Screen
import com.reelguard.core.tracking.UsageEngine
import com.reelguard.core.tracking.WarningLevel
import java.time.Instant

/** What the accessibility layer saw on one pass. */
data class ScreenSnapshot(
    val screen: Screen,
    val classification: Classification? = null,
    val facts: List<NodeFact> = emptyList(),
    /** Every named element on screen; only read while the user records them for troubleshooting. */
    val layout: List<NodeFact>? = null,
)

data class RestrictionModel(
    val usedMillis: Long,
    val allowanceMillis: Long,
    val resetInMillis: Long,
    val wholeInstagram: Boolean,
    /** ReelGuard tried to leave Reels and could not; the player stays covered. */
    val exitFailed: Boolean,
)

data class WarningModel(
    val level: WarningLevel,
    val usedMillis: Long,
    val remainingMillis: Long,
)

interface OverlayPresenter {
    val restrictionVisible: Boolean
    val warningVisible: Boolean
    fun showRestriction(model: RestrictionModel)
    fun dismissRestriction()
    fun showWarning(model: WarningModel)
    fun dismissWarning()
}

interface DeviceActions {
    fun pressBack(): Boolean

    /** Select Instagram's home tab; false if it can't be found. */
    fun openInstagramHomeTab(): Boolean
    fun goToHomeScreen(): Boolean
    fun openReelGuard()
}

interface TrackingNotifier {
    fun warning(model: WarningModel)
    fun detectionProblem()
    fun clearDetectionProblem()
}

private const val EXIT_COOLDOWN_MILLIS = 1_200L
private const val MAX_EXIT_ATTEMPTS = 3
private const val FIRST_WARNING_MILLIS = 10_000L

/**
 * Turns screen snapshots into time accounting, warnings and restriction. Feed it on every
 * relevant accessibility event and about once a second while Instagram is in front.
 * Main thread only.
 */
class TrackingController(
    private val repository: UsageRepository,
    private val settings: SettingsStore,
    private val clock: ClockSource,
    private val elapsedMillis: () -> Long,
    private val overlay: OverlayPresenter,
    private val actions: DeviceActions,
    private val notifier: TrackingNotifier,
    private val log: DetectionLog,
    private val instagramVersion: Long,
) {
    private val engine = UsageEngine(repository)
    private val health: DetectionHealthMonitor

    private var exitAttempts = 0
    private var lastExitAt: Long? = null

    private data class ActiveWarning(val level: WarningLevel, val shownAt: Long)

    private var activeWarning: ActiveWarning? = null

    init {
        // A new Instagram version deserves a fresh look before we keep reporting a problem.
        val stored = settings.current
        val initial = if (stored.detectionHealthVersion == instagramVersion) {
            stored.detectionHealth
        } else {
            DetectionHealthMonitor.Health.OK
        }
        health = DetectionHealthMonitor(initial = initial)
        publishHealth(initial)
    }

    fun onSnapshot(snapshot: ScreenSnapshot): EngineResult? {
        val current = settings.current
        if (!current.setupComplete) {
            clearOverlays()
            return null
        }
        val now = elapsedMillis()
        val wall = clock.wallMillis()

        if (snapshot.classification != null) {
            publishHealth(health.record(snapshot.classification, now))
        } else {
            health.pause()
        }
        log.record(wall, snapshot)

        val result = engine.observe(
            Observation(snapshot.screen, now, wall, clock.zone()),
            current.enforcement,
        )
        apply(result.effects)
        repository.markProtectionSeen(result.state.date)

        val inInstagram = snapshot.screen != Screen.NOT_INSTAGRAM && snapshot.screen != Screen.SCREEN_OFF
        val target = result.restrictTarget
        when {
            target != null -> enforce(target, snapshot.screen, result, now)
            !inInstagram -> clearOverlays()
            else -> {
                exitAttempts = 0
                if (overlay.restrictionVisible && !result.state.isExhausted) overlay.dismissRestriction()
                else if (overlay.restrictionVisible) overlay.showRestriction(restrictionModel(result, false))
                updateWarning(result, snapshot.screen, now)
            }
        }
        return result
    }

    /** The service was interrupted or is shutting down. */
    fun onInterrupted() {
        apply(engine.interrupt())
        health.pause()
        clearOverlays()
    }

    // Buttons on the overlays.

    fun onRestrictionContinue() {
        exitAttempts = 0
        lastExitAt = null
        overlay.dismissRestriction()
    }

    fun onRestrictionGoHomeFeed() {
        onRestrictionContinue()
        if (!actions.openInstagramHomeTab()) actions.pressBack()
    }

    fun onRestrictionLeave() {
        onRestrictionContinue()
        actions.goToHomeScreen()
    }

    fun onRestrictionOpenApp() {
        onRestrictionContinue()
        actions.openReelGuard()
    }

    fun onWarningDismissed() {
        activeWarning = null
        overlay.dismissWarning()
    }

    fun onWarningLeaveReels() {
        onWarningDismissed()
        if (!actions.openInstagramHomeTab()) actions.pressBack()
    }

    private fun apply(effects: List<Effect>) {
        effects.forEach { effect ->
            when (effect) {
                is Effect.SessionStarted -> repository.startSession(effect.date, effect.startedAtMillis)
                is Effect.SessionProgressed -> repository.extendSession(effect.millis)
                Effect.SessionEnded -> repository.endSession()
                is Effect.BlockedAttempt -> repository.recordBlockedAttempt(effect.date)
                is Effect.WarningDue -> {
                    val model = WarningModel(
                        effect.level,
                        effect.usedMillis,
                        (effect.allowanceMillis - effect.usedMillis).coerceAtLeast(0),
                    )
                    activeWarning = ActiveWarning(effect.level, elapsedMillis())
                    overlay.showWarning(model)
                    if (settings.current.warningNotifications) notifier.warning(model)
                }
                // Usage is written through the ledger; the limit is handled via restrictTarget.
                is Effect.Counted, is Effect.LimitReached -> Unit
            }
        }
    }

    /** Keep the remaining time current, and take the warning away once it no longer applies. */
    private fun updateWarning(result: EngineResult, screen: Screen, now: Long) {
        val warning = activeWarning ?: return
        val onReels = screen == Screen.REELS_TAB || screen == Screen.REELS_VIEWER
        val expired = warning.level == WarningLevel.FIRST && now - warning.shownAt >= FIRST_WARNING_MILLIS
        if (!onReels || expired || !overlay.warningVisible) {
            onWarningDismissed()
        } else {
            overlay.showWarning(WarningModel(warning.level, result.state.usedMillis, result.state.remainingMillis))
        }
    }

    private fun enforce(target: RestrictTarget, screen: Screen, result: EngineResult, now: Long) {
        onWarningDismissed()
        val wholeApp = target == RestrictTarget.INSTAGRAM
        overlay.showRestriction(restrictionModel(result, exitFailed = !wholeApp && exitAttempts >= MAX_EXIT_ATTEMPTS))

        // Covering a Reel does not stop it, and Android 15+ can refuse audio focus to an app that is
        // not on screen. So the player is always left, also when all of Instagram is paused.
        if (screen != Screen.REELS_TAB && screen != Screen.REELS_VIEWER) {
            exitAttempts = 0
            return
        }
        val last = lastExitAt
        if (exitAttempts < MAX_EXIT_ATTEMPTS && (last == null || now - last >= EXIT_COOLDOWN_MILLIS)) {
            exitAttempts++
            lastExitAt = now
            // Leave the player: select Home from the Reels tab, or go back from a viewer.
            if (screen != Screen.REELS_TAB || !actions.openInstagramHomeTab()) actions.pressBack()
        }
    }

    private fun restrictionModel(result: EngineResult, exitFailed: Boolean): RestrictionModel {
        val zone = clock.zone()
        val wall = clock.wallMillis()
        val tomorrow = Instant.ofEpochMilli(wall).atZone(zone).toLocalDate().plusDays(1)
        val resetIn = tomorrow.atStartOfDay(zone).toInstant().toEpochMilli() - wall
        return RestrictionModel(
            usedMillis = result.state.usedMillis,
            allowanceMillis = result.state.allowanceMillis,
            resetInMillis = resetIn.coerceAtLeast(0),
            wholeInstagram = result.restrictTarget == RestrictTarget.INSTAGRAM,
            exitFailed = exitFailed,
        )
    }

    private fun clearOverlays() {
        activeWarning = null
        exitAttempts = 0
        if (overlay.warningVisible) overlay.dismissWarning()
        if (overlay.restrictionVisible) overlay.dismissRestriction()
    }

    private fun publishHealth(value: DetectionHealthMonitor.Health) {
        val stored = settings.current
        if (stored.detectionHealth == value && stored.detectionHealthVersion == instagramVersion) return
        settings.update { it.copy(detectionHealth = value, detectionHealthVersion = instagramVersion) }
        if (value == DetectionHealthMonitor.Health.OK) notifier.clearDetectionProblem() else notifier.detectionProblem()
    }
}
