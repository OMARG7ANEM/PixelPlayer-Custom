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
 * - Continuous playing state: finely grooved satin-sheen vinyl platter fully framed vertically
 *   inside the screen borders (cropped gracefully only on the left edge in landscape), rotating
 *   circular album-art label, and a sleek white curved tonearm + pill stylus resting on the groove.
 * - Interactive CD scrubbing: pressing & swiping the disc smoothly pivots/lifts the white tonearm
 *   and reveals a concentric curved progress arc neatly beside the CD's lower-right rim, 100%
 *   inside the screen borders (hidden during normal playback). Scrubbing rotates the vinyl 1:1
 *   under the finger, updates the curved progress arc and live lyrics in real time, and seeks on
 *   release.
 * - Tapping the disc without dragging toggles the floating top controls cleanly without seeking.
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
    onStageTap: () -> Unit = {},
    safeTopPadding: Dp = 46.dp,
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
    val latestOnStageTap by rememberUpdatedState(onStageTap)

    // Power-friendly smooth vinyl spin (30 fps normal, 20 fps Power Save -> 0.6 deg/frame at
    // 18 deg/sec, visually silky while cutting Standby GPU & LTPO display draw by 75%+).
    // Suspends completely when paused (0 wakeups).
    LaunchedEffect(isPlaying, isScrubbingCd, isPowerSaveMode) {
        if (!isPlaying || isScrubbingCd) return@LaunchedEffect
        val minIntervalNanos = if (isPowerSaveMode) 50_000_000L else 33_000_000L
        var lastNanos = Long.MIN_VALUE
        while (isActive) {
            withFrameNanos { nanos ->
                if (lastNanos != Long.MIN_VALUE && nanos - lastNanos < minIntervalNanos - 2_000_000L) {
                    return@withFrameNanos
                }
                val dt = if (lastNanos == Long.MIN_VALUE) 0.033f
                else ((nanos - lastNanos) / 1_000_000_000f).coerceIn(0.01f, 0.08f)
                lastNanos = nanos
                // Calm authentic 33 RPM aesthetic (~18 deg/sec -> 20s per full revolution).
                discRotationDeg = (discRotationDeg + dt * 18f) % 360f
            }
        }
    }

    // Hold the curved progress arc briefly (~340 ms) after finger release, then fade out cleanly.
    LaunchedEffect(isScrubbingCd) {
        if (isScrubbingCd) {
            showArcAfterRelease = true
        } else if (showArcAfterRelease) {
            delay(340L)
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

    // Smooth white tonearm motion:
    // - Playing continuously: gracefully angled onto the middle grooves, subtly tracking progress.
    // - Pressing/swiping CD: straightens smoothly onto the inner groove edge with lifted shadow.
    // - Paused: parks calmly outward toward the outer rim.
    val targetTonearmAngleDeg = when {
        isScrubbingCd -> 1f
        !isPlaying -> -22f
        else -> -11f - effectiveProgress * 4.5f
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

    // Warm satin metallic-tinted vinyl matching the reference look & harmonizing with album tones.
    val vinylBaseColor = remember(canvasBackground, colorScheme.primaryContainer) {
        val warmDisc = lerp(Color(0xFF6B5F4C), colorScheme.primaryContainer, 0.26f)
        lerp(warmDisc, canvasBackground, 0.14f)
    }

    val discScrubModifier = Modifier.pointerInput(totalDuration, isAdjustMode) {
        if (isAdjustMode) return@pointerInput
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val center = Offset(size.width / 2f, size.height / 2f)
            val minDim = minOf(size.width, size.height).coerceAtLeast(1).toFloat()
            val distFromCenter = hypot(down.position.x - center.x, down.position.y - center.y)
            val maxHitRadius = minDim * 0.54f
            if (distFromCenter > maxHitRadius) return@awaitEachGesture

            var lastAngle = atan2(down.position.y - center.y, down.position.x - center.x)
            var currentScrub = latestDisplayedPos
            var didScrubMove = false
            var totalDragPx = 0f
            scrubPositionMs = currentScrub
            isScrubbingCd = true
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)

            try {
                while (true) {
                    val event = awaitPointerEvent()
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    if (!change.pressed) break

                    val delta = change.positionChange()
                    totalDragPx += hypot(delta.x, delta.y)
                    if (abs(delta.x) > 0.5f || abs(delta.y) > 0.5f) {
                        val newAngle = atan2(change.position.y - center.y, change.position.x - center.x)
                        var dRad = newAngle - lastAngle
                        while (dRad > PI) dRad -= (2.0 * PI).toFloat()
                        while (dRad < -PI) dRad += (2.0 * PI).toFloat()
                        lastAngle = newAngle

                        val distNow = hypot(change.position.x - center.x, change.position.y - center.y)
                        val effectiveDeg = if (distNow > minDim * 0.08f) {
                            (dRad * 180f / PI.toFloat()).coerceIn(-45f, 45f)
                        } else {
                            (delta.y / minDim * 140f).coerceIn(-45f, 45f)
                        }

                        if (abs(effectiveDeg) > 0.15f && totalDragPx > 10f) {
                            didScrubMove = true
                            change.consume()
                            discRotationDeg = (discRotationDeg + effectiveDeg) % 360f
                            val dur = latestDuration
                            if (dur > 0L) {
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
                if (didScrubMove && latestDuration > 0L) {
                    latestOnSeek(currentScrub)
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                } else if (totalDragPx <= 10f) {
                    // Quick tap on the CD toggles floating chrome instead of accidentally seeking.
                    latestOnStageTap()
                }
            }
        }
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val stageW = maxWidth
        val stageH = maxHeight

        if (isLandscape) {
            // Fit full vertical circle cleanly INSIDE top & bottom screen borders so the CD
            // shape and lower-right curved seekbar arc are 100% visible, cropped ONLY on the left.
            val discDiameter = minOf(
                stageH * 0.94f,
                stageW * if (isTablet) 0.56f else 0.52f
            ).coerceIn(210.dp, 620.dp)
            val leftOffsetCrop = -discDiameter * 0.22f

            Row(
                modifier = Modifier.fillMaxSize(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // LEFT PANE: Satin Pressed Vinyl Turntable CD + White Tonearm + Curved Seekbar Arc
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
                        .weight(if (isTablet) 0.46f else 0.45f)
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

                // RIGHT PANE: Song Header + Live Synced Lyrics + Always-Visible Minimalist Controls
                // Uses constant top clearance so floating top controls NEVER overlap the title
                // and NEVER cause a layout jump when they auto-hide after 5 seconds.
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
                        .weight(if (isTablet) 0.54f else 0.55f)
                        .fillMaxHeight()
                        .padding(
                            start = if (isTablet) 24.dp else 12.dp,
                            end = maxOf(safeEndPadding, if (isTablet) 36.dp else 22.dp),
                            top = safeTopPadding,
                            bottom = safeBottomPadding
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
            val discDiameter = minOf(stageW * 0.78f, stageH * 0.40f).coerceIn(200.dp, 420.dp)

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
                        .fillMaxWidth(),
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
                        .padding(top = 6.dp),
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
    val labelDiameter = discDiameter * 0.545f
    val arcGap = if (isTablet) 11.dp else 8.5.dp
    val containerSize = discDiameter + arcGap * 2 + 16.dp

    Box(
        modifier = modifier
            .requiredSize(containerSize)
            .then(scrubModifier),
        contentAlignment = Alignment.Center
    ) {
        // 1. Satin Pressed Vinyl Record Platter (100% GPU-cached via drawWithCache -> 0 frame allocs)
        Box(
            modifier = Modifier
                .requiredSize(discDiameter)
                .drawWithCache {
                    val radius = size.minDimension / 2f
                    val center = Offset(size.width / 2f, size.height / 2f)
                    val innerLabelRadius = radius * 0.545f
                    val innerBezelOuter = radius * 0.592f

                    // Soft ambient cast shadow under the platter
                    val shadowBrush = Brush.radialGradient(
                        0.78f to Color.Black.copy(alpha = 0.48f),
                        0.93f to Color.Black.copy(alpha = 0.24f),
                        1.00f to Color.Transparent,
                        center = Offset(center.x + 5f, center.y + 8f),
                        radius = radius * 1.05f
                    )
                    // Rich satin vinyl body gradient (slightly lighter satin center band, deeper rim)
                    val platterBrush = Brush.radialGradient(
                        0.50f to lerp(vinylBaseColor, Color.Black, 0.14f),
                        0.60f to vinylBaseColor.copy(alpha = 0.98f),
                        0.82f to lerp(vinylBaseColor, Color.Black, 0.08f),
                        0.95f to lerp(vinylBaseColor, Color.Black, 0.16f),
                        0.985f to lerp(vinylBaseColor, Color.White, 0.18f),
                        1.00f to lerp(vinylBaseColor, Color.White, 0.30f),
                        center = center,
                        radius = radius
                    )
                    // Authentic studio dual-cone anisotropic satin light sheen across the grooves
                    val sheenBrush = Brush.sweepGradient(
                        0.00f to Color.Black.copy(alpha = 0.06f),
                        0.10f to Color.White.copy(alpha = 0.18f),
                        0.17f to Color.White.copy(alpha = 0.09f),
                        0.28f to Color.Black.copy(alpha = 0.08f),
                        0.46f to Color.Black.copy(alpha = 0.12f),
                        0.59f to Color.White.copy(alpha = 0.20f),
                        0.67f to Color.White.copy(alpha = 0.09f),
                        0.80f to Color.Black.copy(alpha = 0.10f),
                        1.00f to Color.Black.copy(alpha = 0.06f),
                        center = center
                    )

                    onDrawBehind {
                        // Diffused drop shadow
                        drawCircle(
                            brush = shadowBrush,
                            radius = radius * 1.05f,
                            center = Offset(center.x + 5f, center.y + 8f)
                        )
                        // Vinyl platter body
                        drawCircle(brush = platterBrush, radius = radius, center = center)
                        // Brushed anisotropic satin sheen
                        drawCircle(brush = sheenBrush, radius = radius * 0.992f, center = center)

                        // Smooth recessed inner run-out groove band around the album art label
                        drawCircle(
                            color = lerp(vinylBaseColor, Color.White, 0.06f),
                            radius = (innerLabelRadius + innerBezelOuter) / 2f,
                            center = center,
                            style = Stroke(width = (innerBezelOuter - innerLabelRadius))
                        )

                        // 52 ultra-fine pressed concentric LP micro-grooves + natural track gap bands
                        val grooveCount = 52
                        val bandStart = innerBezelOuter + 1.5f
                        val bandEnd = radius * 0.968f
                        val bandSpan = (bandEnd - bandStart).coerceAtLeast(1f)
                        for (i in 0 until grooveCount) {
                            val frac = i.toFloat() / grooveCount
                            val r = bandStart + bandSpan * frac
                            // Two authentic wider LP track separator bands at ~36% and ~70%
                            val isTrackGap = i == 19 || i == 36
                            if (isTrackGap) {
                                drawCircle(
                                    color = Color.Black.copy(alpha = 0.22f),
                                    radius = r,
                                    center = center,
                                    style = Stroke(width = 2.0f)
                                )
                            } else {
                                val isHighlight = i % 2 == 0
                                drawCircle(
                                    color = if (isHighlight) {
                                        Color.White.copy(alpha = if (i % 6 == 0) 0.09f else 0.055f)
                                    } else {
                                        Color.Black.copy(alpha = if (i % 5 == 0) 0.14f else 0.09f)
                                    },
                                    radius = r,
                                    center = center,
                                    style = Stroke(width = if (isHighlight) 0.85f else 1.05f)
                                )
                            }
                        }

                        // Crisp beveled outer lip highlight (gives the unmistakable studio CD/LP finish)
                        drawCircle(
                            color = Color.White.copy(alpha = 0.28f),
                            radius = radius - 1.4f,
                            center = center,
                            style = Stroke(width = 2.4f)
                        )
                        drawCircle(
                            color = Color.Black.copy(alpha = 0.28f),
                            radius = radius - 3.6f,
                            center = center,
                            style = Stroke(width = 1.4f)
                        )
                        // Subtle recessed rim framing the circular center album artwork
                        drawCircle(
                            color = Color.Black.copy(alpha = 0.36f),
                            radius = innerLabelRadius + 1.2f,
                            center = center,
                            style = Stroke(width = 2.6f)
                        )
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            // 2. Rotating circular Album Art center label (GPU rotationZ only -> 0 recompositions)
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

        // 3. Concentric curved progress arc along the lower-right CD rim (100% INSIDE screen borders;
        //    appears ONLY while pressing/swiping the CD to seek backward/forward!)
        Canvas(modifier = Modifier.fillMaxSize()) {
            val alpha = arcAlphaProvider()
            if (alpha <= 0.005f) return@Canvas

            val center = Offset(size.width / 2f, size.height / 2f)
            val discRadius = discDiameter.toPx() / 2f
            val arcRadius = discRadius + arcGap.toPx()
            val arcTopLeft = Offset(center.x - arcRadius, center.y - arcRadius)
            val arcSize = Size(arcRadius * 2f, arcRadius * 2f)

            // 14 deg -> 58 deg (44 deg sweep): hugs the lower-right curve cleanly above the bottom edge.
            val startAngle = 14f
            val totalSweep = 44f
            val trackWidth = (if (isTablet) 4.4.dp else 3.4.dp).toPx()
            val activeWidth = (if (isTablet) 5.4.dp else 4.2.dp).toPx()

            drawArc(
                color = Color.White.copy(alpha = 0.25f * alpha),
                startAngle = startAngle,
                sweepAngle = totalSweep,
                useCenter = false,
                topLeft = arcTopLeft,
                size = arcSize,
                style = Stroke(width = trackWidth, cap = StrokeCap.Round)
            )
            val progressSweep = (totalSweep * progressProvider().coerceIn(0.03f, 1f))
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

        // 4. Crisp white curved turntable tonearm + plump rounded pill stylus head (reference proportions)
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(size.width / 2f, size.height / 2f)
            val discRadius = discDiameter.toPx() / 2f
            val angleDeg = tonearmAngleDegProvider()
            val lift = tonearmLiftProvider()

            // Pivot aligned cleanly near the upper-right edge so the shaft enters gracefully from the top
            val pivot = Offset(
                x = center.x + discRadius * 0.65f,
                y = center.y - discRadius * 1.00f
            )
            val armLength = discRadius * 1.00f
            val bendY = pivot.y + armLength * 0.62f
            val tipX = pivot.x - discRadius * 0.13f
            val tipY = pivot.y + armLength
            val armStroke = (if (isTablet) 8.2.dp else 5.8.dp).toPx()
            val headWidth = (if (isTablet) 18.5.dp else 14.0.dp).toPx()
            val headHeight = (if (isTablet) 38.dp else 29.dp).toPx()

            val armPath = Path().apply {
                moveTo(pivot.x, pivot.y - 36f)
                lineTo(pivot.x, bendY)
                quadraticTo(
                    pivot.x,
                    bendY + armLength * 0.17f,
                    tipX,
                    tipY - headHeight * 0.32f
                )
            }

            rotate(degrees = angleDeg, pivot = pivot) {
                val shadowDx = (3.0f + lift * 4.0f) * density
                val shadowDy = (4.0f + lift * 4.5f) * density
                // Soft tonearm shadow
                drawPath(
                    path = armPath,
                    color = Color.Black.copy(alpha = 0.22f - lift * 0.05f),
                    style = Stroke(width = armStroke * 1.28f, cap = StrokeCap.Round)
                )
                // Crisp matte-white tonearm shaft
                drawPath(
                    path = armPath,
                    color = Color(0xFFF6F6F6),
                    style = Stroke(width = armStroke, cap = StrokeCap.Round)
                )

                // Rounded white pill stylus cartridge aligned along the bent arm tip
                val headCenter = Offset(tipX, tipY)
                rotate(degrees = 19f, pivot = headCenter) {
                    drawRoundRect(
                        color = Color.Black.copy(alpha = 0.26f),
                        topLeft = Offset(
                            headCenter.x - headWidth / 2f + shadowDx * 0.45f,
                            headCenter.y - headHeight / 2f + shadowDy * 0.45f
                        ),
                        size = Size(headWidth, headHeight),
                        cornerRadius = CornerRadius(headWidth / 2f, headWidth / 2f)
                    )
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
        // 1. Editorial Track Title & Artist Header (always cleanly below floating top chrome)
        Column(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = song.title,
                style = when {
                    isTablet -> MaterialTheme.typography.headlineSmall.copy(fontSize = 26.sp)
                    isCompact -> MaterialTheme.typography.titleMedium.copy(fontSize = 18.sp)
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
                        isCompact -> MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp)
                        else -> MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp)
                    },
                    fontFamily = RoundedSans,
                    color = secondaryText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = if (artistIsRtl) TextAlign.End else TextAlign.Start,
                    modifier = Modifier.weight(1f)
                )
                // Crisp live timestamp pill shown ONLY while actively scrubbing the CD
                if (isScrubbingCd && totalDuration > 0L) {
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = "${formatDuration(effectivePositionMs)} / ${formatDuration(totalDuration)}",
                        style = MaterialTheme.typography.labelMedium,
                        fontFamily = RoundedSans,
                        fontWeight = FontWeight.SemiBold,
                        color = primaryText.copy(alpha = 0.88f),
                        maxLines = 1
                    )
                }
            }
        }

        // 2. Center Synced Lyrics (strict weight(1f) guarantees bottom controls NEVER clip off-screen)
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(vertical = if (isCompact) 4.dp else 12.dp),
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
                isCompact -> 24.dp
                else -> 28.dp
            }
            val skipSize = when {
                isTablet -> 38.dp
                isCompact -> 28.dp
                else -> 34.dp
            }
            val playSize = when {
                isTablet -> 44.dp
                isCompact -> 32.dp
                else -> 38.dp
            }
            val btnBox = when {
                isTablet -> 52.dp
                isCompact -> 40.dp
                else -> 46.dp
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
                        horizontalArrangement = Arrangement.spacedBy(if (isTablet) 18.dp else if (isCompact) 8.dp else 12.dp)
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
                            modifier = Modifier.size(btnBox + 4.dp)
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
                val centerOffset = -(viewportHeightPx / 3).coerceAtLeast(20)
                runCatching {
                    listState.animateScrollToItem(index = activeIndex, scrollOffset = centerOffset)
                }
            }
        }

        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(vertical = if (isCompact) 22.dp else 40.dp),
            verticalArrangement = Arrangement.spacedBy(if (isTablet) 16.dp else if (isCompact) 9.dp else 13.dp),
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
                    isCompact -> 20.sp
                    else -> 24.sp
                }
                val inactiveFontSize = when {
                    isTablet -> 24.sp
                    isCompact -> 17.sp
                    else -> 20.sp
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
        contentPadding = PaddingValues(vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(if (isTablet) 14.dp else 9.dp),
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
                isCompact -> 16.sp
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
