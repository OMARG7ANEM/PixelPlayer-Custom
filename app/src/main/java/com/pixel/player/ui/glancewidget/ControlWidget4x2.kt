package com.pixel.player.ui.glancewidget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.coerceIn
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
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
import androidx.media3.common.Player
import com.pixel.player.R
import com.pixel.player.data.model.PlayerInfo

class ControlWidget4x2 : GlanceAppWidget() {

    override val sizeMode = SizeMode.Exact
    override val stateDefinition = PlayerInfoStateDefinition

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideContent {
            val playerInfo = currentPlayerInfo()
            WidgetTheme(playerInfo.themeColors) {
                ControlWidget4x2Content(playerInfo = playerInfo, context = context)
            }
        }
    }

    @Composable
    private fun ControlWidget4x2Content(
        playerInfo: PlayerInfo,
        context: Context
    ) {
        val size = LocalSize.current
        val metrics = controlMetrics(size)
        val colors = playerInfo.getWidgetColors()
        val openPlayer = openPlayerAction(context)

        // Outer card is intentionally NOT clickable so tapping any playback button flashes
        // only that rounded button, never the entire card.
        Box(
            modifier = GlanceModifier
                .fillMaxSize()
                .roundedBackground(colors.surface, 28.dp)
                .padding(metrics.padding)
        ) {
            if (metrics.isSingleRow) {
                val textWidth = (size.width - metrics.padding * 2 - metrics.cover - 16.dp - (44.dp * 5 + 6.dp * 4))
                    .coerceAtLeast(64.dp)
                Row(modifier = GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                    Row(
                        modifier = GlanceModifier
                            .defaultWeight()
                            .cornerRadius(16.dp)
                            .clickable(
                                onClick = openPlayer,
                                rippleOverride = R.drawable.widget_header_ripple_16
                            ),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AlbumArtImage(cover = rememberCover(playerInfo), shape = metrics.coverShape)
                        Spacer(GlanceModifier.width(8.dp))
                        SongText(playerInfo, colors, metrics, textWidth, context, GlanceModifier.defaultWeight())
                    }
                    Spacer(GlanceModifier.width(8.dp))
                    Controls(playerInfo, colors, metrics, GlanceModifier) {
                        GlanceModifier.size(width = 44.dp, height = metrics.buttonHeight)
                    }
                }
            } else if (metrics.isSplitLayout) {
                val splitGap = if (metrics.isTabletLarge) CONTROL_SPLIT_GAP else 14.dp
                val rightColWidth = (size.width - metrics.padding * 2 - metrics.cover - splitGap)
                    .coerceAtLeast(140.dp)
                Row(
                    modifier = GlanceModifier.fillMaxSize(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AlbumArtImage(
                        cover = rememberCover(playerInfo),
                        shape = metrics.coverShape,
                        modifier = GlanceModifier.clickable(
                            onClick = openPlayer,
                            rippleOverride = rippleWithRadius(metrics.coverShape.cornerRadius)
                        )
                    )
                    Spacer(GlanceModifier.width(splitGap))
                    val rightColModifier = if (metrics.cover >= 176.dp || !metrics.isTwoRowSplit) {
                        GlanceModifier.defaultWeight().height(metrics.cover)
                    } else {
                        GlanceModifier.defaultWeight().fillMaxHeight()
                    }
                    Column(
                        modifier = rightColModifier
                    ) {
                        if (metrics.isTwoRowSplit) {
                            Row(
                                modifier = GlanceModifier
                                    .fillMaxWidth()
                                    .cornerRadius(16.dp)
                                    .clickable(
                                        onClick = openPlayer,
                                        rippleOverride = R.drawable.widget_header_ripple_16
                                    ),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                SongText(
                                    playerInfo = playerInfo,
                                    colors = colors,
                                    metrics = metrics,
                                    maxWidthDp = rightColWidth,
                                    context = context,
                                    modifier = GlanceModifier.fillMaxWidth()
                                )
                            }

                            Spacer(GlanceModifier.defaultWeight())

                            SplitTwoRowControls(
                                playerInfo = playerInfo,
                                colors = colors,
                                metrics = metrics,
                                rightColWidth = rightColWidth
                            )
                        } else {
                            val showTopFavorite = rightColWidth >= 256.dp
                            val textWidth = (rightColWidth - if (showTopFavorite) 46.dp else 0.dp)
                                .coerceAtLeast(96.dp)
                            Row(
                                modifier = GlanceModifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    modifier = GlanceModifier
                                        .defaultWeight()
                                        .cornerRadius(16.dp)
                                        .clickable(
                                            onClick = openPlayer,
                                            rippleOverride = R.drawable.widget_header_ripple_16
                                        ),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    SongText(
                                        playerInfo = playerInfo,
                                        colors = colors,
                                        metrics = metrics,
                                        maxWidthDp = textWidth,
                                        context = context,
                                        modifier = GlanceModifier.fillMaxWidth()
                                    )
                                }
                                if (showTopFavorite) {
                                    Spacer(GlanceModifier.width(8.dp))
                                    FavoriteButton(
                                        modifier = GlanceModifier.size(38.dp),
                                        isFavorite = playerInfo.isFavorite,
                                        backgroundColor = if (playerInfo.isFavorite) {
                                            colors.playPauseBackground
                                        } else {
                                            colors.prevNextBackground
                                        },
                                        iconColor = if (playerInfo.isFavorite) {
                                            colors.playPauseIcon
                                        } else {
                                            colors.prevNextIcon
                                        },
                                        cornerRadius = if (playerInfo.isFavorite) 12.dp else 19.dp,
                                        iconSize = 19.dp
                                    )
                                }
                            }

                            Spacer(GlanceModifier.defaultWeight())

                            Controls(
                                playerInfo = playerInfo,
                                colors = colors,
                                metrics = metrics,
                                modifier = GlanceModifier.fillMaxWidth(),
                                gapOverride = 6.dp
                            ) {
                                GlanceModifier.defaultWeight().height(metrics.buttonHeight)
                            }
                        }
                    }
                }
            } else {
                val textWidth = (size.width - metrics.padding * 2 - metrics.cover - 10.dp)
                    .coerceAtLeast(80.dp)
                Column(
                    modifier = GlanceModifier.fillMaxSize(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Row(
                        modifier = GlanceModifier
                            .fillMaxWidth()
                            .cornerRadius(16.dp)
                            .clickable(
                                onClick = openPlayer,
                                rippleOverride = R.drawable.widget_header_ripple_16
                            ),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AlbumArtImage(cover = rememberCover(playerInfo), shape = metrics.coverShape)
                        Spacer(GlanceModifier.width(10.dp))
                        SongText(playerInfo, colors, metrics, textWidth, context, GlanceModifier.defaultWeight())
                    }

                    Spacer(GlanceModifier.defaultWeight())

                    Controls(playerInfo, colors, metrics, GlanceModifier.fillMaxWidth()) {
                        GlanceModifier.defaultWeight().height(metrics.buttonHeight)
                    }
                }
            }
        }
    }

    @Composable
    private fun SongText(
        playerInfo: PlayerInfo,
        colors: WidgetColors,
        metrics: ControlMetrics,
        maxWidthDp: Dp,
        context: Context,
        modifier: GlanceModifier,
    ) {
        Column(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
            WidgetText(
                text = playerInfo.songTitle.ifEmpty { "PixelPlayer" },
                maxWidthDp = maxWidthDp,
                fontSize = when {
                    metrics.isTabletLarge -> 20.sp
                    metrics.isSplitLayout -> 18.sp
                    metrics.titleLines > 1 -> 16.sp
                    else -> 14.sp
                },
                fontWeight = FontWeight.Bold,
                color = colors.onSurface,
                maxLines = metrics.titleLines
            )
            if (metrics.showArtist) {
                if (metrics.isSplitLayout) Spacer(GlanceModifier.height(4.dp))
                WidgetText(
                    text = playerInfo.artistName.ifEmpty { context.getString(R.string.widget_tap_to_open) },
                    maxWidthDp = maxWidthDp,
                    fontSize = when {
                        metrics.isTabletLarge -> 15.sp
                        metrics.isSplitLayout -> 14.sp
                        metrics.titleLines > 1 -> 14.sp
                        else -> 12.sp
                    },
                    color = colors.artist,
                    maxLines = 1
                )
            }
        }
    }

    @Composable
    private fun SplitTwoRowControls(
        playerInfo: PlayerInfo,
        colors: WidgetColors,
        metrics: ControlMetrics,
        rightColWidth: Dp,
    ) {
        val isPlaying = playerInfo.isPlaying
        val isShuffleEnabled = playerInfo.isShuffleEnabled
        val isRepeating = playerInfo.repeatMode != Player.REPEAT_MODE_OFF
        val primaryHeight = metrics.buttonHeight
        val secondaryHeight = if (metrics.isTabletLarge) 42.dp else 38.dp
        val sideButtonWidth = (rightColWidth * 0.24f).coerceIn(50.dp, 70.dp)
        val primaryGap = if (metrics.isTabletLarge) 10.dp else 8.dp
        val secondaryGap = if (metrics.isTabletLarge) 10.dp else 8.dp

        Column(modifier = GlanceModifier.fillMaxWidth()) {
            // Row 1: Primary transport with an expressive prominent Play/Pause pill.
            LeftToRightRow(
                modifier = GlanceModifier.fillMaxWidth().height(primaryHeight),
                gap = primaryGap,
                items = listOf(
                    {
                        PreviousButton(
                            modifier = GlanceModifier.width(sideButtonWidth).height(primaryHeight),
                            backgroundColor = colors.prevNextBackground,
                            iconColor = colors.prevNextIcon,
                            cornerRadius = 18.dp,
                            iconSize = if (metrics.isTabletLarge) 24.dp else 22.dp
                        )
                    },
                    {
                        PlayPauseButton(
                            modifier = GlanceModifier.defaultWeight().height(primaryHeight),
                            isPlaying = isPlaying,
                            backgroundColor = colors.playPauseBackground,
                            iconColor = colors.playPauseIcon,
                            cornerRadius = if (isPlaying) 16.dp else 28.dp,
                            iconSize = if (metrics.isTabletLarge) 28.dp else 24.dp
                        )
                    },
                    {
                        NextButton(
                            modifier = GlanceModifier.width(sideButtonWidth).height(primaryHeight),
                            backgroundColor = colors.prevNextBackground,
                            iconColor = colors.prevNextIcon,
                            cornerRadius = 18.dp,
                            iconSize = if (metrics.isTabletLarge) 24.dp else 22.dp
                        )
                    }
                )
            )

            Spacer(GlanceModifier.height(if (metrics.isTabletLarge) 10.dp else 8.dp))

            // Row 2: Tonal utility chips (Shuffle, Repeat, Favorite) aligned flush with the cover bottom.
            LeftToRightRow(
                modifier = GlanceModifier.fillMaxWidth().height(secondaryHeight),
                gap = secondaryGap,
                items = listOf(
                    {
                        ShuffleButton(
                            modifier = GlanceModifier.defaultWeight().height(secondaryHeight),
                            backgroundColor = if (isShuffleEnabled) colors.onSurface else colors.prevNextBackground,
                            iconColor = if (isShuffleEnabled) colors.surface else colors.prevNextIcon,
                            cornerRadius = if (isShuffleEnabled) 13.dp else 22.dp,
                            iconSize = 20.dp
                        )
                    },
                    {
                        RepeatButton(
                            modifier = GlanceModifier.defaultWeight().height(secondaryHeight),
                            backgroundColor = if (isRepeating) colors.onSurface else colors.prevNextBackground,
                            iconRes = if (playerInfo.repeatMode == Player.REPEAT_MODE_ONE) {
                                R.drawable.rounded_repeat_one_24
                            } else {
                                R.drawable.rounded_repeat_24
                            },
                            iconColor = if (isRepeating) colors.surface else colors.prevNextIcon,
                            cornerRadius = if (isRepeating) 13.dp else 22.dp,
                            iconSize = 20.dp
                        )
                    },
                    {
                        FavoriteButton(
                            modifier = GlanceModifier.defaultWeight().height(secondaryHeight),
                            isFavorite = playerInfo.isFavorite,
                            backgroundColor = if (playerInfo.isFavorite) {
                                colors.playPauseBackground
                            } else {
                                colors.prevNextBackground
                            },
                            iconColor = if (playerInfo.isFavorite) {
                                colors.playPauseIcon
                            } else {
                                colors.prevNextIcon
                            },
                            cornerRadius = if (playerInfo.isFavorite) 13.dp else 22.dp,
                            iconSize = 20.dp
                        )
                    }
                )
            )
        }
    }

    @Composable
    private fun Controls(
        playerInfo: PlayerInfo,
        colors: WidgetColors,
        metrics: ControlMetrics,
        modifier: GlanceModifier,
        gapOverride: Dp? = null,
        buttonModifier: RowScope.() -> GlanceModifier,
    ) {
        val navCornerRadius = 16.dp
        val iconSize = if (metrics.isTabletLarge) 22.dp else 20.dp
        val playIconSize = if (metrics.isTabletLarge) 24.dp else 22.dp
        val isPlaying = playerInfo.isPlaying
        val isShuffleEnabled = playerInfo.isShuffleEnabled
        val isRepeating = playerInfo.repeatMode != Player.REPEAT_MODE_OFF

        LeftToRightRow(
            modifier = modifier,
            gap = gapOverride ?: if (metrics.isTabletLarge) 10.dp else 6.dp,
            items = listOf(
                {
                    ShuffleButton(
                        modifier = buttonModifier(),
                        backgroundColor = if (isShuffleEnabled) colors.onSurface else colors.prevNextBackground,
                        iconColor = if (isShuffleEnabled) colors.surface else colors.prevNextIcon,
                        cornerRadius = if (isShuffleEnabled) 14.dp else 24.dp,
                        iconSize = iconSize
                    )
                },
                {
                    PreviousButton(
                        modifier = buttonModifier(),
                        backgroundColor = colors.prevNextBackground,
                        iconColor = colors.prevNextIcon,
                        cornerRadius = navCornerRadius,
                        iconSize = iconSize
                    )
                },
                {
                    PlayPauseButton(
                        modifier = buttonModifier(),
                        isPlaying = isPlaying,
                        backgroundColor = colors.playPauseBackground,
                        iconColor = colors.playPauseIcon,
                        cornerRadius = if (isPlaying) 14.dp else 24.dp,
                        iconSize = playIconSize
                    )
                },
                {
                    NextButton(
                        modifier = buttonModifier(),
                        backgroundColor = colors.prevNextBackground,
                        iconColor = colors.prevNextIcon,
                        cornerRadius = navCornerRadius,
                        iconSize = iconSize
                    )
                },
                {
                    RepeatButton(
                        modifier = buttonModifier(),
                        backgroundColor = if (isRepeating) colors.onSurface else colors.prevNextBackground,
                        iconRes = if (playerInfo.repeatMode == Player.REPEAT_MODE_ONE) {
                            R.drawable.rounded_repeat_one_24
                        } else {
                            R.drawable.rounded_repeat_24
                        },
                        iconColor = if (isRepeating) colors.surface else colors.prevNextIcon,
                        cornerRadius = if (isRepeating) 14.dp else 24.dp,
                        iconSize = iconSize
                    )
                }
            )
        )
    }
}
