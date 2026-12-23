package com.reelguard.app.ui.protect

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.reelguard.app.R
import com.reelguard.app.data.Settings
import com.reelguard.app.ui.LocalContainer
import com.reelguard.app.ui.LocalMessages
import com.reelguard.app.ui.Routes
import com.reelguard.app.ui.components.ChoiceRow
import com.reelguard.app.ui.components.Note
import com.reelguard.app.ui.components.PrimaryButton
import com.reelguard.app.ui.components.SectionTitle
import com.reelguard.app.ui.components.TopBar
import com.reelguard.app.ui.setup.CheckpointFields
import com.reelguard.app.ui.theme.Space
import com.reelguard.core.allowance.IncreaseTiming
import com.reelguard.core.checkpoint.CheckpointSettings

/** Edits being made to the checkpoint; kept while the easier-checkpoint flow runs on top. */
class CheckpointDraftViewModel : ViewModel() {
    var ambition by mutableStateOf("")
    var task by mutableStateOf("")
    var taskMinutes by mutableIntStateOf(0)
    private var loaded = false

    val effectiveTaskMinutes: Int get() = if (task.isBlank()) 0 else taskMinutes
    val proposed: CheckpointSettings get() = CheckpointSettings(ambition.trim(), task.trim(), effectiveTaskMinutes)

    fun load(settings: Settings) {
        if (loaded) return
        loaded = true
        ambition = settings.ambition
        task = settings.task
        taskMinutes = settings.taskMinutes
    }
}

@Composable
fun CheckpointSettingsScreen(
    onBack: () -> Unit,
    go: (String) -> Unit,
    draft: CheckpointDraftViewModel = viewModel(),
) {
    val container = LocalContainer.current
    val messages = LocalMessages.current
    val settings by container.settings.state.collectAsStateWithLifecycle()
    var askPinForImmediate by rememberSaveable { mutableStateOf(false) }
    draft.load(settings)
    val saved = stringResource(R.string.checkpoint_saved)

    Column(Modifier.fillMaxSize().imePadding()) {
        TopBar(stringResource(R.string.checkpoint_settings_title), onBack)
        Column(Modifier.verticalScroll(rememberScrollState()).padding(Space.m)) {
            CheckpointFields(
                ambition = draft.ambition,
                onAmbition = { draft.ambition = it },
                ambitionError = draft.ambition.isBlank(),
                task = draft.task,
                onTask = {
                    if (draft.task.isBlank() && draft.taskMinutes == 0) draft.taskMinutes = 5
                    draft.task = it
                },
                taskMinutes = draft.taskMinutes,
                onTaskMinutes = { draft.taskMinutes = it },
            )
            Spacer(Modifier.height(Space.s))
            Note(stringResource(R.string.checkpoint_settings_note))
            Spacer(Modifier.height(Space.m))
            PrimaryButton(
                stringResource(R.string.action_save),
                enabled = draft.ambition.isNotBlank() && draft.proposed != settings.checkpoint,
                onClick = {
                    val proposed = draft.proposed
                    if (settings.checkpoint.isWeakenedBy(proposed)) {
                        go(Routes.CHECKPOINT_WEAKEN)
                    } else {
                        container.settings.update {
                            it.copy(
                                ambition = proposed.ambition,
                                task = proposed.task,
                                taskMinutes = proposed.taskMinutes,
                            )
                        }
                        messages.show(saved)
                        onBack()
                    }
                },
            )

            SectionTitle(stringResource(R.string.increase_timing_label))
            ChoiceRow(
                title = stringResource(R.string.increase_timing_next_day),
                subtitle = stringResource(R.string.increase_timing_next_day_hint),
                selected = settings.increaseTiming == IncreaseTiming.NEXT_DAY,
                onClick = { container.settings.update { it.copy(increaseTiming = IncreaseTiming.NEXT_DAY) } },
            )
            ChoiceRow(
                title = stringResource(R.string.increase_timing_now),
                subtitle = stringResource(R.string.increase_timing_now_hint),
                selected = settings.increaseTiming == IncreaseTiming.IMMEDIATE,
                onClick = {
                    if (settings.increaseTiming != IncreaseTiming.IMMEDIATE) askPinForImmediate = true
                },
            )
            Note(stringResource(R.string.checkpoint_settings_timing_note))
        }
    }

    if (askPinForImmediate) {
        PinGateDialog(
            onDismiss = { askPinForImmediate = false },
            onVerified = {
                askPinForImmediate = false
                container.settings.update { it.copy(increaseTiming = IncreaseTiming.IMMEDIATE) }
            },
        )
    }
}
