package com.reelguard.app.overlay

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.util.Log
import android.view.Gravity
import android.view.WindowInsets
import android.view.WindowManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.reelguard.app.data.ThemeMode
import com.reelguard.app.tracking.OverlayPresenter
import com.reelguard.app.tracking.RestrictionModel
import com.reelguard.app.tracking.WarningModel
import com.reelguard.app.ui.theme.ReelGuardTheme
import com.reelguard.app.ui.theme.isDark
import com.reelguard.core.tracking.WarningLevel

/** Buttons on the overlays, handled by the tracking controller. */
interface OverlayCallbacks {
    fun onRestrictionContinue()
    fun onRestrictionGoHomeFeed()
    fun onRestrictionLeave()
    fun onRestrictionOpenApp()
    fun onWarningDismissed()
    fun onWarningLeaveReels()
}

/**
 * Draws ReelGuard's screens as accessibility overlays, so no "display over other apps" permission
 * is needed. None of them take input focus, so Instagram stays the focused app underneath.
 */
class OverlayController(
    private val service: AccessibilityService,
    private val theme: () -> ThemeMode,
    private val callbacks: () -> OverlayCallbacks,
) : OverlayPresenter {
    private val windows = service.getSystemService(WindowManager::class.java)
    private val audio = service.getSystemService(AudioManager::class.java)

    private var restriction by mutableStateOf<RestrictionModel?>(null)
    private var warning by mutableStateOf<WarningModel?>(null)

    private var restrictionWindow: OverlayWindow? = null
    private var warningWindow: OverlayWindow? = null
    private var warningLevel: WarningLevel? = null
    private var focusRequest: AudioFocusRequest? = null

    override val restrictionVisible: Boolean get() = restrictionWindow != null
    override val warningVisible: Boolean get() = warningWindow != null

    override fun showRestriction(model: RestrictionModel) {
        restriction = model
        if (restrictionWindow != null) return
        restrictionWindow = open(fullScreen()) {
            restriction?.let { current ->
                RestrictionScreen(
                    model = current,
                    buttons = RestrictionButtons(
                        onContinue = { callbacks().onRestrictionContinue() },
                        onHomeFeed = { callbacks().onRestrictionGoHomeFeed() },
                        onLeave = { callbacks().onRestrictionLeave() },
                        onOpenApp = { callbacks().onRestrictionOpenApp() },
                    ),
                )
            }
        }
        if (restrictionWindow != null) pausePlayback()
    }

    override fun dismissRestriction() {
        restrictionWindow?.close()
        restrictionWindow = null
        restriction = null
        resumePlayback()
    }

    override fun showWarning(model: WarningModel) {
        warning = model
        if (warningWindow != null && warningLevel == model.level) return
        dismissWarning()
        warning = model
        warningLevel = model.level
        val params = if (model.level == WarningLevel.FINAL) fullScreen() else topCard()
        warningWindow = open(params) {
            warning?.let { current ->
                if (current.level == WarningLevel.FINAL) {
                    FinalWarningPanel(
                        model = current,
                        onContinue = { callbacks().onWarningDismissed() },
                        onLeave = { callbacks().onWarningLeaveReels() },
                    )
                } else {
                    FirstWarningCard(model = current, onDismiss = { callbacks().onWarningDismissed() })
                }
            }
        }
    }

    override fun dismissWarning() {
        warningWindow?.close()
        warningWindow = null
        warningLevel = null
        warning = null
    }

    fun dismissAll() {
        dismissWarning()
        dismissRestriction()
    }

    private fun open(params: WindowManager.LayoutParams, content: @Composable () -> Unit): OverlayWindow? {
        val owner = OverlayLifecycleOwner()
        val view = ComposeView(service).apply {
            setViewTreeLifecycleOwner(owner)
            setViewTreeViewModelStoreOwner(owner)
            setViewTreeSavedStateRegistryOwner(owner)
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                ReelGuardTheme(mode = theme(), dark = theme().isDark(systemInDark(service))) { content() }
            }
        }
        return try {
            owner.start()
            windows.addView(view, params)
            OverlayWindow(view, owner)
        } catch (e: RuntimeException) {
            // For example if the service is being torn down.
            Log.w("ReelGuard", "Could not show overlay", e)
            owner.destroy()
            null
        }
    }

    private fun OverlayWindow.close() {
        runCatching { windows.removeViewImmediate(view) }
        owner.destroy()
    }

    private fun baseParams(height: Int) = WindowManager.LayoutParams(
        WindowManager.LayoutParams.MATCH_PARENT,
        height,
        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
        PixelFormat.TRANSLUCENT,
    ).apply {
        if (Build.VERSION.SDK_INT >= 28) {
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
        // Never cover the navigation bar: Home and Back must always work.
        if (Build.VERSION.SDK_INT >= 30) fitInsetsTypes = WindowInsets.Type.navigationBars()
    }

    private fun fullScreen() = baseParams(WindowManager.LayoutParams.MATCH_PARENT)

    private fun topCard() = baseParams(WindowManager.LayoutParams.WRAP_CONTENT).apply {
        gravity = Gravity.TOP
        if (Build.VERSION.SDK_INT >= 30) {
            fitInsetsTypes = WindowInsets.Type.navigationBars() or WindowInsets.Type.statusBars()
        } else {
            y = (32 * service.resources.displayMetrics.density).toInt()
        }
    }

    // Taking audio focus asks Instagram to pause a Reel behind the limit screen. Android 15+ can
    // refuse the request, so TrackingController does not rely on it: it also leaves the player.
    private fun pausePlayback() {
        val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANCE_ACCESSIBILITY)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build(),
            )
            .setOnAudioFocusChangeListener { }
            .build()
        audio.requestAudioFocus(request)
        focusRequest = request
    }

    private fun resumePlayback() {
        focusRequest?.let(audio::abandonAudioFocusRequest)
        focusRequest = null
    }

    private fun systemInDark(context: Context): Boolean =
        context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK ==
            Configuration.UI_MODE_NIGHT_YES

    private class OverlayWindow(val view: ComposeView, val owner: OverlayLifecycleOwner)
}

/** Compose needs a lifecycle; an overlay window has none of its own. */
private class OverlayLifecycleOwner : LifecycleOwner, SavedStateRegistryOwner, ViewModelStoreOwner {
    private val registry = LifecycleRegistry(this)
    private val savedState = SavedStateRegistryController.create(this)

    override val lifecycle: Lifecycle get() = registry
    override val savedStateRegistry: SavedStateRegistry get() = savedState.savedStateRegistry
    override val viewModelStore = ViewModelStore()

    fun start() {
        savedState.performRestore(null)
        registry.currentState = Lifecycle.State.RESUMED
    }

    fun destroy() {
        if (registry.currentState != Lifecycle.State.INITIALIZED) registry.currentState = Lifecycle.State.DESTROYED
        viewModelStore.clear()
    }
}
