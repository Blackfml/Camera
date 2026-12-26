package br.com.camera.app.processing

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin

data class GeometrySpec(
    val cropRatio: Float? = null,
    val quarterTurns: Int = 0,
    val flipHorizontal: Boolean = false,
    val verticalKeystone: Float = 0f,
    val rotationDegrees: Float = 0f
)

object GeometryEditor {
    fun croppedSize(w: Int, h: Int, ratio: Float): Pair<Int, Int> {
        if (ratio <= 0f) return w to h
        return if (w.toFloat() / h > ratio) (h * ratio).roundToInt() to h else w to (w / ratio).roundToInt()
    }

    fun clampKeystone(value: Float): Float = value.coerceIn(-0.4f, 0.4f)

    fun apply(source: Bitmap, spec: GeometrySpec): Bitmap {
        var bmp = source
        fun replaceWith(next: Bitmap) {
            if (next !== bmp) {
                if (bmp !== source) bmp.recycle()
                bmp = next
            }
        }
        val turns = ((spec.quarterTurns % 4) + 4) % 4
        if (turns != 0) {
            val m = Matrix().apply { postRotate(turns * 90f) }
            replaceWith(Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true))
        }
        if (spec.flipHorizontal) {
            val m = Matrix().apply { postScale(-1f, 1f) }
            replaceWith(Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true))
        }
        val extraRotation = spec.rotationDegrees
        if (abs(extraRotation) > 0.01f) {
            val w = bmp.width.toFloat()
            val h = bmp.height.toFloat()
            val rad = Math.toRadians(extraRotation.toDouble())
            val c = abs(cos(rad)).toFloat()
            val s = abs(sin(rad)).toFloat()
            // Scale to cover the original frame so straightening never leaves empty corners.
            val scale = max(w / (w * c + h * s), h / (w * s + h * c)).coerceAtLeast(1f)
            val matrix = Matrix().apply {
                postTranslate(-w / 2f, -h / 2f)
                postRotate(extraRotation)
                postScale(scale, scale)
                postTranslate(w / 2f, h / 2f)
            }
            val out = Bitmap.createBitmap(bmp.width, bmp.height, Bitmap.Config.ARGB_8888)
            Canvas(out).drawBitmap(bmp, matrix, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
            replaceWith(out)
        }
        val k = spec.verticalKeystone.coerceIn(-0.4f, 0.4f)
        if (abs(k) > 0.001f) {
            val w = bmp.width.toFloat(); val h = bmp.height.toFloat()
            val inset = k * w * 0.25f
            val src = floatArrayOf(0f, 0f, w, 0f, w, h, 0f, h)
            // Positive keystone narrows the top edge; negative narrows the bottom edge.
            val topInset = if (k > 0) inset else 0f
            val bottomInset = if (k < 0) -inset else 0f
            val dst = floatArrayOf(topInset, 0f, w - topInset, 0f, w - bottomInset, h, bottomInset, h)
            val m = Matrix()
            if (m.setPolyToPoly(src, 0, dst, 0, 4)) {
                val out = Bitmap.createBitmap(bmp.width, bmp.height, Bitmap.Config.ARGB_8888)
                Canvas(out).drawBitmap(bmp, m, Paint(Paint.FILTER_BITMAP_FLAG))
                replaceWith(out)
            }
        }
        val ratio = spec.cropRatio
        if (ratio != null && ratio > 0f) {
            val w = bmp.width; val h = bmp.height
            val (targetW, targetH) = croppedSize(w, h, ratio)
            val cw = targetW.coerceIn(1, w); val ch = targetH.coerceIn(1, h)
            val left = (w - cw) / 2; val top = (h - ch) / 2
            if (cw != w || ch != h) {
                replaceWith(Bitmap.createBitmap(bmp, left, top, cw, ch))
            }
        }
        return bmp
    }
}
