package com.reelguard.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import com.reelguard.app.ui.ReelGuardRoot

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        val splash = installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val container = (application as ReelGuardApp).container
        splash.setKeepOnScreenCondition { container.loadState.value == LoadState.LOADING }
        setContent { ReelGuardRoot(container) }
    }

    override fun onResume() {
        super.onResume()
        // Apply the daily reset even if the app stayed open (or cached) across midnight.
        val container = (application as ReelGuardApp).container
        if (container.loadState.value == LoadState.READY && container.settings.current.setupComplete) {
            container.repository.refresh()
        }
    }
}
