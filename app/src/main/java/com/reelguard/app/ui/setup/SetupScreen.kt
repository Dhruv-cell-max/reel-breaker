package com.reelguard.app.ui.setup

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import com.reelguard.app.R
import com.reelguard.app.ui.LocalContainer
import com.reelguard.app.ui.components.Body
import com.reelguard.app.ui.components.ChoiceRow
import com.reelguard.app.ui.components.Heading
import com.reelguard.app.ui.components.LabeledRow
import com.reelguard.app.ui.components.Note
import com.reelguard.app.ui.components.NumberField
import com.reelguard.app.ui.components.PrimaryButton
import com.reelguard.app.ui.components.QuietButton
import com.reelguard.app.ui.components.SecretField
import com.reelguard.app.ui.components.SectionCard
import com.reelguard.app.ui.components.SectionTitle
import com.reelguard.app.ui.format.asDuration
import com.reelguard.app.ui.format.asMinutes
import com.reelguard.app.ui.theme.Space
import com.reelguard.core.allowance.AllowanceRules
import com.reelguard.core.allowance.IncreaseTiming
import com.reelguard.core.security.PinRules
import com.reelguard.core.security.PinValidation
import com.reelguard.core.tracking.WarningPolicy
import com.reelguard.core.tracking.WarningLevel
import kotlinx.coroutines.launch

private const val STEPS = 4

val TASK_MINUTE_OPTIONS = listOf(0, 2, 5, 10, 15, 30)

/** Holds the answers in memory only, so the PIN never lands in saved instance state. */
class SetupViewModel : ViewModel() {
    var step by mutableIntStateOf(0)
    var minutes by mutableStateOf("")
    var pin by mutableStateOf("")
    var pinAgain by mutableStateOf("")
    var ambition by mutableStateOf("")
    var task by mutableStateOf("")
    var taskMinutes by mutableIntStateOf(5)
    var timing by mutableStateOf(IncreaseTiming.NEXT_DAY)
    var showErrors by mutableStateOf(false)
    var saving by mutableStateOf(false)

    val allowanceMinutes: Int? get() = minutes.toIntOrNull()?.takeIf(AllowanceRules::isValid)
    val pinValid: Boolean get() = PinRules.validate(pin) == PinValidation.OK
    val effectiveTaskMinutes: Int get() = if (task.isBlank()) 0 else taskMinutes

    fun stepValid(): Boolean = when (step) {
        0 -> allowanceMinutes != null
        1 -> pinValid && pin == pinAgain
        2 -> ambition.isNotBlank()
        else -> true
    }

    fun next() {
        if (stepValid()) {
            step++
            showErrors = false
        } else {
            showErrors = true
        }
    }

    fun clearSecrets() {
        pin = ""
        pinAgain = ""
    }
}

@Composable
fun SetupScreen(onExit: () -> Unit, model: SetupViewModel = viewModel()) {
    val container = LocalContainer.current
    val scope = rememberCoroutineScope()
    BackHandler { if (model.step == 0) onExit() else model.step-- }

    fun finish() {
        val minutes = model.allowanceMinutes ?: return
        if (model.saving) return
        model.saving = true
        scope.launch {
            container.pins.set(model.pin)
            container.settings.update {
                it.copy(
                    ambition = model.ambition.trim(),
                    task = model.task.trim(),
                    taskMinutes = model.effectiveTaskMinutes,
                    increaseTiming = model.timing,
                )
            }
            container.allowances.setInitial(minutes)
            container.settings.update { it.copy(setupComplete = true) }
            if (container.serviceConnected.value) container.repository.markProtectionSeen()
            model.clearSecrets()
            model.saving = false
        }
    }

    Column(Modifier.fillMaxSize().safeDrawingPadding().imePadding().padding(horizontal = Space.l)) {
        Spacer(Modifier.height(Space.m))
        LinearProgressIndicator(
            progress = { (model.step + 1f) / STEPS },
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(Space.s))
        Note(stringResource(R.string.setup_step, model.step + 1, STEPS))
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(top = Space.l)) {
            when (model.step) {
                0 -> AllowanceStep(model)
                1 -> PinStep(model)
                2 -> CheckpointStep(model)
                else -> ReviewStep(model)
            }
            Spacer(Modifier.height(Space.l))
        }
        if (model.step < STEPS - 1) {
            PrimaryButton(stringResource(R.string.action_continue), onClick = model::next)
        } else {
            PrimaryButton(stringResource(R.string.setup_review_start), onClick = ::finish, enabled = !model.saving)
        }
        QuietButton(
            stringResource(R.string.action_back),
            onClick = { if (model.step == 0) onExit() else model.step-- },
        )
        Spacer(Modifier.height(Space.s))
    }
}

@Composable
private fun StepHeader(title: Int, body: Int) {
    Heading(stringResource(title))
    Spacer(Modifier.height(Space.m))
    Body(stringResource(body))
    Spacer(Modifier.height(Space.l))
}

