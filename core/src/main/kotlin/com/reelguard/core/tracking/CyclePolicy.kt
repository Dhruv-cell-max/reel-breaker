package com.reelguard.core.tracking

import java.time.LocalDate

/**
 * Chooses which daily cycle applies, given the cycle currently stored and today's local date.
 *
 * - A later date starts a new cycle (the normal midnight reset).
 * - A date exactly one day earlier keeps the current cycle: crossing a time zone westwards
 *   around midnight must not hand out a fresh allowance, nor revive yesterday's.
 * - A date far in the past means the stored date came from a wrong clock; recover by using today.
 */
object CyclePolicy {
    fun resolve(current: LocalDate?, today: LocalDate): LocalDate = when {
        current == null -> today
        today > current -> today
        today == current.minusDays(1) -> current
        today < current -> today
        else -> current
    }
}
