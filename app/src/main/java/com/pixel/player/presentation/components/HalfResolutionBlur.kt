package com.pixel.player.presentation.components

import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import kotlin.math.roundToInt

/**
 * Target upper bound for the short edge of the offscreen blur buffer.
 * Keeps phones at 1/2 resolution (e.g. 540px on 1080p) while downscaling 3.2K tablets
 * (e.g. 2136x3200 -> 534x800, 1/4 scale) so full-screen blur stays within a 144 Hz frame budget.
 */
private const val TargetBlurShortEdgePx = 540

/**
 * Upper bound for blur sigma in the downscaled offscreen buffer (36 px downscaled = 72 px on
 * phones and 144 px on 3.2K tablets), keeping GPU fragment shader taps fast at 120–144 Hz while
 * delivering rich frosted glass.
 */
private const val MaxDownscaledBlurRadiusPx = 36f

/**
 * Blurs the content by [radiusPx], a radius in full-resolution pixels, in an adaptively downscaled
 * offscreen layer (1/2 scale on 1080p phones, up to 1/4 scale on 3K+ tablets) so GPU fillrate and
 * Gaussian kernel taps stay bounded on high-resolution, high-refresh-rate displays. At radius 0
 * there is no offscreen layer and the content draws sharp at full resolution.
 *
 * The content always fills the maximum constraints, which must be bounded. It is scaled while
 * drawing only: layout, coordinates and touch handling see it at its full size.
 *
 * Every distinct radius builds a new blur effect, so quantize [radiusPx]. Remember the returned
 * modifier.
 */
@RequiresApi(Build.VERSION_CODES.S)
internal fun Modifier.halfResolutionBlur(radiusPx: State<Float>): Modifier {
    val effectCache = BlurEffectCache()
    // The draw blocks read this instead of the radius. A new radius then only swaps the effect;
    // recording the downscaled layer again would make HWUI rasterise all of the content again.
    val isBlurred = derivedStateOf { radiusPx.value > 0f }
    var divisor = 2

    return this
        .drawWithContent {
            if (isBlurred.value) {
                val activeDivisor = divisor
                scale(
                    scaleX = 1f / downscaledFactor(size.width, activeDivisor),
                    scaleY = 1f / downscaledFactor(size.height, activeDivisor),
                    pivot = Offset.Zero
                ) {
                    this@drawWithContent.drawContent()
                }
            } else {
                drawContent()
            }
        }
        .layout { measurable, constraints ->
            // The maximum tells the layout below the full size; without a minimum it may report
            // the downscaled size of the layer between the two.
            val downscaled = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
            layout(constraints.maxWidth, constraints.maxHeight) { downscaled.place(0, 0) }
        }
        .graphicsLayer {
            val rawRadius = radiusPx.value
            val scaledRadius = if (rawRadius > 0f) {
                val rawScaled = (rawRadius / divisor).coerceAtMost(MaxDownscaledBlurRadiusPx)
                when {
                    rawScaled <= 0.12f -> 0f
                    // Half-pixel steps near 0 make the transition from sharp to blurred completely
                    // imperceptible with zero sudden "pop" at animation start/end.
                    rawScaled <= 4f -> (rawScaled * 2f).roundToInt() / 2f
                    else -> rawScaled.roundToInt().toFloat()
                }
            } else {
                0f
            }
            renderEffect = effectCache.get(scaledRadius)
        }
        .layout { measurable, constraints ->
            val width = constraints.maxWidth
            val height = constraints.maxHeight
            val activeDivisor = blurDownscaleDivisor(width, height)
            divisor = activeDivisor
            val fullSize = measurable.measure(Constraints.fixed(width, height))
            layout(downscaledPx(width, activeDivisor), downscaledPx(height, activeDivisor)) {
                fullSize.place(0, 0)
            }
        }
        .drawWithContent {
            if (isBlurred.value) {
                val activeDivisor = divisor
                scale(
                    scaleX = downscaledFactor(size.width, activeDivisor),
                    scaleY = downscaledFactor(size.height, activeDivisor),
                    pivot = Offset.Zero
                ) {
                    this@drawWithContent.drawContent()
                }
            } else {
                drawContent()
            }
        }
        // Keeps the content's own recording when the blocks above draw again.
        .graphicsLayer { }
}

private fun blurDownscaleDivisor(widthPx: Int, heightPx: Int): Int {
    val shortEdge = minOf(widthPx, heightPx)
    if (shortEdge <= 0) return 2
    return ((shortEdge + TargetBlurShortEdgePx - 1) / TargetBlurShortEdgePx).coerceIn(2, 4)
}

private fun downscaledPx(fullPx: Int, divisor: Int): Int =
    if (fullPx <= 0) 0 else (fullPx + divisor - 1) / divisor

/** Slightly above 1/divisor for sizes not divisible by [divisor], so content fills to the last pixel. */
private fun downscaledFactor(fullPx: Float, divisor: Int): Float =
    if (fullPx <= 0f) 1f else downscaledPx(fullPx.toInt(), divisor) / fullPx
