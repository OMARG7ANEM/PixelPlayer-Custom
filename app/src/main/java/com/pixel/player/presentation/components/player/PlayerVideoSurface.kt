package com.pixel.player.presentation.components.player

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.media.AudioManager
import android.os.Build
import android.view.TextureView
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.Brightness6
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pixel.player.R
import com.pixel.player.data.model.Song
import com.pixel.player.data.service.TrackResumePromptBus
import com.pixel.player.data.service.player.VideoPlaybackBridge
import com.pixel.player.presentation.components.LocalMaterialTheme
import com.pixel.player.presentation.components.rememberModalSheetState
import com.pixel.player.presentation.components.scoped.rememberSmoothProgress
import com.pixel.player.presentation.viewmodel.PlayerSheetState
import com.pixel.player.presentation.viewmodel.PlayerViewModel
import com.pixel.player.ui.theme.LocalAnimationSpeed
import com.pixel.player.ui.theme.LocalPixelPlayerDarkTheme
import com.pixel.player.ui.theme.RoundedSans
import com.pixel.player.utils.formatDuration
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Hardware-accelerated video surface rendered directly inside the Full Player's cover frame
 * so video playback shares the exact Material 3 Expressive player UI, equalizer, speed, sleep
 * timer, output picker, and background playback seamlessly.
 */
@Composable
internal fun EmbeddedPlayerVideoCard(
    aspectRatio: Float,
    resolutionLabel: String?,
    isAttached: Boolean,
    maxHeight: Dp,
    skipBackSeconds: Int,
    skipForwardSeconds: Int,
    onSkipByMs: (Long) -> Unit,
    onOpenFullscreen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val safeRatio = aspectRatio.coerceIn(0.65f, 2.35f)
    var skipFlashLabel by remember { mutableStateOf<String?>(null) }
    var skipFlashNonce by remember { mutableIntStateOf(0) }

    LaunchedEffect(skipFlashNonce) {
        if (skipFlashLabel != null) {
            delay(650L)
            skipFlashLabel = null
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = Color.Black,
            tonalElevation = 2.dp,
            modifier = Modifier
                .fillMaxWidth()
                .height(maxHeight.coerceIn(180.dp, 340.dp))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(skipBackSeconds, skipForwardSeconds) {
                        detectTapGestures(
                            onDoubleTap = { offset ->
                                if (offset.x < size.width / 2f) {
                                    onSkipByMs(-skipBackSeconds * 1_000L)
                                    skipFlashLabel = "-${skipBackSeconds}s"
                                } else {
                                    onSkipByMs(skipForwardSeconds * 1_000L)
                                    skipFlashLabel = "+${skipForwardSeconds}s"
                                }
                                skipFlashNonce++
                            },
                            onTap = { onOpenFullscreen() }
                        )
                    },
                contentAlignment = Alignment.Center
            ) {
                VideoTextureHost(
                    aspectRatio = safeRatio,
                    fillViewport = false,
                    isAttached = isAttached,
                )

                // Top-end resolution badge
                resolutionLabel?.let { res ->
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = Color.Black.copy(alpha = 0.62f),
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(12.dp)
                    ) {
                        Text(
                            text = res,
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = RoundedSans,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }

                // Bottom-end Fullscreen pill button
                Surface(
                    onClick = onOpenFullscreen,
                    shape = CircleShape,
                    color = Color.Black.copy(alpha = 0.64f),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(12.dp)
                        .size(42.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Fullscreen,
                            contentDescription = stringResource(R.string.video_fullscreen_enter_cd),
                            tint = Color.White,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }

                // Double-tap skip feedback badge
                AnimatedVisibility(
                    visible = skipFlashLabel != null,
                    enter = fadeIn(tween(110)),
                    exit = fadeOut(tween(220))
                ) {
                    Surface(
                        shape = CircleShape,
                        color = Color.Black.copy(alpha = 0.72f)
                    ) {
                        Text(
                            text = skipFlashLabel.orEmpty(),
                            style = MaterialTheme.typography.titleMedium,
                            fontFamily = RoundedSans,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp)
                        )
                    }
                }
            }
        }
    }
}

