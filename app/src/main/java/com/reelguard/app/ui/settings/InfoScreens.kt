package com.reelguard.app.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.reelguard.app.BuildConfig
import com.reelguard.app.R
import com.reelguard.app.overlay.FinalWarningPanel
import com.reelguard.app.overlay.FirstWarningCard
import com.reelguard.app.overlay.RestrictionButtons
import com.reelguard.app.overlay.RestrictionScreen
import com.reelguard.app.tracking.RestrictionModel
import com.reelguard.app.tracking.WarningModel
import com.reelguard.app.ui.LocalContainer
import com.reelguard.app.ui.components.Body
import com.reelguard.app.ui.components.Note
import com.reelguard.app.ui.components.QuietButton
import com.reelguard.app.ui.components.SectionCard
import com.reelguard.app.ui.components.TopBar
import com.reelguard.app.ui.theme.Space
import com.reelguard.core.allowance.AllowanceRules
import com.reelguard.core.tracking.RestrictionScope
import com.reelguard.core.tracking.WarningLevel
import com.reelguard.core.tracking.WarningPolicy

@Composable
private fun InfoPage(title: Int, onBack: () -> Unit, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        TopBar(stringResource(title), onBack)
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(Space.m),
            verticalArrangement = Arrangement.spacedBy(Space.m),
        ) {
            content()
        }
    }
}

@Composable
private fun TextCard(title: Int, body: Int) {
    SectionCard {
        Text(stringResource(title), style = MaterialTheme.typography.titleMedium)
        Body(stringResource(body), Modifier.padding(top = Space.xs))
    }
}

@Composable
fun PrivacyScreen(onBack: () -> Unit) {
    InfoPage(R.string.privacy_title, onBack) {
        TextCard(R.string.privacy_reads_title, R.string.privacy_reads_body)
        TextCard(R.string.privacy_stores_title, R.string.privacy_stores_body)
        TextCard(R.string.privacy_sends_title, R.string.privacy_sends_body)
        TextCard(R.string.privacy_never_title, R.string.privacy_never_body)
    }
}

@Composable
fun AboutScreen(onBack: () -> Unit) {
    InfoPage(R.string.about_title, onBack) {
        Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineMedium)
        Note(stringResource(R.string.about_version, BuildConfig.VERSION_NAME))
        Body(stringResource(R.string.about_philosophy))
        TextCard(R.string.about_limits_title, R.string.about_limits_body)
    }
}

/** The real warning and limit screens, filled in with the user's allowance. */
@Composable
fun PreviewScreen(kind: String, onClose: () -> Unit) {
    val container = LocalContainer.current
    val settings by container.settings.state.collectAsStateWithLifecycle()
    val allowance = AllowanceRules.millis(settings.allowanceMinutes)
    val policy = WarningPolicy()
    fun warning(level: WarningLevel): WarningModel {
        val used = policy.thresholdMillis(level, allowance)
        return WarningModel(level, used, allowance - used)
    }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        when (kind) {
            "first" -> Box(Modifier.fillMaxSize()) {
                FirstWarningCard(warning(WarningLevel.FIRST), onDismiss = onClose)
                Column(Modifier.align(Alignment.BottomCenter).padding(Space.l)) {
                    Note(stringResource(R.string.warning_preview_label))
                    QuietButton(stringResource(R.string.action_done), onClose)
                }
            }
            "final" -> FinalWarningPanel(warning(WarningLevel.FINAL), onContinue = onClose, onLeave = onClose)
            else -> RestrictionScreen(
                model = RestrictionModel(
                    usedMillis = allowance,
                    allowanceMillis = allowance,
                    resetInMillis = 5 * 60 * 60_000L,
                    wholeInstagram = settings.scope == RestrictionScope.WHOLE_INSTAGRAM,
                    exitFailed = false,
                ),
                buttons = RestrictionButtons(onClose, onClose, onClose, onClose),
            )
        }
    }
}
