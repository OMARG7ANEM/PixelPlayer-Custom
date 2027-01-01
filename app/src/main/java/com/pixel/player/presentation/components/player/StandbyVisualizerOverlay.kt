package com.pixel.player.presentation.components.player

import android.content.Context
import android.os.Build
import android.text.format.DateFormat
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.OpenWith
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import com.pixel.player.R
import com.pixel.player.data.equalizer.AudioVisualizerBus
import com.pixel.player.data.model.Lyrics
import com.pixel.player.data.model.Song
import com.pixel.player.presentation.components.LocalMaterialTheme
import com.pixel.player.presentation.components.SmartImage
import com.pixel.player.presentation.components.rememberModalSheetState
import com.pixel.player.presentation.components.scoped.rememberSmoothProgress
import com.pixel.player.presentation.utils.LocalPowerSaveMode
import com.pixel.player.ui.theme.LocalAnimationSpeed
import com.pixel.player.ui.theme.RoundedSans
import com.pixel.player.utils.formatDuration
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

private enum class StandbySurfaceMode { VISUALIZER, STANDBY }

private enum class VisualizerStyle(val labelRes: Int) {
    BARS(R.string.visualizer_style_bars),
    MIRROR(R.string.visualizer_style_mirror),
    WAVE(R.string.visualizer_style_wave),
    ORB(R.string.visualizer_style_orb),
}

internal enum class StandbyClockStyle(val labelRes: Int) {
    VINYL(R.string.standby_clock_vinyl),
    MODERN(R.string.standby_clock_modern),
    MINIMAL(R.string.standby_clock_minimal),
    STACKED(R.string.standby_clock_stacked),
}

private enum class CanvasBackgroundPreset(val labelRes: Int) {
    VINYL_WARM(R.string.visualizer_bg_vinyl_warm),
    AMOLED(R.string.visualizer_bg_amoled),
    MIDNIGHT(R.string.visualizer_bg_midnight),
    CHARCOAL(R.string.visualizer_bg_charcoal),
    ALBUM_DARK(R.string.visualizer_bg_album),
}

private enum class AccentPalettePreset(val labelRes: Int) {
    ALBUM(R.string.visualizer_accent_album),
    CYAN(R.string.visualizer_accent_cyan),
    AMBER(R.string.visualizer_accent_amber),
    ROSE(R.string.visualizer_accent_rose),
    MONO(R.string.visualizer_accent_mono),
}

/** Which part of the split stage is currently targeted in Move & Resize mode. */
internal enum class StandbyAdjustTarget { LEFT, RIGHT, BOTH }

@Immutable
internal data class StandbyPaneTransform(
    val offsetX: Float = 0f,
    val offsetY: Float = 0f,
    val scale: Float = 1f,
) {
    fun transformed(dx: Float, dy: Float, zoom: Float, maxX: Float, maxY: Float): StandbyPaneTransform =
        StandbyPaneTransform(
            offsetX = (offsetX + dx).coerceIn(-maxX, maxX),
            offsetY = (offsetY + dy).coerceIn(-maxY, maxY),
            scale = (scale * zoom).coerceIn(0.55f, 1.55f),
        )

    fun withScaleStep(delta: Float): StandbyPaneTransform =
        copy(scale = (scale + delta).coerceIn(0.55f, 1.55f))
}

private data class StandbySavedSettings(
    val mode: StandbySurfaceMode = StandbySurfaceMode.VISUALIZER,
    val visualizerStyle: VisualizerStyle = VisualizerStyle.BARS,
    val standbyStyle: StandbyClockStyle = StandbyClockStyle.VINYL,
    val visualizerBg: CanvasBackgroundPreset = CanvasBackgroundPreset.MIDNIGHT,
    val standbyBg: CanvasBackgroundPreset = CanvasBackgroundPreset.VINYL_WARM,
    val accentPreset: AccentPalettePreset = AccentPalettePreset.ALBUM,
    val sensitivity: Float = 1.0f,
    val showAlbumArt: Boolean = true,
    val showDate: Boolean = true,
    val showLyrics: Boolean = true,
    val showPlaybackBar: Boolean = true,
    val portraitLeft: StandbyPaneTransform = StandbyPaneTransform(),
    val portraitRight: StandbyPaneTransform = StandbyPaneTransform(),
    val landscapeLeft: StandbyPaneTransform = StandbyPaneTransform(),
    val landscapeRight: StandbyPaneTransform = StandbyPaneTransform(),
)

/** Lightweight asynchronous SharedPreferences store for Standby & Visualizer customization. */
private object StandbyVisualizerPrefs {
    private const val PREFS_NAME = "standby_visualizer_prefs"

    fun load(context: Context): StandbySavedSettings {
        val prefs = runCatching {
            context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        }.getOrNull() ?: return StandbySavedSettings()

        fun <T : Enum<T>> readEnum(key: String, values: List<T>, fallback: T): T {
            val raw = prefs.getString(key, null) ?: return fallback
            return values.firstOrNull { it.name == raw } ?: fallback
        }

        fun readPane(prefix: String): StandbyPaneTransform = StandbyPaneTransform(
            offsetX = prefs.getFloat("${prefix}_x", 0f),
            offsetY = prefs.getFloat("${prefix}_y", 0f),
            scale = prefs.getFloat("${prefix}_s", 1f).coerceIn(0.55f, 1.55f),
        )

        return StandbySavedSettings(
            mode = readEnum("mode", StandbySurfaceMode.entries, StandbySurfaceMode.VISUALIZER),
            visualizerStyle = readEnum("viz_style", VisualizerStyle.entries, VisualizerStyle.BARS),
            standbyStyle = readEnum("standby_style", StandbyClockStyle.entries, StandbyClockStyle.VINYL),
            visualizerBg = readEnum("viz_bg", CanvasBackgroundPreset.entries, CanvasBackgroundPreset.MIDNIGHT),
            standbyBg = readEnum("standby_bg", CanvasBackgroundPreset.entries, CanvasBackgroundPreset.VINYL_WARM),
            accentPreset = readEnum("accent", AccentPalettePreset.entries, AccentPalettePreset.ALBUM),
            sensitivity = prefs.getFloat("sensitivity", 1.0f).coerceIn(0.6f, 1.8f),
            showAlbumArt = prefs.getBoolean("show_art", true),
            showDate = prefs.getBoolean("show_date", true),
            showLyrics = prefs.getBoolean("show_lyrics", true),
            showPlaybackBar = prefs.getBoolean("show_controls", true),
            portraitLeft = readPane("p_left"),
            portraitRight = readPane("p_right"),
            landscapeLeft = readPane("l_left"),
            landscapeRight = readPane("l_right"),
        )
    }

    fun save(context: Context, settings: StandbySavedSettings) {
        runCatching {
            context.applicationContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .apply {
                    putString("mode", settings.mode.name)
                    putString("viz_style", settings.visualizerStyle.name)
                    putString("standby_style", settings.standbyStyle.name)
                    putString("viz_bg", settings.visualizerBg.name)
                    putString("standby_bg", settings.standbyBg.name)
                    putString("accent", settings.accentPreset.name)
                    putFloat("sensitivity", settings.sensitivity)
                    putBoolean("show_art", settings.showAlbumArt)
                    putBoolean("show_date", settings.showDate)
                    putBoolean("show_lyrics", settings.showLyrics)
                    putBoolean("show_controls", settings.showPlaybackBar)
                    putPane("p_left", settings.portraitLeft)
                    putPane("p_right", settings.portraitRight)
                    putPane("l_left", settings.landscapeLeft)
                    putPane("l_right", settings.landscapeRight)
                    apply()
                }
        }
    }

    private fun android.content.SharedPreferences.Editor.putPane(
        prefix: String,
        pane: StandbyPaneTransform
    ) {
        putFloat("${prefix}_x", pane.offsetX)
        putFloat("${prefix}_y", pane.offsetY)
        putFloat("${prefix}_s", pane.scale)
    }
}

/**
 * Full-screen customizable Music Visualizer, Interactive Vinyl Turntable Standby, and Always-On
 * Desk/Nightstand Clock Standby Player.
 *
 * - Visualizer mode reads live 24-band PCM FFT data from [AudioVisualizerBus] with zero
 *   `RECORD_AUDIO` permission and zero OS microphone dot.
 * - Standby mode (including interactive Vinyl Turntable with live synced lyrics + CD swipe seeking)
 *   releases the PCM tap so hardware audio offload stays active for battery life.
 * - Independent Left/Right (and Top/Bottom in portrait) move & resize transforms are persisted per
 *   orientation so phones and tablets can customize each side separately.
 */
@Composable
internal fun StandbyVisualizerDialog(
    song: Song,
    isPlayingProvider: () -> Boolean,
    currentPositionProvider: () -> Long,
    totalDuration: Long,
    lyricsProvider: () -> Lyrics? = { null },
    isFavoriteProvider: () -> Boolean = { false },
    onPlayPause: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onSeek: (Long) -> Unit = {},
    onFavoriteToggle: () -> Unit = {},
    onDismiss: () -> Unit,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
            dismissOnBackPress = true,
            dismissOnClickOutside = false,
        )
    ) {
        val view = LocalView.current
        val dialogWindow = (view.parent as? DialogWindowProvider)?.window
        val isPlayingNow = isPlayingProvider()
        DisposableEffect(dialogWindow, view) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && dialogWindow != null) {
                val attrs = dialogWindow.attributes
                attrs.layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                dialogWindow.attributes = attrs
            }
            val insetsController = dialogWindow?.let {
                WindowCompat.getInsetsController(it, view).apply {
                    systemBarsBehavior =
                        WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                    hide(WindowInsetsCompat.Type.systemBars())
                }
            }
            onDispose {
                insetsController?.show(WindowInsetsCompat.Type.systemBars())
                dialogWindow?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
        }
        // Only hold FLAG_KEEP_SCREEN_ON while actively playing; pausing lets the screen sleep
        // naturally so leaving Standby/Visualizer paused never drains battery overnight.
        DisposableEffect(dialogWindow, isPlayingNow) {
            if (isPlayingNow) {
                dialogWindow?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            } else {
                dialogWindow?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
            onDispose {}
        }

        StandbyVisualizerContent(
            song = song,
            isPlayingProvider = isPlayingProvider,
            currentPositionProvider = currentPositionProvider,
            totalDuration = totalDuration,
            lyricsProvider = lyricsProvider,
            isFavoriteProvider = isFavoriteProvider,
            onPlayPause = onPlayPause,
            onPrevious = onPrevious,
            onNext = onNext,
            onSeek = onSeek,
            onFavoriteToggle = onFavoriteToggle,
            onDismiss = onDismiss,
        )
    }
}

