package br.com.camera.app.processing

import android.graphics.Bitmap
import android.graphics.ColorSpace

enum class ColorProfile(val label: String) {
    SRGB("sRGB"),
    DISPLAY_P3("Display P3")
}

object ColorProfileApplier {
    private val SRGB_SPACE: ColorSpace = ColorSpace.get(ColorSpace.Named.SRGB)
    private val P3_SPACE: ColorSpace = ColorSpace.get(ColorSpace.Named.DISPLAY_P3)

    fun apply(bitmap: Bitmap, profile: ColorProfile): Bitmap {
        var converted: Bitmap? = null
        return runCatching {
            val targetSpace = when (profile) {
                ColorProfile.SRGB -> SRGB_SPACE
                ColorProfile.DISPLAY_P3 -> P3_SPACE
            }
            val sourceSpace = bitmap.colorSpace
            val sourceIsP3 = sourceSpace?.id == P3_SPACE.id
            val sourceIsSrgb = sourceSpace == null || sourceSpace.id == SRGB_SPACE.id
            if (!sourceIsP3 && !sourceIsSrgb) return@runCatching bitmap

            val sourceProfile = if (sourceIsP3) ColorProfile.DISPLAY_P3 else ColorProfile.SRGB
            if (sourceProfile == profile) {
                if (sourceSpace == null) {
                    val assignable = if (bitmap.config == Bitmap.Config.ARGB_8888 && bitmap.isMutable) {
                        bitmap
                    } else {
                        bitmap.copy(Bitmap.Config.ARGB_8888, true)
                    }
                    assignable.setColorSpace(targetSpace)
                    return@runCatching assignable
                }
                return@runCatching bitmap
            }

            val width = bitmap.width
            val height = bitmap.height
            val toP3 = profile == ColorProfile.DISPLAY_P3
            val out = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            converted = out
            val row = IntArray(width)
            val rgb = FloatArray(3)
            for (y in 0 until height) {
                bitmap.getPixels(row, 0, width, 0, y, width, 1)
                for (x in 0 until width) {
                    val p = row[x]
                    val alpha = (p ushr 24) and 0xFF
                    val r = ((p shr 16) and 0xFF) / 255f
                    val g = ((p shr 8) and 0xFF) / 255f
                    val b = (p and 0xFF) / 255f
                    ColorSpaceMath.convertEncoded(r, g, b, toP3, rgb)
                    val ro = (rgb[0] * 255f + 0.5f).toInt().coerceIn(0, 255)
                    val go = (rgb[1] * 255f + 0.5f).toInt().coerceIn(0, 255)
                    val bo = (rgb[2] * 255f + 0.5f).toInt().coerceIn(0, 255)
                    row[x] = (alpha shl 24) or (ro shl 16) or (go shl 8) or bo
                }
                out.setPixels(row, 0, width, 0, y, width, 1)
            }
            out.setColorSpace(targetSpace)
            out
        }.getOrElse {
            converted?.recycle()
            bitmap
        }
    }
}
