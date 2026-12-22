package com.reelguard.core.tracking

import com.reelguard.core.allowance.AllowancePlan
import com.reelguard.core.allowance.AllowanceRules
import com.reelguard.core.allowance.ScheduledAllowance
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** In-memory ledger using the same rollover rules as the app's repository. */
private class FakeLedger(allowanceMinutes: Int) : UsageLedger {
    var plan = AllowancePlan(allowanceMinutes)
    var current: CycleState? = null
    val days = mutableMapOf<LocalDate, CycleState>()

    override fun cycleFor(today: LocalDate): CycleState {
        val resolution = CycleManager.resolve(current, plan, today) { days[it] }
        plan = resolution.plan
        current = resolution.state
        days[resolution.state.date] = resolution.state
        return resolution.state
    }

    override fun update(state: CycleState) {
        current = state
        days[state.date] = state
    }

    override fun addToPreviousCycle(date: LocalDate, millis: Long) {
        days[date] = days.getValue(date).let { it.copy(usedMillis = it.usedMillis + millis) }
    }
}

/** Drives the engine once per simulated second, like the service heartbeat. */
private class Simulator(
    val ledger: FakeLedger,
    var zone: ZoneId = ZoneId.of("Asia/Kolkata"),
    start: LocalDateTime = LocalDateTime.of(2026, 12, 22, 10, 0),
    var config: EnforcementConfig = EnforcementConfig(),
) {
    var engine = UsageEngine(ledger)
    var elapsed = 1_000_000L
    var wall = start.atZone(zone).toInstant().toEpochMilli()
    val effects = mutableListOf<Effect>()
    lateinit var last: EngineResult

    fun observe(screen: Screen): EngineResult {
        last = engine.observe(Observation(screen, elapsed, wall, zone), config)
        effects += last.effects
        return last
    }

    /** Stay on [screen] for [seconds], observing every second. */
    fun stay(screen: Screen, seconds: Int): EngineResult {
        repeat(seconds) {
            observe(screen)
            advance(1_000)
        }
        return observe(screen)
    }

    fun advance(millis: Long) {
        elapsed += millis
        wall += millis
    }

    val used get() = ledger.current!!.usedMillis
    inline fun <reified T : Effect> count() = effects.filterIsInstance<T>().size
}

class UsageEngineTest {
    private fun sim(minutes: Int = 30) = Simulator(FakeLedger(minutes))

    @Test
    fun initialAllowanceIsAppliedToTheFirstCycle() {
        val s = sim(45)
        s.observe(Screen.INSTAGRAM_OTHER)
        assertEquals(45 * 60_000L, s.last.state.allowanceMillis)
        assertEquals(0L, s.used)
        assertEquals(0, s.last.state.percentUsed)
    }

    @Test
    fun reelsTimeAccumulatesAccurately() {
        val s = sim()
        s.stay(Screen.REELS_TAB, 90)
        s.observe(Screen.NOT_INSTAGRAM)
        assertEquals(90_000L, s.used)
        assertEquals(90_000L, s.effects.filterIsInstance<Effect.Counted>().sumOf { it.millis })
    }

    @Test
    fun nothingButReelsIsCounted() {
        val s = sim()
        for (screen in listOf(
            Screen.INSTAGRAM_OTHER,
            Screen.INSTAGRAM_UNCERTAIN,
            Screen.NOT_INSTAGRAM,
            Screen.SCREEN_OFF,
        )) {
            s.stay(screen, 120)
        }
        assertEquals(0L, s.used)
        assertFalse(s.last.counting)
    }

    @Test
    fun countingStopsWhenLeavingReels() {
        val s = sim()
        s.stay(Screen.REELS_TAB, 10)
        s.advance(1_000)
        s.observe(Screen.INSTAGRAM_OTHER)
        s.stay(Screen.INSTAGRAM_OTHER, 60)
        // Only the interval up to the observation that noticed the change is billed.
        assertEquals(11_000L, s.used)
    }

    @Test
    fun longGapsAreNeverBilled() {
        val s = sim()
        s.stay(Screen.REELS_TAB, 5)
        // The process was frozen (or the device dozed) for ten minutes.
        s.advance(600_000)
        s.observe(Screen.REELS_TAB)
        s.stay(Screen.REELS_TAB, 5)
        assertEquals(10_000L, s.used)
    }

    @Test
    fun repeatedObservationsAtTheSameInstantDoNotDoubleCount() {
        val s = sim()
        s.observe(Screen.REELS_TAB)
        s.advance(1_000)
        repeat(20) { s.observe(Screen.REELS_TAB) }
        assertEquals(1_000L, s.used)
    }

