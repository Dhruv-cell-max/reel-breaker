package com.reelguard.app.ui

import android.graphics.Color as AndroidColor
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.LocalActivity
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.reelguard.app.AppContainer
import com.reelguard.app.LoadState
import com.reelguard.app.R
import com.reelguard.app.ui.components.Body
import com.reelguard.app.ui.components.Heading
import com.reelguard.app.ui.components.PrimaryButton
import com.reelguard.app.ui.components.UsageRing
import com.reelguard.app.ui.onboarding.FirstRun
import com.reelguard.app.ui.theme.ReelGuardTheme
import com.reelguard.app.ui.theme.Space
import com.reelguard.app.ui.theme.isDark
import kotlinx.coroutines.delay

val LocalContainer = staticCompositionLocalOf<AppContainer> { error("No AppContainer provided") }

@Composable
fun ReelGuardRoot(container: AppContainer, showIntro: Boolean = true) {
    val settings by container.settings.state.collectAsStateWithLifecycle()
    val load by container.loadState.collectAsStateWithLifecycle()
    val dark = settings.theme.isDark(isSystemInDarkTheme())

    ReelGuardTheme(dark = dark) {
        SystemBars(dark)
        CompositionLocalProvider(LocalContainer provides container) {
            Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                var introDone by rememberSaveable { mutableStateOf(!showIntro) }
                val stage = when {
                    !introDone -> Stage.INTRO
                    load == LoadState.LOADING -> Stage.LOADING
                    load == LoadState.FAILED -> Stage.FAILED
                    !settings.setupComplete -> Stage.FIRST_RUN
                    else -> Stage.MAIN
                }
                AnimatedContent(
                    targetState = stage,
                    transitionSpec = { fadeIn(tween(250)) togetherWith fadeOut(tween(150)) },
                    label = "stage",
                ) { current ->
                    when (current) {
                        Stage.INTRO -> Intro(onFinished = { introDone = true })
                        Stage.LOADING -> Unit
                        Stage.FAILED -> LoadFailed(onRetry = container::load)
                        Stage.FIRST_RUN -> FirstRun()
                        Stage.MAIN -> MainNavigation()
                    }
                }
            }
        }
    }
}

private enum class Stage { INTRO, LOADING, FAILED, FIRST_RUN, MAIN }

@Composable
private fun SystemBars(dark: Boolean) {
    val activity = LocalActivity.current as? ComponentActivity ?: return
    LaunchedEffect(dark) {
        val style = if (dark) {
            SystemBarStyle.dark(AndroidColor.TRANSPARENT)
        } else {
            SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
        }
        activity.enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
    }
}

/** A short animated introduction; tap to skip. */
@Composable
private fun Intro(onFinished: () -> Unit) {
    val ring = remember { Animatable(0f) }
    val name = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        ring.animateTo(0.8f, tween(700, easing = FastOutSlowInEasing))
        name.animateTo(1f, tween(300))
        delay(350)
        onFinished()
    }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .clickable(remember { MutableInteractionSource() }, indication = null, onClick = onFinished),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        UsageRing(
            fraction = ring.value,
            color = MaterialTheme.colorScheme.primary,
            strokeWidth = 10.dp,
            modifier = Modifier.width(120.dp),
        ) {}
        Spacer(Modifier.height(Space.l))
        Text(
            stringResource(R.string.app_name),
            style = MaterialTheme.typography.headlineMedium,
            modifier = Modifier.alpha(name.value),
        )
        Text(
            stringResource(R.string.tagline),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.alpha(name.value),
        )
    }
}

@Composable
private fun LoadFailed(onRetry: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(Space.l),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Heading(stringResource(R.string.load_failed_title), textAlign = TextAlign.Center)
        Spacer(Modifier.height(Space.s))
        Body(stringResource(R.string.load_failed_body), textAlign = TextAlign.Center)
        Spacer(Modifier.height(Space.l))
        PrimaryButton(stringResource(R.string.action_retry), onRetry)
    }
}
