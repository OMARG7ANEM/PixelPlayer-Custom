package com.pixel.player.ui.glancewidget

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.jupiter.api.Test

class WidgetLayoutsTest {

    private val widths = (40..600 step 7).map { it.dp }
    private val heights = (40..500 step 5).map { it.dp }

    private fun sizes(layout: PlayerWidgetLayout) = widths
        .flatMap { width -> heights.map { DpSize(width, it) } }
        .filter { playerWidgetLayout(it) == layout }

    private fun assertFits(size: DpSize, needed: Dp, available: Dp) =
        assertWithMessage("%s", size).that(needed.value).isAtMost(available.value + 0.01f)

    @Test
    fun `the queue covers are never cut off`() {
        sizes(PlayerWidgetLayout.QUEUE).forEach { size ->
            assertFits(size, needed = queueMetrics(size).height, available = size.height)
            val cell = (size.width - PLAYER_WIDGET_PADDING * 2 - 8.dp * 3) / 4
            assertFits(size, needed = queueMetrics(size).queueCover, available = cell)
        }
    }

    @Test
    fun `a single row leaves room for the title`() {
        sizes(PlayerWidgetLayout.TEXT_ROW).forEach { size ->
            val row = textRowMetrics(size)
            val buttons = if (row.showNext) ROW_BUTTON_WIDTH * 2 + ROW_BUTTON_GAP else ROW_BUTTON_WIDTH
            val title = size.width - PLAYER_WIDGET_PADDING * 2 - row.cover - ROW_COVER_GAP - ROW_TEXT_GAP - buttons
            assertFits(size, needed = 60.dp, available = title)
            assertThat(row.cover.value).isAtMost(72f)
        }
        assertThat(textRowMetrics(DpSize(276.dp, 102.dp)).showNext).isTrue()
    }

    @Test
    fun `the stacked layout shows its cover and all buttons whole`() {
        sizes(PlayerWidgetLayout.STACKED).forEach { size ->
            val stacked = stackedMetrics(size)
            val content = stacked.cover.height + stacked.buttonHeight * 2 + STACKED_GAP * 2 + STACKED_PADDING * 2
            assertFits(size, needed = content, available = size.height)
            assertFits(size, needed = 26.dp, available = stacked.buttonHeight)
        }
    }

    @Test
    fun `the control widget shows its whole button row in landscape`() {
        for (width in listOf(245.dp, 276.dp, 400.dp, 554.dp)) {
            for (height in 96..280) {
                val size = DpSize(width, height.dp)
                val metrics = controlMetrics(size)
                val content = when {
                    metrics.isSingleRow -> maxOf(metrics.cover, metrics.buttonHeight)
                    metrics.isSplitLayout -> metrics.cover
                    else -> metrics.cover + metrics.buttonHeight
                }
                assertFits(size, needed = content + metrics.padding * 2, available = size.height)
                if (metrics.isSplitLayout) {
                    val splitGap = if (metrics.isTabletLarge) CONTROL_SPLIT_GAP else 14.dp
                    val rightCol = size.width - metrics.padding * 2 - metrics.cover - splitGap
                    assertFits(size, needed = 180.dp, available = rightCol)
                }
            }
        }
        assertThat(controlMetrics(DpSize(554.dp, 117.dp)).isSingleRow).isTrue()
        assertThat(controlMetrics(DpSize(360.dp, 224.dp)).cover).isEqualTo(80.dp)
        // Spacious Xiaomi Pad 8 tablet card switches to native two-column hero split.
        val tabletControl = controlMetrics(DpSize(540.dp, 270.dp))
        assertThat(tabletControl.isSplitLayout).isTrue()
        assertThat(tabletControl.isTwoRowSplit).isTrue()
        assertThat(tabletControl.cover.value).isAtLeast(160f)
    }

    @Test
    fun `tablet widget sizes stay proportional and never overflow`() {
        val tabletCard = DpSize(540.dp, 270.dp)
        assertThat(largeMetrics(DpSize(480.dp, 200.dp)).isSplit).isTrue()
        assertThat(mediumMetrics(DpSize(480.dp, 160.dp)).isSplit).isTrue()
        assertThat(queueMetrics(tabletCard).isSplitHeader).isTrue()
        assertThat(barMetrics(DpSize(500.dp, 100.dp)).cover.value).isAtLeast(64f)
        assertThat(barMetrics(DpSize(500.dp, 100.dp)).showFavorite).isTrue()
        assertThat(isGridWideLayout(DpSize(420.dp, 200.dp))).isTrue()
        assertThat(isLyricsTabletSplit(tabletCard)).isTrue()
        assertThat(resolvePillDimensions(DpSize(480.dp, 72.dp)).showSkipButtons).isTrue()
    }

    @Test
    fun `sizes launchers report before the first layout never give an empty cover`() {
        for (size in listOf(DpSize.Zero, DpSize(1.dp, 400.dp), DpSize(400.dp, 1.dp))) {
            val shapes = listOf(
                playerWidgetCovers(size).current,
                playerWidgetCovers(size).queue,
                controlMetrics(size).coverShape,
                gridCoverShape(size),
            )
            shapes.filterNotNull().forEach {
                assertWithMessage("%s", size).that(it.width.value).isGreaterThan(0f)
                assertWithMessage("%s", size).that(it.height.value).isGreaterThan(0f)
            }
        }
    }
}
