package com.pixel.player.ui.glancewidget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.unit.Dp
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
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import com.pixel.player.R
import com.pixel.player.data.model.PlayerInfo
import com.pixel.player.utils.titleLabel
import kotlinx.coroutines.flow.first

/**
 * Lyrics widget: the line playing now in large type, the next one under it, with the song's
 * artwork and a play/pause button. Lines come from [LyricsWidgetLineStore], written by
 * [LyricsWidgetUpdater]; everything else from the shared [PlayerInfo].
 */
class LyricsWidget : GlanceAppWidget() {

    override val sizeMode = SizeMode.Exact
    override val stateDefinition = PlayerInfoStateDefinition

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val lineStore = LyricsWidgetLineStore.of(context)
        val initialLines = lineStore.data.first()
        provideContent {
            val playerInfo = currentPlayerInfo()
            val lines by lineStore.data.collectAsState(initialLines)
            WidgetTheme(playerInfo.themeColors) { LyricsWidgetContent(context, playerInfo, lines) }
        }
    }
}

class LyricsWidgetReceiver : PlayerInfoWidgetReceiver(LyricsWidget()) {

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        LyricsWidgetUpdater.requestRefresh()
    }

    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        LyricsWidgetUpdater.requestRefresh()
    }
}

@Composable
private fun LyricsWidgetContent(context: Context, playerInfo: PlayerInfo, lines: LyricsWidgetLines) {
    val size = LocalSize.current
    val colors = GlanceTheme.colors
    val isIdle = playerInfo.songTitle.isEmpty()
    // The player state names untitled songs in the user's language; the lines keep the raw title.
    val linesMatchSong = context.resources.titleLabel(lines.songTitle) == playerInfo.songTitle
    val roomy = size.height >= ROOMY_HEIGHT
    val openPlayer = openPlayerAction(context)

    val (current, next) = when {
        isIdle -> context.getString(R.string.widget_lyrics_idle) to ""
        // Lyrics only load with playback, so while nothing plays there is nothing to wait for.
        !linesMatchSong && !playerInfo.isPlaying -> context.getString(R.string.widget_lyrics_idle) to ""
        !linesMatchSong -> "" to ""
        !lines.hasLyrics -> context.getString(R.string.widget_lyrics_none) to ""
        else -> lines.current.ifEmpty { INSTRUMENTAL_MARK } to lines.next
    }

    val surface = GlanceModifier
        .fillMaxSize()
        .roundedBackground(colors.surface, 28.dp)
        .padding(16.dp)

    if (isLyricsWidgetLow(size)) {
        val showCover = showsLyricsCover(size)
        val lowTextWidth = (size.width - 32.dp -
            (if (showCover) LYRICS_COVER_SHAPE.width + 12.dp else 0.dp) - 8.dp - 40.dp)
            .coerceAtLeast(64.dp)
        Row(modifier = surface, verticalAlignment = Alignment.CenterVertically) {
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
                if (showCover) {
                    AlbumArtImage(cover = rememberCover(playerInfo), shape = LYRICS_COVER_SHAPE)
                    Spacer(GlanceModifier.width(12.dp))
                }
                LyricLines(
                    current = current,
                    next = next,
                    maxWidthDp = lowTextWidth,
                    modifier = GlanceModifier.defaultWeight(),
                    gap = 2.dp,
                    currentLines = if (size.height < 100.dp) 1 else 2
                )
            }
            Spacer(GlanceModifier.width(8.dp))
            LyricsPlayButton(playerInfo.isPlaying)
        }
        return
    }

    val headerTextWidth = (size.width - 32.dp - LYRICS_COVER_SHAPE.width - 10.dp - 8.dp - 40.dp)
        .coerceAtLeast(64.dp)
    val bodyTextWidth = (size.width - 32.dp).coerceAtLeast(80.dp)

    Column(modifier = surface) {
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
                AlbumArtImage(cover = rememberCover(playerInfo), shape = LYRICS_COVER_SHAPE)
                Spacer(GlanceModifier.width(10.dp))
                Column(modifier = GlanceModifier.defaultWeight()) {
                    WidgetText(
                        text = playerInfo.songTitle.ifEmpty { context.getString(R.string.app_name) },
                        maxWidthDp = headerTextWidth,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = colors.onSurface,
                        maxLines = 1
                    )
                    if (playerInfo.artistName.isNotEmpty()) {
                        WidgetText(
                            text = playerInfo.artistName,
                            maxWidthDp = headerTextWidth,
                            fontSize = 12.sp,
                            color = colors.onSurfaceVariant,
                            maxLines = 1
                        )
                    }
                }
            }
            if (!roomy) {
                Spacer(GlanceModifier.width(8.dp))
                LyricsPlayButton(playerInfo.isPlaying)
            }
        }

        Spacer(GlanceModifier.height(if (roomy) 12.dp else 8.dp))

        LyricLines(
            current = current,
            next = next,
            maxWidthDp = bodyTextWidth,
            modifier = GlanceModifier
                .fillMaxWidth()
                .defaultWeight()
                .cornerRadius(16.dp)
                .clickable(
                    onClick = openPlayer,
                    rippleOverride = R.drawable.widget_header_ripple_16
                ),
            currentSize = if (roomy) 21 else 18,
            currentLines = if (roomy) 3 else 2,
            nextSize = if (roomy) 15 else 14,
            nextLines = if (roomy) 2 else 1
        )

        if (roomy) {
            Spacer(GlanceModifier.height(10.dp))
            LeftToRightRow(
                modifier = GlanceModifier.fillMaxWidth().height(46.dp),
                gap = 8.dp,
                items = listOf(
                    {
                        PreviousButton(
                            modifier = GlanceModifier.defaultWeight().height(46.dp),
                            backgroundColor = colors.secondaryContainer,
                            iconColor = colors.onSecondaryContainer,
                            cornerRadius = 16.dp
                        )
                    },
                    {
                        PlayPauseButton(
                            modifier = GlanceModifier.defaultWeight().height(46.dp),
                            isPlaying = playerInfo.isPlaying,
                            backgroundColor = colors.primary,
                            iconColor = colors.onPrimary,
                            cornerRadius = if (playerInfo.isPlaying) 14.dp else 24.dp
                        )
                    },
                    {
                        NextButton(
                            modifier = GlanceModifier.defaultWeight().height(46.dp),
                            backgroundColor = colors.secondaryContainer,
                            iconColor = colors.onSecondaryContainer,
                            cornerRadius = 16.dp
                        )
                    }
                )
            )
        }
    }
}

