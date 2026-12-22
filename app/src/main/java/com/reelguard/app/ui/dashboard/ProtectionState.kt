package com.reelguard.app.ui.dashboard

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.reelguard.app.ui.LocalContainer
import com.reelguard.app.ui.permissions.rememberPermissionState
import com.reelguard.core.detection.DetectionHealthMonitor
import kotlinx.coroutines.delay

/** What can honestly be said about protection right now. */
enum class ProtectionState { ACTIVE, CHECKING, OFF, STOPPED, NO_INSTAGRAM, PLAYER_UNKNOWN, SCREEN_UNKNOWN }

private const val CONNECT_GRACE_MILLIS = 4_000L

@Composable
fun rememberProtectionState(): ProtectionState {
    val container = LocalContainer.current
    val permissions = rememberPermissionState()
    val connected by container.serviceConnected.collectAsStateWithLifecycle()
    val settings by container.settings.state.collectAsStateWithLifecycle()

    var graceOver by remember { mutableStateOf(false) }
    LaunchedEffect(connected) {
        graceOver = false
        if (!connected) {
            delay(CONNECT_GRACE_MILLIS)
            graceOver = true
        }
    }

    return when {
        !permissions.accessibility -> ProtectionState.OFF
        !connected -> if (graceOver) ProtectionState.STOPPED else ProtectionState.CHECKING
        permissions.instagram == null -> ProtectionState.NO_INSTAGRAM
        settings.detectionHealth == DetectionHealthMonitor.Health.PLAYER_NOT_RECOGNIZED ->
            ProtectionState.PLAYER_UNKNOWN
        settings.detectionHealth == DetectionHealthMonitor.Health.SCREEN_NOT_RECOGNIZED ->
            ProtectionState.SCREEN_UNKNOWN
        else -> ProtectionState.ACTIVE
    }
}
