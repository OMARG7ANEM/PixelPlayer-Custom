package com.pixel.player.data.service.player

import android.os.Handler
import android.os.Looper
import android.view.TextureView
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.lang.ref.WeakReference

/**
 * Process-wide bridge between [DualPlayerEngine]'s active ExoPlayer and Compose [TextureView]
 * video surfaces (embedded in the Full Player and in Fullscreen Video Mode).
 *
 * Uses a stack of weak [TextureView] references so entering Fullscreen pushes its surface on top
 * and exiting Fullscreen seamlessly hands rendering back to the Full Player with zero stutter.
 * For audio-only tracks, [hasVideo] stays false and no video surface is ever attached.
 */
object VideoPlaybackBridge {
    private val mainHandler = Handler(Looper.getMainLooper())

    private val _hasVideo = MutableStateFlow(false)
    val hasVideo: StateFlow<Boolean> = _hasVideo.asStateFlow()

    private val _videoAspectRatio = MutableStateFlow(16f / 9f)
    val videoAspectRatio: StateFlow<Float> = _videoAspectRatio.asStateFlow()

    private val _videoResolutionLabel = MutableStateFlow<String?>(null)
    val videoResolutionLabel: StateFlow<String?> = _videoResolutionLabel.asStateFlow()

    private var activePlayer: Player? = null
    private val surfaceStack = ArrayList<WeakReference<TextureView>>()

    fun attachPlayer(player: Player) {
        runOnMain {
            if (activePlayer === player) return@runOnMain
            activePlayer?.clearVideoSurface()
            activePlayer = player
            syncVideoMetadataFrom(player)
            rebindTopSurface()
        }
    }

    fun detachPlayer(player: Player) {
        runOnMain {
            if (activePlayer !== player) return@runOnMain
            player.clearVideoSurface()
            activePlayer = null
            _hasVideo.value = false
            _videoResolutionLabel.value = null
        }
    }

    fun onTrackChanged() {
        runOnMain {
            val player = activePlayer
            if (player == null) {
                _hasVideo.value = false
                _videoResolutionLabel.value = null
                return@runOnMain
            }
            syncVideoMetadataFrom(player)
        }
    }

    fun onTracksChanged(tracks: Tracks) {
        val hasVideoTrack = tracks.groups.any { group ->
            group.type == C.TRACK_TYPE_VIDEO && group.length > 0 && group.isSupported
        }
        _hasVideo.value = hasVideoTrack
        if (!hasVideoTrack) {
            _videoResolutionLabel.value = null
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

    fun pushTextureView(textureView: TextureView) {
        runOnMain {
            pruneAndRemove(textureView)
            surfaceStack.add(WeakReference(textureView))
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
        val tracks = player.currentTracks
        val hasVideoTrack = tracks.groups.any { group ->
            group.type == C.TRACK_TYPE_VIDEO && group.length > 0 && group.isSupported
        }
        val size = player.videoSize
        if (size.width > 0 && size.height > 0) {
            onVideoSizeChanged(size)
        } else {
            _hasVideo.value = hasVideoTrack
            if (!hasVideoTrack) _videoResolutionLabel.value = null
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
