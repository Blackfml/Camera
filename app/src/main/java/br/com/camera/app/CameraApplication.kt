package br.com.camera.app

import android.app.Application
import android.util.Log
import androidx.camera.camera2.Camera2Config
import androidx.camera.core.CameraXConfig
import java.io.File

class CameraApplication : Application(), CameraXConfig.Provider {
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= TRIM_MEMORY_MODERATE) {
            runCatching {
                val cutoff = System.currentTimeMillis() - 30 * 60 * 1000L
                cleanupCache(cacheDir, cutoff)
            }
        }
    }

    private fun cleanupCache(dir: File, cutoff: Long) {
        dir.listFiles()?.forEach { entry ->
            when {
                entry.isDirectory && (entry.name.startsWith("timelapse_") || entry.name == "shared") -> {
                    if (entry.name.startsWith("timelapse_") && entry.lastModified() < cutoff) {
                        entry.deleteRecursively()
                    } else {
                        entry.listFiles()?.forEach { child ->
                            if (child.isFile && child.lastModified() < cutoff) child.delete()
                        }
                        if (entry.name.startsWith("timelapse_") && entry.listFiles().isNullOrEmpty()) {
                            entry.delete()
                        }
                    }
                }
                entry.isFile && isExpiredCacheName(entry.name) && entry.lastModified() < cutoff -> entry.delete()
            }
        }
    }

    private fun isExpiredCacheName(name: String): Boolean =
        name.startsWith("raw_capture_") || name.startsWith("raw_bracket_") ||
            name.startsWith("raw_trail_") || name.startsWith("timelapse_") ||
            name.startsWith("hevc_") || name.startsWith("snapshot_") ||
            name.startsWith("studio_") || name.startsWith("share_")

    override fun getCameraXConfig(): CameraXConfig {
        return CameraXConfig.Builder.fromConfig(Camera2Config.defaultConfig())
            .setMinimumLoggingLevel(Log.ERROR)
            .build()
    }
}