@Composable
private fun AllowanceStep(model: SetupViewModel) {
    StepHeader(R.string.setup_allowance_title, R.string.setup_allowance_body)
    val minutes = model.allowanceMinutes
    NumberField(
        value = model.minutes,
        onValueChange = { model.minutes = it },
        label = stringResource(R.string.setup_allowance_hint),
        error = if (model.showErrors && minutes == null) stringResource(R.string.setup_allowance_error) else null,
    )
    if (minutes != null) {
        val millis = AllowanceRules.millis(minutes)
        val policy = WarningPolicy()
        Spacer(Modifier.height(Space.s))
        Note(
            stringResource(
                R.string.setup_allowance_preview,
                policy.thresholdMillis(WarningLevel.FIRST, millis).asDuration(),
                policy.thresholdMillis(WarningLevel.FINAL, millis).asDuration(),
                millis.asDuration(),
            ),
        )
    }
}

@Composable
private fun PinStep(model: SetupViewModel) {
    StepHeader(R.string.setup_pin_title, R.string.setup_pin_body)
    SecretField(
        value = model.pin,
        onValueChange = { model.pin = it },
        label = stringResource(R.string.pin_label),
        error = if (model.showErrors && !model.pinValid) stringResource(R.string.pin_too_short) else null,
        imeAction = ImeAction.Next,
    )
    SecretField(
        value = model.pinAgain,
        onValueChange = { model.pinAgain = it },
        label = stringResource(R.string.pin_confirm_label),
        error = if (model.showErrors && model.pinAgain != model.pin) stringResource(R.string.pin_mismatch) else null,
        onDone = model::next,
    )
    Spacer(Modifier.height(Space.s))
    Note(stringResource(R.string.setup_pin_recovery_note))
}

@Composable
private fun CheckpointStep(model: SetupViewModel) {
    StepHeader(R.string.setup_checkpoint_title, R.string.setup_checkpoint_body)
    CheckpointFields(
        ambition = model.ambition,
        onAmbition = { model.ambition = it },
        ambitionError = model.showErrors && model.ambition.isBlank(),
        task = model.task,
        onTask = { model.task = it },
        taskMinutes = model.taskMinutes,
        onTaskMinutes = { model.taskMinutes = it },
    )
    SectionTitle(stringResource(R.string.increase_timing_label))
    ChoiceRow(
        title = stringResource(R.string.increase_timing_next_day),
        subtitle = stringResource(R.string.increase_timing_next_day_hint),
        selected = model.timing == IncreaseTiming.NEXT_DAY,
        onClick = { model.timing = IncreaseTiming.NEXT_DAY },
    )
    ChoiceRow(
        title = stringResource(R.string.increase_timing_now),
        subtitle = stringResource(R.string.increase_timing_now_hint),
        selected = model.timing == IncreaseTiming.IMMEDIATE,
        onClick = { model.timing = IncreaseTiming.IMMEDIATE },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CheckpointFields(
    ambition: String,
    onAmbition: (String) -> Unit,
    ambitionError: Boolean,
    task: String,
    onTask: (String) -> Unit,
    taskMinutes: Int,
    onTaskMinutes: (Int) -> Unit,
) {
    val keyboard = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Next)
    OutlinedTextField(
        value = ambition,
        onValueChange = { onAmbition(it.take(200)) },
        label = { Text(stringResource(R.string.checkpoint_ambition_label)) },
        placeholder = { Text(stringResource(R.string.checkpoint_ambition_hint)) },
        isError = ambitionError,
        supportingText = if (ambitionError) {
            { Text(stringResource(R.string.setup_field_required)) }
        } else {
            null
        },
        keyboardOptions = keyboard,
        modifier = Modifier.fillMaxWidth(),
    )
    OutlinedTextField(
        value = task,
        onValueChange = { onTask(it.take(200)) },
        label = { Text(stringResource(R.string.checkpoint_task_label)) },
        placeholder = { Text(stringResource(R.string.checkpoint_task_hint)) },
        keyboardOptions = keyboard.copy(imeAction = ImeAction.Done),
        modifier = Modifier.fillMaxWidth().padding(top = Space.s),
    )
    if (task.isNotBlank()) {
        Spacer(Modifier.height(Space.m))
        Text(stringResource(R.string.checkpoint_task_minutes_label), style = MaterialTheme.typography.bodyMedium)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
            TASK_MINUTE_OPTIONS.forEach { option ->
                FilterChip(
                    selected = taskMinutes == option,
                    onClick = { onTaskMinutes(option) },
                    label = {
                        Text(
                            if (option == 0) stringResource(R.string.checkpoint_task_none)
                            else stringResource(R.string.checkpoint_minutes_value, option),
                        )
                    },
                )
            }
        }
    }
}

@Composable
private fun ReviewStep(model: SetupViewModel) {
    StepHeader(R.string.setup_review_title, R.string.setup_review_body)
    SectionCard {
        LabeledRow(stringResource(R.string.setup_review_allowance), (model.allowanceMinutes ?: 0).asMinutes())
        LabeledRow(stringResource(R.string.setup_review_ambition), model.ambition.trim())
        LabeledRow(
            stringResource(R.string.setup_review_task),
            if (model.effectiveTaskMinutes > 0) {
                "${model.task.trim()} · " +
                    stringResource(R.string.checkpoint_minutes_value, model.effectiveTaskMinutes)
            } else {
                stringResource(R.string.checkpoint_task_none)
            },
        )
        LabeledRow(
            stringResource(R.string.setup_review_timing),
            stringResource(
                if (model.timing == IncreaseTiming.NEXT_DAY) R.string.increase_timing_next_day
                else R.string.increase_timing_now,
            ),
        )
    }
}
