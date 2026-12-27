package br.com.camera.app.processing

import kotlin.math.abs
import kotlin.math.min

internal object FipFusionMath {
    fun fusePixel(
        pix: IntArray,
        n: Int,
        gain: FloatArray,
        center: FloatArray,
        normGamma: FloatArray,
        gateType: IntArray,
        scratch: FloatArray
    ): Float {
        val p0 = pix[0]
        val baseGamma = ((p0 shr 16) and 0xFF) * 0.299f +
            ((p0 shr 8) and 0xFF) * 0.587f +
            (p0 and 0xFF) * 0.114f
        val baseOwn = baseGamma / 255f
        var sr = 0f
        var sg = 0f
        var sb = 0f
        var sw = 0f
        for (i in 0 until n) {
            val p = pix[i]
            val r8 = (p shr 16) and 0xFF
            val g8 = (p shr 8) and 0xFF
            val b8 = p and 0xFF
            val own = (r8 * 0.299f + g8 * 0.587f + b8 * 0.114f) / 255f
            val d = abs(own - center[i])
            val wShape = (1f - d * 1.5f).coerceAtLeast(0f)
            val well = wShape * wShape + 0.025f
            val w: Float
            if (i == 0) {
                w = well + 0.025f
            } else {
                val gate = when (gateType[i]) {
                    1 -> FipToneMath.smoothstep(0.55f, 0.90f, baseOwn)
                    2 -> 1f - FipToneMath.smoothstep(0.30f, 0.58f, baseOwn)
                    else -> 1f
                }
                val sceneGamma = min(1f, own * normGamma[i])
                val diff = abs(sceneGamma - baseOwn)
                val ghost = 1f / (1f + (diff * 9f) * (diff * 9f))
                w = well * gate * ghost + (if (gate > 0.01f) 0.0015f else 0.0002f)
            }
            sr += FrameFusionMath.SRGB8_TO_LINEAR_LUT[r8] * gain[i] * w
            sg += FrameFusionMath.SRGB8_TO_LINEAR_LUT[g8] * gain[i] * w
            sb += FrameFusionMath.SRGB8_TO_LINEAR_LUT[b8] * gain[i] * w
            sw += w
        }
        val inv = if (sw > 1e-7f) 1f / sw else 0f
        val r = sr * inv
        val g = sg * inv
        val b = sb * inv
        scratch[0] = r
        scratch[1] = g
        scratch[2] = b
        return 0.2126f * r + 0.7152f * g + 0.0722f * b
    }
}
