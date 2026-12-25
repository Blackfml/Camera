package br.com.camera.app.processing

import android.graphics.Bitmap
import android.graphics.ColorSpace

enum class ColorProfile(val label: String) {
    SRGB("sRGB"),
    DISPLAY_P3("Display P3")
}

object ColorProfileApplier {
    fun apply(bitmap: Bitmap, profile: ColorProfile): Bitmap {
        return runCatching<Bitmap> {
            val named = when (profile) {
                ColorProfile.SRGB -> ColorSpace.Named.SRGB
                ColorProfile.DISPLAY_P3 -> ColorSpace.Named.DISPLAY_P3
            }
            if (bitmap.config == Bitmap.Config.ARGB_8888) {
                bitmap.setColorSpace(ColorSpace.get(named))
                bitmap
            } else {
                val copy = bitmap.copy(Bitmap.Config.ARGB_8888, true)
                copy.setColorSpace(ColorSpace.get(named))
                copy
            }
        }.getOrDefault(bitmap)
    }
}