/**
 * Root-level host for Fullscreen Video Mode mounted in `MainActivity` cleanly decoupled from
 * `UnifiedPlayerSheetV2`'s orange/album player sheet.
 *
 * Because Fullscreen Video no longer forces the audio sheet to expand underneath it:
 * - Opening a video from the Videos tab, bottom mini-player, or Xiaomi HyperIsland never flashes
 *   the orange player screen.
 * - Exiting Fullscreen returns straight onto the Videos Library + bottom mini-player smoothly.
 * - Switching between Fullscreen Mode and Compact Card Mode remembers the user's last choice
 *   across minimize/maximize cycles.
 * - The "Pick up where you left off?" resume card renders right on top of the video layer.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FullscreenVideoOverlayHost(playerViewModel: PlayerViewModel) {
    val isFullscreenOpen by VideoPlaybackBridge.isFullscreenOpen.collectAsStateWithLifecycle()
    val instantEntry by VideoPlaybackBridge.instantFullscreenEntry.collectAsStateWithLifecycle()
    val stableState by playerViewModel.stablePlayerState.collectAsStateWithLifecycle()
    val hasActiveVideo by VideoPlaybackBridge.hasVideo.collectAsStateWithLifecycle()
    val song = stableState.currentSong
    val isCurrentVideo = hasActiveVideo ||
        song?.mimeType?.startsWith("video/", ignoreCase = true) == true ||
        song?.id?.startsWith("video:") == true

    // If playback advances from a video into an audio track, smoothly exit Fullscreen Video
    // and open the Audio Full Player instead.
    LaunchedEffect(song?.id, isCurrentVideo, isFullscreenOpen) {
        if (isFullscreenOpen && song != null && !isCurrentVideo) {
            VideoPlaybackBridge.closeFullscreen(rememberCompactCard = false)
            playerViewModel.expandPlayerSheet()
        }
    }

    if (!isFullscreenOpen) return

    val albumColorSchemePair by playerViewModel.currentAlbumArtColorSchemePair.collectAsStateWithLifecycle()
    val isDarkTheme = LocalPixelPlayerDarkTheme.current
    val baseScheme = MaterialTheme.colorScheme
    val colorScheme = remember(albumColorSchemePair, isDarkTheme, baseScheme) {
        albumColorSchemePair?.let { if (isDarkTheme) it.dark else it.light } ?: baseScheme
    }

    val currentPositionState = playerViewModel.currentPlaybackPosition.collectAsStateWithLifecycle()
    val latestStableState = rememberUpdatedState(stableState)
    val videoAspectRatio by VideoPlaybackBridge.videoAspectRatio.collectAsStateWithLifecycle()
    val videoResolutionLabel by VideoPlaybackBridge.videoResolutionLabel.collectAsStateWithLifecycle()
    val defaultPlaybackSpeed by playerViewModel.defaultPlaybackSpeed.collectAsStateWithLifecycle()
    val songPlaybackSpeed by playerViewModel.currentSongPlaybackSpeed.collectAsStateWithLifecycle()
    val skipBackSeconds by playerViewModel.skipBackSeconds.collectAsStateWithLifecycle()
    val skipForwardSeconds by playerViewModel.skipForwardSeconds.collectAsStateWithLifecycle()
    var showAudioOutputSheet by rememberSaveable { mutableStateOf(false) }

    CompositionLocalProvider(LocalMaterialTheme provides colorScheme) {
        if (song == null) {
            // Brief cold-hydration cover (e.g. launching from HyperIsland after Recents swipe):
            // solid obsidian canvas prevents any Home/orange-player flash until the song hydrates.
            Dialog(
                onDismissRequest = { VideoPlaybackBridge.closeFullscreen(rememberCompactCard = false) },
                properties = DialogProperties(
                    usePlatformDefaultWidth = false,
                    decorFitsSystemWindows = false,
                    dismissOnBackPress = true,
                    dismissOnClickOutside = false,
                )
            ) {
                Box(modifier = Modifier.fillMaxSize().background(Color.Black))
            }
            return@CompositionLocalProvider
        }

        val effectiveSpeed = songPlaybackSpeed ?: defaultPlaybackSpeed
        val resolvedResolution = videoResolutionLabel ?: song.album.takeIf {
            it == "4K" || it.endsWith("p", ignoreCase = true)
        }

        FullscreenVideoDialog(
            song = song,
            aspectRatio = videoAspectRatio,
            resolutionLabel = resolvedResolution,
            instantEntry = instantEntry,
            isPlayingProvider = { latestStableState.value.isPlaying },
            currentPositionProvider = { currentPositionState.value },
            totalDuration = stableState.totalDuration.takeIf { it > 0L } ?: song.duration,
            playbackSpeed = effectiveSpeed,
            currentSongSpeedOnly = songPlaybackSpeed != null,
            skipBackSeconds = skipBackSeconds,
            skipForwardSeconds = skipForwardSeconds,
            onPlayPause = playerViewModel::playPause,
            onPrevious = playerViewModel::previousSong,
            onNext = playerViewModel::nextSong,
            onSeekTo = playerViewModel::seekTo,
            onSpeedChange = playerViewModel::setPlaybackSpeed,
            onCurrentSongSpeedOnlyChange = { enabled ->
                playerViewModel.setPlaybackSpeedCurrentSongOnly(enabled, effectiveSpeed)
            },
            onOpenAudioOutput = { showAudioOutputSheet = true },
            onEnteredFullscreen = {
                // If we entered Fullscreen from Compact Card Mode, silently collapse the card
                // behind the now-opaque video so exiting Fullscreen later lands straight on the
                // Videos Library + bottom bar with zero orange flash.
                if (playerViewModel.sheetState.value == PlayerSheetState.EXPANDED) {
                    playerViewModel.collapsePlayerSheetImmediately()
                }
            },
            onEnterBackgroundAudio = {
                VideoPlaybackBridge.closeFullscreen(rememberCompactCard = false)
            },
            onPrepareSwitchToCompactView = {
                // Place Compact Card Mode cleanly at 1f behind the opaque black video BEFORE
                // Fullscreen fades out, creating a seamless Full <-> Card morph.
                VideoPlaybackBridge.setPreferCompactCard(true)
                playerViewModel.expandPlayerSheetImmediately()
            },
            onSwitchToCompactView = {
                VideoPlaybackBridge.closeFullscreen(rememberCompactCard = true)
            },
            onBackToLibrary = {
                VideoPlaybackBridge.closeFullscreen(rememberCompactCard = false)
            },
        )

        if (showAudioOutputSheet) {
            AudioOutputBottomSheet(
                sheetState = rememberModalSheetState(skipPartiallyExpanded = true),
                onDismiss = { showAudioOutputSheet = false },
                isPlaying = stableState.isPlaying,
            )
        }
    }
}

/**
 * Immersive edge-to-edge Fullscreen Video Player matching PixelPlayer's Material 3 Expressive UI,
 * with display-cutout safe controls, phone/tablet responsive sizing, floating title under the top
 * bar, audio-style PlaybackSpeedBottomSheet, press-and-hold 2× fast-forward, pinch-to-zoom Fit/Fill,
 * brightness/volume gestures, cumulative double-tap skip, background audio mode, Connect Device
 * output switcher, in-window Resume prompt, and 144 Hz smooth seekbar.
 */
