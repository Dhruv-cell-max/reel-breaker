package com.reelguard.app.ui.protect

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.reelguard.app.R
import com.reelguard.app.ui.LocalContainer
import com.reelguard.app.ui.LocalMessages
import com.reelguard.app.ui.components.Body
import com.reelguard.app.ui.components.Heading
import com.reelguard.app.ui.components.Note
import com.reelguard.app.ui.components.PrimaryButton
import com.reelguard.app.ui.components.SecondaryButton
import com.reelguard.app.ui.components.SectionCard
import com.reelguard.app.ui.components.TopBar
import com.reelguard.app.ui.format.asDuration
import com.reelguard.app.ui.format.asMinutes
import com.reelguard.app.ui.theme.Space
import com.reelguard.core.analysis.AnalysisResponse
import com.reelguard.core.checkpoint.CheckpointProgress
import com.reelguard.core.checkpoint.CheckpointRules
import com.reelguard.core.format.DurationFormat
import kotlinx.coroutines.delay

/** Progress through one checkpoint. In memory only; the reflection is never stored or sent. */
class CheckpointViewModel : ViewModel() {
    var pinVerified by mutableStateOf(false)
    var whySeen by mutableStateOf(false)
    var taskStartedAt by mutableStateOf<Long?>(null)
    var taskConfirmed by mutableStateOf(false)
    var reflection by mutableStateOf("")
    var reflectionDone by mutableStateOf(false)
    var pauseStartedAt by mutableStateOf<Long?>(null)
}

/**
 * Raising the limit, or (with [weaken]) making the checkpoint itself easier.
 * Steps: PIN, remember why, the user's task, reflect, a short pause, decide.
 */