    @Test
    fun viewerOpenedElsewhereFollowsTheSetting() {
        val counted = sim()
        counted.stay(Screen.REELS_VIEWER, 10)
        assertEquals(10_000L, counted.used)

        val ignored = sim()
        ignored.config = EnforcementConfig(countViewerOpenedElsewhere = false)
        ignored.stay(Screen.REELS_VIEWER, 10)
        assertEquals(0L, ignored.used)
    }

    @Test
    fun thirtyMinuteExampleWarnsAt80And95AndRestrictsAt100() {
        val s = sim(30)
        s.stay(Screen.REELS_TAB, 24 * 60 - 1)
        assertEquals(0, s.count<Effect.WarningDue>())

        s.advance(1_000)
        s.observe(Screen.REELS_TAB)
        val first = s.effects.filterIsInstance<Effect.WarningDue>().single()
        assertEquals(WarningLevel.FIRST, first.level)
        assertEquals(24 * 60_000L, first.usedMillis)

        s.stay(Screen.REELS_TAB, 270) // to 28:30
        val warnings = s.effects.filterIsInstance<Effect.WarningDue>()
        assertEquals(listOf(WarningLevel.FIRST, WarningLevel.FINAL), warnings.map { it.level })
        assertEquals(28 * 60_000L + 30_000L, warnings[1].usedMillis)
        assertNull(s.last.restrictTarget)

        s.stay(Screen.REELS_TAB, 89)
        assertNull("still allowed one second before the limit", s.last.restrictTarget)
        s.advance(1_000)
        s.observe(Screen.REELS_TAB)
        assertEquals(RestrictTarget.REELS_TAB, s.last.restrictTarget)
        assertEquals(30 * 60_000L, s.used)
        assertEquals(1, s.count<Effect.LimitReached>())
        assertEquals(2, s.count<Effect.WarningDue>())
    }

    @Test
    fun warningsAreNotRepeatedAfterLeavingAndReturning() {
        val s = sim(10)
        s.stay(Screen.REELS_TAB, 8 * 60 + 5)
        repeat(5) {
            s.stay(Screen.INSTAGRAM_OTHER, 45)
            s.stay(Screen.REELS_TAB, 1)
        }
        assertEquals(1, s.count<Effect.WarningDue>())
    }

    @Test
    fun jumpingPastBothThresholdsShowsOnlyTheFinalWarning() {
        val s = sim(30)
        s.stay(Screen.REELS_TAB, 20 * 60)
        // Allowance reduced to 21 minutes while away: 20 of 21 minutes is past both thresholds.
        s.ledger.update(s.ledger.current!!.copy(allowanceMillis = AllowanceRules.millis(21)))
        s.stay(Screen.REELS_TAB, 1)
        assertEquals(listOf(WarningLevel.FINAL), s.effects.filterIsInstance<Effect.WarningDue>().map { it.level })
        assertTrue(s.ledger.current!!.warned80)
    }

    @Test
    fun restrictedUsageDoesNotKeepGrowingAndAttemptsAreCountedOncePerEpisode() {
        val s = sim(1)
        s.stay(Screen.REELS_TAB, 60)
        s.stay(Screen.REELS_TAB, 30) // overlay up, player still detected
        assertEquals(60_000L, s.used)
        assertEquals(1, s.count<Effect.BlockedAttempt>())

        s.stay(Screen.INSTAGRAM_OTHER, 20)
        assertNull("other sections stay usable", s.last.restrictTarget)
        s.observe(Screen.REELS_VIEWER)
        assertEquals(RestrictTarget.REELS_VIEWER, s.last.restrictTarget)
        assertEquals(2, s.count<Effect.BlockedAttempt>())
    }

    @Test
    fun reelsOnlyRestrictionLeavesTheRestOfInstagramAlone() {
        val s = sim(1)
        s.stay(Screen.REELS_TAB, 61)
        for (screen in listOf(Screen.INSTAGRAM_OTHER, Screen.INSTAGRAM_UNCERTAIN)) {
            assertNull(s.observe(screen).restrictTarget)
        }
    }

    @Test
    fun wholeInstagramModeRestrictsEveryInstagramScreenButOnlyWhenChosen() {
        val s = sim(1)
        s.config = EnforcementConfig(scope = RestrictionScope.WHOLE_INSTAGRAM)
        s.stay(Screen.REELS_TAB, 61)
        assertEquals(RestrictTarget.INSTAGRAM, s.observe(Screen.INSTAGRAM_OTHER).restrictTarget)
        assertNull(s.observe(Screen.NOT_INSTAGRAM).restrictTarget)
    }

