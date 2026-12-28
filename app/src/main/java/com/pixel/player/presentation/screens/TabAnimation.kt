package com.pixel.player.presentation.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Tab
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import com.pixel.player.ui.theme.LocalAnimationSpeed

@Composable
fun TabAnimation(
    modifier: Modifier = Modifier,
    index: Int,
    selectedColor: Color = MaterialTheme.colorScheme.primary,
    onSelectedColor: Color = MaterialTheme.colorScheme.onPrimary,
    unselectedColor: Color = MaterialTheme.colorScheme.surface,
    onUnselectedColor: Color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.9f),
    title: String,
    selectedIndex: Int,
    onClick: () -> Unit,
    transformOrigin: TransformOrigin = TransformOrigin.Center,
    content: @Composable () -> Unit
) {
    val hapticFeedback = LocalHapticFeedback.current
    val isSelected = index == selectedIndex

    val animationSpeed = LocalAnimationSpeed.current
    val colorDurationMs = animationSpeed.scaledDuration(140)

    val backgroundColor by animateColorAsState(
        targetValue = if (isSelected) selectedColor else unselectedColor,
        animationSpec = tween(durationMillis = colorDurationMs),
        label = "Tab Background Color"
    )
    val contentColor by animateColorAsState(
        targetValue = if (isSelected) onSelectedColor else onUnselectedColor,
        animationSpec = tween(durationMillis = colorDurationMs),
        label = "Tab Content Color"
    )

    // Subtle GPU-only pop on the newly selected tab with ZERO neighbour offset or layout shift.
    // Hit targets stay 100% stationary so rapid back-to-back taps never miss.
    val pillScale = remember { Animatable(1f) }
    var wasSelected by remember { mutableStateOf(isSelected) }
    LaunchedEffect(isSelected, animationSpeed) {
        val newlySelected = isSelected && !wasSelected
        wasSelected = isSelected
        if (newlySelected) {
            val popDuration = animationSpeed.scaledDuration(95)
            if (popDuration > 0) {
                pillScale.animateTo(
                    targetValue = 1.05f,
                    animationSpec = tween(durationMillis = popDuration)
                )
                pillScale.animateTo(
                    targetValue = 1f,
                    animationSpec = spring(
                        dampingRatio = 0.62f,
                        stiffness = animationSpeed.scaledStiffness(Spring.StiffnessMedium)
                    )
                )
            } else {
                pillScale.snapTo(1f)
            }
        } else if (!isSelected && pillScale.value != 1f) {
            pillScale.snapTo(1f)
        }
    }

    Tab(
        modifier = modifier
            .graphicsLayer {
                scaleX = pillScale.value
                scaleY = pillScale.value
                this.transformOrigin = transformOrigin
            }
            .padding(all = 5.dp)
            .clip(CircleShape)
            .background(
                color = backgroundColor,
                shape = RoundedCornerShape(50)
            ),
        selected = isSelected,
        text = content,
        onClick = {
            hapticFeedback.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onClick()
        },
        selectedContentColor = contentColor,
        unselectedContentColor = contentColor
    )
}
