package com.pixel.player.ui.glancewidget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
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
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import com.pixel.player.R
import com.pixel.player.data.model.PlayerInfo

/**
 * Now-playing pill in the style of the Pixel Weather pill: a fully rounded bar with the artwork
 * in a circle where there is room for it, the title, and a round play/pause button. Two picker
 * entries share it, [PillWidget] (2×1) and [PillWidgetWide] (4×1, adds the artist); both follow
 * the real size.
 */
open class PillWidget : GlanceAppWidget() {

    override val sizeMode = SizeMode.Exact
    override val stateDefinition = PlayerInfoStateDefinition

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideContent {
            val playerInfo = currentPlayerInfo()
            WidgetTheme(playerInfo.themeColors) { PillContent(context, playerInfo) }
        }
    }
}

class PillWidgetWide : PillWidget()

class PillWidgetReceiver : PlayerInfoWidgetReceiver(PillWidget())

class PillWidgetWideReceiver : PlayerInfoWidgetReceiver(PillWidgetWide())

@Composable
private fun PillContent(context: Context, playerInfo: PlayerInfo) {
    val size = LocalSize.current
    val colors = GlanceTheme.colors
    val dimensions = resolvePillDimensions(size)
    val pillHeight = dimensions.pillHeight
    val circle = dimensions.circleSize
    val showArtist = size.width >= WIDE_WIDTH && playerInfo.artistName.isNotEmpty()
    val controlsWidth = if (dimensions.showSkipButtons) circle * 3 + 12.dp else circle
    val textWidth = (size.width - PILL_INSET * 2 -
        (if (dimensions.showCover) circle + PILL_COVER_GAP else PILL_COVER_GAP) -
        PILL_TEXT_GAP - controlsWidth).coerceAtLeast(48.dp)

    Box(
        modifier = GlanceModifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        Row(
            modifier = GlanceModifier
                .fillMaxWidth()
                .height(pillHeight)
                .roundedBackground(colors.surface, pillHeight / 2)
                .padding(PILL_INSET),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = GlanceModifier
                    .defaultWeight()
                    .fillMaxHeight()
                    .cornerRadius(pillHeight / 2)
                    .clickable(
                        onClick = openPlayerAction(context),
                        rippleOverride = R.drawable.widget_button_ripple_pill
                    ),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (dimensions.showCover) {
                    AlbumArtImage(cover = rememberCover(playerInfo), shape = dimensions.coverShape)
                }
                Spacer(GlanceModifier.width(PILL_COVER_GAP))
                Column(
                    modifier = GlanceModifier.defaultWeight(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    WidgetText(
                        text = playerInfo.songTitle.ifEmpty { context.getString(R.string.app_name) },
                        maxWidthDp = textWidth,
                        fontSize = when {
                            dimensions.showSkipButtons -> 16.sp
                            showArtist -> 15.sp
                            else -> 14.sp
                        },
                        fontWeight = FontWeight.Bold,
                        color = colors.onSurface,
                        maxLines = 1
                    )
                    if (showArtist) {
                        WidgetText(
                            text = playerInfo.artistName,
                            maxWidthDp = textWidth,
                            fontSize = if (dimensions.showSkipButtons) 13.sp else 12.sp,
                            color = colors.onSurfaceVariant,
                            maxLines = 1
                        )
                    }
                }
            }
            Spacer(GlanceModifier.width(PILL_TEXT_GAP))
            if (dimensions.showSkipButtons) {
                LeftToRightRow(
                    modifier = GlanceModifier,
                    gap = 6.dp,
                    items = listOf(
                        {
                            PreviousButton(
                                modifier = GlanceModifier.size(circle),
                                backgroundColor = colors.secondaryContainer,
                                iconColor = colors.onSecondaryContainer,
                                cornerRadius = circle / 2,
                                iconSize = 22.dp
                            )
                        },
                        {
                            PlayPauseButton(
                                modifier = GlanceModifier.size(circle),
                                isPlaying = playerInfo.isPlaying,
                                backgroundColor = colors.primary,
                                iconColor = colors.onPrimary,
                                cornerRadius = if (playerInfo.isPlaying) 14.dp else circle / 2,
                                iconSize = 24.dp
                            )
                        },
                        {
                            NextButton(
                                modifier = GlanceModifier.size(circle),
                                backgroundColor = colors.secondaryContainer,
                                iconColor = colors.onSecondaryContainer,
                                cornerRadius = circle / 2,
                                iconSize = 22.dp
                            )
                        }
                    )
                )
            } else {
                PlayPauseButton(
                    modifier = GlanceModifier.size(circle),
                    isPlaying = playerInfo.isPlaying,
                    backgroundColor = colors.primary,
                    iconColor = colors.onPrimary,
                    cornerRadius = if (playerInfo.isPlaying) 14.dp else circle / 2
                )
            }
        }
    }
}

private val WIDE_WIDTH = 240.dp
