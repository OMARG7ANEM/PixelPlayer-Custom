package com.pixel.player.ui.glancewidget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.coerceIn
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ColumnScope
import androidx.glance.layout.Row
import androidx.glance.layout.RowScope
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import com.pixel.player.R
import com.pixel.player.data.model.PlayerInfo

/** The player in whatever size it is given; [playerWidgetLayout] picks what fits. */
class PixelPlayerGlanceWidget : GlanceAppWidget() {

    override val sizeMode = SizeMode.Exact
    override val stateDefinition = PlayerInfoStateDefinition

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideContent {
            val playerInfo = currentPlayerInfo()
            WidgetTheme(playerInfo.themeColors) { PlayerWidgetContent(playerInfo) }
        }
    }
}

@Composable
private fun PlayerWidgetContent(playerInfo: PlayerInfo) {
    val size = LocalSize.current
    val layout = playerWidgetLayout(size)
    val covers = playerWidgetCovers(size)
    val surfaceRadius = when (layout) {
        PlayerWidgetLayout.BUTTON,
        PlayerWidgetLayout.COLUMN,
        PlayerWidgetLayout.COVER_ROW,
        PlayerWidgetLayout.TEXT_ROW -> 60.dp
        else -> 28.dp
    }
    Box(
        modifier = GlanceModifier
            .fillMaxSize()
            .roundedBackground(GlanceTheme.colors.surface, surfaceRadius)
            .padding(if (layout == PlayerWidgetLayout.STACKED) STACKED_PADDING else PLAYER_WIDGET_PADDING),
        contentAlignment = Alignment.Center
    ) {
        when (layout) {
            PlayerWidgetLayout.BUTTON -> PlayPauseControl(
                modifier = GlanceModifier.fillMaxSize(),
                isPlaying = playerInfo.isPlaying,
                iconSize = 36.dp,
                cornerRadius = if (playerInfo.isPlaying) 20.dp else 60.dp
            )
            PlayerWidgetLayout.COLUMN -> ColumnLayout(playerInfo, covers, columnButtonCount(size.height))
            PlayerWidgetLayout.COVER_ROW -> CoverRowLayout(playerInfo, covers, widgetRowHeight(size.height))
            PlayerWidgetLayout.TEXT_ROW -> TextRowLayout(playerInfo, covers, textRowMetrics(size))
            PlayerWidgetLayout.STACKED -> StackedLayout(playerInfo, covers, stackedMetrics(size).buttonHeight)
            PlayerWidgetLayout.MEDIUM -> MediumLayout(playerInfo, covers, mediumMetrics(size))
            PlayerWidgetLayout.LARGE -> LargeLayout(playerInfo, covers, largeMetrics(size))
            PlayerWidgetLayout.QUEUE -> QueueLayout(playerInfo, covers, queueMetrics(size))
        }
    }
}

@Composable
private fun ColumnLayout(playerInfo: PlayerInfo, covers: WidgetCoverShapes, buttonCount: Int) {
    Column(
        modifier = GlanceModifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        CurrentCover(playerInfo, covers, openPlayerOnClick = true)
        Spacer(GlanceModifier.height(COLUMN_COVER_GAP))
        Column(modifier = GlanceModifier.defaultWeight().fillMaxWidth().cornerRadius(60.dp)) {
            if (buttonCount >= 3) {
                PreviousControl(columnButton(), iconSize = 26.dp, cornerRadius = 10.dp)
                Spacer(GlanceModifier.height(COLUMN_BUTTON_GAP))
            }
            PlayPauseControl(
                columnButton(),
                playerInfo.isPlaying,
                iconSize = 26.dp,
                cornerRadius = if (playerInfo.isPlaying) 12.dp else 24.dp
            )
            if (buttonCount >= 2) {
                Spacer(GlanceModifier.height(COLUMN_BUTTON_GAP))
                NextControl(columnButton(), iconSize = 26.dp, cornerRadius = 10.dp)
            }
        }
    }
}

