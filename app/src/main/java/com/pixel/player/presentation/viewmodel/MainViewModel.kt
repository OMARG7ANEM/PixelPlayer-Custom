package com.pixel.player.presentation.viewmodel

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pixel.player.data.preferences.AnimationSpeed
import com.pixel.player.data.preferences.AppThemeMode
import com.pixel.player.data.preferences.InterfaceAppearance
import com.pixel.player.data.preferences.ThemePreferencesRepository
import com.pixel.player.data.preferences.ThemePreset
import com.pixel.player.data.preferences.UserPreferencesRepository
import com.pixel.player.data.repository.MusicRepository
import com.pixel.player.data.worker.SyncManager
import com.pixel.player.data.worker.SyncProgress
import com.pixel.player.utils.LogUtils
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** The settings that decide how the whole app looks. */
@Immutable
data class AppTheme(
    val mode: String = AppThemeMode.FOLLOW_SYSTEM,
    val preset: String = ThemePreset.DEFAULT,
    val interfaceAppearance: InterfaceAppearance = InterfaceAppearance(),
    val nowPlayingThemeEnabled: Boolean = false
)

@HiltViewModel
class MainViewModel @Inject constructor(
    private val syncManager: SyncManager,
    musicRepository: MusicRepository,
    userPreferencesRepository: UserPreferencesRepository,
    themePreferencesRepository: ThemePreferencesRepository
) : ViewModel() {

    companion object {
        /**
         * Process-level caches eliminate async DataStore startup latency when [MainActivity] is
         * recreated (e.g., tapping Xiaomi HyperIsland or a notification after swiping the app from
         * Recents while [MusicService] kept the process alive).
         */
        @Volatile internal var cachedAppTheme: AppTheme? = null
        @Volatile internal var cachedSetupComplete: Boolean? = null
        @Volatile internal var cachedLaunchTab: String? = null
        @Volatile internal var cachedAnimationSpeed: AnimationSpeed = AnimationSpeed.DEFAULT
    }

    /**
     * Null until the settings have been read once in this process. Cached in process memory so
     * recreating MainActivity from HyperIsland or Recents renders the real UI on Frame 0 with zero
     * splash or theme flash.
     */
    val appTheme: StateFlow<AppTheme?> = combine(
        themePreferencesRepository.appThemeModeFlow,
        themePreferencesRepository.themePresetFlow,
        themePreferencesRepository.interfaceAppearanceFlow,
        themePreferencesRepository.globalNowPlayingThemeEnabledFlow
    ) { mode, preset, interfaceAppearance, nowPlayingThemeEnabled ->
        AppTheme(mode, preset, interfaceAppearance, nowPlayingThemeEnabled)
    }.onEach { cachedAppTheme = it }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = cachedAppTheme
    )

    val animationSpeed: StateFlow<AnimationSpeed> = userPreferencesRepository.animationSpeedFlow
        .onEach { cachedAnimationSpeed = it }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = cachedAnimationSpeed
        )

    val isSetupComplete: StateFlow<Boolean?> = userPreferencesRepository.initialSetupDoneFlow
        .map { it as Boolean? }
        .onEach { cachedSetupComplete = it }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = cachedSetupComplete
        )

    val hasCompletedInitialSync: StateFlow<Boolean> = userPreferencesRepository.lastSyncTimestampFlow
        .map { it > 0L }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = true
        )

    /**
     * A Flow that emits `true` if the SyncWorker is queued or running.
     * Ideal for showing a loading indicator.
     */
    val isSyncing: StateFlow<Boolean> = syncManager.isSyncing
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = false
        )

    /**
     * Flow that exposes detailed sync progress including file count and phase.
     */
    val syncProgress: StateFlow<SyncProgress> = syncManager.syncProgress
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = SyncProgress()
        )

    /**
     * Emits once each time a library sync ends in failure, so the UI can surface a
     * one-shot toast (the progress flow alone silently reverts to idle on failure).
     */
    val syncFailed: Flow<Unit> = syncManager.syncFailed

    /**
     * A Flow that emits `true` if the Room database has no songs.
     * Helps us know whether this is the first time the app is opened.
     */
    val isLibraryEmpty: StateFlow<Boolean> = musicRepository
        .isLibraryEmpty()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = false
        )

    /**
     * Function to start syncing the music library.
     * Should be called after permissions have been granted.
     */
    fun startSync() {
        LogUtils.i(this, "startSync called")
        viewModelScope.launch {
            if (isSetupComplete.value == true) {
                syncManager.sync()
            }
        }
    }

    /** Re-runs the library sync after a failure (e.g. from a retry affordance). */
    fun retrySync() {
        viewModelScope.launch { syncManager.sync() }
    }
}
