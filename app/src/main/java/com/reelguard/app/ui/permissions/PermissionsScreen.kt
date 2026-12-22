package com.reelguard.app.ui.permissions

import android.Manifest
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.reelguard.app.R
import com.reelguard.app.permissions.InstagramInstall
import com.reelguard.app.permissions.Permissions
import com.reelguard.app.permissions.startSafely
import com.reelguard.app.ui.LocalContainer
import com.reelguard.app.ui.components.Note
import com.reelguard.app.ui.components.PrimaryButton
import com.reelguard.app.ui.components.QuietButton
import com.reelguard.app.ui.components.SecondaryButton
import com.reelguard.app.ui.components.SectionCard
import com.reelguard.app.ui.components.TopBar
import com.reelguard.app.ui.theme.LocalStatusColors
import com.reelguard.app.ui.theme.Space
import kotlinx.coroutines.delay

data class PermissionState(
    val accessibility: Boolean,
    val notifications: Boolean,
    val battery: Boolean,
    val instagram: InstagramInstall?,
)

private fun read(context: Context) = PermissionState(
    accessibility = Permissions.accessibilityEnabled(context),
    notifications = Permissions.notificationsAllowed(context),
    battery = Permissions.batteryUnrestricted(context),
    instagram = Permissions.instagram(context),
)

/** Current grants, re-read whenever the screen resumes and once a second while visible. */
@Composable
fun rememberPermissionState(): PermissionState {
    val context = LocalContext.current
    var state by remember { mutableStateOf(read(context)) }
    LifecycleResumeEffect(Unit) {
        state = read(context)
        onPauseOrDispose {}
    }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1_000)
            state = read(context)
        }
    }
    return state
}

@Composable
fun PermissionsScreen(onBack: () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        TopBar(stringResource(R.string.permissions_title), onBack)
        Column(Modifier.verticalScroll(rememberScrollState()).padding(Space.m)) {
            PermissionCards()
        }
    }
}

@Composable
fun PermissionCards() {
    val context = LocalContext.current
    val container = LocalContainer.current
    val state = rememberPermissionState()
    val settings by container.settings.state.collectAsStateWithLifecycle()
    var showDisclosure by rememberSaveable { mutableStateOf(false) }
    var showRestrictedHelp by rememberSaveable { mutableStateOf(false) }

    val notificationRequest = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        // After two refusals Android stops asking; send the user to settings instead.
        if (!granted) context.startSafely(notificationSettings(context))
    }

    Column(verticalArrangement = Arrangement.spacedBy(Space.m)) {
        PermissionCard(
            title = stringResource(R.string.permission_accessibility_title),
            body = stringResource(R.string.permission_accessibility_body),
            required = true,
            granted = state.accessibility,
        ) {
            if (!state.accessibility) {
                Note(stringResource(R.string.permission_accessibility_path))
                Spacer(Modifier.height(Space.s))
                PrimaryButton(stringResource(R.string.permission_accessibility_open), onClick = {
                    if (settings.disclosureAccepted) {
                        context.startSafely(Permissions.accessibilitySettings())
                    } else {
                        showDisclosure = true
                    }
                })
                QuietButton(
                    stringResource(R.string.permission_restricted_title),
                    onClick = { showRestrictedHelp = !showRestrictedHelp },
                )
                if (showRestrictedHelp) {
                    Note(stringResource(R.string.permission_restricted_body))
                    Spacer(Modifier.height(Space.s))
                    SecondaryButton(stringResource(R.string.permission_app_info), onClick = {
                        context.startSafely(Permissions.appInfo(context))
                    })
                }
            }
        }
        PermissionCard(
            title = stringResource(R.string.permission_notifications_title),
            body = stringResource(R.string.permission_notifications_body),
            required = false,
            granted = state.notifications,
        ) {
            if (!state.notifications) {
                SecondaryButton(stringResource(R.string.permission_notifications_allow), onClick = {
                    if (Build.VERSION.SDK_INT >= 33) {
                        notificationRequest.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                        context.startSafely(notificationSettings(context))
                    }
                })
            }
        }
        PermissionCard(
            title = stringResource(R.string.permission_battery_title),
            body = stringResource(R.string.permission_battery_body),
            required = false,
            granted = state.battery,
        ) {
            if (!state.battery) {
                SecondaryButton(stringResource(R.string.permission_battery_open), onClick = {
                    context.startSafely(Permissions.batterySettings())
                })
            }
        }
        SectionCard {
            Text(stringResource(R.string.permission_instagram_title), style = MaterialTheme.typography.titleMedium)
            val instagram = state.instagram
            Note(
                if (instagram != null) {
                    stringResource(R.string.permission_instagram_installed, instagram.versionName)
                } else {
                    stringResource(R.string.permission_instagram_missing)
                },
            )
        }
    }

    if (showDisclosure) {
        AlertDialog(
            onDismissRequest = { showDisclosure = false },
            title = { Text(stringResource(R.string.permission_disclosure_title)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text(stringResource(R.string.permission_disclosure_body))
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    showDisclosure = false
                    container.settings.update { it.copy(disclosureAccepted = true) }
                    context.startSafely(Permissions.accessibilitySettings())
                }) { Text(stringResource(R.string.action_agree)) }
            },
            dismissButton = {
                TextButton(onClick = { showDisclosure = false }) { Text(stringResource(R.string.action_not_now)) }
            },
        )
    }
}

private fun notificationSettings(context: Context) =
    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)

@Composable
private fun PermissionCard(
    title: String,
    body: String,
    required: Boolean,
    granted: Boolean,
    actions: @Composable () -> Unit,
) {
    val colors = LocalStatusColors.current
    SectionCard {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(
                    stringResource(if (required) R.string.permission_required else R.string.permission_recommended),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                stringResource(if (granted) R.string.permission_on else R.string.permission_off),
                style = MaterialTheme.typography.labelLarge,
                color = if (granted) colors.good else if (required) colors.stop else colors.caution,
            )
        }
        Spacer(Modifier.height(Space.s))
        Note(body)
        Spacer(Modifier.height(Space.s))
        actions()
    }
}