private fun ColumnScope.columnButton() = GlanceModifier.defaultWeight().fillMaxWidth()

@Composable
private fun CoverRowLayout(playerInfo: PlayerInfo, covers: WidgetCoverShapes, height: Dp) {
    Row(
        modifier = GlanceModifier.fillMaxWidth().height(height).cornerRadius(60.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        CurrentCover(playerInfo, covers, openPlayerOnClick = true)
        Spacer(GlanceModifier.width(COVER_ROW_GAP))
        PlayPauseControl(
            rowButton(),
            playerInfo.isPlaying,
            iconSize = 26.dp,
            cornerRadius = if (playerInfo.isPlaying) 12.dp else 24.dp
        )
    }
}

@Composable
private fun TextRowLayout(playerInfo: PlayerInfo, covers: WidgetCoverShapes, metrics: TextRowMetrics) {
    val context = LocalContext.current
    val size = LocalSize.current
    val showPrevious = metrics.showNext && size.width >= 400.dp
    val buttonCount = when {
        showPrevious -> 3
        metrics.showNext -> 2
        else -> 1
    }
    val buttonsWidth = ROW_BUTTON_WIDTH * buttonCount + ROW_BUTTON_GAP * (buttonCount - 1)
    val textWidth = (size.width - PLAYER_WIDGET_PADDING * 2 - metrics.cover -
        ROW_COVER_GAP - ROW_TEXT_GAP - buttonsWidth).coerceAtLeast(64.dp)
    Row(
        modifier = GlanceModifier.fillMaxWidth().height(metrics.height).cornerRadius(60.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = GlanceModifier
                .defaultWeight()
                .fillMaxHeight()
                .cornerRadius(16.dp)
                .clickable(
                    onClick = openPlayerAction(context),
                    rippleOverride = R.drawable.widget_header_ripple_16
                ),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CurrentCover(playerInfo, covers)
            Spacer(GlanceModifier.width(ROW_COVER_GAP))
            Column(modifier = GlanceModifier.defaultWeight()) {
                SongTitle(playerInfo, maxWidthDp = textWidth, fontSize = if (showPrevious) 17 else 16)
                if (playerInfo.artistName.isNotEmpty() && metrics.height >= 40.dp) {
                    WidgetText(
                        text = playerInfo.artistName,
                        maxWidthDp = textWidth,
                        fontSize = 14.sp,
                        color = GlanceTheme.colors.onSurface,
                        maxLines = 1
                    )
                }
            }
        }
        Spacer(GlanceModifier.width(ROW_TEXT_GAP))
        val buttonModifier = GlanceModifier.width(ROW_BUTTON_WIDTH).fillMaxHeight()
        LeftToRightRow(
            modifier = GlanceModifier.fillMaxHeight(),
            gap = ROW_BUTTON_GAP,
            items = buildList {
                if (showPrevious) {
                    add { PreviousControl(buttonModifier, iconSize = 24.dp, cornerRadius = 14.dp) }
                }
                add {
                    PlayPauseControl(
                        buttonModifier,
                        playerInfo.isPlaying,
                        iconSize = 26.dp,
                        cornerRadius = if (playerInfo.isPlaying) 12.dp else 24.dp
                    )
                }
                if (metrics.showNext) {
                    add { NextControl(buttonModifier, iconSize = 24.dp, cornerRadius = 14.dp) }
                }
            }
        )
    }
}

@Composable
private fun StackedLayout(playerInfo: PlayerInfo, covers: WidgetCoverShapes, buttonHeight: Dp) {
    Column(
        modifier = GlanceModifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        CurrentCover(playerInfo, covers, openPlayerOnClick = true)
        Spacer(GlanceModifier.height(STACKED_GAP))
        PlayPauseControl(
            modifier = GlanceModifier.fillMaxWidth().height(buttonHeight),
            isPlaying = playerInfo.isPlaying,
            iconSize = 26.dp,
            cornerRadius = if (playerInfo.isPlaying) 12.dp else 60.dp
        )
        Spacer(GlanceModifier.height(STACKED_GAP))
        LeftToRightRow(
            modifier = GlanceModifier.fillMaxWidth().height(buttonHeight),
            gap = STACKED_GAP,
            items = listOf(
                { PreviousControl(rowButton(), iconSize = 26.dp, cornerRadius = 16.dp) },
                { NextControl(rowButton(), iconSize = 26.dp, cornerRadius = 16.dp) }
            )
        )
    }
}

@Composable
private fun MediumLayout(playerInfo: PlayerInfo, covers: WidgetCoverShapes, metrics: MediumMetrics) {
    val context = LocalContext.current
    val size = LocalSize.current
    if (metrics.isSplit) {
        val rightColWidth = (size.width - PLAYER_WIDGET_PADDING * 2 - metrics.cover - 16.dp)
            .coerceAtLeast(120.dp)
        Row(
            modifier = GlanceModifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CurrentCover(playerInfo, covers, openPlayerOnClick = true)
            Spacer(GlanceModifier.width(16.dp))
            val rightColModifier = if (metrics.cover >= 108.dp) {
                GlanceModifier.defaultWeight().height(metrics.cover)
            } else {
                GlanceModifier.defaultWeight().fillMaxHeight()
            }
            Column(modifier = rightColModifier) {
                Row(
                    modifier = GlanceModifier
                        .fillMaxWidth()
                        .cornerRadius(16.dp)
                        .clickable(
                            onClick = openPlayerAction(context),
                            rippleOverride = R.drawable.widget_header_ripple_16
                        ),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = GlanceModifier.fillMaxWidth()) {
                        SongTitle(playerInfo, maxWidthDp = rightColWidth, fontSize = 18, maxLines = 2)
                        Spacer(GlanceModifier.height(2.dp))
                        SongArtist(playerInfo, maxWidthDp = rightColWidth, fontSize = 14)
                    }
                }
                Spacer(GlanceModifier.defaultWeight())
                ProminentThreeControls(
                    isPlaying = playerInfo.isPlaying,
                    height = 48.dp,
                    sideWidth = (rightColWidth * 0.25f).coerceIn(48.dp, 64.dp),
                    iconSize = 22.dp
                )
            }
        }
        return
    }
    val textWidth = (size.width - PLAYER_WIDGET_PADDING * 2 - (covers.current?.width ?: 0.dp) - 12.dp)
        .coerceAtLeast(80.dp)
    Column(modifier = GlanceModifier.fillMaxSize()) {
        Row(
            modifier = GlanceModifier
                .fillMaxWidth()
                .cornerRadius(16.dp)
                .clickable(
                    onClick = openPlayerAction(context),
                    rippleOverride = R.drawable.widget_header_ripple_16
                ),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CurrentCover(playerInfo, covers)
            Spacer(GlanceModifier.width(12.dp))
            Column(modifier = GlanceModifier.defaultWeight()) {
                SongTitle(playerInfo, maxWidthDp = textWidth, maxLines = metrics.textLines)
                SongArtist(playerInfo, maxWidthDp = textWidth, maxLines = metrics.textLines)
            }
        }
        Spacer(GlanceModifier.height(MEDIUM_GAP))
        ThreeControls(playerInfo.isPlaying, GlanceModifier.defaultWeight().fillMaxWidth())
    }
}