@Composable
internal fun FullscreenVideoDialog(
    song: Song,
    aspectRatio: Float,
    resolutionLabel: String?,
    instantEntry: Boolean = false,
    isPlayingProvider: () -> Boolean,
    currentPositionProvider: () -> Long,
    totalDuration: Long,
    playbackSpeed: Float,
    currentSongSpeedOnly: Boolean,
    skipBackSeconds: Int,
    skipForwardSeconds: Int,
    onPlayPause: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onSpeedChange: (Float) -> Unit,
    onCurrentSongSpeedOnlyChange: (Boolean) -> Unit,
    onOpenAudioOutput: () -> Unit,
    onEnteredFullscreen: () -> Unit,
    onEnterBackgroundAudio: () -> Unit,
    onPrepareSwitchToCompactView: () -> Unit,
    onSwitchToCompactView: () -> Unit,
    onBackToLibrary: () -> Unit,
) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val animationSpeed = LocalAnimationSpeed.current
    var forceLandscape by rememberSaveable { mutableStateOf(false) }

    // Cleanly restore original activity orientation on exit.
    DisposableEffect(activity, forceLandscape) {
        if (forceLandscape && activity != null) {
            activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        }
        onDispose {
            if (forceLandscape && activity != null) {
                activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            }
        }
    }

    Dialog(
        onDismissRequest = onBackToLibrary,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
            dismissOnBackPress = false,
            dismissOnClickOutside = false,
        )
    ) {
        val view = LocalView.current
        val dialogWindow = (view.parent as? DialogWindowProvider)?.window
        val scope = rememberCoroutineScope()
        val latestOnEntered by rememberUpdatedState(onEnteredFullscreen)
        var isPresented by remember { mutableStateOf(instantEntry) }
        var isDismissing by remember { mutableStateOf(false) }

        LaunchedEffect(Unit) {
            if (!isPresented) {
                isPresented = true
                delay(animationSpeed.scaledDuration(210).toLong().coerceAtLeast(80L))
            }
            if (!isDismissing) {
                latestOnEntered()
            }
        }

        val enterExitAlpha by animateFloatAsState(
            targetValue = if (isPresented) 1f else 0f,
            animationSpec = tween(
                durationMillis = animationSpeed.scaledDuration(180),
                easing = FastOutSlowInEasing
            ),
            label = "fullscreenVideoAlpha"
        )
        val enterExitScale by animateFloatAsState(
            targetValue = if (isPresented) 1f else 0.94f,
            animationSpec = spring(
                dampingRatio = Spring.DampingRatioNoBouncy,
                stiffness = Spring.StiffnessMediumLow
            ),
            label = "fullscreenVideoScale"
        )

        fun animateExit(
            beforeAnimation: (() -> Unit)? = null,
            action: () -> Unit
        ) {
            if (isDismissing) return
            isDismissing = true
            beforeAnimation?.invoke()
            scope.launch {
                if (beforeAnimation != null) {
                    // Let the prepared compact card settle for 1 frame before fading out over it.
                    delay(16L)
                }
                isPresented = false
                delay(animationSpeed.scaledDuration(165).toLong().coerceAtLeast(50L))
                action()
            }
        }

        BackHandler(enabled = !isDismissing) {
            animateExit(action = onBackToLibrary)
        }

        DisposableEffect(dialogWindow, view) {
            dialogWindow?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            dialogWindow?.setDimAmount(0f)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && dialogWindow != null) {
                val attrs = dialogWindow.attributes
                attrs.layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                dialogWindow.attributes = attrs
            }
            val controller = dialogWindow?.let { WindowCompat.getInsetsController(it, view) }
            controller?.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller?.hide(WindowInsetsCompat.Type.systemBars())
            onDispose {
                controller?.show(WindowInsetsCompat.Type.systemBars())
                dialogWindow?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    alpha = enterExitAlpha
                    scaleX = enterExitScale
                    scaleY = enterExitScale
                }
        ) {
            FullscreenVideoContent(
                song = song,
                aspectRatio = aspectRatio,
                resolutionLabel = resolutionLabel,
                isPlayingProvider = isPlayingProvider,
                currentPositionProvider = currentPositionProvider,
                totalDuration = totalDuration,
                playbackSpeed = playbackSpeed,
                currentSongSpeedOnly = currentSongSpeedOnly,
                skipBackSeconds = skipBackSeconds,
                skipForwardSeconds = skipForwardSeconds,
                dialogWindow = dialogWindow,
                onPlayPause = onPlayPause,
                onPrevious = onPrevious,
                onNext = onNext,
                onSeekTo = onSeekTo,
                onSpeedChange = onSpeedChange,
                onCurrentSongSpeedOnlyChange = onCurrentSongSpeedOnlyChange,
                onOpenAudioOutput = onOpenAudioOutput,
                onEnterBackgroundAudio = { animateExit(action = onEnterBackgroundAudio) },
                onToggleOrientation = { forceLandscape = !forceLandscape },
                onSwitchToCompactView = {
                    animateExit(
                        beforeAnimation = onPrepareSwitchToCompactView,
                        action = onSwitchToCompactView
                    )
                },
                onBackToLibrary = { animateExit(action = onBackToLibrary) },
            )
        }
    }
}

