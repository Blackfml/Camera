package br.com.camera.app.processing

import kotlin.math.abs

/** Pure pacing/deadband policy for VideoRecordEvent.Status -> UI state updates. */
internal class VideoStatusUiGate {
    data class Update(
        val elapsedMs: Long,
        val audioActive: Boolean,
        val audioDb: Float
    )

    private var lastEmitMs = 0L
    private var lastDurationSec = -1L
    private var lastAudioActive = false
    private var lastAudioDb = Float.NaN

    fun reset() {
        lastEmitMs = 0L
        lastDurationSec = -1L
        lastAudioActive = false
        lastAudioDb = Float.NaN
    }

    fun offer(
        nowMs: Long,
        recordedDurationNanos: Long,
        audioActive: Boolean,
        audioDb: Float
    ): Update? {
        if (lastEmitMs != 0L && nowMs - lastEmitMs < MIN_INTERVAL_MS) return null
        val durationSec = recordedDurationNanos / 1_000_000_000L
        val durationChanged = durationSec != lastDurationSec
        val audioChanged = audioActive != lastAudioActive ||
            (audioActive && (lastAudioDb.isNaN() || abs(audioDb - lastAudioDb) >= AUDIO_DEADBAND_DB))
        if (!durationChanged && !audioChanged) return null

        lastEmitMs = nowMs
        lastDurationSec = durationSec
        lastAudioActive = audioActive
        if (audioActive) lastAudioDb = audioDb
        return Update(
            elapsedMs = durationSec * 1000L,
            audioActive = audioActive,
            audioDb = if (audioActive) audioDb else NO_AUDIO_DB
        )
    }

    companion object {
        const val MIN_INTERVAL_MS = 100L
        const val AUDIO_DEADBAND_DB = 1.5f
        const val NO_AUDIO_DB = -90f
    }
}