@Composable
private fun LargeLayout(playerInfo: PlayerInfo, covers: WidgetCoverShapes, metrics: LargeMetrics) {
    val context = LocalContext.current
    val size = LocalSize.current
    if (metrics.isSplit) {
        val rightColWidth = (size.width - PLAYER_WIDGET_PADDING * 2 - metrics.cover - 18.dp)
            .coerceAtLeast(140.dp)
        val textWidth = (rightColWidth - 50.dp).coerceAtLeast(80.dp)
        Row(
            modifier = GlanceModifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CurrentCover(playerInfo, covers, openPlayerOnClick = true)
            Spacer(GlanceModifier.width(18.dp))
            val rightColModifier = if (metrics.cover >= 120.dp) {
                GlanceModifier.defaultWeight().height(metrics.cover)
            } else {
                GlanceModifier.defaultWeight().fillMaxHeight()
            }
            Column(modifier = rightColModifier) {
                Row(
                    modifier = GlanceModifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = GlanceModifier
                            .defaultWeight()
                            .cornerRadius(16.dp)
                            .clickable(
                                onClick = openPlayerAction(context),
                                rippleOverride = R.drawable.widget_header_ripple_16
                            )
                    ) {
                        SongTitle(playerInfo, maxWidthDp = textWidth, fontSize = 20, maxLines = 2)
                        Spacer(GlanceModifier.height(4.dp))
                        SongArtist(playerInfo, maxWidthDp = textWidth, fontSize = 15)
                    }
                    Spacer(GlanceModifier.width(8.dp))
                    FavoriteButton(
                        modifier = GlanceModifier.size(42.dp),
                        isFavorite = playerInfo.isFavorite,
                        backgroundColor = if (playerInfo.isFavorite) {
                            GlanceTheme.colors.primaryContainer
                        } else {
                            GlanceTheme.colors.surfaceVariant
                        },
                        iconColor = if (playerInfo.isFavorite) {
                            GlanceTheme.colors.onPrimaryContainer
                        } else {
                            GlanceTheme.colors.onSurfaceVariant
                        },
                        cornerRadius = if (playerInfo.isFavorite) 14.dp else 21.dp,
                        iconSize = 21.dp
                    )
                }
                Spacer(GlanceModifier.defaultWeight())
                ProminentThreeControls(
                    isPlaying = playerInfo.isPlaying,
                    height = 54.dp,
                    sideWidth = (rightColWidth * 0.25f).coerceIn(52.dp, 68.dp),
                    iconSize = 24.dp
                )
            }
        }
        return
    }
    val textWidth = (size.width - PLAYER_WIDGET_PADDING * 2 - (covers.current?.width ?: 0.dp) - 12.dp - 4.dp - 48.dp)
        .coerceAtLeast(80.dp)
    Column(modifier = GlanceModifier.fillMaxSize()) {
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = GlanceModifier
                    .defaultWeight()
                    .cornerRadius(16.dp)
                    .clickable(
                        onClick = openPlayerAction(context),
                        rippleOverride = R.drawable.widget_header_ripple_16
                    ),
                verticalAlignment = Alignment.CenterVertically
            ) {
                CurrentCover(playerInfo, covers)
                Spacer(GlanceModifier.width(12.dp))
                Column(modifier = GlanceModifier.defaultWeight()) {
                    SongTitle(playerInfo, maxWidthDp = textWidth)
                    SongArtist(playerInfo, maxWidthDp = textWidth)
                }
            }
            Spacer(GlanceModifier.width(4.dp))
            FavoriteButton(
                modifier = GlanceModifier.size(44.dp),
                isFavorite = playerInfo.isFavorite,
                backgroundColor = if (playerInfo.isFavorite) {
                    GlanceTheme.colors.primaryContainer
                } else {
                    GlanceTheme.colors.surfaceVariant
                },
                iconColor = if (playerInfo.isFavorite) {
                    GlanceTheme.colors.onPrimaryContainer
                } else {
                    GlanceTheme.colors.onSurfaceVariant
                },
                cornerRadius = if (playerInfo.isFavorite) 14.dp else 24.dp,
                iconSize = 22.dp
            )
        }
        Spacer(GlanceModifier.defaultWeight())
        ThreeControls(playerInfo.isPlaying, GlanceModifier.fillMaxWidth().height(56.dp))
    }
}

