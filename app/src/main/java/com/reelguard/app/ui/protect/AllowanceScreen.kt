package com.reelguard.app.ui.protect

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.reelguard.app.R
import com.reelguard.app.ui.LocalContainer
import com.reelguard.app.ui.LocalMessages
import com.reelguard.app.ui.Routes
import com.reelguard.app.ui.components.LabeledRow
import com.reelguard.app.ui.components.Note
import com.reelguard.app.ui.components.NumberField
import com.reelguard.app.ui.components.PrimaryButton
import com.reelguard.app.ui.components.SecondaryButton
import com.reelguard.app.ui.components.SectionCard
import com.reelguard.app.ui.components.TopBar
import com.reelguard.app.ui.format.asDay
import com.reelguard.app.ui.format.asDuration
import com.reelguard.app.ui.format.asMinutes
import com.reelguard.app.ui.theme.Space
import com.reelguard.core.allowance.AllowanceRules
import com.reelguard.core.allowance.ChangeKind

@Composable
fun AllowanceScreen(onBack: () -> Unit, go: (String) -> Unit) {
    val container = LocalContainer.current
    val messages = LocalMessages.current
    val settings by container.settings.state.collectAsStateWithLifecycle()
    val cycle by container.repository.today.collectAsStateWithLifecycle()
    var input by rememberSaveable { mutableStateOf("") }
    var confirmLower by rememberSaveable { mutableStateOf<Int?>(null) }
    val updated = stringResource(R.string.allowance_updated)

    Column(Modifier.fillMaxSize().imePadding()) {
        TopBar(stringResource(R.string.allowance_title), onBack)
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(Space.m),
            verticalArrangement = Arrangement.spacedBy(Space.m),
        ) {
            SectionCard {
                LabeledRow(stringResource(R.string.allowance_current), settings.allowanceMinutes.asMinutes())
                settings.scheduled?.let {
                    Note(
                        stringResource(
                            R.string.allowance_scheduled_note,
                            it.minutes.asMinutes(),
                            it.effectiveOn.asDay(),
                        ),
                    )
                    TextButton(onClick = { container.allowances.cancelScheduled() }) {
                        Text(stringResource(R.string.dashboard_scheduled_cancel))
                    }
                }
            }
            val minutes = input.toIntOrNull()?.takeIf(AllowanceRules::isValid)
            NumberField(
                value = input,
                onValueChange = { input = it },
                label = stringResource(R.string.allowance_new),
                error = if (input.isNotEmpty() && minutes == null) {
                    stringResource(R.string.setup_allowance_error)
                } else {
                    null
                },
            )
            if (minutes != null) {
                when (AllowanceRules.kind(settings.allowanceMinutes, minutes)) {
                    ChangeKind.REDUCTION -> {
                        Note(stringResource(R.string.allowance_lower_note))
                        PrimaryButton(
                            stringResource(R.string.allowance_lower_button),
                            onClick = { confirmLower = minutes },
                        )
                    }
                    ChangeKind.INCREASE -> {
                        Note(stringResource(R.string.allowance_raise_note))
                        SecondaryButton(stringResource(R.string.allowance_raise_button), onClick = {
                            container.allowances.beginRaise(minutes)
                            input = ""
                            go(Routes.CHECKPOINT_RAISE)
                        })
                    }
                    ChangeKind.UNCHANGED -> Note(stringResource(R.string.allowance_same))
                }
            }
        }
    }

    confirmLower?.let { minutes ->
        val used = cycle?.usedMillis ?: 0
        val pausesNow = used >= AllowanceRules.millis(minutes)
        AlertDialog(
            onDismissRequest = { confirmLower = null },
            title = { Text(stringResource(R.string.allowance_lower_confirm_title, minutes.asMinutes())) },
            text = {
                Text(
                    if (pausesNow) {
                        stringResource(R.string.allowance_lower_confirm_paused, used.asDuration())
                    } else {
                        stringResource(R.string.allowance_lower_confirm_body)
                    },
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmLower = null
                    if (minutes < container.settings.current.allowanceMinutes) {
                        container.allowances.reduce(minutes)
                        input = ""
                        messages.show(updated)
                        onBack()
                    }
                }) { Text(stringResource(R.string.allowance_lower_button)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmLower = null }) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }
}
