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
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Re-encodes a recorded H.264 MP4 to HEVC/H.265 using the platform encoder (no native libs). */
object HevcTranscoder {
    fun transcodeToGallery(context: Context, inputUri: Uri, fallbackName: String): Uri? {
        val tmp = File(context.cacheDir, "hevc_${System.currentTimeMillis()}.mp4")
        var insertedUri: Uri? = null
        return try {
            if (!transcode(context, inputUri, tmp)) return null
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
                resolver.update(
                    outUri,
                    ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) },
                    null,
                    null
                )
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
        val extractor = MediaExtractor()
        val pfd = context.contentResolver.openFileDescriptor(inputUri, "r") ?: return false
        try {
            pfd.use { extractor.setDataSource(it.fileDescriptor) }
        } catch (_: Throwable) { pfd.close(); return false }
        var videoTrack = -1; var audioTrackIndex = -1
        var videoFormat: MediaFormat? = null; var audioFormat: MediaFormat? = null
        for (i in 0 until extractor.trackCount) {
            val f = extractor.getTrackFormat(i)
            val mime = f.getString(MediaFormat.KEY_MIME) ?: continue
            if (mime.startsWith("video/") && videoTrack < 0) { videoTrack = i; videoFormat = f }
            else if (mime.startsWith("audio/") && audioTrackIndex < 0) { audioTrackIndex = i; audioFormat = f }
        }
        val vFormat = videoFormat ?: run { extractor.release(); return false }
        val width = vFormat.getInteger(MediaFormat.KEY_WIDTH)
        val height = vFormat.getInteger(MediaFormat.KEY_HEIGHT)
        val srcMime = vFormat.getString(MediaFormat.KEY_MIME) ?: "video/avc"
        val srcBitrate = if (vFormat.containsKey(MediaFormat.KEY_BIT_RATE)) vFormat.getInteger(MediaFormat.KEY_BIT_RATE) else 20_000_000
        val frameRate = if (vFormat.containsKey(MediaFormat.KEY_FRAME_RATE)) vFormat.getInteger(MediaFormat.KEY_FRAME_RATE).coerceIn(15, 60) else 30

        val encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_HEVC)
        val encFormat = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_HEVC, width, height).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
            setInteger(MediaFormat.KEY_BIT_RATE, (srcBitrate * 0.8).toInt().coerceAtLeast(5_000_000))
            setInteger(MediaFormat.KEY_FRAME_RATE, frameRate)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
        }
        encoder.configure(encFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        val surface = encoder.createInputSurface()
        encoder.start()

        val decoder = MediaCodec.createDecoderByType(srcMime)
        extractor.selectTrack(videoTrack)
        decoder.configure(vFormat, surface, null, 0)
        decoder.start()

        val muxer = MediaMuxer(outFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        runCatching { if (vFormat.containsKey(MediaFormat.KEY_ROTATION)) muxer.setOrientationHint(vFormat.getInteger(MediaFormat.KEY_ROTATION)) }
        var muxVideoTrack = -1; var muxAudioTrack = -1; var muxerStarted = false
        val encInfo = MediaCodec.BufferInfo(); val decInfo = MediaCodec.BufferInfo()
        var inputDone = false; var decoderDone = false; var encoderEosSignaled = false; var encoderDone = false
        val startedAtMs = System.currentTimeMillis()
        var lastProgressMs = startedAtMs
        val stallTimeoutMs = 8_000L
        val maxWallClockMs = 30 * 60_000L
        var idle = false
        try {
            while (!encoderDone) {
                val now = System.currentTimeMillis()
                if (now - lastProgressMs > stallTimeoutMs || now - startedAtMs > maxWallClockMs) break
                var progressed = false
                val idleTimeoutUs = if (idle) 5_000L else 0L
                if (!inputDone) {
                    val inIdx = decoder.dequeueInputBuffer(idleTimeoutUs)
                    if (inIdx >= 0) {
                        val buf = decoder.getInputBuffer(inIdx)
                        if (buf != null) {
                            val size = extractor.readSampleData(buf, 0)
                            if (size < 0) {
                                decoder.queueInputBuffer(inIdx, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                inputDone = true
                            } else {
                                decoder.queueInputBuffer(inIdx, 0, size, extractor.sampleTime.coerceAtLeast(0), 0)
                                extractor.advance()
                            }
                            progressed = true
                        }
                    }
                }
                while (true) {
                    val o = decoder.dequeueOutputBuffer(decInfo, 0)
                    if (o >= 0) {
                        decoder.releaseOutputBuffer(o, true)
                        if (decInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) decoderDone = true
                        progressed = true
                    } else if (o == MediaCodec.INFO_TRY_AGAIN_LATER) break
                }
                while (true) {
                    val o = encoder.dequeueOutputBuffer(encInfo, if (idle && !progressed) idleTimeoutUs else 0L)
                    when {
                        o == MediaCodec.INFO_TRY_AGAIN_LATER -> break
                        o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            if (!muxerStarted) {
                                muxVideoTrack = muxer.addTrack(encoder.outputFormat)
                                if (audioFormat != null) runCatching { muxAudioTrack = muxer.addTrack(audioFormat) }
                                muxer.start(); muxerStarted = true
                            }
                            progressed = true
                        }
                        o >= 0 -> {
                            val buf = encoder.getOutputBuffer(o)
                            if (buf != null) {
                                if (encInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0) encInfo.size = 0
                                if (encInfo.size > 0 && muxerStarted) {
                                    buf.position(encInfo.offset); buf.limit(encInfo.offset + encInfo.size)
                                    muxer.writeSampleData(muxVideoTrack, buf, encInfo)
                                }
                            }
                            encoder.releaseOutputBuffer(o, false)
                            progressed = true
                            if (encInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) { encoderDone = true; break }
                        }
                    }
                }
                if (decoderDone && !encoderEosSignaled) {
                    encoder.signalEndOfInputStream(); encoderEosSignaled = true
                    progressed = true
                }
                if (progressed) lastProgressMs = System.currentTimeMillis()
                idle = !progressed
            }
            if (!encoderDone || !muxerStarted) return false

            // Copy audio samples untouched.
            if (audioTrackIndex >= 0 && muxAudioTrack >= 0) {
                val aExt = MediaExtractor()
                val pfd2 = context.contentResolver.openFileDescriptor(inputUri, "r")
                if (pfd2 != null) {
                    pfd2.use { aExt.setDataSource(it.fileDescriptor) }
                    aExt.selectTrack(audioTrackIndex)
                    aExt.seekTo(0, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
                    val buf = java.nio.ByteBuffer.allocate(256 * 1024)
                    val ai = MediaCodec.BufferInfo()
                    while (true) {
                        val size = aExt.readSampleData(buf, 0)
                        if (size < 0) break
                        ai.set(0, size, aExt.sampleTime.coerceAtLeast(0), if (aExt.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0)
                        muxer.writeSampleData(muxAudioTrack, buf, ai)
                        aExt.advance()
                    }
                    aExt.release()
                }
            }
            return true
        } finally {
            runCatching { decoder.stop() }; runCatching { decoder.release() }
            runCatching { encoder.stop() }; runCatching { encoder.release() }
            runCatching { surface.release() }
            runCatching { muxer.stop() }; runCatching { muxer.release() }
            runCatching { extractor.release() }
        }
    }
}
