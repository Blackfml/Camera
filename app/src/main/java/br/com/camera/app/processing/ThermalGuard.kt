package br.com.camera.app.processing

import android.os.Build
import android.os.PowerManager

/** Centralizes Android 10+ thermal status thresholds for 4K/60fps and long recordings. */
object ThermalGuard {
    const val LEVEL_NONE = 0
    const val LEVEL_LIGHT = 1
    const val LEVEL_MODERATE = 2
    const val LEVEL_SEVERE = 3

    fun status(powerManager: PowerManager?): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && powerManager != null)
            runCatching { powerManager.currentThermalStatus }.getOrDefault(LEVEL_NONE)
        else LEVEL_NONE

    fun allowsHighLoad(status: Int): Boolean = status < LEVEL_MODERATE

    fun message(status: Int): String? = when {
        status >= LEVEL_SEVERE -> "Aparelho muito quente: use 30fps e evite 4K"
        status >= LEVEL_MODERATE -> "Aparelho aquecendo: 60fps/4K pausado para proteger a gravação"
        else -> null
    }
}
