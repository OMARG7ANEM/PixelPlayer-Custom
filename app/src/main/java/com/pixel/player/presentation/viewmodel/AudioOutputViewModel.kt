package com.pixel.player.presentation.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pixel.player.data.preferences.UserPreferencesRepository
import com.pixel.player.data.service.player.DualPlayerEngine
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Backs the audio output & Connect Device sheet; routing lives in [AudioOutputStateHolder]. */
@HiltViewModel
class AudioOutputViewModel @Inject constructor(
    private val audioOutputStateHolder: AudioOutputStateHolder,
    private val engine: DualPlayerEngine,
    private val userPreferencesRepository: UserPreferencesRepository,
) : ViewModel() {

    val outputs: StateFlow<List<AudioOutputDevice>> = audioOutputStateHolder.outputs

    val appVolume: StateFlow<Float> = userPreferencesRepository.appVolumeFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = engine.getAppVolume(),
    )

    // The player's output chip and the picker sheet can both watch at once; the holder is told
    // to stop only once neither does.
    private var activeWatchers = 0

    /** Call while the picker (or the output chip) is visible, so the list follows devices connecting or leaving. */
    fun setPickerActive(active: Boolean) {
        if (active) {
            activeWatchers++
            if (activeWatchers == 1) audioOutputStateHolder.start()
        } else if (activeWatchers > 0) {
            activeWatchers--
            if (activeWatchers == 0) audioOutputStateHolder.stop()
        }
    }

    fun selectOutput(deviceId: Int) {
        audioOutputStateHolder.select(deviceId)
    }

    fun refreshOutputs() {
        audioOutputStateHolder.stop()
        audioOutputStateHolder.start()
    }

    fun setAppVolume(volume: Float) {
        val clamped = volume.coerceIn(0f, 1f)
        engine.setAppVolume(clamped)
        viewModelScope.launch {
            userPreferencesRepository.setAppVolume(clamped)
        }
    }

    override fun onCleared() {
        if (activeWatchers > 0) {
            activeWatchers = 0
            audioOutputStateHolder.stop()
        }
    }
}
