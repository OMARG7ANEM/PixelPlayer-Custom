package com.pixel.player.ui.glancewidget

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.coerceAtMost
import androidx.compose.ui.unit.coerceIn
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min

/*
 * What fits in a widget of a given size. The widgets draw from these, and PlayerInfoWidgets loads
 * the covers in the shapes named here before it updates them. Launchers report sizes of 0 at first,
 * so nothing here may come out at 0 or below.
 */

/** The box a cover fills. */
internal data class WidgetCoverShape(val width: Dp, val height: Dp, val cornerRadius: Dp)

private fun square(size: Dp, cornerRadius: Dp) = WidgetCoverShape(size, size, cornerRadius)

private fun pill(width: Dp, height: Dp) = WidgetCoverShape(width, height, min(width, height) / 2)

/** The covers a widget shows: the current song's, and those of the songs that follow. */
internal data class WidgetCoverShapes(val current: WidgetCoverShape?, val queue: WidgetCoverShape? = null)

private val MIN_SIDE = 16.dp

// Main widget

internal enum class PlayerWidgetLayout {
    /** One column: only the play button. */
    BUTTON,

    /** One column: the cover over one to three buttons. */
    COLUMN,

    /** The cover next to the play button. */
    COVER_ROW,

    /** Cover, title and buttons in one row. */
    TEXT_ROW,

    /** The cover over play, and previous and next below. */
    STACKED,

    /** Cover and title over the buttons. */
    MEDIUM,

    /** [MEDIUM] with a like button. */
    LARGE,

    /** [MEDIUM] with the next songs below. */
    QUEUE,
}

internal fun playerWidgetLayout(size: DpSize): PlayerWidgetLayout = when {
    size.width < 120.dp ->
        if (columnButtonCount(size.height) == 0) PlayerWidgetLayout.BUTTON else PlayerWidgetLayout.COLUMN
    size.width < 200.dp && size.height < 130.dp -> PlayerWidgetLayout.COVER_ROW
    size.width < 250.dp && size.height < 130.dp -> PlayerWidgetLayout.TEXT_ROW
    size.width < 250.dp -> PlayerWidgetLayout.STACKED
    size.height < 140.dp -> PlayerWidgetLayout.TEXT_ROW
    size.width < 300.dp || size.height < 180.dp -> PlayerWidgetLayout.MEDIUM
    size.height < 220.dp -> PlayerWidgetLayout.LARGE
    else -> PlayerWidgetLayout.QUEUE
}

internal val PLAYER_WIDGET_PADDING = 16.dp

internal val COLUMN_COVER_HEIGHT = 48.dp
internal val COLUMN_COVER_GAP = 14.dp
internal val COLUMN_BUTTON_GAP = 10.dp
private val COLUMN_MIN_BUTTON_HEIGHT = 32.dp

/** Buttons that fit under the cover of the one column widget: play, then next, then previous. */
internal fun columnButtonCount(height: Dp): Int {
    val forButtons = height - PLAYER_WIDGET_PADDING * 2 - COLUMN_COVER_HEIGHT - COLUMN_COVER_GAP
    return ((forButtons + COLUMN_BUTTON_GAP) / (COLUMN_MIN_BUTTON_HEIGHT + COLUMN_BUTTON_GAP))
        .toInt()
        .coerceIn(0, 3)
}

internal val COVER_ROW_GAP = 14.dp

/** Higher than this a single row only gets taller buttons, not more content. */
private val MAX_ROW_HEIGHT = 72.dp

internal fun widgetRowHeight(height: Dp): Dp = (height - PLAYER_WIDGET_PADDING * 2).coerceIn(MIN_SIDE, MAX_ROW_HEIGHT)

internal val ROW_BUTTON_WIDTH = 48.dp
internal val ROW_BUTTON_GAP = 10.dp
internal val ROW_COVER_GAP = 10.dp
internal val ROW_TEXT_GAP = 8.dp
private val ROW_MIN_TEXT_WIDTH = 64.dp
private val ROW_MIN_COVER = 36.dp

internal data class TextRowMetrics(val height: Dp, val cover: Dp, val showNext: Boolean)