@Composable
private fun FullscreenVideoContent(
    song: Song,
    aspectRatio: Float,
    resolutionLabel: String?,
    isPlayingProvider: () -> Boolean,
    currentPositionProvider: () -> Long,
    totalDuration: Long,
    playbackSpeed: Float,
    currentSongSpeedOnly: Boolean,
    skipBackSeconds: Int,
    skipForwardSeconds: Int,
    dialogWindow: android.view.Window?,
    onPlayPause: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onSpeedChange: (Float) -> Unit,
    onCurrentSongSpeedOnlyChange: (Boolean) -> Unit,
    onOpenAudioOutput: () -> Unit,
    onEnterBackgroundAudio: () -> Unit,
    onToggleOrientation: () -> Unit,
    onSwitchToCompactView: () -> Unit,
    onBackToLibrary: () -> Unit,
) {
    val context = LocalContext.current
    val colorScheme = LocalMaterialTheme.current
    val animationSpeed = LocalAnimationSpeed.current
    val coroutineScope = rememberCoroutineScope()
    val isPlaying = isPlayingProvider()

    var showControls by remember { mutableStateOf(true) }
    var controlsLocked by rememberSaveable { mutableStateOf(false) }
    var fillViewport by rememberSaveable { mutableStateOf(false) }
    var showRemainingTime by rememberSaveable { mutableStateOf(false) }
    var showSpeedSheet by remember { mutableStateOf(false) }
    var interactionNonce by remember { mutableIntStateOf(0) }

    var isScrubbing by remember { mutableStateOf(false) }
    var scrubFraction by remember { mutableFloatStateOf(0f) }

    // Cumulative double-tap skip streak & transient status badge (Fit/Fill/skip)
    var skipFlashLabel by remember { mutableStateOf<String?>(null) }
    var skipFlashNonce by remember { mutableIntStateOf(0) }
    var lastSkipSide by remember { mutableIntStateOf(0) }
    var lastSkipAtMs by remember { mutableLongStateOf(0L) }
    var skipStreakSeconds by remember { mutableIntStateOf(0) }

    // Press-and-hold anywhere for temporary 2.0× fast-forward
    var isHoldSpeedBoost by remember { mutableStateOf(false) }
    var savedSpeedBeforeHold by remember { mutableFloatStateOf(1f) }
    var suppressNextTap by remember { mutableStateOf(false) }
    val latestSpeed by rememberUpdatedState(playbackSpeed)
    val latestOnSpeedChange by rememberUpdatedState(onSpeedChange)
    val latestIsPlaying by rememberUpdatedState(isPlaying)
    val latestFillViewport by rememberUpdatedState(fillViewport)

    // Always restore original speed if dialog closes mid-hold.
    DisposableEffect(Unit) {
        onDispose {
            if (isHoldSpeedBoost) {
                latestOnSpeedChange(savedSpeedBeforeHold)
            }
        }
    }

    val fitLabel = stringResource(R.string.video_aspect_fit)
    val fillLabel = stringResource(R.string.video_aspect_fill)

    // Brightness & volume vertical swipe overlay
    val audioManager = remember(context) {
        context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    }
    val maxVolume = remember(audioManager) {
        (audioManager?.getStreamMaxVolume(AudioManager.STREAM_MUSIC) ?: 15).coerceAtLeast(1)
    }
    var gestureHudKind by remember { mutableStateOf<String?>(null) }
    var gestureHudFraction by remember { mutableFloatStateOf(0.5f) }
    var brightnessFraction by remember {
        mutableFloatStateOf(
            dialogWindow?.attributes?.screenBrightness?.takeIf { it in 0.05f..1f } ?: 0.5f
        )
    }
    var volumeFraction by remember {
        mutableFloatStateOf(
            ((audioManager?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: 8).toFloat() / maxVolume)
                .coerceIn(0f, 1f)
        )
    }

    val (progressFractionState, displayedPositionState) = rememberSmoothProgress(
        isPlayingProvider = isPlayingProvider,
        currentPositionProvider = currentPositionProvider,
        totalDuration = totalDuration,
        isVisible = showControls && !controlsLocked,
    )

    val resumePrompt by TrackResumePromptBus.prompt.collectAsStateWithLifecycle()

    // Auto-hide controls cleanly while playing (paused while scrubbing, speed sheet, or resume prompt is open).
    LaunchedEffect(showControls, isPlaying, interactionNonce, isScrubbing, showSpeedSheet, isHoldSpeedBoost, resumePrompt) {
        if (showControls && isPlaying && !isScrubbing && !showSpeedSheet && !isHoldSpeedBoost && resumePrompt == null) {
            delay(3_500L)
            showControls = false
        }
    }

    LaunchedEffect(skipFlashNonce) {
        if (skipFlashLabel != null) {
            delay(750L)
            skipFlashLabel = null
        }
    }

    val layoutDirection = LocalLayoutDirection.current
    val cutoutPadding = WindowInsets.displayCutout.asPaddingValues()
    val statusPadding = WindowInsets.statusBars.asPaddingValues()
    val navPadding = WindowInsets.navigationBars.asPaddingValues()

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        val isPhone = minOf(maxWidth, maxHeight) < 560.dp

        // Cutout-aware symmetric horizontal & vertical safe margins so controls never touch
        // screen edges or overlap camera notches/punch-holes in portrait or landscape.
        val safeHorizontal = maxOf(
            cutoutPadding.calculateStartPadding(layoutDirection),
            cutoutPadding.calculateEndPadding(layoutDirection),
            statusPadding.calculateStartPadding(layoutDirection),
            statusPadding.calculateEndPadding(layoutDirection),
            navPadding.calculateStartPadding(layoutDirection),
            navPadding.calculateEndPadding(layoutDirection),
        ) + if (isPhone) 16.dp else 22.dp
        val safeTop = maxOf(
            cutoutPadding.calculateTopPadding(),
            statusPadding.calculateTopPadding(),
        ) + if (isPhone) 12.dp else 16.dp
        val safeBottom = maxOf(
            cutoutPadding.calculateBottomPadding(),
            navPadding.calculateBottomPadding(),
        ) + if (isPhone) 10.dp else 16.dp

        // Compact phone sizes vs generous tablet sizes (tablet kept identical).
        val topBtnSize = if (isPhone) 36.dp else 44.dp
        val topIconSize = if (isPhone) 18.dp else 22.dp
        val topSpacing = if (isPhone) 6.dp else 8.dp
        val playSize = if (isPhone) 54.dp else 68.dp
        val playIconSize = if (isPhone) 26.dp else 32.dp
        val prevNextSize = if (isPhone) 44.dp else 52.dp
        val prevNextIconSize = if (isPhone) 21.dp else 26.dp
        val skipSize = if (isPhone) 38.dp else 46.dp
        val skipIconSize = if (isPhone) 18.dp else 22.dp
        val bottomControlSpacing = if (isPhone) 10.dp else 14.dp

        val playCorner by animateDpAsState(
            targetValue = if (isPlaying) (if (isPhone) 15.dp else 18.dp) else (playSize / 2),
            animationSpec = tween(animationSpeed.scaledDuration(180)),
            label = "fullscreenVideoPlayCorner"
        )

        Box(
            modifier = Modifier
                .fillMaxSize()
                // Two-finger pinch to switch between Fit and Fill without interfering with 1-finger gestures.
                .pointerInput(controlsLocked, fitLabel, fillLabel) {
                    awaitEachGesture {
                        var initialDist = 0f
                        var handled = false
                        while (true) {
                            val event = awaitPointerEvent()
                            val pressed = event.changes.filter { it.pressed }
                            if (pressed.isEmpty()) break
                            if (controlsLocked || pressed.size < 2) {
                                initialDist = 0f
                                continue
                            }
                            val p1 = pressed[0].position
                            val p2 = pressed[1].position
                            val dist = hypot((p1.x - p2.x).toDouble(), (p1.y - p2.y).toDouble()).toFloat()
                            if (initialDist <= 0f) {
                                initialDist = dist.coerceAtLeast(1f)
                            } else if (!handled) {
                                val zoom = dist / initialDist
                                if (zoom > 1.15f && !latestFillViewport) {
                                    fillViewport = true
                                    skipFlashLabel = fillLabel
                                    skipFlashNonce++
                                    handled = true
                                } else if (zoom < 0.86f && latestFillViewport) {
                                    fillViewport = false
                                    skipFlashLabel = fitLabel
                                    skipFlashNonce++
                                    handled = true
                                }
                            }
                            pressed.forEach { it.consume() }
                        }
                    }
                }
                .pointerInput(controlsLocked, skipBackSeconds, skipForwardSeconds) {
                    detectTapGestures(
                        onPress = {
                            if (controlsLocked) return@detectTapGestures
                            val holdJob = coroutineScope.launch {
                                delay(340L)
                                if (!controlsLocked && latestIsPlaying) {
                                    savedSpeedBeforeHold = latestSpeed
                                    isHoldSpeedBoost = true
                                    suppressNextTap = true
                                    latestOnSpeedChange(2.0f)
                                }
                            }
                            try {
                                tryAwaitRelease()
                            } finally {
                                holdJob.cancel()
                                if (isHoldSpeedBoost) {
                                    isHoldSpeedBoost = false
                                    latestOnSpeedChange(savedSpeedBeforeHold)
                                }
                            }
                        },
                        onTap = {
                            if (suppressNextTap) {
                                suppressNextTap = false
                                return@detectTapGestures
                            }
                            showControls = !showControls
                            interactionNonce++
                        },
                        onDoubleTap = { offset ->
                            if (controlsLocked) return@detectTapGestures
                            val currentPos = currentPositionProvider()
                            val now = android.os.SystemClock.uptimeMillis()
                            val isLeft = offset.x < size.width / 2f
                            val side = if (isLeft) -1 else 1
                            val stepSec = if (isLeft) skipBackSeconds else skipForwardSeconds
                            val continuingStreak = side == lastSkipSide && (now - lastSkipAtMs) <= 850L
                            skipStreakSeconds = if (continuingStreak) skipStreakSeconds + stepSec else stepSec
                            lastSkipSide = side
                            lastSkipAtMs = now

                            if (isLeft) {
                                onSeekTo((currentPos - skipBackSeconds * 1_000L).coerceAtLeast(0L))
                                skipFlashLabel = "-${skipStreakSeconds}s"
                            } else {
                                val upper = totalDuration.coerceAtLeast(0L)
                                val target = currentPos + skipForwardSeconds * 1_000L
                                onSeekTo(if (upper > 0L) target.coerceAtMost(upper) else target)
                                skipFlashLabel = "+${skipStreakSeconds}s"
                            }
                            skipFlashNonce++
                        }
                    )
                }
                .pointerInput(controlsLocked, dialogWindow, audioManager, maxVolume) {
                    var isLeftSide = true
                    detectVerticalDragGestures(
                        onDragStart = { startOffset ->
                            if (controlsLocked) return@detectVerticalDragGestures
                            isLeftSide = startOffset.x < size.width / 2f
                            if (!isLeftSide && audioManager != null) {
                                volumeFraction =
                                    (audioManager.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / maxVolume)
                                        .coerceIn(0f, 1f)
                            }
                        },
                        onVerticalDrag = { _, dragAmount ->
                            if (controlsLocked) return@detectVerticalDragGestures
                            val delta = -dragAmount / (size.height.coerceAtLeast(1) * 0.65f)
                            if (isLeftSide) {
                                brightnessFraction = (brightnessFraction + delta).coerceIn(0.05f, 1f)
                                dialogWindow?.let { win ->
                                    val lp = win.attributes
                                    lp.screenBrightness = brightnessFraction
                                    win.attributes = lp
                                }
                                gestureHudKind = "brightness"
                                gestureHudFraction = brightnessFraction
                            } else {
                                volumeFraction = (volumeFraction + delta).coerceIn(0f, 1f)
                                val idx = (volumeFraction * maxVolume).roundToInt().coerceIn(0, maxVolume)
                                audioManager?.setStreamVolume(AudioManager.STREAM_MUSIC, idx, 0)
                                gestureHudKind = "volume"
                                gestureHudFraction = volumeFraction
                            }
                        },
                        onDragEnd = { gestureHudKind = null },
                        onDragCancel = { gestureHudKind = null }
                    )
                },
            contentAlignment = Alignment.Center
        ) {
            VideoTextureHost(
                aspectRatio = aspectRatio,
                fillViewport = fillViewport,
                isAttached = true,
            )

            // Hold-to-2× floating fast-forward badge
            AnimatedVisibility(
                visible = isHoldSpeedBoost,
                enter = fadeIn(tween(110)),
                exit = fadeOut(tween(160)),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = safeTop + 4.dp)
            ) {
                Surface(
                    shape = CircleShape,
                    color = Color.Black.copy(alpha = 0.78f)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.video_hold_fast_forward),
                            style = MaterialTheme.typography.labelLarge,
                            fontFamily = RoundedSans,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                        Icon(
                            imageVector = Icons.Rounded.FastForward,
                            contentDescription = null,
                            tint = colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            // Gesture brightness / volume pill HUD
            AnimatedVisibility(
                visible = gestureHudKind != null,
                enter = fadeIn(tween(100)),
                exit = fadeOut(tween(200))
            ) {
                Surface(
                    shape = CircleShape,
                    color = Color.Black.copy(alpha = 0.74f),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = if (gestureHudKind == "brightness") {
                                Icons.Rounded.Brightness6
                            } else {
                                Icons.AutoMirrored.Rounded.VolumeUp
                            },
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = "${(gestureHudFraction * 100).roundToInt()}%",
                            style = MaterialTheme.typography.titleMedium,
                            fontFamily = RoundedSans,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                    }
                }
            }

            // Double-tap skip / Fit-Fill feedback badge
            AnimatedVisibility(
                visible = skipFlashLabel != null,
                enter = fadeIn(tween(100)),
                exit = fadeOut(tween(220))
            ) {
                Surface(
                    shape = CircleShape,
                    color = Color.Black.copy(alpha = 0.74f)
                ) {
                    Text(
                        text = skipFlashLabel.orEmpty(),
                        style = if (isPhone) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleLarge,
                        fontFamily = RoundedSans,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp)
                    )
                }
            }

            // Lock-only floating unlock chip
            AnimatedVisibility(
                visible = showControls && controlsLocked,
                enter = fadeIn(tween(160)),
                exit = fadeOut(tween(160)),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = safeBottom + 18.dp)
            ) {
                Surface(
                    onClick = {
                        controlsLocked = false
                        interactionNonce++
                    },
                    shape = CircleShape,
                    color = Color.Black.copy(alpha = 0.74f)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Lock,
                            contentDescription = null,
                            tint = colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = stringResource(R.string.video_unlock_controls),
                            style = MaterialTheme.typography.labelLarge,
                            fontFamily = RoundedSans,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White
                        )
                    }
                }
            }

            // Full Material 3 Expressive Video Controls Overlay
            AnimatedVisibility(
                visible = showControls && !controlsLocked && !isHoldSpeedBoost,
                enter = fadeIn(tween(animationSpeed.scaledDuration(180))),
                exit = fadeOut(tween(animationSpeed.scaledDuration(180))),
                modifier = Modifier.fillMaxSize()
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    // Top scrim: clean controls row + floating non-distracting title cleanly underneath
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .align(Alignment.TopCenter)
                            .background(
                                Brush.verticalGradient(
                                    listOf(Color.Black.copy(alpha = 0.78f), Color.Transparent)
                                )
                            )
                            .padding(
                                top = safeTop,
                                bottom = 22.dp,
                                start = safeHorizontal,
                                end = safeHorizontal
                            )
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(topSpacing)
                            ) {
                                // Back arrow: returns smoothly straight to the Videos Library
                                VideoTopCircleButton(
                                    size = topBtnSize,
                                    iconSize = topIconSize,
                                    icon = Icons.AutoMirrored.Rounded.ArrowBack,
                                    contentDescription = stringResource(R.string.video_back_to_library_cd),
                                    onClick = onBackToLibrary
                                )

                                // Switch Full View <-> Compact Player Card with smooth animation
                                VideoTopCircleButton(
                                    size = topBtnSize,
                                    iconSize = topIconSize,
                                    icon = Icons.Rounded.FullscreenExit,
                                    contentDescription = stringResource(R.string.video_fullscreen_exit_cd),
                                    onClick = onSwitchToCompactView
                                )
                            }

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(topSpacing)
                            ) {
                                // Audio-style Playback Speed sheet trigger
                                val isCustomSpeed = abs(playbackSpeed - 1.0f) > 0.02f
                                Surface(
                                    onClick = {
                                        showSpeedSheet = true
                                        interactionNonce++
                                    },
                                    shape = CircleShape,
                                    color = if (isCustomSpeed) colorScheme.primary else Color.White.copy(alpha = 0.16f),
                                    modifier = Modifier.height(topBtnSize)
                                ) {
                                    Box(
                                        modifier = Modifier.padding(horizontal = if (isPhone) 10.dp else 13.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = formatSpeedChip(playbackSpeed),
                                            style = MaterialTheme.typography.labelMedium,
                                            fontFamily = RoundedSans,
                                            fontWeight = FontWeight.Bold,
                                            color = if (isCustomSpeed) colorScheme.onPrimary else Color.White
                                        )
                                    }
                                }

                                // One-tap Background Audio mode
                                VideoTopCircleButton(
                                    size = topBtnSize,
                                    iconSize = topIconSize,
                                    icon = Icons.Rounded.MusicNote,
                                    contentDescription = stringResource(R.string.video_background_audio_cd),
                                    onClick = onEnterBackgroundAudio
                                )

                                VideoTopCircleButton(
                                    size = topBtnSize,
                                    iconSize = topIconSize,
                                    icon = Icons.Rounded.AspectRatio,
                                    contentDescription = stringResource(R.string.video_aspect_toggle_cd),
                                    containerColor = if (fillViewport) colorScheme.primary else Color.White.copy(alpha = 0.16f),
                                    contentColor = if (fillViewport) colorScheme.onPrimary else Color.White,
                                    onClick = {
                                        fillViewport = !fillViewport
                                        skipFlashLabel = if (fillViewport) fillLabel else fitLabel
                                        skipFlashNonce++
                                        interactionNonce++
                                    }
                                )

                                VideoTopCircleButton(
                                    size = topBtnSize,
                                    iconSize = topIconSize,
                                    icon = Icons.Rounded.ScreenRotation,
                                    contentDescription = stringResource(R.string.video_rotate_cd),
                                    onClick = {
                                        onToggleOrientation()
                                        interactionNonce++
                                    }
                                )

                                VideoTopCircleButton(
                                    size = topBtnSize,
                                    iconSize = topIconSize,
                                    icon = Icons.Rounded.Headphones,
                                    contentDescription = stringResource(R.string.connect_device_title),
                                    onClick = {
                                        onOpenAudioOutput()
                                        interactionNonce++
                                    }
                                )

                                VideoTopCircleButton(
                                    size = topBtnSize,
                                    iconSize = topIconSize,
                                    icon = Icons.Rounded.LockOpen,
                                    contentDescription = stringResource(R.string.video_lock_controls_cd),
                                    onClick = {
                                        controlsLocked = true
                                        interactionNonce++
                                    }
                                )
                            }
                        }

                        // Subtle floating title cleanly positioned underneath the top controls bar
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = if (isPhone) 6.dp else 8.dp, start = 4.dp, end = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = song.title,
                                style = if (isPhone) MaterialTheme.typography.titleSmall else MaterialTheme.typography.titleMedium,
                                fontFamily = RoundedSans,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White.copy(alpha = 0.88f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            resolutionLabel?.let { res ->
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = Color.White.copy(alpha = 0.14f)
                                ) {
                                    Text(
                                        text = res,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontFamily = RoundedSans,
                                        fontWeight = FontWeight.Medium,
                                        color = Color.White.copy(alpha = 0.82f),
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }
                    }

                    // Bottom scrim & playback controls
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .align(Alignment.BottomCenter)
                            .background(
                                Brush.verticalGradient(
                                    listOf(Color.Transparent, Color.Black.copy(alpha = 0.84f))
                                )
                            )
                            .padding(
                                top = if (isPhone) 16.dp else 24.dp,
                                bottom = safeBottom,
                                start = safeHorizontal,
                                end = safeHorizontal
                            ),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        val activeFraction = if (isScrubbing) scrubFraction else progressFractionState.value
                        val shownMs = if (isScrubbing) {
                            (scrubFraction * totalDuration.coerceAtLeast(0L)).toLong()
                        } else {
                            displayedPositionState.value
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = formatDuration(shownMs),
                                style = MaterialTheme.typography.labelMedium,
                                fontFamily = RoundedSans,
                                color = Color.White
                            )
                            Text(
                                text = if (showRemainingTime && totalDuration > 0L) {
                                    "-${formatDuration((totalDuration - shownMs).coerceAtLeast(0L))}"
                                } else {
                                    formatDuration(totalDuration)
                                },
                                style = MaterialTheme.typography.labelMedium,
                                fontFamily = RoundedSans,
                                color = Color.White.copy(alpha = 0.88f),
                                modifier = Modifier
                                    .clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null,
                                    ) {
                                        showRemainingTime = !showRemainingTime
                                        interactionNonce++
                                    }
                                    .padding(horizontal = 4.dp, vertical = 2.dp)
                            )
                        }

                        Slider(
                            value = activeFraction.coerceIn(0f, 1f),
                            onValueChange = { next ->
                                isScrubbing = true
                                scrubFraction = next
                                interactionNonce++
                            },
                            onValueChangeFinished = {
                                val targetMs = (scrubFraction * totalDuration.coerceAtLeast(0L)).toLong()
                                isScrubbing = false
                                onSeekTo(targetMs)
                                interactionNonce++
                            },
                            colors = SliderDefaults.colors(
                                thumbColor = colorScheme.primary,
                                activeTrackColor = colorScheme.primary,
                                inactiveTrackColor = Color.White.copy(alpha = 0.28f),
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(if (isPhone) 32.dp else 40.dp)
                        )

                        Spacer(Modifier.height(if (isPhone) 4.dp else 6.dp))

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(bottomControlSpacing)
                        ) {
                            Surface(
                                onClick = {
                                    onSeekTo((currentPositionProvider() - skipBackSeconds * 1_000L).coerceAtLeast(0L))
                                    interactionNonce++
                                },
                                shape = CircleShape,
                                color = Color.White.copy(alpha = 0.14f),
                                modifier = Modifier.size(skipSize)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Rounded.Replay,
                                        contentDescription = "-${skipBackSeconds}s",
                                        tint = Color.White,
                                        modifier = Modifier.size(skipIconSize)
                                    )
                                }
                            }

                            Surface(
                                onClick = {
                                    onPrevious()
                                    interactionNonce++
                                },
                                shape = CircleShape,
                                color = Color.White.copy(alpha = 0.18f),
                                modifier = Modifier.size(prevNextSize)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        painter = painterResource(R.drawable.rounded_skip_previous_filled_24),
                                        contentDescription = stringResource(R.string.previous_track),
                                        tint = Color.White,
                                        modifier = Modifier.size(prevNextIconSize)
                                    )
                                }
                            }

                            Surface(
                                onClick = {
                                    onPlayPause()
                                    interactionNonce++
                                },
                                shape = RoundedCornerShape(playCorner),
                                color = colorScheme.primary,
                                modifier = Modifier.size(playSize)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        painter = painterResource(
                                            if (isPlaying) R.drawable.rounded_pause_filled_24
                                            else R.drawable.rounded_play_arrow_filled_24
                                        ),
                                        contentDescription = stringResource(if (isPlaying) R.string.cd_pause else R.string.cd_play),
                                        tint = colorScheme.onPrimary,
                                        modifier = Modifier.size(playIconSize)
                                    )
                                }
                            }

                            Surface(
                                onClick = {
                                    onNext()
                                    interactionNonce++
                                },
                                shape = CircleShape,
                                color = Color.White.copy(alpha = 0.18f),
                                modifier = Modifier.size(prevNextSize)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        painter = painterResource(R.drawable.rounded_skip_next_filled_24),
                                        contentDescription = stringResource(R.string.next_track),
                                        tint = Color.White,
                                        modifier = Modifier.size(prevNextIconSize)
                                    )
                                }
                            }

                            Surface(
                                onClick = {
                                    val upper = totalDuration.coerceAtLeast(0L)
                                    val target = currentPositionProvider() + skipForwardSeconds * 1_000L
                                    onSeekTo(if (upper > 0L) target.coerceAtMost(upper) else target)
                                    interactionNonce++
                                },
                                shape = CircleShape,
                                color = Color.White.copy(alpha = 0.14f),
                                modifier = Modifier.size(skipSize)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Rounded.FastForward,
                                        contentDescription = "+${skipForwardSeconds}s",
                                        tint = Color.White,
                                        modifier = Modifier.size(skipIconSize)
                                    )
                                }
                            }
                        }
                    }
                }
            }
            // In-window "Pick up where you left off?" overlay rendered right ON TOP of Fullscreen Video
            // so the user can always tap Resume or Start Over without the prompt getting trapped behind.
            val activeResumePrompt = resumePrompt
            if (activeResumePrompt != null) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.62f))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = { TrackResumePromptBus.clear(activeResumePrompt.mediaId) }
                        )
                        .padding(horizontal = safeHorizontal, vertical = 24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    PlayerSheetTheme {
                        TrackResumePromptCard(
                            prompt = activeResumePrompt,
                            onResume = {
                                TrackResumePromptBus.clear(activeResumePrompt.mediaId)
                                onSeekTo(activeResumePrompt.positionMs)
                            },
                            onStartOver = {
                                // Playback already started from 0:00 while this prompt was shown;
                                // keep playing seamlessly without jumping back to 0:00.
                                TrackResumePromptBus.startOver(activeResumePrompt.mediaId)
                            },
                            modifier = Modifier
                                .widthIn(max = 420.dp)
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    onClick = {}
                                )
                        )
                    }
                }
            }
        }
    }

    if (showSpeedSheet) {
        PlayerSheetTheme {
            PlaybackSpeedBottomSheet(
                speed = playbackSpeed,
                currentSongOnly = currentSongSpeedOnly,
                onSpeedChange = onSpeedChange,
                onCurrentSongOnlyChange = onCurrentSongSpeedOnlyChange,
                onDismiss = {
                    showSpeedSheet = false
                    interactionNonce++
                }
            )
        }
    }
}

