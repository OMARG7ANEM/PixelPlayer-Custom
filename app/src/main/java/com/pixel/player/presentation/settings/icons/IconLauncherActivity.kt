package com.pixel.player.presentation.settings.icons

import android.app.Activity
import android.app.ActivityOptions
import android.content.Intent
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.os.Bundle
import androidx.core.content.ContextCompat
import com.pixel.player.MainActivity
import com.pixel.player.R
import com.pixel.player.utils.StartupLaunchCache

/**
 * Target of every [AppIcon] launcher alias. It forwards the launcher's intent (with its extras,
 * e.g. the benchmark flag) to [MainActivity] with zero animation handoff and matched splash window
 * color so tapping the Home screen icon never flashes white or shifts shade on Android 12–16 /
 * Xiaomi HyperOS.
 *
 * It runs in its own task affinity with no history, so MainActivity is always the root of the
 * app's task and disabling an alias never takes the user's task with it.
 */
class IconLauncherActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        // Warm synchronous process caches before MainActivity even starts, while matching the
        // exact @color/splash_background used by Theme.App.LauncherTrampoline & Theme.App.Starting.
        StartupLaunchCache.hydrateForLaunch(this)
        window.setBackgroundDrawable(ColorDrawable(ContextCompat.getColor(this, R.color.splash_background)))
        super.onCreate(savedInstanceState)
        val forwarded = Intent(this, MainActivity::class.java).apply {
            action = intent?.action ?: Intent.ACTION_MAIN
            intent?.categories?.forEach(::addCategory)
            intent?.extras?.let(::putExtras)
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED or
                    Intent.FLAG_ACTIVITY_NO_ANIMATION
            )
        }
        val noAnimBundle = ActivityOptions.makeCustomAnimation(this, 0, 0).toBundle()
        startActivity(forwarded, noAnimBundle)
        finish()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            overrideActivityTransition(OVERRIDE_TRANSITION_OPEN, 0, 0)
            overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, 0)
        } else {
            @Suppress("DEPRECATION")
            overridePendingTransition(0, 0)
        }
    }
}