    @Test
    fun midnightStartsAFreshCycleAndSplitsTheSession() {
        val ledger = FakeLedger(10)
        val s = Simulator(ledger, start = LocalDateTime.of(2026, 12, 22, 23, 55))
        s.stay(Screen.REELS_TAB, 9 * 60 + 40)
        val yesterday = ledger.days.getValue(LocalDate.of(2026, 12, 22))
        val today = ledger.days.getValue(LocalDate.of(2026, 12, 23))
        assertEquals(5 * 60_000L, yesterday.usedMillis)
        assertEquals(4 * 60_000L + 40_000L, today.usedMillis)
        assertFalse(today.warned80)
        assertEquals(2, s.count<Effect.SessionStarted>())
        assertEquals(0, s.count<Effect.LimitReached>())
    }

    @Test
    fun restrictionIsLiftedByTheDailyReset() {
        val s = sim(1)
        s.stay(Screen.REELS_TAB, 61)
        assertEquals(RestrictTarget.REELS_TAB, s.last.restrictTarget)
        s.stay(Screen.NOT_INSTAGRAM, 1)
        s.advance(24 * 3_600_000L)
        s.observe(Screen.REELS_TAB)
        assertNull(s.last.restrictTarget)
        assertEquals(0L, s.last.state.usedMillis)
        assertFalse(s.last.state.warned95)
    }

    @Test
    fun scheduledIncreaseAppliesAtTheReset() {
        val s = sim(10)
        s.observe(Screen.INSTAGRAM_OTHER)
        s.ledger.plan = AllowancePlan(10, ScheduledAllowance(20, LocalDate.of(2026, 12, 23)))
        s.observe(Screen.INSTAGRAM_OTHER)
        assertEquals(AllowanceRules.millis(10), s.last.state.allowanceMillis)
        s.advance(24 * 3_600_000L)
        s.observe(Screen.INSTAGRAM_OTHER)
        assertEquals(AllowanceRules.millis(20), s.last.state.allowanceMillis)
        assertNull(s.ledger.plan.scheduled)
    }

    @Test
    fun travellingWestAcrossMidnightDoesNotGrantAFreshOrOldAllowance() {
        val ledger = FakeLedger(5)
        val s = Simulator(ledger, start = LocalDateTime.of(2026, 12, 23, 0, 10))
        s.stay(Screen.REELS_TAB, 120)
        s.observe(Screen.NOT_INSTAGRAM)
        s.zone = ZoneId.of("Europe/London") // local time is now the previous evening
        s.stay(Screen.REELS_TAB, 60)
        assertEquals(LocalDate.of(2026, 12, 23), ledger.current!!.date)
        assertEquals(180_000L, ledger.current!!.usedMillis)
    }

    @Test
    fun aRestartRecoversFromTheStoredCycleWithoutCountingTheDowntime() {
        val ledger = FakeLedger(10)
        val s = Simulator(ledger)
        s.stay(Screen.REELS_TAB, 8 * 60 + 1)
        // Device reboots: new engine, monotonic clock restarts, same persisted ledger.
        s.engine = UsageEngine(ledger)
        s.elapsed = 5_000
        s.wall += 300_000
        s.stay(Screen.REELS_TAB, 10)
        assertEquals(8 * 60_000L + 11_000L, s.used)
        assertEquals("the 80% warning is not repeated after a restart", 1, s.count<Effect.WarningDue>())
    }

    @Test
    fun screenOffEndsTheSession() {
        val s = sim()
        s.stay(Screen.REELS_TAB, 10)
        s.observe(Screen.SCREEN_OFF)
        assertEquals(1, s.count<Effect.SessionStarted>())
        assertEquals(1, s.count<Effect.SessionEnded>())
    }

    @Test
    fun shortDetoursKeepOneSessionLongOnesStartANewOne() {
        val s = sim()
        s.stay(Screen.REELS_TAB, 10)
        s.stay(Screen.INSTAGRAM_OTHER, 15)
        s.stay(Screen.REELS_TAB, 10)
        assertEquals(1, s.count<Effect.SessionStarted>())
        s.stay(Screen.INSTAGRAM_OTHER, 45)
        s.stay(Screen.REELS_TAB, 5)
        assertEquals(2, s.count<Effect.SessionStarted>())
        val sessionMillis = s.effects.filterIsInstance<Effect.SessionProgressed>().sumOf { it.millis }
        assertEquals("every counted second belongs to a session", s.used, sessionMillis)
    }

    @Test
    fun interruptingForgetsThePreviousObservation() {
        val s = sim()
        s.stay(Screen.REELS_TAB, 3)
        s.engine.interrupt()
        s.advance(1_000)
        s.observe(Screen.REELS_TAB)
        assertEquals(3_000L, s.used)
    }
}