@Composable
private fun LyricLines(
    current: String,
    next: String,
    maxWidthDp: Dp,
    modifier: GlanceModifier,
    gap: Dp = 6.dp,
    currentSize: Int = 18,
    currentLines: Int = 2,
    nextSize: Int = 14,
    nextLines: Int = 1,
) {
    val colors = GlanceTheme.colors
    Column(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        WidgetText(
            text = current,
            maxWidthDp = maxWidthDp,
            fontSize = currentSize.sp,
            fontWeight = FontWeight.Bold,
            color = colors.onSurface,
            maxLines = currentLines
        )
        if (next.isNotEmpty()) {
            Spacer(GlanceModifier.height(gap))
            WidgetText(
                text = next,
                maxWidthDp = maxWidthDp,
                fontSize = nextSize.sp,
                fontWeight = FontWeight.Medium,
                color = colors.onSurfaceVariant,
                maxLines = nextLines
            )
        }
    }
}

@Composable
private fun LyricsPlayButton(isPlaying: Boolean) {
    PlayPauseButton(
        modifier = GlanceModifier.size(40.dp),
        isPlaying = isPlaying,
        backgroundColor = GlanceTheme.colors.primary,
        iconColor = GlanceTheme.colors.onPrimary,
        cornerRadius = if (isPlaying) 12.dp else 20.dp
    )
}

private const val INSTRUMENTAL_MARK = "♪"
private val ROOMY_HEIGHT = 200.dp
