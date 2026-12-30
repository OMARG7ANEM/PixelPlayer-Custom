package com.pixel.player.ui.glancewidget

import android.content.Context
import androidx.compose.runtime.Composable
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
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import com.pixel.player.R
import com.pixel.player.data.model.PlayerInfo

class BarWidget4x1 : GlanceAppWidget() {

    override val sizeMode = SizeMode.Exact
    override val stateDefinition = PlayerInfoStateDefinition

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideContent {
            val playerInfo = currentPlayerInfo()
            WidgetTheme(playerInfo.themeColors) {
                BarWidget4x1Content(playerInfo = playerInfo, context = context)
            }
        }
    }

    @Composable
    private fun BarWidget4x1Content(
        playerInfo: PlayerInfo,
        context: Context
    ) {
        val title = playerInfo.songTitle.ifEmpty { "PixelPlayer" }
        val artist = playerInfo.artistName.ifEmpty { context.getString(R.string.widget_tap_to_open) }
        val isPlaying = playerInfo.isPlaying
        val size = LocalSize.current
        val metrics = barMetrics(size)
        val colors = playerInfo.getWidgetColors()
        val spacious = metrics.cover >= 58.dp
        val controlButtonCornerRadius = if (spacious) 18.dp else 16.dp
        val buttonGap = if (spacious) 8.dp else BarMetrics.BUTTON_GAP
        val textGap = if (spacious) 12.dp else BarMetrics.TEXT_GAP
        val playButtonWidth = if (spacious) (metrics.buttonSize * 1.18f) else metrics.buttonSize
        val sideButtons = (if (metrics.showPrevious) 2 else 1) + (if (metrics.showFavorite) 1 else 0)
        val totalButtonCount = sideButtons + 1
        val controlsTotalWidth = metrics.buttonSize * sideButtons + playButtonWidth +
            buttonGap * (totalButtonCount - 1)
        val textWidth = (size.width - BarMetrics.PADDING * 2 - metrics.cover - textGap * 2 - controlsTotalWidth)
            .coerceAtLeast(48.dp)

        Box(
            modifier = GlanceModifier
                .fillMaxSize()
                .roundedBackground(colors.surface, 28.dp)
                .padding(horizontal = BarMetrics.PADDING, vertical = metrics.verticalPadding)
        ) {
            Row(
                modifier = GlanceModifier.fillMaxSize(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalAlignment = Alignment.Horizontal.Start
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
                    AlbumArtImage(cover = rememberCover(playerInfo), shape = metrics.coverShape)

                    Spacer(GlanceModifier.width(textGap))

                    Column(
                        modifier = GlanceModifier
                            .defaultWeight()
                            .fillMaxHeight(),
                        verticalAlignment = Alignment.Vertical.CenterVertically
                    ) {
                        WidgetText(
                            text = title,
                            maxWidthDp = textWidth,
                            fontSize = if (spacious) 16.sp else 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = colors.onSurface,
                            maxLines = 1
                        )
                        Spacer(GlanceModifier.height(if (spacious) 3.dp else 2.dp))
                        WidgetText(
                            text = artist,
                            maxWidthDp = textWidth,
                            fontSize = if (spacious) 13.sp else 12.sp,
                            color = colors.artist,
                            maxLines = 1
                        )
                    }
                }

                Spacer(GlanceModifier.width(textGap))

                val iconSize = if (spacious) 22.dp else 20.dp
                val playIconSize = if (spacious) 25.dp else 22.dp
                LeftToRightRow(
                    modifier = GlanceModifier,
                    gap = buttonGap,
                    items = buildList {
                        if (metrics.showFavorite) {
                            add {
                                FavoriteButton(
                                    modifier = GlanceModifier.size(metrics.buttonSize),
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
                                    cornerRadius = if (playerInfo.isFavorite) 14.dp else 24.dp,
                                    iconSize = iconSize
                                )
                            }
                        }
                        if (metrics.showPrevious) {
                            add {
                                PreviousButton(
                                    modifier = GlanceModifier.size(metrics.buttonSize),
                                    backgroundColor = colors.prevNextBackground,
                                    iconColor = colors.prevNextIcon,
                                    cornerRadius = controlButtonCornerRadius,
                                    iconSize = iconSize
                                )
                            }
                        }
                        add {
                            PlayPauseButton(
                                modifier = GlanceModifier.size(width = playButtonWidth, height = metrics.buttonSize),
                                isPlaying = isPlaying,
                                backgroundColor = colors.playPauseBackground,
                                iconColor = colors.playPauseIcon,
                                cornerRadius = if (isPlaying) 14.dp else 28.dp,
                                iconSize = playIconSize
                            )
                        }
                        add {
                            NextButton(
                                modifier = GlanceModifier.size(metrics.buttonSize),
                                backgroundColor = colors.prevNextBackground,
                                iconColor = colors.prevNextIcon,
                                cornerRadius = controlButtonCornerRadius,
                                iconSize = iconSize
                            )
                        }
                    }
                )
            }
        }
    }
}
