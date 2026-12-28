package com.pixel.player.data.preferences

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class AnimationSpeedTest {

    @Test
    fun `fromStorageKey resolves every enum entry and defaults to balanced`() {
        assertEquals(AnimationSpeed.SLOW, AnimationSpeed.fromStorageKey("slow"))
        assertEquals(AnimationSpeed.RELAXED, AnimationSpeed.fromStorageKey("relaxed"))
        assertEquals(AnimationSpeed.BALANCED, AnimationSpeed.fromStorageKey("balanced"))
        assertEquals(AnimationSpeed.FAST, AnimationSpeed.fromStorageKey("fast"))
        assertEquals(AnimationSpeed.BALANCED, AnimationSpeed.fromStorageKey(null))
        assertEquals(AnimationSpeed.BALANCED, AnimationSpeed.fromStorageKey("unknown"))
    }

    @Test
    fun `balanced keeps base durations and stiffness unchanged`() {
        assertEquals(240, AnimationSpeed.BALANCED.scaledDuration(240))
        assertEquals(0, AnimationSpeed.BALANCED.scaledDuration(0))
        assertEquals(400f, AnimationSpeed.BALANCED.scaledStiffness(400f))
    }

    @Test
    fun `slow and relaxed slow transitions and soften springs while fast accelerates them`() {
        assertTrue(AnimationSpeed.SLOW.scaledDuration(240) > AnimationSpeed.RELAXED.scaledDuration(240))
        assertTrue(AnimationSpeed.RELAXED.scaledDuration(240) > 240)
        assertTrue(AnimationSpeed.FAST.scaledDuration(240) < 240)
        assertTrue(AnimationSpeed.FAST.scaledDuration(20, minMillis = 40) >= 40)

        assertTrue(AnimationSpeed.SLOW.scaledStiffness(400f) < AnimationSpeed.RELAXED.scaledStiffness(400f))
        assertTrue(AnimationSpeed.RELAXED.scaledStiffness(400f) < 400f)
        assertTrue(AnimationSpeed.FAST.scaledStiffness(400f) > 400f)
    }
}
