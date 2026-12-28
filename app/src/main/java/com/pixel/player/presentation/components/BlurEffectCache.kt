package com.pixel.player.presentation.components

import android.graphics.RenderEffect as AndroidRenderEffect
import android.graphics.Shader as AndroidShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.asComposeRenderEffect

/**
 * Caches the (expensive) RenderEffect Java object so a blurred graphicsLayer doesn't
 * allocate a new native blur every animation frame. Callers should quantize the radius
 * (e.g. to 2–4 px steps) before calling [get] so this only rebuilds when the blur visibly
 * crosses a step, instead of on every frame of a continuous animation.
 *
 * Distinct instances also share a bounded process-wide pool keyed by quantized radius so
 * multi-row blurred views (such as synced lyrics) reuse native RenderEffect instances instead
 * of allocating one per row.
 */
class BlurEffectCache {
    private var lastRadiusPx: Float = Float.NaN
    private var cached: RenderEffect? = null

    @RequiresApi(Build.VERSION_CODES.S)
    fun get(radiusPx: Float): RenderEffect? {
        if (radiusPx <= 0f) {
            lastRadiusPx = 0f
            cached = null
            return null
        }
        if (radiusPx != lastRadiusPx) {
            lastRadiusPx = radiusPx
            cached = sharedEffectFor(radiusPx)
        }
        return cached
    }

    private companion object {
        private const val MAX_SHARED_EFFECTS = 128
        private val poolLock = Any()
        private val sharedPool = object : LinkedHashMap<Float, RenderEffect>(64, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Float, RenderEffect>?): Boolean =
                size > MAX_SHARED_EFFECTS
        }

        @RequiresApi(Build.VERSION_CODES.S)
        fun sharedEffectFor(radiusPx: Float): RenderEffect {
            synchronized(poolLock) {
                sharedPool[radiusPx]?.let { return it }
            }
            val created = AndroidRenderEffect
                .createBlurEffect(radiusPx, radiusPx, AndroidShader.TileMode.CLAMP)
                .asComposeRenderEffect()
            return synchronized(poolLock) {
                sharedPool.getOrPut(radiusPx) { created }
            }
        }
    }
}
