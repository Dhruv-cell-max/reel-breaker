package com.reelguard.core.analysis

import com.reelguard.core.stats.AllowanceChange
import com.reelguard.core.stats.AttemptOutcome
import com.reelguard.core.stats.ChangeType
import com.reelguard.core.stats.DayUsage
import com.reelguard.core.stats.IncreaseAttempt
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * The only data that ever leaves the device, and only if the user turns online analysis on.
 *
 * Aggregated daily counts for the last 28 days, keyed by "days ago". No dates, no times of day,
 * no text the user wrote (ambition, task, reflections), no identifiers, nothing from Instagram.
 */
object AnalysisPayload {
    const val SCHEMA_VERSION = 1
    const val WINDOW_DAYS = 28L

    fun build(
        days: List<DayUsage>,
        changes: List<AllowanceChange>,
        attempts: List<IncreaseAttempt>,
        currentAllowanceMinutes: Int,
        today: LocalDate,
    ): JsonObject = buildJsonObject {
        put("schemaVersion", SCHEMA_VERSION)
        put("currentAllowanceMinutes", currentAllowanceMinutes)
        put(
            "days",
            buildJsonArray {
                days.filter { it.hasData }
                    .map { it to ChronoUnit.DAYS.between(it.date, today) }
                    .filter { (_, ago) -> ago in 0 until WINDOW_DAYS }
                    .sortedBy { (_, ago) -> ago }
                    .forEach { (day, ago) ->
                        add(dayJson(day, ago, changes, attempts))
                    }
            },
        )
    }

    private fun dayJson(
        day: DayUsage,
        ago: Long,
        changes: List<AllowanceChange>,
        attempts: List<IncreaseAttempt>,
    ): JsonObject = buildJsonObject {
        val dayChanges = changes.filter { it.date == day.date }
        val dayAttempts = attempts.filter { it.date == day.date }
        put("daysAgo", ago.toInt())
        put("weekday", day.date.dayOfWeek.value)
        put("usedMinutes", (day.usedMillis / 60_000).toInt())
        put("allowanceMinutes", (day.allowanceMillis / 60_000).toInt())
        put("limitReached", day.limitReached)
        put("sessions", day.sessions)
        put("longestSessionMinutes", (day.longestSessionMillis / 60_000).toInt())
        put("blockedAttempts", day.blockedAttempts)
        put("increaseRequests", dayAttempts.size)
        put("increasesGranted", dayAttempts.count { it.outcome == AttemptOutcome.COMPLETED })
        put(
            "reductions",
            dayChanges.count { it.type == ChangeType.REDUCTION || it.type == ChangeType.SUGGESTION_REDUCTION },
        )
    }
}

data class Insight(val title: String, val detail: String)

/** A recommendation. The app only ever offers it as a reduction the user can accept. */
data class Suggestion(val minutes: Int, val rationale: String)

data class AnalysisResult(
    val insights: List<Insight>,
    val suggestion: Suggestion?,
    /** Adaptive setting: extra checkpoint pause, kept and applied while offline. */
    val extraPauseSeconds: Int,
)

/** Validates a server response. Anything unexpected is clamped or dropped. */
object AnalysisResponse {
    private const val MAX_INSIGHTS = 8
    private const val MAX_TITLE = 120
    private const val MAX_DETAIL = 600

    fun parse(json: String, currentAllowanceMinutes: Int): Result<AnalysisResult> = runCatching {
        val root = Json.parseToJsonElement(json) as? JsonObject ?: error("Response is not an object")
        val version = root["schemaVersion"].int()
        require(version == AnalysisPayload.SCHEMA_VERSION) { "Unsupported schema version $version" }

        val insights = (root["observations"] as? JsonArray).orEmpty().mapNotNull { element ->
            val item = element as? JsonObject ?: return@mapNotNull null
            val title = item["title"].string()?.take(MAX_TITLE)?.trim().orEmpty()
            val detail = item["detail"].string()?.take(MAX_DETAIL)?.trim().orEmpty()
            if (title.isEmpty()) null else Insight(title, detail)
        }.take(MAX_INSIGHTS)

        val suggestion = (root["suggestion"] as? JsonObject)?.let { item ->
            val minutes = item["minutes"].int() ?: return@let null
            // Never let a server nudge the limit upwards.
            if (minutes < 1 || minutes >= currentAllowanceMinutes) return@let null
            Suggestion(minutes, item["rationale"].string()?.take(MAX_DETAIL)?.trim().orEmpty())
        }

        val pause = root["checkpointExtraPauseSeconds"].int()?.coerceIn(0, 120) ?: 0
        AnalysisResult(insights, suggestion, pause)
    }

    private fun JsonElement?.string(): String? =
        (this as? JsonPrimitive)?.takeIf { it.isString }?.content

    private fun JsonElement?.int(): Int? =
        (this as? JsonPrimitive)?.takeIf { this !is JsonNull && !it.isString }?.content?.toDoubleOrNull()?.toInt()

    private fun JsonArray?.orEmpty(): List<JsonElement> = this ?: emptyList()
}
