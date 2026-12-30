package br.com.camera.app.processing

import kotlin.math.pow

internal object ColorSpaceMath {
    private val SRGB_TO_P3 = floatArrayOf(
        0.8224621f, 0.1775380f, 0.0f,
        0.0331941f, 0.9668058f, 0.0f,
        0.0170827f, 0.0723974f, 0.9105199f
    )

    private val P3_TO_SRGB = floatArrayOf(
        1.2249401f, -0.2249404f, 0.0f,
        -0.0420569f, 1.0420571f, 0.0f,
        -0.0196376f, -0.0786361f, 1.0982735f
    )

    internal fun srgbToLinear(v: Float): Float {
        val c = v.coerceIn(0f, 1f)
        return if (c <= 0.04045f) c / 12.92f
        else ((c + 0.055f) / 1.055f).pow(2.4f)
    }

    internal fun linearToSrgb(v: Float): Float {
        val c = v.coerceIn(0f, 1f)
        return if (c <= 0.0031308f) c * 12.92f
        else 1.055f * c.pow(1f / 2.4f) - 0.055f
    }

    private const val LUT_STEPS = 8192
    private val ENCODED_TO_LINEAR = FloatArray(256) { i -> srgbToLinear(i / 255f) }
    private val LINEAR_TO_ENCODED = FloatArray(LUT_STEPS + 1) { i ->
        linearToSrgb(i.toFloat() / LUT_STEPS)
    }

    private fun encodedIndex(v: Float): Int =
        (v.coerceIn(0f, 1f) * 255f + 0.5f).toInt().coerceIn(0, 255)

    private fun linearIndex(v: Float): Int =
        (v.coerceIn(0f, 1f) * LUT_STEPS + 0.5f).toInt().coerceIn(0, LUT_STEPS)

    fun convertEncoded(
        r: Float,
        g: Float,
        b: Float,
        toP3: Boolean,
        out: FloatArray = FloatArray(3)
    ): FloatArray {
        val lr = ENCODED_TO_LINEAR[encodedIndex(r)]
        val lg = ENCODED_TO_LINEAR[encodedIndex(g)]
        val lb = ENCODED_TO_LINEAR[encodedIndex(b)]
        val m = if (toP3) SRGB_TO_P3 else P3_TO_SRGB
        val or = m[0] * lr + m[1] * lg + m[2] * lb
        val og = m[3] * lr + m[4] * lg + m[5] * lb
        val ob = m[6] * lr + m[7] * lg + m[8] * lb
        out[0] = LINEAR_TO_ENCODED[linearIndex(or)]
        out[1] = LINEAR_TO_ENCODED[linearIndex(og)]
        out[2] = LINEAR_TO_ENCODED[linearIndex(ob)]
        return out
    }
}
