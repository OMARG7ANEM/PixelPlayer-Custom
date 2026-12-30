package com.pixel.player.presentation.components.player

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pixel.player.R
import com.pixel.player.data.model.Lyrics
import com.pixel.player.data.model.Song
import com.pixel.player.presentation.components.LocalMaterialTheme
import com.pixel.player.presentation.components.SmartImage
import com.pixel.player.presentation.utils.LocalPowerSaveMode
import com.pixel.player.ui.theme.LocalAnimationSpeed
import com.pixel.player.ui.theme.RoundedSans
import com.pixel.player.utils.formatDuration
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

/**
 * Interactive Vinyl Turntable Standby Stage optimized for phones & tablets (landscape + portrait).
 *
 * - Continuous playing state: spinning pressed vinyl disc with fine concentric micro-grooves,
 *   diagonal studio sheen, rotating circular album-art label, and a sleek white tonearm resting
 *   gracefully on the grooves. Right/bottom pane shows clean song metadata, live synced lyrics
 *   with soft vertical edge fade, Favorite heart, and frameless transport controls.
 * - Interactive CD scrubbing: pressing & swiping the disc smoothly lifts/pivots the white tonearm
 *   and reveals a concentric curved progress arc right beside the CD's lower-right rim (hidden
 *   during normal playback). Scrubbing rotates the vinyl 1:1 under the finger, updates the curved
 *   progress arc and live lyrics in real time, and commits the seek smoothly on release.
 * - Left/Top (Vinyl) and Right/Bottom (Lyrics & Controls) panes wrap cleanly with [AdjustablePane]
 *   so the user can move and resize each side completely independently.
 */
