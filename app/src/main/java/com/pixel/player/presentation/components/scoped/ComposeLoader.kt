package com.pixel.player.presentation.components.scoped

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.withFrameNanos
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import com.pixel.player.presentation.utils.LocalPowerSaveMode
import com.pixel.player.presentation.utils.isDecorativeTick
import kotlin.math.abs
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive

private const val SEEK_JUMP_THRESHOLD_MS = 350.0
private const val DRIFT_CATCH_UP_MS = 600.0
private const val MAX_FRAME_STEP_NANOS = 100_000_000L

@Composable
fun DeferAt(
    expansionFraction: Float,
    threshold: Float,
    keepAliveKey: Any? = "default",
    content: @Composable () -> Unit
) {
    var ready by rememberSaveable(keepAliveKey) { mutableStateOf(false) }
    LaunchedEffect(expansionFraction) {
        if (!ready && expansionFraction >= threshold) ready = true
    }
    if (ready) content()
}


@Composable
fun DeferUntil(
    condition: Boolean,
    keepAliveKey: Any? = "default",
    content: @Composable () -> Unit
) {
    var ready by rememberSaveable(keepAliveKey) { mutableStateOf(false) }
    LaunchedEffect(condition) { if (condition) ready = true }
    if (ready) content()
}

@Composable
fun rememberSmoothProgress(
    isPlayingProvider: () -> Boolean,
    currentPositionProvider: () -> Long,
    totalDuration: Long,
    sampleWhilePlayingMs: Long = 200L,
    sampleWhilePausedMs: Long = 800L,
    isVisible: Boolean = true,
    playbackSpeedProvider: () -> Float = { 1f },
    halfRate: Boolean = false,
    targetFrameIntervalMs: Long = 16L
): Pair<androidx.compose.runtime.State<Float>, androidx.compose.runtime.State<Long>> {
    // Unused legacy polling args retained for binary/source compatibility; playback progress now
    // extrapolates continuously on display vsync while playing and suspends completely when
    // paused, off-screen, or in the background.
    @Suppress("UNUSED_VARIABLE")
    val ignoredSamplingHints = sampleWhilePlayingMs + sampleWhilePausedMs

    val lifecycleState by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val isStarted = lifecycleState.isAtLeast(Lifecycle.State.STARTED)
    val isPowerSaveMode = LocalPowerSaveMode.current

    // The effect below runs after the first frame, so that one needs the position from here. Reading
    // it unobserved keeps the position's ticks from recomposing the caller.
    val initialPosition = remember {
        Snapshot.withoutReadObservation { currentPositionProvider() }
            .coerceIn(0L, totalDuration.coerceAtLeast(0L))
    }
    var sampledPosition by remember { mutableLongStateOf(initialPosition) }
    var sampledFraction by remember {
        mutableFloatStateOf(initialPosition / totalDuration.coerceAtLeast(1L).toFloat())
    }
    // True while the smooth clock owns the visible slider (both playing and paused while
    // visible). Drops to false ONLY when the surface is minimized or backgrounded so that
    // Frame 0 on reopening reads the live position instead of flashing the stale pre-minimize
    // timestamp, while tapping Pause while visible still freezes exactly at the tap point.
    var isClockOwned by remember { mutableStateOf(isVisible && isStarted) }
    val latestPositionProvider by rememberUpdatedState(newValue = currentPositionProvider)
    val latestIsPlayingProvider by rememberUpdatedState(newValue = isPlayingProvider)
    val latestIsVisible by rememberUpdatedState(isVisible)
    val latestIsStarted by rememberUpdatedState(isStarted)
    val latestPlaybackSpeedProvider by rememberUpdatedState(playbackSpeedProvider)
    val latestFrameIntervalNanos by rememberUpdatedState(
        (if (halfRate || isPowerSaveMode) maxOf(targetFrameIntervalMs, 33L) else targetFrameIntervalMs) * 1_000_000L
    )

    val safeUpperBound = totalDuration.coerceAtLeast(0L)
    val safeDuration = totalDuration.coerceAtLeast(1L)

    LaunchedEffect(totalDuration) {
        var exactMs = latestPositionProvider().coerceIn(0L, safeUpperBound).toDouble()
        var lastReportedMs = exactMs.toLong()
        var pace = 1.0

        fun snapTo(positionMs: Long) {
            val clamped = positionMs.coerceIn(0L, safeUpperBound)
            exactMs = clamped.toDouble()
            lastReportedMs = clamped
            pace = 1.0
            sampledPosition = clamped
            sampledFraction = (clamped / safeDuration.toFloat()).coerceIn(0f, 1f)
        }

        snapTo(lastReportedMs)
        isClockOwned = latestIsVisible && latestIsStarted

        while (isActive) {
                if (!latestIsVisible || !latestIsStarted) {
                    // Surface is minimized or app is backgrounded: relinquish clock ownership
                    // so Frame 0 upon returning displays the live position immediately.
                    isClockOwned = false
                    snapshotFlow { latestIsVisible && latestIsStarted }.first { it }
                    snapTo(latestPositionProvider())
                    isClockOwned = true
                    if (!latestIsPlayingProvider()) {
                        continue
                    }
                }

                if (!latestIsPlayingProvider()) {
                    // Visible and paused: freeze where the clock extrapolated to when playback
                    // stopped so the pause fade cannot pull the bar back or jump +1s on resume.
                    // Only a real jump (seek, track change, restart to 0) moves the resting bar.
                    val restingReportedMs = latestPositionProvider().coerceIn(0L, safeUpperBound)
                    if (
                        abs(restingReportedMs - sampledPosition) >= SEEK_JUMP_THRESHOLD_MS ||
                        (restingReportedMs == 0L && sampledPosition > 0L)
                    ) {
                        snapTo(restingReportedMs)
                    } else {
                        exactMs = sampledPosition.toDouble()
                        lastReportedMs = restingReportedMs
                        pace = 1.0
                    }
                    isClockOwned = true
                    val baselinePos = lastReportedMs
                    snapshotFlow {
                        !latestIsVisible ||
                            !latestIsStarted ||
                            latestIsPlayingProvider() ||
                            latestPositionProvider().coerceIn(0L, safeUpperBound) != baselinePos
                    }.first { it }

                    if (!latestIsVisible || !latestIsStarted || !latestIsPlayingProvider()) {
                        continue
                    }
                    // Resuming while still visible: keep the frozen tap position and steer
                    // smoothly toward the player clock unless playback jumped while paused.
                    val resumeReportedMs = latestPositionProvider().coerceIn(0L, safeUpperBound)
                    if (
                        abs(resumeReportedMs - sampledPosition) >= SEEK_JUMP_THRESHOLD_MS ||
                        (resumeReportedMs == 0L && sampledPosition > 0L)
                    ) {
                        snapTo(resumeReportedMs)
                    } else {
                        exactMs = sampledPosition.toDouble()
                        lastReportedMs = resumeReportedMs
                        pace = 1.0
                    }
                }

                isClockOwned = true
                var lastFrameNanos = Long.MIN_VALUE
                var lastEmitNanos = Long.MIN_VALUE
                pace = 1.0
                while (
                    isActive &&
                    withFrameNanos { frameNanos ->
                        if (!latestIsVisible || !latestIsStarted || !latestIsPlayingProvider()) {
                            return@withFrameNanos false
                        }

                        // Align to the shared 60 fps decorative vsync schedule first so WavyProgressTrack
                        // and rememberSmoothProgress never fire on alternating vsyncs (which would keep
                        // 120/144 Hz LTPO screens locked at max refresh rate), then apply slower pacing
                        // for Power Save (30 fps) or the miniplayer (20 fps).
                        if (!isDecorativeTick(frameNanos)) {
                            return@withFrameNanos true
                        }
                        val minInterval = latestFrameIntervalNanos
                        if (minInterval > 17_000_000L &&
                            lastEmitNanos != Long.MIN_VALUE &&
                            frameNanos - lastEmitNanos < minInterval - 2_000_000L
                        ) {
                            return@withFrameNanos true
                        }
                        lastEmitNanos = frameNanos

                        val reported = latestPositionProvider().coerceIn(0L, safeUpperBound)
                        if (reported != lastReportedMs) {
                            lastReportedMs = reported
                            val driftMs = reported - exactMs
                            if (abs(driftMs) >= SEEK_JUMP_THRESHOLD_MS) {
                                exactMs = reported.toDouble()
                                pace = 1.0
                            } else {
                                // Gently steer pace toward player clock without stalling or stepping back.
                                pace = (1.0 + driftMs / DRIFT_CATCH_UP_MS).coerceIn(0.5, 1.5)
                            }
                        }

                        if (lastFrameNanos != Long.MIN_VALUE) {
                            val stepNanos = (frameNanos - lastFrameNanos).coerceIn(0L, MAX_FRAME_STEP_NANOS)
                            val speed = latestPlaybackSpeedProvider()
                                .takeIf { it.isFinite() && it > 0f } ?: 1f
                            exactMs = (exactMs + (stepNanos / 1_000_000.0) * speed * pace)
                                .coerceIn(0.0, safeUpperBound.toDouble())
                        }
                        lastFrameNanos = frameNanos

                        val nextFraction = (exactMs / safeDuration.toDouble()).toFloat().coerceIn(0f, 1f)
                        if (abs(nextFraction - sampledFraction) >= 0.00015f || nextFraction == 0f || nextFraction == 1f) {
                            sampledFraction = nextFraction
                        }
                        val nextPosition = exactMs.toLong()
                        if (nextPosition != sampledPosition) {
                            sampledPosition = nextPosition
                        }
                        true
                    }
            ) Unit
        }
    }

    // While visible (playing OR paused), read the smooth clock's value so pause freezes right at
    // the tap point. When returning from minimized/background (before LaunchedEffect resumes on
    // Frame 1), read the live provider on Frame 0 so the slider never flashes an old timestamp.
    val fractionState = remember(totalDuration) {
        derivedStateOf {
            if (isClockOwned) {
                sampledFraction
            } else {
                val live = latestPositionProvider().coerceIn(0L, safeUpperBound)
                (live / safeDuration.toFloat()).coerceIn(0f, 1f)
            }
        }
    }

    val displayedPositionState = remember(totalDuration) {
        derivedStateOf {
            if (isClockOwned) {
                sampledPosition.coerceIn(0L, safeUpperBound)
            } else {
                latestPositionProvider().coerceIn(0L, safeUpperBound)
            }
        }
    }

    return fractionState to displayedPositionState
}
