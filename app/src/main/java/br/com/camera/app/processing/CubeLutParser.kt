package br.com.camera.app.processing

import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

data class CubeLut(
    val title: String,
    val size: Int,
    val is3D: Boolean,
    val r: FloatArray,
    val g: FloatArray,
    val b: FloatArray
)

object CubeLutParser {
    fun parse(text: String): CubeLut {
        var title = "LUT"
        var size3d = 0
        var size1d = 0
        val values = mutableListOf<Float>()
        for (raw in text.lineSequence()) {
            val line = raw.substringBefore('#').trim()
            if (line.isEmpty()) continue
            val up = line.uppercase()
            when {
                up.startsWith("TITLE") -> title = line.substringAfter("TITLE").trim().trim('"')
                up.startsWith("LUT_3D_SIZE") -> size3d = line.split(Regex("\\s+")).getOrNull(1)?.toIntOrNull() ?: 0
                up.startsWith("LUT_1D_SIZE") -> size1d = line.split(Regex("\\s+")).getOrNull(1)?.toIntOrNull() ?: 0
                up.startsWith("DOMAIN_") || up.startsWith("LUT_") -> Unit
                else -> {
                    val parts = line.split(Regex("\\s+"))
                    if (parts.size >= 3) {
                        val r = parts[0].toFloatOrNull()
                        val g = parts[1].toFloatOrNull()
                        val b = parts[2].toFloatOrNull()
                        if (r != null && g != null && b != null) { values.add(r); values.add(g); values.add(b) }
                    }
                }
            }
        }
        val is3d = size3d > 0
        val size = if (is3d) size3d else size1d
        require(size in 1..64) { "LUT size inválido (use 1..64)" }
        val expected = if (is3d) size * size * size else size
        require(values.size >= expected * 3) { "LUT incompleta: esperado ${expected * 3}, encontrado ${values.size}" }
        val r = FloatArray(expected) { values[it * 3] }
        val g = FloatArray(expected) { values[it * 3 + 1] }
        val b = FloatArray(expected) { values[it * 3 + 2] }
        return CubeLut(title, size, is3d, r, g, b)
    }

    fun apply(lut: CubeLut, r: Float, g: Float, b: Float): FloatArray {
        val rr = r.coerceIn(0f, 1f); val gg = g.coerceIn(0f, 1f); val bb = b.coerceIn(0f, 1f)
        return if (!lut.is3D) {
            fun idx(c: Float, arr: FloatArray): Float {
                val x = c.coerceIn(0f, 1f) * (lut.size - 1)
                val a = x.toInt().coerceIn(0, lut.size - 1); val bb2 = min(a + 1, lut.size - 1); val ff = x - a
                return arr[a] * (1 - ff) + arr[bb2] * ff
            }
            floatArrayOf(idx(rr, lut.r), idx(gg, lut.g), idx(bb, lut.b))
        } else {
            val n = lut.size
            val x = rr * (n - 1); val y = gg * (n - 1); val z = bb * (n - 1)
            val x0 = x.toInt().coerceIn(0, n - 1); val y0 = y.toInt().coerceIn(0, n - 1); val z0 = z.toInt().coerceIn(0, n - 1)
            val x1 = min(x0 + 1, n - 1); val y1 = min(y0 + 1, n - 1); val z1 = min(z0 + 1, n - 1)
            val fx = x - x0; val fy = y - y0; val fz = z - z0
            fun at(arr: FloatArray, xi: Int, yi: Int, zi: Int): Float =
                arr[xi + yi * n + zi * n * n]
            fun tri(arr: FloatArray): Float {
                val c00 = at(arr, x0, y0, z0) * (1 - fx) + at(arr, x1, y0, z0) * fx
                val c10 = at(arr, x0, y1, z0) * (1 - fx) + at(arr, x1, y1, z0) * fx
                val c01 = at(arr, x0, y0, z1) * (1 - fx) + at(arr, x1, y0, z1) * fx
                val c11 = at(arr, x0, y1, z1) * (1 - fx) + at(arr, x1, y1, z1) * fx
                val c0 = c00 * (1 - fy) + c10 * fy
                val c1 = c01 * (1 - fy) + c11 * fy
                return c0 * (1 - fz) + c1 * fz
            }
            floatArrayOf(tri(lut.r), tri(lut.g), tri(lut.b))
        }
    }
}
