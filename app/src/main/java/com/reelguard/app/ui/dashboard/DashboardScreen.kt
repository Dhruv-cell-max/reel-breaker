package com.reelguard.app.ui.dashboard

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.reelguard.app.R
import com.reelguard.app.ui.LocalContainer
import com.reelguard.app.ui.Routes
import com.reelguard.app.ui.components.IconBadge
import com.reelguard.app.ui.components.Note
import com.reelguard.app.ui.components.PrimaryButton
import com.reelguard.app.ui.components.QuietButton
import com.reelguard.app.ui.components.SectionCard
import com.reelguard.app.ui.components.StatTile
import com.reelguard.app.ui.components.TopBar
import com.reelguard.app.ui.components.UsageRing
import com.reelguard.app.ui.format.asDay
import com.reelguard.app.ui.format.asDuration
import com.reelguard.app.ui.format.asMinutes
import com.reelguard.app.ui.theme.LocalStatusColors
import com.reelguard.app.ui.theme.Space
import com.reelguard.core.tracking.CycleState
import com.reelguard.core.tracking.RestrictionScope
import com.reelguard.core.tracking.WarningPolicy
import java.time.Instant
import kotlinx.coroutines.delay

@Composable
fun DashboardScreen(go: (String) -> Unit, openTab: (String) -> Unit) {
    val container = LocalContainer.current
    val settings by container.settings.state.collectAsStateWithLifecycle()
    val today by container.repository.today.collectAsStateWithLifecycle()
    val online by container.connectivity.online.collectAsStateWithLifecycle()
    val storageFailing by container.repository.storageFailing.collectAsStateWithLifecycle()
    val protection = rememberProtectionState()

    var now by remember { mutableLongStateOf(container.clock.wallMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            container.repository.refresh() // apply the midnight reset while visible
            now = container.clock.wallMillis()
            delay(1_000)
        }
    }

    val cycle = today ?: return
    val zone = container.clock.zone()
    val resetIn = Instant.ofEpochMilli(now).atZone(zone).toLocalDate().plusDays(1)
        .atStartOfDay(zone).toInstant().toEpochMilli() - now

    Column(Modifier.fillMaxSize()) {
        TopBar(stringResource(R.string.app_name), actions = { if (!online) OfflineBadge() })
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(horizontal = Space.m),
            verticalArrangement = Arrangement.spacedBy(Space.m),
        ) {
            ProtectionCard(protection, go)
            UsageSummary(cycle)
            Row(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                StatTile(
                    stringResource(R.string.dashboard_remaining),
                    cycle.remainingMillis.asDuration(),
                    Modifier.weight(1f),
                )
                StatTile(
                    stringResource(R.string.dashboard_allowance),
                    settings.allowanceMinutes.asMinutes(),
                    Modifier.weight(1f),
                )
                StatTile(stringResource(R.string.dashboard_percent), "${cycle.percentUsed}%", Modifier.weight(1f))
            }
            ReelsStatusCard(cycle, protection, settings.scope, resetIn)
            settings.scheduled?.let { scheduled ->
                SectionCard {
                    Note(
                        stringResource(
                            R.string.dashboard_scheduled,
                            scheduled.minutes.asMinutes(),
                            scheduled.effectiveOn.asDay(),
                        ),
                    )
                    TextButton(onClick = { container.allowances.cancelScheduled() }) {
                        Text(stringResource(R.string.dashboard_scheduled_cancel))
                    }
                }
            }
            if (storageFailing) {
                Note(stringResource(R.string.dashboard_storage_problem), color = MaterialTheme.colorScheme.error)
            }
            Column {
                PrimaryButton(stringResource(R.string.dashboard_change_limit), onClick = { go(Routes.ALLOWANCE) })
                QuietButton(
                    stringResource(R.string.dashboard_see_history),
                    onClick = { openTab(Routes.STATISTICS) },
                )
            }
            Spacer(Modifier.height(Space.s))
        }
    }
}

