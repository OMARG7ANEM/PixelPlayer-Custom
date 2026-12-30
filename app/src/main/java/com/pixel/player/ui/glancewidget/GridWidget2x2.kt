package com.pixel.player.ui.glancewidget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.coerceIn
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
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
import com.pixel.player.R
import com.pixel.player.data.model.PlayerInfo

class GridWidget2x2 : GlanceAppWidget() {

    override val sizeMode = SizeMode.Exact
    override val stateDefinition = PlayerInfoStateDefinition

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideContent {
            val playerInfo = currentPlayerInfo()
            WidgetTheme(playerInfo.themeColors) {
                GridWidget2x2Content(playerInfo = playerInfo, context = context)
            }
        }
    }

    @Composable
    private fun GridWidget2x2Content(
        playerInfo: PlayerInfo,
        context: Context
    ) {
        val isPlaying = playerInfo.isPlaying
        val colors = playerInfo.getWidgetColors()

        val size = LocalSize.current
        val minSide = min(size.width, size.height)
        val coverShape = gridCoverShape(size)
        val dynamicIconSize = (minSide * 0.14f).coerceIn(18.dp, 34.dp)
        val dynamicPlayIconSize = (minSide * 0.16f).coerceIn(22.dp, 40.dp)

        if (isGridWideLayout(size)) {
            val padding = if (size.height >= 180.dp) 18.dp else 14.dp
            val gap = if (size.height >= 180.dp) 10.dp else 8.dp
            val corner = if (size.height >= 180.dp) 20.dp else 16.dp
            Box(
                modifier = GlanceModifier
                    .fillMaxSize()
                    .roundedBackground(colors.surface, 28.dp)
                    .padding(padding)
            ) {
                Row(
                    modifier = GlanceModifier.fillMaxSize(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AlbumArtImage(
                        cover = rememberCover(playerInfo),
                        shape = coverShape,
                        modifier = GlanceModifier.clickable(
                            onClick = openPlayerAction(context),
                            rippleOverride = rippleWithRadius(coverShape.cornerRadius)
                        )
                    )
                    Spacer(GlanceModifier.width(gap + 4.dp))
                    Column(modifier = GlanceModifier.defaultWeight().fillMaxHeight()) {
                        PlayPauseButton(
                            modifier = GlanceModifier
                                .defaultWeight()
                                .fillMaxWidth(),
                            isPlaying = isPlaying,
                            backgroundColor = colors.playPauseBackground,
                            iconColor = colors.playPauseIcon,
                            cornerRadius = if (isPlaying) 16.dp else 28.dp,
                            iconSize = dynamicPlayIconSize
                        )
                        Spacer(GlanceModifier.height(gap))
                        LeftToRightRow(
                            modifier = GlanceModifier
                                .defaultWeight()
                                .fillMaxWidth(),
                            gap = gap,
                            items = listOf(
                                {
                                    PreviousButton(
                                        modifier = GlanceModifier
                                            .defaultWeight()
                                            .fillMaxHeight(),
                                        backgroundColor = colors.prevNextBackground,
                                        iconColor = colors.prevNextIcon,
                                        cornerRadius = corner,
                                        iconSize = dynamicIconSize
                                    )
                                },
                                {
                                    NextButton(
                                        modifier = GlanceModifier
                                            .defaultWeight()
                                            .fillMaxHeight(),
                                        backgroundColor = colors.prevNextBackground,
                                        iconColor = colors.prevNextIcon,
                                        cornerRadius = corner,
                                        iconSize = dynamicIconSize
                                    )
                                }
                            )
                        )
                    }
                }
            }
            return
        }

        val squareGap = if (minSide >= 200.dp) 10.dp else GRID_GAP
        val itemCornerRadius = if (minSide >= 200.dp) 20.dp else 16.dp

        Box(
            modifier = GlanceModifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = GlanceModifier
                    .size(minSide)
                    .roundedBackground(colors.surface, 28.dp)
                    .padding(16.dp)
            ) {
                Column(
                    modifier = GlanceModifier.fillMaxSize()
                ) {
                    Row(
                        modifier = GlanceModifier
                            .defaultWeight()
                            .fillMaxWidth()
                    ) {
                        AlbumArtImage(
                            cover = rememberCover(playerInfo),
                            shape = coverShape,
                            modifier = GlanceModifier.clickable(
                                onClick = openPlayerAction(context),
                                rippleOverride = rippleWithRadius(coverShape.cornerRadius)
                            )
                        )

                        Spacer(GlanceModifier.width(squareGap))

                        PlayPauseButton(
                            modifier = GlanceModifier
                                .defaultWeight()
                                .fillMaxHeight(),
                            isPlaying = isPlaying,
                            backgroundColor = colors.playPauseBackground,
                            iconColor = colors.playPauseIcon,
                            cornerRadius = if (isPlaying) 14.dp else 28.dp,
                            iconSize = dynamicPlayIconSize
                        )
                    }

                    Spacer(GlanceModifier.height(squareGap))

                    LeftToRightRow(
                        modifier = GlanceModifier
                            .defaultWeight()
                            .fillMaxWidth(),
                        gap = squareGap,
                        items = listOf(
                            {
                                PreviousButton(
                                    modifier = GlanceModifier
                                        .defaultWeight()
                                        .fillMaxHeight(),
                                    backgroundColor = colors.prevNextBackground,
                                    iconColor = colors.prevNextIcon,
                                    cornerRadius = itemCornerRadius,
                                    iconSize = dynamicIconSize
                                )
                            },
                            {
                                NextButton(
                                    modifier = GlanceModifier
                                        .defaultWeight()
                                        .fillMaxHeight(),
                                    backgroundColor = colors.prevNextBackground,
                                    iconColor = colors.prevNextIcon,
                                    cornerRadius = itemCornerRadius,
                                    iconSize = dynamicIconSize
                                )
                            }
                        )
                    )
                }
            }
        }
    }
}