/** The cover makes room for the title down to a point, then the next button does. */
internal fun textRowMetrics(size: DpSize): TextRowMetrics {
    val height = widgetRowHeight(size.height)
    val besidePlay = size.width - PLAYER_WIDGET_PADDING * 2 - ROW_COVER_GAP - ROW_MIN_TEXT_WIDTH - ROW_TEXT_GAP -
        ROW_BUTTON_WIDTH
    val besideBoth = besidePlay - ROW_BUTTON_GAP - ROW_BUTTON_WIDTH
    val showNext = besideBoth >= ROW_MIN_COVER
    val coverRoom = (if (showNext) besideBoth else besidePlay).coerceAtLeast(ROW_MIN_COVER)
    return TextRowMetrics(height = height, cover = min(height, coverRoom), showNext = showNext)
}

internal val STACKED_PADDING = 12.dp
internal val STACKED_GAP = 8.dp
private val STACKED_MAX_BUTTON_HEIGHT = 50.dp

internal data class StackedMetrics(val cover: WidgetCoverShape, val buttonHeight: Dp)

internal fun stackedMetrics(size: DpSize): StackedMetrics {
    val rows = size.height - STACKED_PADDING * 2 - STACKED_GAP * 2
    val buttonHeight = (rows / 3).coerceIn(MIN_SIDE, STACKED_MAX_BUTTON_HEIGHT)
    val coverWidth = (size.width - STACKED_PADDING * 2).coerceAtLeast(MIN_SIDE)
    val coverHeight = (rows - buttonHeight * 2).coerceAtLeast(MIN_SIDE)
    val radius = min(64.dp, min(coverWidth, coverHeight) / 2)
    return StackedMetrics(WidgetCoverShape(coverWidth, coverHeight, radius), buttonHeight)
}

internal val MEDIUM_GAP = 12.dp
private val MEDIUM_MIN_BUTTON_HEIGHT = 40.dp
private val MEDIUM_MAX_COVER = 80.dp

internal data class MediumMetrics(
    val cover: Dp,
    val textLines: Int,
    val isSplit: Boolean = false,
)

internal fun mediumMetrics(size: DpSize): MediumMetrics {
    if (size.width >= 380.dp && size.height >= 140.dp) {
        val innerHeight = (size.height - PLAYER_WIDGET_PADDING * 2).coerceAtLeast(MIN_SIDE)
        val innerWidth = (size.width - PLAYER_WIDGET_PADDING * 2).coerceAtLeast(MIN_SIDE)
        val cover = min(innerHeight, innerWidth * 0.36f).coerceIn(88.dp, 148.dp)
        return MediumMetrics(cover = cover, textLines = 2, isSplit = true)
    }
    val cover = (size.height - PLAYER_WIDGET_PADDING * 2 - MEDIUM_GAP - MEDIUM_MIN_BUTTON_HEIGHT)
        .coerceIn(ROW_MIN_COVER, MEDIUM_MAX_COVER)
    return MediumMetrics(cover = cover, textLines = if (cover == MEDIUM_MAX_COVER) 2 else 1)
}

internal val LARGE_COVER = 64.dp

internal data class LargeMetrics(
    val cover: Dp,
    val cornerRadius: Dp,
    val isSplit: Boolean,
)

internal fun largeMetrics(size: DpSize): LargeMetrics {
    if (size.width >= 380.dp && size.height >= 170.dp) {
        val innerHeight = (size.height - PLAYER_WIDGET_PADDING * 2).coerceAtLeast(MIN_SIDE)
        val innerWidth = (size.width - PLAYER_WIDGET_PADDING * 2).coerceAtLeast(MIN_SIDE)
        val cover = min(innerHeight, innerWidth * 0.38f).coerceIn(104.dp, 176.dp)
        return LargeMetrics(cover = cover, cornerRadius = 20.dp, isSplit = true)
    }
    return LargeMetrics(cover = LARGE_COVER, cornerRadius = 18.dp, isSplit = false)
}

internal val QUEUE_DIVIDER_HEIGHT = 2.dp
internal val QUEUE_DIVIDER_GAP = 12.dp

/** Heights of the rows of [PlayerWidgetLayout.QUEUE]. */
internal data class QueueMetrics(
    val cover: Dp,
    val controlsGap: Dp,
    val controls: Dp,
    val queueCover: Dp,
    val titleLines: Int,
    val isSplitHeader: Boolean = false,
) {
    val height: Dp
        get() = if (isSplitHeader) {
            PLAYER_WIDGET_PADDING * 2 + cover + QUEUE_DIVIDER_HEIGHT + QUEUE_DIVIDER_GAP * 2 + queueCover
        } else {
            PLAYER_WIDGET_PADDING * 2 + cover + controlsGap + controls +
                QUEUE_DIVIDER_HEIGHT + QUEUE_DIVIDER_GAP + queueCover
        }
}

