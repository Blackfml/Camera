package br.com.camera.app.processing

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Detects a sharp hand clap (short high-energy transient) to trigger hands-free capture. */
class HandsFreeClapDetector(
    private val context: Context,
    private val scope: CoroutineScope,
    private val onClap: () -> Unit
) {
    private class Session {
        @Volatile var stopped = false
        @Volatile var record: AudioRecord? = null
        @Volatile var job: Job? = null
    }

    private val lock = Any()
    private var session: Session? = null

    fun start() {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return
        val s = Session()
        synchronized(lock) {
            if (session != null) return
            session = s
        }
        val job = scope.launch(Dispatchers.IO) { runDetector(s) }
        synchronized(lock) {
            if (session === s && !s.stopped) s.job = job else job.cancel()
        }
    }

    private suspend fun runDetector(s: Session) {
        var record: AudioRecord? = null
        try {
            val rate = 16000
            val min = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
                .let { if (it > 0) it.coerceAtLeast(2048) else 2048 }
            val rec = runCatching {
                AudioRecord(MediaRecorder.AudioSource.MIC, rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, min * 2)
            }.getOrNull() ?: return
            record = rec
            if (rec.state != AudioRecord.STATE_INITIALIZED) return
            synchronized(lock) {
                if (s.stopped) return
                s.record = rec
            }
            if (s.stopped) return
            val buf = ShortArray(min)
            var lastClap = 0L
            var quietSince = System.currentTimeMillis()
            rec.startRecording()
            while (!s.stopped && currentCoroutineContext().isActive) {
                val n = runCatching { rec.read(buf, 0, buf.size, AudioRecord.READ_NON_BLOCKING) }
                    .getOrDefault(AudioRecord.ERROR_INVALID_OPERATION)
                if (n <= 0) {
                    if (s.stopped) break
                    if (rec.recordingState != AudioRecord.RECORDSTATE_RECORDING) break
                    delay(5L)
                    continue
                }
                var peak = 0
                var sum = 0L
                for (i in 0 until n) {
                    val v = kotlin.math.abs(buf[i].toInt())
                    if (v > peak) peak = v
                    sum += v.toLong() * v
                }
                val rms = kotlin.math.sqrt(sum.toDouble() / n)
                val now = System.currentTimeMillis()
                if (rms < 1200) quietSince = now
                val sharp = peak > 24000 && now - quietSince >= 220 && now - lastClap > 1400
                if (sharp) {
                    lastClap = now
                    withContext(Dispatchers.Main) { if (!s.stopped) onClap() }
                }
            }
        } finally {
            val r = record
            synchronized(lock) {
                if (s.record === r) s.record = null
                if (session === s) session = null
            }
            if (r != null) {
                runCatching { r.stop() }
                runCatching { r.release() }
            }
            s.job = null
        }
    }

    fun stop() {
        val rec: AudioRecord?
        val job: Job?
        synchronized(lock) {
            val s = session ?: return
            s.stopped = true
            session = null
            rec = s.record
            job = s.job
        }
        runCatching { rec?.stop() }
        job?.cancel()
    }
}
