package com.reelguard.app.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.reelguard.app.R
import com.reelguard.app.analysis.AnalysisRunner
import com.reelguard.app.ui.LocalContainer
import com.reelguard.app.ui.LocalMessages
import com.reelguard.app.ui.components.Body
import com.reelguard.app.ui.components.Note
import com.reelguard.app.ui.components.QuietButton
import com.reelguard.app.ui.components.SecondaryButton
import com.reelguard.app.ui.components.SectionCard
import com.reelguard.app.ui.components.SwitchRow
import com.reelguard.app.ui.components.TopBar
import com.reelguard.app.ui.theme.Space
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement

private val prettyJson = Json { prettyPrint = true }

@Composable
fun AnalysisSettingsScreen(onBack: () -> Unit) {
    val container = LocalContainer.current
    val messages = LocalMessages.current
    val scope = rememberCoroutineScope()
    val settings by container.settings.state.collectAsStateWithLifecycle()
    var endpoint by rememberSaveable { mutableStateOf(container.settings.current.analysisEndpoint) }
    var invalid by rememberSaveable { mutableStateOf(false) }
    var preview by remember { mutableStateOf<String?>(null) }

    val savedMessage = stringResource(R.string.analysis_endpoint_saved)
    val deletedMessage = stringResource(R.string.analysis_results_deleted)

    fun saveEndpoint() {
        val value = endpoint.trim()
        invalid = value.isNotEmpty() && !AnalysisRunner.isValidEndpoint(value)
        if (!invalid) {
            container.settings.update { it.copy(analysisEndpoint = value, analysisError = null) }
            messages.show(savedMessage)
            if (settings.analysisEnabled && value.isNotEmpty()) container.analysisScheduler.requestNow()
        }
    }

    Column(Modifier.fillMaxSize().imePadding()) {
        TopBar(stringResource(R.string.analysis_title), onBack)
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(Space.m),
            verticalArrangement = Arrangement.spacedBy(Space.m),
        ) {
            Body(stringResource(R.string.analysis_intro))
            SwitchRow(
                title = stringResource(R.string.analysis_enable),
                checked = settings.analysisEnabled,
                onCheckedChange = { on ->
                    container.settings.update { it.copy(analysisEnabled = on, analysisError = null) }
                    container.analysisScheduler.setDaily(on)
                    if (on) container.analysisScheduler.requestNow()
                },
            )
            Column {
                OutlinedTextField(
                    value = endpoint,
                    onValueChange = {
                        endpoint = it.take(300)
                        invalid = false
                    },
                    label = { Text(stringResource(R.string.analysis_endpoint_label)) },
                    singleLine = true,
                    isError = invalid,
                    supportingText = if (invalid) {
                        { Text(stringResource(R.string.analysis_endpoint_invalid)) }
                    } else {
                        null
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
                    modifier = Modifier.fillMaxWidth(),
                )
                SecondaryButton(stringResource(R.string.action_save), onClick = ::saveEndpoint)
            }
            SectionCard {
                Text(stringResource(R.string.analysis_sent_title), style = MaterialTheme.typography.titleMedium)
                Note(stringResource(R.string.analysis_sent_body))
                QuietButton(stringResource(R.string.analysis_preview), onClick = {
                    scope.launch {
                        val payload = container.analysisRunner.payload()
                        preview = prettyJson.encodeToString(
                            JsonElement.serializer(),
                            Json.parseToJsonElement(payload),
                        )
                    }
                })
            }
            QuietButton(
                stringResource(R.string.analysis_delete_results),
                enabled = settings.analysisJson != null,
                onClick = {
                    container.settings.update { it.copy(analysisJson = null, analysisAt = null, analysisError = null) }
                    messages.show(deletedMessage)
                },
            )
        }
    }

    preview?.let { text ->
        AlertDialog(
            onDismissRequest = { preview = null },
            title = { Text(stringResource(R.string.analysis_sent_title)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text(text, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = {
                TextButton(onClick = { preview = null }) { Text(stringResource(R.string.action_done)) }
            },
        )
    }
}
