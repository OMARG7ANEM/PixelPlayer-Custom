package com.pixel.player.data.service.player

import android.os.Handler
import android.os.Looper
import android.view.TextureView
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.text.CueGroup
import java.lang.ref.WeakReference
import java.util.Locale
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class VideoTrackOption(
    val groupIndex: Int,
    val trackIndex: Int,
    val label: String,
    val isSelected: Boolean,
)

/**
 * Process-wide bridge between [DualPlayerEngine]'s active ExoPlayer and Compose [TextureView]
 * video surfaces (embedded in the Full Player and in Fullscreen Video Mode).
 *
 * Uses a stack of weak [TextureView] references so entering Fullscreen pushes its surface on top
 * and exiting Fullscreen seamlessly hands rendering back to the Full Player with zero stutter.
 *
 * Power-saving highlight: when all video surfaces detach for >1.5s (screen off, app minimized, or
 * Background Audio mode), disables `TRACK_TYPE_VIDEO` so ExoPlayer stops decoding 1080p/4K video
 * frames while keeping audio streaming seamlessly, then re-enables video instantly on return.
 */
object VideoPlaybackBridge {
    private const val BACKGROUND_VIDEO_DISABLE_DELAY_MS = 1_500L
    private val mainHandler = Handler(Looper.getMainLooper())

    private val _hasVideo = MutableStateFlow(false)
    val hasVideo: StateFlow<Boolean> = _hasVideo.asStateFlow()

    private val _videoAspectRatio = MutableStateFlow(16f / 9f)
    val videoAspectRatio: StateFlow<Float> = _videoAspectRatio.asStateFlow()

    private val _videoResolutionLabel = MutableStateFlow<String?>(null)
    val videoResolutionLabel: StateFlow<String?> = _videoResolutionLabel.asStateFlow()

    private val _videoCodecLabel = MutableStateFlow<String?>(null)
    val videoCodecLabel: StateFlow<String?> = _videoCodecLabel.asStateFlow()

    private val _videoFrameRate = MutableStateFlow<Int?>(null)
    val videoFrameRate: StateFlow<Int?> = _videoFrameRate.asStateFlow()

    private val _activeSubtitleLines = MutableStateFlow<List<String>>(emptyList())
    val activeSubtitleLines: StateFlow<List<String>> = _activeSubtitleLines.asStateFlow()

    private val _audioTracks = MutableStateFlow<List<VideoTrackOption>>(emptyList())
    val audioTracks: StateFlow<List<VideoTrackOption>> = _audioTracks.asStateFlow()

    private val _subtitleTracks = MutableStateFlow<List<VideoTrackOption>>(emptyList())
    val subtitleTracks: StateFlow<List<VideoTrackOption>> = _subtitleTracks.asStateFlow()

    private val _isFullscreenOpen = MutableStateFlow(false)
    val isFullscreenOpen: StateFlow<Boolean> = _isFullscreenOpen.asStateFlow()

    /**
     * When true, Fullscreen Video presents immediately opaque on Frame 0 (zero fade-in exposing
     * the underlying Library/mini-player), used when launching directly from Xiaomi HyperIsland.
     */
    private val _instantFullscreenEntry = MutableStateFlow(false)
    val instantFullscreenEntry: StateFlow<Boolean> = _instantFullscreenEntry.asStateFlow()

    /**
     * Remembers the user's last video viewing mode across minimize/maximize & HyperIsland:
     * `false` = Fullscreen Mode (default), `true` = Compact Embedded Card Mode.
     */
    private val _preferCompactCard = MutableStateFlow(false)
    val preferCompactCard: StateFlow<Boolean> = _preferCompactCard.asStateFlow()

    fun openFullscreen(instant: Boolean = false) {
        _instantFullscreenEntry.value = instant
        _preferCompactCard.value = false
        _isFullscreenOpen.value = true
    }

    fun closeFullscreen(rememberCompactCard: Boolean = false) {
        if (rememberCompactCard) {
            _preferCompactCard.value = true
        }
        _instantFullscreenEntry.value = false
        _isFullscreenOpen.value = false
    }

    fun setPreferCompactCard(preferCompact: Boolean) {
        _preferCompactCard.value = preferCompact
    }

