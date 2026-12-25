package br.com.camera.app

import android.app.Application
import android.util.Log
import androidx.camera.camera2.Camera2Config
import androidx.camera.core.CameraXConfig

class CameraApplication : Application(), CameraXConfig.Provider {
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= TRIM_MEMORY_MODERATE) {
            runCatching {
                cacheDir.listFiles()?.filter {
                    it.name.startsWith("raw_capture_") || it.name.startsWith("raw_bracket_") ||
                        it.name.startsWith("studio_") || it.name.startsWith("share_")
                }?.filter { System.currentTimeMillis() - it.lastModified() > 30 * 60 * 1000L }?.forEach { it.delete() }
            }
        }
    }

    override fun getCameraXConfig(): CameraXConfig {
        return CameraXConfig.Builder.fromConfig(Camera2Config.defaultConfig())
            .setMinimumLoggingLevel(Log.ERROR)
            .build()
    }
}