@Composable
private fun VideoTopCircleButton(
    size: Dp,
    iconSize: Dp,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    containerColor: Color = Color.White.copy(alpha = 0.16f),
    contentColor: Color = Color.White,
) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = containerColor,
        modifier = Modifier.size(size)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = contentColor,
                modifier = Modifier.size(iconSize)
            )
        }
    }
}

private fun formatSpeedChip(speed: Float): String {
    val rounded = (speed * 100f).roundToInt() / 100f
    return when {
        rounded == rounded.toInt().toFloat() -> "${rounded.toInt()}.0×"
        (rounded * 10f) == (rounded * 10f).toInt().toFloat() -> "${rounded}×"
        else -> String.format(java.util.Locale.US, "%.2f×", rounded)
    }
}

@Composable
private fun VideoTextureHost(
    aspectRatio: Float,
    fillViewport: Boolean,
    isAttached: Boolean,
) {
    val safeRatio = aspectRatio.coerceIn(0.35f, 3.5f)
    var textureViewRef by remember { mutableStateOf<TextureView?>(null) }
    val lifecycleOwner = LocalLifecycleOwner.current
    var isScreenActive by remember {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED))
    }

    // Automatically detach the GPU video surface when the screen turns off or app backgrounds
    // (ON_STOP) so ExoPlayer's audio keeps playing seamlessly as background audio with zero wasted
    // GPU rendering, and re-attach instantly on ON_START when the screen turns back on.
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> isScreenActive = true
                Lifecycle.Event.ON_STOP -> isScreenActive = false
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val shouldAttachSurface = isAttached && isScreenActive
    DisposableEffect(textureViewRef, shouldAttachSurface) {
        val tv = textureViewRef
        if (tv != null && shouldAttachSurface) {
            VideoPlaybackBridge.pushTextureView(tv)
            onDispose { VideoPlaybackBridge.popTextureView(tv) }
        } else {
            onDispose {}
        }
    }

    BoxWithConstraints(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        val containerRatio = if (maxHeight > 0.dp) maxWidth / maxHeight else 16f / 9f
        val videoModifier = if (fillViewport) {
            if (safeRatio > containerRatio) {
                Modifier
                    .fillMaxHeight()
                    .aspectRatio(safeRatio, matchHeightConstraintsFirst = true)
            } else {
                Modifier
                    .fillMaxWidth()
                    .aspectRatio(safeRatio, matchHeightConstraintsFirst = false)
            }
        } else {
            if (safeRatio > containerRatio) {
                Modifier
                    .fillMaxWidth()
                    .aspectRatio(safeRatio, matchHeightConstraintsFirst = false)
            } else {
                Modifier
                    .fillMaxHeight()
                    .aspectRatio(safeRatio, matchHeightConstraintsFirst = true)
            }
        }

        AndroidView(
            factory = { ctx ->
                TextureView(ctx).also { tv ->
                    tv.keepScreenOn = true
                    textureViewRef = tv
                }
            },
            modifier = videoModifier
        )
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
