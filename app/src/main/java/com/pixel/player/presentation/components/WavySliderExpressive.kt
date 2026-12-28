package com.pixel.player.presentation.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ProgressIndicatorDefaults
import androidx.compose.material3.WavyProgressIndicatorDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.max
import androidx.compose.ui.unit.times
import com.pixel.player.presentation.components.player.seekbar.normalizedSeekValue
import com.pixel.player.presentation.components.player.seekbar.seekbarInput
import com.pixel.player.ui.theme.LocalAnimationSpeed

/** A seek bar whose played part is a wave. [value] and what the callbacks get run from 0 to 1. */
@Composable
fun WavySliderExpressive(
    value: () -> Float,
    onValueChange: (Float) -> Unit,
    onValueCommit: (Float) -> Unit,
    onValueCancel: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    activeTrackColor: Color = androidx.compose.material3.MaterialTheme.colorScheme.primary,
    inactiveTrackColor: Color = androidx.compose.material3.MaterialTheme.colorScheme.surfaceVariant,
    thumbColor: Color = androidx.compose.material3.MaterialTheme.colorScheme.primary,

    isPlaying: Boolean = true,
    isVisible: Boolean = true,
    strokeWidth: Dp = 5.dp,
    thumbRadius: Dp = 8.dp,
    trackEdgePadding: Dp = thumbRadius,
    wavelength: Dp = WavyProgressIndicatorDefaults.LinearDeterminateWavelength,
    waveSpeed: Dp = WavyProgressIndicatorDefaults.LinearDeterminateWavelength / 2f,

    waveAmplitudeWhenPlaying: Dp = 4.dp,
    thumbLineHeightWhenInteracting: Dp = 24.dp,
    semanticsLabel: String? = null
) {
    val density = LocalDensity.current
    val strokeWidthPx = with(density) { strokeWidth.toPx() }
    val thumbRadiusPx = with(density) { thumbRadius.toPx() }
    val trackEdgePaddingPx = with(density) { trackEdgePadding.coerceAtLeast(0.dp).toPx() }
    val thumbLineHeightPx = with(density) { thumbLineHeightWhenInteracting.toPx() }

    val stroke = remember(strokeWidthPx) {
        Stroke(width = strokeWidthPx, cap = StrokeCap.Round)
    }

    // Read through the latest provider directly in draw phase: gives 0-frame-delay finger tracking
    // while scrubbing and native-vsync smooth motion when fed by a continuous progress clock.
    val latestValueProvider by rememberUpdatedState(value)

    val normalizedValueState = remember {
        derivedStateOf { normalizedSeekValue(latestValueProvider()) }
    }

    var isInteracting by remember { mutableStateOf(false) }

    val animationSpeed = LocalAnimationSpeed.current
    // Kept as State<Float> and read only inside draw/gap lambdas so press/release never recomposes.
    val thumbInteractionFractionState = animateFloatAsState(
        targetValue = if (isInteracting) 1f else 0f,
        animationSpec = tween(animationSpeed.scaledDuration(200), easing = FastOutSlowInEasing),
        label = "ThumbInteractionAnim"
    )
    val isWaving = enabled && isPlaying && !isInteracting

    // Widens the gap for the wave; the wave's own height is animated by WavyProgressTrack.
    val animatedAmplitudeState = animateFloatAsState(
        targetValue = if (isWaving) 1f else 0f,
        animationSpec = ProgressIndicatorDefaults.ProgressAnimationSpec,
        label = "amplitude"
    )

    val currentHalfWidth = remember(thumbRadius, strokeWidth) {
        derivedStateOf {
            val fraction = thumbInteractionFractionState.value
            val radius = thumbRadius
            val halfStroke = strokeWidth * 0.6f
            radius * (1f - fraction) + halfStroke * fraction
        }
    }

    val dynamicGapSize = remember {
        derivedStateOf {
            val fraction = thumbInteractionFractionState.value
            val idleGap = 6.dp
            val draggingGap = currentHalfWidth.value + 1.2.dp
            idleGap + (draggingGap - idleGap) * fraction
        }
    }

    val containerHeight = max(WavyProgressIndicatorDefaults.LinearContainerHeight, max(thumbRadius * 2, thumbLineHeightWhenInteracting))

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(containerHeight)
            .seekbarInput(
                value = value,
                enabled = enabled,
                edgePaddingPx = trackEdgePaddingPx,
                semanticsLabel = semanticsLabel,
                focusColor = thumbColor,
                onValueChange = onValueChange,
                onValueCommit = onValueCommit,
                onValueCancel = onValueCancel,
                onInteractionChange = { isInteracting = it }
            ),
        contentAlignment = Alignment.Center
    ) {
        // Media progress is never mirrored: the track, the thumb and the touch math of
        // seekbarInput all use absolute x coordinates.
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            if (isVisible) {
                WavyProgressTrack(
                    progress = { normalizedValueState.value },
                    isWaving = isWaving,
                    gapSize = {
                        val amp = animatedAmplitudeState.value
                        2f * dynamicGapSize.value * (1.0f + 0.1573f * amp * amp)
                    },
                    color = activeTrackColor,
                    trackColor = inactiveTrackColor,
                    stroke = stroke,
                    stopSize = 3.dp,
                    wavelength = wavelength,
                    waveSpeed = waveSpeed,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = trackEdgePadding.coerceAtLeast(0.dp))
                )
            } else {
                Spacer(modifier = Modifier.fillMaxWidth().height(containerHeight))
            }

            Canvas(modifier = Modifier.fillMaxSize()) {
                if (!isVisible) return@Canvas
                val edgePaddingPx = trackEdgePaddingPx.coerceIn(0f, size.width / 2f)
                val trackStart = edgePaddingPx
                val trackEnd = size.width - edgePaddingPx
                val trackWidth = (trackEnd - trackStart).coerceAtLeast(0f)
                val thumbY = size.height / 2
                val renderedProgress = normalizedValueState.value
                val interactionFraction = thumbInteractionFractionState.value

                fun lerp(start: Float, stop: Float, fraction: Float): Float {
                    return start + (stop - start) * fraction
                }

                val currentWidth = lerp(thumbRadiusPx * 2f, strokeWidthPx * 1.2f, interactionFraction)
                val currentHeight = lerp(thumbRadiusPx * 2f, thumbLineHeightPx, interactionFraction)
                val rawThumbX = trackStart + (trackWidth * renderedProgress)
                val minThumbCenter = (currentWidth / 2f).coerceAtMost(size.width / 2f)
                val maxThumbCenter = (size.width - currentWidth / 2f).coerceAtLeast(minThumbCenter)
                val thumbX = rawThumbX.coerceIn(minThumbCenter, maxThumbCenter)

                drawRoundRect(
                    color = thumbColor,
                    topLeft = Offset(
                        thumbX - currentWidth / 2f,
                        thumbY - currentHeight / 2f
                    ),
                    size = Size(currentWidth, currentHeight),
                    cornerRadius = CornerRadius(currentWidth / 2f)
                )
            }
        }
    }
}