@Composable
fun CheckpointScreen(
    weaken: Boolean,
    onClose: () -> Unit,
    draftOwner: ViewModelStoreOwner? = null,
    model: CheckpointViewModel = viewModel(),
) {
    val container = LocalContainer.current
    val messages = LocalMessages.current
    val settings by container.settings.state.collectAsStateWithLifecycle()
    val cycle by container.repository.today.collectAsStateWithLifecycle()
    val draft: CheckpointDraftViewModel? = draftOwner?.let { viewModel(viewModelStoreOwner = it) }
    val pending = settings.pendingRaise
    var closed by remember { mutableStateOf(false) }
    fun close() {
        if (!closed) {
            closed = true
            onClose()
        }
    }
    if (!weaken && pending == null) {
        // Completed, abandoned or expired.
        LaunchedEffect(Unit) { close() }
        return
    }

    var now by remember { mutableLongStateOf(container.clock.wallMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = container.clock.wallMillis()
            delay(250)
        }
    }

    val checkpoint = settings.checkpoint
    val priorRequests = remember { if (weaken) 0 else container.allowances.priorRequestsToday() }
    val adaptiveExtra = remember(settings.analysisJson) {
        settings.analysisJson
            ?.takeIf { settings.analysisEnabled }
            ?.let { AnalysisResponse.parse(it, settings.allowanceMinutes).getOrNull()?.extraPauseSeconds }
            ?: 0
    }
    val pauseSeconds = CheckpointRules.pauseSeconds(priorRequests, adaptiveExtra)
    val taskStartedAt = if (weaken) model.taskStartedAt else pending?.taskStartedAtMillis
    val progress = CheckpointProgress(
        requestedMinutes = pending?.minutes ?: settings.allowanceMinutes,
        pinVerified = model.pinVerified,
        taskStartedAtMillis = taskStartedAt,
        taskConfirmed = model.taskConfirmed,
        reflection = model.reflection,
        pauseStartedAtMillis = model.pauseStartedAt,
    )

    val kept = stringResource(R.string.checkpoint_kept)
    val keepLabel = stringResource(if (weaken) R.string.checkpoint_keep_change else R.string.checkpoint_keep)
    val keep = {
        if (!weaken) container.allowances.abandonRaise()
        messages.show(kept)
        close()
    }
    val doneNow = stringResource(R.string.checkpoint_done_now, progress.requestedMinutes.asMinutes())
    val doneTomorrow = stringResource(R.string.checkpoint_done_tomorrow, progress.requestedMinutes.asMinutes())
    val saved = stringResource(R.string.checkpoint_saved)

    fun confirm() {
        val pass = CheckpointRules.tryPass(checkpoint, progress, pauseSeconds, container.clock.wallMillis())
            ?: return
        if (weaken) {
            val proposed = draft ?: return
            container.settings.update {
                it.copy(
                    ambition = proposed.ambition.trim(),
                    task = proposed.task.trim(),
                    taskMinutes = proposed.effectiveTaskMinutes,
                )
            }
            messages.show(saved)
        } else {
            val timing = settings.increaseTiming
            if (container.allowances.completeRaise(pass, timing)) {
                messages.show(
                    if (timing == com.reelguard.core.allowance.IncreaseTiming.IMMEDIATE) doneNow else doneTomorrow,
                )
            }
        }
        close()
    }

    Column(Modifier.fillMaxSize().imePadding()) {
        TopBar(stringResource(R.string.checkpoint_title), onBack = ::close)
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(Space.m),
            verticalArrangement = Arrangement.spacedBy(Space.m),
        ) {
            Heading(
                if (weaken) {
                    stringResource(R.string.checkpoint_change_heading)
                } else {
                    stringResource(R.string.checkpoint_raise_heading, progress.requestedMinutes.asMinutes())
                },
            )
            when {
                !model.pinVerified -> PinForm(onVerified = { model.pinVerified = true })

                !model.whySeen -> {
                    SectionCard {
                        Text(
                            stringResource(R.string.checkpoint_why_title),
                            style = MaterialTheme.typography.labelLarge,
                        )
                        Text(checkpoint.ambition, style = MaterialTheme.typography.headlineSmall)
                        Note(
                            stringResource(
                                R.string.checkpoint_why_today,
                                (cycle?.usedMillis ?: 0).asDuration(),
                                (cycle?.allowanceMillis ?: 0).asDuration(),
                            ),
                        )
                        if (!weaken && priorRequests > 0) {
                            Note(stringResource(R.string.checkpoint_why_requests, priorRequests + 1))
                        }
                    }
                    PrimaryButton(keepLabel, onClick = keep)
                    SecondaryButton(stringResource(R.string.action_continue), onClick = { model.whySeen = true })
                }

                checkpoint.requiresTask && !model.taskConfirmed -> {
                    Heading(stringResource(R.string.checkpoint_task_title))
                    SectionCard { Text(checkpoint.task, style = MaterialTheme.typography.titleLarge) }
                    if (taskStartedAt == null) {
                        SecondaryButton(
                            stringResource(
                                R.string.checkpoint_task_start,
                                stringResource(R.string.checkpoint_minutes_value, checkpoint.taskMinutes),
                            ),
                            onClick = {
                                if (weaken) {
                                    model.taskStartedAt = container.clock.wallMillis()
                                } else {
                                    container.allowances.startTask()
                                }
                            },
                        )
                    } else {
                        val remaining = CheckpointRules.taskRemainingMillis(checkpoint, progress, now)
                        Countdown(remaining, checkpoint.taskMinutes * 60_000L)
                        Body(stringResource(R.string.checkpoint_task_running))
                        SecondaryButton(
                            stringResource(R.string.checkpoint_task_done_button),
                            enabled = remaining == 0L,
                            onClick = { model.taskConfirmed = true },
                        )
                    }
                    PrimaryButton(keepLabel, onClick = keep)
                }

                !model.reflectionDone -> {
                    Heading(stringResource(R.string.checkpoint_reflect_title))
                    OutlinedTextField(
                        value = model.reflection,
                        onValueChange = { model.reflection = it.take(500) },
                        placeholder = { Text(stringResource(R.string.checkpoint_reflect_hint)) },
                        minLines = 3,
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Note(stringResource(R.string.checkpoint_reflect_hint))
                    val missing = CheckpointRules.MIN_REFLECTION_CHARS - model.reflection.trim().length
                    if (missing > 0) Note(pluralStringResource(R.plurals.checkpoint_reflect_min, missing, missing))
                    SecondaryButton(
                        stringResource(R.string.action_continue),
                        enabled = CheckpointRules.reflectionAccepted(model.reflection),
                        onClick = {
                            model.reflectionDone = true
                            model.pauseStartedAt = container.clock.wallMillis()
                        },
                    )
                    PrimaryButton(keepLabel, onClick = keep)
                }

                else -> {
                    val remaining = CheckpointRules.pauseRemainingMillis(progress, pauseSeconds, now)
                    if (remaining > 0) {
                        Heading(stringResource(R.string.checkpoint_pause_title))
                        Countdown(remaining, pauseSeconds * 1000L)
                        Body(stringResource(R.string.checkpoint_pause_body, DurationFormat.countdown(remaining)))
                    } else {
                        Heading(stringResource(R.string.checkpoint_pause_ready))
                    }
                    PrimaryButton(keepLabel, onClick = keep)
                    val label = when {
                        weaken -> R.string.checkpoint_confirm_change
                        settings.increaseTiming == com.reelguard.core.allowance.IncreaseTiming.IMMEDIATE ->
                            R.string.checkpoint_confirm_now
                        else -> R.string.checkpoint_confirm_tomorrow
                    }
                    SecondaryButton(stringResource(label), enabled = remaining == 0L, onClick = ::confirm)
                }
            }
        }
    }
}

@Composable
private fun Countdown(remaining: Long, total: Long) {
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(DurationFormat.countdown(remaining), style = MaterialTheme.typography.displayMedium)
        LinearProgressIndicator(
            progress = { if (total > 0) 1f - remaining.toFloat() / total else 1f },
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
