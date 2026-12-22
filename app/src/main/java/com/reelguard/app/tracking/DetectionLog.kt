package com.reelguard.app.tracking

import com.reelguard.core.detection.Classification
import com.reelguard.core.tracking.Screen
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

private const val CAPACITY = 40

/** Recent recognition results for the in-app detection check. Memory only, element names only. */
class DetectionLog {
    data class Entry(val atMillis: Long, val snapshot: ScreenSnapshot)

    private val _entries = MutableStateFlow<List<Entry>>(emptyList())

    /** Newest first. */
    val entries: StateFlow<List<Entry>> = _entries

    fun record(atMillis: Long, snapshot: ScreenSnapshot) {
        if (snapshot.screen == Screen.NOT_INSTAGRAM || snapshot.screen == Screen.SCREEN_OFF) return
        val last = _entries.value.firstOrNull()?.snapshot
        if (last != null && last.screen == snapshot.screen && last.classification == snapshot.classification) return
        _entries.value = (listOf(Entry(atMillis, snapshot)) + _entries.value).take(CAPACITY)
    }

    fun report(header: String, zone: ZoneId): String {
        val time = DateTimeFormatter.ofPattern("HH:mm:ss", Locale.ROOT).withZone(zone)
        return buildString {
            appendLine(header)
            _entries.value.forEach { entry ->
                val snapshot = entry.snapshot
                append(time.format(Instant.ofEpochMilli(entry.atMillis)))
                append(' ')
                append(describe(snapshot.classification, snapshot.screen))
                append(" | ")
                snapshot.facts.filter { it.visible }.forEach { fact ->
                    append(fact.id)
                    if (fact.selected) append("[selected]")
                    if (fact.widthFraction > 0f) {
                        append(String.format(Locale.ROOT, "[%.2fx%.2f]", fact.widthFraction, fact.heightFraction))
                    }
                    append(' ')
                }
                appendLine()
            }
        }
    }

    private fun describe(classification: Classification?, screen: Screen): String = when (classification) {
        is Classification.Reels -> if (classification.fromReelsTab) "REELS(tab)" else "REELS(viewer)"
        is Classification.NotReels -> "NOT_REELS(${classification.section})"
        is Classification.Uncertain -> "UNCERTAIN(${classification.reason})"
        null -> screen.name
    }
}
