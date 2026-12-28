package com.pixel.player.data.preferences

import androidx.compose.runtime.Immutable
import kotlin.math.roundToInt

/**
 * User-selectable animation pace for screen transitions, player/queue sheets, tabs, and Material 3
 * expressive springs across the app.
 */
@Immutable
enum class AnimationSpeed(
    val storageKey: String,
    /** Multiplier applied to tween durations (>1 relaxed/slower, <1 fast/snappier). */
    val durationScale: Float,
    /** Multiplier applied to spring stiffness (<1 gentler/relaxed, >1 snappier/fast). */
    val stiffnessMultiplier: Float
) {
    SLOW(
        storageKey = "slow",
        durationScale = 1.75f,
        stiffnessMultiplier = 0.38f
    ),
    RELAXED(
        storageKey = "relaxed",
        durationScale = 1.35f,
        stiffnessMultiplier = 0.62f
    ),
    BALANCED(
        storageKey = "balanced",
        durationScale = 1.0f,
        stiffnessMultiplier = 1.0f
    ),
    FAST(
        storageKey = "fast",
        durationScale = 0.62f,
        stiffnessMultiplier = 1.70f
    );

    fun scaledDuration(baseMillis: Int, minMillis: Int = 40): Int {
        if (baseMillis <= 0) return 0
        if (this == BALANCED) return baseMillis
        return (baseMillis * durationScale).roundToInt().coerceAtLeast(minMillis)
    }

    fun scaledStiffness(baseStiffness: Float): Float {
        if (this == BALANCED) return baseStiffness
        return (baseStiffness * stiffnessMultiplier).coerceAtLeast(10f)
    }

    companion object {
        val DEFAULT: AnimationSpeed = BALANCED

        fun fromStorageKey(key: String?): AnimationSpeed =
            entries.firstOrNull { it.storageKey == key } ?: DEFAULT
    }
}