@Composable
private fun QueueLayout(playerInfo: PlayerInfo, covers: WidgetCoverShapes, metrics: QueueMetrics) {
    val context = LocalContext.current
    val size = LocalSize.current
    if (metrics.isSplitHeader) {
        val rightColWidth = (size.width - PLAYER_WIDGET_PADDING * 2 - metrics.cover - 16.dp)
            .coerceAtLeast(140.dp)
        val textWidth = (rightColWidth - 48.dp).coerceAtLeast(80.dp)
        Column(modifier = GlanceModifier.fillMaxSize()) {
            Row(
                modifier = GlanceModifier.fillMaxWidth().height(metrics.cover),
                verticalAlignment = Alignment.CenterVertically
            ) {
                CurrentCover(playerInfo, covers, openPlayerOnClick = true)
                Spacer(GlanceModifier.width(16.dp))
                Column(modifier = GlanceModifier.defaultWeight().fillMaxHeight()) {
                    Row(
                        modifier = GlanceModifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(
                            modifier = GlanceModifier
                                .defaultWeight()
                                .cornerRadius(16.dp)
                                .clickable(
                                    onClick = openPlayerAction(context),
                                    rippleOverride = R.drawable.widget_header_ripple_16
                                )
                        ) {
                            SongTitle(playerInfo, maxWidthDp = textWidth, fontSize = 19, maxLines = 1)
                            Spacer(GlanceModifier.height(2.dp))
                            SongArtist(playerInfo, maxWidthDp = textWidth, fontSize = 14)
                        }
                        Spacer(GlanceModifier.width(8.dp))
                        FavoriteButton(
                            modifier = GlanceModifier.size(40.dp),
                            isFavorite = playerInfo.isFavorite,
                            backgroundColor = if (playerInfo.isFavorite) {
                                GlanceTheme.colors.primaryContainer
                            } else {
                                GlanceTheme.colors.surfaceVariant
                            },
                            iconColor = if (playerInfo.isFavorite) {
                                GlanceTheme.colors.onPrimaryContainer
                            } else {
                                GlanceTheme.colors.onSurfaceVariant
                            },
                            cornerRadius = if (playerInfo.isFavorite) 12.dp else 20.dp,
                            iconSize = 20.dp
                        )
                    }
                    Spacer(GlanceModifier.defaultWeight())
                    ProminentThreeControls(
                        isPlaying = playerInfo.isPlaying,
                        height = metrics.controls,
                        sideWidth = (rightColWidth * 0.25f).coerceIn(48.dp, 64.dp),
                        iconSize = 24.dp
                    )
                }
            }
            Spacer(GlanceModifier.defaultWeight())
            Box(modifier = GlanceModifier.fillMaxWidth().padding(horizontal = 24.dp)) {
                Spacer(
                    GlanceModifier
                        .fillMaxWidth()
                        .height(QUEUE_DIVIDER_HEIGHT)
                        .background(GlanceTheme.colors.surfaceVariant)
                        .cornerRadius(60.dp)
                )
            }
            Spacer(GlanceModifier.height(QUEUE_DIVIDER_GAP))
            covers.queue?.let { QueueCovers(playerInfo, it) }
        }
        return
    }
    val textWidth = (size.width - PLAYER_WIDGET_PADDING * 2 - (covers.current?.width ?: 0.dp) - 16.dp)
        .coerceAtLeast(80.dp)
    Column(modifier = GlanceModifier.fillMaxSize()) {
        Row(
            modifier = GlanceModifier
                .fillMaxWidth()
                .cornerRadius(16.dp)
                .clickable(
                    onClick = openPlayerAction(context),
                    rippleOverride = R.drawable.widget_header_ripple_16
                ),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CurrentCover(playerInfo, covers)
            Spacer(GlanceModifier.width(16.dp))
            Column(modifier = GlanceModifier.defaultWeight()) {
                SongTitle(playerInfo, maxWidthDp = textWidth, fontSize = 20, maxLines = metrics.titleLines)
                SongArtist(playerInfo, maxWidthDp = textWidth, fontSize = 16)
            }
        }
        Spacer(GlanceModifier.height(metrics.controlsGap))
        ThreeControls(
            isPlaying = playerInfo.isPlaying,
            modifier = GlanceModifier.fillMaxWidth().height(metrics.controls),
            gap = 10.dp,
            iconSize = 28.dp
        )
        Spacer(GlanceModifier.defaultWeight())
        Box(modifier = GlanceModifier.fillMaxWidth().padding(horizontal = 30.dp)) {
            Spacer(
                GlanceModifier
                    .fillMaxWidth()
                    .height(QUEUE_DIVIDER_HEIGHT)
                    .background(GlanceTheme.colors.surfaceVariant)
                    .cornerRadius(60.dp)
            )
        }
        Spacer(GlanceModifier.height(QUEUE_DIVIDER_GAP))
        covers.queue?.let { QueueCovers(playerInfo, it) }
    }
}

