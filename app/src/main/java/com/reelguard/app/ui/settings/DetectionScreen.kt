package com.reelguard.app.ui.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.reelguard.app.BuildConfig
import com.reelguard.app.R
import com.reelguard.app.permissions.Permissions
import com.reelguard.app.tracking.ScreenSnapshot
import com.reelguard.app.ui.LocalContainer
import com.reelguard.app.ui.LocalMessages
import com.reelguard.app.ui.components.LabeledRow
import com.reelguard.app.ui.components.Note
import com.reelguard.app.ui.components.SecondaryButton
import com.reelguard.app.ui.components.SectionCard
import com.reelguard.app.ui.components.SwitchRow
import com.reelguard.app.ui.components.TopBar
import com.reelguard.app.ui.format.asTimeOfDay
import com.reelguard.app.ui.theme.Space
import com.reelguard.core.detection.Classification
import com.reelguard.core.detection.DetectionHealthMonitor
import com.reelguard.core.detection.Section
import com.reelguard.core.detection.UncertainReason
import com.reelguard.core.tracking.Screen

@Composable
fun DetectionScreen(onBack: () -> Unit) {
    val container = LocalContainer.current
    val context = LocalContext.current
    val messages = LocalMessages.current
    val settings by container.settings.state.collectAsStateWithLifecycle()
    val entries by container.detectionLog.entries.collectAsStateWithLifecycle()
    val captureEndsAt by container.detectionLog.captureEndsAt.collectAsStateWithLifecycle()
    val copied = stringResource(R.string.detection_copied)

    Column(Modifier.fillMaxSize()) {
        TopBar(stringResource(R.string.detection_title), onBack)
        LazyColumn(
            modifier = Modifier.padding(horizontal = Space.m),
            verticalArrangement = Arrangement.spacedBy(Space.s),
        ) {
            item {
                SectionCard {
                    LabeledRow(
                        stringResource(R.string.detection_health),
                        stringResource(
                            when (settings.detectionHealth) {
                                DetectionHealthMonitor.Health.OK -> R.string.detection_health_ok
                                DetectionHealthMonitor.Health.PLAYER_NOT_RECOGNIZED -> R.string.detection_health_player
                                DetectionHealthMonitor.Health.SCREEN_NOT_RECOGNIZED -> R.string.detection_health_screen
                            },
                        ),
                    )
                }
            }
            item { Note(stringResource(R.string.detection_intro)) }
            item {
                SwitchRow(
                    title = stringResource(R.string.detection_capture),
                    subtitle = stringResource(R.string.detection_capture_hint),
                    checked = captureEndsAt > container.clock.wallMillis(),
                    onCheckedChange = { on -> container.detectionLog.setCapture(on, container.clock.wallMillis()) },
                )
            }
            item {
                SecondaryButton(stringResource(R.string.detection_copy), enabled = entries.isNotEmpty(), onClick = {
                    val instagram = Permissions.instagram(context)
                    val header = "ReelGuard ${BuildConfig.VERSION_NAME}, Android ${Build.VERSION.RELEASE} " +
                        "(API ${Build.VERSION.SDK_INT}), ${Build.MANUFACTURER} ${Build.MODEL}, " +
                        "Instagram ${instagram?.versionName} (${instagram?.versionCode}), " +
                        "health ${settings.detectionHealth}"
                    val report = container.detectionLog.report(header, container.clock.zone())
                    context.getSystemService(ClipboardManager::class.java)
                        .setPrimaryClip(ClipData.newPlainText("ReelGuard detection report", report))
                    messages.show(copied)
                })
            }
            if (entries.isEmpty()) {
                item { Note(stringResource(R.string.detection_empty)) }
            }
            items(entries) { entry ->
                LabeledRow(entry.atMillis.asTimeOfDay(), describe(entry.snapshot))
            }
        }
    }
}

@Composable
private fun describe(snapshot: ScreenSnapshot): String = when (val classification = snapshot.classification) {
    is Classification.Reels -> stringResource(
        if (snapshot.screen == Screen.REELS_TAB) R.string.screen_reels_tab else R.string.screen_reels_viewer,
    )
    is Classification.NotReels -> stringResource(R.string.screen_not_reels, sectionName(classification.section))
    is Classification.Uncertain -> stringResource(
        if (classification.reason == UncertainReason.PLAYER_NOT_RECOGNIZED) R.string.screen_uncertain_player
        else R.string.screen_uncertain,
    )
    null -> stringResource(R.string.screen_uncertain)
}

@Composable
private fun sectionName(section: Section): String = stringResource(
    when (section) {
        Section.HOME -> R.string.section_home
        Section.SEARCH -> R.string.section_search
        Section.DIRECT -> R.string.section_direct
        Section.PROFILE -> R.string.section_profile
        Section.STORIES -> R.string.section_stories
        Section.CREATE -> R.string.section_create
        Section.OTHER -> R.string.section_other
    },
)
