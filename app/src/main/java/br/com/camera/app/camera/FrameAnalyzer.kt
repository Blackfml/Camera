package br.com.camera.app.camera

import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import br.com.camera.app.model.LiveAnalysis
import br.com.camera.app.model.SceneType
import br.com.camera.app.processing.sceneWithPortrait
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Lightweight YUV_420_888 real-time frame analyzer tuned for MediaTek Helio G99-Ultra.
 * Subsamples ~1200 pixels at ~4 fps so CPU/battery impact stays near zero while
 * accurately detecting exposure, dynamic range, white balance cast, backlight, sky, and haze.
 */
class FrameAnalyzer(
    private val faceCountProvider: () -> Int = { 0 },
    private val onAnalysis: (LiveAnalysis) -> Unit,
    zebraEnabled: Boolean = false,
    peakingEnabled: Boolean = false
) : ImageAnalysis.Analyzer {

    @Volatile private var zebraMaskEnabled: Boolean = zebraEnabled
    @Volatile private var peakingMaskEnabled: Boolean = peakingEnabled
    private var lastAnalyzedMs = 0L

    fun setMaskFlags(zebra: Boolean, peaking: Boolean) {
        zebraMaskEnabled = zebra
        peakingMaskEnabled = peaking
    }
    private val histogramBins = IntArray(32)
    private val normalizedHistogram = FloatArray(32)

    override fun analyze(image: ImageProxy) {
        val now = System.currentTimeMillis()
        if (now - lastAnalyzedMs < 240L) {
            image.close()
            return
        }
        lastAnalyzedMs = now

        try {
            val yPlane = image.planes[0]
            val uPlane = image.planes[1]
            val vPlane = image.planes[2]

            val yBuffer = yPlane.buffer
            val uBuffer = uPlane.buffer
            val vBuffer = vPlane.buffer

            val yRowStride = yPlane.rowStride
            val yPixelStride = yPlane.pixelStride
            val uRowStride = uPlane.rowStride
            val uPixelStride = uPlane.pixelStride
            val vRowStride = vPlane.rowStride
            val vPixelStride = vPlane.pixelStride

            val width = image.width
            val height = image.height
            val stepX = max(1, width / 40)
            val stepY = max(1, height / 30)
            val rotation = image.imageInfo.rotationDegrees
            val sampledCols = (width + stepX - 1) / stepX
            val sampledRows = (height + stepY - 1) / stepY
            val maskWidth = if (rotation == 90 || rotation == 270) sampledRows else sampledCols
            val maskHeight = if (rotation == 90 || rotation == 270) sampledCols else sampledRows
            val zebraOn = zebraMaskEnabled
            val peakingOn = peakingMaskEnabled
            val zebraMask = if (zebraOn) BooleanArray(maskWidth * maskHeight) else BooleanArray(0)
            val peakingMask = if (peakingOn) BooleanArray(maskWidth * maskHeight) else BooleanArray(0)

            histogramBins.fill(0)

            var count = 0
            var sumY = 0.0
            var sumY2 = 0.0
            var centerSumY = 0.0
            var centerCount = 0
            var borderSumY = 0.0
            var borderCount = 0
            var clippedCount = 0
            var crushedCount = 0
            var sumR = 0.0
            var sumG = 0.0
            var sumB = 0.0
            var sumSat = 0.0
            var centerWarmSum = 0.0
            var centerWarmN = 0
            var upperWarmSum = 0.0
            var upperWarmN = 0
            var lowerWarmSum = 0.0
            var lowerWarmN = 0
            var upperBlueCount = 0
            var upperCount = 0
            var edgeEnergy = 0.0
            var edgeSamples = 0
            var weightX = 0.0
            var weightY = 0.0
            var weightTotal = 0.0

            var row = 0
            while (row < height) {
                val yRowOffset = row * yRowStride
                val uvRow = row / 2
                val uRowOffset = uvRow * uRowStride
                val vRowOffset = uvRow * vRowStride

                var col = 0
                while (col < width) {
                    val yIdx = yRowOffset + col * yPixelStride
                    if (yIdx >= yBuffer.limit()) {
                        col += stepX
                        continue
                    }
                    val yVal = yBuffer.get(yIdx).toInt() and 0xFF

                    val uvCol = col / 2
                    val uIdx = uRowOffset + uvCol * uPixelStride
                    val vIdx = vRowOffset + uvCol * vPixelStride
                    val uVal = if (uIdx < uBuffer.limit()) (uBuffer.get(uIdx).toInt() and 0xFF) - 128 else 0
                    val vVal = if (vIdx < vBuffer.limit()) (vBuffer.get(vIdx).toInt() and 0xFF) - 128 else 0

                    // Fast YUV -> RGB approximation
                    val r = (yVal + 1.402f * vVal).coerceIn(0f, 255f)
                    val g = (yVal - 0.344136f * uVal - 0.714136f * vVal).coerceIn(0f, 255f)
                    val b = (yVal + 1.772f * uVal).coerceIn(0f, 255f)

                    sumY += yVal
                    sumY2 += yVal * yVal
                    sumR += r
                    sumG += g
                    sumB += b
                    val warmthSample = (r - b) / 255f

                    val maxC = max(r, max(g, b))
                    val minC = min(r, min(g, b))
                    if (maxC > 10f) {
                        sumSat += (maxC - minC) / maxC
                    }

                    val bin = (yVal * 31) / 255
                    histogramBins[bin]++
                    if (yVal >= 246) clippedCount++
                    if (yVal <= 14) crushedCount++

                    // Rotate normalized coordinates into portrait upright space
                    val nxRaw = col.toFloat() / width
                    val nyRaw = row.toFloat() / height
                    val nx: Float
                    val ny: Float
                    when (rotation) {
                        90 -> {
                            nx = 1f - nyRaw
                            ny = nxRaw
                        }
                        270 -> {
                            nx = nyRaw
                            ny = 1f - nxRaw
                        }
                        180 -> {
                            nx = 1f - nxRaw
                            ny = 1f - nyRaw
                        }
                        else -> {
                            nx = nxRaw
                            ny = nyRaw
                        }
                    }

                    if (nx in 0.28f..0.72f && ny in 0.25f..0.75f) {
                        centerSumY += yVal
                        centerCount++
                    } else {
                        borderSumY += yVal
                        borderCount++
                    }
                    if (nx in 0.22f..0.78f && ny in 0.18f..0.82f) {
                        centerWarmSum += warmthSample
                        centerWarmN++
                    }
                    if (ny < 0.42f) {
                        upperWarmSum += warmthSample
                        upperWarmN++
                    }
                    if (ny > 0.58f) {
                        lowerWarmSum += warmthSample
                        lowerWarmN++
                    }

                    val maskIndex = if (zebraOn || peakingOn) {
                        val maskX = (nx * maskWidth).toInt().coerceIn(0, maskWidth - 1)
                        val maskY = (ny * maskHeight).toInt().coerceIn(0, maskHeight - 1)
                        maskY * maskWidth + maskX
                    } else -1
                    if (zebraOn && yVal >= 246) zebraMask[maskIndex] = true

                    if (ny < 0.38f) {
                        upperCount++
                        if (b > r + 14f && b > g - 6f && yVal > 95) {
                            upperBlueCount++
                        }
                    }

                    // Simple horizontal gradient for sharpness / lens-smudge check
                    val rightIdx = yIdx + stepX * yPixelStride
                    if (col + stepX < width && rightIdx < yBuffer.limit()) {
                        val yRight = yBuffer.get(rightIdx).toInt() and 0xFF
                        val grad = abs(yRight - yVal)
                        edgeEnergy += grad
                        edgeSamples++
                        if (peakingOn && grad >= 24) peakingMask[maskIndex] = true

                        // Visual weight centroid (prefers textured/brighter areas)
                        val w = grad + (yVal * 0.08)
                        weightX += nx * w
                        weightY += ny * w
                        weightTotal += w
                    }

                    count++
                    col += stepX
                }
                row += stepY
            }

            if (count > 0) {
                val meanY = (sumY / count).toFloat()
                val variance = max(0.0, (sumY2 / count) - (meanY * meanY))
                val stdY = sqrt(variance).toFloat()
                val centerY = if (centerCount > 0) (centerSumY / centerCount).toFloat() else meanY
                val borderY = if (borderCount > 0) (borderSumY / borderCount).toFloat() else meanY
                val clippedPct = (clippedCount * 100f) / count
                val crushedPct = (crushedCount * 100f) / count

                val avgR = (sumR / count).toFloat()
                val avgG = (sumG / count).toFloat()
                val avgB = (sumB / count).toFloat()
                val warmth = ((avgR - avgB) / 255f).coerceIn(-1f, 1f)
                val centerWarmth = if (centerWarmN > 0) (centerWarmSum / centerWarmN).toFloat().coerceIn(-1f, 1f) else 0f
                val upperWarmth = if (upperWarmN > 0) (upperWarmSum / upperWarmN).toFloat().coerceIn(-1f, 1f) else 0f
                val lowerWarmth = if (lowerWarmN > 0) (lowerWarmSum / lowerWarmN).toFloat().coerceIn(-1f, 1f) else 0f
                val satMean = (sumSat / count).toFloat().coerceIn(0f, 1f)
                val upperBlue = if (upperCount > 0) upperBlueCount.toFloat() / upperCount else 0f
                val sharp = if (edgeSamples > 0) ((edgeEnergy / edgeSamples) / 28f).toFloat().coerceIn(0f, 1f) else 0.5f

                val maxBin = (histogramBins.maxOrNull() ?: 1).coerceAtLeast(1)
                for (i in 0 until 32) {
                    normalizedHistogram[i] = histogramBins[i].toFloat() / maxBin
                }

                val bx = if (weightTotal > 0) (weightX / weightTotal).toFloat().coerceIn(0f, 1f) else 0.5f
                val by = if (weightTotal > 0) (weightY / weightTotal).toFloat().coerceIn(0f, 1f) else 0.5f

                val faces = faceCountProvider()
                val scene = classifyScene(
                    meanY = meanY,
                    stdY = stdY,
                    centerY = centerY,
                    borderY = borderY,
                    clippedPct = clippedPct,
                    crushedPct = crushedPct,
                    warmth = warmth,
                    centerWarmth = centerWarmth,
                    upperWarmth = upperWarmth,
                    lowerWarmth = lowerWarmth,
                    satMean = satMean,
                    upperBlue = upperBlue,
                    sharpness = sharp,
                    faceCount = faces
                )

                onAnalysis(
                    LiveAnalysis(
                        meanLuma = meanY,
                        stdLuma = stdY,
                        centerLuma = centerY,
                        borderLuma = borderY,
                        clippedHighlightsPct = clippedPct,
                        crushedShadowsPct = crushedPct,
                        avgR = avgR,
                        avgG = avgG,
                        avgB = avgB,
                        warmthScore = warmth,
                        centerWarmth = centerWarmth,
                        upperWarmth = upperWarmth,
                        lowerWarmth = lowerWarmth,
                        saturationMean = satMean,
                        upperBlueScore = upperBlue,
                        sharpnessMetric = sharp,
                        histogram = normalizedHistogram.copyOf(),
                        balanceX = bx,
                        balanceY = by,
                        scene = scene,
                        faceCount = faces,
                        maskWidth = maskWidth,
                        maskHeight = maskHeight,
                        zebraMask = zebraMask,
                        peakingMask = peakingMask
                    )
                )
            }
        } catch (_: Throwable) {
            // Gracefully ignore rare transient buffer errors during camera switches
        } finally {
            image.close()
        }
    }

    private fun classifyScene(
        meanY: Float,
        stdY: Float,
        centerY: Float,
        borderY: Float,
        clippedPct: Float,
        crushedPct: Float,
        warmth: Float,
        centerWarmth: Float,
        upperWarmth: Float,
        lowerWarmth: Float,
        satMean: Float,
        upperBlue: Float,
        sharpness: Float,
        faceCount: Int
    ): SceneType {
        val baseScene = when {
            meanY < 68f || crushedPct > 28f -> SceneType.LOW_LIGHT
            borderY - centerY > 42f && clippedPct > 4f -> SceneType.BACKLIGHT
            clippedPct > 11f || meanY > 190f -> SceneType.HARSH_SUN
            stdY < 26f && sharpness < 0.22f && meanY in 75f..210f -> SceneType.HAZY_LENS
            upperBlue > 0.26f && meanY > 105f -> SceneType.LANDSCAPE
            meanY in 115f..248f && satMean < 0.20f && stdY > 34f &&
                sharpness > 0.34f && clippedPct < 6f -> SceneType.DOCUMENT
            upperWarmth > 0.16f && warmth > 0.15f && meanY in 80f..195f &&
                satMean > 0.26f && upperBlue < 0.26f -> SceneType.SUNSET
            centerWarmth > 0.15f && lowerWarmth > 0.10f && warmth > 0.12f &&
                satMean > 0.24f && centerWarmth >= upperWarmth + 0.03f -> SceneType.FOOD_HOT
            warmth > 0.14f && satMean > 0.26f && meanY in 95f..185f -> SceneType.FOOD_WARM
            else -> SceneType.BALANCED
        }
        return sceneWithPortrait(baseScene, faceCount)
    }
}
