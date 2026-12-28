package com.vegspro.vixassistant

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
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.dp
import kotlin.math.cos
import kotlin.math.sin

private enum class OrbMode { IDLE, LISTENING, THINKING, SPEAKING, ERROR }

@Composable
fun AssistantOrb(status: String, modifier: Modifier = Modifier) {
    val mode = when {
        status.contains("ошиб", true) || status.contains("недоступ", true) || status.contains("нет разреш", true) -> OrbMode.ERROR
        status.contains("говор", true) || status.contains("отвечает", true) -> OrbMode.SPEAKING
        status.contains("слуш", true) || status.contains("распозна", true) || status.contains("перебить", true) -> OrbMode.LISTENING
        status.contains("план", true) || status.contains("выполня", true) || status.contains("провер", true) || status.contains("обрабаты", true) -> OrbMode.THINKING
        else -> OrbMode.IDLE
    }
    val duration = when (mode) {
        OrbMode.IDLE -> 18000
        OrbMode.LISTENING -> 5200
        OrbMode.THINKING -> 2600
        OrbMode.SPEAKING -> 1700
        OrbMode.ERROR -> 9000
    }
    val transition = rememberInfiniteTransition(label = "vix-orb")
    val rotation by transition.animateFloat(
        initialValue = 0f, targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(duration, easing = LinearEasing)), label = "orb-rotation"
    )
    val counterRotation by transition.animateFloat(
        initialValue = 360f, targetValue = 0f,
        animationSpec = infiniteRepeatable(tween((duration * 1.7f).toInt(), easing = LinearEasing)), label = "orb-counter-rotation"
    )
    val breathe by transition.animateFloat(
        initialValue = 0.96f, targetValue = if (mode == OrbMode.IDLE) 1.025f else 1.08f,
        animationSpec = infiniteRepeatable(tween(if (mode == OrbMode.IDLE) 4200 else 850), repeatMode = RepeatMode.Reverse),
        label = "orb-breathe"
    )
    val blue = when (mode) {
        OrbMode.ERROR -> Color(0xFF7893AA)
        else -> Color(0xFF3E9BFF)
    }
    Box(modifier) {
        Canvas(Modifier.size(208.dp)) {
            val c = center
            val radius = size.minDimension * 0.39f * breathe
            drawCircle(
                brush = Brush.radialGradient(
                    0f to blue.copy(alpha = if (mode == OrbMode.IDLE) 0.13f else 0.23f),
                    0.58f to blue.copy(alpha = 0.07f),
                    1f to Color.Transparent,
                    center = c,
                    radius = radius * 1.9f
                ),
                radius = radius * 1.9f,
                center = c
            )
            drawCircle(
                brush = Brush.radialGradient(
                    0f to Color(0xFF07172D),
                    0.62f to Color(0xFF0B2B52),
                    0.86f to blue.copy(alpha = 0.78f),
                    1f to Color(0xFF06101F),
                    center = Offset(c.x - radius * 0.24f, c.y - radius * 0.30f),
                    radius = radius * 1.45f
                ),
                radius = radius,
                center = c
            )
            rotate(rotation, c) {
                val ribbon = Path().apply {
                    moveTo(c.x - radius * 0.92f, c.y + radius * 0.10f)
                    cubicTo(c.x - radius * 0.18f, c.y + radius * 0.72f, c.x + radius * 0.60f, c.y + radius * 0.72f, c.x + radius * 0.78f, c.y - radius * 0.08f)
                    cubicTo(c.x + radius * 0.94f, c.y - radius * 0.70f, c.x + radius * 0.12f, c.y - radius * 0.90f, c.x - radius * 0.52f, c.y - radius * 0.42f)
                }
                drawPath(ribbon, Brush.linearGradient(listOf(Color.Transparent, blue.copy(alpha = 0.95f), Color(0xFFBDE6FF), blue.copy(alpha = 0.22f), Color.Transparent), start = Offset(c.x - radius, c.y - radius), end = Offset(c.x + radius, c.y + radius)), style = Stroke(width = if (mode == OrbMode.IDLE) 2.2.dp.toPx() else 3.8.dp.toPx()))
            }
            rotate(counterRotation, c) {
                drawArc(
                    brush = Brush.sweepGradient(listOf(Color.Transparent, Color(0xFFB9E6FF), blue.copy(alpha = 0.75f), Color.Transparent), center = c),
                    startAngle = 205f,
                    sweepAngle = if (mode == OrbMode.IDLE) 105f else 155f,
                    useCenter = false,
                    topLeft = Offset(c.x - radius * 1.04f, c.y - radius * 1.04f),
                    size = Size(radius * 2.08f, radius * 2.08f),
                    style = Stroke(width = if (mode == OrbMode.IDLE) 1.4.dp.toPx() else 2.8.dp.toPx())
                )
            }
            if (mode == OrbMode.LISTENING || mode == OrbMode.SPEAKING) {
                repeat(5) { index ->
                    val angle = rotation * 0.7f + index * 72f
                    val distance = radius * (1.13f + (index % 2) * 0.08f)
                    val point = Offset(c.x + cos(Math.toRadians(angle.toDouble())).toFloat() * distance, c.y + sin(Math.toRadians(angle.toDouble())).toFloat() * distance)
                    drawCircle(blue.copy(alpha = 0.75f), radius = if (mode == OrbMode.SPEAKING) 2.8.dp.toPx() else 1.8.dp.toPx(), center = point)
                }
            }
        }
    }
}
