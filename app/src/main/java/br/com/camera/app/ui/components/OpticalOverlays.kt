package br.com.camera.app.ui.components

import android.graphics.RuntimeShader
import android.os.Build
import android.view.View
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.viewinterop.AndroidView
import br.com.camera.app.model.EnhancementRecipe
import br.com.camera.app.model.LiveAnalysis

@Composable
fun ZebraPeakingOverlay(
    analysis: LiveAnalysis,
    showZebra: Boolean,
    showPeaking: Boolean,
    modifier: Modifier = Modifier
) {
    if (!showZebra && !showPeaking) return
    Canvas(modifier.fillMaxSize()) {
        if (showZebra && analysis.clippedHighlightsPct > 0.5f) {
            val step = 18f
            var x = -size.height
            while (x < size.width) {
                drawLine(Color(0xFFFFD54F).copy(alpha = 0.22f), Offset(x, 0f), Offset(x + size.height, size.height), strokeWidth = 2f)
                x += step
            }
        }
        if (showPeaking && analysis.sharpnessMetric > 0.15f) {
            val cols = 18; val rows = 24
            val cw = size.width / cols; val ch = size.height / rows
            for (r in 0 until rows) for (c in 0 until cols) {
                val seed = ((c * 31 + r * 17) % 11) / 11f
                if (seed < analysis.sharpnessMetric.coerceIn(0f, 1f) * 0.45f) {
                    drawCircle(Color(0xFFEF4444).copy(alpha = 0.55f), radius = 2.2f, center = Offset(c * cw + cw / 2, r * ch + ch / 2), style = Stroke(1.4f))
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

/** AGSL live preview tint; uses RenderEffect/RuntimeShader on Android 13+, no-op otherwise. */
@Composable
fun AgslPreviewOverlay(recipe: EnhancementRecipe, enabled: Boolean, modifier: Modifier = Modifier) {
    if (!enabled || Build.VERSION.SDK_INT < 33) return
    AndroidView(
        modifier = modifier.fillMaxSize(),
        factory = { ctx ->
            object : View(ctx) {
                private val shader: RuntimeShader? = runCatching { RuntimeShader(AGSL_PREVIEW_SHADER) }.getOrNull()
                private val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
                override fun onDraw(canvas: android.graphics.Canvas) {
                    val sh = shader ?: return
                    runCatching {
                        sh.setFloatUniform("warmth", recipe.temperature)
                        sh.setFloatUniform("resolution", width.toFloat(), height.toFloat())
                        paint.shader = sh
                        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
                    }
                }
            }
        },
        update = { it.invalidate() }
    )
}

@Suppress("unused")
private val unusedSize = Size.Zero
