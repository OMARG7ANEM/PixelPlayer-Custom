package com.pixel.player.utils

import android.content.Context
import android.content.res.Configuration
import com.pixel.player.data.preferences.AnimationSpeed
import com.pixel.player.data.preferences.AppThemeMode
import com.pixel.player.data.preferences.DEFAULT_NAV_BAR_CORNER_RADIUS
import com.pixel.player.data.preferences.FAST_FLAGS_PREFS_NAME
import com.pixel.player.data.preferences.InterfaceAppearance
import com.pixel.player.data.preferences.NavBarStyle
import com.pixel.player.data.preferences.ThemePreset
import com.pixel.player.presentation.viewmodel.AppTheme
import com.pixel.player.presentation.viewmodel.MainViewModel

/**
 * Tiny synchronous startup cache backed by [FAST_FLAGS_PREFS_NAME] so cold launches from the Home
 * screen, Recents, widgets, or Xiaomi HyperIsland already know the user's exact window background,
 * theme mode, setup state, launch tab, navigation bar geometry, library nav mode, and animation
 * speed on Frame 0 before async DataStore emits — eliminating white flashes and post-reveal layout
 * jumps completely.
 */
internal object StartupLaunchCache {
    private const val KEY_HAS_SNAPSHOT = "startup_cache_v1"
    private const val KEY_THEME_MODE = "startup_theme_mode"
    private const val KEY_THEME_PRESET = "startup_theme_preset"
    private const val KEY_USE_SYSTEM_FONT = "startup_use_system_font"
    private const val KEY_NOW_PLAYING_THEME = "startup_now_playing_theme"
    private const val KEY_SETUP_COMPLETE = "startup_setup_complete"
    private const val KEY_ANIMATION_SPEED = "startup_animation_speed"
    private const val KEY_WINDOW_BG_ARGB = "startup_window_bg_argb"
    private const val KEY_LAUNCH_TAB = "startup_launch_tab"
    private const val KEY_NAV_BAR_STYLE = "startup_nav_bar_style"
    private const val KEY_NAV_BAR_COMPACT = "startup_nav_bar_compact"
    private const val KEY_NAV_BAR_CORNER_RADIUS = "startup_nav_bar_corner_radius"
    private const val KEY_LIBRARY_NAV_MODE = "startup_library_nav_mode"

    private const val DEFAULT_LIGHT_BG_ARGB = 0xFFFDF7FF.toInt()
    private const val DEFAULT_DARK_BG_ARGB = 0xFF141218.toInt()

    /** Synchronous shell-layout seeds hydrated before ViewModels start collecting DataStore. */
    @Volatile internal var cachedNavBarStyle: String = NavBarStyle.DEFAULT
    @Volatile internal var cachedNavBarCompactMode: Boolean = false
    @Volatile internal var cachedNavBarCornerRadius: Int = DEFAULT_NAV_BAR_CORNER_RADIUS
    @Volatile internal var cachedLibraryNavigationMode: String? = null

    /**
     * Pre-populates [MainViewModel] and shell layout process caches synchronously and returns the
     * exact window background ARGB color to paint onto `MainActivity`'s window before `setContent`.
     */
    fun hydrateForLaunch(context: Context): Int {
        val prefs = runCatching {
            context.applicationContext.getSharedPreferences(FAST_FLAGS_PREFS_NAME, Context.MODE_PRIVATE)
        }.getOrNull()

        if (prefs != null && prefs.getBoolean(KEY_HAS_SNAPSHOT, false)) {
            if (MainViewModel.cachedAppTheme == null) {
                val mode = prefs.getString(KEY_THEME_MODE, AppThemeMode.FOLLOW_SYSTEM)
                    ?: AppThemeMode.FOLLOW_SYSTEM
                val preset = prefs.getString(KEY_THEME_PRESET, ThemePreset.DEFAULT)
                    ?: ThemePreset.DEFAULT
                val useSystemFont = prefs.getBoolean(KEY_USE_SYSTEM_FONT, false)
                val nowPlayingTheme = prefs.getBoolean(KEY_NOW_PLAYING_THEME, false)
                MainViewModel.cachedAppTheme = AppTheme(
                    mode = mode,
                    preset = preset,
                    interfaceAppearance = InterfaceAppearance(
                        scalePercent = InterfaceScale.currentScalePercent(context),
                        useSystemFont = useSystemFont
                    ),
                    nowPlayingThemeEnabled = nowPlayingTheme
                )
            }
            if (MainViewModel.cachedSetupComplete == null && prefs.contains(KEY_SETUP_COMPLETE)) {
                MainViewModel.cachedSetupComplete = prefs.getBoolean(KEY_SETUP_COMPLETE, false)
            }
            if (MainViewModel.cachedLaunchTab == null) {
                prefs.getString(KEY_LAUNCH_TAB, null)?.let { MainViewModel.cachedLaunchTab = it }
            }
            val savedSpeed = prefs.getString(KEY_ANIMATION_SPEED, null)
            if (savedSpeed != null) {
                MainViewModel.cachedAnimationSpeed = AnimationSpeed.fromStorageKey(savedSpeed)
            }
            prefs.getString(KEY_NAV_BAR_STYLE, null)?.let { cachedNavBarStyle = it }
            if (prefs.contains(KEY_NAV_BAR_COMPACT)) {
                cachedNavBarCompactMode = prefs.getBoolean(KEY_NAV_BAR_COMPACT, false)
            }
            if (prefs.contains(KEY_NAV_BAR_CORNER_RADIUS)) {
                cachedNavBarCornerRadius = prefs.getInt(
                    KEY_NAV_BAR_CORNER_RADIUS,
                    DEFAULT_NAV_BAR_CORNER_RADIUS
                )
            }
            prefs.getString(KEY_LIBRARY_NAV_MODE, null)?.let { cachedLibraryNavigationMode = it }
            if (prefs.contains(KEY_WINDOW_BG_ARGB)) {
                return prefs.getInt(KEY_WINDOW_BG_ARGB, defaultSystemBackgroundArgb(context))
            }
        }
        return defaultSystemBackgroundArgb(context)
    }

