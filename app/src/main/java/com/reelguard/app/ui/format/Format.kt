package com.reelguard.app.ui.format

import android.content.Context
import com.reelguard.app.R
import com.reelguard.app.tracking.WarningModel
import com.reelguard.core.format.DurationFormat
import com.reelguard.core.tracking.WarningLevel
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

fun Long.asDuration(): String = DurationFormat.compact(this)

fun Int.asMinutes(): String = DurationFormat.minutes(this)

/** "Tue, 22 Dec" */
fun LocalDate.asDay(): String = format(DateTimeFormatter.ofPattern("EEE, d MMM", Locale.getDefault()))

fun LocalDate.asShortDay(): String = format(DateTimeFormatter.ofPattern("d MMM", Locale.getDefault()))

fun Long.asTimeOfDay(zone: ZoneId = ZoneId.systemDefault()): String =
    DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withZone(zone).format(Instant.ofEpochMilli(this))

fun Long.asDateTime(zone: ZoneId = ZoneId.systemDefault()): String =
    DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
        .withZone(zone)
        .format(Instant.ofEpochMilli(this))

/** The body text of a warning, shared by the overlay and the notification. */
fun Context.watchedAndLeft(model: WarningModel): String =
    if (model.level == WarningLevel.FINAL) {
        getString(R.string.warning_final_body, model.remainingMillis.asDuration())
    } else {
        getString(R.string.warning_first_body, model.usedMillis.asDuration(), model.remainingMillis.asDuration())
    }