private const val QUEUE_COVER_COUNT = 4

@Composable
private fun QueueCovers(playerInfo: PlayerInfo, shape: WidgetCoverShape) {
    val songs = playerInfo.queue.take(QUEUE_COVER_COUNT)
    Row(
        modifier = GlanceModifier.fillMaxWidth().height(shape.height),
        verticalAlignment = Alignment.CenterVertically
    ) {
        for (i in 0 until QUEUE_COVER_COUNT) {
            if (i > 0) Spacer(GlanceModifier.width(8.dp))
            Box(modifier = GlanceModifier.defaultWeight(), contentAlignment = Alignment.Center) {
                val song = songs.getOrNull(i)
                if (song != null) {
                    AlbumArtImage(
                        cover = song.albumArtUri?.let(WidgetCover::at),
                        shape = shape,
                        modifier = GlanceModifier.clickable(
                            onClick = actionRunCallback<PlayerControlActionCallback>(
                                actionParametersOf(
                                    PlayerActions.key to PlayerActions.PLAY_FROM_QUEUE,
                                    PlayerActions.mediaIdKey to song.mediaId,
                                    PlayerActions.songCopyKey to songs.take(i).count { it.mediaId == song.mediaId }
                                )
                            ),
                            rippleOverride = rippleWithRadius(shape.cornerRadius)
                        )
                    )
                } else {
                    Box(
                        GlanceModifier
                            .size(shape.width, shape.height)
                            .roundedBackground(GlanceTheme.colors.surfaceVariant, shape.cornerRadius)
                    ) {}
                }
            }
        }
    }
}

