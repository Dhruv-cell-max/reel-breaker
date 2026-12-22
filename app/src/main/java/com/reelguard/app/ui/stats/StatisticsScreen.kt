package com.reelguard.app.ui.stats

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.reelguard.app.R
import com.reelguard.app.ui.LocalContainer
import com.reelguard.app.ui.Routes
import com.reelguard.app.ui.components.LabeledRow
import com.reelguard.app.ui.components.NavRow
import com.reelguard.app.ui.components.Note
import com.reelguard.app.ui.components.SectionCard
import com.reelguard.app.ui.components.SectionTitle
import com.reelguard.app.ui.components.StatTile
import com.reelguard.app.ui.components.TopBar
import com.reelguard.app.ui.format.asDay
import com.reelguard.app.ui.format.asDuration
import com.reelguard.app.ui.format.asMinutes
import com.reelguard.app.ui.format.asShortDay
import com.reelguard.app.ui.theme.LocalStatusColors
import com.reelguard.app.ui.theme.Space
import com.reelguard.core.stats.AllowanceChange
import com.reelguard.core.stats.ChangeType
import com.reelguard.core.stats.DayUsage
import com.reelguard.core.stats.Statistics
import java.time.LocalDate
import java.time.format.TextStyle
import kotlin.math.abs

private const val CHART_DAYS = 14

