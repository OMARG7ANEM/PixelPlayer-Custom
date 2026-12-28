package com.pixel.player.data.service

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Prompt shown over the player when returning to a track with a saved resume position. */
data class TrackResumePrompt(
    val mediaId: String,
    val songTitle: String,
    val positionMs: Long,
)

/**
 * Process-wide bridge between [MusicService] and the UI for the
 * "Pick up where you left off?" dialog.
 */
object TrackResumePromptBus {
    private val _prompt = MutableStateFlow<TrackResumePrompt?>(null)
    val prompt: StateFlow<TrackResumePrompt?> = _prompt.asStateFlow()

    @Volatile
    var onClearSavedPosition: ((String) -> Unit)? = null

    fun show(prompt: TrackResumePrompt) {
        _prompt.value = prompt
    }

    fun clear(mediaId: String? = null) {
        val current = _prompt.value ?: return
        if (mediaId == null || current.mediaId == mediaId) {
            _prompt.value = null
        }
    }

    fun startOver(mediaId: String) {
        clear(mediaId)
        onClearSavedPosition?.invoke(mediaId)
    }
}
