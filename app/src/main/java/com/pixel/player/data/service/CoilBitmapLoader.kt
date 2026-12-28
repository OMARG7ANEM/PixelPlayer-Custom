package com.pixel.player.data.service

import android.app.ActivityManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.net.Uri
import android.util.LruCache
import androidx.annotation.OptIn
import androidx.core.graphics.drawable.toBitmap
import androidx.media3.common.util.BitmapLoader
import androidx.media3.common.util.UnstableApi
import coil.imageLoader
import coil.request.CachePolicy
import coil.request.ImageRequest
import coil.size.Precision
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import com.pixel.player.utils.LocalArtworkUri
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

@OptIn(UnstableApi::class)
class CoilBitmapLoader(private val context: Context, private val scope: CoroutineScope) : BitmapLoader {

    companion object {
        // Keep platform MediaSession / Bluetooth AVRCP / Xiaomi HyperIsland bitmaps bounded
        // (~1 MB ARGB_8888 max, ~576 KB on low-RAM devices) so track transitions stay instantaneous
        // without pushing oversized bitmaps over Binder.
        private const val MAX_NOTIFICATION_ARTWORK_SIZE_PX = 512
        private const val LOW_RAM_NOTIFICATION_ARTWORK_SIZE_PX = 384
        private const val BITMAP_CACHE_ENTRIES = 12
    }

    private val maxNotificationArtworkSizePx: Int by lazy {
        val isLowRam = context.getSystemService(ActivityManager::class.java)?.isLowRamDevice == true
        if (isLowRam) LOW_RAM_NOTIFICATION_ARTWORK_SIZE_PX else MAX_NOTIFICATION_ARTWORK_SIZE_PX
    }

    /**
     * In-memory software bitmap cache so track skips, neighbor prefetches, and notification
     * refreshes resolve synchronously on frame 0 (preventing Xiaomi HyperIsland / media card
     * double-morph flashes when artwork arrives asynchronously).
     */
    private val artworkCache = object : LruCache<String, Bitmap>(BITMAP_CACHE_ENTRIES) {
        override fun sizeOf(key: String, value: Bitmap): Int = 1
    }

    override fun loadBitmap(uri: Uri): ListenableFuture<Bitmap> {
        val cacheKey = uri.toString()
        artworkCache.get(cacheKey)?.takeIf { !it.isRecycled }?.let { cached ->
            return Futures.immediateFuture(cached)
        }
        return loadBitmapInternal(uri, cacheKey)
    }

    override fun decodeBitmap(data: ByteArray): ListenableFuture<Bitmap> {
        return loadBitmapInternal(data, cacheKey = null)
    }

    /** Warms [uri] off-thread so the next/previous track notification resolves synchronously. */
    fun prefetch(uri: Uri?) {
        val safeUri = uri ?: return
        val cacheKey = safeUri.toString()
        if (cacheKey.isBlank()) return
        if (artworkCache.get(cacheKey)?.takeIf { !it.isRecycled } != null) return
        loadBitmapInternal(safeUri, cacheKey)
    }

    private fun loadBitmapInternal(data: Any, cacheKey: String?): ListenableFuture<Bitmap> {
        val future = SettableFuture.create<Bitmap>()

        scope.launch(Dispatchers.Default) {
            try {
                val targetPx = maxNotificationArtworkSizePx
                val isLocalUri = cacheKey != null && LocalArtworkUri.isLocalArtworkUri(cacheKey)
                val request = ImageRequest.Builder(context)
                    .data(data)
                    .size(targetPx, targetPx)
                    .precision(Precision.INEXACT)
                    .allowHardware(false)
                    .diskCachePolicy(if (isLocalUri) CachePolicy.DISABLED else CachePolicy.ENABLED)
                    .memoryCachePolicy(CachePolicy.READ_ONLY)
                    .build()

                val result = context.imageLoader.execute(request)
                val drawable = result.drawable

                if (drawable != null) {
                    val bitmap = (drawable as? BitmapDrawable)?.bitmap?.takeIf { !it.isRecycled }
                        ?: drawable.toBitmap()
                    if (cacheKey != null && !bitmap.isRecycled) {
                        artworkCache.put(cacheKey, bitmap)
                    }
                    future.set(bitmap)
                } else {
                    future.setException(IllegalStateException("Coil returned null drawable for data: $data"))
                }
            } catch (e: Exception) {
                future.setException(e)
            }
        }
        return future
    }

    override fun supportsMimeType(mimeType: String): Boolean {
        return true
    }
}