@Composable
private fun CurrentCover(
    playerInfo: PlayerInfo,
    covers: WidgetCoverShapes,
    openPlayerOnClick: Boolean = false
) {
    val context = LocalContext.current
    covers.current?.let { shape ->
        val modifier = if (openPlayerOnClick) {
            GlanceModifier.clickable(
                onClick = openPlayerAction(context),
                rippleOverride = rippleWithRadius(shape.cornerRadius)
            )
        } else {
            GlanceModifier
        }
        AlbumArtImage(cover = rememberCover(playerInfo), shape = shape, modifier = modifier)
    }
}

@Composable
private fun SongTitle(playerInfo: PlayerInfo, maxWidthDp: Dp, fontSize: Int = 16, maxLines: Int = 1) {
    val context = LocalContext.current
    WidgetText(
        text = playerInfo.songTitle.ifEmpty { context.getString(R.string.app_name) },
        maxWidthDp = maxWidthDp,
        fontSize = fontSize.sp,
        fontWeight = FontWeight.Bold,
        color = GlanceTheme.colors.onSurface,
        maxLines = maxLines
    )
}

@Composable
private fun SongArtist(playerInfo: PlayerInfo, maxWidthDp: Dp, fontSize: Int = 13, maxLines: Int = 1) {
    val context = LocalContext.current
    WidgetText(
        text = playerInfo.artistName.ifEmpty { context.getString(R.string.widget_tap_to_open) },
        maxWidthDp = maxWidthDp,
        fontSize = fontSize.sp,
        color = GlanceTheme.colors.onSurface,
        maxLines = maxLines
    )
}

