package com.reelguard.core.tracking

import java.time.LocalDate
import java.time.ZoneId

/** What the accessibility layer currently sees. */
enum class Screen {
    /** Full-screen Reels player inside the Reels tab. */
    REELS_TAB,

    /** Full-screen Reels player opened from messages, a profile, Explore or the feed. */
    REELS_VIEWER,

    /** A positively identified non-Reels area of Instagram. */
    INSTAGRAM_OTHER,

    /** Instagram is in front but the section cannot be verified. Never counted. */
    INSTAGRAM_UNCERTAIN,

    /** Another app, the launcher or system UI is in front. */
    NOT_INSTAGRAM,

    /** Display off or device locked. */
    SCREEN_OFF,
}

/**
 * @param elapsedMillis monotonic clock (SystemClock.elapsedRealtime); used for durations.
 * @param wallMillis wall clock; used only to decide which calendar day time belongs to.
 */
data class Observation(
    val screen: Screen,
    val elapsedMillis: Long,
    val wallMillis: Long,
    val zone: ZoneId,
)

enum class RestrictionScope {
    /** Block only the Reels player. The default. */
    REELS_SECTION,

    /** Block all of Instagram once the allowance is used. Only ever chosen explicitly by the user. */
    WHOLE_INSTAGRAM,
}

data class EnforcementConfig(
    /** Whether the full-screen player counts when opened from messages, profiles, Explore or the feed. */
    val countViewerOpenedElsewhere: Boolean = true,
    val scope: RestrictionScope = RestrictionScope.REELS_SECTION,
)

/** Usage and warning state for one daily allowance cycle. */
data class CycleState(
    val date: LocalDate,
    val usedMillis: Long,
    val allowanceMillis: Long,
    val warned80: Boolean = false,
    val warned95: Boolean = false,
    val limitReachedAtMillis: Long? = null,
) {
    val remainingMillis: Long get() = (allowanceMillis - usedMillis).coerceAtLeast(0)
    val isExhausted: Boolean get() = usedMillis >= allowanceMillis
    val percentUsed: Int
        get() = if (allowanceMillis <= 0) 100 else ((usedMillis * 100) / allowanceMillis).toInt()
}

/**
 * Persistence boundary used by [UsageEngine]. Implementations keep the current cycle in memory
 * (writing through to storage), so these calls are cheap and synchronous.
 */
interface UsageLedger {
    /** The cycle that applies on [today], rolling over (and applying scheduled changes) if needed. */
    fun cycleFor(today: LocalDate): CycleState

    /** Persist a new state of the current cycle. */
    fun update(state: CycleState)

    /** Add time that belongs to a cycle that has just ended (used when a session spans midnight). */
    fun addToPreviousCycle(date: LocalDate, millis: Long)
}

enum class RestrictTarget { REELS_TAB, REELS_VIEWER, INSTAGRAM }

sealed interface Effect {
    data class Counted(val date: LocalDate, val millis: Long) : Effect
    data class SessionStarted(val date: LocalDate, val startedAtMillis: Long) : Effect
    data class SessionProgressed(val millis: Long) : Effect
    data object SessionEnded : Effect
    data class WarningDue(
        val level: WarningLevel,
        val usedMillis: Long,
        val allowanceMillis: Long,
    ) : Effect

    data class LimitReached(val date: LocalDate) : Effect

    /** The user tried to open restricted content; emitted once per attempt, not once per tick. */
    data class BlockedAttempt(val date: LocalDate) : Effect
}

data class EngineResult(
    val state: CycleState,
    val counting: Boolean,
    val restrictTarget: RestrictTarget?,
    val effects: List<Effect>,
)
