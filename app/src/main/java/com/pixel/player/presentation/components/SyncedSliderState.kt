package com.pixel.player.presentation.components

import androidx.annotation.IntRange
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import com.pixel.player.presentation.utils.rememberSystemAnimationsEnabled
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * [SliderState] for a [Slider] whose value is hoisted elsewhere, such as a preference. When
 * `onValueChange` is passed, Material 3 leaves the state alone and reports drags to the caller, so
 * the hoisted [value] is copied back after each composition instead of during it.
 */
@Composable
fun rememberSyncedSliderState(
    value: Float,
    @IntRange(from = 0) steps: Int = 0,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
): SliderState {
    val state = remember(steps, valueRange) { SliderState(value, steps, valueRange) }
    SideEffect {
        val clamped = value.coerceIn(valueRange.start, valueRange.endInclusive)
        if (abs(state.value - clamped) > 1e-5f) {
            state.value = clamped
        }
    }
    return state
}

/**
 * Holds a continuous [SliderState] (`steps = 0`) that tracks finger movement 1:1 on the exact
 * pointer frame without waiting for ViewModel/DataStore round-trips or jarring integer snaps.
 * When a slider has discrete stops ([steps] > 0 or a custom [snapValue]), the thumb glides
 * smoothly under the finger and springs smoothly onto the snapped stop on release or on external
 * programmatic updates (presets, +/- buttons, Reset).
 */
@Stable
class SmoothSliderController internal constructor(
    val state: SliderState,
    val interactionSource: MutableInteractionSource,
    val onValueChange: (Float) -> Unit,
    val onValueChangeFinished: () -> Unit,
    private val displayValueState: () -> Float,
) {
    /** Latest snapped/displayed value for live labels while dragging or at rest. */
    val displayValue: Float get() = displayValueState()
}

private fun snapToSteps(
    raw: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    steps: Int,
): Float {
    val clamped = raw.coerceIn(valueRange.start, valueRange.endInclusive)
    if (steps <= 0) return clamped
    val span = valueRange.endInclusive - valueRange.start
    if (span <= 0f) return valueRange.start
    val segments = steps + 1
    val tick = (((clamped - valueRange.start) / span) * segments).roundToInt().coerceIn(0, segments)
    return (valueRange.start + span * (tick.toFloat() / segments.toFloat()))
        .coerceIn(valueRange.start, valueRange.endInclusive)
}

@Composable
fun rememberSmoothSliderController(
    value: Float,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    @IntRange(from = 0) steps: Int = 0,
    snapValue: ((Float) -> Float)? = null,
    onValueChange: (Float) -> Unit = {},
    onValueChangeFinished: (() -> Unit)? = null,
    onSteppedChange: ((Float) -> Unit)? = null,
): SmoothSliderController {
    val clampedExternal = value.coerceIn(valueRange.start, valueRange.endInclusive)
    val state = remember(valueRange) {
        SliderState(clampedExternal, 0, valueRange)
    }
    val interactionSource = remember { MutableInteractionSource() }
    val scope = rememberCoroutineScope()
    val animationsEnabled by rememberUpdatedState(rememberSystemAnimationsEnabled())
    val settleSpec = MaterialTheme.motionScheme.fastSpatialSpec<Float>()

    val latestOnValueChange by rememberUpdatedState(onValueChange)
    val latestOnValueChangeFinished by rememberUpdatedState(onValueChangeFinished)
    val latestOnSteppedChange by rememberUpdatedState(onSteppedChange)
    val latestSnapValue by rememberUpdatedState(snapValue)

    fun resolveSnapped(raw: Float): Float {
        val clamped = raw.coerceIn(valueRange.start, valueRange.endInclusive)
        val custom = latestSnapValue
        return when {
            custom != null -> custom(clamped).coerceIn(valueRange.start, valueRange.endInclusive)
            steps > 0 -> snapToSteps(clamped, valueRange, steps)
            else -> clamped
        }
    }

    var isInteracting by remember(valueRange) { mutableStateOf(false) }
    var lastDispatched by remember(valueRange) { mutableFloatStateOf(resolveSnapped(clampedExternal)) }
    var settleJob by remember(valueRange) { mutableStateOf<Job?>(null) }
    val settleAnim = remember(valueRange) { Animatable(clampedExternal) }

    fun animateThumbTo(target: Float) {
        val clampedTarget = target.coerceIn(valueRange.start, valueRange.endInclusive)
        settleJob?.cancel()
        if (!animationsEnabled || abs(state.value - clampedTarget) <= 1e-4f) {
            state.value = clampedTarget
            return
        }
        settleJob = scope.launch {
            settleAnim.snapTo(state.value)
            settleAnim.animateTo(clampedTarget, settleSpec) {
                state.value = this.value
            }
        }
    }

    // Track press/drag interactions so external updates never fight the finger and cancelled drags recover.
    LaunchedEffect(interactionSource, valueRange) {
        var activePresses = 0
        var activeDrags = 0
        interactionSource.interactions.collect { interaction ->
            when (interaction) {
                is PressInteraction.Press -> activePresses++
                is PressInteraction.Release, is PressInteraction.Cancel -> activePresses = (activePresses - 1).coerceAtLeast(0)
                is DragInteraction.Start -> activeDrags++
                is DragInteraction.Stop, is DragInteraction.Cancel -> activeDrags = (activeDrags - 1).coerceAtLeast(0)
            }
            val nowInteracting = activePresses > 0 || activeDrags > 0
            if (nowInteracting) {
                settleJob?.cancel()
                isInteracting = true
            } else if (isInteracting) {
                isInteracting = false
                animateThumbTo(lastDispatched)
            }
        }
    }

    // Sync external value changes (presets, reset, +/- buttons) smoothly when idle.
    // Keyed only on clampedExternal (not isInteracting) so releasing a finger on an async-commit
    // slider never bounces backwards to the stale pre-commit value before DataStore/ViewModel echoes.
    LaunchedEffect(clampedExternal) {
        if (!isInteracting) {
            lastDispatched = resolveSnapped(clampedExternal)
            animateThumbTo(clampedExternal)
        }
    }

    return remember(state, interactionSource, valueRange, steps) {
        SmoothSliderController(
            state = state,
            interactionSource = interactionSource,
            onValueChange = { raw ->
                settleJob?.cancel()
                val clamped = raw.coerceIn(valueRange.start, valueRange.endInclusive)
                // Direct 0-lag continuous thumb update in the touch callback itself.
                state.value = clamped
                val snapped = resolveSnapped(clamped)
                val isDiscrete = latestSnapValue != null || steps > 0
                if (!isDiscrete || abs(snapped - lastDispatched) > 1e-5f) {
                    lastDispatched = snapped
                    if (isDiscrete) latestOnSteppedChange?.invoke(snapped)
                    latestOnValueChange(snapped)
                }
            },
            onValueChangeFinished = {
                isInteracting = false
                val finalSnapped = resolveSnapped(state.value)
                if (abs(finalSnapped - lastDispatched) > 1e-5f) {
                    lastDispatched = finalSnapped
                    latestOnValueChange(finalSnapped)
                }
                animateThumbTo(finalSnapped)
                latestOnValueChangeFinished?.invoke()
            },
            displayValueState = { lastDispatched }
        )
    }
}

/**
 * Tells screen readers what a [Slider] is called and its [value] as the interface shows it. Without
 * them they only read the raw position, with no name and no unit.
 */
fun Modifier.sliderSemantics(name: String, value: String? = null): Modifier = semantics {
    contentDescription = name
    if (value != null) stateDescription = value
}
