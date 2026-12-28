package com.example.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.example.ui.theme.CrimsonPrimary
import com.example.ui.theme.GlowRed
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun AudioVisualizer(
    isListening: Boolean,
    isThinking: Boolean,
    modifier: Modifier = Modifier
) {
    val infiniteTransition = rememberInfiniteTransition(label = "visualizer")

    val pulseAnim by infiniteTransition.animateFloat(
        initialValue = 0.8f,
        targetValue = if (isListening || isThinking) 1.25f else 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = if (isThinking) 600 else 1000, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse"
    )

    val rotationAnim by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 4000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "rotation"
    )

    Box(modifier = modifier.size(200.dp), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.size(200.dp)) {
            val center = Offset(size.width / 2f, size.height / 2f)
            val baseRadius = size.minDimension / 2f * 0.8f * pulseAnim

            // Outer glowing ring
            drawCircle(
                color = GlowRed.copy(alpha = 0.3f),
                radius = baseRadius * 1.15f,
                center = center,
                style = Stroke(width = 4.dp.toPx())
            )

            // Main crimson ring
            drawCircle(
                color = CrimsonPrimary,
                radius = baseRadius,
                center = center,
                style = Stroke(width = 3.dp.toPx())
            )

            // Inner dotted or dashed orbital ring
            val dotCount = 12
            for (i in 0 until dotCount) {
                val angle = Math.toRadians((i * (360.0 / dotCount) + rotationAnim)).toFloat()
                val x = center.x + (baseRadius * 0.75f) * cos(angle)
                val y = center.y + (baseRadius * 0.75f) * sin(angle)
                drawCircle(
                    color = GlowRed,
                    radius = 4.dp.toPx(),
                    center = Offset(x, y)
                )
            }
        }
    }
}