private val ROOMY_QUEUE =
    QueueMetrics(cover = 68.dp, controlsGap = 14.dp, controls = 56.dp, queueCover = 58.dp, titleLines = 2)
private val COMPACT_QUEUE =
    QueueMetrics(cover = 60.dp, controlsGap = 10.dp, controls = 48.dp, queueCover = 54.dp, titleLines = 1)

internal fun queueMetrics(size: DpSize): QueueMetrics {
    if (size.width >= 400.dp && size.height >= 260.dp) {
        val innerWidth = (size.width - PLAYER_WIDGET_PADDING * 2).coerceAtLeast(MIN_SIDE)
        val innerHeight = (size.height - PLAYER_WIDGET_PADDING * 2).coerceAtLeast(MIN_SIDE)
        val cell = ((innerWidth - 8.dp * 3) / 4).coerceAtLeast(MIN_SIDE)
        val availableForCovers = (innerHeight - QUEUE_DIVIDER_HEIGHT - QUEUE_DIVIDER_GAP * 2).coerceAtLeast(MIN_SIDE * 2)
        val cover = min(availableForCovers * 0.56f, innerWidth * 0.28f).coerceIn(96.dp, 136.dp)
        val maxQueueByHeight = (availableForCovers - cover).coerceAtLeast(MIN_SIDE)
        val queueCover = min(min(maxQueueByHeight, cell), 104.dp).coerceAtLeast(56.dp)
        return QueueMetrics(
            cover = cover,
            controlsGap = 0.dp,
            controls = 50.dp,
            queueCover = queueCover,
            titleLines = 2,
            isSplitHeader = true,
        )
    }
    return if (size.height >= ROOMY_QUEUE.height) ROOMY_QUEUE else COMPACT_QUEUE
}

internal fun playerWidgetCovers(size: DpSize): WidgetCoverShapes {
    val innerWidth = (size.width - PLAYER_WIDGET_PADDING * 2).coerceAtLeast(MIN_SIDE)
    return when (playerWidgetLayout(size)) {
        PlayerWidgetLayout.BUTTON -> WidgetCoverShapes(null)
        PlayerWidgetLayout.COLUMN -> WidgetCoverShapes(pill(innerWidth, COLUMN_COVER_HEIGHT))
        PlayerWidgetLayout.COVER_ROW -> {
            val beside = ((innerWidth - COVER_ROW_GAP) / 2).coerceAtLeast(MIN_SIDE)
            val side = min(widgetRowHeight(size.height), beside)
            WidgetCoverShapes(pill(side, side))
        }
        PlayerWidgetLayout.TEXT_ROW -> textRowMetrics(size).cover.let { WidgetCoverShapes(pill(it, it)) }
        PlayerWidgetLayout.STACKED -> WidgetCoverShapes(stackedMetrics(size).cover)
        PlayerWidgetLayout.MEDIUM -> mediumMetrics(size).let {
            WidgetCoverShapes(square(it.cover, if (it.isSplit) 18.dp else 16.dp))
        }
        PlayerWidgetLayout.LARGE -> largeMetrics(size).let {
            WidgetCoverShapes(square(it.cover, it.cornerRadius))
        }
        PlayerWidgetLayout.QUEUE -> queueMetrics(size).let {
            val mainRadius = if (it.isSplitHeader) 20.dp else 16.dp
            val queueRadius = if (it.isSplitHeader) 16.dp else 14.dp
            WidgetCoverShapes(square(it.cover, mainRadius), queue = square(it.queueCover, queueRadius))
        }
    }
}

// Player bar

internal data class BarMetrics(
    val verticalPadding: Dp,
    val showPrevious: Boolean,
    val cover: Dp = COVER,
    val buttonSize: Dp = BUTTON,
    val showFavorite: Boolean = false,
) {
    val coverShape: WidgetCoverShape get() = square(cover, min(18.dp, cover / 3))

    companion object {
        val PADDING = 16.dp
        val COVER = 44.dp
        val BUTTON = 40.dp
        val BUTTON_GAP = 6.dp
        val TEXT_GAP = 8.dp
        val MIN_TEXT_WIDTH = 48.dp
        val COVER_SHAPE = square(COVER, 16.dp)
    }
}

