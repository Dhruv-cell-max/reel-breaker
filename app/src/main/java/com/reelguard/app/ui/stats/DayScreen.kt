package com.reelguard.app.ui.stats

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.reelguard.app.R
import com.reelguard.app.ui.LocalContainer
import com.reelguard.app.ui.components.LabeledRow
import com.reelguard.app.ui.components.Note
import com.reelguard.app.ui.components.SectionCard
import com.reelguard.app.ui.components.TopBar
import com.reelguard.app.ui.format.asDay
import com.reelguard.app.ui.format.asDuration
import com.reelguard.app.ui.theme.Space
import java.time.LocalDate

@Composable
fun DayScreen(epochDay: Long, onBack: () -> Unit) {
    val container = LocalContainer.current
    val days by container.repository.dayHistory.collectAsStateWithLifecycle(initialValue = emptyList())
    val date = LocalDate.ofEpochDay(epochDay)
    val day = days.firstOrNull { it.date == date }

    Column(Modifier.fillMaxSize()) {
        TopBar(date.asDay(), onBack)
        Column(Modifier.verticalScroll(rememberScrollState()).padding(Space.m)) {
            if (day == null || !day.hasData) {
                Note(stringResource(R.string.day_no_data))
                return@Column
            }
            SectionCard {
                LabeledRow(stringResource(R.string.day_used), day.usedMillis.asDuration())
                LabeledRow(stringResource(R.string.day_allowance), day.allowanceMillis.asDuration())
                LabeledRow(
                    stringResource(R.string.day_status),
                    stringResource(if (day.limitReached) R.string.statistics_reached else R.string.statistics_within),
                )
                LabeledRow(stringResource(R.string.day_sessions), day.sessions.toString())
                LabeledRow(stringResource(R.string.day_longest), day.longestSessionMillis.asDuration())
                LabeledRow(stringResource(R.string.day_blocked), day.blockedAttempts.toString())
                val warnings = listOfNotNull(
                    "80%".takeIf { day.warned80 },
                    "95%".takeIf { day.warned95 },
                )
                LabeledRow(
                    stringResource(R.string.day_warnings),
                    warnings.joinToString().ifEmpty { stringResource(R.string.day_warnings_none) },
                )
            }
        }
    }
}
