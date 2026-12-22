package com.reelguard.app.data

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Wall clock and time zone, injectable for tests. */
interface ClockSource {
    fun wallMillis(): Long
    fun zone(): ZoneId
    fun today(): LocalDate = Instant.ofEpochMilli(wallMillis()).atZone(zone()).toLocalDate()

    object System : ClockSource {
        override fun wallMillis(): Long = java.lang.System.currentTimeMillis()

        // Read on every call so time-zone changes take effect immediately.
        override fun zone(): ZoneId = ZoneId.systemDefault()
    }
}
