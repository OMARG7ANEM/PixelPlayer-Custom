package com.pixel.player.presentation.components.scoped

import androidx.compose.runtime.Composable

/**
 * Disabled in favor of [rememberFullPlayerCompositionPolicy]'s fast (120 ms) real full-player
 * warming. Mounting a second throwaway copy of `FullPlayerContent` for 5 frames and discarding it
 * right before mounting the real tree doubled first-song composition work and caused a first-open
 * hitch when opening the player or Library tab.
 */
@Composable
internal fun rememberPrewarmFullPlayer(hasCurrentSong: Boolean): Boolean {
    @Suppress("UNUSED_VARIABLE")
    val ignored = hasCurrentSong
    return false
}
