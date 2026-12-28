package com.pixel.player.ui.glancewidget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Dp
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
                        Spacer(GlanceModifier.width(if (metrics.isTabletLarge) 16.dp else 10.dp))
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
                    metrics.isTabletLarge -> 19.sp
                    metrics.titleLines > 1 -> 16.sp
                    else -> 14.sp
                },
                fontWeight = FontWeight.Bold,
                color = colors.onSurface,
                maxLines = metrics.titleLines
            )
            if (metrics.showArtist) {
                if (metrics.isTabletLarge) Spacer(GlanceModifier.height(4.dp))
                WidgetText(
                    text = playerInfo.artistName.ifEmpty { context.getString(R.string.widget_tap_to_open) },
                    maxWidthDp = maxWidthDp,
                    fontSize = when {
                        metrics.isTabletLarge -> 15.sp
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
    private fun Controls(
        playerInfo: PlayerInfo,
        colors: WidgetColors,
        metrics: ControlMetrics,
        modifier: GlanceModifier,
        buttonModifier: RowScope.() -> GlanceModifier,
    ) {
        val navCornerRadius = 16.dp
        val iconSize = if (metrics.isTabletLarge) 24.dp else 20.dp
        val playIconSize = if (metrics.isTabletLarge) 26.dp else 22.dp
        val isPlaying = playerInfo.isPlaying
        val isShuffleEnabled = playerInfo.isShuffleEnabled
        val isRepeating = playerInfo.repeatMode != Player.REPEAT_MODE_OFF

        LeftToRightRow(
            modifier = modifier,
            gap = if (metrics.isTabletLarge) 10.dp else 6.dp,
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
