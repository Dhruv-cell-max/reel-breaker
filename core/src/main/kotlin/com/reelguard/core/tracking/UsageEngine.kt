package com.reelguard.core.tracking

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * The single accounting state machine. It is fed one [Observation] at a time (on every relevant
 * accessibility event and once per second while Instagram is in front) and decides:
 *
 *  - how much Reels time to add, and to which day,
 *  - when a warning is due,
 *  - when Reels (or Instagram, if the user chose that) must be restricted.
 *
 * Time between two observations is counted only if the *earlier* one was counting, and only if the
 * gap is short; a long silence (doze, a frozen process) is never billed as viewing time.
 *
 * Not thread safe: call from a single thread.
 */
class UsageEngine(
    private val ledger: UsageLedger,
    private val warningPolicy: WarningPolicy = WarningPolicy(),
    private val maxGapMillis: Long = 5_000,
    private val sessionGapMillis: Long = 30_000,
    private val blockEpisodeGapMillis: Long = 10_000,
) {
    private data class Previous(
        val counting: Boolean,
        val elapsedMillis: Long,
        val wallMillis: Long,
        val date: LocalDate,
    )

    private var previous: Previous? = null
    private var sessionDate: LocalDate? = null
    private var lastCountedElapsed: Long? = null
    private var lastRestrictedElapsed: Long? = null

    fun observe(observation: Observation, config: EnforcementConfig): EngineResult {
        val effects = mutableListOf<Effect>()
        val today = localDate(observation.wallMillis, observation.zone)
        var state = ledger.cycleFor(today)

        state = countInterval(state, observation, effects)

        val onReels = when (observation.screen) {
            Screen.REELS_TAB -> true
            Screen.REELS_VIEWER -> config.countViewerOpenedElsewhere
            else -> false
        }
        val inInstagram = observation.screen != Screen.NOT_INSTAGRAM && observation.screen != Screen.SCREEN_OFF

        if (state.isExhausted && state.limitReachedAtMillis == null) {
            state = state.copy(limitReachedAtMillis = observation.wallMillis)
            effects += Effect.LimitReached(state.date)
        }

        val restrictTarget = when {
            !state.isExhausted -> null
            config.scope == RestrictionScope.WHOLE_INSTAGRAM && inInstagram -> RestrictTarget.INSTAGRAM
            onReels && observation.screen == Screen.REELS_TAB -> RestrictTarget.REELS_TAB
            onReels -> RestrictTarget.REELS_VIEWER
            else -> null
        }
        if (restrictTarget != null) {
            val last = lastRestrictedElapsed
            if (last == null || observation.elapsedMillis - last > blockEpisodeGapMillis) {
                effects += Effect.BlockedAttempt(state.date)
            }
            lastRestrictedElapsed = observation.elapsedMillis
        }

        val counting = onReels && !state.isExhausted

        if (counting) {
            warningPolicy.dueLevel(state)?.let { level ->
                state = state.copy(
                    warned80 = true,
                    warned95 = state.warned95 || level == WarningLevel.FINAL,
                )
                effects += Effect.WarningDue(level, state.usedMillis, state.allowanceMillis)
            }
        }

        updateSession(state, observation, counting, effects)

        previous = Previous(counting, observation.elapsedMillis, observation.wallMillis, state.date)
        ledger.update(state)
        return EngineResult(state, counting, restrictTarget, effects)
    }

    /** Forget the previous observation, e.g. when the accessibility service is interrupted. */
    fun interrupt(): List<Effect> {
        previous = null
        lastCountedElapsed = null
        return if (sessionDate != null) {
            sessionDate = null
            listOf(Effect.SessionEnded)
        } else {
            emptyList()
        }
    }

    private fun countInterval(
        current: CycleState,
        observation: Observation,
        effects: MutableList<Effect>,
    ): CycleState {
        val prev = previous ?: return current
        if (!prev.counting) return current
        val delta = observation.elapsedMillis - prev.elapsedMillis
        if (delta <= 0 || delta > maxGapMillis) return current

        var state = current
        var portion = delta
        if (state.date > prev.date) {
            // The interval straddles the reset: bill the part before local midnight to yesterday.
            val midnight = state.date.atStartOfDay(observation.zone).toInstant().toEpochMilli()
            val before = (midnight - prev.wallMillis).coerceIn(0, delta)
            if (before > 0) {
                ledger.addToPreviousCycle(prev.date, before)
                effects += Effect.Counted(prev.date, before)
                if (sessionDate == prev.date) effects += Effect.SessionProgressed(before)
            }
            portion = delta - before
        }

        // Never record more than the allowance: enforcement starts exactly at the limit.
        portion = portion.coerceAtMost(state.remainingMillis)
        if (portion > 0) {
            state = state.copy(usedMillis = state.usedMillis + portion)
            effects += Effect.Counted(state.date, portion)
            if (sessionDate == state.date) effects += Effect.SessionProgressed(portion)
            lastCountedElapsed = observation.elapsedMillis
        }
        return state
    }

    private fun updateSession(
        state: CycleState,
        observation: Observation,
        counting: Boolean,
        effects: MutableList<Effect>,
    ) {
        if (sessionDate != null) {
            // Brief detours (reading a comment author's profile, say) stay in the same session.
            val idleSince = lastCountedElapsed
            val idleTooLong = idleSince != null && observation.elapsedMillis - idleSince > sessionGapMillis
            if (observation.screen == Screen.SCREEN_OFF || idleTooLong || sessionDate != state.date) {
                sessionDate = null
                effects += Effect.SessionEnded
            }
        }
        if (counting && sessionDate == null) {
            sessionDate = state.date
            lastCountedElapsed = observation.elapsedMillis
            effects += Effect.SessionStarted(state.date, observation.wallMillis)
        }
    }

    private fun localDate(wallMillis: Long, zone: ZoneId): LocalDate =
        Instant.ofEpochMilli(wallMillis).atZone(zone).toLocalDate()
}
