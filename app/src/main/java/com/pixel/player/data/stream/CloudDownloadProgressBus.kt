package com.pixel.player.data.stream

import android.os.SystemClock
import androidx.compose.runtime.Immutable
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

@Immutable
data class TrackDownloadProgress(
    val mediaUri: String,
    val requestId: Long,
    val downloadedBytes: Long,
    val totalBytes: Long,
    val isConnecting: Boolean = false
) {
    val fraction: Float?
        get() = if (totalBytes > 0L) {
            (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
        } else {
            null
        }

    val percent: Int?
        get() = fraction?.let { (it * 100f).roundToInt().coerceIn(0, 99) }

    fun formatCompactLabel(): String {
        val pct = percent
        return when {
            isConnecting && downloadedBytes <= 0L -> "Loading…"
            pct != null && totalBytes >= 1024L * 1024L -> {
                val dlMb = downloadedBytes / (1024.0 * 1024.0)
                val totMb = totalBytes / (1024.0 * 1024.0)
                String.format(Locale.US, "%d%% · %.1f/%.1f MB", pct, dlMb, totMb)
            }
            pct != null -> "$pct%"
            downloadedBytes > 0L -> formatBytes(downloadedBytes)
            else -> "Loading…"
        }
    }

    fun formatMiniBadge(): String {
        val pct = percent
        return when {
            pct != null -> "$pct%"
            isConnecting -> "…"
            else -> formatBytes(downloadedBytes)
        }
    }

    private fun formatBytes(bytes: Long): String {
        val mb = bytes / (1024.0 * 1024.0)
        return if (mb >= 1.0) {
            String.format(Locale.US, "%.1f MB", mb)
        } else {
            "${(bytes / 1024L).coerceAtLeast(1L)} KB"
        }
    }
}

/**
 * Process-wide, zero-overhead progress bus for active cloud track downloads (e.g. Telegram / Drive).
 *
 * - Updates are throttled to at most once every 120 ms so steady chunk downloads never waste CPU
 *   or over-recompose the player UI.
 * - Tracked by `(mediaUri, requestId)` so concurrent range probes (e.g. M4A `moov` atom seeks)
 *   cannot clear a newer active request's progress, and disappears instantly when the track
 *   finishes downloading or switches.
 */
object CloudDownloadProgressBus {
    private const val MIN_UPDATE_INTERVAL_MS = 120L

    private val requestIdGenerator = AtomicLong(0L)
    private val _activeDownload = MutableStateFlow<TrackDownloadProgress?>(null)
    val activeDownload: StateFlow<TrackDownloadProgress?> = _activeDownload.asStateFlow()

    /** Set of canonical cloud song `contentUriString`s currently saved offline on device. */
    private val _downloadedUris = MutableStateFlow<Set<String>>(emptySet())
    val downloadedUris: StateFlow<Set<String>> = _downloadedUris.asStateFlow()

    @Volatile
    private var lastUpdateRealtimeMs = 0L

    fun updateDownloadedUris(uris: Set<String>) {
        if (_downloadedUris.value != uris) {
            _downloadedUris.value = uris
        }
    }

    fun nextRequestId(): Long = requestIdGenerator.incrementAndGet()

    fun reportConnecting(mediaUri: String, requestId: Long, totalBytes: Long = 0L) {
        lastUpdateRealtimeMs = SystemClock.elapsedRealtime()
        _activeDownload.value = TrackDownloadProgress(
            mediaUri = mediaUri,
            requestId = requestId,
            downloadedBytes = 0L,
            totalBytes = totalBytes.coerceAtLeast(0L),
            isConnecting = true
        )
    }

    fun reportProgress(
        mediaUri: String,
        requestId: Long,
        downloadedBytes: Long,
        totalBytes: Long
    ) {
        val safeDownloaded = downloadedBytes.coerceAtLeast(0L)
        val safeTotal = totalBytes.coerceAtLeast(0L)
        if (safeTotal > 0L && safeDownloaded >= safeTotal) {
            clear(mediaUri, requestId)
            return
        }
        val current = _activeDownload.value
        val now = SystemClock.elapsedRealtime()
        val sameRequest = current != null && current.mediaUri == mediaUri && current.requestId == requestId
        if (sameRequest && !current.isConnecting && now - lastUpdateRealtimeMs < MIN_UPDATE_INTERVAL_MS) {
            return
        }
        lastUpdateRealtimeMs = now
        _activeDownload.value = TrackDownloadProgress(
            mediaUri = mediaUri,
            requestId = requestId,
            downloadedBytes = safeDownloaded,
            totalBytes = safeTotal,
            isConnecting = false
        )
    }

    fun clear(mediaUri: String, requestId: Long) {
        val current = _activeDownload.value ?: return
        if (current.mediaUri == mediaUri && current.requestId == requestId) {
            _activeDownload.value = null
        }
    }
}
