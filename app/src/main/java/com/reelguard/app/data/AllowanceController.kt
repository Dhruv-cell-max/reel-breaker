package com.reelguard.app.data

import com.reelguard.core.allowance.AllowancePlan
import com.reelguard.core.allowance.AllowanceRules
import com.reelguard.core.allowance.IncreaseTiming
import com.reelguard.core.checkpoint.CheckpointPass
import com.reelguard.core.stats.AttemptOutcome
import com.reelguard.core.stats.ChangeType

private const val REQUEST_EXPIRY_MILLIS = 24 * 60 * 60_000L

/**
 * Every allowance change goes through here. Reductions are immediate and free; raises need a
 * [CheckpointPass], and by default only take effect the next day.
 */
class AllowanceController(
    private val repository: UsageRepository,
    private val settings: SettingsStore,
    private val clock: ClockSource,
) {
    fun setInitial(minutes: Int) {
        require(AllowanceRules.isValid(minutes)) { "Allowance out of range" }
        settings.update { it.copy(allowanceMinutes = minutes, scheduled = null) }
        repository.applyPlan(AllowancePlan(minutes))
        repository.recordChange(null, minutes, ChangeType.INITIAL, repository.refresh().date)
    }

    fun reduce(minutes: Int, fromSuggestion: Boolean = false) {
        val date = repository.refresh().date
        val plan = settings.current.plan
        val next = AllowanceRules.reduce(plan, minutes)
        abandonRaise()
        plan.scheduled?.let {
            repository.recordChange(plan.minutes, it.minutes, ChangeType.CANCELLED_INCREASE, date)
        }
        repository.applyPlan(next)
        val type = if (fromSuggestion) ChangeType.SUGGESTION_REDUCTION else ChangeType.REDUCTION
        repository.recordChange(plan.minutes, minutes, type, date)
    }

    fun cancelScheduled() {
        val date = repository.refresh().date
        val plan = settings.current.plan
        val scheduled = plan.scheduled ?: return
        settings.update { it.copy(scheduled = null) }
        repository.recordChange(plan.minutes, scheduled.minutes, ChangeType.CANCELLED_INCREASE, date)
    }

    /** Start, or resume, a request to raise the limit. Each request is recorded. */
    fun beginRaise(minutes: Int): PendingRaise {
        expireStaleRequest()
        val pending = settings.current.pendingRaise
        if (pending != null && pending.minutes == minutes) return pending
        abandonRaise()
        val request = PendingRaise(clock.wallMillis(), minutes)
        settings.update { it.copy(pendingRaise = request) }
        repository.saveAttempt(request.requestedAtMillis, minutes, AttemptOutcome.IN_PROGRESS)
        return request
    }

    fun startTask() {
        settings.update { s ->
            s.copy(pendingRaise = s.pendingRaise?.copy(taskStartedAtMillis = clock.wallMillis()))
        }
    }

    fun abandonRaise() {
        val pending = settings.current.pendingRaise ?: return
        repository.finishAttempt(pending.requestedAtMillis, AttemptOutcome.ABANDONED)
        settings.update { it.copy(pendingRaise = null) }
    }

    fun expireStaleRequest() {
        val pending = settings.current.pendingRaise ?: return
        if (clock.wallMillis() - pending.requestedAtMillis > REQUEST_EXPIRY_MILLIS) abandonRaise()
    }

    /** Returns false if the request no longer makes sense (e.g. the limit already caught up). */
    fun completeRaise(pass: CheckpointPass, timing: IncreaseTiming): Boolean {
        val date = repository.refresh().date
        val pending = settings.current.pendingRaise ?: return false
        val plan = settings.current.plan
        if (pending.minutes != pass.approvedMinutes || pass.approvedMinutes <= plan.minutes) {
            abandonRaise()
            return false
        }
        val next = AllowanceRules.increase(plan, pass, timing, date)
        if (timing == IncreaseTiming.IMMEDIATE) {
            repository.applyPlan(next)
            repository.recordChange(plan.minutes, pass.approvedMinutes, ChangeType.INCREASE, date)
        } else {
            settings.update { it.withPlan(next) }
            repository.recordChange(plan.minutes, pass.approvedMinutes, ChangeType.SCHEDULED_INCREASE, date.plusDays(1))
        }
        repository.finishAttempt(pending.requestedAtMillis, AttemptOutcome.COMPLETED)
        settings.update { it.copy(pendingRaise = null) }
        return true
    }

    /** Requests made today before the one in progress. */
    fun priorRequestsToday(): Int {
        val count = repository.attemptsOn(repository.refresh().date)
        return if (settings.current.pendingRaise != null) (count - 1).coerceAtLeast(0) else count
    }
}