@Composable
internal fun VinylStandbyStage(
    song: Song,
    lyrics: Lyrics?,
    isPlaying: Boolean,
    isFavorite: Boolean,
    progressFraction: Float,
    displayedPositionMs: Long,
    totalDuration: Long,
    clockEpochMs: Long,
    showLyrics: Boolean,
    showDate: Boolean,
    showPlaybackBar: Boolean,
    isLandscape: Boolean,
    isCompactHeight: Boolean,
    isTablet: Boolean,
    primaryAccent: Color,
    primaryText: Color,
    secondaryText: Color,
    canvasBackground: Color,
    isAdjustMode: Boolean,
    adjustTarget: StandbyAdjustTarget,
    leftPaneTransform: StandbyPaneTransform,
    rightPaneTransform: StandbyPaneTransform,
    maxOffsetXPx: Float,
    maxOffsetYPx: Float,
    onSelectAdjustTarget: (StandbyAdjustTarget) -> Unit,
    onTransformLeft: (dx: Float, dy: Float, zoom: Float) -> Unit,
    onTransformRight: (dx: Float, dy: Float, zoom: Float) -> Unit,
    onPlayPause: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onSeek: (Long) -> Unit,
    onFavoriteToggle: () -> Unit,
    safeTopPadding: Dp = 12.dp,
    safeBottomPadding: Dp = 14.dp,
    safeEndPadding: Dp = 20.dp,
    modifier: Modifier = Modifier,
) {
    val colorScheme = LocalMaterialTheme.current
    val animationSpeed = LocalAnimationSpeed.current
    val isPowerSaveMode = LocalPowerSaveMode.current
    val haptic = LocalHapticFeedback.current

    var discRotationDeg by remember { mutableFloatStateOf(0f) }
    var isScrubbingCd by remember { mutableStateOf(false) }
    var showArcAfterRelease by remember { mutableStateOf(false) }
    var scrubPositionMs by remember { mutableLongStateOf(displayedPositionMs) }

    val latestDisplayedPos by rememberUpdatedState(displayedPositionMs)
    val latestDuration by rememberUpdatedState(totalDuration)
    val latestOnSeek by rememberUpdatedState(onSeek)

    // Smooth 144 Hz (or half-rate in Power Save) vinyl spin; suspends completely when paused (0 wakeups).
    LaunchedEffect(isPlaying, isScrubbingCd, isPowerSaveMode) {
        if (!isPlaying || isScrubbingCd) return@LaunchedEffect
        var lastNanos = Long.MIN_VALUE
        var skipFrame = false
        while (isActive) {
            withFrameNanos { nanos ->
                if (isPowerSaveMode) {
                    skipFrame = !skipFrame
                    if (skipFrame) return@withFrameNanos
                }
                val dt = if (lastNanos == Long.MIN_VALUE) 0.016f
                else ((nanos - lastNanos) / 1_000_000_000f).coerceIn(0.004f, 0.05f)
                lastNanos = nanos
                // Calm authentic 33 RPM aesthetic (~18 deg/sec -> 20s per full revolution).
                discRotationDeg = (discRotationDeg + dt * 18f) % 360f
            }
        }
    }

    // Hold the curved progress arc briefly (~320 ms) after finger release, then fade out cleanly.
    LaunchedEffect(isScrubbingCd) {
        if (isScrubbingCd) {
            showArcAfterRelease = true
        } else if (showArcAfterRelease) {
            delay(320L)
            showArcAfterRelease = false
        }
    }

    val effectivePositionMs = if (isScrubbingCd) scrubPositionMs else displayedPositionMs
    val effectiveProgress = if (totalDuration > 0L) {
        (effectivePositionMs.toFloat() / totalDuration.toFloat()).coerceIn(0f, 1f)
    } else {
        progressFraction.coerceIn(0f, 1f)
    }

    // Curved arc beside CD appears ONLY while pressing/swiping the CD to seek backward/forward.
    val arcAlpha by animateFloatAsState(
        targetValue = if (isScrubbingCd || showArcAfterRelease) 1f else 0f,
        animationSpec = tween(
            durationMillis = animationSpeed.scaledDuration(if (isScrubbingCd) 140 else 280),
            easing = FastOutSlowInEasing
        ),
        label = "vinylScrubArcAlpha"
    )

    // White tonearm angle smoothly glides between:
    // - Playing continuously (Photo 1): angled gracefully onto the middle vinyl grooves, tracking progress.
    // - Pressing/swiping CD (Photo 2): straightens vertically onto the inner groove edge while lifting.
    // - Paused: swings calmly outward toward the outer vinyl rim.
    val targetTonearmAngleDeg = when {
        isScrubbingCd -> 0f
        !isPlaying -> -22f
        else -> -12f - effectiveProgress * 4f
    }
    val tonearmAngleDeg by animateFloatAsState(
        targetValue = targetTonearmAngleDeg,
        animationSpec = spring(
            dampingRatio = 0.78f,
            stiffness = animationSpeed.scaledStiffness(Spring.StiffnessMediumLow)
        ),
        label = "vinylTonearmAngle"
    )
    val tonearmLift by animateFloatAsState(
        targetValue = if (isScrubbingCd || !isPlaying) 1f else 0f,
        animationSpec = tween(animationSpeed.scaledDuration(220)),
        label = "vinylTonearmLift"
    )

    // Warm translucent vinyl tint harmonizing seamlessly with the album surface & user canvas.
    val vinylBaseColor = remember(canvasBackground, colorScheme.primaryContainer) {
        val warmDisc = lerp(Color(0xFF5D5342), colorScheme.primaryContainer, 0.32f)
        lerp(warmDisc, canvasBackground, 0.16f)
    }

    val discScrubModifier = Modifier.pointerInput(totalDuration, isAdjustMode) {
        if (isAdjustMode) return@pointerInput
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val center = Offset(size.width / 2f, size.height / 2f)
            val minDim = minOf(size.width, size.height).coerceAtLeast(1).toFloat()
            val distFromCenter = hypot(down.position.x - center.x, down.position.y - center.y)
            val maxHitRadius = minDim * 0.56f
            if (distFromCenter > maxHitRadius) return@awaitEachGesture

            var lastAngle = atan2(down.position.y - center.y, down.position.x - center.x)
            var currentScrub = latestDisplayedPos
            var didMove = false
            scrubPositionMs = currentScrub
            isScrubbingCd = true
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)

            try {
                while (true) {
                    val event = awaitPointerEvent()
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    if (!change.pressed) break

                    val delta = change.positionChange()
                    if (abs(delta.x) > 0.5f || abs(delta.y) > 0.5f) {
                        val newAngle = atan2(change.position.y - center.y, change.position.x - center.x)
                        var dRad = newAngle - lastAngle
                        while (dRad > PI) dRad -= (2.0 * PI).toFloat()
                        while (dRad < -PI) dRad += (2.0 * PI).toFloat()
                        lastAngle = newAngle

                        val distNow = hypot(change.position.x - center.x, change.position.y - center.y)
                        // Use true angular turntable rotation on the disc, falling back smoothly to
                        // vertical swipe if the finger passes right through the spindle center.
                        val effectiveDeg = if (distNow > minDim * 0.08f) {
                            (dRad * 180f / PI.toFloat()).coerceIn(-45f, 45f)
                        } else {
                            (delta.y / minDim * 140f).coerceIn(-45f, 45f)
                        }

                        if (abs(effectiveDeg) > 0.15f) {
                            didMove = true
                            change.consume()
                            discRotationDeg = (discRotationDeg + effectiveDeg) % 360f
                            val dur = latestDuration
                            if (dur > 0L) {
                                // Smooth scrub scaling: 90 deg sweep covers ~35% of short songs or
                                // up to ~75s on long recordings so both songs and long talks feel precise.
                                val msPer90Deg = (dur * 0.35f).coerceIn(15_000f, 75_000f)
                                val deltaMs = (effectiveDeg / 90f * msPer90Deg).toLong()
                                currentScrub = (currentScrub + deltaMs).coerceIn(0L, dur)
                                scrubPositionMs = currentScrub
                            }
                        }
                    }
                }
            } finally {
                isScrubbingCd = false
                if (didMove && latestDuration > 0L) {
                    latestOnSeek(currentScrub)
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                }
            }
        }
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val stageW = maxWidth
        val stageH = maxHeight

        if (isLandscape) {
            val discDiameter = minOf(
                stageH * 1.12f,
                stageW * if (isTablet) 0.60f else 0.56f
            ).coerceIn(220.dp, 720.dp)
            val leftOffsetCrop = -discDiameter * 0.24f

            Row(
                modifier = Modifier.fillMaxSize(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // LEFT PANE: Oversized Vinyl Turntable CD + Tonearm + Scrub Progress Arc
                AdjustableStandbyPane(
                    label = stringResource(R.string.visualizer_adjust_part_left),
                    paneTarget = StandbyAdjustTarget.LEFT,
                    isAdjustMode = isAdjustMode,
                    activeTarget = adjustTarget,
                    transform = leftPaneTransform,
                    accentColor = primaryAccent,
                    maxOffsetXPx = maxOffsetXPx,
                    maxOffsetYPx = maxOffsetYPx,
                    onSelectTarget = onSelectAdjustTarget,
                    onTransform = onTransformLeft,
                    modifier = Modifier
                        .weight(if (isTablet) 0.48f else 0.47f)
                        .fillMaxHeight(),
                    contentAlignment = Alignment.CenterStart
                ) {
                    VinylTurntableVisual(
                        artworkUri = song.albumArtUriString,
                        title = song.title,
                        discDiameter = discDiameter,
                        discRotationDegProvider = { discRotationDeg },
                        tonearmAngleDegProvider = { tonearmAngleDeg },
                        tonearmLiftProvider = { tonearmLift },
                        progressProvider = { effectiveProgress },
                        arcAlphaProvider = { arcAlpha },
                        vinylBaseColor = vinylBaseColor,
                        isTablet = isTablet,
                        scrubModifier = discScrubModifier,
                        modifier = Modifier.offset(x = leftOffsetCrop)
                    )
                }

                // RIGHT PANE: Song Header + Synced Live Lyrics + Clean Floating Controls
                AdjustableStandbyPane(
                    label = stringResource(R.string.visualizer_adjust_part_right),
                    paneTarget = StandbyAdjustTarget.RIGHT,
                    isAdjustMode = isAdjustMode,
                    activeTarget = adjustTarget,
                    transform = rightPaneTransform,
                    accentColor = primaryAccent,
                    maxOffsetXPx = maxOffsetXPx,
                    maxOffsetYPx = maxOffsetYPx,
                    onSelectTarget = onSelectAdjustTarget,
                    onTransform = onTransformRight,
                    modifier = Modifier
                        .weight(if (isTablet) 0.52f else 0.53f)
                        .fillMaxHeight()
                        .padding(
                            start = if (isTablet) 24.dp else 14.dp,
                            end = maxOf(safeEndPadding, if (isTablet) 36.dp else 22.dp),
                            top = maxOf(safeTopPadding, if (isCompactHeight) 18.dp else 36.dp),
                            bottom = maxOf(safeBottomPadding, if (isCompactHeight) 12.dp else 24.dp)
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    VinylRightInfoLyricsColumn(
                        song = song,
                        lyrics = lyrics,
                        isPlaying = isPlaying,
                        isFavorite = isFavorite,
                        effectivePositionMs = effectivePositionMs,
                        totalDuration = totalDuration,
                        isScrubbingCd = isScrubbingCd,
                        clockEpochMs = clockEpochMs,
                        showLyrics = showLyrics,
                        showDate = showDate,
                        showPlaybackBar = showPlaybackBar,
                        isCompact = isCompactHeight,
                        isTablet = isTablet,
                        primaryAccent = primaryAccent,
                        primaryText = primaryText,
                        secondaryText = secondaryText,
                        onPlayPause = onPlayPause,
                        onPrevious = onPrevious,
                        onNext = onNext,
                        onSeek = onSeek,
                        onFavoriteToggle = onFavoriteToggle,
                    )
                }
            }
        } else {
            // PORTRAIT (Phone & Tablet vertical): Top Vinyl Turntable + Bottom Lyrics & Controls
            val discDiameter = minOf(stageW * 0.84f, stageH * 0.44f).coerceIn(220.dp, 460.dp)

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(
                        start = if (isTablet) 40.dp else 20.dp,
                        end = if (isTablet) 40.dp else 20.dp,
                        top = safeTopPadding,
                        bottom = safeBottomPadding
                    ),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // TOP PANE: Spinning Vinyl Turntable
                AdjustableStandbyPane(
                    label = stringResource(R.string.visualizer_adjust_part_top),
                    paneTarget = StandbyAdjustTarget.LEFT,
                    isAdjustMode = isAdjustMode,
                    activeTarget = adjustTarget,
                    transform = leftPaneTransform,
                    accentColor = primaryAccent,
                    maxOffsetXPx = maxOffsetXPx,
                    maxOffsetYPx = maxOffsetYPx,
                    onSelectTarget = onSelectAdjustTarget,
                    onTransform = onTransformLeft,
                    modifier = Modifier
                        .weight(0.46f)
                        .fillMaxWidth()
                        .padding(top = 36.dp),
                    contentAlignment = Alignment.Center
                ) {
                    VinylTurntableVisual(
                        artworkUri = song.albumArtUriString,
                        title = song.title,
                        discDiameter = discDiameter,
                        discRotationDegProvider = { discRotationDeg },
                        tonearmAngleDegProvider = { tonearmAngleDeg },
                        tonearmLiftProvider = { tonearmLift },
                        progressProvider = { effectiveProgress },
                        arcAlphaProvider = { arcAlpha },
                        vinylBaseColor = vinylBaseColor,
                        isTablet = isTablet,
                        scrubModifier = discScrubModifier,
                    )
                }

                // BOTTOM PANE: Song Header + Synced Live Lyrics + Clean Controls
                AdjustableStandbyPane(
                    label = stringResource(R.string.visualizer_adjust_part_bottom),
                    paneTarget = StandbyAdjustTarget.RIGHT,
                    isAdjustMode = isAdjustMode,
                    activeTarget = adjustTarget,
                    transform = rightPaneTransform,
                    accentColor = primaryAccent,
                    maxOffsetXPx = maxOffsetXPx,
                    maxOffsetYPx = maxOffsetYPx,
                    onSelectTarget = onSelectAdjustTarget,
                    onTransform = onTransformRight,
                    modifier = Modifier
                        .weight(0.54f)
                        .fillMaxWidth()
                        .padding(top = 8.dp, bottom = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    VinylRightInfoLyricsColumn(
                        song = song,
                        lyrics = lyrics,
                        isPlaying = isPlaying,
                        isFavorite = isFavorite,
                        effectivePositionMs = effectivePositionMs,
                        totalDuration = totalDuration,
                        isScrubbingCd = isScrubbingCd,
                        clockEpochMs = clockEpochMs,
                        showLyrics = showLyrics,
                        showDate = showDate,
                        showPlaybackBar = showPlaybackBar,
                        isCompact = stageH < 680.dp,
                        isTablet = isTablet,
                        primaryAccent = primaryAccent,
                        primaryText = primaryText,
                        secondaryText = secondaryText,
                        onPlayPause = onPlayPause,
                        onPrevious = onPrevious,
                        onNext = onNext,
                        onSeek = onSeek,
                        onFavoriteToggle = onFavoriteToggle,
                    )
                }
            }
        }
    }
}

