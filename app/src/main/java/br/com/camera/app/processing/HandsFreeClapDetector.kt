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
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** Detects a sharp hand clap (short high-energy transient) to trigger hands-free capture. */
class HandsFreeClapDetector(
    private val context: Context,
    private val scope: CoroutineScope,
    private val onClap: () -> Unit
) {
    private var job: Job? = null

    fun start() {
        if (job?.isActive == true) return
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return
        job = scope.launch(Dispatchers.IO) {
            val rate = 16000
            val min = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT).coerceAtLeast(2048)
            val record = runCatching {
                AudioRecord(MediaRecorder.AudioSource.MIC, rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, min * 2)
            }.getOrNull() ?: return@launch
            if (record.state != AudioRecord.STATE_INITIALIZED) { record.release(); return@launch }
            val buf = ShortArray(min)
            var lastClap = 0L
            var quietSince = System.currentTimeMillis()
            runCatching {
                record.startRecording()
                while (isActive) {
                    val n = record.read(buf, 0, buf.size)
                    if (n <= 0) continue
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
                        kotlinx.coroutines.withContext(Dispatchers.Main) { onClap() }
                    }
                }
            }
            runCatching { record.stop() }
            record.release()
        }
    }

    fun stop() {
        job?.cancel()
        job = null
    }
}
