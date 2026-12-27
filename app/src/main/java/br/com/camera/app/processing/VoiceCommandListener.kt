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
    private var lastCommand: String? = null
    private var lastCommandAt = 0L
    private val commandCooldownMs = 1200L

    fun start() {
        if (active) return
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return
        if (!SpeechRecognizer.isRecognitionAvailable(context)) return
        active = true
        lastCommand = null
        lastCommandAt = 0L
        main.post {
            val r = SpeechRecognizer.createSpeechRecognizer(context)
            recognizer = r
            r.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {}
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() {}
                override fun onError(error: Int) {
                    if (error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ||
                        error == SpeechRecognizer.ERROR_AUDIO ||
                        error == SpeechRecognizer.ERROR_CLIENT
                    ) {
                        active = false
                        main.removeCallbacks(restartRunnable)
                        return
                    }
                    scheduleRestart()
                }
                override fun onResults(results: Bundle?) { handle(results); scheduleRestart() }
                override fun onPartialResults(partialResults: Bundle?) { handle(partialResults, partial = true) }
                override fun onEvent(eventType: Int, params: Bundle?) {}
            })
            startListening()
        }
    }

    private fun startListening() {
        if (!active) return
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "pt-BR")
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "pt-BR")
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        }
        runCatching { recognizer?.startListening(intent) }
    }

    private fun handle(bundle: Bundle?, partial: Boolean = false) {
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
        main.post { onCommand(cmd) }
    }

    private fun scheduleRestart() {
        if (!active) return
        main.removeCallbacks(restartRunnable)
        main.postDelayed(restartRunnable, 700L)
    }

    private val restartRunnable = Runnable { startListening() }

    fun stop() {
        active = false
        lastCommand = null
        lastCommandAt = 0L
        main.removeCallbacks(restartRunnable)
        main.post {
            runCatching { recognizer?.destroy() }
            recognizer = null
        }
    }
}