@Composable
private fun StandbyVisualizerContent(
    song: Song,
    isPlayingProvider: () -> Boolean,
    currentPositionProvider: () -> Long,
    totalDuration: Long,
    lyricsProvider: () -> Lyrics?,
    isFavoriteProvider: () -> Boolean,
    onPlayPause: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onSeek: (Long) -> Unit,
    onFavoriteToggle: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val colorScheme = LocalMaterialTheme.current
    val animationSpeed = LocalAnimationSpeed.current
    val isPowerSaveMode = LocalPowerSaveMode.current
    val isPlaying = isPlayingProvider()
    val isFavorite = isFavoriteProvider()
    val lyrics = lyricsProvider()

    val initialSaved = remember(context) { StandbyVisualizerPrefs.load(context) }

    var mode by rememberSaveable { mutableStateOf(initialSaved.mode) }
    var style by rememberSaveable { mutableStateOf(initialSaved.visualizerStyle) }
    var clockStyle by rememberSaveable { mutableStateOf(initialSaved.standbyStyle) }
    var visualizerBg by rememberSaveable { mutableStateOf(initialSaved.visualizerBg) }
    var standbyBg by rememberSaveable { mutableStateOf(initialSaved.standbyBg) }
    var accentPreset by rememberSaveable { mutableStateOf(initialSaved.accentPreset) }
    var sensitivity by rememberSaveable { mutableFloatStateOf(initialSaved.sensitivity) }
    var showAlbumArt by rememberSaveable { mutableStateOf(initialSaved.showAlbumArt) }
    var showDate by rememberSaveable { mutableStateOf(initialSaved.showDate) }
    var showLyrics by rememberSaveable { mutableStateOf(initialSaved.showLyrics) }
    var showPlaybackBar by rememberSaveable { mutableStateOf(initialSaved.showPlaybackBar) }

    var showChrome by remember { mutableStateOf(true) }
    var chromeInteractionNonce by remember { mutableIntStateOf(0) }
    var showCustomizeSheet by remember { mutableStateOf(false) }
    var isAdjustMode by remember { mutableStateOf(false) }
    var adjustTarget by remember { mutableStateOf(StandbyAdjustTarget.LEFT) }

    // Smoothly auto-hide top floating chrome after 5 seconds of inactivity (all modes).
    LaunchedEffect(showChrome, chromeInteractionNonce, isAdjustMode, showCustomizeSheet) {
        if (!showChrome || isAdjustMode || showCustomizeSheet) return@LaunchedEffect
        delay(5_000L)
        if (!isAdjustMode && !showCustomizeSheet) {
            showChrome = false
        }
    }

    fun bumpChromeTimer() {
        showChrome = true
        chromeInteractionNonce++
    }

    // Independent Left/Right (Top/Bottom in portrait) move & resize transforms per orientation.
    var portraitLeft by remember { mutableStateOf(initialSaved.portraitLeft) }
    var portraitRight by remember { mutableStateOf(initialSaved.portraitRight) }
    var landscapeLeft by remember { mutableStateOf(initialSaved.landscapeLeft) }
    var landscapeRight by remember { mutableStateOf(initialSaved.landscapeRight) }

    // Persist customization asynchronously whenever preferences or pane transforms settle.
    LaunchedEffect(
        mode, style, clockStyle, visualizerBg, standbyBg, accentPreset,
        sensitivity, showAlbumArt, showDate, showLyrics, showPlaybackBar,
        portraitLeft, portraitRight, landscapeLeft, landscapeRight
    ) {
        delay(180L)
        StandbyVisualizerPrefs.save(
            context,
            StandbySavedSettings(
                mode = mode,
                visualizerStyle = style,
                standbyStyle = clockStyle,
                visualizerBg = visualizerBg,
                standbyBg = standbyBg,
                accentPreset = accentPreset,
                sensitivity = sensitivity,
                showAlbumArt = showAlbumArt,
                showDate = showDate,
                showLyrics = showLyrics,
                showPlaybackBar = showPlaybackBar,
                portraitLeft = portraitLeft,
                portraitRight = portraitRight,
                landscapeLeft = landscapeLeft,
                landscapeRight = landscapeRight,
            )
        )
    }

    BackHandler(enabled = isAdjustMode || showCustomizeSheet) {
        if (showCustomizeSheet) {
            showCustomizeSheet = false
        } else if (isAdjustMode) {
            isAdjustMode = false
        }
    }

    // Only keep PCM tap & disable audio offload while Visualizer mode is actually selected.
    DisposableEffect(mode) {
        if (mode == StandbySurfaceMode.VISUALIZER) {
            AudioVisualizerBus.acquire()
            onDispose { AudioVisualizerBus.release() }
        } else {
            onDispose {}
        }
    }

    val isVinylStandby = mode == StandbySurfaceMode.STANDBY && clockStyle == StandbyClockStyle.VINYL

    val (progressFractionState, displayedPosState) = rememberSmoothProgress(
        isPlayingProvider = isPlayingProvider,
        currentPositionProvider = currentPositionProvider,
        totalDuration = totalDuration,
        isVisible = showPlaybackBar || isVinylStandby,
        halfRate = (mode == StandbySurfaceMode.STANDBY && !isVinylStandby) || isPowerSaveMode,
        targetFrameIntervalMs = if (showPlaybackBar) 33L else 250L
    )

    // Clock refreshes once per minute (zero wasted vsync wakeups) + gentle OLED pixel-shift.
    var clockEpochMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var burnInStep by remember { mutableIntStateOf(0) }
    LaunchedEffect(mode) {
        if (mode != StandbySurfaceMode.STANDBY) return@LaunchedEffect
        while (isActive) {
            val now = System.currentTimeMillis()
            clockEpochMs = now
            burnInStep = ((now / 60_000L) % 6L).toInt()
            val msUntilNextMinute = (60_000L - (now % 60_000L)).coerceAtLeast(1_000L)
            delay(msUntilNextMinute)
        }
    }

    // Subtle 6-point OLED burn-in drift (±5 dp) in clock standby mode.
    val shiftX = when (burnInStep) {
        1 -> 5.dp
        2 -> 3.dp
        3 -> (-4).dp
        4 -> (-5).dp
        5 -> (-2).dp
        else -> 0.dp
    }
    val shiftY = when (burnInStep) {
        1 -> (-3).dp
        2 -> 4.dp
        3 -> 5.dp
        4 -> (-2).dp
        5 -> (-4).dp
        else -> 0.dp
    }

    // 100% opaque solid calm canvas so the player behind never bleeds through.
    val activeBgPreset = if (mode == StandbySurfaceMode.STANDBY) standbyBg else visualizerBg
    val solidCanvasColor = when (activeBgPreset) {
        CanvasBackgroundPreset.VINYL_WARM ->
            lerp(Color(0xFF2B251B), colorScheme.primaryContainer.copy(alpha = 1f), 0.36f)
        CanvasBackgroundPreset.AMOLED -> Color.Black
        CanvasBackgroundPreset.MIDNIGHT ->
            lerp(Color(0xFF0A0C10), colorScheme.primaryContainer.copy(alpha = 1f), 0.16f)
        CanvasBackgroundPreset.CHARCOAL -> Color(0xFF121418)
        CanvasBackgroundPreset.ALBUM_DARK ->
            lerp(Color(0xFF0B0D12), colorScheme.primaryContainer.copy(alpha = 1f), 0.42f)
    }

    val (basePrimary, baseSecondary, accentOnPrimary) = when (accentPreset) {
        AccentPalettePreset.ALBUM -> Triple(colorScheme.primary, colorScheme.tertiary, colorScheme.onPrimary)
        AccentPalettePreset.CYAN -> Triple(Color(0xFF4DD0E1), Color(0xFF80CBC4), Color(0xFF042228))
        AccentPalettePreset.AMBER -> Triple(Color(0xFFFFB74D), Color(0xFFFFE082), Color(0xFF281800))
        AccentPalettePreset.ROSE -> Triple(Color(0xFFF48FB1), Color(0xFFCE93D8), Color(0xFF2A0817))
        AccentPalettePreset.MONO -> Triple(Color(0xFFE6E9EF), Color(0xFF9AA3B2), Color(0xFF101318))
    }

    val isNightDimStandby = mode == StandbySurfaceMode.STANDBY && activeBgPreset == CanvasBackgroundPreset.AMOLED
    val primaryAccent = if (isNightDimStandby) basePrimary.copy(alpha = 0.86f) else basePrimary
    val secondaryAccent = if (isNightDimStandby) baseSecondary.copy(alpha = 0.68f) else baseSecondary
    val primaryText = if (isNightDimStandby) Color.White.copy(alpha = 0.88f) else Color.White.copy(alpha = 0.95f)
    val secondaryText = if (isNightDimStandby) Color.White.copy(alpha = 0.56f) else Color.White.copy(alpha = 0.64f)

    val layoutDirection = LocalLayoutDirection.current
    val cutoutPadding = WindowInsets.displayCutout.asPaddingValues()
    val statusPadding = WindowInsets.statusBars.asPaddingValues()
    val navPadding = WindowInsets.navigationBars.asPaddingValues()

    // Symmetric horizontal cutout clearance keeps both phone portrait & landscape dead-center.
    val safeHorizontal = maxOf(
        cutoutPadding.calculateStartPadding(layoutDirection),
        cutoutPadding.calculateEndPadding(layoutDirection),
        navPadding.calculateStartPadding(layoutDirection),
        navPadding.calculateEndPadding(layoutDirection),
    ) + 16.dp
    val safeEnd = maxOf(
        cutoutPadding.calculateEndPadding(layoutDirection),
        navPadding.calculateEndPadding(layoutDirection),
    ) + 16.dp
    // System bars are hidden in immersive mode; respect display cutout cleanly with sleek margin.
    val safeTop = cutoutPadding.calculateTopPadding() + 8.dp
    val safeBottom = maxOf(
        cutoutPadding.calculateBottomPadding(),
        navPadding.calculateBottomPadding()
    ) + 10.dp

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(solidCanvasColor)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) {
                if (!isAdjustMode && !showCustomizeSheet) {
                    if (showChrome) {
                        showChrome = false
                    } else {
                        bumpChromeTimer()
                    }
                }
            }
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val fullWidth = maxWidth
            val fullHeight = maxHeight
            val isLandscape = fullWidth > fullHeight && fullWidth >= 520.dp
            val isTablet = minOf(fullWidth, fullHeight) >= 560.dp
            val isCompactHeight = fullHeight < 480.dp
            val isCompactPortrait = !isLandscape && fullHeight < 720.dp
            val isNarrowWidth = fullWidth < 420.dp

            val density = LocalDensity.current
            val maxOffsetXPx = with(density) { (fullWidth * 0.44f).toPx() }
            val maxOffsetYPx = with(density) { (fullHeight * 0.40f).toPx() }

            val activeLeft = if (isLandscape) landscapeLeft else portraitLeft
            val activeRight = if (isLandscape) landscapeRight else portraitRight

            fun applyTransformTo(target: StandbyAdjustTarget, dx: Float, dy: Float, zoom: Float) {
                if (isLandscape) {
                    when (target) {
                        StandbyAdjustTarget.LEFT ->
                            landscapeLeft = landscapeLeft.transformed(dx, dy, zoom, maxOffsetXPx, maxOffsetYPx)
                        StandbyAdjustTarget.RIGHT ->
                            landscapeRight = landscapeRight.transformed(dx, dy, zoom, maxOffsetXPx, maxOffsetYPx)
                        StandbyAdjustTarget.BOTH -> {
                            landscapeLeft = landscapeLeft.transformed(dx, dy, zoom, maxOffsetXPx, maxOffsetYPx)
                            landscapeRight = landscapeRight.transformed(dx, dy, zoom, maxOffsetXPx, maxOffsetYPx)
                        }
                    }
                } else {
                    when (target) {
                        StandbyAdjustTarget.LEFT ->
                            portraitLeft = portraitLeft.transformed(dx, dy, zoom, maxOffsetXPx, maxOffsetYPx)
                        StandbyAdjustTarget.RIGHT ->
                            portraitRight = portraitRight.transformed(dx, dy, zoom, maxOffsetXPx, maxOffsetYPx)
                        StandbyAdjustTarget.BOTH -> {
                            portraitLeft = portraitLeft.transformed(dx, dy, zoom, maxOffsetXPx, maxOffsetYPx)
                            portraitRight = portraitRight.transformed(dx, dy, zoom, maxOffsetXPx, maxOffsetYPx)
                        }
                    }
                }
            }

            fun applyScaleStep(delta: Float) {
                if (isLandscape) {
                    when (adjustTarget) {
                        StandbyAdjustTarget.LEFT -> landscapeLeft = landscapeLeft.withScaleStep(delta)
                        StandbyAdjustTarget.RIGHT -> landscapeRight = landscapeRight.withScaleStep(delta)
                        StandbyAdjustTarget.BOTH -> {
                            landscapeLeft = landscapeLeft.withScaleStep(delta)
                            landscapeRight = landscapeRight.withScaleStep(delta)
                        }
                    }
                } else {
                    when (adjustTarget) {
                        StandbyAdjustTarget.LEFT -> portraitLeft = portraitLeft.withScaleStep(delta)
                        StandbyAdjustTarget.RIGHT -> portraitRight = portraitRight.withScaleStep(delta)
                        StandbyAdjustTarget.BOTH -> {
                            portraitLeft = portraitLeft.withScaleStep(delta)
                            portraitRight = portraitRight.withScaleStep(delta)
                        }
                    }
                }
            }

            fun resetSelectedTarget() {
                if (isLandscape) {
                    when (adjustTarget) {
                        StandbyAdjustTarget.LEFT -> landscapeLeft = StandbyPaneTransform()
                        StandbyAdjustTarget.RIGHT -> landscapeRight = StandbyPaneTransform()
                        StandbyAdjustTarget.BOTH -> {
                            landscapeLeft = StandbyPaneTransform()
                            landscapeRight = StandbyPaneTransform()
                        }
                    }
                } else {
                    when (adjustTarget) {
                        StandbyAdjustTarget.LEFT -> portraitLeft = StandbyPaneTransform()
                        StandbyAdjustTarget.RIGHT -> portraitRight = StandbyPaneTransform()
                        StandbyAdjustTarget.BOTH -> {
                            portraitLeft = StandbyPaneTransform()
                            portraitRight = StandbyPaneTransform()
                        }
                    }
                }
            }

            val displayedScale = when (adjustTarget) {
                StandbyAdjustTarget.LEFT -> activeLeft.scale
                StandbyAdjustTarget.RIGHT -> activeRight.scale
                StandbyAdjustTarget.BOTH -> (activeLeft.scale + activeRight.scale) / 2f
            }

            // Stage Content (Vinyl Standby renders edge-to-edge full bleed so the CD sweeps cleanly off the left edge!)
            val stageKey = mode to (mode == StandbySurfaceMode.STANDBY && clockStyle == StandbyClockStyle.VINYL)
            AnimatedContent(
                targetState = stageKey,
                transitionSpec = {
                    val dur = animationSpeed.scaledDuration(220)
                    fadeIn(tween(dur, easing = FastOutSlowInEasing)) togetherWith
                        fadeOut(tween(dur, easing = FastOutSlowInEasing))
                },
                label = "standbyVisualizerMode"
            ) { (activeMode, vinylSelected) ->
                when {
                    activeMode == StandbySurfaceMode.STANDBY && vinylSelected -> {
                        VinylStandbyStage(
                            song = song,
                            lyrics = lyrics,
                            isPlaying = isPlaying,
                            isFavorite = isFavorite,
                            progressFraction = progressFractionState.value,
                            displayedPositionMs = displayedPosState.value,
                            totalDuration = totalDuration,
                            clockEpochMs = clockEpochMs,
                            showLyrics = showLyrics,
                            showDate = showDate,
                            showPlaybackBar = showPlaybackBar,
                            isLandscape = isLandscape,
                            isCompactHeight = isCompactHeight,
                            isTablet = isTablet,
                            primaryAccent = primaryAccent,
                            primaryText = primaryText,
                            secondaryText = secondaryText,
                            canvasBackground = solidCanvasColor,
                            isAdjustMode = isAdjustMode,
                            adjustTarget = adjustTarget,
                            leftPaneTransform = activeLeft,
                            rightPaneTransform = activeRight,
                            maxOffsetXPx = maxOffsetXPx,
                            maxOffsetYPx = maxOffsetYPx,
                            onSelectAdjustTarget = { adjustTarget = it },
                            onTransformLeft = { dx, dy, zoom ->
                                val target = if (adjustTarget == StandbyAdjustTarget.BOTH) {
                                    StandbyAdjustTarget.BOTH
                                } else {
                                    StandbyAdjustTarget.LEFT
                                }
                                applyTransformTo(target, dx, dy, zoom)
                            },
                            onTransformRight = { dx, dy, zoom ->
                                val target = if (adjustTarget == StandbyAdjustTarget.BOTH) {
                                    StandbyAdjustTarget.BOTH
                                } else {
                                    StandbyAdjustTarget.RIGHT
                                }
                                applyTransformTo(target, dx, dy, zoom)
                            },
                            onPlayPause = {
                                if (showChrome) chromeInteractionNonce++
                                onPlayPause()
                            },
                            onPrevious = {
                                if (showChrome) chromeInteractionNonce++
                                onPrevious()
                            },
                            onNext = {
                                if (showChrome) chromeInteractionNonce++
                                onNext()
                            },
                            onSeek = onSeek,
                            onFavoriteToggle = onFavoriteToggle,
                            onStageTap = {
                                if (!isAdjustMode && !showCustomizeSheet) {
                                    if (showChrome) showChrome = false else bumpChromeTimer()
                                }
                            },
                            // Constant top clearance ensures floating top bar floats cleanly ABOVE
                            // the title with ZERO overlap and ZERO layout jump on 5s auto-hide!
                            safeTopPadding = safeTop + if (isCompactHeight) 38.dp else 46.dp,
                            safeBottomPadding = if (isAdjustMode) safeBottom + 52.dp else safeBottom,
                            safeEndPadding = safeEnd,
                        )
                    }

                    activeMode == StandbySurfaceMode.VISUALIZER -> {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(
                                    top = safeTop,
                                    bottom = if (isAdjustMode) safeBottom + 48.dp else safeBottom,
                                    start = safeHorizontal,
                                    end = safeHorizontal,
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            VisualizerStage(
                                song = song,
                                style = style,
                                sensitivity = sensitivity,
                                showAlbumArt = showAlbumArt,
                                showPlaybackBar = showPlaybackBar,
                                isPlaying = isPlaying,
                                isLandscape = isLandscape,
                                isCompactHeight = isCompactHeight,
                                isCompactPortrait = isCompactPortrait,
                                isTablet = isTablet,
                                isPowerSaveMode = isPowerSaveMode,
                                progressFraction = progressFractionState.value,
                                displayedPositionMs = displayedPosState.value,
                                totalDuration = totalDuration,
                                primaryAccent = primaryAccent,
                                secondaryAccent = secondaryAccent,
                                onPrimaryAccent = accentOnPrimary,
                                primaryText = primaryText,
                                secondaryText = secondaryText,
                                showControls = !isAdjustMode,
                                controlsProminent = showChrome,
                                isAdjustMode = isAdjustMode,
                                adjustTarget = adjustTarget,
                                leftPaneTransform = activeLeft,
                                rightPaneTransform = activeRight,
                                maxOffsetXPx = maxOffsetXPx,
                                maxOffsetYPx = maxOffsetYPx,
                                onSelectAdjustTarget = { adjustTarget = it },
                                onTransformLeft = { dx, dy, zoom ->
                                    val target = if (adjustTarget == StandbyAdjustTarget.BOTH) {
                                        StandbyAdjustTarget.BOTH
                                    } else {
                                        StandbyAdjustTarget.LEFT
                                    }
                                    applyTransformTo(target, dx, dy, zoom)
                                },
                                onTransformRight = { dx, dy, zoom ->
                                    val target = if (adjustTarget == StandbyAdjustTarget.BOTH) {
                                        StandbyAdjustTarget.BOTH
                                    } else {
                                        StandbyAdjustTarget.RIGHT
                                    }
                                    applyTransformTo(target, dx, dy, zoom)
                                },
                                onPlayPause = {
                                    if (showChrome) chromeInteractionNonce++
                                    onPlayPause()
                                },
                                onPrevious = {
                                    if (showChrome) chromeInteractionNonce++
                                    onPrevious()
                                },
                                onNext = {
                                    if (showChrome) chromeInteractionNonce++
                                    onNext()
                                },
                            )
                        }
                    }

                    else -> {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(
                                    top = safeTop,
                                    bottom = if (isAdjustMode) safeBottom + 48.dp else safeBottom,
                                    start = safeHorizontal,
                                    end = safeHorizontal,
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            StandbyClockStage(
                                song = song,
                                clockEpochMs = clockEpochMs,
                                clockStyle = clockStyle,
                                showAlbumArt = showAlbumArt,
                                showDate = showDate,
                                showPlaybackBar = showPlaybackBar,
                                isPlaying = isPlaying,
                                isLandscape = isLandscape,
                                isCompactHeight = isCompactHeight,
                                isCompactPortrait = isCompactPortrait,
                                isTablet = isTablet,
                                progressFraction = progressFractionState.value,
                                displayedPositionMs = displayedPosState.value,
                                totalDuration = totalDuration,
                                primaryAccent = primaryAccent,
                                onPrimaryAccent = accentOnPrimary,
                                primaryText = primaryText,
                                secondaryText = secondaryText,
                                showControls = !isAdjustMode,
                                controlsProminent = showChrome,
                                isAdjustMode = isAdjustMode,
                                adjustTarget = adjustTarget,
                                leftPaneTransform = activeLeft,
                                rightPaneTransform = activeRight,
                                maxOffsetXPx = maxOffsetXPx,
                                maxOffsetYPx = maxOffsetYPx,
                                onSelectAdjustTarget = { adjustTarget = it },
                                onTransformLeft = { dx, dy, zoom ->
                                    val target = if (adjustTarget == StandbyAdjustTarget.BOTH) {
                                        StandbyAdjustTarget.BOTH
                                    } else {
                                        StandbyAdjustTarget.LEFT
                                    }
                                    applyTransformTo(target, dx, dy, zoom)
                                },
                                onTransformRight = { dx, dy, zoom ->
                                    val target = if (adjustTarget == StandbyAdjustTarget.BOTH) {
                                        StandbyAdjustTarget.BOTH
                                    } else {
                                        StandbyAdjustTarget.RIGHT
                                    }
                                    applyTransformTo(target, dx, dy, zoom)
                                },
                                onPlayPause = {
                                    if (showChrome) chromeInteractionNonce++
                                    onPlayPause()
                                },
                                onPrevious = {
                                    if (showChrome) chromeInteractionNonce++
                                    onPrevious()
                                },
                                onNext = {
                                    if (showChrome) chromeInteractionNonce++
                                    onNext()
                                },
                                modifier = Modifier.offset(x = shiftX, y = shiftY),
                            )
                        }
                    }
                }
            }

            // Sleek Floating Top Controls — floats cleanly ABOVE content with zero text overlap
            // and smoothly slides/fades away after 5 seconds of inactivity.
            AnimatedVisibility(
                visible = showChrome || isAdjustMode,
                enter = fadeIn(tween(animationSpeed.scaledDuration(200))) +
                    slideInVertically(tween(animationSpeed.scaledDuration(220), easing = FastOutSlowInEasing)) { -it / 2 },
                exit = fadeOut(tween(animationSpeed.scaledDuration(220))) +
                    slideOutVertically(tween(animationSpeed.scaledDuration(220), easing = FastOutSlowInEasing)) { -it / 2 },
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = safeTop, start = safeHorizontal, end = safeHorizontal)
            ) {
                val compactTopBar = isCompactHeight || isNarrowWidth
                val topBtnSize = if (compactTopBar) 32.dp else 38.dp
                val pillBackdrop = Color(0xFF101319).copy(alpha = 0.72f)
                val pillBorder = Color.White.copy(alpha = 0.10f)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Surface(
                        shape = CircleShape,
                        color = pillBackdrop,
                        modifier = Modifier.border(1.dp, pillBorder, CircleShape)
                    ) {
                        Row(
                            modifier = Modifier.padding(2.dp),
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            ModePillItem(
                                selected = mode == StandbySurfaceMode.VISUALIZER,
                                icon = Icons.Rounded.GraphicEq,
                                label = stringResource(R.string.visualizer_mode_title),
                                compact = compactTopBar,
                                selectedContainer = primaryAccent,
                                selectedContent = accentOnPrimary,
                                unselectedContent = primaryText,
                                onClick = {
                                    mode = StandbySurfaceMode.VISUALIZER
                                    bumpChromeTimer()
                                }
                            )
                            ModePillItem(
                                selected = mode == StandbySurfaceMode.STANDBY,
                                icon = Icons.Rounded.Bedtime,
                                label = stringResource(R.string.standby_mode_title),
                                compact = compactTopBar,
                                selectedContainer = primaryAccent,
                                selectedContent = accentOnPrimary,
                                unselectedContent = primaryText,
                                onClick = {
                                    mode = StandbySurfaceMode.STANDBY
                                    bumpChromeTimer()
                                }
                            )
                        }
                    }

                    Surface(
                        shape = CircleShape,
                        color = pillBackdrop,
                        modifier = Modifier.border(1.dp, pillBorder, CircleShape)
                    ) {
                        Row(
                            modifier = Modifier.padding(2.dp),
                            horizontalArrangement = Arrangement.spacedBy(if (compactTopBar) 3.dp else 5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(
                                onClick = {
                                    isAdjustMode = false
                                    showCustomizeSheet = true
                                    bumpChromeTimer()
                                },
                                modifier = Modifier.size(topBtnSize),
                                colors = IconButtonDefaults.iconButtonColors(
                                    containerColor = if (showCustomizeSheet) primaryAccent else Color.Transparent,
                                    contentColor = if (showCustomizeSheet) accentOnPrimary else primaryText
                                )
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Tune,
                                    contentDescription = stringResource(R.string.visualizer_customize_cd),
                                    modifier = Modifier.size(if (compactTopBar) 16.dp else 18.dp)
                                )
                            }

                            IconButton(
                                onClick = {
                                    isAdjustMode = !isAdjustMode
                                    bumpChromeTimer()
                                },
                                modifier = Modifier.size(topBtnSize),
                                colors = IconButtonDefaults.iconButtonColors(
                                    containerColor = if (isAdjustMode) primaryAccent else Color.Transparent,
                                    contentColor = if (isAdjustMode) accentOnPrimary else primaryText
                                )
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.OpenWith,
                                    contentDescription = stringResource(R.string.visualizer_adjust_cd),
                                    modifier = Modifier.size(if (compactTopBar) 16.dp else 18.dp)
                                )
                            }

                            IconButton(
                                onClick = onDismiss,
                                modifier = Modifier.size(topBtnSize),
                                colors = IconButtonDefaults.iconButtonColors(
                                    containerColor = Color.Transparent,
                                    contentColor = primaryText
                                )
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = stringResource(R.string.cd_close),
                                    modifier = Modifier.size(if (compactTopBar) 16.dp else 18.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Floating Independent Left/Right (Top/Bottom) Move & Resize Control Bar
            AnimatedVisibility(
                visible = isAdjustMode,
                enter = fadeIn(tween(160)),
                exit = fadeOut(tween(160)),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = safeBottom, start = 12.dp, end = 12.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(26.dp),
                    color = Color(0xFF161920).copy(alpha = 0.94f),
                    tonalElevation = 6.dp
                ) {
                    Row(
                        modifier = Modifier
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        val leftLabel = stringResource(
                            if (isLandscape) R.string.visualizer_adjust_part_left
                            else R.string.visualizer_adjust_part_top
                        )
                        val rightLabel = stringResource(
                            if (isLandscape) R.string.visualizer_adjust_part_right
                            else R.string.visualizer_adjust_part_bottom
                        )
                        val bothLabel = stringResource(R.string.visualizer_adjust_part_both)

                        AdjustTargetChip(
                            label = leftLabel,
                            selected = adjustTarget == StandbyAdjustTarget.LEFT,
                            selectedContainer = primaryAccent,
                            selectedContent = accentOnPrimary,
                            unselectedContent = primaryText,
                            onClick = { adjustTarget = StandbyAdjustTarget.LEFT }
                        )
                        AdjustTargetChip(
                            label = rightLabel,
                            selected = adjustTarget == StandbyAdjustTarget.RIGHT,
                            selectedContainer = primaryAccent,
                            selectedContent = accentOnPrimary,
                            unselectedContent = primaryText,
                            onClick = { adjustTarget = StandbyAdjustTarget.RIGHT }
                        )
                        AdjustTargetChip(
                            label = bothLabel,
                            selected = adjustTarget == StandbyAdjustTarget.BOTH,
                            selectedContainer = primaryAccent,
                            selectedContent = accentOnPrimary,
                            unselectedContent = primaryText,
                            onClick = { adjustTarget = StandbyAdjustTarget.BOTH }
                        )

                        Surface(
                            onClick = { applyScaleStep(-0.08f) },
                            shape = CircleShape,
                            color = Color.White.copy(alpha = 0.12f),
                            modifier = Modifier.size(30.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.Remove,
                                    contentDescription = null,
                                    tint = primaryText,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }

                        Text(
                            text = "${(displayedScale * 100f).roundToInt()}%",
                            style = MaterialTheme.typography.labelMedium,
                            fontFamily = RoundedSans,
                            fontWeight = FontWeight.Bold,
                            color = primaryText
                        )

                        Surface(
                            onClick = { applyScaleStep(0.08f) },
                            shape = CircleShape,
                            color = Color.White.copy(alpha = 0.12f),
                            modifier = Modifier.size(30.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.Add,
                                    contentDescription = null,
                                    tint = primaryText,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }

                        Surface(
                            onClick = { resetSelectedTarget() },
                            shape = CircleShape,
                            color = Color.White.copy(alpha = 0.12f)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.RestartAlt,
                                    contentDescription = stringResource(R.string.visualizer_adjust_reset),
                                    tint = primaryText,
                                    modifier = Modifier.size(15.dp)
                                )
                                if (!isNarrowWidth) {
                                    Text(
                                        text = stringResource(R.string.visualizer_adjust_reset),
                                        style = MaterialTheme.typography.labelMedium,
                                        fontFamily = RoundedSans,
                                        fontWeight = FontWeight.SemiBold,
                                        color = primaryText
                                    )
                                }
                            }
                        }

                        Surface(
                            onClick = { isAdjustMode = false },
                            shape = CircleShape,
                            color = primaryAccent
                        ) {
                            Text(
                                text = stringResource(R.string.action_done),
                                style = MaterialTheme.typography.labelMedium,
                                fontFamily = RoundedSans,
                                fontWeight = FontWeight.Bold,
                                color = accentOnPrimary,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
            }
        }
    }

    if (showCustomizeSheet) {
        PlayerSheetTheme {
            StandbyCustomizeBottomSheet(
                mode = mode,
                style = style,
                clockStyle = clockStyle,
                backgroundPreset = activeBgPreset,
                accentPreset = accentPreset,
                sensitivity = sensitivity,
                showAlbumArt = showAlbumArt,
                showDate = showDate,
                showLyrics = showLyrics,
                showPlaybackBar = showPlaybackBar,
                onStyleChange = { style = it },
                onClockStyleChange = { clockStyle = it },
                onBackgroundChange = { next ->
                    if (mode == StandbySurfaceMode.STANDBY) standbyBg = next else visualizerBg = next
                },
                onAccentChange = { accentPreset = it },
                onSensitivityChange = { sensitivity = it },
                onShowAlbumArtChange = { showAlbumArt = it },
                onShowDateChange = { showDate = it },
                onShowLyricsChange = { showLyrics = it },
                onShowPlaybackBarChange = { showPlaybackBar = it },
                onResetAllLayouts = {
                    portraitLeft = StandbyPaneTransform()
                    portraitRight = StandbyPaneTransform()
                    landscapeLeft = StandbyPaneTransform()
                    landscapeRight = StandbyPaneTransform()
                },
                onDismiss = { showCustomizeSheet = false },
            )
        }
    }
}

/**
 * Reusable independently movable & pinch-resizable pane container used by all 3 stages
 * (Visualizer, Clock Standby, and Vinyl Standby). Zero touch overhead when [isAdjustMode] is false.
 */
@Composable
internal fun AdjustableStandbyPane(
    label: String,
    paneTarget: StandbyAdjustTarget,
    isAdjustMode: Boolean,
    activeTarget: StandbyAdjustTarget,
    transform: StandbyPaneTransform,
    accentColor: Color,
    maxOffsetXPx: Float,
    maxOffsetYPx: Float,
    onSelectTarget: (StandbyAdjustTarget) -> Unit,
    onTransform: (dx: Float, dy: Float, zoom: Float) -> Unit,
    modifier: Modifier = Modifier,
    contentAlignment: Alignment = Alignment.Center,
    content: @Composable BoxScope.() -> Unit,
) {
    val isHighlighted = activeTarget == paneTarget || activeTarget == StandbyAdjustTarget.BOTH

    Box(
        modifier = modifier
            .graphicsLayer {
                translationX = transform.offsetX
                translationY = transform.offsetY
                scaleX = transform.scale
                scaleY = transform.scale
            }
            .then(
                if (isAdjustMode) {
                    Modifier
                        .border(
                            width = if (isHighlighted) 2.dp else 1.dp,
                            color = if (isHighlighted) {
                                accentColor.copy(alpha = 0.85f)
                            } else {
                                Color.White.copy(alpha = 0.24f)
                            },
                            shape = RoundedCornerShape(22.dp)
                        )
                        .pointerInput(paneTarget, activeTarget, maxOffsetXPx, maxOffsetYPx) {
                            detectTransformGestures { _, pan, zoom, _ ->
                                if (activeTarget != StandbyAdjustTarget.BOTH && activeTarget != paneTarget) {
                                    onSelectTarget(paneTarget)
                                }
                                onTransform(pan.x, pan.y, zoom)
                            }
                        }
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = { onSelectTarget(paneTarget) }
                        )
                } else {
                    Modifier
                }
            ),
        contentAlignment = contentAlignment
    ) {
        content()

        if (isAdjustMode) {
            Surface(
                shape = CircleShape,
                color = if (isHighlighted) accentColor else Color(0xFF161920).copy(alpha = 0.84f),
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(10.dp)
            ) {
                Text(
                    text = "$label · ${(transform.scale * 100f).roundToInt()}%",
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = RoundedSans,
                    fontWeight = FontWeight.Bold,
                    color = if (isHighlighted) Color.Black else Color.White.copy(alpha = 0.85f),
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
        }
    }
}

@Composable
private fun AdjustTargetChip(
    label: String,
    selected: Boolean,
    selectedContainer: Color,
    selectedContent: Color,
    unselectedContent: Color,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = if (selected) selectedContainer else Color.White.copy(alpha = 0.10f)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            fontFamily = RoundedSans,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = if (selected) selectedContent else unselectedContent,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StandbyCustomizeBottomSheet(
    mode: StandbySurfaceMode,
    style: VisualizerStyle,
    clockStyle: StandbyClockStyle,
    backgroundPreset: CanvasBackgroundPreset,
    accentPreset: AccentPalettePreset,
    sensitivity: Float,
    showAlbumArt: Boolean,
    showDate: Boolean,
    showLyrics: Boolean,
    showPlaybackBar: Boolean,
    onStyleChange: (VisualizerStyle) -> Unit,
    onClockStyleChange: (StandbyClockStyle) -> Unit,
    onBackgroundChange: (CanvasBackgroundPreset) -> Unit,
    onAccentChange: (AccentPalettePreset) -> Unit,
    onSensitivityChange: (Float) -> Unit,
    onShowAlbumArtChange: (Boolean) -> Unit,
    onShowDateChange: (Boolean) -> Unit,
    onShowLyricsChange: (Boolean) -> Unit,
    onShowPlaybackBarChange: (Boolean) -> Unit,
    onResetAllLayouts: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                text = stringResource(R.string.visualizer_customize_title),
                style = MaterialTheme.typography.titleLarge,
                fontFamily = RoundedSans,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )

            if (mode == StandbySurfaceMode.VISUALIZER) {
                CustomizeChipSection(
                    title = stringResource(R.string.visualizer_customize_style),
                    options = VisualizerStyle.entries,
                    selected = style,
                    labelFor = { stringResource(it.labelRes) },
                    onSelect = onStyleChange
                )
            } else {
                CustomizeChipSection(
                    title = stringResource(R.string.visualizer_customize_standby_style),
                    options = StandbyClockStyle.entries,
                    selected = clockStyle,
                    labelFor = { stringResource(it.labelRes) },
                    onSelect = onClockStyleChange
                )
            }

            CustomizeChipSection(
                title = stringResource(R.string.visualizer_customize_background),
                options = CanvasBackgroundPreset.entries,
                selected = backgroundPreset,
                labelFor = { stringResource(it.labelRes) },
                onSelect = onBackgroundChange
            )

            CustomizeChipSection(
                title = stringResource(R.string.visualizer_customize_accent),
                options = AccentPalettePreset.entries,
                selected = accentPreset,
                labelFor = { stringResource(it.labelRes) },
                onSelect = onAccentChange
            )

            if (mode == StandbySurfaceMode.VISUALIZER) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(R.string.visualizer_customize_sensitivity),
                            style = MaterialTheme.typography.labelLarge,
                            fontFamily = RoundedSans,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "${(sensitivity * 100f).roundToInt()}%",
                            style = MaterialTheme.typography.labelLarge,
                            fontFamily = RoundedSans,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Slider(
                        value = sensitivity,
                        onValueChange = onSensitivityChange,
                        valueRange = 0.6f..1.8f,
                        colors = SliderDefaults.colors(
                            thumbColor = MaterialTheme.colorScheme.primary,
                            activeTrackColor = MaterialTheme.colorScheme.primary,
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    if (!(mode == StandbySurfaceMode.STANDBY && clockStyle == StandbyClockStyle.VINYL)) {
                        CustomizeToggleRow(
                            label = stringResource(R.string.visualizer_customize_show_art),
                            checked = showAlbumArt,
                            onCheckedChange = onShowAlbumArtChange
                        )
                    }
                    if (mode == StandbySurfaceMode.STANDBY && clockStyle == StandbyClockStyle.VINYL) {
                        CustomizeToggleRow(
                            label = stringResource(R.string.visualizer_customize_show_lyrics),
                            checked = showLyrics,
                            onCheckedChange = onShowLyricsChange
                        )
                    }
                    if (mode == StandbySurfaceMode.STANDBY) {
                        CustomizeToggleRow(
                            label = stringResource(R.string.visualizer_customize_show_date),
                            checked = showDate,
                            onCheckedChange = onShowDateChange
                        )
                    }
                    CustomizeToggleRow(
                        label = stringResource(R.string.visualizer_customize_show_controls),
                        checked = showPlaybackBar,
                        onCheckedChange = onShowPlaybackBarChange
                    )
                }
            }

            Surface(
                onClick = onResetAllLayouts,
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.RestartAlt,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.size(8.dp))
                    Text(
                        text = stringResource(R.string.visualizer_adjust_reset_all),
                        style = MaterialTheme.typography.labelLarge,
                        fontFamily = RoundedSans,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
    }
}

@Composable
private fun <T> CustomizeChipSection(
    title: String,
    options: List<T>,
    selected: T,
    labelFor: @Composable (T) -> String,
    onSelect: (T) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            fontFamily = RoundedSans,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            options.forEach { option ->
                val isSelected = option == selected
                Surface(
                    onClick = { onSelect(option) },
                    shape = CircleShape,
                    color = if (isSelected) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerHigh
                    }
                ) {
                    Text(
                        text = labelFor(option),
                        style = MaterialTheme.typography.labelLarge,
                        fontFamily = RoundedSans,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                        color = if (isSelected) {
                            MaterialTheme.colorScheme.onPrimary
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun CustomizeToggleRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            fontFamily = RoundedSans,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface
        )
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange
        )
    }
}

@Composable
private fun ModePillItem(
    selected: Boolean,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    compact: Boolean,
    selectedContainer: Color,
    selectedContent: Color,
    unselectedContent: Color,
    onClick: () -> Unit,
) {
    Surface(
        shape = CircleShape,
        color = if (selected) selectedContainer else Color.Transparent,
        onClick = onClick
    ) {
        Row(
            modifier = Modifier.padding(
                horizontal = if (compact) 9.dp else 12.dp,
                vertical = if (compact) 6.dp else 8.dp
            ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) selectedContent else unselectedContent,
                modifier = Modifier.size(if (compact) 14.dp else 16.dp)
            )
            Text(
                text = label,
                style = if (compact) MaterialTheme.typography.labelMedium else MaterialTheme.typography.labelLarge,
                fontFamily = RoundedSans,
                fontWeight = FontWeight.SemiBold,
                color = if (selected) selectedContent else unselectedContent,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun VisualizerStage(
    song: Song,
    style: VisualizerStyle,
    sensitivity: Float,
    showAlbumArt: Boolean,
    showPlaybackBar: Boolean,
    isPlaying: Boolean,
    isLandscape: Boolean,
    isCompactHeight: Boolean,
    isCompactPortrait: Boolean,
    isTablet: Boolean,
    isPowerSaveMode: Boolean,
    progressFraction: Float,
    displayedPositionMs: Long,
    totalDuration: Long,
    primaryAccent: Color,
    secondaryAccent: Color,
    onPrimaryAccent: Color,
    primaryText: Color,
    secondaryText: Color,
    showControls: Boolean,
    controlsProminent: Boolean,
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
) {
    val smoothedBands = remember { FloatArray(AudioVisualizerBus.BAND_COUNT) }
    val rawBands = remember { FloatArray(AudioVisualizerBus.BAND_COUNT) }
    val peakCaps = remember { FloatArray(AudioVisualizerBus.BAND_COUNT) }
    var frameTick by remember { mutableIntStateOf(0) }
    var wavePhase by remember { mutableStateOf(0f) }

    LaunchedEffect(isPlaying, isPowerSaveMode, sensitivity) {
        if (!isPlaying) {
            repeat(24) {
                var anyVisible = false
                for (i in smoothedBands.indices) {
                    smoothedBands[i] *= 0.80f
                    peakCaps[i] *= 0.85f
                    if (smoothedBands[i] > 0.005f) anyVisible = true
                }
                frameTick++
                if (!anyVisible) return@LaunchedEffect
                withFrameNanos { }
            }
            return@LaunchedEffect
        }
        // Match AudioVisualizerBus FFT cadence (20 ms = 50 fps normal, 40 ms = 25 fps Power Save)
        // so 120/144 Hz panels never waste GPU cycles drawing duplicate frames between FFT updates.
        val minIntervalNanos = if (isPowerSaveMode) 40_000_000L else 20_000_000L
        var lastNanos = Long.MIN_VALUE
        while (isActive) {
            withFrameNanos { nanos ->
                if (lastNanos != Long.MIN_VALUE && nanos - lastNanos < minIntervalNanos - 2_000_000L) {
                    return@withFrameNanos
                }
                val dt = if (lastNanos == Long.MIN_VALUE) 0.020f
                else ((nanos - lastNanos) / 1_000_000_000f).coerceIn(0.01f, 0.08f)
                lastNanos = nanos
                wavePhase = (wavePhase + dt * 2.4f) % (2f * PI.toFloat())

                AudioVisualizerBus.readBands(rawBands)
                val attack = (dt * 26f).coerceIn(0.18f, 0.65f)
                val release = (dt * 8.5f).coerceIn(0.06f, 0.25f)
                val peakDrop = dt * 0.42f
                for (i in smoothedBands.indices) {
                    val target = (rawBands[i] * sensitivity).coerceIn(0f, 1f)
                    val current = smoothedBands[i]
                    val next = if (target > current) {
                        current + (target - current) * attack
                    } else {
                        current + (target - current) * release
                    }
                    smoothedBands[i] = next
                    peakCaps[i] = maxOf(next, (peakCaps[i] - peakDrop).coerceAtLeast(0f))
                }
                frameTick++
            }
        }
    }

    if (isLandscape) {
        val artSize = when {
            isTablet -> 228.dp
            isCompactHeight -> 108.dp
            else -> 184.dp
        }
        val orbSize = when {
            isTablet -> 304.dp
            isCompactHeight -> 146.dp
            else -> 252.dp
        }
        val artCorner = if (style == VisualizerStyle.ORB) artSize / 2 else if (isCompactHeight) 20.dp else 28.dp

        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = if (isCompactHeight) 40.dp else 52.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(if (isTablet) 36.dp else if (isCompactHeight) 18.dp else 28.dp)
        ) {
            // Independently adjustable LEFT pane: Album art + Info + Controls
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
                    .weight(0.45f)
                    .fillMaxHeight()
            ) {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    if (showAlbumArt) {
                        Box(contentAlignment = Alignment.Center) {
                            if (style == VisualizerStyle.ORB) {
                                OrbRingsCanvas(
                                    bands = smoothedBands,
                                    frameTick = frameTick,
                                    primary = primaryAccent,
                                    secondary = secondaryAccent,
                                    modifier = Modifier.size(orbSize)
                                )
                            }
                            SmartImage(
                                model = song.albumArtUriString,
                                contentDescription = song.title,
                                shape = RoundedCornerShape(artCorner),
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.size(artSize)
                            )
                        }
                        Spacer(Modifier.height(if (isCompactHeight) 8.dp else 18.dp))
                    }
                    Text(
                        text = song.title,
                        style = if (isCompactHeight) MaterialTheme.typography.titleMedium else MaterialTheme.typography.headlineSmall,
                        fontFamily = RoundedSans,
                        fontWeight = FontWeight.Bold,
                        color = primaryText,
                        maxLines = if (isCompactHeight) 1 else 2,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(if (isCompactHeight) 2.dp else 4.dp))
                    Text(
                        text = song.displayArtist,
                        style = if (isCompactHeight) MaterialTheme.typography.bodySmall else MaterialTheme.typography.titleMedium,
                        fontFamily = RoundedSans,
                        color = secondaryText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center
                    )
                    if (showPlaybackBar) {
                        Spacer(Modifier.height(if (isCompactHeight) 8.dp else 16.dp))
                        StandbyProgressAndControls(
                            progressFraction = progressFraction,
                            displayedPositionMs = displayedPositionMs,
                            totalDuration = totalDuration,
                            isPlaying = isPlaying,
                            compact = isCompactHeight,
                            primaryAccent = primaryAccent,
                            onPrimaryAccent = onPrimaryAccent,
                            secondaryText = secondaryText,
                            showControls = showControls,
                            controlsProminent = controlsProminent,
                            onPlayPause = onPlayPause,
                            onPrevious = onPrevious,
                            onNext = onNext,
                            modifier = Modifier.widthIn(max = if (isTablet) 400.dp else 340.dp)
                        )
                    }
                }
            }

            // Independently adjustable RIGHT pane: Live spectrum visualizer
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
                    .weight(0.55f)
                    .fillMaxHeight(if (isCompactHeight) 0.78f else 0.84f)
            ) {
                SpectrumVisualCanvas(
                    style = style,
                    bands = smoothedBands,
                    peakCaps = peakCaps,
                    frameTick = frameTick,
                    wavePhase = wavePhase,
                    primary = primaryAccent,
                    secondary = secondaryAccent,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
    } else {
        val artSize = if (isCompactPortrait) 156.dp else 200.dp
        val orbSize = if (isCompactPortrait) 216.dp else 272.dp
        val artCorner = if (style == VisualizerStyle.ORB) artSize / 2 else 28.dp
        val spectrumHeight = when {
            !showAlbumArt -> 240.dp
            isCompactPortrait -> 128.dp
            else -> 168.dp
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 520.dp)
                .padding(top = 56.dp, bottom = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceEvenly
        ) {
            // Independently adjustable TOP pane: Artwork + Track Info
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
                    .weight(0.52f)
                    .fillMaxWidth()
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier.fillMaxSize()
                ) {
                    if (showAlbumArt) {
                        Box(contentAlignment = Alignment.Center) {
                            if (style == VisualizerStyle.ORB) {
                                OrbRingsCanvas(
                                    bands = smoothedBands,
                                    frameTick = frameTick,
                                    primary = primaryAccent,
                                    secondary = secondaryAccent,
                                    modifier = Modifier.size(orbSize)
                                )
                            }
                            SmartImage(
                                model = song.albumArtUriString,
                                contentDescription = song.title,
                                shape = RoundedCornerShape(artCorner),
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.size(artSize)
                            )
                        }
                        Spacer(Modifier.height(14.dp))
                    }
                    Text(
                        text = song.title,
                        style = if (isCompactPortrait) MaterialTheme.typography.titleLarge else MaterialTheme.typography.headlineSmall,
                        fontFamily = RoundedSans,
                        fontWeight = FontWeight.Bold,
                        color = primaryText,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = song.displayArtist,
                        style = MaterialTheme.typography.bodyLarge,
                        fontFamily = RoundedSans,
                        color = secondaryText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center
                    )
                }
            }

            // Independently adjustable BOTTOM pane: Spectrum + Controls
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
                    .weight(0.48f)
                    .fillMaxWidth()
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.SpaceEvenly,
                    modifier = Modifier.fillMaxSize()
                ) {
                    SpectrumVisualCanvas(
                        style = style,
                        bands = smoothedBands,
                        peakCaps = peakCaps,
                        frameTick = frameTick,
                        wavePhase = wavePhase,
                        primary = primaryAccent,
                        secondary = secondaryAccent,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(spectrumHeight)
                    )

                    if (showPlaybackBar) {
                        StandbyProgressAndControls(
                            progressFraction = progressFraction,
                            displayedPositionMs = displayedPositionMs,
                            totalDuration = totalDuration,
                            isPlaying = isPlaying,
                            compact = isCompactPortrait,
                            primaryAccent = primaryAccent,
                            onPrimaryAccent = onPrimaryAccent,
                            secondaryText = secondaryText,
                            showControls = showControls,
                            controlsProminent = controlsProminent,
                            onPlayPause = onPlayPause,
                            onPrevious = onPrevious,
                            onNext = onNext,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SpectrumVisualCanvas(
    style: VisualizerStyle,
    bands: FloatArray,
    peakCaps: FloatArray,
    frameTick: Int,
    wavePhase: Float,
    primary: Color,
    secondary: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        @Suppress("UNUSED_VARIABLE")
        val tick = frameTick
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas

        when (style) {
            VisualizerStyle.BARS -> {
                val count = bands.size
                val gap = (w * 0.015f).coerceIn(4f, 12f)
                val barW = ((w - gap * (count - 1)) / count).coerceAtLeast(4f)
                val corner = CornerRadius(barW / 2f, barW / 2f)
                val barBrush = Brush.verticalGradient(listOf(primary, secondary.copy(alpha = 0.72f)))

                for (i in 0 until count) {
                    val mag = bands[i].coerceIn(0.03f, 1f)
                    val barH = (h * 0.88f * mag).coerceAtLeast(barW)
                    val x = i * (barW + gap)
                    val top = h - barH
                    drawRoundRect(
                        brush = barBrush,
                        topLeft = Offset(x, top),
                        size = Size(barW, barH),
                        cornerRadius = corner
                    )
                    val capY = (h - h * 0.88f * peakCaps[i] - barW * 0.85f).coerceIn(0f, h - barW)
                    drawCircle(
                        color = primary.copy(alpha = 0.85f),
                        radius = barW * 0.32f,
                        center = Offset(x + barW / 2f, capY)
                    )
                }
            }

            VisualizerStyle.MIRROR -> {
                val count = bands.size
                val gap = (w * 0.014f).coerceIn(4f, 10f)
                val barW = ((w - gap * (count - 1)) / count).coerceAtLeast(4f)
                val corner = CornerRadius(barW / 2f, barW / 2f)
                val midY = h * 0.5f
                val halfCount = count / 2
                val barBrush = Brush.verticalGradient(
                    listOf(secondary.copy(alpha = 0.78f), primary, secondary.copy(alpha = 0.78f))
                )
                for (i in 0 until count) {
                    val distFromCenter = kotlin.math.abs(i - halfCount).coerceIn(0, bands.lastIndex)
                    val bandIdx = (distFromCenter * 2).coerceIn(0, bands.lastIndex)
                    val mag = bands[bandIdx].coerceIn(0.04f, 1f)
                    val halfH = (h * 0.46f * mag).coerceAtLeast(barW / 2f)
                    val x = i * (barW + gap)
                    drawRoundRect(
                        brush = barBrush,
                        topLeft = Offset(x, midY - halfH),
                        size = Size(barW, halfH * 2f),
                        cornerRadius = corner
                    )
                }
            }

            VisualizerStyle.WAVE -> {
                val midY = h * 0.5f
                val bass = ((bands[0] + bands[1] + bands[2]) / 3f).coerceIn(0f, 1f)
                val mid = ((bands[6] + bands[8] + bands[10]) / 3f).coerceIn(0f, 1f)
                val treble = ((bands[15] + bands[18] + bands[21]) / 3f).coerceIn(0f, 1f)

                val layers = listOf(
                    Triple(primary.copy(alpha = 0.85f), 0.14f + bass * 0.34f, 1.0f),
                    Triple(secondary.copy(alpha = 0.65f), 0.10f + mid * 0.28f, 1.6f),
                    Triple(primary.copy(alpha = 0.42f), 0.07f + treble * 0.22f, 2.3f),
                )
                val steps = 48
                for ((layerIndex, layer) in layers.withIndex()) {
                    val (color, ampRatio, freq) = layer
                    val path = Path()
                    val phase = wavePhase + layerIndex * 1.15f
                    for (s in 0..steps) {
                        val t = s.toFloat() / steps
                        val x = t * w
                        val envelope = sin(t * PI).toFloat()
                        val bandIdx = (t * (bands.size - 1)).toInt().coerceIn(0, bands.lastIndex)
                        val bandBoost = 0.55f + bands[bandIdx] * 0.9f
                        val y = midY + sin(t * freq * 2.0 * PI + phase).toFloat() *
                            h * ampRatio * envelope * bandBoost
                        if (s == 0) path.moveTo(x, y) else path.lineTo(x, y)
                    }
                    drawPath(
                        path = path,
                        color = color,
                        style = Stroke(width = (8f - layerIndex * 2f).coerceAtLeast(3f), cap = StrokeCap.Round)
                    )
                }
            }

            VisualizerStyle.ORB -> {
                val count = bands.size
                val gap = (w * 0.015f).coerceIn(4f, 10f)
                val barW = ((w - gap * (count - 1)) / count).coerceAtLeast(4f)
                val corner = CornerRadius(barW / 2f, barW / 2f)
                val midY = h * 0.5f
                for (i in 0 until count) {
                    val mag = bands[i].coerceIn(0.04f, 1f)
                    val halfH = (h * 0.42f * mag).coerceAtLeast(barW / 2f)
                    val x = i * (barW + gap)
                    drawRoundRect(
                        color = if (i % 2 == 0) primary.copy(alpha = 0.78f) else secondary.copy(alpha = 0.7f),
                        topLeft = Offset(x, midY - halfH),
                        size = Size(barW, halfH * 2f),
                        cornerRadius = corner
                    )
                }
            }
        }
    }
}

@Composable
private fun OrbRingsCanvas(
    bands: FloatArray,
    frameTick: Int,
    primary: Color,
    secondary: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        @Suppress("UNUSED_VARIABLE")
        val tick = frameTick
        val bass = ((bands[0] + bands[1] + bands[2] + bands[3]) / 4f).coerceIn(0f, 1f)
        val mid = ((bands[7] + bands[9] + bands[11]) / 3f).coerceIn(0f, 1f)
        val maxR = size.minDimension / 2f
        val baseR = maxR * 0.72f
        drawCircle(
            color = primary.copy(alpha = 0.16f + bass * 0.22f),
            radius = (baseR + (maxR - baseR) * bass).coerceAtMost(maxR),
        )
        drawCircle(
            color = secondary.copy(alpha = 0.14f + mid * 0.18f),
            radius = (baseR * 0.94f + (maxR - baseR) * mid * 0.78f).coerceAtMost(maxR),
            style = Stroke(width = 6f)
        )
    }
}

@Composable
internal fun StandbyClockBlock(
    clockEpochMs: Long,
    clockStyle: StandbyClockStyle,
    showDate: Boolean,
    isCompact: Boolean,
    isLandscape: Boolean,
    primaryText: Color,
    accentColor: Color,
    secondaryText: Color,
) {
    val context = LocalContext.current
    val is24Hour = remember(context) { DateFormat.is24HourFormat(context) }
    val date = remember(clockEpochMs) { Date(clockEpochMs) }
    val hourText = remember(clockEpochMs, is24Hour) {
        SimpleDateFormat(if (is24Hour) "HH" else "h", Locale.getDefault()).format(date)
    }
    val minuteText = remember(clockEpochMs) {
        SimpleDateFormat("mm", Locale.getDefault()).format(date)
    }
    val timeText = remember(hourText, minuteText) { "$hourText:$minuteText" }
    val dateText = remember(clockEpochMs) {
        SimpleDateFormat("EEEE, MMM d", Locale.getDefault()).format(date)
    }

    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        when (clockStyle) {
            StandbyClockStyle.MODERN,
            StandbyClockStyle.VINYL -> {
                val fontSize = when {
                    isLandscape && isCompact -> 68.sp
                    isLandscape -> 112.sp
                    isCompact -> 72.sp
                    else -> 88.sp
                }
                Text(
                    text = timeText,
                    fontSize = fontSize,
                    lineHeight = (fontSize.value * 1.04f).sp,
                    fontFamily = RoundedSans,
                    fontWeight = FontWeight.Bold,
                    color = primaryText,
                    maxLines = 1,
                )
            }

            StandbyClockStyle.MINIMAL -> {
                val fontSize = when {
                    isLandscape && isCompact -> 64.sp
                    isLandscape -> 104.sp
                    isCompact -> 68.sp
                    else -> 84.sp
                }
                Text(
                    text = timeText,
                    fontSize = fontSize,
                    lineHeight = (fontSize.value * 1.04f).sp,
                    fontFamily = RoundedSans,
                    fontWeight = FontWeight.Light,
                    letterSpacing = 3.sp,
                    color = primaryText,
                    maxLines = 1,
                )
            }

            StandbyClockStyle.STACKED -> {
                val fontSize = when {
                    isLandscape && isCompact -> 54.sp
                    isLandscape -> 94.sp
                    isCompact -> 62.sp
                    else -> 82.sp
                }
                Text(
                    text = hourText,
                    fontSize = fontSize,
                    lineHeight = (fontSize.value * 0.94f).sp,
                    fontFamily = RoundedSans,
                    fontWeight = FontWeight.Bold,
                    color = primaryText,
                    maxLines = 1,
                )
                Text(
                    text = minuteText,
                    fontSize = fontSize,
                    lineHeight = (fontSize.value * 0.94f).sp,
                    fontFamily = RoundedSans,
                    fontWeight = FontWeight.Bold,
                    color = accentColor,
                    maxLines = 1,
                )
            }
        }

        if (showDate) {
            Spacer(Modifier.height(if (isCompact) 4.dp else 6.dp))
            Text(
                text = dateText,
                style = if (isCompact) MaterialTheme.typography.titleSmall else MaterialTheme.typography.titleMedium,
                fontFamily = RoundedSans,
                color = secondaryText,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun StandbyClockStage(
    song: Song,
    clockEpochMs: Long,
    clockStyle: StandbyClockStyle,
    showAlbumArt: Boolean,
    showDate: Boolean,
    showPlaybackBar: Boolean,
    isPlaying: Boolean,
    isLandscape: Boolean,
    isCompactHeight: Boolean,
    isCompactPortrait: Boolean,
    isTablet: Boolean,
    progressFraction: Float,
    displayedPositionMs: Long,
    totalDuration: Long,
    primaryAccent: Color,
    onPrimaryAccent: Color,
    primaryText: Color,
    secondaryText: Color,
    showControls: Boolean,
    controlsProminent: Boolean,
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
    modifier: Modifier = Modifier,
) {
    if (isLandscape) {
        Row(
            modifier = modifier
                .fillMaxSize()
                .padding(top = if (isCompactHeight) 40.dp else 52.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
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
                    .weight(0.48f)
                    .fillMaxHeight()
            ) {
                StandbyClockBlock(
                    clockEpochMs = clockEpochMs,
                    clockStyle = clockStyle,
                    showDate = showDate,
                    isCompact = isCompactHeight,
                    isLandscape = true,
                    primaryText = primaryText,
                    accentColor = primaryAccent,
                    secondaryText = secondaryText
                )
            }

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
                    .weight(0.52f)
                    .fillMaxHeight()
            ) {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    if (showAlbumArt) {
                        val artSize = when {
                            isTablet -> 200.dp
                            isCompactHeight -> 100.dp
                            else -> 168.dp
                        }
                        val artCorner = if (isCompactHeight) 20.dp else 28.dp
                        SmartImage(
                            model = song.albumArtUriString,
                            contentDescription = song.title,
                            shape = RoundedCornerShape(artCorner),
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.size(artSize)
                        )
                        Spacer(Modifier.height(if (isCompactHeight) 8.dp else 18.dp))
                    }
                    Text(
                        text = song.title,
                        style = if (isCompactHeight) MaterialTheme.typography.titleMedium else MaterialTheme.typography.headlineSmall,
                        fontFamily = RoundedSans,
                        fontWeight = FontWeight.Bold,
                        color = primaryText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(if (isCompactHeight) 2.dp else 4.dp))
                    Text(
                        text = song.displayArtist,
                        style = if (isCompactHeight) MaterialTheme.typography.bodySmall else MaterialTheme.typography.titleMedium,
                        fontFamily = RoundedSans,
                        color = secondaryText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center
                    )
                    if (showPlaybackBar) {
                        Spacer(Modifier.height(if (isCompactHeight) 8.dp else 18.dp))
                        StandbyProgressAndControls(
                            progressFraction = progressFraction,
                            displayedPositionMs = displayedPositionMs,
                            totalDuration = totalDuration,
                            isPlaying = isPlaying,
                            compact = isCompactHeight,
                            primaryAccent = primaryAccent,
                            onPrimaryAccent = onPrimaryAccent,
                            secondaryText = secondaryText,
                            showControls = showControls,
                            controlsProminent = controlsProminent,
                            onPlayPause = onPlayPause,
                            onPrevious = onPrevious,
                            onNext = onNext,
                            modifier = Modifier.widthIn(max = if (isTablet) 400.dp else 340.dp)
                        )
                    }
                }
            }
        }
    } else {
        val artSize = when {
            isCompactPortrait && clockStyle == StandbyClockStyle.STACKED -> 118.dp
            isCompactPortrait -> 142.dp
            clockStyle == StandbyClockStyle.STACKED -> 150.dp
            else -> 176.dp
        }

        Column(
            modifier = modifier
                .fillMaxSize()
                .widthIn(max = 520.dp)
                .padding(top = 56.dp, bottom = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceEvenly
        ) {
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
                    .weight(0.40f)
                    .fillMaxWidth()
            ) {
                StandbyClockBlock(
                    clockEpochMs = clockEpochMs,
                    clockStyle = clockStyle,
                    showDate = showDate,
                    isCompact = isCompactPortrait,
                    isLandscape = false,
                    primaryText = primaryText,
                    accentColor = primaryAccent,
                    secondaryText = secondaryText
                )
            }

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
                    .weight(0.60f)
                    .fillMaxWidth()
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.SpaceEvenly,
                    modifier = Modifier.fillMaxSize()
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (showAlbumArt) {
                            SmartImage(
                                model = song.albumArtUriString,
                                contentDescription = song.title,
                                shape = RoundedCornerShape(26.dp),
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.size(artSize)
                            )
                            Spacer(Modifier.height(if (isCompactPortrait) 10.dp else 16.dp))
                        }
                        Text(
                            text = song.title,
                            style = if (isCompactPortrait) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleLarge,
                            fontFamily = RoundedSans,
                            fontWeight = FontWeight.Bold,
                            color = primaryText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = song.displayArtist,
                            style = MaterialTheme.typography.bodyLarge,
                            fontFamily = RoundedSans,
                            color = secondaryText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center
                        )
                    }

                    if (showPlaybackBar) {
                        StandbyProgressAndControls(
                            progressFraction = progressFraction,
                            displayedPositionMs = displayedPositionMs,
                            totalDuration = totalDuration,
                            isPlaying = isPlaying,
                            compact = isCompactPortrait,
                            primaryAccent = primaryAccent,
                            onPrimaryAccent = onPrimaryAccent,
                            secondaryText = secondaryText,
                            showControls = showControls,
                            controlsProminent = controlsProminent,
                            onPlayPause = onPlayPause,
                            onPrevious = onPrevious,
                            onNext = onNext,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StandbyProgressAndControls(
    progressFraction: Float,
    displayedPositionMs: Long,
    totalDuration: Long,
    isPlaying: Boolean,
    compact: Boolean,
    primaryAccent: Color,
    onPrimaryAccent: Color,
    secondaryText: Color,
    showControls: Boolean,
    controlsProminent: Boolean = true,
    onPlayPause: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colorScheme = LocalMaterialTheme.current
    val animationSpeed = LocalAnimationSpeed.current
    var showRemainingTime by rememberSaveable { mutableStateOf(false) }
    val playSize = if (compact) 46.dp else 62.dp
    val playIconSize = if (compact) 23.dp else 29.dp
    val skipSize = if (compact) 36.dp else 48.dp
    val skipIconSize = if (compact) 18.dp else 23.dp
    val playCorner by animateDpAsState(
        targetValue = if (isPlaying) (if (compact) 14.dp else 18.dp) else (playSize / 2),
        animationSpec = tween(animationSpeed.scaledDuration(200)),
        label = "standbyPlayCorner"
    )
    // Smooth alpha fade without height collapse so artwork & clock NEVER jump vertically!
    val controlsAlpha by animateFloatAsState(
        targetValue = when {
            !showControls -> 0f
            controlsProminent -> 1f
            else -> 0.62f
        },
        animationSpec = tween(animationSpeed.scaledDuration(240)),
        label = "standbyControlsAlpha"
    )

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        LinearProgressIndicator(
            progress = { progressFraction.coerceIn(0f, 1f) },
            modifier = Modifier
                .fillMaxWidth()
                .height(if (compact) 5.dp else 6.dp)
                .clip(CircleShape),
            color = primaryAccent,
            trackColor = colorScheme.surfaceVariant.copy(alpha = 0.35f),
            drawStopIndicator = {}
        )
        Spacer(Modifier.height(if (compact) 4.dp else 6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = formatDuration(displayedPositionMs),
                style = MaterialTheme.typography.labelSmall,
                color = secondaryText
            )
            Text(
                text = if (showRemainingTime && totalDuration > 0L) {
                    "-${formatDuration((totalDuration - displayedPositionMs).coerceAtLeast(0L))}"
                } else {
                    formatDuration(totalDuration)
                },
                style = MaterialTheme.typography.labelSmall,
                color = secondaryText,
                modifier = Modifier.clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = { showRemainingTime = !showRemainingTime }
                )
            )
        }

        if (showControls) {
            Row(
                modifier = Modifier
                    .padding(top = if (compact) 8.dp else 14.dp)
                    .graphicsLayer { alpha = controlsAlpha },
                horizontalArrangement = Arrangement.spacedBy(if (compact) 14.dp else 18.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    onClick = onPrevious,
                    shape = CircleShape,
                    color = colorScheme.surfaceContainerHigh.copy(alpha = 0.78f),
                    modifier = Modifier.size(skipSize)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            painter = painterResource(R.drawable.rounded_skip_previous_filled_24),
                            contentDescription = stringResource(R.string.previous_track),
                            tint = colorScheme.onSurface,
                            modifier = Modifier.size(skipIconSize)
                        )
                    }
                }

                Surface(
                    onClick = onPlayPause,
                    shape = RoundedCornerShape(playCorner),
                    color = primaryAccent,
                    modifier = Modifier.size(playSize)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            painter = painterResource(
                                if (isPlaying) R.drawable.rounded_pause_filled_24
                                else R.drawable.rounded_play_arrow_filled_24
                            ),
                            contentDescription = stringResource(if (isPlaying) R.string.cd_pause else R.string.cd_play),
                            tint = onPrimaryAccent,
                            modifier = Modifier.size(playIconSize)
                        )
                    }
                }

                Surface(
                    onClick = onNext,
                    shape = CircleShape,
                    color = colorScheme.surfaceContainerHigh.copy(alpha = 0.78f),
                    modifier = Modifier.size(skipSize)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            painter = painterResource(R.drawable.rounded_skip_next_filled_24),
                            contentDescription = stringResource(R.string.next_track),
                            tint = colorScheme.onSurface,
                            modifier = Modifier.size(skipIconSize)
                        )
                    }
                }
            }
        }
    }
}
