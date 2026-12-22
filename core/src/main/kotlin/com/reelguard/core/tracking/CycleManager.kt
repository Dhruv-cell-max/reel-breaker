package com.reelguard.core.tracking

import com.reelguard.core.allowance.AllowancePlan
import com.reelguard.core.allowance.AllowanceRules
import java.time.LocalDate

/**
 * The daily reset. Usage, warnings and restriction are all properties of a [CycleState], so
 * starting a new cycle resets them together while earlier cycles remain untouched in history.
 */
object CycleManager {
    data class Resolution(val state: CycleState, val plan: AllowancePlan, val rolledOver: Boolean)

    /**
     * @param stored looks up a previously saved cycle for a date (only used if the clock moved back).
     */
    fun resolve(
        current: CycleState?,
        plan: AllowancePlan,
        today: LocalDate,
        stored: (LocalDate) -> CycleState?,
    ): Resolution {
        val date = CyclePolicy.resolve(current?.date, today)
        if (current != null && current.date == date) return Resolution(current, plan, rolledOver = false)

        val newPlan = AllowanceRules.rollOver(plan, date)
        val allowanceMillis = AllowanceRules.millis(newPlan.minutes)
        val state = stored(date)?.copy(allowanceMillis = allowanceMillis)
            ?: CycleState(date = date, usedMillis = 0, allowanceMillis = allowanceMillis)
        return Resolution(state, newPlan, rolledOver = true)
    }
}
