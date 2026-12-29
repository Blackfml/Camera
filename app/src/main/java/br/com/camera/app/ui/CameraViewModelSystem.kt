package br.com.camera.app.ui

import android.Manifest
import android.app.Application
import android.content.pm.PackageManager
import android.speech.tts.TextToSpeech
import android.view.OrientationEventListener
import android.view.Surface
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewModelScope
import br.com.camera.app.model.CameraMode
import br.com.camera.app.model.LongExposureMode
import br.com.camera.app.processing.HandsFreeClapDetector
import br.com.camera.app.processing.VoiceCommandListener
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal fun surfaceRotationForOrientationDegrees(degrees: Int): Int = when (normalizedOrientationDegrees(degrees)) {
    90 -> Surface.ROTATION_270
    180 -> Surface.ROTATION_180
    270 -> Surface.ROTATION_90
    else -> Surface.ROTATION_0
}

    internal fun CameraViewModel.startSensors() {
        levelSensor.start()
        ensureOrientationListener()?.enable()
        updateHandsFree()
    }

    internal fun CameraViewModel.stopSensors() {
        levelSensor.stop()
        orientationListener?.disable()
        stopHandsFreeListeners()
    }

    internal fun CameraViewModel.stopHandsFreeListeners() {
        voiceListener?.stop()
        clapDetector?.stop()
    }

    private fun CameraViewModel.ensureOrientationListener(): android.view.OrientationEventListener? {
        if (orientationListener != null) return orientationListener
        val ctx = getApplication<Application>()
        orientationListener = object : android.view.OrientationEventListener(ctx) {
            override fun onOrientationChanged(orientation: Int) {
                if (orientation == ORIENTATION_UNKNOWN) return
                val deg = stableOrientationDegrees(orientation, _state.value.deviceOrientationDegrees)
                if (deg == _state.value.deviceOrientationDegrees) return
                val surfaceRotation = surfaceRotationForOrientationDegrees(deg)
                _state.update { it.copy(deviceOrientationDegrees = deg) }
                cameraController.setTargetRotation(surfaceRotation)
            }
        }
        return orientationListener
    }

    internal fun CameraViewModel.updateHandsFree() {
        val st = _state.value
        val hasMicPermission = ContextCompat.checkSelfPermission(
            getApplication(),
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        val action = resolveHandsFreeAction(
            screen = st.screen,
            voiceCommands = st.settings.voiceCommands,
            handFreeCapture = st.settings.handFreeCapture,
            isRecording = st.isRecording,
            isTimelapseActive = st.isTimelapseActive,
            isCameraReady = st.isCameraReady,
            hasMicPermission = hasMicPermission
        )
        when (action) {
            HandsFreeAction.VOICE -> {
                if (voiceListener == null) voiceListener = VoiceCommandListener(getApplication()) { cmd ->
                    val cur = _state.value
                    if (cur.screen != AppScreen.CAMERA || !cur.isCameraReady || cur.isCapturing ||
                        cur.isTimelapseEncoding || cur.isHevcEncoding ||
                        (cur.isRecording && !cur.isTimelapseActive)
                    ) return@VoiceCommandListener
                    when (cmd) {
                        "photo" -> when {
                            cur.isTimelapseActive -> showToast("Timelapse em andamento — diga \"parar\"")
                            cur.isRecording || cur.mode == CameraMode.VIDEO -> showToast("Diga \"vídeo\" para gravar ou pare a gravação")
                            else -> onShutterClicked()
                        }
                        "flip" -> if (!cur.isRecording) switchLens() else showToast("Pare a gravação para trocar a câmera")
                        "video" -> {
                            if (cur.isRecording) showToast("Já está gravando — diga \"parar\"")
                            else {
                                if (cur.mode != CameraMode.VIDEO) setMode(CameraMode.VIDEO)
                                showToast("Modo vídeo ativado — toque para gravar")
                            }
                        }
                        "stop" -> when {
                            cur.isTimelapseActive -> stopTimelapseRecording()
                            cur.isRecording -> showToast("Gravação com áudio: use o botão para parar")
                        }
                    }
                }
                voiceListener?.start()
                clapDetector?.stop()
            }
            HandsFreeAction.CLAP -> {
                voiceListener?.stop()
                // Palmas funcionam em modos sem áudio; quando há voz ativa, o reconhecedor
                // ocupa o microfone e as palmas ficam desativadas para evitar conflito.
                if (clapDetector == null) clapDetector = HandsFreeClapDetector(getApplication(), viewModelScope) {
                    val s = _state.value
                    if (s.screen == AppScreen.CAMERA && s.isCameraReady && !s.isCapturing &&
                        !s.isTimelapseEncoding && !s.isHevcEncoding &&
                        s.countdownRemaining == 0 &&
                        (!s.isRecording || (s.isTimelapseActive && !s.isRecordingPaused))
                    ) {
                        if (s.isTimelapseActive) showToast("Timelapse em andamento — use o botão para parar") else onShutterClicked()
                    }
                }
                clapDetector?.start()
            }
            HandsFreeAction.NONE -> stopHandsFreeListeners()
        }
    }

    internal fun CameraViewModel.cycleLongExposure() {
        val cur = _state.value
        if (cur.isRecording) { showToast("Pare a gravação primeiro"); return }
        if (cur.isCapturing) { showToast("Aguarde a captura terminar"); return }
        val modes = LongExposureMode.entries
        val next = modes[(modes.indexOf(cur.longExposureMode) + 1) % modes.size]
        if (next == LongExposureMode.OFF) {
            _state.update { it.copy(longExposureMode = next) }
            if (cur.mode == CameraMode.MANUAL) resetManualSettings()
            showToast("Longa exposição desligada")
            return
        }
        if (cur.mode != CameraMode.MANUAL) setMode(CameraMode.MANUAL)
        val shutterNs = (next.durationSec * 1_000_000_000L).coerceIn(cur.shutterRangeNs.first, cur.shutterRangeNs.last)
        val supportedFull = shutterNs >= next.durationSec * 1_000_000_000L
        val manual = _state.value.manual.copy(iso = cur.isoRange.first, shutterSpeedNs = shutterNs)
        _state.update { it.copy(longExposureMode = next, manual = manual) }
        cameraController.applyManualSettings(manual, true)
        showToast(if (supportedFull) "Longa exposição: ${next.label} — use tripé" else "Sensor limita a ${shutterNs / 1_000_000} ms; use tripé")
    }

    internal fun CameraViewModel.ensureTts() {
        if (tts != null) return
        tts = TextToSpeech(getApplication()) { status ->
            if (status == TextToSpeech.SUCCESS) {
                runCatching {
                    val brVoice = tts?.voices?.firstOrNull { v ->
                        v.locale.language == "pt" && (v.locale.country == "BR" || v.locale.country == "")
                    }
                    if (brVoice != null) {
                        @Suppress("DEPRECATION")
                        tts?.voice = brVoice
                    } else {
                        @Suppress("DEPRECATION")
                        tts?.setLanguage(java.util.Locale("pt", "BR"))
                    }
                }
            }
        }
    }

    internal fun CameraViewModel.speak(text: String) {
        runCatching {
            ensureTts()
            val t = tts ?: return
            t.speak(text, TextToSpeech.QUEUE_FLUSH, null, "coach_${System.currentTimeMillis()}")
        }
    }
