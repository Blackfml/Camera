package br.com.camera.app.ui.components

import android.graphics.ColorMatrixColorFilter
import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.os.Build
import android.view.View
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import br.com.camera.app.model.EnhancementRecipe
import br.com.camera.app.model.LiveAnalysis
import br.com.camera.app.processing.ImageEnhancer
import java.util.WeakHashMap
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
uniform shader image;
uniform float2 resolution;
uniform float exposure;
uniform float contrast;
uniform float highlights;
uniform float shadows;
uniform float temperature;
uniform float tint;
uniform float saturation;
uniform float vibrance;
uniform float dehaze;
uniform float vignette;
uniform float monochrome;

half4 main(float2 fragCoord) {
    float2 uv = fragCoord / max(resolution, float2(1.0));
    half4 src = image.eval(fragCoord);
    float3 c = float3(src.rgb);

    c *= pow(2.0, exposure * 0.55);
    c = (c - 0.5) * (1.0 + contrast * 0.5) + 0.5;

    float luma = dot(clamp(c, 0.0, 1.0), float3(0.2126, 0.7152, 0.0722));
    float hiMask = smoothstep(0.42, 0.95, luma);
    float loMask = 1.0 - smoothstep(0.05, 0.58, luma);
    c += highlights * 0.30 * hiMask;
    c += shadows * 0.30 * loMask;

    c.r *= 1.0 + temperature * 0.26 + tint * 0.10;
    c.g *= 1.0 - tint * 0.16;
    c.b *= 1.0 - temperature * 0.26 + tint * 0.10;

    float black = dehaze * 0.045;
    c = max((c - black) / max(1.0 - black, 0.01), float3(0.0));

    float l = dot(c, float3(0.2126, 0.7152, 0.0722));
    float maxC = max(c.r, max(c.g, c.b));
    float minC = min(c.r, min(c.g, c.b));
    float vibranceMask = 1.0 - clamp(maxC - minC, 0.0, 1.0);
    float satFactor = max(0.0, 1.0 + saturation * 0.8 + vibrance * 0.55 * vibranceMask);
    c = mix(float3(l), c, satFactor);

    float dist = distance(uv, float2(0.5, 0.5));
    c *= 1.0 - vignette * 0.55 * smoothstep(0.22, 0.78, dist);

    float gray = dot(c, float3(0.2126, 0.7152, 0.0722));
    c = mix(c, float3(gray), clamp(monochrome, 0.0, 1.0));

    return half4(half3(clamp(c, 0.0, 1.0)), src.a);
}
"""

private data class PreviewEffectKey(
    val recipe: EnhancementRecipe,
    val agsl: Boolean
)

private data class PreviewEffectState(
    val key: PreviewEffectKey,
    val shader: RuntimeShader?
)

private val previewEffectStates = WeakHashMap<PreviewView, PreviewEffectState>()
private val previewLayoutListeners = WeakHashMap<PreviewView, View.OnLayoutChangeListener>()

/**
 * Applies the live enhancement recipe directly to the PreviewView GPU output:
 * AGSL RuntimeShader on Android 13+ (when enabled and available) and a real
 * ColorMatrix RenderEffect fallback on Android 12/12L. No translucent tint rectangle
 * is painted over the camera preview anymore.
 */
fun applyPreviewRenderEffect(
    view: PreviewView,
    recipe: EnhancementRecipe,
    enhanceEnabled: Boolean,
    preferAgsl: Boolean
) {
    if (Build.VERSION.SDK_INT < 31) return
    if (!enhanceEnabled) {
        if (previewEffectStates.remove(view) != null) view.setRenderEffect(null)
        return
    }
    val useAgsl = Build.VERSION.SDK_INT >= 33 && preferAgsl
    val key = PreviewEffectKey(recipe, useAgsl)
    if (previewEffectStates[view]?.key == key) return

    val shader = if (useAgsl) runCatching { buildAgslShader(view, recipe) }.getOrNull() else null
    val effect = if (shader != null) {
        runCatching { RenderEffect.createRuntimeShaderEffect(shader, "image") }.getOrNull()
    } else {
        runCatching {
            RenderEffect.createColorFilterEffect(
                ColorMatrixColorFilter(ImageEnhancer.toPreviewColorMatrix(recipe))
            )
        }.getOrNull()
    }
    if (effect == null) {
        view.setRenderEffect(null)
        previewEffectStates.remove(view)
        return
    }
    view.setRenderEffect(effect)
    previewEffectStates[view] = PreviewEffectState(key, shader)
    if (shader != null) attachPreviewLayoutListener(view)
}

private fun buildAgslShader(view: PreviewView, recipe: EnhancementRecipe): RuntimeShader {
    val shader = RuntimeShader(AGSL_PREVIEW_SHADER)
    shader.setFloatUniform("resolution", view.width.coerceAtLeast(1).toFloat(), view.height.coerceAtLeast(1).toFloat())
    shader.setFloatUniform("exposure", recipe.exposureEv)
    shader.setFloatUniform("contrast", recipe.contrast)
    shader.setFloatUniform("highlights", recipe.highlights)
    shader.setFloatUniform("shadows", recipe.shadows)
    shader.setFloatUniform("temperature", recipe.temperature)
    shader.setFloatUniform("tint", recipe.tint)
    shader.setFloatUniform("saturation", recipe.saturation)
    shader.setFloatUniform("vibrance", recipe.vibrance)
    shader.setFloatUniform("dehaze", recipe.dehaze)
    shader.setFloatUniform("vignette", recipe.vignette)
    shader.setFloatUniform("monochrome", if (recipe.saturation <= -0.95f) 1f else 0f)
    return shader
}

private fun attachPreviewLayoutListener(view: PreviewView) {
    if (previewLayoutListeners.containsKey(view)) return
    val listener = View.OnLayoutChangeListener { v, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom ->
        val newW = right - left
        val newH = bottom - top
        if (newW > 0 && newH > 0 && (newW != oldRight - oldLeft || newH != oldBottom - oldTop)) {
            val shader = previewEffectStates[v as? PreviewView ?: return@OnLayoutChangeListener]?.shader
            if (shader != null) {
                runCatching { shader.setFloatUniform("resolution", newW.toFloat(), newH.toFloat()) }
                v.invalidate()
            }
        }
    }
    previewLayoutListeners[view] = listener
    view.addOnLayoutChangeListener(listener)
}
