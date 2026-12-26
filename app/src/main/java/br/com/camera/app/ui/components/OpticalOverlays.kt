package br.com.camera.app.ui.components

import android.graphics.RuntimeShader
import android.os.Build
import android.view.View
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.viewinterop.AndroidView
import br.com.camera.app.model.EnhancementRecipe
import br.com.camera.app.model.LiveAnalysis
import kotlin.math.abs
import kotlin.math.max

@Composable
fun ZebraPeakingOverlay(
    analysis: LiveAnalysis,
    showZebra: Boolean,
    showPeaking: Boolean,
    modifier: Modifier = Modifier
) {
    if (!showZebra && !showPeaking) return
    val maskW = analysis.maskWidth
    val maskH = analysis.maskHeight
    val hasMask = maskW > 0 && maskH > 0 &&
        analysis.zebraMask.size == maskW * maskH &&
        analysis.peakingMask.size == maskW * maskH
    if (!hasMask) return

    Canvas(modifier.fillMaxSize()) {
        // PreviewView uses FILL_CENTER: scale to cover and center-crop like the viewfinder.
        val scale = max(size.width / maskW, size.height / maskH)
        val offsetX = (size.width - maskW * scale) / 2f
        val offsetY = (size.height - maskH * scale) / 2f

        if (showZebra && analysis.clippedHighlightsPct > 0.05f) {
            val fill = Color(0x33FFD54F)
            val line = Color(0xCCFFD54F)
            val stroke = max(1.2f, scale * 0.07f)
            for (r in 0 until maskH) {
                val y = offsetY + r * scale
                if (y + scale < 0f || y > size.height) continue
                for (c in 0 until maskW) {
                    if (!analysis.zebraMask[r * maskW + c]) continue
                    val x = offsetX + c * scale
                    if (x + scale < 0f || x > size.width) continue
                    drawRect(fill, Offset(x, y), Size(scale + 0.5f, scale + 0.5f))
                    drawLine(line, Offset(x, y + scale), Offset(x + scale, y), strokeWidth = stroke)
                }
            }
        }
        if (showPeaking && analysis.sharpnessMetric > 0.05f) {
            val dot = Color(0xD9EF4444)
            val radius = (scale * 0.28f).coerceAtLeast(1.5f)
            for (r in 0 until maskH) {
                val y = offsetY + (r + 0.5f) * scale
                if (y < -radius || y > size.height + radius) continue
                for (c in 0 until maskW) {
                    if (!analysis.peakingMask[r * maskW + c]) continue
                    val x = offsetX + (c + 0.5f) * scale
                    if (x < -radius || x > size.width + radius) continue
                    drawCircle(dot, radius = radius, center = Offset(x, y))
                }
            }
        }
    }
}

private const val AGSL_PREVIEW_SHADER = """
uniform float warmth;
uniform float2 resolution;
half4 main(float2 fragCoord) {
    float x = fragCoord.x / max(resolution.x, 1.0);
    float y = fragCoord.y / max(resolution.y, 1.0);
    float vignette = smoothstep(0.85, 0.25, distance(float2(x, y), float2(0.5, 0.5)));
    return half4(1.0, 0.68 + warmth * 0.12, 0.36, 0.025 + vignette * 0.03);
}
"""

/** AGSL live preview tint on Android 13+; Canvas gradient fallback on older/failed shaders. */
@Composable
fun AgslPreviewOverlay(recipe: EnhancementRecipe, enabled: Boolean, modifier: Modifier = Modifier) {
    if (!enabled) return
    if (Build.VERSION.SDK_INT < 33) {
        AgslFallbackOverlay(recipe.temperature, modifier)
        return
    }
    val runtimeShader = remember { runCatching { RuntimeShader(AGSL_PREVIEW_SHADER) }.getOrNull() }
    val currentTemperature = rememberUpdatedState(recipe.temperature)
    if (runtimeShader == null) {
        AgslFallbackOverlay(recipe.temperature, modifier)
        return
    }
    AndroidView(
        modifier = modifier.fillMaxSize(),
        factory = { ctx ->
            object : View(ctx) {
                private val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                    shader = runtimeShader
                }
                override fun onDraw(canvas: android.graphics.Canvas) {
                    runCatching {
                        runtimeShader.setFloatUniform("warmth", currentTemperature.value)
                        runtimeShader.setFloatUniform("resolution", width.toFloat(), height.toFloat())
                        paint.shader = runtimeShader
                        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
                    }
                }
            }
        },
        update = { it.invalidate() }
    )
}

@Composable
private fun AgslFallbackOverlay(temperature: Float, modifier: Modifier) {
    val green = (0.68f + temperature * 0.12f).coerceIn(0f, 1f)
    val baseAlpha = (0.03f + abs(temperature) * 0.05f).coerceIn(0.03f, 0.07f)
    val center = Color(1f, green, 0.36f, (baseAlpha * 1.8f).coerceAtMost(0.16f))
    val edge = Color(1f, green, 0.36f, baseAlpha * 0.7f)
    Canvas(modifier.fillMaxSize()) {
        drawRect(
            brush = Brush.radialGradient(
                colors = listOf(center, edge),
                center = Offset(size.width / 2f, size.height / 2f),
                radius = max(size.width, size.height) * 0.75f
            ),
            size = size
        )
    }
}
