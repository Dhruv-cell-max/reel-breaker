package com.reelguard.app

import android.os.SystemClock
import androidx.test.uiautomator.UiDevice

/**
 * Saves screenshots outside the app's own storage, so they survive the test APKs being uninstalled.
 * CI collects them for visual review.
 */
object Screenshots {
    private const val DIR = "/data/local/tmp/reelguard-shots"

    fun capture(device: UiDevice, name: String) {
        // Let transitions and ripples finish.
        SystemClock.sleep(800)
        device.executeShellCommand("mkdir -p $DIR")
        device.executeShellCommand("screencap -p $DIR/$name.png")
    }
}