@Composable
private fun VinylTurntableVisual(
    artworkUri: String?,
    title: String,
    discDiameter: Dp,
    discRotationDegProvider: () -> Float,
    tonearmAngleDegProvider: () -> Float,
    tonearmLiftProvider: () -> Float,
    progressProvider: () -> Float,
    arcAlphaProvider: () -> Float,
    vinylBaseColor: Color,
    isTablet: Boolean,
    scrubModifier: Modifier,
    modifier: Modifier = Modifier,
) {
    val labelDiameter = discDiameter * 0.56f
    val containerSize = discDiameter + 34.dp

    Box(
        modifier = modifier
            .requiredSize(containerSize)
            .then(scrubModifier),
        contentAlignment = Alignment.Center
    ) {
        // 1. Pressed vinyl record platter (static GPU-cached grooves + anisotropic studio sheen + shadow)
        Box(
            modifier = Modifier
                .requiredSize(discDiameter)
                .drawWithCache {
                    val radius = size.minDimension / 2f
                    val center = Offset(size.width / 2f, size.height / 2f)
                    val innerRadius = radius * 0.565f

                    val shadowBrush = Brush.radialGradient(
                        0.80f to Color.Black.copy(alpha = 0.42f),
                        0.96f to Color.Black.copy(alpha = 0.24f),
                        1.0f to Color.Transparent,
                        center = Offset(center.x + 6f, center.y + 8f),
                        radius = radius * 1.04f
                    )
                    val platterBrush = Brush.radialGradient(
                        0.50f to vinylBaseColor.copy(alpha = 0.96f),
                        0.86f to lerp(vinylBaseColor, Color.Black, 0.14f),
                        0.98f to lerp(vinylBaseColor, Color.White, 0.12f),
                        1.0f to lerp(vinylBaseColor, Color.White, 0.26f),
                        center = center,
                        radius = radius
                    )
                    val sheenBrush = Brush.sweepGradient(
                        0.00f to Color.White.copy(alpha = 0.02f),
                        0.12f to Color.White.copy(alpha = 0.14f),
                        0.22f to Color.White.copy(alpha = 0.02f),
                        0.48f to Color.Black.copy(alpha = 0.10f),
                        0.62f to Color.White.copy(alpha = 0.16f),
                        0.74f to Color.White.copy(alpha = 0.02f),
                        0.92f to Color.Black.copy(alpha = 0.08f),
                        1.00f to Color.White.copy(alpha = 0.02f),
                        center = center
                    )

                    onDrawBehind {
                        // Subtle drop shadow under the vinyl platter
                        drawCircle(
                            brush = shadowBrush,
                            radius = radius * 1.04f,
                            center = Offset(center.x + 6f, center.y + 8f)
                        )
                        // Vinyl disc body
                        drawCircle(brush = platterBrush, radius = radius, center = center)
                        // Anisotropic diagonal studio light sheen
                        drawCircle(brush = sheenBrush, radius = radius * 0.99f, center = center)

                        // Fine pressed concentric vinyl micro-grooves
                        val grooveCount = 26
                        val bandSpan = (radius * 0.965f) - (innerRadius + 3f)
                        for (i in 0 until grooveCount) {
                            val frac = i.toFloat() / grooveCount
                            val r = innerRadius + 3f + bandSpan * frac
                            val isHighlight = i % 3 == 0
                            drawCircle(
                                color = if (isHighlight) {
                                    Color.White.copy(alpha = 0.09f)
                                } else {
                                    Color.Black.copy(alpha = 0.13f)
                                },
                                radius = r,
                                center = center,
                                style = Stroke(width = if (isHighlight) 1.1f else 1.4f)
                            )
                        }

                        // Thin luminous outer edge rim highlight (exact match to photos)
                        drawCircle(
                            color = Color.White.copy(alpha = 0.24f),
                            radius = radius - 1.5f,
                            center = center,
                            style = Stroke(width = 2.6f)
                        )
                        // Clean inner dark frame ring around the center artwork label
                        drawCircle(
                            color = Color.Black.copy(alpha = 0.34f),
                            radius = innerRadius + 1.5f,
                            center = center,
                            style = Stroke(width = 3.2f)
                        )
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            // 2. Spinning circular Album Art center label (GPU rotationZ only -> 0 recompositions)
            SmartImage(
                model = artworkUri,
                contentDescription = title,
                shape = CircleShape,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(labelDiameter)
                    .graphicsLayer {
                        rotationZ = discRotationDegProvider()
                    }
            )
        }

        // 3. Concentric curved progress arc beside the CD's lower-right rim (ONLY visible while seeking!)
        Canvas(modifier = Modifier.fillMaxSize()) {
            val alpha = arcAlphaProvider()
            if (alpha <= 0.005f) return@Canvas

            val center = Offset(size.width / 2f, size.height / 2f)
            val discRadius = discDiameter.toPx() / 2f
            val arcRadius = discRadius + 11.dp.toPx()
            val arcTopLeft = Offset(center.x - arcRadius, center.y - arcRadius)
            val arcSize = Size(arcRadius * 2f, arcRadius * 2f)

            // Exact lower-right curved arc matching Photo 2 (16 deg to 70 deg, 54 deg sweep).
            val startAngle = 18f
            val totalSweep = 52f
            val trackWidth = (if (isTablet) 4.2.dp else 3.4.dp).toPx()
            val activeWidth = (if (isTablet) 5.2.dp else 4.2.dp).toPx()

            drawArc(
                color = Color.White.copy(alpha = 0.24f * alpha),
                startAngle = startAngle,
                sweepAngle = totalSweep,
                useCenter = false,
                topLeft = arcTopLeft,
                size = arcSize,
                style = Stroke(width = trackWidth, cap = StrokeCap.Round)
            )
            val progressSweep = (totalSweep * progressProvider().coerceIn(0.02f, 1f))
            drawArc(
                color = Color.White.copy(alpha = 0.96f * alpha),
                startAngle = startAngle,
                sweepAngle = progressSweep,
                useCenter = false,
                topLeft = arcTopLeft,
                size = arcSize,
                style = Stroke(width = activeWidth, cap = StrokeCap.Round)
            )
        }

        // 4. Sleek white turntable tonearm + rounded pill stylus head (smooth animated pivot!)
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(size.width / 2f, size.height / 2f)
            val discRadius = discDiameter.toPx() / 2f
            val angleDeg = tonearmAngleDegProvider()
            val lift = tonearmLiftProvider()

            // Pivot positioned cleanly at the top-right edge of the platter (matching Photos 1 & 2)
            val pivot = Offset(
                x = center.x + discRadius * 0.68f,
                y = center.y - discRadius * 1.04f
            )
            val armLength = discRadius * 1.06f
            val bendY = pivot.y + armLength * 0.64f
            val tipX = pivot.x - discRadius * 0.12f
            val tipY = pivot.y + armLength
            val armStroke = (if (isTablet) 7.dp else 5.2.dp).toPx()
            val headWidth = (if (isTablet) 16.dp else 12.5.dp).toPx()
            val headHeight = (if (isTablet) 34.dp else 26.dp).toPx()

            val armPath = Path().apply {
                moveTo(pivot.x, pivot.y - 24f)
                lineTo(pivot.x, bendY)
                quadraticTo(
                    pivot.x,
                    bendY + armLength * 0.16f,
                    tipX,
                    tipY - headHeight * 0.35f
                )
            }

            rotate(degrees = angleDeg, pivot = pivot) {
                // Soft shadow beneath tonearm (deepens slightly as needle lifts during scrub)
                val shadowDx = (3.5f + lift * 4.5f) * density
                val shadowDy = (4.5f + lift * 5.0f) * density
                drawPath(
                    path = armPath,
                    color = Color.Black.copy(alpha = 0.22f - lift * 0.04f),
                    style = Stroke(width = armStroke * 1.25f, cap = StrokeCap.Round)
                )
                // Main crisp white arm shaft
                drawPath(
                    path = armPath,
                    color = Color.White.copy(alpha = 0.96f),
                    style = Stroke(width = armStroke, cap = StrokeCap.Round)
                )

                // Rounded pill stylus cartridge head aligned along the lower arm tangent
                val headCenter = Offset(tipX, tipY)
                rotate(degrees = 18f, pivot = headCenter) {
                    // Stylus drop shadow
                    drawRoundRect(
                        color = Color.Black.copy(alpha = 0.26f),
                        topLeft = Offset(
                            headCenter.x - headWidth / 2f + shadowDx * 0.45f,
                            headCenter.y - headHeight / 2f + shadowDy * 0.45f
                        ),
                        size = Size(headWidth, headHeight),
                        cornerRadius = CornerRadius(headWidth / 2f, headWidth / 2f)
                    )
                    // White pill stylus cartridge
                    drawRoundRect(
                        color = Color.White,
                        topLeft = Offset(headCenter.x - headWidth / 2f, headCenter.y - headHeight / 2f),
                        size = Size(headWidth, headHeight),
                        cornerRadius = CornerRadius(headWidth / 2f, headWidth / 2f)
                    )
                }
            }
        }
    }
}

@Composable
private fun VinylRightInfoLyricsColumn(
    song: Song,
    lyrics: Lyrics?,
    isPlaying: Boolean,
    isFavorite: Boolean,
    effectivePositionMs: Long,
    totalDuration: Long,
    isScrubbingCd: Boolean,
    clockEpochMs: Long,
    showLyrics: Boolean,
    showDate: Boolean,
    showPlaybackBar: Boolean,
    isCompact: Boolean,
    isTablet: Boolean,
    primaryAccent: Color,
    primaryText: Color,
    secondaryText: Color,
    onPlayPause: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onSeek: (Long) -> Unit,
    onFavoriteToggle: () -> Unit,
) {
    val animationSpeed = LocalAnimationSpeed.current
    val titleIsRtl = remember(song.title) { containsRtlCharacters(song.title) }
    val artistIsRtl = remember(song.displayArtist) { containsRtlCharacters(song.displayArtist) }

    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        // 1. Clean Editorial Track Title & Artist Header (exact match to Photos 1 & 2)
        Column(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = song.title,
                style = when {
                    isTablet -> MaterialTheme.typography.headlineSmall.copy(fontSize = 26.sp)
                    isCompact -> MaterialTheme.typography.titleMedium.copy(fontSize = 19.sp)
                    else -> MaterialTheme.typography.titleLarge.copy(fontSize = 22.sp)
                },
                fontFamily = RoundedSans,
                fontWeight = FontWeight.Bold,
                color = primaryText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = if (titleIsRtl) TextAlign.End else TextAlign.Start,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(if (isCompact) 2.dp else 4.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = song.displayArtist,
                    style = when {
                        isTablet -> MaterialTheme.typography.titleMedium
                        isCompact -> MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp)
                        else -> MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp)
                    },
                    fontFamily = RoundedSans,
                    color = secondaryText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = if (artistIsRtl) TextAlign.End else TextAlign.Start,
                    modifier = Modifier.weight(1f)
                )
                // Show crisp live timestamp pill ONLY while actively scrubbing the CD
                if (isScrubbingCd && totalDuration > 0L) {
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = "${formatDuration(effectivePositionMs)} / ${formatDuration(totalDuration)}",
                        style = MaterialTheme.typography.labelMedium,
                        fontFamily = RoundedSans,
                        fontWeight = FontWeight.SemiBold,
                        color = primaryText.copy(alpha = 0.86f),
                        maxLines = 1
                    )
                }
            }
        }

        // 2. Center Live Synced Lyrics with Soft Vertical Edge Fade (or clean calm clock fallback)
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(vertical = if (isCompact) 6.dp else 14.dp),
            contentAlignment = Alignment.Center
        ) {
            val syncedLines = lyrics?.synced?.takeIf { it.isNotEmpty() }
            val plainLines = lyrics?.plain?.filter { it.isNotBlank() }?.takeIf { it.isNotEmpty() }

            when {
                showLyrics && syncedLines != null -> {
                    VinylSyncedLyricsStream(
                        syncedLines = syncedLines,
                        positionMs = effectivePositionMs,
                        isCompact = isCompact,
                        isTablet = isTablet,
                        primaryText = primaryText,
                        onLineClick = { targetMs -> onSeek(targetMs) }
                    )
                }

                showLyrics && plainLines != null -> {
                    VinylPlainLyricsStream(
                        lines = plainLines,
                        isCompact = isCompact,
                        isTablet = isTablet,
                        primaryText = primaryText,
                    )
                }

                else -> {
                    // Calm fallback when the track has no lyrics (or lyrics toggled off):
                    // minimalist standby clock + date so the right pane always looks purposeful.
                    StandbyClockBlock(
                        clockEpochMs = clockEpochMs,
                        clockStyle = StandbyClockStyle.MINIMAL,
                        showDate = showDate,
                        isCompact = isCompact,
                        isLandscape = !isCompact,
                        primaryText = primaryText.copy(alpha = 0.88f),
                        accentColor = primaryAccent,
                        secondaryText = secondaryText,
                    )
                }
            }
        }

        // 3. Bottom Frameless Minimalist Controls (Heart on left · Rewind / Play-Pause / Forward on right)
        if (showPlaybackBar) {
            val heartSize = when {
                isTablet -> 32.dp
                isCompact -> 25.dp
                else -> 28.dp
            }
            val skipSize = when {
                isTablet -> 38.dp
                isCompact -> 30.dp
                else -> 34.dp
            }
            val playSize = when {
                isTablet -> 44.dp
                isCompact -> 34.dp
                else -> 38.dp
            }
            val btnBox = when {
                isTablet -> 54.dp
                isCompact -> 44.dp
                else -> 48.dp
            }

            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onFavoriteToggle,
                        modifier = Modifier.size(btnBox)
                    ) {
                        Icon(
                            imageVector = if (isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                            contentDescription = stringResource(R.string.cd_favorite),
                            tint = if (isFavorite) primaryAccent else primaryText.copy(alpha = 0.72f),
                            modifier = Modifier.size(heartSize)
                        )
                    }

                    Spacer(Modifier.weight(1f))

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(if (isTablet) 18.dp else 10.dp)
                    ) {
                        IconButton(
                            onClick = onPrevious,
                            modifier = Modifier.size(btnBox)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.FastRewind,
                                contentDescription = stringResource(R.string.previous_track),
                                tint = primaryText.copy(alpha = 0.92f),
                                modifier = Modifier.size(skipSize)
                            )
                        }

                        IconButton(
                            onClick = onPlayPause,
                            modifier = Modifier.size(btnBox + 6.dp)
                        ) {
                            AnimatedContent(
                                targetState = isPlaying,
                                transitionSpec = {
                                    val dur = animationSpeed.scaledDuration(140)
                                    fadeIn(tween(dur)) togetherWith fadeOut(tween(dur))
                                },
                                label = "vinylPlayPauseIcon"
                            ) { playing ->
                                Icon(
                                    imageVector = if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                    contentDescription = stringResource(
                                        if (playing) R.string.cd_pause else R.string.cd_play
                                    ),
                                    tint = primaryText,
                                    modifier = Modifier.size(playSize)
                                )
                            }
                        }

                        IconButton(
                            onClick = onNext,
                            modifier = Modifier.size(btnBox)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.FastForward,
                                contentDescription = stringResource(R.string.next_track),
                                tint = primaryText.copy(alpha = 0.92f),
                                modifier = Modifier.size(skipSize)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun VinylSyncedLyricsStream(
    syncedLines: List<com.pixel.player.data.model.SyncedLine>,
    positionMs: Long,
    isCompact: Boolean,
    isTablet: Boolean,
    primaryText: Color,
    onLineClick: (Long) -> Unit,
) {
    val listState = rememberLazyListState()
    val density = LocalDensity.current

    val activeIndex = remember(syncedLines, positionMs) {
        var idx = -1
        for (i in syncedLines.indices) {
            if (syncedLines[i].time <= positionMs + 120L) {
                idx = i
            } else {
                break
            }
        }
        idx.coerceAtLeast(0)
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val viewportHeightPx = with(density) { maxHeight.roundToPx() }

        LaunchedEffect(activeIndex, viewportHeightPx) {
            if (activeIndex in syncedLines.indices) {
                val centerOffset = -(viewportHeightPx / 3).coerceAtLeast(24)
                runCatching {
                    listState.animateScrollToItem(index = activeIndex, scrollOffset = centerOffset)
                }
            }
        }

        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(vertical = if (isCompact) 28.dp else 44.dp),
            verticalArrangement = Arrangement.spacedBy(if (isTablet) 16.dp else if (isCompact) 10.dp else 14.dp),
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithContent {
                    drawContent()
                    drawRect(
                        brush = Brush.verticalGradient(
                            0.00f to Color.Transparent,
                            0.18f to Color.Black,
                            0.82f to Color.Black,
                            1.00f to Color.Transparent,
                        ),
                        blendMode = BlendMode.DstIn
                    )
                }
        ) {
            itemsIndexed(
                items = syncedLines,
                key = { index, item -> "${index}_${item.time}" }
            ) { index, line ->
                val distance = abs(index - activeIndex)
                val isActive = distance == 0
                val lineAlpha by animateFloatAsState(
                    targetValue = when (distance) {
                        0 -> 0.96f
                        1 -> 0.34f
                        else -> 0.16f
                    },
                    animationSpec = tween(220),
                    label = "vinylLyricAlpha"
                )
                val isRtlLine = remember(line.line) { containsRtlCharacters(line.line) }
                val activeFontSize = when {
                    isTablet -> 30.sp
                    isCompact -> 21.sp
                    else -> 24.sp
                }
                val inactiveFontSize = when {
                    isTablet -> 25.sp
                    isCompact -> 18.sp
                    else -> 21.sp
                }

                Text(
                    text = line.line.ifBlank { "···" },
                    fontSize = if (isActive) activeFontSize else inactiveFontSize,
                    lineHeight = ((if (isActive) activeFontSize.value else inactiveFontSize.value) * 1.32f).sp,
                    fontFamily = RoundedSans,
                    fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium,
                    color = primaryText.copy(alpha = lineAlpha),
                    textAlign = if (isRtlLine) TextAlign.End else TextAlign.Start,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = { onLineClick(line.time.toLong()) }
                        )
                )
            }
        }
    }
}

