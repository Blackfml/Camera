package br.com.camera.app.ui.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.min

val LocalMotion3D = compositionLocalOf { false }

@Composable
fun isMotion3DEnabled(): Boolean = LocalMotion3D.current

/** Halo suave ao redor do elemento. Desenho estático: não pesa durante a gravação. */
fun Modifier.glow(color: Color, corner: Dp = 50.dp, alpha: Float = 0.45f, spread: Dp = 9.dp): Modifier {
    if (alpha <= 0f || spread <= 0.dp) return this
    return drawBehind {
        val spreadPx = spread.toPx()
        if (spreadPx <= 0f || alpha <= 0f) return@drawBehind
        val steps = 6
        val band = spreadPx / steps
        val baseRadius = min(corner.toPx(), size.minDimension / 2f)
        var grow = 0f
        for (i in 1..steps) {
            grow = band * i
            drawRoundRect(
                color = color.copy(alpha = alpha * (1f - i / (steps + 1f))),
                topLeft = Offset(-grow, -grow),
                size = Size(size.width + grow * 2f, size.height + grow * 2f),
                cornerRadius = CornerRadius(baseRadius + grow, baseRadius + grow),
                style = Stroke(width = band + 0.5f)
            )
        }
    }
}

/** Encolhe levemente enquanto o dedo está pressionando. */
fun Modifier.pressScale(source: MutableInteractionSource): Modifier = composed {
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.96f else 1f,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessMediumLow),
        label = "pressScale"
    )
    graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

fun Modifier.press3d(source: MutableInteractionSource): Modifier = composed {
    val motion3D = LocalMotion3D.current
    val pressed by source.collectIsPressedAsState()
    val progress by animateFloatAsState(
        targetValue = if (pressed) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessMediumLow),
        label = "press3d"
    )
    val density = LocalDensity.current.density
    graphicsLayer {
        val p = progress.coerceIn(0f, 1f)
        val scale = 1f - 0.03f * p
        scaleX = scale
        scaleY = scale
        if (motion3D) {
            rotationX = 7f * p
            cameraDistance = 12f * density
            translationY = -2f * p * density
            shadowElevation = 4f * p * density
        }
    }
}
