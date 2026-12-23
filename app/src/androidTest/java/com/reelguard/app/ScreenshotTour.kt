package com.reelguard.app

import android.app.UiAutomation
import android.os.SystemClock
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.BySelector
import androidx.test.uiautomator.Configurator
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import com.reelguard.app.ui.format.asDay
import com.reelguard.core.stats.AttemptOutcome
import com.reelguard.core.stats.ChangeType
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Walks through the app on a real Android system and captures each screen. It doubles as a smoke
 * test that every screen opens. Runs only with the instrumentation argument `screenshots=true`, on a
 * fresh install.
 */
@RunWith(AndroidJUnit4::class)
class ScreenshotTour {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val app = ApplicationProvider.getApplicationContext<ReelGuardApp>()
    private val device: UiDevice

    init {
        Configurator.getInstance().uiAutomationFlags = UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES
        Configurator.getInstance().waitForIdleTimeout = 2_000
        device = UiDevice.getInstance(instrumentation)
    }

    @Test
    fun captureScreens() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("screenshots") == "true")
        try {
            firstRun()
            today()
            statisticsAndInsights()
            settings()
        } catch (e: Throwable) {
            shot("99-failure")
            throw e
        } finally {
            shell("settings delete secure enabled_accessibility_services")
            shell("cmd uimode night no")
            shell("settings put system font_scale 1.0")
        }
    }

    private fun firstRun() {
        shell("am start -W -n ${app.packageName}/com.reelguard.app.MainActivity")
        appears(text(R.string.onboarding_welcome_title))
        shot("01-welcome")
        listOf(
            R.string.onboarding_tracking_title to "02-tracking",
            R.string.onboarding_privacy_title to "03-privacy",
            R.string.onboarding_permissions_title to "04-permissions",
        ).forEach { (title, name) ->
            tap(text(R.string.action_continue))
            appears(text(title))
            shot(name)
        }
        tap(text(R.string.onboarding_permissions_continue))

        appears(text(R.string.setup_allowance_title))
        type(0, "30")
        shot("05-setup-allowance")
        tap(text(R.string.action_continue))

        appears(text(R.string.setup_pin_title))
        type(0, PIN)
        type(1, PIN)
        shot("06-setup-pin")
        tap(text(R.string.action_continue))

        appears(text(R.string.setup_checkpoint_title))
        type(0, "Clear my exam")
        type(1, "Read 5 pages")
        shot("07-setup-checkpoint")
        tap(text(R.string.action_continue))

        appears(text(R.string.setup_review_title))
        shot("08-setup-review")
        tap(text(R.string.setup_review_start))
        appears(text(R.string.dashboard_used_today), 30_000)
    }

    private fun today() {
        shot("10-today-protection-off")
        seedHistory()
        shell(
            "settings put secure enabled_accessibility_services " +
                "${app.packageName}/com.reelguard.app.service.ReelGuardAccessibilityService",
        )
        shell("settings put secure accessibility_enabled 1")
        appears(text(R.string.status_active_title), 30_000)
        shot("11-today")
        restyle("cmd uimode night yes")
        appears(text(R.string.dashboard_used_today))
        shot("12-today-dark")
        restyle("cmd uimode night no")
        restyle("settings put system font_scale 1.3")
        appears(text(R.string.dashboard_used_today))
        shot("13-today-large-text")
        scroll(1)
        shot("14-today-large-text-end")
        restyle("settings put system font_scale 1.0")
        appears(text(R.string.nav_statistics))
    }

    private fun statisticsAndInsights() {
        tap(text(R.string.nav_statistics))
        appears(text(R.string.statistics_today))
        shot("20-statistics")
        scroll(1)
        shot("21-statistics-more")
        val yesterday = text(app.container.clock.today().minusDays(1).asDay())
        device.findObject(yesterday)?.let {
            it.click()
            shot("22-day")
            device.pressBack()
        }

        tap(text(R.string.nav_insights))
        appears(text(R.string.insights_measured))
        shot("30-insights")
        scroll(1)
        shot("31-insights-more")
    }

    private fun settings() {
        tap(text(R.string.nav_settings))
        appears(text(R.string.settings_section_limit))
        shot("40-settings")
        scroll(1)
        shot("41-settings-more")
        scroll(1)
        shot("42-settings-end")

        scrollTo(text(R.string.settings_allowance)).click()
        appears(text(R.string.allowance_current))
        type(0, "45")
        shot("50-allowance")
        scrollTo(text(R.string.allowance_raise_button)).click()
        appears(text(R.string.checkpoint_raise_heading, "45 min"))
        shot("51-checkpoint-pin")
        type(0, PIN)
        tap(text(R.string.action_continue))
        appears(text(R.string.checkpoint_why_title))
        shot("52-checkpoint-why")
        tap(text(R.string.action_continue))
        appears(text(R.string.checkpoint_task_title))
        shot("53-checkpoint-task")
        device.pressBack()
        appears(text(R.string.allowance_current))
        device.pressBack()

        appears(text(R.string.settings_allowance))
        visit(R.string.settings_checkpoint, "54-checkpoint-settings")
        visit(R.string.settings_change_pin, "55-change-pin")
        visit(R.string.settings_preview_first, "60-preview-warning-80")
        visit(R.string.settings_preview_final, "61-preview-warning-95")
        visit(R.string.settings_preview_restriction, "62-preview-limit")
        visit(R.string.settings_privacy, "70-privacy")
        visit(R.string.settings_history, "71-history")
        visit(R.string.settings_analysis, "72-analysis")
        visit(R.string.settings_permissions, "73-permissions")
        visit(R.string.settings_detection, "74-detection")
        visit(R.string.settings_about, "75-about")
    }

    /** Two weeks of made-up days, so that the charts and insights have something to show. */
    private fun seedHistory() {
        val minutes = listOf(34, 28, 30, 18, 9, 22, 30, 27, 15, 30, 24, 12, 19)
        runBlocking(Dispatchers.Main) {
            val repository = app.container.repository
            val today = repository.refresh().date
            minutes.forEachIndexed { index, used ->
                val date = today.minusDays((minutes.size - index).toLong())
                val evening = date.atTime(20, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
                val allowance = if (index < 5) 45 else 30
                val state = repository.cycleFor(date)
                repository.update(
                    state.copy(
                        usedMillis = used * 60_000L,
                        allowanceMillis = allowance * 60_000L,
                        limitReachedAtMillis = evening.takeIf { used >= allowance },
                    ),
                )
                repository.startSession(date, evening)
                repository.extendSession(used * 60_000L * 2 / 3)
                repository.endSession()
                repository.startSession(date, evening + 3_600_000)
                repository.extendSession(used * 60_000L / 3)
                repository.endSession()
            }
            repository.update(repository.refresh().copy(usedMillis = 21 * 60_000L))
            repository.recordChange(45, 30, ChangeType.REDUCTION, today)
            repository.saveAttempt(app.container.clock.wallMillis() - 60_000, 45, AttemptOutcome.ABANDONED)
        }
    }

    private fun visit(row: Int, name: String) {
        scrollTo(text(row)).click()
        SystemClock.sleep(700)
        shot(name)
        device.pressBack()
        appears(text(R.string.nav_settings))
    }

    // Two overloads on purpose: formatting without arguments would choke on "Preview the 80% warning".
    private fun text(id: Int): BySelector = By.text(app.getString(id))

    private fun text(id: Int, argument: Any): BySelector = By.text(app.getString(id, argument))

    private fun text(value: String): BySelector = By.text(value)

    private fun shot(name: String) = Screenshots.capture(device, name)

    private fun shell(command: String) = device.executeShellCommand(command)

    /**
     * Change the theme or the font size. Android rebuilds the screen a moment later, and until then
     * the old one still answers: something found on it may be gone by the time it is tapped.
     */
    private fun restyle(command: String) {
        shell(command)
        SystemClock.sleep(2_000)
        device.waitForIdle()
    }

    private fun appears(selector: BySelector, timeoutMillis: Long = 15_000) {
        assertTrue("$selector did not appear", device.wait(Until.hasObject(selector), timeoutMillis))
    }

    private fun tap(selector: BySelector) {
        appears(selector)
        device.findObject(selector).click()
    }

    /** Fill the n-th text field on the screen. */
    private fun type(index: Int, value: String) {
        appears(By.clazz("android.widget.EditText"))
        device.findObjects(By.clazz("android.widget.EditText"))[index].text = value
    }

    private fun scroll(direction: Int) {
        val x = device.displayWidth / 2
        val middle = device.displayHeight / 2
        val distance = device.displayHeight / 4 * direction
        device.swipe(x, middle + distance, x, middle - distance, 40)
        SystemClock.sleep(600)
    }

    /** Find something in a scrolling screen: further down first, then back up. */
    private fun scrollTo(selector: BySelector): UiObject2 {
        device.findObject(selector)?.let { return it }
        for (direction in listOf(1, -1)) {
            repeat(6) {
                scroll(direction)
                device.findObject(selector)?.let { return it }
            }
        }
        throw AssertionError("$selector not found")
    }

    private companion object {
        const val PIN = "2468"
    }
}
