package br.com.camera.app.processing

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.media.Image
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import java.io.File
import java.nio.ByteBuffer

/** Encodes a sequence of JPEG stills into an H.264 MP4 timelapse (no native libs). */
object TimelapseEncoder {
    fun encode(frames: List<File>, outFile: File, width: Int = 1280, height: Int = 720, fps: Int = 15): Boolean {
        if (frames.isEmpty()) return false
        val mime = MediaFormat.MIMETYPE_VIDEO_AVC
        val format = MediaFormat.createVideoFormat(mime, width, height).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)
            setInteger(MediaFormat.KEY_BIT_RATE, 8_000_000)
            setInteger(MediaFormat.KEY_FRAME_RATE, fps)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
        }
        var codec: MediaCodec? = null
        var muxer: MediaMuxer? = null
        var target: Bitmap? = null
        var muxerStarted = false
        var muxerStopped = false
        var success = false
        try {
            val encoder: MediaCodec = runCatching { MediaCodec.createEncoderByType(mime) }.getOrNull()
                ?: return false
            codec = encoder
            encoder.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            encoder.start()
            val createdMuxer: MediaMuxer? = runCatching {
                MediaMuxer(outFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            }.getOrNull()
            if (createdMuxer == null) return false
            muxer = createdMuxer
            val outputMuxer = createdMuxer
            var track = -1
            val info = MediaCodec.BufferInfo()
            var ptsFrame = 0
            val frameUs = 1_000_000L / fps.coerceAtLeast(1)
            val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)
            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            target = bitmap
            val canvas = Canvas(bitmap)
            var queuedFrames = 0

            fun drain(endOfStream: Boolean): Boolean {
                while (true) {
                    val outIdx = encoder.dequeueOutputBuffer(info, if (endOfStream) 10_000L else 0L)
                    when {
                        outIdx == MediaCodec.INFO_TRY_AGAIN_LATER -> return false
                        outIdx == MediaCodec.INFO_OUTPUT_BUFFERS_CHANGED -> Unit
                        outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            if (!muxerStarted) {
                                track = outputMuxer.addTrack(encoder.outputFormat)
                                if (track < 0) throw IllegalStateException("Track de vídeo inválida")
                                outputMuxer.start()
                                muxerStarted = true
                            }
                        }
                        outIdx >= 0 -> {
                            val buf = encoder.getOutputBuffer(outIdx)
                            if (buf != null) {
                                if (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0) info.size = 0
                                if (info.size > 0 && muxerStarted) {
                                    buf.position(info.offset)
                                    buf.limit(info.offset + info.size)
                                    outputMuxer.writeSampleData(track, buf, info)
                                }
                            }
                            val eos = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                            encoder.releaseOutputBuffer(outIdx, false)
                            if (eos) return true
                        }
                        else -> return false
                    }
                }
            }

            fun queueFrame(frame: Bitmap?, eos: Boolean) {
                while (true) {
                    val inIdx = encoder.dequeueInputBuffer(10_000L)
                    if (inIdx >= 0) {
                        if (eos) {
                            encoder.queueInputBuffer(inIdx, 0, 0, ptsFrame * frameUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        } else {
                            val source = frame!!
                            val img: Image? = encoder.getInputImage(inIdx)
                            val queued = if (img != null) {
                                writeYuv(img, source)
                                true
                            } else {
                                val buf = encoder.getInputBuffer(inIdx)
                                buf != null && writeYuv420Buffer(buf, source, width, height)
                            }
                            if (!queued) throw IllegalStateException("Buffer de entrada indisponível")
                            encoder.queueInputBuffer(inIdx, 0, width * height * 3 / 2, ptsFrame * frameUs, 0)
                            ptsFrame++
                            queuedFrames++
                        }
                        return
                    }
                    drain(false)
                }
            }

            for (file in frames) {
                canvas.drawColor(Color.BLACK)
                val bmp = android.graphics.BitmapFactory.decodeFile(file.absolutePath) ?: continue
                val scale = maxOf(width.toFloat() / bmp.width, height.toFloat() / bmp.height)
                val dw = (bmp.width * scale).toInt(); val dh = (bmp.height * scale).toInt()
                val left = (width - dw) / 2; val top = (height - dh) / 2
                canvas.drawBitmap(bmp, null, Rect(left, top, left + dw, top + dh), paint)
                bmp.recycle()
                queueFrame(bitmap, false)
                drain(false)
            }
            if (queuedFrames == 0) return false
            queueFrame(null, true)
            val eosDeadline = System.currentTimeMillis() + 10_000L
            while (!drain(true)) {
                if (System.currentTimeMillis() >= eosDeadline) return false
            }
            if (!muxerStarted) return false
            outputMuxer.stop()
            muxerStopped = true
            success = true
            return true
        } catch (_: Throwable) {
            return false
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            if (muxerStarted && !muxerStopped) runCatching { muxer?.stop() }
            runCatching { muxer?.release() }
            target?.recycle()
            if (!success) runCatching { outFile.delete() }
        }
    }

    private fun writeYuv(image: Image, bitmap: Bitmap) {
        val w = image.width; val h = image.height
        val argb = IntArray(w * h)
        bitmap.getPixels(argb, 0, w, 0, 0, w, h)
        val yPlane = image.planes[0]; val uPlane = image.planes[1]; val vPlane = image.planes[2]
        val yBuf = yPlane.buffer; val uBuf = uPlane.buffer; val vBuf = vPlane.buffer
        val yBase = yBuf.position(); val uBase = uBuf.position(); val vBase = vBuf.position()
        val yLimit = yBuf.limit(); val uLimit = uBuf.limit(); val vLimit = vBuf.limit()
        val yStride = yPlane.rowStride; val yPix = yPlane.pixelStride
        val uRow = uPlane.rowStride; val uPix = uPlane.pixelStride
        val vRow = vPlane.rowStride; val vPix = vPlane.pixelStride
        for (j in 0 until h) {
            for (i in 0 until w) {
                val p = argb[j * w + i]
                val r = (p shr 16) and 0xFF; val g = (p shr 8) and 0xFF; val b = p and 0xFF
                val y = ((66 * r + 129 * g + 25 * b + 128) shr 8) + 16
                val yi = yBase + j * yStride + i * yPix
                if (yi < yLimit) yBuf.put(yi, y.coerceIn(0, 255).toByte())
                if (j % 2 == 0 && i % 2 == 0) {
                    val u = ((-38 * r - 74 * g + 112 * b + 128) shr 8) + 128
                    val v = ((112 * r - 94 * g - 18 * b + 128) shr 8) + 128
                    val cj = j / 2; val ci = i / 2
                    val ui = uBase + cj * uRow + ci * uPix
                    if (ui < uLimit) uBuf.put(ui, u.coerceIn(0, 255).toByte())
                    val vi = vBase + cj * vRow + ci * vPix
                    if (vi < vLimit) vBuf.put(vi, v.coerceIn(0, 255).toByte())
                }
            }
        }
    }

    private fun writeYuv420Buffer(buffer: ByteBuffer, bitmap: Bitmap, width: Int, height: Int): Boolean {
        val w = width; val h = height
        val chromaSize = (w / 2) * (h / 2)
        val required = w * h + chromaSize * 2
        if (buffer.capacity() < required) return false
        val argb = IntArray(w * h)
        bitmap.getPixels(argb, 0, w, 0, 0, w, h)
        buffer.clear()
        val cw = w / 2
        val uOffset = w * h
        val vOffset = uOffset + chromaSize
        for (j in 0 until h) {
            for (i in 0 until w) {
                val p = argb[j * w + i]
                val r = (p shr 16) and 0xFF; val g = (p shr 8) and 0xFF; val b = p and 0xFF
                val y = (((66 * r + 129 * g + 25 * b + 128) shr 8) + 16).coerceIn(0, 255)
                buffer.put(j * w + i, y.toByte())
                if (j % 2 == 0 && i % 2 == 0) {
                    val u = ((((-38 * r - 74 * g + 112 * b + 128) shr 8) + 128).coerceIn(0, 255))
                    val v = ((((112 * r - 94 * g - 18 * b + 128) shr 8) + 128).coerceIn(0, 255))
                    val ci = (j / 2) * cw + (i / 2)
                    buffer.put(uOffset + ci, u.toByte())
                    buffer.put(vOffset + ci, v.toByte())
                }
            }
        }
        buffer.position(0)
        buffer.limit(required)
        return true
    }
}