internal fun barMetrics(size: DpSize): BarMetrics {
    val spacious = size.width >= 340.dp && size.height >= 72.dp
    val cover = if (spacious) (size.height - 24.dp).coerceIn(BarMetrics.COVER, 76.dp) else BarMetrics.COVER
    val buttonSize = if (spacious) (cover * 0.76f).coerceIn(BarMetrics.BUTTON, 54.dp) else BarMetrics.BUTTON
    val buttonGap = if (spacious) 8.dp else BarMetrics.BUTTON_GAP
    val textGap = if (spacious) 12.dp else BarMetrics.TEXT_GAP
    val besideThree = size.width - BarMetrics.PADDING * 2 - cover - textGap * 2 -
        buttonSize * 3 - buttonGap * 2
    val besideFour = besideThree - buttonSize - buttonGap
    return BarMetrics(
        verticalPadding = ((size.height - cover) / 2).coerceIn(0.dp, BarMetrics.PADDING),
        showPrevious = besideThree >= BarMetrics.MIN_TEXT_WIDTH,
        cover = cover,
        buttonSize = buttonSize,
        showFavorite = spacious && size.width >= 420.dp && besideFour >= 120.dp,
    )
}

// Player controls

/**
 * Cover and title over five buttons on phones, everything in one row when low & wide, or a native
 * two-column hero split card on spacious tablet widgets so the album art fills the height with zero
 * empty middle void and proportional controls.
 */
internal data class ControlMetrics(
    val padding: Dp,
    val cover: Dp,
    val buttonHeight: Dp,
    val isSingleRow: Boolean,
    val titleLines: Int,
    val showArtist: Boolean,
    val isTabletLarge: Boolean = false,
    val isSplitLayout: Boolean = false,
    val isTwoRowSplit: Boolean = false,
) {
    val coverShape: WidgetCoverShape get() = square(cover, min(22.dp, cover / 3))
}

private val CONTROL_COVER = 80.dp
private val CONTROL_BUTTON_HEIGHT = 48.dp
private val CONTROL_LOW_BUTTON_HEIGHT = 40.dp
internal val CONTROL_LOW_GAP = 6.dp
private val CONTROL_SINGLE_ROW_WIDTH = 460.dp
private val CONTROL_ARTIST_MIN_HEIGHT = 36.dp
internal val CONTROL_SPLIT_GAP = 18.dp

internal fun controlMetrics(size: DpSize): ControlMetrics {
    // Spacious tablet / large landscape card (e.g. Xiaomi Pad 8 4x2+):
    // Native two-column hero split — lush album art fills the left height while the right column
    // holds bold metadata + well-proportioned controls with zero dead void in the middle.
    if (size.width >= 400.dp && size.height >= 165.dp) {
        val roomy = size.width >= 460.dp && size.height >= 200.dp
        val padding = if (roomy) 20.dp else 16.dp
        val innerWidth = (size.width - padding * 2).coerceAtLeast(MIN_SIDE)
        val innerHeight = (size.height - padding * 2).coerceAtLeast(MIN_SIDE)
        val cover = min(innerHeight, innerWidth * 0.38f).coerceIn(112.dp, 224.dp)
        val isTwoRowSplit = innerHeight >= 180.dp && cover >= 164.dp
        val buttonHeight = if (isTwoRowSplit) {
            if (roomy) 54.dp else 48.dp
        } else {
            if (roomy) 50.dp else 46.dp
        }
        return ControlMetrics(
            padding = padding,
            cover = cover,
            buttonHeight = buttonHeight,
            isSingleRow = false,
            titleLines = 2,
            showArtist = true,
            isTabletLarge = roomy,
            isSplitLayout = true,
            isTwoRowSplit = isTwoRowSplit,
        )
    }
    if (size.height >= 160.dp) {
        return ControlMetrics(16.dp, CONTROL_COVER, CONTROL_BUTTON_HEIGHT, false, titleLines = 2, showArtist = true)
    }
    if (size.width >= CONTROL_SINGLE_ROW_WIDTH) {
        val height = widgetRowHeight(size.height)
        return ControlMetrics(
            padding = 16.dp,
            cover = height,
            buttonHeight = min(height, CONTROL_BUTTON_HEIGHT),
            isSingleRow = true,
            titleLines = 1,
            showArtist = height >= CONTROL_ARTIST_MIN_HEIGHT,
        )
    }
    val padding = 12.dp
    val inner = size.height - padding * 2
    val buttonHeight = if (inner >= 94.dp) CONTROL_BUTTON_HEIGHT else CONTROL_LOW_BUTTON_HEIGHT
    val cover = (inner - buttonHeight - CONTROL_LOW_GAP).coerceIn(MIN_SIDE, CONTROL_COVER)
    return ControlMetrics(
        padding = padding,
        cover = cover,
        buttonHeight = buttonHeight,
        isSingleRow = false,
        titleLines = 1,
        showArtist = cover >= CONTROL_ARTIST_MIN_HEIGHT,
    )
}

