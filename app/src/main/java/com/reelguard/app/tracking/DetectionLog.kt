package com.reelguard.app.tracking

import com.reelguard.core.detection.Classification
import com.reelguard.core.detection.NodeFact
import com.reelguard.core.tracking.Screen
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

private const val CAPACITY = 40

/** Entries that list every element are long; this keeps the report small enough to paste. */
private const val MAX_LAYOUTS = 20
private const val MAX_REPORT_CHARS = 150_000
private const val CAPTURE_MILLIS = 10 * 60_000L

/** Recent recognition results for the in-app detection check. Memory only, element names only. */
class DetectionLog {
    data class Entry(val atMillis: Long, val snapshot: ScreenSnapshot)

    private val _entries = MutableStateFlow<List<Entry>>(emptyList())

    /** Newest first. */
    val entries: StateFlow<List<Entry>> = _entries

    private val _captureEndsAt = MutableStateFlow(0L)

    /** Non-zero while the user records every element name to troubleshoot detection. */
    val captureEndsAt: StateFlow<Long> = _captureEndsAt

    fun setCapture(on: Boolean, nowMillis: Long) {
        _captureEndsAt.value = if (on) nowMillis + CAPTURE_MILLIS else 0
    }

    /** Whether to read all element names now. Recording switches itself off after ten minutes. */
    fun capturing(nowMillis: Long): Boolean {
        if (nowMillis >= _captureEndsAt.value) _captureEndsAt.value = 0
        return _captureEndsAt.value != 0L
    }

    fun record(atMillis: Long, snapshot: ScreenSnapshot) {
        if (snapshot.screen == Screen.NOT_INSTAGRAM || snapshot.screen == Screen.SCREEN_OFF) return
        val current = _entries.value
        val repeated = if (snapshot.layout == null) {
            current.firstOrNull()?.snapshot?.recognisedLike(snapshot) == true
        } else {
            // While recording, every distinct set of elements is worth keeping, once.
            current.any { it.snapshot.recognisedLike(snapshot) && it.snapshot.elementKeys() == snapshot.elementKeys() }
        }
        if (repeated) return
        var layouts = 0
        _entries.value = (listOf(Entry(atMillis, snapshot)) + current)
            .filter { it.snapshot.layout == null || ++layouts <= MAX_LAYOUTS }
            .take(CAPACITY)
    }

    fun report(header: String, zone: ZoneId): String {
        val time = DateTimeFormatter.ofPattern("HH:mm:ss", Locale.ROOT).withZone(zone)
        val text = buildString {
            appendLine(header)
            _entries.value.forEach { entry ->
                val snapshot = entry.snapshot
                append(time.format(Instant.ofEpochMilli(entry.atMillis)))
                append(' ')
                append(describe(snapshot.classification, snapshot.screen))
                append(" | ")
                snapshot.facts.filter { it.visible }.forEach { append(it.compact()).append(' ') }
                appendLine()
                snapshot.layout?.let { layout ->
                    append("    all: ")
                    layout.forEach { append(it.compact()).append(' ') }
                    appendLine()
                }
            }
        }
        // Newest entries come first, so shortening drops the oldest.
        return if (text.length <= MAX_REPORT_CHARS) text else text.take(MAX_REPORT_CHARS) + "\n(shortened)"
    }

    private fun ScreenSnapshot.recognisedLike(other: ScreenSnapshot) =
        screen == other.screen && classification == other.classification

    private fun ScreenSnapshot.elementKeys(): Set<Pair<String, Boolean>> =
        layout.orEmpty().mapTo(HashSet()) { it.id to it.selected }

    private fun NodeFact.compact() = buildString {
        append(id)
        if (selected) append("[selected]")
        if (widthFraction > 0f) append(String.format(Locale.ROOT, "[%.2fx%.2f]", widthFraction, heightFraction))
    }

    private fun describe(classification: Classification?, screen: Screen): String = when (classification) {
        is Classification.Reels -> if (classification.fromReelsTab) "REELS(tab)" else "REELS(viewer)"
        is Classification.NotReels -> "NOT_REELS(${classification.section})"
        is Classification.Uncertain -> "UNCERTAIN(${classification.reason})"
        null -> screen.name
    }
}
