package com.reelguard.core.allowance

import com.reelguard.core.checkpoint.CheckpointPass
import java.time.LocalDate

/** A raise that has passed the checkpoint and starts on a later day. */
data class ScheduledAllowance(val minutes: Int, val effectiveOn: LocalDate)

data class AllowancePlan(val minutes: Int, val scheduled: ScheduledAllowance? = null)

enum class ChangeKind { REDUCTION, INCREASE, UNCHANGED }

enum class IncreaseTiming {
    /** A raise applies from the next daily reset. The recommended default. */
    NEXT_DAY,

    /** A raise applies as soon as the checkpoint is completed. */
    IMMEDIATE,
}

object AllowanceRules {
    const val MIN_MINUTES = 1
    const val MAX_MINUTES = 24 * 60

    fun isValid(minutes: Int): Boolean = minutes in MIN_MINUTES..MAX_MINUTES

    fun millis(minutes: Int): Long = minutes * 60_000L

    fun kind(currentMinutes: Int, requestedMinutes: Int): ChangeKind = when {
        requestedMinutes < currentMinutes -> ChangeKind.REDUCTION
        requestedMinutes > currentMinutes -> ChangeKind.INCREASE
        else -> ChangeKind.UNCHANGED
    }

    /**
     * Reducing is always immediate and needs no authentication. It also cancels any scheduled raise,
     * because the newer, tighter choice wins.
     */
    fun reduce(plan: AllowancePlan, minutes: Int): AllowancePlan {
        require(isValid(minutes)) { "Allowance out of range: $minutes" }
        require(minutes < plan.minutes) { "Not a reduction: ${plan.minutes} -> $minutes" }
        return AllowancePlan(minutes)
    }

    /**
     * Raising requires a [CheckpointPass], which only the commitment checkpoint can create, and only
     * for the exact number of minutes that was requested.
     */
    fun increase(
        plan: AllowancePlan,
        pass: CheckpointPass,
        timing: IncreaseTiming,
        cycleDate: LocalDate,
    ): AllowancePlan {
        val minutes = pass.approvedMinutes
        require(isValid(minutes)) { "Allowance out of range: $minutes" }
        require(minutes > plan.minutes) { "Not an increase: ${plan.minutes} -> $minutes" }
        return when (timing) {
            IncreaseTiming.IMMEDIATE -> AllowancePlan(minutes)
            IncreaseTiming.NEXT_DAY -> plan.copy(scheduled = ScheduledAllowance(minutes, cycleDate.plusDays(1)))
        }
    }

    /** Apply a scheduled raise once its day has arrived. */
    fun rollOver(plan: AllowancePlan, cycleDate: LocalDate): AllowancePlan {
        val scheduled = plan.scheduled ?: return plan
        return if (cycleDate >= scheduled.effectiveOn) AllowancePlan(scheduled.minutes) else plan
    }
}
