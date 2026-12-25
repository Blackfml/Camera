package br.com.camera.app.processing

import java.util.Calendar
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tan
import kotlin.math.PI

data class SunPrediction(
    val goldenMinutes: Int?,
    val blueMinutes: Int?,
    val isGoldenNow: Boolean,
    val isBlueNow: Boolean,
    val label: String
)

/** Offline golden/blue-hour predictor using approximate solar equations. */
object SunLightPredictor {
    fun predict(nowMillis: Long, latitude: Double = -23.55, longitude: Double = -46.63, tzOffsetHours: Double = -3.0): SunPrediction {
        val lat = latitude.coerceIn(-66.0, 66.0)
        val cal = Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC")).apply { timeInMillis = nowMillis }
        val doy = cal.get(Calendar.DAY_OF_YEAR)
        val gamma = 2.0 * PI / 365.0 * (doy - 1)
        val eqTime = 229.18 * (0.000075 + 0.001868 * cos(gamma) - 0.032077 * sin(gamma) - 0.014615 * cos(2 * gamma) - 0.040849 * sin(2 * gamma))
        val decl = 0.006918 - 0.399912 * cos(gamma) + 0.070257 * sin(gamma) - 0.006758 * cos(2 * gamma) + 0.000907 * sin(2 * gamma) - 0.002697 * cos(3 * gamma) + 0.00148 * sin(3 * gamma)
        val latRad = Math.toRadians(lat)
        // Sunrise/sunset for solar elevation -0.833 deg.
        val cosH = (cos(Math.toRadians(90.833)) / (cos(latRad) * cos(decl)) - tan(latRad) * tan(decl))
        val clamped = cosH.coerceIn(-1.0, 1.0)
        val halfDayMin = Math.toDegrees(acos(clamped)) * 4.0
        if (halfDayMin.isNaN() || halfDayMin <= 0.0) {
            return SunPrediction(null, null, false, false, "Noite polar")
        }
        val solarNoonMin = 720.0 - 4.0 * longitude - eqTime + tzOffsetHours * 60.0
        val sunrise = solarNoonMin - halfDayMin
        val sunset = solarNoonMin + halfDayMin
        // Blue hour ~25 min around horizon; golden hour ~60 min before sunset/after sunrise.
        val windows = listOf(
            sunrise - 20.0 to sunrise + 15.0 to "blue",
            sunrise + 5.0 to sunrise + 55.0 to "golden",
            sunset - 55.0 to sunset - 5.0 to "golden",
            sunset - 5.0 to sunset + 20.0 to "blue"
        )
        val utcMin = ((nowMillis / 60000L) % 1440L + 1440L) % 1440L
        val localMin = ((utcMin + tzOffsetHours * 60.0) % 1440.0 + 1440.0) % 1440.0
        for ((range, kind) in windows) {
            if (localMin in range.first..range.second) {
                return if (kind == "golden") SunPrediction(0, null, true, false, "Golden Hour agora")
                else SunPrediction(null, 0, false, true, "Blue Hour agora")
            }
        }
        val upcoming = listOf(
            sunrise + 5.0 to "Golden Hour", sunrise - 20.0 to "Blue Hour",
            sunset - 55.0 to "Golden Hour", sunset - 5.0 to "Blue Hour"
        ).filter { it.first > localMin }.minByOrNull { it.first }
        if (upcoming != null) {
            val mins = (upcoming.first - localMin).toInt()
            return if (upcoming.second.contains("Golden")) SunPrediction(mins, null, false, false, "Golden Hour em ${mins}min")
            else SunPrediction(null, mins, false, false, "Blue Hour em ${mins}min")
        }
        val nextSunrise = sunrise + 1440.0
        val mins = (nextSunrise - 20.0 - localMin).toInt().coerceAtLeast(0)
        return SunPrediction(null, mins, false, false, "Blue Hour em ${mins}min")
    }
}