    private var activePlayer: Player? = null
    private var videoTrackDisabledForBackground = false
    private val surfaceStack = ArrayList<WeakReference<TextureView>>()

    private val disableVideoTrackRunnable = Runnable {
        surfaceStack.removeAll { it.get() == null }
        val player = activePlayer ?: return@Runnable
        if (surfaceStack.isEmpty() && _hasVideo.value) {
            setVideoDecodingDisabled(player, disabled = true)
        }
    }

    fun attachPlayer(player: Player) {
        runOnMain {
            if (activePlayer === player) return@runOnMain
            cancelPendingVideoDisable()
            activePlayer?.let { prev ->
                if (videoTrackDisabledForBackground) {
                    setVideoDecodingDisabled(prev, disabled = false)
                }
                prev.clearVideoSurface()
            }
            activePlayer = player
            videoTrackDisabledForBackground = false
            syncVideoMetadataFrom(player)
            rebindTopSurface()
        }
    }

    fun detachPlayer(player: Player) {
        runOnMain {
            if (activePlayer !== player) return@runOnMain
            cancelPendingVideoDisable()
            if (videoTrackDisabledForBackground) {
                setVideoDecodingDisabled(player, disabled = false)
            }
            player.clearVideoSurface()
            activePlayer = null
            videoTrackDisabledForBackground = false
            _hasVideo.value = false
            _isFullscreenOpen.value = false
            _videoResolutionLabel.value = null
            _videoCodecLabel.value = null
            _videoFrameRate.value = null
            _activeSubtitleLines.value = emptyList()
            _audioTracks.value = emptyList()
            _subtitleTracks.value = emptyList()
        }
    }

    fun onTrackChanged() {
        runOnMain {
            _activeSubtitleLines.value = emptyList()
            val player = activePlayer
            if (player == null) {
                _hasVideo.value = false
                _videoResolutionLabel.value = null
                _videoCodecLabel.value = null
                _videoFrameRate.value = null
                _audioTracks.value = emptyList()
                _subtitleTracks.value = emptyList()
                return@runOnMain
            }
            surfaceStack.removeAll { it.get() == null }
            if (surfaceStack.isNotEmpty() && videoTrackDisabledForBackground) {
                setVideoDecodingDisabled(player, disabled = false)
            }
            syncVideoMetadataFrom(player)
        }
    }

    fun onTracksChanged(tracks: Tracks) {
        updateVideoTrackInfo(tracks)
    }

    fun onCuesChanged(cueGroup: CueGroup) {
        val lines = cueGroup.cues
            .mapNotNull { cue -> cue.text?.toString()?.trim()?.takeIf { it.isNotEmpty() } }
        if (_activeSubtitleLines.value != lines) {
            _activeSubtitleLines.value = lines
        }
    }

    fun onVideoSizeChanged(videoSize: VideoSize) {
        if (videoSize.width > 0 && videoSize.height > 0) {
            val ratio = (videoSize.width * videoSize.pixelWidthHeightRatio) / videoSize.height.toFloat()
            if (ratio.isFinite() && ratio > 0.1f) {
                _videoAspectRatio.value = ratio.coerceIn(0.35f, 3.5f)
            }
            _hasVideo.value = true
            _videoResolutionLabel.value = formatResolutionLabel(videoSize.width, videoSize.height)
        }
    }

