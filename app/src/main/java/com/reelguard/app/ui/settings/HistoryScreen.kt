package com.reelguard.app.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.reelguard.app.R
import com.reelguard.app.ui.LocalContainer
import com.reelguard.app.ui.LocalMessages
import com.reelguard.app.ui.components.LabeledRow
import com.reelguard.app.ui.components.Note
import com.reelguard.app.ui.components.SecondaryButton
import com.reelguard.app.ui.components.SectionCard
import com.reelguard.app.ui.components.SectionTitle
import com.reelguard.app.ui.components.TopBar
import com.reelguard.app.ui.format.asDateTime
import com.reelguard.app.ui.format.asDuration
import com.reelguard.app.ui.theme.Space
import kotlinx.coroutines.launch

private const val RECENT_SESSIONS = 50

@Composable
fun HistoryScreen(onBack: () -> Unit) {
    val container = LocalContainer.current
    val messages = LocalMessages.current
    val scope = rememberCoroutineScope()
    val days by container.repository.dayHistory.collectAsStateWithLifecycle(initialValue = emptyList())
    val sessions by container.repository.sessionHistory.collectAsStateWithLifecycle(initialValue = emptyList())
    val changes by container.repository.changeHistory.collectAsStateWithLifecycle(initialValue = emptyList())
    val attempts by container.repository.attemptHistory.collectAsStateWithLifecycle(initialValue = emptyList())
    var confirm by rememberSaveable { mutableStateOf(false) }
    val deleted = stringResource(R.string.history_deleted)

    Column(Modifier.fillMaxSize()) {
        TopBar(stringResource(R.string.history_title), onBack)
        LazyColumn(
            modifier = Modifier.padding(horizontal = Space.m),
            verticalArrangement = Arrangement.spacedBy(Space.xs),
        ) {
            item {
                SectionCard {
                    LabeledRow(stringResource(R.string.history_days), days.count { it.hasData }.toString())
                    LabeledRow(stringResource(R.string.history_sessions), sessions.size.toString())
                    LabeledRow(stringResource(R.string.history_changes), changes.size.toString())
                    LabeledRow(stringResource(R.string.history_requests), attempts.size.toString())
                }
            }
            item { SectionTitle(stringResource(R.string.history_recent_sessions)) }
            if (sessions.isEmpty()) {
                item { Note(stringResource(R.string.history_recent_sessions_empty)) }
            }
            items(sessions.take(RECENT_SESSIONS), key = { it.startedAt }) { session ->
                LabeledRow(session.startedAt.asDateTime(), session.durationMillis.asDuration())
            }
            item {
                SecondaryButton(
                    stringResource(R.string.history_delete),
                    onClick = { confirm = true },
                    modifier = Modifier.padding(vertical = Space.m),
                )
            }
        }
    }

    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text(stringResource(R.string.history_delete_title)) },
            text = { Text(stringResource(R.string.history_delete_body)) },
            confirmButton = {
                TextButton(onClick = {
                    confirm = false
                    scope.launch {
                        container.repository.deleteHistory()
                        messages.show(deleted)
                    }
                }) { Text(stringResource(R.string.action_delete)) }
            },
            dismissButton = {
                TextButton(onClick = { confirm = false }) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }
}
