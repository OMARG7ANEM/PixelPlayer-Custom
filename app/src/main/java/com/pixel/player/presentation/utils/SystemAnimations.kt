package com.pixel.player.presentation.utils

import android.content.ContentResolver
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * False when the user turned animations off (animator duration scale 0). Follows the setting
 * while shown, since changing it does not recreate the activity: anything that keeps moving on
 * its own must stop as soon as animations are switched off.
 *
 * Reads Settings.Global on [Dispatchers.IO] to avoid synchronous SettingsProvider Binder IPC on
 * the main thread during composition or resume.
 */
@Composable
internal fun rememberSystemAnimationsEnabled(): Boolean {
    val resolver = LocalContext.current.contentResolver
    val scope = rememberCoroutineScope()
    var enabled by remember(resolver) { mutableStateOf(true) }

    LaunchedEffect(resolver) {
        enabled = withContext(Dispatchers.IO) { resolver.areSystemAnimationsEnabled() }
    }

    DisposableEffect(resolver, scope) {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                scope.launch {
                    enabled = withContext(Dispatchers.IO) { resolver.areSystemAnimationsEnabled() }
                }
            }
        }
        resolver.registerContentObserver(
            Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE),
            false,
            observer
        )
        onDispose { resolver.unregisterContentObserver(observer) }
    }
    // A change made while the app sat in the background may not have been delivered.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        scope.launch {
            enabled = withContext(Dispatchers.IO) { resolver.areSystemAnimationsEnabled() }
        }
    }
    return enabled
}

private fun ContentResolver.areSystemAnimationsEnabled(): Boolean =
    Settings.Global.getFloat(this, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f
