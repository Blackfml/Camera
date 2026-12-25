package br.com.camera.app.processing

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface

/** Builds before/after and social-ready comparison collages without external SDKs. */
object CollageExporter {
    fun beforeAfter(before: Bitmap, after: Bitmap, labelBefore: String = "ANTES", labelAfter: String = "DEPOIS"): Bitmap {
        val gap = 16
        val h = maxOf(before.height, after.height).coerceAtMost(2048)
        val bw = (before.width.toFloat() * h / before.height).toInt().coerceAtLeast(1)
        val aw = (after.width.toFloat() * h / after.height).toInt().coerceAtLeast(1)
        val out = Bitmap.createBitmap(bw + aw + gap, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(out); c.drawColor(Color.BLACK)
        c.drawBitmap(before, null, Rect(0, 0, bw, h), Paint(Paint.FILTER_BITMAP_FLAG))
        c.drawBitmap(after, null, Rect(bw + gap, 0, bw + gap + aw, h), Paint(Paint.FILTER_BITMAP_FLAG))
        val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = (h * 0.035f).coerceIn(18f, 54f); typeface = Typeface.DEFAULT_BOLD; setShadowLayer(4f, 0f, 2f, Color.BLACK) }
        val pad = h * 0.02f
        c.drawText(labelBefore, pad, pad + tp.textSize, tp)
        c.drawText(labelAfter, bw + gap + pad, pad + tp.textSize, tp)
        return out
    }
}