private fun RowScope.rowButton() = GlanceModifier.defaultWeight().fillMaxHeight()

@Composable
private fun ProminentThreeControls(
    isPlaying: Boolean,
    height: Dp,
    sideWidth: Dp,
    gap: Dp = 8.dp,
    iconSize: Dp = 24.dp,
) {
    LeftToRightRow(
        modifier = GlanceModifier.fillMaxWidth().height(height),
        gap = gap,
        items = listOf(
            { PreviousControl(GlanceModifier.width(sideWidth).height(height), iconSize = iconSize, cornerRadius = 18.dp) },
            {
                PlayPauseControl(
                    modifier = GlanceModifier.defaultWeight().height(height),
                    isPlaying = isPlaying,
                    iconSize = iconSize + 2.dp,
                    cornerRadius = if (isPlaying) 14.dp else 28.dp
                )
            },
            { NextControl(GlanceModifier.width(sideWidth).height(height), iconSize = iconSize, cornerRadius = 18.dp) }
        )
    )
}

@Composable
private fun ThreeControls(
    isPlaying: Boolean,
    modifier: GlanceModifier,
    gap: Dp = 8.dp,
    iconSize: Dp = 24.dp,
) {
    LeftToRightRow(
        modifier = modifier,
        gap = gap,
        items = listOf(
            { PreviousControl(rowButton(), iconSize = iconSize, cornerRadius = 60.dp) },
            {
                PlayPauseControl(
                    modifier = rowButton(),
                    isPlaying = isPlaying,
                    iconSize = iconSize,
                    cornerRadius = if (isPlaying) 14.dp else 60.dp
                )
            },
            { NextControl(rowButton(), iconSize = iconSize, cornerRadius = 60.dp) }
        )
    )
}

@Composable
private fun PlayPauseControl(modifier: GlanceModifier, isPlaying: Boolean, iconSize: Dp, cornerRadius: Dp) {
    WidgetIconButton(
        modifier = modifier,
        action = playerAction(PlayerActions.PLAY_PAUSE),
        backgroundColor = GlanceTheme.colors.primaryContainer,
        iconColor = GlanceTheme.colors.onPrimaryContainer,
        imageProvider = ImageProvider(if (isPlaying) R.drawable.rounded_pause_24 else R.drawable.rounded_play_arrow_24),
        contentDescription = LocalContext.current.getString(if (isPlaying) R.string.cd_pause else R.string.cd_play),
        iconSize = iconSize,
        cornerRadius = cornerRadius
    )
}

@Composable
private fun NextControl(modifier: GlanceModifier, iconSize: Dp, cornerRadius: Dp) {
    WidgetIconButton(
        modifier = modifier,
        action = playerAction(PlayerActions.NEXT),
        backgroundColor = GlanceTheme.colors.secondaryContainer,
        iconColor = GlanceTheme.colors.onSecondaryContainer,
        imageProvider = ImageProvider(R.drawable.rounded_skip_next_24),
        contentDescription = LocalContext.current.getString(R.string.next_track),
        iconSize = iconSize,
        cornerRadius = cornerRadius
    )
}

@Composable
private fun PreviousControl(modifier: GlanceModifier, iconSize: Dp, cornerRadius: Dp) {
    WidgetIconButton(
        modifier = modifier,
        action = playerAction(PlayerActions.PREVIOUS),
        backgroundColor = GlanceTheme.colors.secondaryContainer,
        iconColor = GlanceTheme.colors.onSecondaryContainer,
        imageProvider = ImageProvider(R.drawable.rounded_skip_previous_24),
        contentDescription = LocalContext.current.getString(R.string.previous_track),
        iconSize = iconSize,
        cornerRadius = cornerRadius
    )
}
