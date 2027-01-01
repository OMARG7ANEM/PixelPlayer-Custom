package com.pixel.player.presentation.components.player

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.content.res.Configuration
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Brightness6
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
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
import androidx.media3.common.Player
import com.pixel.player.R
import com.pixel.player.data.model.Song
import com.pixel.player.data.service.TrackResumePromptBus
import com.pixel.player.data.service.player.VideoPlaybackBridge
import com.pixel.player.data.service.player.VideoTrackOption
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

internal enum class VideoAspectMode { FIT, FILL, STRETCH }

private enum class VideoDragMode { NONE, HORIZONTAL_SEEK, BRIGHTNESS, VOLUME, PINCH }

/**
 * Hardware-accelerated video surface rendered directly inside the Full Player's cover frame
 * so video playback shares the exact Material 3 Expressive player UI, equalizer, speed, sleep
 * timer, output picker, subtitles, and background playback seamlessly.
 */
@Composable
internal fun EmbeddedPlayerVideoCard(
    aspectRatio: Float,
    resolutionLabel: String?,
    frameRate: Int? = null,
    isPlaying: Boolean = true,
    isAttached: Boolean,
    maxHeight: Dp,
    skipBackSeconds: Int,
    skipForwardSeconds: Int,
    onSkipByMs: (Long) -> Unit,
    onOpenFullscreen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val safeRatio = aspectRatio.coerceIn(0.55f, 2.4f)
    val haptic = LocalHapticFeedback.current
    val subtitleLines by VideoPlaybackBridge.activeSubtitleLines.collectAsStateWithLifecycle()

    var aspectMode by rememberSaveable { mutableStateOf(VideoAspectMode.FIT) }
    var skipFlashLabel by remember { mutableStateOf<String?>(null) }
    var skipFlashNonce by remember { mutableIntStateOf(0) }
    var lastSkipSide by remember { mutableIntStateOf(0) }
    var lastSkipAtMs by remember { mutableLongStateOf(0L) }
    var skipStreakSeconds by remember { mutableIntStateOf(0) }

    LaunchedEffect(skipFlashNonce) {
        if (skipFlashLabel != null) {
            delay(700L)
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
                .height(maxHeight.coerceIn(180.dp, 460.dp))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(skipBackSeconds, skipForwardSeconds) {
                        detectTapGestures(
                            onDoubleTap = { offset ->
                                val now = android.os.SystemClock.uptimeMillis()
                                val isLeft = offset.x < size.width / 2f
                                val side = if (isLeft) -1 else 1
                                val stepSec = if (isLeft) skipBackSeconds else skipForwardSeconds
                                val continuing = side == lastSkipSide && (now - lastSkipAtMs) <= 850L
                                skipStreakSeconds = if (continuing) skipStreakSeconds + stepSec else stepSec
                                lastSkipSide = side
                                lastSkipAtMs = now
                                if (isLeft) {
                                    onSkipByMs(-skipBackSeconds * 1_000L)
                                    skipFlashLabel = "-${skipStreakSeconds}s"
                                } else {
                                    onSkipByMs(skipForwardSeconds * 1_000L)
                                    skipFlashLabel = "+${skipStreakSeconds}s"
                                }
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                skipFlashNonce++
                            },
                            onTap = { onOpenFullscreen() }
                        )
                    },
                contentAlignment = Alignment.Center
            ) {
                VideoTextureHost(
                    aspectRatio = safeRatio,
                    aspectMode = aspectMode,
                    zoomScale = 1f,
                    isAttached = isAttached,
                    keepScreenOn = isPlaying && isAttached,
                )

                // Live subtitle overlay in Compact Card Mode
                if (subtitleLines.isNotEmpty()) {
                    VideoSubtitleOverlay(
                        lines = subtitleLines,
                        isPhone = true,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(horizontal = 14.dp, vertical = 14.dp)
                    )
                }

                // Top-end quality badge ("1080p · 60fps" or "1080p")
                val qualityBadge = remember(resolutionLabel, frameRate) {
                    buildString {
                        if (!resolutionLabel.isNullOrBlank()) append(resolutionLabel)
                        if (frameRate != null && frameRate > 0) {
                            if (isNotEmpty()) append(" · ")
                            append("${frameRate}fps")
                        }
                    }.takeIf { it.isNotEmpty() }
                }
                qualityBadge?.let { badge ->
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = Color.Black.copy(alpha = 0.62f),
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(12.dp)
                    ) {
                        Text(
                            text = badge,
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = RoundedSans,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }

                // Bottom-end Fit/Fill + Fullscreen pill buttons
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        onClick = {
                            aspectMode = if (aspectMode == VideoAspectMode.FIT) {
                                VideoAspectMode.FILL
                            } else {
                                VideoAspectMode.FIT
                            }
                        },
                        shape = CircleShape,
                        color = if (aspectMode == VideoAspectMode.FILL) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            Color.Black.copy(alpha = 0.64f)
                        },
                        modifier = Modifier.size(38.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.AspectRatio,
                                contentDescription = stringResource(R.string.video_aspect_toggle_cd),
                                tint = if (aspectMode == VideoAspectMode.FILL) {
                                    MaterialTheme.colorScheme.onPrimary
                                } else {
                                    Color.White
                                },
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }

                    Surface(
                        onClick = onOpenFullscreen,
                        shape = CircleShape,
                        color = Color.Black.copy(alpha = 0.64f),
                        modifier = Modifier.size(42.dp)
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
    val fullPlayerSlice by playerViewModel.fullPlayerSlice.collectAsStateWithLifecycle()
    val videoAspectRatio by VideoPlaybackBridge.videoAspectRatio.collectAsStateWithLifecycle()
    val videoResolutionLabel by VideoPlaybackBridge.videoResolutionLabel.collectAsStateWithLifecycle()
    val videoCodecLabel by VideoPlaybackBridge.videoCodecLabel.collectAsStateWithLifecycle()
    val videoFrameRate by VideoPlaybackBridge.videoFrameRate.collectAsStateWithLifecycle()
    val audioTracks by VideoPlaybackBridge.audioTracks.collectAsStateWithLifecycle()
    val subtitleTracks by VideoPlaybackBridge.subtitleTracks.collectAsStateWithLifecycle()
    val subtitleLines by VideoPlaybackBridge.activeSubtitleLines.collectAsStateWithLifecycle()

    val defaultPlaybackSpeed by playerViewModel.defaultPlaybackSpeed.collectAsStateWithLifecycle()
    val songPlaybackSpeed by playerViewModel.currentSongPlaybackSpeed.collectAsStateWithLifecycle()
    val skipBackSeconds by playerViewModel.skipBackSeconds.collectAsStateWithLifecycle()
    val skipForwardSeconds by playerViewModel.skipForwardSeconds.collectAsStateWithLifecycle()

    var showAudioOutputSheet by rememberSaveable { mutableStateOf(false) }
    var showVideoInfoSheet by rememberSaveable { mutableStateOf(false) }
    var showSleepTimerSheet by rememberSaveable { mutableStateOf(false) }
    var showTracksSheet by rememberSaveable { mutableStateOf(false) }

    CompositionLocalProvider(LocalMaterialTheme provides colorScheme) {
        if (song == null) {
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
        val audioQualityInfo = remember(
            song,
            fullPlayerSlice.audioMetadata,
            resolvedResolution,
            videoCodecLabel,
            videoFrameRate
        ) {
            val decoded = fullPlayerSlice.audioMetadata.takeIf { it.mediaId == song.id }
            val filePath = song.path.takeIf { !song.contentUriString.startsWith("http") }
            AudioQualityInfo(
                mimeType = decoded?.mimeType ?: song.mimeType,
                bitrate = decoded?.bitrate ?: song.bitrate,
                sampleRate = decoded?.sampleRate ?: song.sampleRate,
                bitDepth = decoded?.bitDepth,
                channelCount = decoded?.channelCount,
                filePath = filePath,
                videoContainerLabel = AudioQualityInfo.videoContainerLabelFor(song.mimeType, filePath),
                videoCodecLabel = videoCodecLabel,
                videoResolutionLabel = resolvedResolution,
                videoFrameRate = videoFrameRate,
            )
        }

        FullscreenVideoDialog(
            song = song,
            aspectRatio = videoAspectRatio,
            resolutionLabel = resolvedResolution,
            frameRate = videoFrameRate,
            subtitleLines = subtitleLines,
            hasMultipleTracksOrSubs = audioTracks.size > 1 || subtitleTracks.isNotEmpty(),
            repeatMode = stableState.repeatMode,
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
            onCycleRepeatMode = playerViewModel::cycleRepeatMode,
            onOpenAudioOutput = { showAudioOutputSheet = true },
            onOpenTracksSheet = { showTracksSheet = true },
            onOpenSleepTimer = { showSleepTimerSheet = true },
            onOpenVideoInfo = { showVideoInfoSheet = true },
            onEnteredFullscreen = {
                if (playerViewModel.sheetState.value == PlayerSheetState.EXPANDED) {
                    playerViewModel.collapsePlayerSheetImmediately()
                }
            },
            onEnterBackgroundAudio = {
                VideoPlaybackBridge.closeFullscreen(rememberCompactCard = false)
            },
            onPrepareSwitchToCompactView = {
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

        if (showVideoInfoSheet) {
            PlayerSheetTheme {
                AudioInfoBottomSheet(
                    info = audioQualityInfo,
                    onDismiss = { showVideoInfoSheet = false }
                )
            }
        }

        if (showSleepTimerSheet) {
            PlayerSleepTimerSheet(
                playerViewModel = playerViewModel,
                onDismiss = { showSleepTimerSheet = false }
            )
        }

        if (showTracksSheet) {
            PlayerSheetTheme {
                VideoTracksBottomSheet(
                    audioTracks = audioTracks,
                    subtitleTracks = subtitleTracks,
                    onSelectAudio = { opt ->
                        VideoPlaybackBridge.selectAudioTrack(opt)
                        showTracksSheet = false
                    },
                    onSelectSubtitle = { opt ->
                        VideoPlaybackBridge.selectSubtitleTrack(opt)
                        showTracksSheet = false
                    },
                    onDismiss = { showTracksSheet = false }
                )
            }
        }
    }
}

/**
 * Immersive edge-to-edge Fullscreen Video Player matching PixelPlayer's Material 3 Expressive UI,
 * with display-cutout safe controls, phone/tablet responsive sizing, floating title under the top
 * bar, horizontal swipe-to-seek, brightness/volume swipes, smooth pinch-to-zoom (Fit/Fill/Stretch),
 * live embedded subtitles, audio & subtitle track selector, Sleep Timer, Video Info, Repeat Mode,
 * audio-style PlaybackSpeedBottomSheet, press-and-hold 2× fast-forward, cumulative double-tap skip,
 * background audio mode, Connect Device output switcher, in-window Resume prompt, and battery-safe
 * keep-screen-on only while actively playing.
 */
@Composable
internal fun FullscreenVideoDialog(
    song: Song,
    aspectRatio: Float,
    resolutionLabel: String?,
    frameRate: Int?,
    subtitleLines: List<String>,
    hasMultipleTracksOrSubs: Boolean,
    repeatMode: Int,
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
    onCycleRepeatMode: () -> Unit,
    onOpenAudioOutput: () -> Unit,
    onOpenTracksSheet: () -> Unit,
    onOpenSleepTimer: () -> Unit,
    onOpenVideoInfo: () -> Unit,
    onEnteredFullscreen: () -> Unit,
    onEnterBackgroundAudio: () -> Unit,
    onPrepareSwitchToCompactView: () -> Unit,
    onSwitchToCompactView: () -> Unit,
    onBackToLibrary: () -> Unit,
) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val configuration = LocalConfiguration.current
    val animationSpeed = LocalAnimationSpeed.current
    // null = system sensor; Landscape or Portrait when user explicitly toggles rotation.
    var lockedOrientation by rememberSaveable { mutableStateOf<Int?>(null) }

    DisposableEffect(activity, lockedOrientation) {
        if (activity != null && lockedOrientation != null) {
            activity.requestedOrientation = lockedOrientation!!
        }
        onDispose {
            if (activity != null && lockedOrientation != null) {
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

        val isPlayingNow = isPlayingProvider()

        DisposableEffect(dialogWindow, view) {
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

        // Only hold FLAG_KEEP_SCREEN_ON while actively playing so paused videos let the screen
        // sleep naturally and never drain battery overnight.
        DisposableEffect(dialogWindow, isPlayingNow) {
            if (isPlayingNow) {
                dialogWindow?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            } else {
                dialogWindow?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
            onDispose {}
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
                frameRate = frameRate,
                subtitleLines = subtitleLines,
                hasMultipleTracksOrSubs = hasMultipleTracksOrSubs,
                repeatMode = repeatMode,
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
                onCycleRepeatMode = onCycleRepeatMode,
                onOpenAudioOutput = onOpenAudioOutput,
                onOpenTracksSheet = onOpenTracksSheet,
                onOpenSleepTimer = onOpenSleepTimer,
                onOpenVideoInfo = onOpenVideoInfo,
                onEnterBackgroundAudio = { animateExit(action = onEnterBackgroundAudio) },
                onToggleOrientation = {
                    val isCurrentlyLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
                    lockedOrientation = if (isCurrentlyLandscape) {
                        ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
                    } else {
                        ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                    }
                },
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FullscreenVideoContent(
    song: Song,
    aspectRatio: Float,
    resolutionLabel: String?,
    frameRate: Int?,
    subtitleLines: List<String>,
    hasMultipleTracksOrSubs: Boolean,
    repeatMode: Int,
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
    onCycleRepeatMode: () -> Unit,
    onOpenAudioOutput: () -> Unit,
    onOpenTracksSheet: () -> Unit,
    onOpenSleepTimer: () -> Unit,
    onOpenVideoInfo: () -> Unit,
    onEnterBackgroundAudio: () -> Unit,
    onToggleOrientation: () -> Unit,
    onSwitchToCompactView: () -> Unit,
    onBackToLibrary: () -> Unit,
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val colorScheme = LocalMaterialTheme.current
    val animationSpeed = LocalAnimationSpeed.current
    val coroutineScope = rememberCoroutineScope()
    val isPlaying = isPlayingProvider()

    var showControls by remember { mutableStateOf(true) }
    var controlsLocked by rememberSaveable { mutableStateOf(false) }
    var aspectMode by rememberSaveable { mutableStateOf(VideoAspectMode.FIT) }
    var userZoom by remember { mutableFloatStateOf(1f) }
    var showRemainingTime by rememberSaveable { mutableStateOf(false) }
    var showSpeedSheet by remember { mutableStateOf(false) }
    var showMoreSheet by remember { mutableStateOf(false) }
    var interactionNonce by remember { mutableIntStateOf(0) }

    var isScrubbing by remember { mutableStateOf(false) }
    var scrubFraction by remember { mutableFloatStateOf(0f) }

    // Horizontal swipe-to-seek HUD state
    var swipeSeekTargetMs by remember { mutableLongStateOf(-1L) }
    var swipeSeekDeltaMs by remember { mutableLongStateOf(0L) }
    var isGestureDragging by remember { mutableStateOf(false) }

    // Cumulative double-tap skip streak & transient status badge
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
    val latestDuration by rememberUpdatedState(totalDuration)
    val latestPositionProvider by rememberUpdatedState(currentPositionProvider)
    val latestOnSeekTo by rememberUpdatedState(onSeekTo)

    DisposableEffect(Unit) {
        onDispose {
            if (isHoldSpeedBoost) {
                latestOnSpeedChange(savedSpeedBeforeHold)
            }
        }
    }

    val fitLabel = stringResource(R.string.video_aspect_fit)
    val fillLabel = stringResource(R.string.video_aspect_fill)
    val stretchLabel = stringResource(R.string.video_aspect_stretch)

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

    LaunchedEffect(
        showControls,
        isPlaying,
        interactionNonce,
        isScrubbing,
        showSpeedSheet,
        showMoreSheet,
        isHoldSpeedBoost,
        isGestureDragging,
        resumePrompt
    ) {
        if (
            showControls &&
            isPlaying &&
            !isScrubbing &&
            !showSpeedSheet &&
            !showMoreSheet &&
            !isHoldSpeedBoost &&
            !isGestureDragging &&
            resumePrompt == null
        ) {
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

        val animatedZoom by animateFloatAsState(
            targetValue = userZoom,
            animationSpec = spring(
                dampingRatio = Spring.DampingRatioNoBouncy,
                stiffness = Spring.StiffnessMedium
            ),
            label = "videoPinchZoom"
        )

        val subtitleBottomPadding by animateDpAsState(
            targetValue = if (showControls && !controlsLocked && !isHoldSpeedBoost) {
                safeBottom + if (isPhone) 124.dp else 156.dp
            } else {
                safeBottom + 18.dp
            },
            animationSpec = tween(animationSpeed.scaledDuration(180)),
            label = "videoSubtitleOffset"
        )

        Box(
            modifier = Modifier
                .fillMaxSize()
                // Unified conflict-free gesture layer:
                // - 2-finger pinch: smooth zoom 1.0x..2.5x + auto Fit/Fill feel
                // - 1-finger horizontal drag: MX-style swipe-to-seek with floating time delta
                // - 1-finger left vertical drag: brightness control
                // - 1-finger right vertical drag: media volume control
                .pointerInput(controlsLocked, dialogWindow, audioManager, maxVolume) {
                    val touchSlopPx = viewConfiguration.touchSlop.coerceAtLeast(16f)
                    awaitEachGesture {
                        var dragMode = VideoDragMode.NONE
                        var totalDx = 0f
                        var totalDy = 0f
                        var startX = 0f
                        var startPosMs = 0L
                        var initialPinchDist = 0f
                        var initialZoomAtPinch = 1f

                        try {
                            while (true) {
                                val event = awaitPointerEvent()
                                val pressed = event.changes.filter { it.pressed }
                                if (pressed.isEmpty()) break
                                if (controlsLocked) continue

                                if (pressed.size >= 2) {
                                    val p1 = pressed[0].position
                                    val p2 = pressed[1].position
                                    val dist = hypot((p1.x - p2.x).toDouble(), (p1.y - p2.y).toDouble()).toFloat()
                                    if (dragMode != VideoDragMode.PINCH) {
                                        dragMode = VideoDragMode.PINCH
                                        isGestureDragging = true
                                        gestureHudKind = null
                                        swipeSeekTargetMs = -1L
                                        initialPinchDist = dist.coerceAtLeast(1f)
                                        initialZoomAtPinch = userZoom
                                    } else {
                                        val ratio = dist / initialPinchDist
                                        val nextZoom = (initialZoomAtPinch * ratio).coerceIn(1f, 2.5f)
                                        userZoom = if (nextZoom < 1.05f) 1f else nextZoom
                                        skipFlashLabel = if (userZoom <= 1.01f) {
                                            fitLabel
                                        } else {
                                            String.format(java.util.Locale.US, "%.1f×", userZoom)
                                        }
                                        skipFlashNonce++
                                    }
                                    pressed.forEach { it.consume() }
                                    continue
                                }

                                if (dragMode == VideoDragMode.PINCH) continue

                                val change = pressed[0]
                                if (startX == 0f) startX = change.position.x
                                val delta = change.positionChange()
                                if (delta.x == 0f && delta.y == 0f) continue

                                totalDx += delta.x
                                totalDy += delta.y

                                if (dragMode == VideoDragMode.NONE) {
                                    val absX = abs(totalDx)
                                    val absY = abs(totalDy)
                                    if (absX > touchSlopPx && absX > absY * 1.25f) {
                                        if (latestDuration > 0L) {
                                            dragMode = VideoDragMode.HORIZONTAL_SEEK
                                            isGestureDragging = true
                                            startPosMs = latestPositionProvider()
                                            swipeSeekTargetMs = startPosMs
                                            swipeSeekDeltaMs = 0L
                                        }
                                    } else if (absY > touchSlopPx && absY > absX * 1.25f) {
                                        val isLeft = startX < size.width / 2f
                                        dragMode = if (isLeft) VideoDragMode.BRIGHTNESS else VideoDragMode.VOLUME
                                        isGestureDragging = true
                                        if (!isLeft && audioManager != null) {
                                            volumeFraction =
                                                (audioManager.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / maxVolume)
                                                    .coerceIn(0f, 1f)
                                        }
                                    }
                                }

                                when (dragMode) {
                                    VideoDragMode.HORIZONTAL_SEEK -> {
                                        change.consume()
                                        val dur = latestDuration.coerceAtLeast(1L)
                                        // Full-width horizontal swipe covers up to 90s (or full video if shorter).
                                        val maxSpanMs = minOf(dur, 90_000L).coerceAtLeast(15_000L)
                                        val frac = totalDx / size.width.coerceAtLeast(1).toFloat()
                                        val rawDelta = (frac * maxSpanMs).toLong()
                                        val clampedTarget = (startPosMs + rawDelta).coerceIn(0L, dur)
                                        swipeSeekTargetMs = clampedTarget
                                        swipeSeekDeltaMs = clampedTarget - startPosMs
                                    }
                                    VideoDragMode.BRIGHTNESS -> {
                                        change.consume()
                                        val step = -delta.y / (size.height.coerceAtLeast(1) * 0.65f)
                                        brightnessFraction = (brightnessFraction + step).coerceIn(0.05f, 1f)
                                        dialogWindow?.let { win ->
                                            val lp = win.attributes
                                            lp.screenBrightness = brightnessFraction
                                            win.attributes = lp
                                        }
                                        gestureHudKind = "brightness"
                                        gestureHudFraction = brightnessFraction
                                    }
                                    VideoDragMode.VOLUME -> {
                                        change.consume()
                                        val step = -delta.y / (size.height.coerceAtLeast(1) * 0.65f)
                                        volumeFraction = (volumeFraction + step).coerceIn(0f, 1f)
                                        val idx = (volumeFraction * maxVolume).roundToInt().coerceIn(0, maxVolume)
                                        audioManager?.setStreamVolume(AudioManager.STREAM_MUSIC, idx, 0)
                                        gestureHudKind = "volume"
                                        gestureHudFraction = volumeFraction
                                    }
                                    else -> Unit
                                }
                            }
                        } finally {
                            if (dragMode == VideoDragMode.HORIZONTAL_SEEK && swipeSeekTargetMs >= 0L) {
                                latestOnSeekTo(swipeSeekTargetMs)
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                            swipeSeekTargetMs = -1L
                            swipeSeekDeltaMs = 0L
                            gestureHudKind = null
                            isGestureDragging = false
                        }
                    }
                }
                .pointerInput(controlsLocked, skipBackSeconds, skipForwardSeconds) {
                    detectTapGestures(
                        onPress = {
                            if (controlsLocked) return@detectTapGestures
                            val holdJob = coroutineScope.launch {
                                delay(340L)
                                if (!controlsLocked && latestIsPlaying && !isGestureDragging) {
                                    savedSpeedBeforeHold = latestSpeed
                                    isHoldSpeedBoost = true
                                    suppressNextTap = true
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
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
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            skipFlashNonce++
                        }
                    )
                },
            contentAlignment = Alignment.Center
        ) {
            VideoTextureHost(
                aspectRatio = aspectRatio,
                aspectMode = aspectMode,
                zoomScale = animatedZoom,
                isAttached = true,
                keepScreenOn = isPlaying,
            )

            // Live embedded subtitle overlay (lifts cleanly above bottom controls when visible)
            if (subtitleLines.isNotEmpty()) {
                VideoSubtitleOverlay(
                    lines = subtitleLines,
                    isPhone = isPhone,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(horizontal = safeHorizontal + 12.dp)
                        .padding(bottom = subtitleBottomPadding)
                )
            }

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

            // Horizontal swipe-to-seek HUD pill
            AnimatedVisibility(
                visible = swipeSeekTargetMs >= 0L,
                enter = fadeIn(tween(90)),
                exit = fadeOut(tween(160))
            ) {
                val deltaSec = (swipeSeekDeltaMs / 1_000L)
                val sign = if (deltaSec >= 0L) "+" else "-"
                val absSec = abs(deltaSec)
                val deltaText = if (absSec >= 60L) {
                    "$sign${formatDuration(absSec * 1_000L)}"
                } else {
                    "$sign${absSec}s"
                }
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = Color.Black.copy(alpha = 0.78f)
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = deltaText,
                            style = if (isPhone) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleLarge,
                            fontFamily = RoundedSans,
                            fontWeight = FontWeight.Bold,
                            color = colorScheme.primary
                        )
                        Text(
                            text = "${formatDuration(swipeSeekTargetMs.coerceAtLeast(0L))} / ${formatDuration(totalDuration)}",
                            style = MaterialTheme.typography.labelLarge,
                            fontFamily = RoundedSans,
                            color = Color.White.copy(alpha = 0.9f)
                        )
                    }
                }
            }

            // Gesture brightness / volume pill HUD with crisp progress bar
            AnimatedVisibility(
                visible = gestureHudKind != null,
                enter = fadeIn(tween(100)),
                exit = fadeOut(tween(200))
            ) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = Color.Black.copy(alpha = 0.78f),
                ) {
                    Column(
                        modifier = Modifier
                            .widthIn(min = 148.dp)
                            .padding(horizontal = 18.dp, vertical = 12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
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
                        Box(
                            modifier = Modifier
                                .width(116.dp)
                                .height(4.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.24f))
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(gestureHudFraction.coerceIn(0f, 1f))
                                    .fillMaxHeight()
                                    .background(colorScheme.primary)
                            )
                        }
                    }
                }
            }

            // Double-tap skip / Fit-Fill-Stretch / Zoom feedback badge
            AnimatedVisibility(
                visible = skipFlashLabel != null && swipeSeekTargetMs < 0L,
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
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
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
                visible = showControls && !controlsLocked && !isHoldSpeedBoost && swipeSeekTargetMs < 0L,
                enter = fadeIn(tween(animationSpeed.scaledDuration(180))),
                exit = fadeOut(tween(animationSpeed.scaledDuration(180))),
                modifier = Modifier.fillMaxSize()
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    // Top scrim: clean controls row + floating non-distracting title underneath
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
                                VideoTopCircleButton(
                                    size = topBtnSize,
                                    iconSize = topIconSize,
                                    icon = Icons.AutoMirrored.Rounded.ArrowBack,
                                    contentDescription = stringResource(R.string.video_back_to_library_cd),
                                    onClick = onBackToLibrary
                                )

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

                                // Cycle Fit -> Fill -> Stretch (+ reset pinch zoom)
                                VideoTopCircleButton(
                                    size = topBtnSize,
                                    iconSize = topIconSize,
                                    icon = Icons.Rounded.AspectRatio,
                                    contentDescription = stringResource(R.string.video_aspect_toggle_cd),
                                    containerColor = if (aspectMode != VideoAspectMode.FIT || userZoom > 1.02f) {
                                        colorScheme.primary
                                    } else {
                                        Color.White.copy(alpha = 0.16f)
                                    },
                                    contentColor = if (aspectMode != VideoAspectMode.FIT || userZoom > 1.02f) {
                                        colorScheme.onPrimary
                                    } else {
                                        Color.White
                                    },
                                    onClick = {
                                        userZoom = 1f
                                        aspectMode = when (aspectMode) {
                                            VideoAspectMode.FIT -> VideoAspectMode.FILL
                                            VideoAspectMode.FILL -> VideoAspectMode.STRETCH
                                            VideoAspectMode.STRETCH -> VideoAspectMode.FIT
                                        }
                                        skipFlashLabel = when (aspectMode) {
                                            VideoAspectMode.FIT -> fitLabel
                                            VideoAspectMode.FILL -> fillLabel
                                            VideoAspectMode.STRETCH -> stretchLabel
                                        }
                                        skipFlashNonce++
                                        interactionNonce++
                                    }
                                )

                                // Smart Landscape <-> Portrait toggle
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
                                    icon = Icons.Rounded.LockOpen,
                                    contentDescription = stringResource(R.string.video_lock_controls_cd),
                                    onClick = {
                                        controlsLocked = true
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        interactionNonce++
                                    }
                                )

                                // More options (Audio/Subtitles, Output, Repeat, Sleep Timer, Video Info)
                                VideoTopCircleButton(
                                    size = topBtnSize,
                                    iconSize = topIconSize,
                                    icon = Icons.Rounded.MoreVert,
                                    contentDescription = stringResource(R.string.video_more_options_cd),
                                    onClick = {
                                        showMoreSheet = true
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
                            val badgeText = remember(resolutionLabel, frameRate) {
                                buildString {
                                    if (!resolutionLabel.isNullOrBlank()) append(resolutionLabel)
                                    if (frameRate != null && frameRate > 0) {
                                        if (isNotEmpty()) append(" · ")
                                        append("${frameRate}fps")
                                    }
                                }.takeIf { it.isNotEmpty() }
                            }
                            badgeText?.let { res ->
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

                        // Floating live scrub timestamp pill while dragging the bottom seekbar
                        AnimatedVisibility(
                            visible = isScrubbing && totalDuration > 0L,
                            enter = fadeIn(tween(80)),
                            exit = fadeOut(tween(120))
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = Color.Black.copy(alpha = 0.78f),
                                modifier = Modifier.padding(bottom = 6.dp)
                            ) {
                                Text(
                                    text = "${formatDuration(shownMs)}  (-${formatDuration((totalDuration - shownMs).coerceAtLeast(0L))})",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontFamily = RoundedSans,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                                )
                            }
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

    if (showMoreSheet) {
        PlayerSheetTheme {
            VideoMoreOptionsBottomSheet(
                repeatMode = repeatMode,
                hasTracksOrSubtitles = hasMultipleTracksOrSubs,
                onOpenTracks = {
                    showMoreSheet = false
                    onOpenTracksSheet()
                },
                onOpenAudioOutput = {
                    showMoreSheet = false
                    onOpenAudioOutput()
                },
                onCycleRepeatMode = {
                    onCycleRepeatMode()
                    interactionNonce++
                },
                onOpenSleepTimer = {
                    showMoreSheet = false
                    onOpenSleepTimer()
                },
                onOpenVideoInfo = {
                    showMoreSheet = false
                    onOpenVideoInfo()
                },
                onDismiss = {
                    showMoreSheet = false
                    interactionNonce++
                }
            )
        }
    }
}

@Composable
private fun VideoSubtitleOverlay(
    lines: List<String>,
    isPhone: Boolean,
    modifier: Modifier = Modifier,
) {
    val text = remember(lines) { lines.joinToString("\n") }
    if (text.isBlank()) return
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = Color.Black.copy(alpha = 0.72f),
        modifier = modifier
    ) {
        Text(
            text = text,
            style = if (isPhone) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.titleMedium,
            fontFamily = RoundedSans,
            fontWeight = FontWeight.Medium,
            color = Color.White,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun VideoMoreOptionsBottomSheet(
    repeatMode: Int,
    hasTracksOrSubtitles: Boolean,
    onOpenTracks: () -> Unit,
    onOpenAudioOutput: () -> Unit,
    onCycleRepeatMode: () -> Unit,
    onOpenSleepTimer: () -> Unit,
    onOpenVideoInfo: () -> Unit,
    onDismiss: () -> Unit,
) {
    val repeatLabel = when (repeatMode) {
        Player.REPEAT_MODE_ONE -> stringResource(R.string.video_repeat_one)
        Player.REPEAT_MODE_ALL -> stringResource(R.string.video_repeat_all)
        else -> stringResource(R.string.video_repeat_off)
    }
    val repeatIcon = if (repeatMode == Player.REPEAT_MODE_ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalSheetState(skipPartiallyExpanded = true)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = stringResource(R.string.video_more_sheet_title),
                style = MaterialTheme.typography.titleLarge,
                fontFamily = RoundedSans,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(bottom = 4.dp)
            )

            VideoOptionSheetRow(
                icon = Icons.Rounded.Subtitles,
                title = stringResource(R.string.video_tracks_sheet_title),
                subtitle = if (hasTracksOrSubtitles) null else stringResource(R.string.video_no_subtitles),
                onClick = onOpenTracks
            )

            VideoOptionSheetRow(
                icon = Icons.Rounded.Headphones,
                title = stringResource(R.string.connect_device_title),
                onClick = onOpenAudioOutput
            )

            VideoOptionSheetRow(
                icon = repeatIcon,
                title = repeatLabel,
                highlighted = repeatMode != Player.REPEAT_MODE_OFF,
                onClick = onCycleRepeatMode
            )

            VideoOptionSheetRow(
                icon = Icons.Rounded.Bedtime,
                title = stringResource(R.string.video_sleep_timer_label),
                onClick = onOpenSleepTimer
            )

            VideoOptionSheetRow(
                icon = Icons.Rounded.Info,
                title = stringResource(R.string.video_info_action),
                onClick = onOpenVideoInfo
            )
        }
    }
}

@Composable
private fun VideoOptionSheetRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String? = null,
    highlighted: Boolean = false,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = if (highlighted) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        },
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (highlighted) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.primary
                },
                modifier = Modifier.size(22.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontFamily = RoundedSans,
                    fontWeight = FontWeight.SemiBold,
                    color = if (highlighted) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    }
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = RoundedSans,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun VideoTracksBottomSheet(
    audioTracks: List<VideoTrackOption>,
    subtitleTracks: List<VideoTrackOption>,
    onSelectAudio: (VideoTrackOption) -> Unit,
    onSelectSubtitle: (VideoTrackOption?) -> Unit,
    onDismiss: () -> Unit,
) {
    val anySubtitleSelected = subtitleTracks.any { it.isSelected }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalSheetState(skipPartiallyExpanded = true)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = stringResource(R.string.video_tracks_sheet_title),
                style = MaterialTheme.typography.titleLarge,
                fontFamily = RoundedSans,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(bottom = 4.dp)
            )

            if (audioTracks.isNotEmpty()) {
                Text(
                    text = stringResource(R.string.video_audio_tracks_label),
                    style = MaterialTheme.typography.labelLarge,
                    fontFamily = RoundedSans,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = 4.dp)
                )
                audioTracks.forEach { track ->
                    VideoTrackChoiceRow(
                        label = track.label,
                        selected = track.isSelected,
                        onClick = { onSelectAudio(track) }
                    )
                }
                HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))
            }

            Text(
                text = stringResource(R.string.video_subtitles_label),
                style = MaterialTheme.typography.labelLarge,
                fontFamily = RoundedSans,
                color = MaterialTheme.colorScheme.primary
            )

            if (subtitleTracks.isEmpty()) {
                Text(
                    text = stringResource(R.string.video_no_subtitles),
                    style = MaterialTheme.typography.bodyMedium,
                    fontFamily = RoundedSans,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 6.dp)
                )
            } else {
                VideoTrackChoiceRow(
                    label = stringResource(R.string.video_subtitles_off),
                    selected = !anySubtitleSelected,
                    onClick = { onSelectSubtitle(null) }
                )
                subtitleTracks.forEach { sub ->
                    VideoTrackChoiceRow(
                        label = sub.label,
                        selected = sub.isSelected,
                        onClick = { onSelectSubtitle(sub) }
                    )
                }
            }
        }
    }
}

@Composable
private fun VideoTrackChoiceRow(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = if (selected) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        },
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge,
                fontFamily = RoundedSans,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = if (selected) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
                modifier = Modifier.weight(1f)
            )
            if (selected) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(20.dp)
                )
            }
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
    aspectMode: VideoAspectMode,
    zoomScale: Float,
    isAttached: Boolean,
    keepScreenOn: Boolean,
) {
    val safeRatio = aspectRatio.coerceIn(0.35f, 3.5f)
    var textureViewRef by remember { mutableStateOf<TextureView?>(null) }
    val lifecycleOwner = LocalLifecycleOwner.current
    var isScreenActive by remember {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED))
    }

    // Automatically detach the GPU video surface when the screen turns off or app backgrounds
    // (ON_STOP) so VideoPlaybackBridge disables video decoding for background audio savings,
    // and re-attach instantly on ON_START when returning.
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
        val baseModifier = when (aspectMode) {
            VideoAspectMode.STRETCH -> Modifier.fillMaxSize()
            VideoAspectMode.FILL -> {
                if (safeRatio > containerRatio) {
                    Modifier
                        .fillMaxHeight()
                        .aspectRatio(safeRatio, matchHeightConstraintsFirst = true)
                } else {
                    Modifier
                        .fillMaxWidth()
                        .aspectRatio(safeRatio, matchHeightConstraintsFirst = false)
                }
            }
            VideoAspectMode.FIT -> {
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
        }

        val videoModifier = if (abs(zoomScale - 1f) > 0.005f) {
            baseModifier.graphicsLayer {
                scaleX = zoomScale
                scaleY = zoomScale
            }
        } else {
            baseModifier
        }

        AndroidView(
            factory = { ctx ->
                TextureView(ctx).also { tv ->
                    tv.keepScreenOn = keepScreenOn
                    textureViewRef = tv
                }
            },
            update = { tv ->
                if (tv.keepScreenOn != keepScreenOn) {
                    tv.keepScreenOn = keepScreenOn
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
