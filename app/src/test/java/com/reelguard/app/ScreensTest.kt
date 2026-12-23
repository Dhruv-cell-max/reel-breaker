package com.reelguard.app

import android.Manifest
import android.app.Application
import android.app.NotificationManager
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import com.reelguard.app.overlay.RestrictionButtons
import com.reelguard.app.overlay.RestrictionScreen
import com.reelguard.app.security.PinCheck
import com.reelguard.app.tracking.RestrictionModel
import com.reelguard.app.tracking.WarningModel
import com.reelguard.app.ui.LocalContainer
import com.reelguard.app.ui.ReelGuardRoot
import com.reelguard.app.ui.protect.ChangePinScreen
import com.reelguard.app.ui.settings.DetectionScreen
import com.reelguard.app.ui.settings.HistoryScreen
import com.reelguard.app.ui.theme.ReelGuardTheme
import com.reelguard.core.tracking.Screen
import com.reelguard.core.tracking.WarningLevel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** The real screens, clicked and typed into. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h1600dp")
class ScreensTest {
    @get:Rule
    val compose = createComposeRule()

    private var install: TestInstall? = null

    @After
    fun tearDown() {
        install?.close()
    }

    private fun newInstall(setup: Boolean = true, minutes: Int = 10): TestInstall {
        val created = TestInstall()
        if (setup) created.completeSetup(minutes = minutes, pin = "2468")
        install = created
        return created
    }

    private fun text(id: Int, vararg args: Any): String = testContext().getString(id, *args)

    private fun show(install: TestInstall, content: @Composable () -> Unit) {
        compose.setContent {
            CompositionLocalProvider(LocalContainer provides install.container) {
                ReelGuardTheme { content() }
            }
        }
    }

    private fun exists(value: String) = compose.onAllNodes(androidx.compose.ui.test.hasText(value))
        .fetchSemanticsNodes().isNotEmpty()

    private fun await(condition: () -> Boolean) = pumpUntil {
        compose.waitForIdle()
        condition()
    }

    private fun awaitText(value: String) = await { exists(value) }

    private fun click(id: Int) = compose.onNodeWithText(text(id)).performClick()

    private fun type(id: Int, value: String) = compose.onNodeWithText(text(id)).performTextInput(value)

    @Test
    fun guidedSetupProtectsTheLimit() {
        val app = newInstall(setup = false)
        compose.setContent { ReelGuardRoot(app.container, showIntro = false) }

        awaitText(text(R.string.onboarding_welcome_title))
        repeat(3) { click(R.string.action_continue) }
        click(R.string.onboarding_permissions_continue)

        awaitText(text(R.string.setup_allowance_title))
        click(R.string.action_continue)
        compose.onNodeWithText(text(R.string.setup_allowance_error)).assertExists()
        type(R.string.setup_allowance_hint, "15")
        click(R.string.action_continue)

        awaitText(text(R.string.setup_pin_title))
        type(R.string.pin_label, "2468")
        type(R.string.pin_confirm_label, "2469")
        click(R.string.action_continue)
        compose.onNodeWithText(text(R.string.pin_mismatch)).assertExists()
        compose.onNodeWithText(text(R.string.pin_confirm_label)).performTextReplacement("2468")
        click(R.string.action_continue)

        awaitText(text(R.string.setup_checkpoint_title))
        type(R.string.checkpoint_ambition_label, "Sleep before midnight")
        click(R.string.action_continue)

        awaitText(text(R.string.setup_review_title))
        click(R.string.setup_review_start)
        await { app.container.settings.current.setupComplete }
        awaitText(text(R.string.dashboard_used_today))

        val settings = app.container.settings.current
        assertEquals(15, settings.allowanceMinutes)
        assertEquals("Sleep before midnight", settings.ambition)
        assertEquals(PinCheck.Ok, onMain { app.container.pins.verify("2468") })
    }

    @Test
    fun changingThePinNeedsTheCurrentOne() {
        val app = newInstall()
        var closed = false
        show(app) { ChangePinScreen(onBack = { closed = true }) }

        type(R.string.pin_current_label, "1111")
        click(R.string.action_continue)
        awaitText(text(R.string.pin_wrong))

        type(R.string.pin_current_label, "2468")
        click(R.string.action_continue)
        awaitText(text(R.string.pin_new_label))

        type(R.string.pin_new_label, "13579")
        type(R.string.pin_confirm_label, "13570")
        click(R.string.action_save)
        awaitText(text(R.string.pin_mismatch))
        compose.onNodeWithText(text(R.string.pin_confirm_label)).performTextReplacement("13579")
        click(R.string.action_save)
        await { closed }

        assertTrue(onMain { app.container.pins.verify("2468") } is PinCheck.Wrong)
        assertEquals(PinCheck.Ok, onMain { app.container.pins.verify("13579") })
    }

