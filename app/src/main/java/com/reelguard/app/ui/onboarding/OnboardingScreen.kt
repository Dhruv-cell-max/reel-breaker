package com.reelguard.app.ui.onboarding

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.reelguard.app.R
import com.reelguard.app.ui.components.Body
import com.reelguard.app.ui.components.BulletPoint
import com.reelguard.app.ui.components.Heading
import com.reelguard.app.ui.components.IconBadge
import com.reelguard.app.ui.components.PrimaryButton
import com.reelguard.app.ui.components.QuietButton
import com.reelguard.app.ui.components.UsageRing
import com.reelguard.app.ui.permissions.PermissionCards
import com.reelguard.app.ui.setup.SetupScreen
import com.reelguard.app.ui.theme.Space

/** Onboarding, then guided setup. */
@Composable
fun FirstRun() {
    var inSetup by rememberSaveable { mutableStateOf(false) }
    if (inSetup) {
        SetupScreen(onExit = { inSetup = false })
    } else {
        Onboarding(onDone = { inSetup = true })
    }
}

private const val PAGES = 4

@Composable
private fun Onboarding(onDone: () -> Unit) {
    var page by rememberSaveable { mutableIntStateOf(0) }
    BackHandler(enabled = page > 0) { page-- }

    Column(Modifier.fillMaxSize().safeDrawingPadding().imePadding().padding(horizontal = Space.l)) {
        AnimatedContent(
            targetState = page,
            transitionSpec = { fadeIn(tween(250)) togetherWith fadeOut(tween(120)) },
            modifier = Modifier.weight(1f),
            label = "onboarding",
        ) { current ->
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = Space.xxl)) {
                when (current) {
                    0 -> Welcome()
                    1 -> Tracking()
                    2 -> Privacy()
                    else -> PermissionsPage()
                }
                Spacer(Modifier.height(Space.l))
            }
        }
        Dots(page)
        Spacer(Modifier.height(Space.m))
        PrimaryButton(
            text = stringResource(
                if (page == PAGES - 1) R.string.onboarding_permissions_continue else R.string.action_continue,
            ),
            onClick = { if (page == PAGES - 1) onDone() else page++ },
        )
        if (page > 0) {
            QuietButton(stringResource(R.string.action_back), onClick = { page-- })
        }
        Spacer(Modifier.height(Space.s))
    }
}

@Composable
private fun ColumnScope.Welcome() {
    UsageRing(
        fraction = 0.8f,
        color = MaterialTheme.colorScheme.primary,
        strokeWidth = 12.dp,
        modifier = Modifier.width(128.dp).align(Alignment.CenterHorizontally),
    ) {}
    Spacer(Modifier.height(Space.xl))
    Heading(stringResource(R.string.onboarding_welcome_title))
    Spacer(Modifier.height(Space.m))
    Body(stringResource(R.string.onboarding_welcome_body))
}

@Composable
private fun Tracking() {
    IconBadge(R.drawable.ic_today, MaterialTheme.colorScheme.primary)
    Spacer(Modifier.height(Space.l))
    Heading(stringResource(R.string.onboarding_tracking_title))
    Spacer(Modifier.height(Space.m))
    Body(stringResource(R.string.onboarding_tracking_body))
    Spacer(Modifier.height(Space.l))
    BulletPoint(stringResource(R.string.onboarding_tracking_point_warn))
    BulletPoint(stringResource(R.string.onboarding_tracking_point_block))
    BulletPoint(stringResource(R.string.onboarding_tracking_point_offline))
}

@Composable
private fun Privacy() {
    IconBadge(R.drawable.ic_shield, MaterialTheme.colorScheme.primary)
    Spacer(Modifier.height(Space.l))
    Heading(stringResource(R.string.onboarding_privacy_title))
    Spacer(Modifier.height(Space.m))
    Body(stringResource(R.string.onboarding_privacy_body))
    Spacer(Modifier.height(Space.l))
    BulletPoint(stringResource(R.string.onboarding_privacy_point_reads))
    BulletPoint(stringResource(R.string.onboarding_privacy_point_stores))
    BulletPoint(stringResource(R.string.onboarding_privacy_point_sends))
}

@Composable
private fun PermissionsPage() {
    Heading(stringResource(R.string.onboarding_permissions_title))
    Spacer(Modifier.height(Space.m))
    Body(stringResource(R.string.onboarding_permissions_body))
    Spacer(Modifier.height(Space.l))
    PermissionCards()
}

@Composable
private fun Dots(current: Int) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
        repeat(PAGES) { index ->
            Box(
                Modifier
                    .padding(horizontal = 4.dp)
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(
                        if (index == current) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.outlineVariant,
                    ),
            )
        }
    }
}
