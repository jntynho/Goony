package com.example.ui.components

import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp

val LocalCardEdgeEffectEnabled = compositionLocalOf { false }

/**
 * Draws a light, thin, soft white frame along the edge of card artwork when Edge Effect is enabled.
 */
fun Modifier.cardEdgeEffect(
    enabled: Boolean,
    cornerRadiusDp: Float = 10f
): Modifier {
    if (!enabled) return this
    return this.drawWithContent {
        drawContent()
        val strokePx = 0.85.dp.toPx()
        val inset = strokePx / 2f
        val cornerPx = (cornerRadiusDp.dp.toPx() - inset).coerceAtLeast(0f)
        drawRoundRect(
            brush = Brush.verticalGradient(
                colorStops = arrayOf(
                    0.0f to Color.White.copy(alpha = 0.24f),
                    0.5f to Color.White.copy(alpha = 0.17f),
                    1.0f to Color.White.copy(alpha = 0.12f)
                ),
                startY = 0f,
                endY = size.height
            ),
            topLeft = Offset(inset, inset),
            size = Size(
                width = (size.width - strokePx).coerceAtLeast(0f),
                height = (size.height - strokePx).coerceAtLeast(0f)
            ),
            cornerRadius = CornerRadius(cornerPx, cornerPx),
            style = Stroke(width = strokePx)
        )
    }
}