@Composable
private fun VinylPlainLyricsStream(
    lines: List<String>,
    isCompact: Boolean,
    isTablet: Boolean,
    primaryText: Color,
) {
    LazyColumn(
        contentPadding = PaddingValues(vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(if (isTablet) 14.dp else 10.dp),
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                drawRect(
                    brush = Brush.verticalGradient(
                        0.00f to Color.Transparent,
                        0.15f to Color.Black,
                        0.85f to Color.Black,
                        1.00f to Color.Transparent,
                    ),
                    blendMode = BlendMode.DstIn
                )
            }
    ) {
        itemsIndexed(items = lines, key = { index, _ -> index }) { _, line ->
            val isRtlLine = remember(line) { containsRtlCharacters(line) }
            val fontSize = when {
                isTablet -> 24.sp
                isCompact -> 17.sp
                else -> 20.sp
            }
            Text(
                text = line,
                fontSize = fontSize,
                lineHeight = (fontSize.value * 1.35f).sp,
                fontFamily = RoundedSans,
                fontWeight = FontWeight.Medium,
                color = primaryText.copy(alpha = 0.86f),
                textAlign = if (isRtlLine) TextAlign.End else TextAlign.Start,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

private fun containsRtlCharacters(text: String): Boolean {
    for (ch in text) {
        val dir = Character.getDirectionality(ch)
        if (dir == Character.DIRECTIONALITY_RIGHT_TO_LEFT ||
            dir == Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC
        ) {
            return true
        }
    }
    return false
}
