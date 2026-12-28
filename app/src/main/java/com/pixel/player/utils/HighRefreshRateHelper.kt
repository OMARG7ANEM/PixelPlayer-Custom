package com.pixel.player.utils

import android.app.Activity
import android.content.Context
import android.os.Build
import android.os.PowerManager
import android.view.View

/**
 * Unlocks the display's highest refresh rate mode matching its active physical resolution while
 * preserving LTPO idle power savings and honoring system Battery Saver:
 * - On Android 15+, uses [View.REQUESTED_FRAME_RATE_CATEGORY_DEFAULT] with touch boost so LTPO
 *   displays (such as Xiaomi Pad 8's 144 Hz panel) step down to low Hz when static to save battery
 *   and jump immediately to peak Hz on touch, scroll, fling, and motion.
 * - When system Battery Saver is enabled, clears the explicit high-Hz mode pin so Android/HyperOS
 *   can save power without disabling any app feature.
 */
object HighRefreshRateHelper {
    fun apply(activity: Activity) {
        runCatching {
            val window = activity.window ?: return
            val powerManager = activity.getSystemService(Context.POWER_SERVICE) as? PowerManager
            val isPowerSaveMode = powerManager?.isPowerSaveMode == true

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
                window.frameRateBoostOnTouchEnabled = !isPowerSaveMode
                window.decorView.requestedFrameRate = View.REQUESTED_FRAME_RATE_CATEGORY_DEFAULT
            }

            if (isPowerSaveMode) {
                val params = window.attributes
                var changed = false
                if (params.preferredDisplayModeId != 0) {
                    params.preferredDisplayModeId = 0
                    changed = true
                }
                if (params.preferredRefreshRate != 0f) {
                    params.preferredRefreshRate = 0f
                    changed = true
                }
                if (changed) {
                    window.attributes = params
                }
                return
            }

            val currentDisplay = activity.display ?: return
            val activeMode = currentDisplay.mode
            val bestMode = currentDisplay.supportedModes
                .filter {
                    it.physicalWidth == activeMode.physicalWidth &&
                        it.physicalHeight == activeMode.physicalHeight
                }
                .maxByOrNull { it.refreshRate }
                ?: return

            // Pin preferredDisplayModeId & preferredRefreshRate when a high-refresh mode exists
            // so OEM ROMs do not cap the window at 60 Hz once launch touch-boost expires.
            if (bestMode.refreshRate > 60.5f) {
                val params = window.attributes
                var changed = false
                if (params.preferredDisplayModeId != bestMode.modeId) {
                    params.preferredDisplayModeId = bestMode.modeId
                    changed = true
                }
                if (params.preferredRefreshRate != bestMode.refreshRate) {
                    params.preferredRefreshRate = bestMode.refreshRate
                    changed = true
                }
                if (changed) {
                    window.attributes = params
                }
            }
        }
    }
}
