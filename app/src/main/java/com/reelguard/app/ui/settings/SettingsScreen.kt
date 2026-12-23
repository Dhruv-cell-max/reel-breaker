package com.reelguard.app.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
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
import com.reelguard.app.data.ThemeMode
import com.reelguard.app.ui.LocalContainer
import com.reelguard.app.ui.Routes
import com.reelguard.app.ui.components.ChoiceRow
import com.reelguard.app.ui.components.NavRow
import com.reelguard.app.ui.components.Note
import com.reelguard.app.ui.components.SectionTitle
import com.reelguard.app.ui.components.SwitchRow
import com.reelguard.app.ui.components.TopBar
import com.reelguard.app.ui.format.asMinutes
import com.reelguard.app.ui.protect.PinGateDialog
import com.reelguard.app.ui.theme.Space
import com.reelguard.core.allowance.IncreaseTiming
import com.reelguard.core.tracking.RestrictionScope

/** Changes that loosen the limit and therefore wait for the PIN. */
private enum class Loosen { REELS_ONLY, STOP_COUNTING_ELSEWHERE }

@Composable
fun SettingsScreen(go: (String) -> Unit) {
    val container = LocalContainer.current
    val settings by container.settings.state.collectAsStateWithLifecycle()
    var confirmWholeApp by rememberSaveable { mutableStateOf(false) }
    var pinFor by rememberSaveable { mutableStateOf<Loosen?>(null) }

    Column(Modifier.fillMaxSize()) {
        TopBar(stringResource(R.string.settings_title))
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = Space.s)) {
            Title(R.string.settings_section_limit)
            NavRow(
                stringResource(R.string.settings_allowance),
                subtitle = settings.allowanceMinutes.asMinutes(),
                onClick = { go(Routes.ALLOWANCE) },
            )
            NavRow(
                stringResource(R.string.settings_increase_timing),
                subtitle = stringResource(
                    if (settings.increaseTiming == IncreaseTiming.NEXT_DAY) R.string.increase_timing_next_day
                    else R.string.increase_timing_now,
                ),
                onClick = { go(Routes.CHECKPOINT_SETTINGS) },
            )
            Note(stringResource(R.string.settings_scope), Modifier.padding(horizontal = Space.s, vertical = Space.xs))
            ChoiceRow(
                title = stringResource(R.string.settings_scope_reels),
                subtitle = stringResource(R.string.settings_scope_reels_hint),
                selected = settings.scope == RestrictionScope.REELS_SECTION,
                onClick = { if (settings.scope != RestrictionScope.REELS_SECTION) pinFor = Loosen.REELS_ONLY },
            )
            ChoiceRow(
                title = stringResource(R.string.settings_scope_whole),
                subtitle = stringResource(R.string.settings_scope_whole_hint),
                selected = settings.scope == RestrictionScope.WHOLE_INSTAGRAM,
                onClick = { if (settings.scope != RestrictionScope.WHOLE_INSTAGRAM) confirmWholeApp = true },
            )
            SwitchRow(
                title = stringResource(R.string.settings_count_elsewhere),
                subtitle = stringResource(R.string.settings_count_elsewhere_hint),
                checked = settings.countViewerOpenedElsewhere,
                onCheckedChange = { on ->
                    if (on) {
                        container.settings.update { it.copy(countViewerOpenedElsewhere = true) }
                    } else {
                        pinFor = Loosen.STOP_COUNTING_ELSEWHERE
                    }
                },
            )

            Title(R.string.settings_section_protection)
            NavRow(stringResource(R.string.settings_change_pin), onClick = { go(Routes.CHANGE_PIN) })
            NavRow(stringResource(R.string.settings_checkpoint), onClick = { go(Routes.CHECKPOINT_SETTINGS) })

            Title(R.string.settings_section_notifications)
            SwitchRow(
                title = stringResource(R.string.settings_warning_notifications),
                checked = settings.warningNotifications,
                onCheckedChange = { on -> container.settings.update { it.copy(warningNotifications = on) } },
            )
            NavRow(stringResource(R.string.settings_preview_first), onClick = { go(Routes.preview("first")) })
            NavRow(stringResource(R.string.settings_preview_final), onClick = { go(Routes.preview("final")) })
            NavRow(stringResource(R.string.settings_preview_restriction), onClick = { go(Routes.preview("limit")) })

            Title(R.string.settings_section_appearance)
            listOf(
                ThemeMode.SYSTEM to R.string.settings_theme_system,
                ThemeMode.LIGHT to R.string.settings_theme_light,
                ThemeMode.DARK to R.string.settings_theme_dark,
            ).forEach { (mode, label) ->
                ChoiceRow(
                    title = stringResource(label),
                    selected = settings.theme == mode,
                    onClick = { container.settings.update { it.copy(theme = mode) } },
                )
            }

            Title(R.string.settings_section_privacy)
            NavRow(stringResource(R.string.settings_privacy), onClick = { go(Routes.PRIVACY) })
            NavRow(stringResource(R.string.settings_history), onClick = { go(Routes.HISTORY) })
            NavRow(
                stringResource(R.string.settings_analysis),
                subtitle = stringResource(if (settings.analysisEnabled) R.string.settings_on else R.string.settings_off),
                onClick = { go(Routes.ANALYSIS) },
            )

            Title(R.string.settings_section_system)
            NavRow(stringResource(R.string.settings_permissions), onClick = { go(Routes.PERMISSIONS) })
            NavRow(stringResource(R.string.settings_detection), onClick = { go(Routes.DETECTION) })
            NavRow(stringResource(R.string.settings_about), onClick = { go(Routes.ABOUT) })
            Spacer(Modifier.height(Space.l))
        }
    }

    if (confirmWholeApp) {
        AlertDialog(
            onDismissRequest = { confirmWholeApp = false },
            title = { Text(stringResource(R.string.settings_scope_whole_confirm_title)) },
            text = { Text(stringResource(R.string.settings_scope_whole_confirm_body)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmWholeApp = false
                    container.settings.update { it.copy(scope = RestrictionScope.WHOLE_INSTAGRAM) }
                }) { Text(stringResource(R.string.settings_scope_whole)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmWholeApp = false }) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }
    pinFor?.let { change ->
        PinGateDialog(
            onDismiss = { pinFor = null },
            onVerified = {
                pinFor = null
                container.settings.update {
                    when (change) {
                        Loosen.REELS_ONLY -> it.copy(scope = RestrictionScope.REELS_SECTION)
                        Loosen.STOP_COUNTING_ELSEWHERE -> it.copy(countViewerOpenedElsewhere = false)
                    }
                }
            },
        )
    }
}

@Composable
private fun Title(text: Int) {
    SectionTitle(stringResource(text), Modifier.padding(horizontal = Space.s))
}
