package com.reelguard.app

import android.accessibilityservice.AccessibilityServiceInfo
import android.app.UiAutomation
import android.graphics.Insets
import android.graphics.Rect
import android.os.Build
import android.os.SystemClock
import android.view.WindowInsets
import android.view.WindowManager
import android.view.accessibility.AccessibilityWindowInfo
import androidx.annotation.RequiresApi
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Configurator
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

private const val INSTAGRAM = "com.instagram.android"

/**
 * The real accessibility service against the fake Instagram in :testapps:fake-instagram.
 * This proves the Android plumbing (reading view ids, overlays, leaving Reels), not that today's
 * real Instagram still uses those ids.
 */
@RunWith(AndroidJUnit4::class)
class EnforcementTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val app = ApplicationProvider.getApplicationContext<ReelGuardApp>()
    private val device: UiDevice

    /** Collected rather than thrown, so one run reports every overlay that is in the way. */
    private val problems = mutableListOf<String>()

    init {
        // Without this, instrumentation switches every other accessibility service off.
        Configurator.getInstance().uiAutomationFlags = UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES
        // The fake player never goes idle, just like a real Reel.
        Configurator.getInstance().waitForIdleTimeout = 0
        device = UiDevice.getInstance(instrumentation)
    }

    private val usedMillis: Long
        get() {
            var used = 0L
            instrumentation.runOnMainSync { used = app.container.repository.today.value?.usedMillis ?: 0 }
            return used
        }

    private val automation: UiAutomation
        get() = instrumentation.getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)

    @Before
    fun setUp() {
        // The hardest case for the overlays: Back and Home are buttons that a window can cover.
        useNavigation("threebutton", mode = "0")
        automation.serviceInfo = automation.serviceInfo.apply {
            flags = flags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
        }
        await("data to load") { app.container.loadState.value == LoadState.READY }
        runBlocking(Dispatchers.Main) {
            app.container.pins.set("2468")
            app.container.allowances.setInitial(1)
            app.container.settings.update { it.copy(ambition = "Test", setupComplete = true) }
        }
        shell(
            "settings put secure enabled_accessibility_services " +
                "${app.packageName}/com.reelguard.app.service.ReelGuardAccessibilityService",
        )
        shell("settings put secure accessibility_enabled 1")
        await("the service to start") { app.container.serviceConnected.value }
    }

    @After
    fun tearDown() {
        shell("settings delete secure enabled_accessibility_services")
        shell("am force-stop $INSTAGRAM")
        useNavigation("gestural", mode = "2")
    }

    @Test
    fun countsOnlyReelsWarnsAndThenBlocksThem() {
        try {
            walkThroughOneAllowance()
        } catch (failure: Throwable) {
            Screenshots.capture(device, "99-enforcement-failure")
            throw failure
        }
    }

    private fun walkThroughOneAllowance() {
        open("home")
        SystemClock.sleep(5_000)
        assertEquals("the home feed is not counted", 0L, usedMillis)

        // While troubleshooting, names ReelGuard has never heard of are recorded too.
        recordElementNames(true)
        open("direct")
        SystemClock.sleep(3_000)
        val recorded = app.container.detectionLog.entries.value.flatMap { it.snapshot.layout.orEmpty() }
        assertTrue("recorded ${recorded.map { it.id }.distinct()}", recorded.any { it.id == "open_shared_reel" })
        recordElementNames(false)

        // A shared Reel opened from a message counts; the conversation itself does not.
        tap(By.res(INSTAGRAM, "open_shared_reel"))
        await("the shared reel to be counted") { usedMillis >= 3_000 }
        device.pressBack()
        appears(By.res(INSTAGRAM, "direct_thread_header"))
        SystemClock.sleep(2_000)
        val afterViewer = usedMillis
        SystemClock.sleep(4_000)
        assertEquals("messages are not counted", afterViewer, usedMillis)

        open("reels")
        appears(By.text(app.getString(R.string.warning_first_title)), 90_000)
        checkClearOfSystemBars("the 80% card", includingStatusBar = true)
        Screenshots.capture(device, "30-overlay-warning-80")
        appears(By.text(app.getString(R.string.warning_final_title)), 30_000)
        checkClearOfSystemBars("the 95% panel")
        Screenshots.capture(device, "31-overlay-warning-95")
        // With a one-minute allowance the panel lasts three seconds, so it may already be gone.
        device.findObject(By.text(app.getString(R.string.warning_final_continue)))?.click()

        appears(By.text(app.getString(R.string.restriction_title)), 30_000)
        checkClearOfSystemBars("the limit screen")
        Screenshots.capture(device, "32-overlay-limit")
        assertEquals("never past the limit", 60_000L, usedMillis)

        // The service already left the Reels tab behind the limit screen.
        tap(By.text(app.getString(R.string.restriction_continue)))
        appears(By.text("Home feed"))

        tap(By.res(INSTAGRAM, "clips_tab"))
        appears(By.text(app.getString(R.string.restriction_title)))
        assertEquals(60_000L, usedMillis)

        // The phone's own Home button must work while the limit screen is up.
        if (Build.VERSION.SDK_INT >= 30) {
            tapHomeButton()
            if (!device.wait(Until.gone(By.text(app.getString(R.string.restriction_title))), 10_000)) {
                problems += "tapping the Home button does nothing while the limit screen is up"
            }
        }
        assertTrue(problems.joinToString("; "), problems.isEmpty())
    }

    private fun useNavigation(style: String, mode: String) {
        if (Build.VERSION.SDK_INT < 30) return
        shell("cmd overlay enable-exclusive --category com.android.internal.systemui.navbar.$style")
        await("$style navigation") { shell("settings get secure navigation_mode").trim() == mode }
        SystemClock.sleep(3_000) // System UI redraws its bars.
    }

    private fun checkClearOfSystemBars(what: String, includingStatusBar: Boolean = false) {
        if (Build.VERSION.SDK_INT < 30) return
        val (screen, bars) = screenAndBars()
        val overlay = Rect()
        automation.windows.single { it.type == AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY }
            .getBoundsInScreen(overlay)
        if (overlay.bottom > screen.bottom - bars.bottom) {
            problems += "$what covers the navigation bar ${overlay.toShortString()}"
        }
        if (includingStatusBar && overlay.top < bars.top) {
            problems += "$what covers the status bar ${overlay.toShortString()}"
        }
    }

    /** Where three-button navigation draws Home: the middle of the bottom bar. */
    @RequiresApi(30)
    private fun tapHomeButton() {
        val (screen, bars) = screenAndBars()
        device.click(screen.centerX(), screen.bottom - bars.bottom / 2)
    }

    @RequiresApi(30)
    private fun screenAndBars(): Pair<Rect, Insets> {
        val metrics = app.getSystemService(WindowManager::class.java).currentWindowMetrics
        val bars = metrics.windowInsets.getInsetsIgnoringVisibility(WindowInsets.Type.systemBars())
        check(bars.top > 0 && bars.bottom > 0) { "no system bars to check against: $bars" }
        return metrics.bounds to bars
    }

    private fun shell(command: String) = device.executeShellCommand(command)

    private fun recordElementNames(on: Boolean) = instrumentation.runOnMainSync {
        app.container.detectionLog.setCapture(on, System.currentTimeMillis())
    }

    private fun open(screen: String) {
        shell("am start -W -n $INSTAGRAM/.MainActivity --es screen $screen")
    }

    private fun appears(selector: androidx.test.uiautomator.BySelector, timeoutMillis: Long = 15_000) {
        assertTrue("$selector did not appear", device.wait(Until.hasObject(selector), timeoutMillis))
    }

    private fun tap(selector: androidx.test.uiautomator.BySelector) {
        appears(selector)
        device.findObject(selector).click()
    }

    private fun await(what: String, timeoutMillis: Long = 30_000, condition: () -> Boolean) {
        val end = SystemClock.elapsedRealtime() + timeoutMillis
        while (!condition()) {
            check(SystemClock.elapsedRealtime() < end) { "Timed out waiting for $what" }
            SystemClock.sleep(200)
        }
    }
}
