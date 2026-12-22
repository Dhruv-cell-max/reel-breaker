package com.reelguard.app.overlay

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.reelguard.app.R
import com.reelguard.app.tracking.RestrictionModel
import com.reelguard.app.tracking.WarningModel
import com.reelguard.app.ui.components.Body
import com.reelguard.app.ui.components.Heading
import com.reelguard.app.ui.components.Note
import com.reelguard.app.ui.components.PrimaryButton
import com.reelguard.app.ui.components.QuietButton
import com.reelguard.app.ui.components.SecondaryButton
import com.reelguard.app.ui.components.StatTile
import com.reelguard.app.ui.components.UsageRing
import com.reelguard.app.ui.format.asDuration
import com.reelguard.app.ui.theme.LocalStatusColors
import com.reelguard.app.ui.theme.Space

/** The 80% note: a small card that leaves Instagram usable. */
@Composable
fun FirstWarningCard(model: WarningModel, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    val title = stringResource(R.string.warning_first_title)
    Surface(
        modifier = modifier.fillMaxWidth().padding(Space.m).semantics { paneTitle = title },
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shadowElevation = 8.dp,
    ) {
        Column(Modifier.padding(start = Space.m, end = Space.s, top = Space.m, bottom = Space.xs)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.width(48.dp)) {
                    UsageRing(
                        fraction = fraction(model),
                        color = LocalStatusColors.current.caution,
                        strokeWidth = 5.dp,
                    ) {}
                }
                Column(Modifier.padding(start = Space.m)) {
                    Text(title, style = MaterialTheme.typography.titleMedium)
                    Note(
                        stringResource(
                            R.string.warning_first_body,
                            model.usedMillis.asDuration(),
                            model.remainingMillis.asDuration(),
                        ),
                    )
                }
            }
            TextButton(onClick = onDismiss, modifier = Modifier.align(Alignment.End)) {
                Text(stringResource(R.string.action_got_it))
            }
        }
    }
}

/** The 95% note: clearer, asks for a decision, and still respects it. */
@Composable
fun FinalWarningPanel(model: WarningModel, onContinue: () -> Unit, onLeave: () -> Unit) {
    val title = stringResource(R.string.warning_final_title)
    Box(
        modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.6f)).safeDrawingPadding(),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            modifier = Modifier.padding(Space.l).widthIn(max = 420.dp).semantics { paneTitle = title },
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
        ) {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()).padding(Space.l),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                UsageRing(
                    fraction = fraction(model),
                    color = LocalStatusColors.current.stop,
                    strokeWidth = 10.dp,
                    modifier = Modifier.width(132.dp),
                ) {
                    Text(model.remainingMillis.asDuration(), style = MaterialTheme.typography.titleLarge)
                }
                Spacer(Modifier.height(Space.m))
                Heading(title, textAlign = TextAlign.Center)
                Spacer(Modifier.height(Space.s))
                Body(
                    stringResource(R.string.warning_final_body, model.remainingMillis.asDuration()),
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(Space.l))
                PrimaryButton(stringResource(R.string.warning_leave), onLeave)
                Spacer(Modifier.height(Space.s))
                SecondaryButton(stringResource(R.string.warning_final_continue), onContinue)
            }
        }
    }
}

data class RestrictionButtons(
    val onContinue: () -> Unit,
    val onHomeFeed: () -> Unit,
    val onLeave: () -> Unit,
    val onOpenApp: () -> Unit,
)

/** Shown over Reels (or all of Instagram, if chosen) once the allowance is used. */
@Composable
fun RestrictionScreen(model: RestrictionModel, buttons: RestrictionButtons) {
    val title = stringResource(
        if (model.wholeInstagram) R.string.restriction_title_whole else R.string.restriction_title,
    )
    Surface(
        modifier = Modifier.fillMaxSize().semantics { paneTitle = title },
        color = MaterialTheme.colorScheme.background,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .verticalScroll(rememberScrollState())
                .padding(Space.l),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            UsageRing(
                fraction = 1f,
                color = LocalStatusColors.current.stop,
                strokeWidth = 12.dp,
                modifier = Modifier.width(180.dp),
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(model.usedMillis.asDuration(), style = MaterialTheme.typography.headlineMedium)
                    Note(stringResource(R.string.dashboard_of_allowance, model.allowanceMillis.asDuration()))
                }
            }
            Spacer(Modifier.height(Space.l))
            Heading(title, textAlign = TextAlign.Center)
            Spacer(Modifier.height(Space.s))
            Body(
                stringResource(
                    if (model.wholeInstagram) R.string.restriction_body_whole else R.string.restriction_body,
                ),
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(Space.l))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                StatTile(
                    stringResource(R.string.restriction_used),
                    model.usedMillis.asDuration(),
                    Modifier.weight(1f),
                )
                StatTile(
                    stringResource(R.string.restriction_allowance),
                    model.allowanceMillis.asDuration(),
                    Modifier.weight(1f),
                )
            }
            Spacer(Modifier.height(Space.m))
            Note(stringResource(R.string.restriction_resets, model.resetInMillis.asDuration()))
            Spacer(Modifier.height(Space.l))
            if (model.exitFailed) {
                Note(
                    stringResource(R.string.restriction_exit_failed),
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(bottom = Space.m),
                )
            }
            when {
                model.wholeInstagram -> PrimaryButton(stringResource(R.string.restriction_leave), buttons.onLeave)
                else -> {
                    if (model.exitFailed) {
                        Button(onClick = buttons.onHomeFeed, modifier = Modifier.fillMaxWidth()) {
                            Text(stringResource(R.string.restriction_go_feed))
                        }
                    } else {
                        PrimaryButton(stringResource(R.string.restriction_continue), buttons.onContinue)
                    }
                    Spacer(Modifier.height(Space.s))
                    SecondaryButton(stringResource(R.string.restriction_leave), buttons.onLeave)
                }
            }
            QuietButton(stringResource(R.string.restriction_open_app), buttons.onOpenApp)
        }
    }
}

private fun fraction(model: WarningModel): Float {
    val total = model.usedMillis + model.remainingMillis
    return if (total <= 0) 1f else model.usedMillis.toFloat() / total
}
