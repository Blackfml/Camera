package br.com.camera.app.camera

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.sqrt

data class LevelState(
    val rollDegrees: Float = 0f,     // 0 = perfectly horizontal portrait
    val isLevel: Boolean = true,     // within +-1.2 degrees
    val shakeIntensity: Float = 0f,  // 0..1 smoothed hand movement
    val isSteady: Boolean = true,
    val pitchDegrees: Float = 0f     // tilt forward/back (useful for flat-lay 90°!)
)

class LevelSensor(
    context: Context,
    private val isRecording: () -> Boolean = { false },
    private val onUpdate: (LevelState) -> Unit
) : SensorEventListener {

    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val accelerometer: Sensor? = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)

    private var smoothedRoll = 0f
    private var smoothedPitch = 0f
    private var smoothedShake = 0f
    private var lastEmitMs = 0L

    fun start() {
        accelerometer?.let {
            sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_UI)
        }
    }

    fun stop() {
        sensorManager.unregisterListener(this)
    }

    override fun onSensorChanged(event: SensorEvent) {
        if (event.sensor.type != Sensor.TYPE_ACCELEROMETER) return
        val ax = event.values[0]
        val ay = event.values[1]
        val az = event.values[2]

        // Magnitude delta from gravity (9.81 m/s^2) measures hand shake
        val mag = sqrt(ax * ax + ay * ay + az * az)
        val delta = abs(mag - SensorManager.GRAVITY_EARTH)
        val shakeNorm = (delta / 2.2f).coerceIn(0f, 1f)
        smoothedShake = smoothedShake * 0.80f + shakeNorm * 0.20f

        // Compute horizon roll relative to portrait or landscape nearest 90° axis
        val rawAngle = Math.toDegrees(atan2(ax.toDouble(), ay.toDouble())).toFloat()
        val rollRelativeToNearestAxis = when {
            rawAngle > 45f && rawAngle <= 135f -> rawAngle - 90f
            rawAngle < -45f && rawAngle >= -135f -> rawAngle + 90f
            rawAngle > 135f -> rawAngle - 180f
            rawAngle < -135f -> rawAngle + 180f
            else -> rawAngle
        }

        // Flat-lay pitch angle (0° = pointing straight down at table, 90° = vertical)
        val xyMag = sqrt(ax * ax + ay * ay)
        val rawPitch = Math.toDegrees(atan2(xyMag.toDouble(), abs(az).toDouble())).toFloat()

        smoothedRoll = smoothedRoll * 0.78f + rollRelativeToNearestAxis * 0.22f
        smoothedPitch = smoothedPitch * 0.82f + rawPitch * 0.18f

        val now = System.currentTimeMillis()
        val minIntervalMs = if (isRecording()) 200L else 55L
        if (now - lastEmitMs >= minIntervalMs) { // ~18fps smooth HUD updates, negligible CPU on Helio G99
            lastEmitMs = now
            onUpdate(
                LevelState(
                    rollDegrees = smoothedRoll,
                    isLevel = abs(smoothedRoll) <= 1.4f,
                    shakeIntensity = smoothedShake,
                    isSteady = smoothedShake < 0.28f,
                    pitchDegrees = smoothedPitch
                )
            )
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
}
