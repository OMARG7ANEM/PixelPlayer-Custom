package com.pixel.player.data.service

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

class TaskRemovedPolicyTest {

    @Test
    fun taskRemoved_continuesPlaybackWhenPlayingAndBackgroundPlaybackEnabled() {
        val shouldContinue = shouldContinuePlaybackAfterTaskRemoved(
            hasForegroundPlaybackIntent = true,
            keepPlayingInBackground = true
        )

        assertThat(shouldContinue).isTrue()
    }

    @Test
    fun taskRemoved_stopsWhenBackgroundPlaybackDisabled() {
        val shouldContinue = shouldContinuePlaybackAfterTaskRemoved(
            hasForegroundPlaybackIntent = true,
            keepPlayingInBackground = false
        )

        assertThat(shouldContinue).isFalse()
    }

    @Test
    fun taskRemoved_stopsWhenNothingIsPlaying() {
        val shouldContinue = shouldContinuePlaybackAfterTaskRemoved(
            hasForegroundPlaybackIntent = false,
            keepPlayingInBackground = true
        )

        assertThat(shouldContinue).isFalse()
    }

    @Test
    fun taskRemoved_stopsWhenIdleAndBackgroundPlaybackDisabled() {
        val shouldContinue = shouldContinuePlaybackAfterTaskRemoved(
            hasForegroundPlaybackIntent = false,
            keepPlayingInBackground = false
        )

        assertThat(shouldContinue).isFalse()
    }

    @Test
    fun taskRemoved_keepsServiceAliveWhilePausedWithLoadedQueueWhenBackgroundEnabled() {
        assertThat(
            shouldKeepServiceAliveAfterTaskRemoved(
                hasForegroundPlaybackIntent = false,
                hasLoadedQueue = true,
                keepPlayingInBackground = true
            )
        ).isTrue()
    }

    @Test
    fun taskRemoved_unloadsWhenQueueEmptyEvenIfBackgroundEnabled() {
        assertThat(
            shouldKeepServiceAliveAfterTaskRemoved(
                hasForegroundPlaybackIntent = false,
                hasLoadedQueue = false,
                keepPlayingInBackground = true
            )
        ).isFalse()
    }

    @Test
    fun taskRemoved_unloadsWhenPausedAndBackgroundDisabled() {
        assertThat(
            shouldKeepServiceAliveAfterTaskRemoved(
                hasForegroundPlaybackIntent = false,
                hasLoadedQueue = true,
                keepPlayingInBackground = false
            )
        ).isFalse()
    }
}
