package br.com.camera.app.processing

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.core.content.ContextCompat
import java.util.Locale

/** Listens for short Portuguese voice commands ("foto", "trocar câmera", "vídeo") using the system recognizer. */
class VoiceCommandListener(
    private val context: Context,
    private val onCommand: (String) -> Unit
) {
    private val main = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var active = false
    private var generation = 0
    private var restartRunnable: Runnable? = null
    private var lastCommand: String? = null
    private var lastCommandAt = 0L
    private val commandCooldownMs = 1200L

    private fun isCurrent(gen: Int): Boolean = active && gen == generation

    fun start() {
        if (active) return
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return
        if (!SpeechRecognizer.isRecognitionAvailable(context)) return
        active = true
        val gen = ++generation
        lastCommand = null
        lastCommandAt = 0L
        main.post {
            if (!isCurrent(gen)) return@post
            ensureRecognizer(gen)
            if (!isCurrent(gen)) return@post
            startListening(gen)
        }
    }

    private fun ensureRecognizer(gen: Int) {
        if (recognizer != null) return
        val r = runCatching { SpeechRecognizer.createSpeechRecognizer(context) }.getOrNull()
        if (r == null) {
            active = false
            generation++
            main.removeCallbacksAndMessages(null)
            restartRunnable = null
            return
        }
        recognizer = r
        r.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onError(error: Int) {
                if (!isCurrent(gen)) return
                if (error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ||
                    error == SpeechRecognizer.ERROR_AUDIO ||
                    error == SpeechRecognizer.ERROR_CLIENT
                ) {
                    active = false
                    generation++
                    main.removeCallbacksAndMessages(null)
                    restartRunnable = null
                    releaseRecognizer()
                    return
                }
                scheduleRestart(gen)
            }
            override fun onResults(results: Bundle?) {
                if (!isCurrent(gen)) return
                handle(results, gen = gen)
                scheduleRestart(gen)
            }
            override fun onPartialResults(partialResults: Bundle?) {
                if (!isCurrent(gen)) return
                handle(partialResults, partial = true, gen = gen)
            }
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
    }

    private fun startListening(gen: Int) {
        if (!isCurrent(gen)) return
        val r = recognizer ?: return
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "pt-BR")
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "pt-BR")
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        }
        runCatching { r.startListening(intent) }.onFailure { scheduleRestart(gen) }
    }

    private fun handle(bundle: Bundle?, partial: Boolean = false, gen: Int) {
        val text = bundle?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.lowercase(Locale("pt", "BR")) ?: return
        val cmd = when {
            text.contains("trocar") || text.contains("virar") || text.contains("inverter") -> "flip"
            text.contains("foto") || text.contains("capturar") || text.contains("tirar") -> "photo"
            text.contains("gravar") || text.contains("vídeo") || text.contains("video") -> "video"
            text.contains("parar") || text.contains("pare") -> "stop"
            else -> null
        } ?: return
        if (partial && cmd == "photo" && text.length < 6) return
        val now = System.currentTimeMillis()
        if (cmd == lastCommand && now - lastCommandAt < commandCooldownMs) return
        lastCommand = cmd
        lastCommandAt = now
        main.post { if (isCurrent(gen)) onCommand(cmd) }
    }

    private fun scheduleRestart(gen: Int) {
        if (!isCurrent(gen)) return
        restartRunnable?.let { main.removeCallbacks(it) }
        val r = Runnable { if (isCurrent(gen)) startListening(gen) }
        restartRunnable = r
        main.postDelayed(r, 700L)
    }

    private fun releaseRecognizer() {
        val r = recognizer ?: return
        recognizer = null
        runCatching { r.cancel() }
        runCatching { r.destroy() }
    }

    fun stop() {
        active = false
        generation++
        lastCommand = null
        lastCommandAt = 0L
        restartRunnable?.let { main.removeCallbacks(it) }
        restartRunnable = null
        main.removeCallbacksAndMessages(null)
        if (Looper.myLooper() == Looper.getMainLooper()) {
            releaseRecognizer()
        } else {
            main.post { releaseRecognizer() }
        }
    }
}
