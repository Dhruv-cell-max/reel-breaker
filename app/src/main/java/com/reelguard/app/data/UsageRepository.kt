package com.reelguard.app.data

import com.reelguard.app.data.db.AllowanceChangeEntity
import com.reelguard.app.data.db.DayEntity
import com.reelguard.app.data.db.IncreaseAttemptEntity
import com.reelguard.app.data.db.ReelGuardDao
import com.reelguard.app.data.db.SessionEntity
import com.reelguard.core.allowance.AllowancePlan
import com.reelguard.core.allowance.AllowanceRules
import com.reelguard.core.stats.AllowanceChange
import com.reelguard.core.stats.AttemptOutcome
import com.reelguard.core.stats.ChangeType
import com.reelguard.core.stats.DayUsage
import com.reelguard.core.stats.IncreaseAttempt
import com.reelguard.core.tracking.CycleManager
import com.reelguard.core.tracking.CycleState
import com.reelguard.core.tracking.UsageLedger
import java.time.LocalDate
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map

data class History(
    val days: List<DayUsage>,
    val changes: List<AllowanceChange>,
    val attempts: List<IncreaseAttempt>,
    val sessions: List<SessionEntity>,
)

/**
 * Owns today's cycle (in memory, written through to Room) and the history.
 *
 * All mutating functions must be called on the main thread; the service and the UI share it.
 */