    @Test
    fun deletingHistoryAsksFirstAndKeepsTheLimit() {
        val app = newInstall()
        val tracker = Tracker(app)
        tracker.watch(Screen.REELS_TAB, 20)
        app.clock.advance(24 * 60 * 60_000L)
        tracker.watch(Screen.REELS_TAB, 30)
        app.flush()
        fun history() = onMain { app.container.repository.history() }
        assertEquals(2, history().days.size)

        show(app) { HistoryScreen(onBack = {}) }
        awaitText(text(R.string.history_delete))
        click(R.string.history_delete)
        compose.onNodeWithText(text(R.string.history_delete_title)).assertIsDisplayed()
        click(R.string.action_cancel)
        assertEquals(2, history().days.size)

        click(R.string.history_delete)
        click(R.string.action_delete)
        await { history().days.size == 1 }

        val after = history()
        assertTrue(after.sessions.isEmpty())
        assertTrue(after.changes.isEmpty())
        assertEquals("today still counts", 30_000L, after.days.single().usedMillis)
        assertEquals(10, app.container.settings.current.allowanceMinutes)
        assertEquals(PinCheck.Ok, onMain { app.container.pins.verify("2468") })
    }

    @Test
    fun saysProtectionIsOffWhenAccessibilityWasNotGranted() {
        val app = newInstall()
        compose.setContent { ReelGuardRoot(app.container, showIntro = false) }

        awaitText(text(R.string.status_off_title))
        compose.onNodeWithText(text(R.string.dashboard_not_enforced)).assertExists()
    }

    @Test
    fun saysProtectionStoppedWhenAndroidKilledTheService() {
        val app = newInstall()
        val context = testContext()
        Settings.Secure.putString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
            "${context.packageName}/com.reelguard.app.service.ReelGuardAccessibilityService",
        )
        compose.setContent { ReelGuardRoot(app.container, showIntro = false) }

        awaitText(text(R.string.status_checking_title))
        compose.mainClock.advanceTimeBy(6_000)
        awaitText(text(R.string.status_stopped_title))
    }

    @Test
    fun unreadableDataIsReportedAndNeverReset() {
        // A protobuf field that claims to be far longer than the file.
        val broken = byteArrayOf(0x0A, -1, -1, -1, -1, 0x07)
        val app = TestInstall(beforeFirstStart = { it.writeBytes(broken) })
        install = app
        assertEquals(LoadState.FAILED, app.container.loadState.value)
        compose.setContent { ReelGuardRoot(app.container, showIntro = false) }

        awaitText(text(R.string.load_failed_title))
        assertTrue(app.settingsFile.readBytes().contentEquals(broken))

        app.settingsFile.delete()
        click(R.string.action_retry)
        await { app.container.loadState.value == LoadState.READY }
    }

    @Test
    fun refusedNotificationsDoNotBreakWarnings() {
        val app = newInstall()
        val context = testContext()
        val system = context.getSystemService(NotificationManager::class.java)
        val model = WarningModel(WarningLevel.FIRST, usedMillis = 48_000, remainingMillis = 12_000)
        app.container.notifier.createChannels()

        app.container.notifier.warning(model)
        assertTrue(shadowOf(system).allNotifications.isEmpty())

        shadowOf(context as Application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        app.container.notifier.warning(model)
        assertEquals(1, shadowOf(system).allNotifications.size)
    }

    @Test
    fun detectionCheckCanRecordEveryElementName() {
        val app = newInstall()
        show(app) { DetectionScreen(onBack = {}) }

        click(R.string.detection_capture)
        await { app.container.detectionLog.captureEndsAt.value > app.clock.wallMillis() }
        click(R.string.detection_capture)
        await { app.container.detectionLog.captureEndsAt.value == 0L }
    }

    @Test
    fun theLimitScreenOffersAWayOut() {
        val app = newInstall()
        var continued = false
        var left = false
        show(app) {
            RestrictionScreen(
                model = RestrictionModel(
                    usedMillis = 600_000,
                    allowanceMillis = 600_000,
                    resetInMillis = 3_600_000,
                    wholeInstagram = false,
                    exitFailed = false,
                ),
                buttons = RestrictionButtons(
                    onContinue = { continued = true },
                    onHomeFeed = {},
                    onLeave = { left = true },
                    onOpenApp = {},
                ),
            )
        }

        compose.onNodeWithText(text(R.string.restriction_title)).assertIsDisplayed()
        click(R.string.restriction_continue)
        click(R.string.restriction_leave)
        assertTrue(continued)
        assertTrue(left)
    }
}