// Square player

internal fun isGridWideLayout(size: DpSize): Boolean =
    size.width >= 280.dp && size.width > size.height * 1.35f

/** Side of the four cells of the square player. */
internal fun gridCellSize(size: DpSize): Dp =
    ((min(size.width, size.height) - 16.dp * 2 - GRID_GAP) / 2).coerceAtLeast(MIN_SIDE)

internal val GRID_GAP = 6.dp

internal fun gridCoverShape(size: DpSize): WidgetCoverShape {
    if (isGridWideLayout(size)) {
        val padding = if (size.height >= 180.dp) 18.dp else 14.dp
        val innerH = (size.height - padding * 2).coerceAtLeast(MIN_SIDE)
        val innerW = (size.width - padding * 2).coerceAtLeast(MIN_SIDE)
        val side = min(innerH, innerW * 0.44f).coerceAtLeast(MIN_SIDE)
        return square(side, min(22.dp, side / 4))
    }
    val cell = gridCellSize(size)
    return square(cell, min(22.dp, maxOf(16.dp, cell / 5)))
}

// Lyrics

internal val LYRICS_COVER_SHAPE = square(40.dp, 12.dp)

internal fun isLyricsTabletSplit(size: DpSize): Boolean =
    size.width >= 400.dp && size.height >= 200.dp

internal fun lyricsCoverShape(size: DpSize): WidgetCoverShape {
    if (isLyricsTabletSplit(size)) {
        val leftColWidth = (size.width * 0.34f).coerceIn(148.dp, 196.dp)
        val maxCoverByHeight = (size.height - 36.dp - 44.dp - 48.dp - 24.dp).coerceAtLeast(64.dp)
        val side = min(leftColWidth, maxCoverByHeight).coerceIn(72.dp, 140.dp)
        return square(side, 18.dp)
    }
    return LYRICS_COVER_SHAPE
}

/** Too low for the song's row over both lines: they then stand beside the play button. */
internal fun isLyricsWidgetLow(size: DpSize): Boolean = size.height < 155.dp

internal fun showsLyricsCover(size: DpSize): Boolean = !isLyricsWidgetLow(size) || size.width >= 360.dp

// Pill

internal data class PillDimensions(
    val pillHeight: Dp,
    val circleSize: Dp,
    val showCover: Boolean,
    val showSkipButtons: Boolean = false,
) {
    val coverShape: WidgetCoverShape get() = pill(circleSize, circleSize)
}

/**
 * Clamps launcher-reported heights so degenerate/initial sizes never produce non-positive artwork
 * or button sizes. Where the title would not fit between the two circles, the cover goes.
 * On wide tablet pills (`>= 380 dp`), adds previous/next circular controls beside Play/Pause.
 */
internal fun resolvePillDimensions(available: DpSize): PillDimensions {
    val isWideTabletPill = available.width >= 380.dp
    val maxHeight = if (isWideTabletPill) 72.dp else MAX_PILL_HEIGHT
    val pillHeight = available.height.coerceIn(MIN_PILL_HEIGHT, maxHeight)
    val circleSize = (pillHeight - PILL_INSET * 2).coerceAtLeast(MIN_CIRCLE_SIZE)
    val showSkipButtons = isWideTabletPill &&
        (available.width - PILL_INSET * 2 - circleSize * 4 - PILL_COVER_GAP - PILL_TEXT_GAP - 12.dp) >= 110.dp
    val controlsWidth = if (showSkipButtons) circleSize * 3 + 12.dp else circleSize
    val titleWidth = available.width - PILL_INSET * 2 - circleSize - PILL_COVER_GAP - PILL_TEXT_GAP - controlsWidth
    return PillDimensions(
        pillHeight = pillHeight,
        circleSize = circleSize,
        showCover = titleWidth >= PILL_MIN_TITLE_WIDTH,
        showSkipButtons = showSkipButtons,
    )
}

internal val PILL_INSET = 6.dp
internal val PILL_COVER_GAP = 10.dp
internal val PILL_TEXT_GAP = 8.dp
private val PILL_MIN_TITLE_WIDTH = 48.dp
private val MIN_PILL_HEIGHT = 36.dp
private val MAX_PILL_HEIGHT = 64.dp
private val MIN_CIRCLE_SIZE = 16.dp
