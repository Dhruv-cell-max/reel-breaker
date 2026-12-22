package com.reelguard.app

import android.app.UiAutomation
import android.os.SystemClock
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

    @Before
    fun setUp() {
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

        // A shared Reel opened from a message counts; the conversation itself does not.
        open("direct")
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
        Screenshots.capture(device, "30-overlay-warning-80")
        appears(By.text(app.getString(R.string.warning_final_title)), 30_000)
        tap(By.text(app.getString(R.string.warning_final_continue)))

        appears(By.text(app.getString(R.string.restriction_title)), 30_000)
        Screenshots.capture(device, "32-overlay-limit")
        assertEquals("never past the limit", 60_000L, usedMillis)

        // The service already left the Reels tab behind the limit screen.
        tap(By.text(app.getString(R.string.restriction_continue)))
        appears(By.text("Home feed"))

        tap(By.res(INSTAGRAM, "clips_tab"))
        appears(By.text(app.getString(R.string.restriction_title)))
        assertEquals(60_000L, usedMillis)
    }

    private fun shell(command: String) = device.executeShellCommand(command)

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