    fun selectAudioTrack(option: VideoTrackOption) {
        runOnMain {
            val player = activePlayer ?: return@runOnMain
            val group = player.currentTracks.groups.getOrNull(option.groupIndex) ?: return@runOnMain
            if (group.type != C.TRACK_TYPE_AUDIO) return@runOnMain
            runCatching {
                player.trackSelectionParameters = player.trackSelectionParameters
                    .buildUpon()
                    .clearOverridesOfType(C.TRACK_TYPE_AUDIO)
                    .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false)
                    .addOverride(TrackSelectionOverride(group.mediaTrackGroup, listOf(option.trackIndex)))
                    .build()
            }
        }
    }

    /** Selects an embedded subtitle track, or passes `null` to turn subtitles Off. */
    fun selectSubtitleTrack(option: VideoTrackOption?) {
        runOnMain {
            val player = activePlayer ?: return@runOnMain
            runCatching {
                val builder = player.trackSelectionParameters
                    .buildUpon()
                    .clearOverridesOfType(C.TRACK_TYPE_TEXT)
                if (option == null) {
                    builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                    _activeSubtitleLines.value = emptyList()
                } else {
                    val group = player.currentTracks.groups.getOrNull(option.groupIndex) ?: return@runOnMain
                    if (group.type != C.TRACK_TYPE_TEXT) return@runOnMain
                    builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                    builder.addOverride(TrackSelectionOverride(group.mediaTrackGroup, listOf(option.trackIndex)))
                }
                player.trackSelectionParameters = builder.build()
            }
        }
    }

    fun pushTextureView(textureView: TextureView) {
        runOnMain {
            cancelPendingVideoDisable()
            pruneAndRemove(textureView)
            surfaceStack.add(WeakReference(textureView))
            activePlayer?.let { player ->
                if (videoTrackDisabledForBackground) {
                    setVideoDecodingDisabled(player, disabled = false)
                }
            }
            rebindTopSurface()
        }
    }

    fun popTextureView(textureView: TextureView) {
        runOnMain {
            val wasTop = surfaceStack.lastOrNull()?.get() === textureView
            pruneAndRemove(textureView)
            if (wasTop) {
                activePlayer?.clearVideoTextureView(textureView)
                rebindTopSurface()
            }
            if (surfaceStack.isEmpty() && _hasVideo.value) {
                scheduleBackgroundVideoDisable()
            }
        }
    }

    private fun scheduleBackgroundVideoDisable() {
        cancelPendingVideoDisable()
        runCatching {
            mainHandler.postDelayed(disableVideoTrackRunnable, BACKGROUND_VIDEO_DISABLE_DELAY_MS)
        }
    }

    private fun cancelPendingVideoDisable() {
        runCatching { mainHandler.removeCallbacks(disableVideoTrackRunnable) }
    }

    private fun setVideoDecodingDisabled(player: Player, disabled: Boolean) {
        if (videoTrackDisabledForBackground == disabled) return
        videoTrackDisabledForBackground = disabled
        runCatching {
            player.trackSelectionParameters = player.trackSelectionParameters
                .buildUpon()
                .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, disabled)
                .build()
        }
    }

    private fun pruneAndRemove(target: TextureView) {
        surfaceStack.removeAll { ref ->
            val v = ref.get()
            v == null || v === target
        }
    }

    private fun rebindTopSurface() {
        surfaceStack.removeAll { it.get() == null }
        val player = activePlayer ?: return
        val top = surfaceStack.lastOrNull()?.get()
        if (top != null) {
            player.setVideoTextureView(top)
        } else {
            player.clearVideoSurface()
        }
    }

    private fun syncVideoMetadataFrom(player: Player) {
        updateVideoTrackInfo(player.currentTracks)
        val size = player.videoSize
        if (size.width > 0 && size.height > 0) {
            onVideoSizeChanged(size)
        }
    }

    private fun updateVideoTrackInfo(tracks: Tracks) {
        val videoGroup = tracks.groups.firstOrNull { group ->
            group.type == C.TRACK_TYPE_VIDEO && group.length > 0 && group.isSupported
        }
        val audioList = ArrayList<VideoTrackOption>()
        val subtitleList = ArrayList<VideoTrackOption>()

        tracks.groups.forEachIndexed { groupIdx, group ->
            when (group.type) {
                C.TRACK_TYPE_AUDIO -> {
                    for (trackIdx in 0 until group.length) {
                        if (!group.isTrackSupported(trackIdx)) continue
                        val fmt = group.getTrackFormat(trackIdx)
                        audioList.add(
                            VideoTrackOption(
                                groupIndex = groupIdx,
                                trackIndex = trackIdx,
                                label = formatAudioTrackLabel(fmt, audioList.size + 1),
                                isSelected = group.isTrackSelected(trackIdx)
                            )
                        )
                    }
                }
                C.TRACK_TYPE_TEXT -> {
                    for (trackIdx in 0 until group.length) {
                        if (!group.isTrackSupported(trackIdx)) continue
                        val fmt = group.getTrackFormat(trackIdx)
                        subtitleList.add(
                            VideoTrackOption(
                                groupIndex = groupIdx,
                                trackIndex = trackIdx,
                                label = formatSubtitleTrackLabel(fmt, subtitleList.size + 1),
                                isSelected = group.isTrackSelected(trackIdx)
                            )
                        )
                    }
                }
            }
        }
        _audioTracks.value = audioList
        _subtitleTracks.value = subtitleList

        if (videoGroup == null) {
            _hasVideo.value = false
            _videoResolutionLabel.value = null
            _videoCodecLabel.value = null
            _videoFrameRate.value = null
            activePlayer?.let { player ->
                if (videoTrackDisabledForBackground) {
                    setVideoDecodingDisabled(player, disabled = false)
                }
            }
            return
        }
        _hasVideo.value = true
        val format = (0 until videoGroup.length)
            .firstOrNull { videoGroup.isTrackSelected(it) }
            ?.let { videoGroup.getTrackFormat(it) }
            ?: videoGroup.getTrackFormat(0)
        _videoCodecLabel.value = formatVideoCodecLabel(format.sampleMimeType)
        _videoFrameRate.value = format.frameRate
            .takeIf { it.isFinite() && it >= 1f }
            ?.let { kotlin.math.round(it).toInt() }
        if (format.width > 0 && format.height > 0 && _videoResolutionLabel.value == null) {
            _videoResolutionLabel.value = formatResolutionLabel(format.width, format.height)
        }
    }

    private fun formatAudioTrackLabel(format: Format, fallbackIndex: Int): String {
        val lang = format.language?.takeIf { it.isNotBlank() && it != C.LANGUAGE_UNDETERMINED }
            ?.let { code ->
                Locale.forLanguageTag(code).displayLanguage.takeIf { it.isNotBlank() } ?: code.uppercase(Locale.ROOT)
            }
        val customLabel = format.label?.takeIf { it.isNotBlank() }
        val ch = when (format.channelCount) {
            1 -> "Mono"
            2 -> "Stereo"
            6 -> "5.1"
            8 -> "7.1"
            in 3..16 -> "${format.channelCount}ch"
            else -> null
        }
        val base = when {
            customLabel != null && lang != null && !customLabel.contains(lang, ignoreCase = true) -> "$lang ($customLabel)"
            customLabel != null -> customLabel
            lang != null -> lang
            else -> "Track $fallbackIndex"
        }
        return if (ch != null) "$base · $ch" else base
    }

    private fun formatSubtitleTrackLabel(format: Format, fallbackIndex: Int): String {
        val lang = format.language?.takeIf { it.isNotBlank() && it != C.LANGUAGE_UNDETERMINED }
            ?.let { code ->
                Locale.forLanguageTag(code).displayLanguage.takeIf { it.isNotBlank() } ?: code.uppercase(Locale.ROOT)
            }
        val customLabel = format.label?.takeIf { it.isNotBlank() }
        return when {
            customLabel != null && lang != null && !customLabel.contains(lang, ignoreCase = true) -> "$lang ($customLabel)"
            customLabel != null -> customLabel
            lang != null -> lang
            else -> "Subtitle $fallbackIndex"
        }
    }

    private fun formatVideoCodecLabel(mimeType: String?): String? {
        val normalized = mimeType?.trim()?.lowercase() ?: return null
        return when {
            normalized.contains("avc") || normalized.contains("h264") -> "H.264"
            normalized.contains("hevc") || normalized.contains("h265") -> "HEVC"
            normalized.contains("vp9") -> "VP9"
            normalized.contains("vp8") -> "VP8"
            normalized.contains("av01") || normalized.contains("av1") -> "AV1"
            normalized.contains("mpeg4") -> "MPEG-4"
            normalized.contains("dolby-vision") -> "Dolby Vision"
            else -> null
        }
    }

    private fun formatResolutionLabel(width: Int, height: Int): String {
        val shortSide = minOf(width, height)
        return when {
            shortSide >= 2100 -> "4K"
            shortSide >= 1400 -> "1440p"
            shortSide >= 1000 -> "1080p"
            shortSide >= 700 -> "720p"
            shortSide >= 460 -> "480p"
            else -> "${shortSide}p"
        }
    }

    private fun runOnMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
        } else {
            mainHandler.post(block)
        }
    }
}