@Composable
fun StatisticsScreen(go: (String) -> Unit) {
    val container = LocalContainer.current
    val days by container.repository.dayHistory.collectAsStateWithLifecycle(initialValue = null)
    val changes by container.repository.changeHistory.collectAsStateWithLifecycle(initialValue = emptyList())
    val attempts by container.repository.attemptHistory.collectAsStateWithLifecycle(initialValue = emptyList())
    val cycle by container.repository.today.collectAsStateWithLifecycle()

    Column(Modifier.fillMaxSize()) {
        TopBar(stringResource(R.string.statistics_title))
        val loaded = days ?: return@Column
        val today = cycle?.date ?: container.clock.today()
        val summary = remember(loaded, changes, attempts, today) {
            Statistics.summarize(loaded, changes, attempts, today)
        }
        LazyColumn(
            modifier = Modifier.padding(horizontal = Space.m),
            verticalArrangement = Arrangement.spacedBy(Space.s),
        ) {
            item {
                SectionCard {
                    Text(stringResource(R.string.statistics_today), style = MaterialTheme.typography.titleMedium)
                    val used = cycle?.usedMillis ?: 0
                    val allowance = cycle?.allowanceMillis ?: 0
                    LabeledRow(stringResource(R.string.day_used), used.asDuration())
                    LabeledRow(stringResource(R.string.day_allowance), allowance.asDuration())
                    LinearProgressIndicator(
                        progress = { if (allowance > 0) (used.toFloat() / allowance).coerceIn(0f, 1f) else 0f },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            item {
                SectionCard {
                    Text(stringResource(R.string.statistics_last_14_days), style = MaterialTheme.typography.titleMedium)
                    UsageChart(loaded, today)
                    Note(stringResource(R.string.statistics_chart_legend))
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                    StatTile(
                        stringResource(R.string.statistics_average),
                        summary.averageLast7Millis?.asDuration() ?: "–",
                        Modifier.weight(1f),
                    )
                    StatTile(
                        stringResource(R.string.statistics_previous_average),
                        summary.averagePrevious7Millis?.asDuration() ?: "–",
                        Modifier.weight(1f),
                    )
                }
            }
            item {
                val trend = summary.trendPercent
                Note(
                    when {
                        trend == null -> stringResource(R.string.statistics_trend_unknown)
                        trend <= -5 -> stringResource(R.string.statistics_trend_down, abs(trend))
                        trend >= 5 -> stringResource(R.string.statistics_trend_up, trend)
                        else -> stringResource(R.string.statistics_trend_flat)
                    },
                )
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                    StatTile(
                        stringResource(R.string.statistics_within_limit),
                        stringResource(
                            R.string.statistics_within_limit_value,
                            summary.daysWithinLimitLast7,
                            summary.daysTrackedLast7,
                        ),
                        Modifier.weight(1f),
                    )
                    StatTile(
                        stringResource(R.string.statistics_streak),
                        pluralStringResource(R.plurals.days_count, summary.currentStreakDays, summary.currentStreakDays),
                        Modifier.weight(1f),
                    )
                }
            }
            item { SectionTitle(stringResource(R.string.statistics_history)) }
            if (loaded.isEmpty()) {
                item { Note(stringResource(R.string.statistics_history_empty)) }
            }
            items(loaded, key = { "day-${it.date}" }) { day ->
                HistoryRow(day, today, onClick = { go(Routes.day(day.date.toEpochDay())) })
            }
            item { SectionTitle(stringResource(R.string.statistics_changes)) }
            if (changes.isEmpty()) {
                item { Note(stringResource(R.string.statistics_changes_empty)) }
            }
            items(changes.take(30), key = { "change-${it.atMillis}-${it.type}" }) { change ->
                ChangeRow(change)
            }
            item {
                NavRow(stringResource(R.string.statistics_manage), onClick = { go(Routes.HISTORY) })
            }
        }
    }
}

@Composable
private fun UsageChart(days: List<DayUsage>, today: LocalDate) {
    val byDate = days.associateBy { it.date }
    val window = (CHART_DAYS - 1 downTo 0).map { today.minusDays(it.toLong()) }
    val scale = window.mapNotNull { byDate[it] }
        .maxOfOrNull { maxOf(it.usedMillis, it.allowanceMillis) }
        ?.takeIf { it > 0 } ?: 1L

    val primary = MaterialTheme.colorScheme.primary
    val over = LocalStatusColors.current.stop
    val line = MaterialTheme.colorScheme.onSurfaceVariant
    val empty = MaterialTheme.colorScheme.surfaceVariant
    val description = window.mapNotNull { date ->
        byDate[date]?.takeIf { it.hasData }?.let { "${date.asShortDay()} ${it.usedMillis.asDuration()}" }
    }.joinToString()

    Canvas(
        Modifier
            .fillMaxWidth()
            .height(140.dp)
            .padding(top = Space.m)
            .semantics { contentDescription = description },
    ) {
        val slot = size.width / CHART_DAYS
        val barWidth = slot * 0.55f
        val radius = CornerRadius(barWidth / 3)
        window.forEachIndexed { index, date ->
            val x = index * slot + (slot - barWidth) / 2
            val day = byDate[date]
            if (day == null || !day.hasData) {
                drawRoundRect(empty, Offset(x, size.height - 3.dp.toPx()), Size(barWidth, 3.dp.toPx()), radius)
                return@forEachIndexed
            }
            val height = (day.usedMillis.toFloat() / scale * size.height).coerceAtLeast(2.dp.toPx())
            val color = if (day.limitReached) over else primary
            drawRoundRect(color, Offset(x, size.height - height), Size(barWidth, height), radius)
            val limit = size.height - day.allowanceMillis.toFloat() / scale * size.height
            drawLine(line, Offset(x - 2.dp.toPx(), limit), Offset(x + barWidth + 2.dp.toPx(), limit), 2.dp.toPx())
        }
    }
    val locale = LocalConfiguration.current.locales[0]
    Row(Modifier.fillMaxWidth().padding(vertical = Space.xs)) {
        window.forEach { date ->
            Text(
                date.dayOfWeek.getDisplayName(TextStyle.NARROW, locale),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun HistoryRow(day: DayUsage, today: LocalDate, onClick: () -> Unit) {
    val colors = LocalStatusColors.current
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = Space.s),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                if (day.date == today) stringResource(R.string.statistics_today) else day.date.asDay(),
                style = MaterialTheme.typography.bodyLarge,
            )
            val (label, color) = when {
                !day.hasData -> R.string.statistics_no_data to MaterialTheme.colorScheme.onSurfaceVariant
                day.limitReached -> R.string.statistics_reached to colors.stop
                else -> R.string.statistics_within to colors.good
            }
            Note(stringResource(label), color = color)
        }
        Text(
            if (day.hasData) day.usedMillis.asDuration() else "–",
            style = MaterialTheme.typography.titleMedium,
        )
    }
}

@Composable
private fun ChangeRow(change: AllowanceChange) {
    val from = change.fromMinutes?.asMinutes().orEmpty()
    val to = change.toMinutes.asMinutes()
    val text = when (change.type) {
        ChangeType.INITIAL -> stringResource(R.string.change_initial, to)
        ChangeType.REDUCTION -> stringResource(R.string.change_reduction, from, to)
        ChangeType.INCREASE -> stringResource(R.string.change_increase, from, to)
        ChangeType.SCHEDULED_INCREASE ->
            stringResource(R.string.change_scheduled, from, to, change.effectiveOn.asShortDay())
        ChangeType.CANCELLED_INCREASE -> stringResource(R.string.change_cancelled, to)
        ChangeType.SUGGESTION_REDUCTION -> stringResource(R.string.change_suggestion, from, to)
    }
    LabeledRow(change.date.asShortDay(), text)
}