    /** Persists the active theme & window color asynchronously (`apply()`, zero main-thread I/O). */
    fun saveSnapshot(
        context: Context,
        theme: AppTheme,
        windowBgArgb: Int,
        setupComplete: Boolean?,
        animationSpeed: AnimationSpeed,
    ) {
        runCatching {
            val prefs = context.applicationContext.getSharedPreferences(
                FAST_FLAGS_PREFS_NAME,
                Context.MODE_PRIVATE
            )
            prefs.edit().apply {
                putBoolean(KEY_HAS_SNAPSHOT, true)
                putString(KEY_THEME_MODE, theme.mode)
                putString(KEY_THEME_PRESET, theme.preset)
                putBoolean(KEY_USE_SYSTEM_FONT, theme.interfaceAppearance.useSystemFont)
                putBoolean(KEY_NOW_PLAYING_THEME, theme.nowPlayingThemeEnabled)
                if (setupComplete != null) {
                    putBoolean(KEY_SETUP_COMPLETE, setupComplete)
                }
                putString(KEY_ANIMATION_SPEED, animationSpeed.storageKey)
                putInt(KEY_WINDOW_BG_ARGB, windowBgArgb)
                apply()
            }
        }
    }

    /** Persists the user's start tab so `NavHost` composes it on Frame 0 on cold starts. */
    fun saveLaunchTab(context: Context, launchTab: String) {
        MainViewModel.cachedLaunchTab = launchTab
        runCatching {
            context.applicationContext
                .getSharedPreferences(FAST_FLAGS_PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_LAUNCH_TAB, launchTab)
                .apply()
        }
    }

    /** Persists navigation shell geometry so cold launches never slide or resize after reveal. */
    fun saveShellLayout(
        context: Context,
        navBarStyle: String,
        navBarCompactMode: Boolean,
        navBarCornerRadius: Int,
        libraryNavigationMode: String?,
    ) {
        cachedNavBarStyle = navBarStyle
        cachedNavBarCompactMode = navBarCompactMode
        cachedNavBarCornerRadius = navBarCornerRadius
        if (libraryNavigationMode != null) {
            cachedLibraryNavigationMode = libraryNavigationMode
        }
        runCatching {
            context.applicationContext
                .getSharedPreferences(FAST_FLAGS_PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .apply {
                    putString(KEY_NAV_BAR_STYLE, navBarStyle)
                    putBoolean(KEY_NAV_BAR_COMPACT, navBarCompactMode)
                    putInt(KEY_NAV_BAR_CORNER_RADIUS, navBarCornerRadius)
                    if (libraryNavigationMode != null) {
                        putString(KEY_LIBRARY_NAV_MODE, libraryNavigationMode)
                    }
                    apply()
                }
        }
    }

    private fun defaultSystemBackgroundArgb(context: Context): Int {
        val nightMask = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        return if (nightMask == Configuration.UI_MODE_NIGHT_YES) {
            DEFAULT_DARK_BG_ARGB
        } else {
            DEFAULT_LIGHT_BG_ARGB
        }
    }
}
