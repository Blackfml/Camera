package br.com.camera.app.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.min

/** Halo suave ao redor do elemento. Desenho estático: não pesa durante a gravação. */
fun Modifier.glow(color: Color, corner: Dp = 50.dp, alpha: Float = 0.45f, spread: Dp = 9.dp): Modifier = drawBehind {
    val steps = 8
    val band = spread.toPx() / steps
    for (i in 1..steps) {
        val grow = band * i
        val radius = min(corner.toPx(), size.minDimension / 2f) + grow
        drawRoundRect(
            color = color.copy(alpha = alpha * (1f - i / (steps + 1f))),
            topLeft = Offset(-grow, -grow),
            size = Size(size.width + grow * 2, size.height + grow * 2),
            cornerRadius = CornerRadius(radius, radius),
            style = Stroke(width = band + 0.5f)
        )
    }
}

/** Encolhe levemente enquanto o dedo está pressionando. */
fun Modifier.pressScale(source: MutableInteractionSource): Modifier = composed {
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.91f else 1f,
        animationSpec = spring(dampingRatio = 0.55f),
        label = "press"
    )
    graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}
