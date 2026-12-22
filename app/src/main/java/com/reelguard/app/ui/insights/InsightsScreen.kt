package com.reelguard.app.ui.insights

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.reelguard.app.R
import com.reelguard.app.analysis.AnalysisRunner
import com.reelguard.app.ui.LocalContainer
import com.reelguard.app.ui.LocalMessages
import com.reelguard.app.ui.Routes
import com.reelguard.app.ui.components.BulletPoint
import com.reelguard.app.ui.components.Note
import com.reelguard.app.ui.components.PrimaryButton
import com.reelguard.app.ui.components.QuietButton
import com.reelguard.app.ui.components.SecondaryButton
import com.reelguard.app.ui.components.SectionCard
import com.reelguard.app.ui.components.SectionTitle
import com.reelguard.app.ui.components.TopBar
import com.reelguard.app.ui.format.asDateTime
import com.reelguard.app.ui.format.asDuration
import com.reelguard.app.ui.format.asMinutes
import com.reelguard.app.ui.theme.Space
import com.reelguard.core.analysis.AnalysisResponse
import com.reelguard.core.stats.ProgressSummary
import com.reelguard.core.stats.Statistics

@Composable
fun InsightsScreen(go: (String) -> Unit) {
    val container = LocalContainer.current
    val settings by container.settings.state.collectAsStateWithLifecycle()
    val days by container.repository.dayHistory.collectAsStateWithLifecycle(initialValue = null)
    val changes by container.repository.changeHistory.collectAsStateWithLifecycle(initialValue = emptyList())
    val attempts by container.repository.attemptHistory.collectAsStateWithLifecycle(initialValue = emptyList())
    val online by container.connectivity.online.collectAsStateWithLifecycle()
    val cycle by container.repository.today.collectAsStateWithLifecycle()

    Column(Modifier.fillMaxSize()) {
        TopBar(stringResource(R.string.insights_title))
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(horizontal = Space.m),
            verticalArrangement = Arrangement.spacedBy(Space.s),
        ) {
            SectionTitle(stringResource(R.string.insights_measured))
            days?.let { loaded ->
                val today = cycle?.date ?: container.clock.today()
                val summary = Statistics.summarize(loaded, changes, attempts, today)
                SectionCard { MeasuredFacts(summary) }
            }

            SectionTitle(stringResource(R.string.insights_suggestions))
            val configured = AnalysisRunner.isValidEndpoint(settings.analysisEndpoint)
            when {
                !settings.analysisEnabled -> {
                    Note(stringResource(R.string.insights_not_enabled))
                    SecondaryButton(stringResource(R.string.insights_setup), onClick = { go(Routes.ANALYSIS) })
                }
                !configured -> {
                    Note(stringResource(R.string.insights_not_configured))
                    SecondaryButton(stringResource(R.string.insights_setup), onClick = { go(Routes.ANALYSIS) })
                }
                else -> Suggestions(online)
            }
            Spacer(Modifier.height(Space.l))
        }
    }
}

@Composable
private fun MeasuredFacts(summary: ProgressSummary) {
    val facts = buildList {
        summary.averageLast7Millis?.let { add(stringResource(R.string.insights_fact_average, it.asDuration())) }
        if (summary.daysTrackedLast7 > 0) {
            add(
                stringResource(
                    R.string.insights_fact_within,
                    summary.daysWithinLimitLast7,
                    summary.daysTrackedLast7,
                ),
            )
        }
        if (summary.currentStreakDays > 0) {
            add(
                stringResource(
                    R.string.insights_fact_streak,
                    pluralStringResource(R.plurals.days_count, summary.currentStreakDays, summary.currentStreakDays),
                ),
            )
        }
        if (summary.increaseRequestsLast7 > 0) {
            add(
                stringResource(
                    R.string.insights_fact_requests,
                    summary.increaseRequestsLast7,
                    summary.requestsSteppedBackFromLast7,
                ),
            )
        }
        if (summary.reductionsLast28 > 0) {
            add(stringResource(R.string.insights_fact_reductions, summary.reductionsLast28))
        }
        if (summary.blockedAttemptsLast7 > 0) {
            add(stringResource(R.string.insights_fact_blocked, summary.blockedAttemptsLast7))
        }
    }
    if (facts.isEmpty()) {
        Note(stringResource(R.string.insights_measured_empty))
    } else {
        facts.forEach { BulletPoint(it) }
    }
}

@Composable
private fun Suggestions(online: Boolean) {
    val container = LocalContainer.current
    val messages = LocalMessages.current
    val settings by container.settings.state.collectAsStateWithLifecycle()
    var confirm by rememberSaveable { mutableStateOf<Int?>(null) }
    val result = remember(settings.analysisJson, settings.allowanceMinutes) {
        settings.analysisJson?.let { AnalysisResponse.parse(it, settings.allowanceMinutes).getOrNull() }
    }

    if (result == null) {
        Note(stringResource(if (online) R.string.insights_waiting else R.string.insights_waiting_offline))
    } else {
        settings.analysisAt?.let { Note(stringResource(R.string.insights_suggestions_note, it.asDateTime())) }
        result.insights.forEach { insight ->
            SectionCard {
                Text(insight.title, style = MaterialTheme.typography.titleMedium)
                if (insight.detail.isNotEmpty()) Note(insight.detail)
            }
        }
        val suggestion = result.suggestion
        if (suggestion == null) {
            Note(stringResource(R.string.insights_no_suggestion))
        } else {
            SectionCard {
                if (suggestion.rationale.isNotEmpty()) Note(suggestion.rationale)
                Spacer(Modifier.height(Space.s))
                PrimaryButton(
                    stringResource(R.string.insights_apply, suggestion.minutes.asMinutes()),
                    onClick = { confirm = suggestion.minutes },
                )
            }
        }
    }
    settings.analysisError?.let {
        Note(stringResource(R.string.insights_error, it), color = MaterialTheme.colorScheme.error)
    }
    val queued = stringResource(R.string.insights_queued)
    QuietButton(stringResource(R.string.insights_refresh), onClick = {
        container.analysisScheduler.requestNow()
        messages.show(queued)
    })

    val updated = stringResource(R.string.allowance_updated)
    confirm?.let { minutes ->
        AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text(stringResource(R.string.insights_apply_confirm_title)) },
            text = { Text(stringResource(R.string.insights_apply_confirm_body, minutes.asMinutes())) },
            confirmButton = {
                TextButton(onClick = {
                    confirm = null
                    if (minutes < container.settings.current.allowanceMinutes) {
                        container.allowances.reduce(minutes, fromSuggestion = true)
                        messages.show(updated)
                    }
                }) { Text(stringResource(R.string.allowance_lower_button)) }
            },
            dismissButton = {
                TextButton(onClick = { confirm = null }) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }
}
