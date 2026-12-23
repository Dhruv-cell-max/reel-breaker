package com.reelguard.app.service

import android.accessibilityservice.AccessibilityService
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.core.content.ContextCompat
import com.reelguard.app.AppContainer
import com.reelguard.app.MainActivity
import com.reelguard.app.ReelGuardApp
import com.reelguard.app.overlay.OverlayCallbacks
import com.reelguard.app.overlay.OverlayController
import com.reelguard.app.permissions.Permissions
import com.reelguard.app.tracking.DeviceActions
import com.reelguard.app.tracking.TrackingController
import com.reelguard.core.tracking.Screen
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

private const val TICK_MILLIS = 1_000L
private const val EVENT_DELAY_MILLIS = 150L
private const val HEARTBEAT_MILLIS = 15 * 60_000L

/** Listing every element walks the whole window, so not on every pass. */
private const val LAYOUT_INTERVAL_MILLIS = 1_500L

/** Ticks to keep watching after Instagram leaves the front, in case it comes straight back. */
private const val MAX_IDLE_TICKS = 30

/**
 * Turned on by the user in Android settings. It receives events from Instagram only and hands
 * what it sees to [TrackingController]. While Instagram is in front it also checks once a second,
 * because leaving Instagram or locking the screen sends no Instagram event.
 */
class ReelGuardAccessibilityService : AccessibilityService(), DeviceActions, OverlayCallbacks {
    private val handler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var container: AppContainer? = null
    private var reader: InstagramScreenReader? = null
    private var overlays: OverlayController? = null
    private var controller: TrackingController? = null

    private var idleTicks = 0
    private var eventPending = false
    private var lastLayoutAt = 0L

    private val tick = Runnable { evaluate() }
    private val eventCheck = Runnable {
        eventPending = false
        evaluate()
    }
    private val heartbeat = object : Runnable {
        override fun run() {
            markProtectionSeen()
            handler.postDelayed(this, HEARTBEAT_MILLIS)
        }
    }

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == Intent.ACTION_USER_PRESENT) markProtectionSeen()
            idleTicks = 0
            evaluate()
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        val app = (application as ReelGuardApp).container
        scope.launch {
            app.awaitReady()
            start(app)
        }
    }

    private fun start(app: AppContainer) {
        if (controller != null) return
        container = app
        reader = InstagramScreenReader(this)
        val overlayController = OverlayController(
            service = this,
            theme = { app.settings.current.theme },
            callbacks = { this },
        )
        overlays = overlayController
        controller = TrackingController(
            repository = app.repository,
            settings = app.settings,
            clock = app.clock,
            elapsedMillis = SystemClock::elapsedRealtime,
            overlay = overlayController,
            actions = this,
            notifier = app.notifier,
            log = app.detectionLog,
            instagramVersion = Permissions.instagram(this)?.versionCode ?: 0L,
        )
        ContextCompat.registerReceiver(
            this,
            screenReceiver,
            IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_OFF)
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(Intent.ACTION_USER_PRESENT)
            },
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        app.serviceConnected.value = true
        app.notifier.clearProtectionOff()
        heartbeat.run()
        evaluate()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (controller == null) return
        idleTicks = 0
        if (!eventPending) {
            eventPending = true
            handler.postDelayed(eventCheck, EVENT_DELAY_MILLIS)
        }
    }

    private fun evaluate() {
        val reader = reader ?: return
        val controller = controller ?: return
        handler.removeCallbacks(tick)
        val screen = try {
            val snapshot = reader.read(allNames = layoutDue())
            controller.onSnapshot(snapshot)
            snapshot.screen
        } catch (e: RuntimeException) {
            // Window contents can vanish mid-read; skip this pass rather than crash the service.
            Log.w("ReelGuard", "Screen check failed", e)
            Screen.NOT_INSTAGRAM
        }
        val inFront = screen != Screen.NOT_INSTAGRAM && screen != Screen.SCREEN_OFF
        idleTicks = if (inFront) 0 else idleTicks + 1
        if (inFront || (screen != Screen.SCREEN_OFF && idleTicks < MAX_IDLE_TICKS)) {
            handler.postDelayed(tick, TICK_MILLIS)
        }
    }

    private fun layoutDue(): Boolean {
        val app = container ?: return false
        val now = SystemClock.elapsedRealtime()
        if (!app.detectionLog.capturing(app.clock.wallMillis()) || now - lastLayoutAt < LAYOUT_INTERVAL_MILLIS) {
            return false
        }
        lastLayoutAt = now
        return true
    }

    private fun markProtectionSeen() {
        val app = container ?: return
        if (app.settings.current.setupComplete) app.repository.markProtectionSeen()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        overlays?.relayout()
    }

    override fun onInterrupt() {
        controller?.onInterrupted()
    }

    override fun onUnbind(intent: Intent?): Boolean {
        val app = container
        shutDown()
        if (app != null && app.settings.current.setupComplete) app.notifier.protectionOff()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        shutDown()
        scope.cancel()
        super.onDestroy()
    }

    private fun shutDown() {
        if (controller == null) return
        handler.removeCallbacksAndMessages(null)
        runCatching { unregisterReceiver(screenReceiver) }
        controller?.onInterrupted()
        overlays?.dismissAll()
        controller = null
        reader = null
        overlays = null
        container?.serviceConnected?.value = false
    }

    // Actions requested by the tracking controller.

    override fun pressBack(): Boolean = performGlobalAction(GLOBAL_ACTION_BACK)

    override fun openInstagramHomeTab(): Boolean {
        var node: AccessibilityNodeInfo? = reader?.homeTab()
        repeat(3) {
            val current = node ?: return false
            if (current.isClickable) return current.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            node = current.parent
        }
        return false
    }

    override fun goToHomeScreen(): Boolean = performGlobalAction(GLOBAL_ACTION_HOME)

    override fun openReelGuard() {
        startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    // Overlay buttons.

    override fun onRestrictionContinue() {
        handleButton { it.onRestrictionContinue() }
    }

    override fun onRestrictionGoHomeFeed() {
        handleButton { it.onRestrictionGoHomeFeed() }
    }

    override fun onRestrictionLeave() {
        handleButton { it.onRestrictionLeave() }
    }

    override fun onRestrictionOpenApp() {
        handleButton { it.onRestrictionOpenApp() }
    }

    override fun onWarningDismissed() {
        handleButton { it.onWarningDismissed() }
    }

    override fun onWarningLeaveReels() {
        handleButton { it.onWarningLeaveReels() }
    }

    private fun handleButton(action: (TrackingController) -> Unit) {
        action(controller ?: return)
        idleTicks = 0
        handler.removeCallbacks(tick)
        handler.postDelayed(tick, TICK_MILLIS / 2)
    }
}
