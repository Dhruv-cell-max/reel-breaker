package com.reelguard.core.tracking

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test

class CyclePolicyTest {
    private val today = LocalDate.of(2026, 12, 22)

    @Test
    fun resetRules() {
        assertEquals(today, CyclePolicy.resolve(null, today))
        assertEquals(today, CyclePolicy.resolve(today.minusDays(1), today))
        assertEquals(today, CyclePolicy.resolve(today.minusDays(9), today))
        assertEquals("westward travel keeps the cycle", today.plusDays(1), CyclePolicy.resolve(today.plusDays(1), today))
        assertEquals("a wrong far-future clock is recovered", today, CyclePolicy.resolve(today.plusYears(1), today))
    }
}
