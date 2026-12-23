package com.reelguard.app.ui.protect

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import com.reelguard.app.R
import com.reelguard.app.security.PinCheck
import com.reelguard.app.ui.LocalContainer
import com.reelguard.app.ui.components.Note
import com.reelguard.app.ui.components.PrimaryButton
import com.reelguard.app.ui.components.QuietButton
import com.reelguard.app.ui.components.SecretField
import com.reelguard.app.ui.format.asDuration
import com.reelguard.app.ui.theme.Space
import com.reelguard.core.security.PinRules
import com.reelguard.core.security.PinValidation
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Ask for the current PIN. [onVerified] runs only after a correct entry. */
@Composable
fun PinForm(onVerified: () -> Unit) {
    val container = LocalContainer.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    var pin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var checking by remember { mutableStateOf(false) }
    var recovering by rememberSaveable { mutableStateOf(false) }

    fun submit() {
        if (checking || pin.isEmpty()) return
        checking = true
        scope.launch {
            val result = container.pins.verify(pin)
            pin = ""
            checking = false
            error = when (result) {
                PinCheck.Ok -> null
                is PinCheck.Wrong ->
                    if (result.triesBeforeLock in 1..3) {
                        resources.getQuantityString(
                            R.plurals.pin_wrong_attempts,
                            result.triesBeforeLock,
                            result.triesBeforeLock,
                        )
                    } else {
                        resources.getString(R.string.pin_wrong)
                    }
                is PinCheck.Locked -> resources.getString(R.string.pin_locked, result.remainingMillis.asDuration())
            }
            if (result == PinCheck.Ok) onVerified()
        }
    }

    Column {
        SecretField(
            value = pin,
            onValueChange = {
                pin = it
                error = null
            },
            label = stringResource(R.string.pin_current_label),
            error = error,
            onDone = ::submit,
        )
        PrimaryButton(
            stringResource(R.string.action_continue),
            onClick = ::submit,
            enabled = !checking && pin.isNotEmpty(),
        )
        QuietButton(stringResource(R.string.pin_forgot), onClick = { recovering = true })
    }
    if (recovering) PinRecoveryDialog(onDismiss = { recovering = false })
}

@Composable
fun PinGateDialog(onDismiss: () -> Unit, onVerified: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.pin_gate_title)) },
        text = {
            Column(androidx.compose.ui.Modifier.verticalScroll(rememberScrollState())) {
                Text(stringResource(R.string.pin_gate_body))
                Spacer(androidx.compose.ui.Modifier.height(Space.m))
                PinForm(onVerified)
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

/** Two entries of a new PIN. */
@Composable
fun NewPinForm(onSaved: () -> Unit) {
    val container = LocalContainer.current
    val scope = rememberCoroutineScope()
    var pin by remember { mutableStateOf("") }
    var again by remember { mutableStateOf("") }
    var submitted by remember { mutableStateOf(false) }
    val tooShort = PinRules.validate(pin) != PinValidation.OK
    val mismatch = pin != again

    fun save() {
        if (tooShort || mismatch) {
            submitted = true
            return
        }
        scope.launch {
            container.pins.set(pin)
            pin = ""
            again = ""
            onSaved()
        }
    }

    Column {
        SecretField(
            value = pin,
            onValueChange = { pin = it },
            label = stringResource(R.string.pin_new_label),
            error = if (submitted && tooShort) stringResource(R.string.pin_too_short) else null,
            imeAction = ImeAction.Next,
        )
        SecretField(
            value = again,
            onValueChange = { again = it },
            label = stringResource(R.string.pin_confirm_label),
            error = if (submitted && mismatch) stringResource(R.string.pin_mismatch) else null,
            onDone = ::save,
        )
        PrimaryButton(stringResource(R.string.action_save), onClick = ::save)
    }
}

/** A forgotten PIN can be replaced 24 hours after asking. */
@Composable
private fun PinRecoveryDialog(onDismiss: () -> Unit) {
    val container = LocalContainer.current
    var remaining by remember { mutableLongStateOf(container.pins.recoveryRemainingMillis() ?: -1L) }
    LaunchedEffect(Unit) {
        while (true) {
            remaining = container.pins.recoveryRemainingMillis() ?: -1L
            delay(1_000)
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.pin_recovery_title)) },
        text = {
            Column(androidx.compose.ui.Modifier.verticalScroll(rememberScrollState())) {
                when {
                    remaining < 0 -> {
                        Text(stringResource(R.string.pin_recovery_body))
                        Spacer(androidx.compose.ui.Modifier.height(Space.m))
                        PrimaryButton(stringResource(R.string.pin_recovery_start), onClick = {
                            container.pins.requestRecovery()
                            remaining = container.pins.recoveryRemainingMillis() ?: -1L
                        })
                    }
                    remaining > 0 -> {
                        Text(stringResource(R.string.pin_recovery_waiting, remaining.asDuration()))
                        QuietButton(stringResource(R.string.pin_recovery_cancel), onClick = {
                            container.pins.cancelRecovery()
                            remaining = -1L
                        })
                    }
                    else -> {
                        Note(stringResource(R.string.pin_recovery_ready))
                        NewPinForm(onSaved = onDismiss)
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_done)) } },
    )
}