class UsageRepository(
    private val dao: ReelGuardDao,
    private val settings: SettingsStore,
    private val writes: WriteQueue,
    private val clock: ClockSource,
) : UsageLedger {
    private val days = HashMap<LocalDate, DayEntity>()
    private val attempts = LinkedHashMap<Long, IncreaseAttemptEntity>()
    private var current: CycleState? = null
    private var session: SessionEntity? = null

    private val _today = MutableStateFlow<CycleState?>(null)
    val today: StateFlow<CycleState?> = _today

    val storageFailing: StateFlow<Boolean> get() = writes.failing

    suspend fun load() {
        dao.allDays().forEach { days[LocalDate.ofEpochDay(it.epochDay)] = it }
        dao.allAttempts().forEach { attempts[it.atMillis] = it }
        val s = settings.current
        current = s.cycleDate?.let { days[it] }?.toCycle()
            // The stored plan is authoritative for the allowance.
            ?.copy(allowanceMillis = AllowanceRules.millis(s.allowanceMinutes))
        _today.value = current
        if (s.setupComplete) refresh()
    }

    /** Apply the daily reset if a new day has started. */
    fun refresh(): CycleState = cycleFor(clock.today())

    override fun cycleFor(today: LocalDate): CycleState {
        val resolution = CycleManager.resolve(current, settings.current.plan, today) { days[it]?.toCycle() }
        if (resolution.rolledOver) {
            settings.update { it.withPlan(resolution.plan).copy(cycleDate = resolution.state.date) }
            current = resolution.state
            persist(resolution.state)
            _today.value = resolution.state
        }
        return resolution.state
    }

    override fun update(state: CycleState) {
        if (state == current) return
        current = state
        _today.value = state
        persist(state)
    }

    override fun addToPreviousCycle(date: LocalDate, millis: Long) {
        val row = days[date] ?: return
        saveDay(row.copy(usedMillis = row.usedMillis + millis))
    }

    fun markProtectionSeen(date: LocalDate = refresh().date) {
        val row = days[date] ?: return
        saveDay(row.copy(protectionSeen = true))
    }

    fun recordBlockedAttempt(date: LocalDate) {
        val row = days[date] ?: return
        saveDay(row.copy(blockedAttempts = row.blockedAttempts + 1))
    }

    fun startSession(date: LocalDate, startedAtMillis: Long) {
        val entity = SessionEntity(startedAtMillis, date.toEpochDay(), 0)
        session = entity
        writes.enqueue { dao.upsertSession(entity) }
    }

    fun extendSession(millis: Long) {
        val entity = session ?: return
        val updated = entity.copy(durationMillis = entity.durationMillis + millis)
        session = updated
        writes.enqueue { dao.upsertSession(updated) }
    }

    fun endSession() {
        session = null
    }

    /** Store a new allowance plan and apply it to the running cycle. */
    fun applyPlan(plan: AllowancePlan) {
        val state = refresh()
        settings.update { it.withPlan(plan) }
        update(state.copy(allowanceMillis = AllowanceRules.millis(plan.minutes)))
    }

    fun recordChange(fromMinutes: Int?, toMinutes: Int, type: ChangeType, effectiveOn: LocalDate) {
        val entity = AllowanceChangeEntity(
            atMillis = clock.wallMillis(),
            epochDay = refresh().date.toEpochDay(),
            fromMinutes = fromMinutes,
            toMinutes = toMinutes,
            type = type.name,
            effectiveEpochDay = effectiveOn.toEpochDay(),
        )
        writes.enqueue { dao.insertChange(entity) }
    }

    fun saveAttempt(atMillis: Long, minutes: Int, outcome: AttemptOutcome) {
        val entity = IncreaseAttemptEntity(atMillis, refresh().date.toEpochDay(), minutes, outcome.name)
        saveAttempt(entity)
    }

    fun finishAttempt(atMillis: Long, outcome: AttemptOutcome) {
        val entity = attempts[atMillis] ?: return
        saveAttempt(entity.copy(outcome = outcome.name))
    }

    private fun saveAttempt(entity: IncreaseAttemptEntity) {
        attempts[entity.atMillis] = entity
        writes.enqueue { dao.upsertAttempt(entity) }
    }

    fun attemptsOn(date: LocalDate): Int = attempts.values.count { it.epochDay == date.toEpochDay() }

    val dayHistory: Flow<List<DayUsage>> = combine(dao.observeDays(), dao.observeSessions()) { rows, sessions ->
        toUsage(rows, sessions)
    }
    val changeHistory: Flow<List<AllowanceChange>> = dao.observeChanges().map { rows -> rows.map { it.toModel() } }
    val attemptHistory: Flow<List<IncreaseAttempt>> = dao.observeAttempts().map { rows -> rows.map { it.toModel() } }
    val sessionHistory: Flow<List<SessionEntity>> = dao.observeSessions()

    /** A consistent snapshot of everything stored (used for analysis). */
    suspend fun history(): History {
        writes.flush()
        val sessions = dao.allSessions()
        return History(
            days = toUsage(dao.allDays(), sessions),
            changes = dao.allChanges().map { it.toModel() },
            attempts = dao.allAttempts().map { it.toModel() },
            sessions = sessions,
        )
    }

    /** Removes all history except today's counter, which is still needed to enforce the limit. */
    suspend fun deleteHistory() {
        val keep = refresh().date
        val keepRow = days[keep]?.copy(blockedAttempts = 0)
        days.clear()
        keepRow?.let { days[keep] = it }
        attempts.clear()
        session = null
        settings.update { it.copy(pendingRaise = null, analysisJson = null, analysisAt = null, analysisError = null) }
        writes.enqueue {
            dao.deleteDaysExcept(keep.toEpochDay())
            keepRow?.let { dao.upsertDay(it) }
            dao.deleteSessions()
            dao.deleteChanges()
            dao.deleteAttempts()
        }
        writes.flush()
    }

    private fun persist(state: CycleState) {
        val existing = days[state.date]
        saveDay(
            DayEntity(
                epochDay = state.date.toEpochDay(),
                usedMillis = state.usedMillis,
                allowanceMillis = state.allowanceMillis,
                warned80 = state.warned80,
                warned95 = state.warned95,
                limitReachedAt = state.limitReachedAtMillis,
                protectionSeen = existing?.protectionSeen ?: false,
                blockedAttempts = existing?.blockedAttempts ?: 0,
            ),
        )
    }

    private fun saveDay(row: DayEntity) {
        val date = LocalDate.ofEpochDay(row.epochDay)
        if (days[date] == row) return
        days[date] = row
        writes.enqueue { dao.upsertDay(row) }
    }

    private fun toUsage(rows: List<DayEntity>, sessions: List<SessionEntity>): List<DayUsage> {
        val byDay = sessions.groupBy { it.epochDay }
        return rows.map { row ->
            val daySessions = byDay[row.epochDay].orEmpty()
            DayUsage(
                date = LocalDate.ofEpochDay(row.epochDay),
                usedMillis = row.usedMillis,
                allowanceMillis = row.allowanceMillis,
                limitReached = row.limitReachedAt != null ||
                    (row.allowanceMillis > 0 && row.usedMillis >= row.allowanceMillis),
                protectionSeen = row.protectionSeen,
                sessions = daySessions.size,
                longestSessionMillis = daySessions.maxOfOrNull { it.durationMillis } ?: 0,
                blockedAttempts = row.blockedAttempts,
                warned80 = row.warned80,
                warned95 = row.warned95,
            )
        }.sortedByDescending { it.date }
    }

    private fun DayEntity.toCycle() = CycleState(
        date = LocalDate.ofEpochDay(epochDay),
        usedMillis = usedMillis,
        allowanceMillis = allowanceMillis,
        warned80 = warned80,
        warned95 = warned95,
        limitReachedAtMillis = limitReachedAt,
    )

    private fun AllowanceChangeEntity.toModel() = AllowanceChange(
        date = LocalDate.ofEpochDay(epochDay),
        atMillis = atMillis,
        fromMinutes = fromMinutes,
        toMinutes = toMinutes,
        type = ChangeType.entries.firstOrNull { it.name == type } ?: ChangeType.REDUCTION,
        effectiveOn = LocalDate.ofEpochDay(effectiveEpochDay),
    )

    private fun IncreaseAttemptEntity.toModel() = IncreaseAttempt(
        date = LocalDate.ofEpochDay(epochDay),
        requestedMinutes = requestedMinutes,
        outcome = AttemptOutcome.entries.firstOrNull { it.name == outcome } ?: AttemptOutcome.ABANDONED,
    )
}
