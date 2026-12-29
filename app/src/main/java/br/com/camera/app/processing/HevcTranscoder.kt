package br.com.camera.app.processing

import android.content.ContentValues
import android.content.Context
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.view.Surface
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Re-encodes a recorded H.264 MP4 to HEVC/H.265 using the platform encoder (no native libs). */
object HevcTranscoder {
    fun transcodeToGallery(context: Context, inputUri: Uri, fallbackName: String): Uri? {
        val tmp = File(context.cacheDir, "hevc_${System.nanoTime()}.mp4")
        var insertedUri: Uri? = null
        return try {
            if (!transcode(context, inputUri, tmp)) return null
            if (!tmp.exists() || tmp.length() <= 0L) return null
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, fallbackName)
                put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/camera")
                    put(MediaStore.Video.Media.IS_PENDING, 1)
                }
            }
            val outUri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values) ?: return null
            insertedUri = outUri
            val copied = runCatching {
                resolver.openOutputStream(outUri)?.use { out ->
                    tmp.inputStream().use { it.copyTo(out) }
                } != null
            }.getOrDefault(false)
            if (!copied) {
                runCatching { resolver.delete(outUri, null, null) }
                insertedUri = null
                return null
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val updated = resolver.update(
                    outUri,
                    ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) },
                    null,
                    null
                )
                if (updated <= 0) {
                    runCatching { resolver.delete(outUri, null, null) }
                    insertedUri = null
                    return null
                }
            }
            insertedUri = null
            outUri
        } catch (_: Throwable) {
            insertedUri?.let { uri -> runCatching { context.contentResolver.delete(uri, null, null) } }
            null
        } finally {
            tmp.delete()
        }
    }

    private fun transcode(context: Context, inputUri: Uri, outFile: File): Boolean {
        var extractor: MediaExtractor? = null
        var encoder: MediaCodec? = null
        var decoder: MediaCodec? = null
        var surface: Surface? = null
        var muxer: MediaMuxer? = null
        var muxerStarted = false
        var muxerStopped = false
        var success = false
        try {
            val ext = MediaExtractor()
            extractor = ext
            val pfd = context.contentResolver.openFileDescriptor(inputUri, "r") ?: return false
            try {
                ext.setDataSource(pfd.fileDescriptor)
            } finally {
                runCatching { pfd.close() }
            }
            var videoTrack = -1; var audioTrackIndex = -1
            var videoFormat: MediaFormat? = null; var audioFormat: MediaFormat? = null
            for (i in 0 until ext.trackCount) {
                val f = ext.getTrackFormat(i)
                val mime = f.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("video/") && videoTrack < 0) { videoTrack = i; videoFormat = f }
                else if (mime.startsWith("audio/") && audioTrackIndex < 0) { audioTrackIndex = i; audioFormat = f }
            }
            val vFormat = videoFormat ?: return false
            if (videoTrack < 0) return false
            val width = vFormat.getInteger(MediaFormat.KEY_WIDTH)
            val height = vFormat.getInteger(MediaFormat.KEY_HEIGHT)
            val srcMime = vFormat.getString(MediaFormat.KEY_MIME) ?: "video/avc"
            val srcBitrate = if (vFormat.containsKey(MediaFormat.KEY_BIT_RATE)) vFormat.getInteger(MediaFormat.KEY_BIT_RATE) else 20_000_000
            val frameRate = if (vFormat.containsKey(MediaFormat.KEY_FRAME_RATE)) vFormat.getInteger(MediaFormat.KEY_FRAME_RATE).coerceIn(15, 60) else 30

            val createdEncoder: MediaCodec? = runCatching {
                MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_HEVC)
            }.getOrNull()
            if (createdEncoder == null) return false
            encoder = createdEncoder
            val encFormat = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_HEVC, width, height).apply {
                setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                setInteger(MediaFormat.KEY_BIT_RATE, (srcBitrate * 0.8).toInt().coerceAtLeast(5_000_000))
                setInteger(MediaFormat.KEY_FRAME_RATE, frameRate)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
            }
            createdEncoder.configure(encFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            val inputSurface = createdEncoder.createInputSurface()
            surface = inputSurface
            createdEncoder.start()

            val createdDecoder: MediaCodec? = runCatching {
                MediaCodec.createDecoderByType(srcMime)
            }.getOrNull()
            if (createdDecoder == null) return false
            decoder = createdDecoder
            ext.selectTrack(videoTrack)
            createdDecoder.configure(vFormat, inputSurface, null, 0)
            createdDecoder.start()

            val createdMuxer: MediaMuxer? = runCatching {
                MediaMuxer(outFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            }.getOrNull()
            if (createdMuxer == null) return false
            muxer = createdMuxer
            runCatching { if (vFormat.containsKey(MediaFormat.KEY_ROTATION)) createdMuxer.setOrientationHint(vFormat.getInteger(MediaFormat.KEY_ROTATION)) }
            var muxVideoTrack = -1; var muxAudioTrack = -1
            val encInfo = MediaCodec.BufferInfo(); val decInfo = MediaCodec.BufferInfo()
            var inputDone = false; var decoderDone = false; var encoderEosSignaled = false; var encoderDone = false
            val startedAtMs = System.currentTimeMillis()
            var lastProgressMs = startedAtMs
            val stallTimeoutMs = 8_000L
            val maxWallClockMs = 30 * 60_000L
            var idle = false
            while (!encoderDone) {
                val now = System.currentTimeMillis()
                if (now - lastProgressMs > stallTimeoutMs || now - startedAtMs > maxWallClockMs) break
                var progressed = false
                val idleTimeoutUs = if (idle) 5_000L else 0L
                if (!inputDone) {
                    val inIdx = createdDecoder.dequeueInputBuffer(idleTimeoutUs)
                    if (inIdx >= 0) {
                        val buf = createdDecoder.getInputBuffer(inIdx)
                        if (buf != null) {
                            val size = ext.readSampleData(buf, 0)
                            if (size < 0) {
                                createdDecoder.queueInputBuffer(inIdx, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                inputDone = true
                            } else {
                                createdDecoder.queueInputBuffer(inIdx, 0, size, ext.sampleTime.coerceAtLeast(0), 0)
                                ext.advance()
                            }
                            progressed = true
                        }
                    }
                }
                while (true) {
                    val o = createdDecoder.dequeueOutputBuffer(decInfo, 0)
                    if (o >= 0) {
                        createdDecoder.releaseOutputBuffer(o, true)
                        if (decInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) decoderDone = true
                        progressed = true
                    } else if (o == MediaCodec.INFO_TRY_AGAIN_LATER) break
                    else if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                        progressed = true
                        break
                    } else break
                }
                while (true) {
                    val o = createdEncoder.dequeueOutputBuffer(encInfo, if (idle && !progressed) idleTimeoutUs else 0L)
                    when {
                        o == MediaCodec.INFO_TRY_AGAIN_LATER -> break
                        o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            if (!muxerStarted) {
                                muxVideoTrack = createdMuxer.addTrack(createdEncoder.outputFormat)
                                if (muxVideoTrack < 0) throw IllegalStateException("Track de vídeo inválida")
                                if (audioTrackIndex >= 0) {
                                    audioFormat?.let { aFormat ->
                                        runCatching { muxAudioTrack = createdMuxer.addTrack(aFormat) }
                                    }
                                }
                                createdMuxer.start(); muxerStarted = true
                            }
                            progressed = true
                        }
                        o >= 0 -> {
                            val buf = createdEncoder.getOutputBuffer(o)
                            if (buf != null) {
                                if (encInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0) encInfo.size = 0
                                if (encInfo.size > 0 && muxerStarted) {
                                    buf.position(encInfo.offset); buf.limit(encInfo.offset + encInfo.size)
                                    createdMuxer.writeSampleData(muxVideoTrack, buf, encInfo)
                                }
                            }
                            createdEncoder.releaseOutputBuffer(o, false)
                            progressed = true
                            if (encInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) { encoderDone = true; break }
                        }
                        else -> break
                    }
                }
                if (decoderDone && !encoderEosSignaled) {
                    createdEncoder.signalEndOfInputStream(); encoderEosSignaled = true
                    progressed = true
                }
                if (progressed) lastProgressMs = System.currentTimeMillis()
                idle = !progressed
            }
            if (!encoderDone || !muxerStarted) return false

            if (audioTrackIndex >= 0 && muxAudioTrack >= 0) {
                val aExt = MediaExtractor()
                try {
                    val pfd2 = context.contentResolver.openFileDescriptor(inputUri, "r")
                    if (pfd2 != null) {
                        try {
                            aExt.setDataSource(pfd2.fileDescriptor)
                        } finally {
                            runCatching { pfd2.close() }
                        }
                        aExt.selectTrack(audioTrackIndex)
                        aExt.seekTo(0, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
                        val buf = java.nio.ByteBuffer.allocate(256 * 1024)
                        val ai = MediaCodec.BufferInfo()
                        while (true) {
                            val size = aExt.readSampleData(buf, 0)
                            if (size < 0) break
                            ai.set(0, size, aExt.sampleTime.coerceAtLeast(0), if (aExt.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0)
                            createdMuxer.writeSampleData(muxAudioTrack, buf, ai)
                            aExt.advance()
                        }
                    }
                } finally {
                    runCatching { aExt.release() }
                }
            }
            createdMuxer.stop()
            muxerStopped = true
            success = true
            return true
        } catch (_: Throwable) {
            return false
        } finally {
            runCatching { decoder?.stop() }
            runCatching { decoder?.release() }
            runCatching { encoder?.stop() }
            runCatching { encoder?.release() }
            runCatching { surface?.release() }
            if (muxerStarted && !muxerStopped) runCatching { muxer?.stop() }
            runCatching { muxer?.release() }
            runCatching { extractor?.release() }
            if (!success) runCatching { outFile.delete() }
        }
    }
}
