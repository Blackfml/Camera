package br.com.camera.app.processing

import android.os.Build
import android.os.PowerManager

/** Centralizes Android 10+ thermal status thresholds for 4K/60fps and long recordings. */
object ThermalGuard {
    const val LEVEL_NONE = 0
    const val LEVEL_LIGHT = 1
    const val LEVEL_MODERATE = 2
    const val LEVEL_SEVERE = 3
    const val CONSECUTIVE_READINGS = 2

    fun status(powerManager: PowerManager?): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && powerManager != null)
            runCatching { powerManager.currentThermalStatus }.getOrDefault(LEVEL_NONE)
        else LEVEL_NONE

    fun allowsHighLoad(status: Int): Boolean = status < LEVEL_SEVERE

    fun requiresAbort(status: Int): Boolean = status >= LEVEL_SEVERE

    fun message(status: Int): String? = when {
        status >= LEVEL_SEVERE -> "Aparelho muito quente: gravação interrompida; use 30fps e evite 4K"
        status >= LEVEL_MODERATE -> "Aparelho aquecendo: reduza para 30fps/FHD se continuar"
        else -> null
    }
}

class ThermalGuardHysteresis(
    private val requiredReadings: Int = ThermalGuard.CONSECUTIVE_READINGS
) {
    private var candidate: Int? = null
    private var count = 0
    var confirmed: Int = ThermalGuard.LEVEL_NONE
        private set

    fun offer(status: Int): Int {
        if (status == candidate) {
            count++
        } else {
            candidate = status
            count = 1
        }
        if (count >= requiredReadings) confirmed = status
        return confirmed
    }

    fun reset() {
        candidate = null
        count = 0
        confirmed = ThermalGuard.LEVEL_NONE
    }
}
