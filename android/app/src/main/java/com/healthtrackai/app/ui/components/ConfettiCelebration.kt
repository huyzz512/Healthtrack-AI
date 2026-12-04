package com.healthtrackai.app.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.rotate
import kotlinx.coroutines.delay

private data class ConfettiPiece(
    val x: Float,
    val drift: Float,
    val size: Float,
    val color: Color,
)

@Composable
fun ConfettiCelebration(active: Boolean, onFinished: () -> Unit) {
    val confettiPieces = listOf(
        ConfettiPiece(.10f, -.06f, 9f, com.healthtrackai.app.ui.theme.HealthPalette.Primary),
        ConfettiPiece(.22f, .08f, 7f, com.healthtrackai.app.ui.theme.HealthPalette.ActivityAccent),
        ConfettiPiece(.34f, -.04f, 8f, com.healthtrackai.app.ui.theme.HealthPalette.NutritionAccent),
        ConfettiPiece(.47f, .07f, 10f, com.healthtrackai.app.ui.theme.HealthPalette.Warning),
        ConfettiPiece(.60f, -.08f, 7f, com.healthtrackai.app.ui.theme.HealthPalette.SleepAccent),
        ConfettiPiece(.73f, .05f, 9f, com.healthtrackai.app.ui.theme.HealthPalette.MoodAccent),
        ConfettiPiece(.86f, -.06f, 8f, com.healthtrackai.app.ui.theme.HealthPalette.ActivityAccent),
    )
    val progress by animateFloatAsState(
        targetValue = if (active) 1f else 0f,
        animationSpec = tween(durationMillis = 1_100),
        label = "confetti-progress",
    )

    LaunchedEffect(active) {
        if (active) {
            delay(1_100)
            onFinished()
        }
    }

    if (active) {
        Canvas(Modifier.fillMaxSize()) {
            confettiPieces.forEachIndexed { index, piece ->
                val itemProgress = (progress * 1.35f - index * .035f).coerceIn(0f, 1f)
                val x = (piece.x + piece.drift * itemProgress) * size.width
                val y = itemProgress * size.height * .58f
                val alpha = (1f - itemProgress * .55f).coerceIn(0f, 1f)
                rotate(degrees = itemProgress * 300f + index * 23f, pivot = Offset(x, y)) {
                    drawRect(
                        color = piece.color.copy(alpha = alpha),
                        topLeft = Offset(x, y),
                        size = Size(piece.size, piece.size * 1.5f),
                    )
                }
            }
        }
    }
}