@Composable
fun OfflineBadge() {
    Row(Modifier.padding(end = Space.m), verticalAlignment = Alignment.CenterVertically) {
        Icon(
            painterResource(R.drawable.ic_cloud_off),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.width(Space.xs))
        Text(
            stringResource(R.string.offline_badge),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun ProtectionCard(state: ProtectionState, go: (String) -> Unit) {
    val colors = LocalStatusColors.current
    val (title, body) = when (state) {
        ProtectionState.ACTIVE -> R.string.status_active_title to R.string.status_active_body
        ProtectionState.CHECKING -> R.string.status_checking_title to R.string.status_checking_body
        ProtectionState.OFF -> R.string.status_off_title to R.string.status_off_body
        ProtectionState.STOPPED -> R.string.status_stopped_title to R.string.status_stopped_body
        ProtectionState.NO_INSTAGRAM -> R.string.status_no_instagram_title to R.string.status_no_instagram_body
        ProtectionState.PLAYER_UNKNOWN -> R.string.status_player_unknown_title to R.string.status_player_unknown_body
        ProtectionState.SCREEN_UNKNOWN -> R.string.status_screen_unknown_title to R.string.status_screen_unknown_body
    }
    val color = when (state) {
        ProtectionState.ACTIVE -> colors.good
        ProtectionState.OFF, ProtectionState.STOPPED -> colors.stop
        else -> colors.caution
    }
    val action: Pair<Int, String>? = when (state) {
        ProtectionState.OFF -> R.string.status_fix to Routes.PERMISSIONS
        ProtectionState.STOPPED -> R.string.status_check to Routes.PERMISSIONS
        ProtectionState.PLAYER_UNKNOWN, ProtectionState.SCREEN_UNKNOWN -> R.string.status_check to Routes.DETECTION
        else -> null
    }
    SectionCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(R.drawable.ic_shield, color)
            Column(Modifier.weight(1f).padding(horizontal = Space.m)) {
                Text(stringResource(title), style = MaterialTheme.typography.titleMedium)
                Note(stringResource(body))
            }
            if (action != null) {
                TextButton(onClick = { go(action.second) }) { Text(stringResource(action.first)) }
            }
        }
    }
}

@Composable
private fun UsageSummary(cycle: CycleState) {
    val colors = LocalStatusColors.current
    val policy = WarningPolicy()
    val color = when {
        cycle.isExhausted -> colors.stop
        cycle.percentUsed >= policy.firstPercent -> colors.caution
        else -> MaterialTheme.colorScheme.primary
    }
    val description = stringResource(R.string.dashboard_percent_used, cycle.percentUsed)
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        UsageRing(
            fraction = if (cycle.allowanceMillis > 0) cycle.usedMillis.toFloat() / cycle.allowanceMillis else 1f,
            color = color,
            modifier = Modifier.width(236.dp),
            description = description,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Note(stringResource(R.string.dashboard_used_today))
                Text(cycle.usedMillis.asDuration(), style = MaterialTheme.typography.displayMedium)
                Note(stringResource(R.string.dashboard_of_allowance, cycle.allowanceMillis.asDuration()))
            }
        }
    }
}

@Composable
private fun ReelsStatusCard(cycle: CycleState, protection: ProtectionState, scope: RestrictionScope, resetIn: Long) {
    val enforced = protection == ProtectionState.ACTIVE || protection == ProtectionState.CHECKING
    SectionCard {
        when {
            !enforced -> Note(stringResource(R.string.dashboard_not_enforced), color = LocalStatusColors.current.stop)
            !cycle.isExhausted -> {
                Text(stringResource(R.string.dashboard_reels_open_title), style = MaterialTheme.typography.titleMedium)
                Note(stringResource(R.string.dashboard_reels_open_body, cycle.remainingMillis.asDuration()))
            }
            scope == RestrictionScope.WHOLE_INSTAGRAM -> {
                Text(
                    stringResource(R.string.dashboard_instagram_paused_title),
                    style = MaterialTheme.typography.titleMedium,
                )
                Note(stringResource(R.string.dashboard_instagram_paused_body, resetIn.asDuration()))
            }
            else -> {
                Text(
                    stringResource(R.string.dashboard_reels_paused_title),
                    style = MaterialTheme.typography.titleMedium,
                )
                Note(stringResource(R.string.dashboard_reels_paused_body, resetIn.asDuration()))
            }
        }
    }
}
