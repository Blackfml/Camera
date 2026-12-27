package br.com.camera.app.ui

import kotlin.math.abs

internal fun normalizedOrientationDegrees(degrees: Int): Int =
    ((degrees % 360) + 360) % 360

internal fun stableOrientationDegrees(degrees: Int, current: Int): Int {
    val normalized = normalizedOrientationDegrees(degrees)
    val currentStable = normalizedOrientationDegrees(current)
    val nearest = ((normalized + 45) / 90 * 90) % 360
    val diff = abs(normalized - nearest)
    val angularDiff = minOf(diff, 360 - diff)
    return if (angularDiff <= 30) nearest else currentStable
}

internal fun previewViewRotationForDegrees(degrees: Int): Float = when (normalizedOrientationDegrees(degrees)) {
    90 -> -90f
    180 -> -180f
    270 -> 90f
    else -> 0f
}
