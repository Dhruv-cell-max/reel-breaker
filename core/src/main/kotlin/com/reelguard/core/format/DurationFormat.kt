package com.reelguard.core.format

/** Compact, readable durations: "45s", "12m 05s", "1h 05m". */
object DurationFormat {
    fun compact(millis: Long): String {
        val totalSeconds = (millis.coerceAtLeast(0) / 1000)
        val hours = totalSeconds / 3600
        val minutes = (totalSeconds % 3600) / 60
        val seconds = totalSeconds % 60
        return when {
            hours > 0 -> "${hours}h ${minutes.pad()}m"
            minutes > 0 && seconds > 0 -> "${minutes}m ${seconds.pad()}s"
            minutes > 0 -> "${minutes}m"
            else -> "${seconds}s"
        }
    }

    /** Whole minutes, for allowances: "30 min", "1 h 30 min". */
    fun minutes(totalMinutes: Int): String {
        val hours = totalMinutes / 60
        val minutes = totalMinutes % 60
        return when {
            hours == 0 -> "$minutes min"
            minutes == 0 -> "$hours h"
            else -> "$hours h $minutes min"
        }
    }

    /** Timer style for countdowns: "4:05". */
    fun countdown(millis: Long): String {
        val totalSeconds = (millis.coerceAtLeast(0) + 999) / 1000
        val hours = totalSeconds / 3600
        val minutes = (totalSeconds % 3600) / 60
        val seconds = totalSeconds % 60
        return if (hours > 0) "$hours:${minutes.pad()}:${seconds.pad()}" else "$minutes:${seconds.pad()}"
    }

    private fun Long.pad(): String = toString().padStart(2, '0')
}
