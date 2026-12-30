package br.com.camera.app.processing

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Typeface
import androidx.exifinterface.media.ExifInterface
import br.com.camera.app.model.CaptureAspectRatio
import br.com.camera.app.model.EnhancementRecipe
import br.com.camera.app.model.LiveAnalysis
import br.com.camera.app.model.PhotoPreset
import br.com.camera.app.model.SceneType
import br.com.camera.app.model.StudioVariation
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

internal fun sceneWithPortrait(scene: SceneType, faceCount: Int): SceneType {
    if (faceCount <= 0) return scene
    return when (scene) {
        SceneType.LOW_LIGHT, SceneType.BACKLIGHT, SceneType.SUNSET -> scene
        else -> SceneType.PORTRAIT
    }
}

/**
 * Fast, memory-safe pixel enhancement engine tuned for MediaTek Helio G99-Ultra.
 * Uses precomputed LUTs + row-buffered sharpening so 12.5MP photos process smoothly
 * without overheating or OutOfMemory errors.
 */
object ImageEnhancer {

    /**
     * Merges a preset base recipe with smart scene-aware adjustments (Auto IA).
     */
    fun buildSmartRecipe(
        preset: PhotoPreset,
        analysis: LiveAnalysis?,
        enableSmartSceneTuning: Boolean,
        appliedHardwareEv: Float = 0f,
        iso: Int? = null,
        shutterSec: Float? = null,
        fromExtensionHdrNight: Boolean = false
    ): EnhancementRecipe {
        val base = preset.baseRecipe
        if (!enableSmartSceneTuning || analysis == null || preset.isMonochrome) {
            val tuned = IsoTuning.applyToRecipe(
                noiseReduction = base.noiseReduction,
                sharpness = base.sharpness,
                iso = iso,
                shutterSec = shutterSec,
                fromExtensionHdrNight = fromExtensionHdrNight
            )
            return base.copy(
                noiseReduction = tuned.noiseReduction,
                sharpness = tuned.sharpness
            )
        }

        var ev = base.exposureEv
        var contrast = base.contrast
        var highlights = base.highlights
        var shadows = base.shadows
        var vibrance = base.vibrance
        var saturation = base.saturation
        var temp = base.temperature
        val tint = base.tint
        var sharpness = base.sharpness
        var vignette = base.vignette
        val grain = base.grain
        var dehaze = base.dehaze
        var clarity = base.clarity
        var noiseReduction = base.noiseReduction

        val mean = analysis.meanLuma
        val scene = analysis.scene

        // --- Exposure & tonal balance by scene (conservative: natural look first) ---
        when {
            scene == SceneType.LOW_LIGHT || mean < 78f -> {
                ev += 0.20f
                shadows += 0.12f
                highlights -= 0.04f
                sharpness -= 0.06f
                vibrance *= 0.90f
                noiseReduction += 0.18f
            }
            scene == SceneType.BACKLIGHT || (analysis.borderLuma - analysis.centerLuma > 42f && analysis.clippedHighlightsPct > 3f) -> {
                ev += 0.10f
                shadows += 0.16f
                highlights -= 0.14f
            }
            scene == SceneType.HARSH_SUN || mean > 178f -> {
                ev -= 0.08f
                highlights -= 0.15f
                contrast -= 0.03f
                shadows += 0.04f
                temp -= 0.02f
            }
        }

        if (analysis.clippedHighlightsPct > 4f) {
            highlights -= (analysis.clippedHighlightsPct / 70f).coerceAtMost(0.12f)
        }
        if (analysis.crushedShadowsPct > 10f) {
            shadows += (analysis.crushedShadowsPct / 80f).coerceAtMost(0.12f)
        }
        if (analysis.stdLuma < 36f) {
            contrast += 0.04f
            clarity += 0.03f
            vibrance += 0.03f
        }

        // --- Scene-specific colour & detail (kept subtle to avoid an artificial/HDR look) ---
        when (scene) {
            SceneType.LANDSCAPE -> {
                dehaze += 0.05f
                clarity += 0.03f
                vibrance += 0.03f
                saturation += 0.01f
                temp -= 0.02f
                if (analysis.upperBlueScore > 0.26f) dehaze += 0.02f
            }
            SceneType.FOOD_WARM -> {
                temp += 0.05f
                vibrance += 0.03f
                saturation += 0.01f
                clarity += 0.02f
                dehaze += 0.02f
            }
            SceneType.FOOD_HOT -> {
                temp += 0.04f
                vibrance += 0.05f
                saturation += 0.03f
                clarity += 0.03f
                dehaze += 0.02f
                highlights -= 0.03f
            }
            SceneType.SUNSET -> {
                temp += 0.02f
                vibrance += 0.04f
                highlights -= 0.06f
                shadows += 0.04f
                dehaze += 0.03f
                clarity += 0.02f
                contrast += 0.02f
            }
            SceneType.DOCUMENT -> {
                contrast += 0.06f
                clarity += 0.06f
                sharpness += 0.05f
                highlights -= 0.08f
                shadows += 0.04f
                dehaze += 0.05f
                saturation -= 0.04f
                vibrance -= 0.05f
            }
            SceneType.PORTRAIT -> {
                temp += 0.02f
                saturation -= 0.03f
                vibrance += 0.02f
                shadows += 0.04f
                sharpness -= 0.04f
                vignette += 0.02f
            }
            SceneType.HAZY_LENS -> {
                dehaze += 0.12f
                clarity += 0.04f
                contrast += 0.04f
                vibrance += 0.02f
            }
            else -> {}
        }

        // --- Gentle auto white balance from colour cast (keeps golden hour / food warm) ---
        if (analysis.warmthScore > 0.15f && scene != SceneType.FOOD_WARM &&
            scene != SceneType.FOOD_HOT && scene != SceneType.SUNSET
        ) {
            temp -= (analysis.warmthScore * 0.28f).coerceIn(0.02f, 0.07f)
        } else if (analysis.warmthScore < -0.12f && scene != SceneType.LANDSCAPE) {
            temp += ((-analysis.warmthScore) * 0.26f).coerceIn(0.02f, 0.06f)
        }

        // --- Saturation protection / gentle boost ---
        when {
            analysis.saturationMean > 0.45f -> {
                saturation -= 0.04f
                vibrance -= 0.04f
            }
            analysis.saturationMean < 0.20f -> {
                vibrance += 0.05f
                saturation += 0.01f
            }
        }

        // --- Night preset: extra noise cleanup and smoother tonal handling ---
        if (preset == PhotoPreset.CLEAN_NIGHT) {
            noiseReduction += 0.10f
            highlights -= 0.03f
            shadows += 0.04f
        }

        // Hardware AE compensation already brightened/darkened the captured frame;
        // subtract it from the post recipe so Auto IA never corrects exposure twice.
        val postEv = ev - appliedHardwareEv.coerceIn(-1.2f, 1.2f)

        val tuned = IsoTuning.applyToRecipe(
            noiseReduction = noiseReduction,
            sharpness = sharpness,
            iso = iso,
            shutterSec = shutterSec,
            fromExtensionHdrNight = fromExtensionHdrNight
        )

        return EnhancementRecipe(
            exposureEv = postEv.coerceIn(-0.8f, 0.8f),
            contrast = contrast.coerceIn(-0.30f, 0.25f),
            highlights = highlights.coerceIn(-0.35f, 0.35f),
            shadows = shadows.coerceIn(-0.35f, 0.35f),
            saturation = saturation.coerceIn(-1f, 0.25f),
            vibrance = vibrance.coerceIn(-0.3f, 0.26f),
            temperature = temp.coerceIn(-0.25f, 0.25f),
            tint = tint.coerceIn(-0.25f, 0.25f),
            sharpness = tuned.sharpness.coerceIn(0f, 0.35f),
            vignette = vignette.coerceIn(0f, 0.25f),
            grain = grain.coerceIn(0f, 0.45f),
            dehaze = dehaze.coerceIn(0f, 0.42f),
            clarity = clarity.coerceIn(-0.3f, 0.22f),
            noiseReduction = tuned.noiseReduction.coerceIn(0f, 0.7f)
        )
    }

    /**
     * Generates 5 ready-to-compare Auto IA versions for the Studio, each with a
     * different focus (natural, vivid colors, warm WB, cool cinematic, high-ISO night).
     */
    fun buildAutoVariations(analysis: LiveAnalysis?, portraitFx: Int = 0): List<StudioVariation> {
        val base = buildSmartRecipe(PhotoPreset.AUTO_AI, analysis, enableSmartSceneTuning = true)
            .copy(portraitFx = portraitFx)
        val lowLight = analysis?.scene == SceneType.LOW_LIGHT || (analysis?.meanLuma ?: 128f) < 78f
        val blownSky = (analysis?.clippedHighlightsPct ?: 0f) > 4.5f ||
            analysis?.scene == SceneType.BACKLIGHT ||
            analysis?.scene == SceneType.HARSH_SUN ||
            analysis?.scene == SceneType.SUNSET
        val hasFace = (analysis?.faceCount ?: 0) > 0 || analysis?.scene == SceneType.PORTRAIT
        val warmCast = (analysis?.warmthScore ?: 0f) > 0.16f
        val foodScene = analysis?.scene == SceneType.FOOD_HOT || analysis?.scene == SceneType.FOOD_WARM

        fun clamp(r: EnhancementRecipe) = r.copy(
            exposureEv = r.exposureEv.coerceIn(-0.8f, 0.8f),
            contrast = r.contrast.coerceIn(-0.3f, 0.3f),
            highlights = r.highlights.coerceIn(-0.35f, 0.35f),
            shadows = r.shadows.coerceIn(-0.35f, 0.35f),
            saturation = r.saturation.coerceIn(-1f, 0.3f),
            vibrance = r.vibrance.coerceIn(-0.3f, 0.32f),
            temperature = r.temperature.coerceIn(-0.28f, 0.28f),
            tint = r.tint.coerceIn(-0.25f, 0.25f),
            sharpness = r.sharpness.coerceIn(0f, 0.35f),
            vignette = r.vignette.coerceIn(0f, 0.3f),
            dehaze = r.dehaze.coerceIn(0f, 0.45f),
            clarity = r.clarity.coerceIn(-0.3f, 0.22f),
            noiseReduction = r.noiseReduction.coerceIn(0f, 0.7f)
        )

        val skyRecipe = if (blownSky) {
            base.copy(
                highlights = base.highlights - 0.20f,
                shadows = base.shadows + 0.03f,
                dehaze = base.dehaze + 0.08f,
                clarity = base.clarity + 0.05f,
                vibrance = base.vibrance + 0.03f,
                temperature = base.temperature - 0.01f
            )
        } else {
            base.copy(
                vibrance = base.vibrance + 0.11f,
                saturation = base.saturation + 0.05f,
                contrast = base.contrast + 0.03f,
                clarity = base.clarity + 0.03f,
                dehaze = base.dehaze + 0.03f
            )
        }

        val skinRecipe = when {
            hasFace -> base.copy(
                saturation = base.saturation - 0.06f,
                vibrance = base.vibrance + 0.02f,
                clarity = base.clarity - 0.04f,
                shadows = base.shadows + 0.03f,
                sharpness = base.sharpness - 0.03f,
                temperature = base.temperature + 0.01f
            )
            warmCast -> base.copy(
                temperature = base.temperature - 0.16f,
                tint = base.tint + 0.025f,
                vibrance = base.vibrance + 0.02f
            )
            else -> base.copy(
                temperature = base.temperature + 0.11f,
                tint = base.tint + 0.03f,
                highlights = base.highlights - 0.02f,
                vibrance = base.vibrance + 0.03f
            )
        }

        val fourthRecipe = when {
            warmCast -> base.copy(
                temperature = base.temperature - 0.18f,
                tint = base.tint + 0.03f,
                highlights = base.highlights - 0.03f,
                vibrance = base.vibrance + 0.02f
            )
            foodScene -> base.copy(
                temperature = base.temperature + 0.05f,
                vibrance = base.vibrance + 0.10f,
                saturation = base.saturation + 0.04f,
                clarity = base.clarity + 0.04f,
                exposureEv = base.exposureEv + 0.04f
            )
            else -> base.copy(
                temperature = base.temperature - 0.10f,
                tint = base.tint - 0.02f,
                contrast = base.contrast + 0.05f,
                highlights = base.highlights - 0.04f,
                shadows = base.shadows + 0.04f,
                vignette = base.vignette + 0.07f,
                saturation = base.saturation - 0.02f
            )
        }

        val fifthRecipe = if (lowLight) {
            base.copy(
                exposureEv = base.exposureEv + 0.14f,
                shadows = base.shadows + 0.14f,
                highlights = base.highlights - 0.10f,
                noiseReduction = 0.45f,
                clarity = base.clarity - 0.02f,
                sharpness = base.sharpness - 0.03f,
                temperature = base.temperature + 0.02f
            )
        } else {
            base.copy(
                clarity = base.clarity + 0.07f,
                sharpness = base.sharpness + 0.08f,
                dehaze = base.dehaze + 0.04f,
                vibrance = base.vibrance + 0.02f
            )
        }

        return listOf(
            StudioVariation(
                id = "ia_natural",
                label = "IA Natural",
                subtitle = "Equilíbrio fiel à cena",
                recipe = clamp(base)
            ),
            StudioVariation(
                id = "ia_sky",
                label = if (blownSky) "Céu Salvo" else "IA Cor Viva",
                subtitle = if (blownSky) "Recupera nuvens e reduz estouro" else "Mais cor e saturação",
                recipe = clamp(skyRecipe)
            ),
            StudioVariation(
                id = "ia_skin",
                label = when {
                    hasFace -> "Pele Natural"
                    warmCast -> "Cor Neutra"
                    else -> "IA Quente"
                },
                subtitle = when {
                    hasFace -> "Tons de pele suaves e naturais"
                    warmCast -> "Remove dominante amarelada"
                    else -> "Balanço de branco dourado"
                },
                recipe = clamp(skinRecipe)
            ),
            StudioVariation(
                id = "ia_mood",
                label = when {
                    warmCast -> "Tirar Amarelão"
                    foodScene -> "Comida Viva"
                    else -> "IA Cinema"
                },
                subtitle = when {
                    warmCast -> "Neutraliza luz quente de ambiente"
                    foodScene -> "Cores apetitosas e mais brilho"
                    else -> "Contraste frio com clima de filme"
                },
                recipe = clamp(fourthRecipe)
            ),
            StudioVariation(
                id = "ia_detail",
                label = if (lowLight) "IA Noite" else "IA Detalhe",
                subtitle = if (lowLight) "Sombras e limpeza de ruído" else "Microcontraste e nitidez extra",
                recipe = clamp(fifthRecipe)
            )
        )
    }

    /**
     * Scales a recipe from neutral (0%) to full strength (100%) for the Auto IA slider.
     */
    fun scaleRecipe(recipe: EnhancementRecipe, amount: Float): EnhancementRecipe {
        val t = amount.coerceIn(0f, 1f)
        if (t >= 0.999f) return recipe
        if (t <= 0.001f) return EnhancementRecipe(portraitFx = 0)
        return recipe.copy(
            exposureEv = recipe.exposureEv * t,
            contrast = recipe.contrast * t,
            highlights = recipe.highlights * t,
            shadows = recipe.shadows * t,
            saturation = recipe.saturation * t,
            vibrance = recipe.vibrance * t,
            temperature = recipe.temperature * t,
            tint = recipe.tint * t,
            sharpness = recipe.sharpness * t,
            vignette = recipe.vignette * t,
            grain = recipe.grain * t,
            dehaze = recipe.dehaze * t,
            clarity = recipe.clarity * t,
            hueSat = recipe.hueSat * t,
            hueLum = recipe.hueLum * t,
            noiseReduction = recipe.noiseReduction * t,
            portraitFx = (recipe.portraitFx * t).roundToInt(),
            splitShadowSat = recipe.splitShadowSat * t,
            splitHighlightSat = recipe.splitHighlightSat * t,
            curveShadows = recipe.curveShadows * t,
            curveMids = recipe.curveMids * t,
            curveHighlights = recipe.curveHighlights * t
        )
    }

    /**
     * Generates a lightweight ColorMatrix for real-time Compose viewfinder/preview overlay.
     */
    fun toPreviewColorMatrix(recipe: EnhancementRecipe): ColorMatrix {
        val m = ColorMatrix()

        // Saturation approximation
        val sat = (1f + recipe.saturation + recipe.vibrance * 0.45f).coerceIn(0f, 2f)
        m.setSaturation(sat)

        // Exposure + contrast scale
        val evScale = 2.0.pow(recipe.exposureEv.toDouble() * 0.75).toFloat()
        val cScale = (1f + recipe.contrast * 0.75f)
        val totalScale = evScale * cScale
        val cOffset = 128f * (1f - cScale) + (recipe.shadows - recipe.highlights * 0.5f) * 26f

        // Temperature & tint gains
        val rGain = (1f + recipe.temperature * 0.18f + recipe.tint * 0.08f) * totalScale
        val gGain = (1f - recipe.tint * 0.12f) * totalScale
        val bGain = (1f - recipe.temperature * 0.18f + recipe.tint * 0.08f) * totalScale

        val adjust = ColorMatrix(
            floatArrayOf(
                rGain, 0f, 0f, 0f, cOffset,
                0f, gGain, 0f, 0f, cOffset,
                0f, 0f, bGain, 0f, cOffset,
                0f, 0f, 0f, 1f, 0f
            )
        )
        m.postConcat(adjust)
        return m
    }

    /**
     * Applies full high-quality enhancement pipeline to a Bitmap (creates a new Bitmap).
     */
    fun applyRecipe(
        source: Bitmap,
        recipe: EnhancementRecipe,
        faceCount: Int = 0,
        onPortraitFallback: (() -> Unit)? = null,
        iso: Int? = null,
        shutterSec: Float? = null,
        fromExtensionHdrNight: Boolean = false
    ): Bitmap {
        val width = source.width
        val height = source.height
        val output = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)

        // Linear-light exposure LUT; luminance-preserving tone curve runs per pixel.
        val lut = buildToneLut(recipe)

        // White balance channel multipliers
        val rMult = (1f + recipe.temperature * 0.20f + recipe.tint * 0.08f).coerceIn(0.75f, 1.30f)
        val gMult = (1f - recipe.tint * 0.14f).coerceIn(0.80f, 1.25f)
        val bMult = (1f - recipe.temperature * 0.20f + recipe.tint * 0.08f).coerceIn(0.75f, 1.30f)

        val isBw = recipe.saturation <= -0.98f
        val satFactor = (1f + recipe.saturation).coerceIn(0f, 1.8f)
        val vibAmount = recipe.vibrance
        val doVignette = recipe.vignette > 0.01f
        val vigStrength = recipe.vignette * 0.65f
        val doGrain = recipe.grain > 0.01f
        val grainAmp = recipe.grain * 22f
        val doDehaze = recipe.dehaze > 0.01f
        val doClarity = abs(recipe.clarity) > 0.01f
        val clarityK = recipe.clarity * 0.75f
        val clarityMask = if (doClarity) buildClarityMask(source) else null
        val isoProfile = IsoTuning.denoiseProfile(
            iso = iso,
            noiseReduction = recipe.noiseReduction,
            shutterSec = shutterSec,
            fromExtensionHdrNight = fromExtensionHdrNight
        )
        val lumaDenoise = isoProfile.lumaBlend
        val chromaDenoise = isoProfile.chromaBlend
        val doNoise = lumaDenoise > 0.003f || chromaDenoise > 0.003f
        val sharpenStrength = recipe.sharpness * isoProfile.sharpnessScale
        val doTone = abs(recipe.contrast) > 0.002f || abs(recipe.shadows) > 0.002f ||
            abs(recipe.highlights) > 0.002f || recipe.dehaze > 0.005f ||
            abs(recipe.curveShadows) > 0.005f || abs(recipe.curveMids) > 0.005f ||
            abs(recipe.curveHighlights) > 0.005f
        val doHsl = abs(recipe.hueSat) > 0.01f || abs(recipe.hueLum) > 0.01f
        val hueCenter = recipe.hueTarget * 0.5f + 0.5f // normalize to 0..1 (0=red, 1/6..= yellow..)
        val doSplit = abs(recipe.splitShadowSat) > 0.005f || abs(recipe.splitHighlightSat) > 0.005f
        val shadowSplitVec = if (doSplit && abs(recipe.splitShadowSat) > 0.005f) {
            ToneMath.splitToneVector(recipe.splitShadowHue)
        } else null
        val highlightSplitVec = if (doSplit && abs(recipe.splitHighlightSat) > 0.005f) {
            ToneMath.splitToneVector(recipe.splitHighlightHue)
        } else null

        val halfW = width * 0.5f
        val halfH = height * 0.5f
        val invMaxDist2 = 1f / (halfW * halfW + halfH * halfH).coerceAtLeast(1f)

        ParallelRows.forEachBand(height) { _, yStart, yEnd ->
            val rowPixels = IntArray(width)
            val yRows = Array(3) { FloatArray(width) }
            val cbRows = Array(3) { FloatArray(width) }
            val crRows = Array(3) { FloatArray(width) }
            val rowScratch = IntArray(width)
            var prevIdx = 0
            var currIdx = 1
            var nextIdx = 2
            if (doNoise) {
                fillYCbCrRow(
                    source, max(0, yStart - 1), width, rowScratch,
                    yRows[prevIdx], cbRows[prevIdx], crRows[prevIdx]
                )
                fillYCbCrRow(
                    source, yStart, width, rowScratch,
                    yRows[currIdx], cbRows[currIdx], crRows[currIdx]
                )
                fillYCbCrRow(
                    source, min(yStart + 1, height - 1), width, rowScratch,
                    yRows[nextIdx], cbRows[nextIdx], crRows[nextIdx]
                )
            }

            for (y in yStart until yEnd) {
                synchronized(source) {
                    source.getPixels(rowPixels, 0, width, 0, y, width, 1)
                }
                val dy = y - halfH
                val dy2 = dy * dy
                val yCurRow = yRows[currIdx]
                val cbCurRow = cbRows[currIdx]
                val crCurRow = crRows[currIdx]

                for (x in 0 until width) {
                val p = rowPixels[x]
                var r = (p shr 16) and 0xFF
                var g = (p shr 8) and 0xFF
                var b = p and 0xFF

                // 0. YCbCr denoise first: strong chroma smoothing, mild luma bilateral
                if (doNoise) {
                    val centerY = yCurRow[x]
                    val centerCb = cbCurRow[x]
                    val centerCr = crCurRow[x]
                    var sumY = 0f
                    var sumYW = 0f
                    var sumCb = 0f
                    var sumCr = 0f
                    var sumCW = 0f
                    for (ri in 0..2) {
                        val ryy = yRows[ri]
                        val rcb = cbRows[ri]
                        val rcr = crRows[ri]
                        for (dx in -1..1) {
                            val xx = (x + dx).coerceIn(0, width - 1)
                            val ny = ryy[xx]
                            val dY = ny - centerY
                            val dY2 = dY * dY
                            val wL = 1f / (1f + dY2 * 0.015625f)
                            sumY += ny * wL
                            sumYW += wL
                            val wC = 1f / (1f + dY2 * 0.00390625f)
                            sumCb += rcb[xx] * wC
                            sumCr += rcr[xx] * wC
                            sumCW += wC
                        }
                    }
                    val avgY = if (sumYW > 1e-6f) sumY / sumYW else centerY
                    val avgCb = if (sumCW > 1e-6f) sumCb / sumCW else centerCb
                    val avgCr = if (sumCW > 1e-6f) sumCr / sumCW else centerCr
                    val newY = centerY + (avgY - centerY) * lumaDenoise
                    val newCb = centerCb + (avgCb - centerCb) * chromaDenoise
                    val newCr = centerCr + (avgCr - centerCr) * chromaDenoise
                    r = (newY + 1.402f * (newCr - 128f)).roundToInt().coerceIn(0, 255)
                    g = (newY - 0.344136f * (newCb - 128f) - 0.714136f * (newCr - 128f))
                        .roundToInt().coerceIn(0, 255)
                    b = (newY + 1.772f * (newCb - 128f)).roundToInt().coerceIn(0, 255)
                }

                // 1. Larger-radius midtone-weighted clarity after denoise, pre-tone
                if (doClarity && clarityMask != null) {
                    val lumaN = (0.299f * r + 0.587f * g + 0.114f * b) / 255f
                    val gx = min(x / 8, clarityMask.gw - 1)
                    val gy = min(y / 8, clarityMask.gh - 1)
                    val localAvg = clarityMask.values[gy * clarityMask.gw + gx]
                    val skin = ToneMath.skinMask(r.toFloat(), g.toFloat(), b.toFloat())
                    val detail = lumaN - localAvg
                    val delta = detail * 255f * clarityK * ToneMath.midtoneWeight(lumaN) * 1.35f *
                        (1f - 0.55f * skin)
                    r = (r + delta).roundToInt().coerceIn(0, 255)
                    g = (g + delta).roundToInt().coerceIn(0, 255)
                    b = (b + delta).roundToInt().coerceIn(0, 255)
                }

                // 2. Linear-light exposure tone LUT per channel
                r = lut[r]
                g = lut[g]
                b = lut[b]

                var rf: Float
                var gf: Float
                var bf: Float

                if (isBw) {
                    val luma = 0.299f * r + 0.587f * g + 0.114f * b
                    rf = luma
                    gf = luma
                    bf = luma
                } else {
                    // 3. White balance
                    rf = r * rMult
                    gf = g * gMult
                    bf = b * bMult

                    // 4. Luminance-preserving contrast / S-curve / shadows / highlights
                    if (doTone) {
                        val lumaPre = 0.299f * rf + 0.587f * gf + 0.114f * bf
                        val yN = (lumaPre / 255f).coerceIn(0f, 1f)
                        val mapped = ToneMath.toneLuma(
                            yN,
                            recipe.contrast,
                            recipe.shadows,
                            recipe.highlights,
                            recipe.dehaze,
                            recipe.curveShadows,
                            recipe.curveMids,
                            recipe.curveHighlights
                        ) * 255f
                        if (lumaPre > 1f) {
                            val scale = (mapped / lumaPre).coerceIn(0.1f, 6f)
                            rf *= scale
                            gf *= scale
                            bf *= scale
                        } else {
                            val delta = mapped - lumaPre
                            rf += delta
                            gf += delta
                            bf += delta
                        }
                    }

                    // 5. Saturation + smooth feathered skin protection / vibrance
                    val luma = 0.299f * rf + 0.587f * gf + 0.114f * bf
                    val maxC = max(rf, max(gf, bf))
                    val minC = min(rf, min(gf, bf))
                    val curSat = if (maxC > 1f) (maxC - minC) / maxC else 0f
                    val skin = ToneMath.skinMask(rf, gf, bf)
                    val skinDamp = 1f - 0.58f * skin

                    val vibBoost = vibAmount * (1f - curSat) * skinDamp
                    val dehazeSat = if (doDehaze) recipe.dehaze * 0.22f * (1f - curSat) else 0f
                    val finalSat = (satFactor + vibBoost + dehazeSat).coerceIn(0f, 1.9f)

                    // 3b. Selective HSL: only shift pixels near the chosen hue center
                    if (doHsl) {
                        // Approximate hue (0..1) from RGB
                        val hue = hueOf(rf, gf, bf)
                        val delta = abs(hue - hueCenter)
                        val wrap = min(delta, 1f - delta)
                        val mask = (1f - wrap * 6f).coerceIn(0f, 1f)
                        val selSat = satFactor + vibBoost + dehazeSat + recipe.hueSat * mask
                        val selLum = 1f + recipe.hueLum * mask
                        rf = luma + (rf - luma) * selSat.coerceIn(0f, 1.9f)
                        gf = luma + (gf - luma) * selSat.coerceIn(0f, 1.9f)
                        bf = luma + (bf - luma) * selSat.coerceIn(0f, 1.9f)
                        rf *= selLum
                        gf *= selLum
                        bf *= selLum
                    } else {
                        rf = luma + (rf - luma) * finalSat
                        gf = luma + (gf - luma) * finalSat
                        bf = luma + (bf - luma) * finalSat
                    }
                }

                // 4. Radial optical vignette
                if (doVignette) {
                    val dx = x - halfW
                    val normDist2 = (dx * dx + dy2) * invMaxDist2
                    val falloff = (normDist2 - 0.18f).coerceAtLeast(0f)
                    val vFactor = (1f - falloff * falloff * vigStrength * 1.4f).coerceIn(0.45f, 1f)
                    rf *= vFactor
                    gf *= vFactor
                    bf *= vFactor
                }

                // 5. Subtle organic film grain (fast xorshift)
                if (doGrain) {
                    var hash = (x * 374761393) xor (y * 668265263)
                    hash = (hash xor (hash ushr 13)) * 1274126177
                    hash = hash xor (hash ushr 16)
                    val n = ((hash and 0xFF).toFloat() / 255f - 0.5f) * grainAmp
                    rf += n
                    gf += n
                    bf += n
                }

                if (doSplit) {
                    val lumN = ((0.299f * rf + 0.587f * gf + 0.114f * bf) / 255f).coerceIn(0f, 1f)
                    val shadowMask = (1f - lumN) * (1f - lumN)
                    val highMask = lumN * lumN
                    if (shadowSplitVec != null) {
                        val s = recipe.splitShadowSat * shadowMask * 70f
                        rf += shadowSplitVec[0] * s
                        gf += shadowSplitVec[1] * s
                        bf += shadowSplitVec[2] * s
                    }
                    if (highlightSplitVec != null) {
                        val s = recipe.splitHighlightSat * highMask * 70f
                        rf += highlightSplitVec[0] * s
                        gf += highlightSplitVec[1] * s
                        bf += highlightSplitVec[2] * s
                    }
                }
                val ri = rf.roundToInt().coerceIn(0, 255)
                val gi = gf.roundToInt().coerceIn(0, 255)
                val bi = bf.roundToInt().coerceIn(0, 255)
                rowPixels[x] = (0xFF shl 24) or (ri shl 16) or (gi shl 8) or bi
            }

                synchronized(output) {
                    output.setPixels(rowPixels, 0, width, 0, y, width, 1)
                }

                if (doNoise && y + 1 < yEnd) {
                    val recycled = prevIdx
                    prevIdx = currIdx
                    currIdx = nextIdx
                    nextIdx = recycled
                    val fillY = min(y + 2, height - 1)
                    fillYCbCrRow(
                        source, fillY, width, rowScratch,
                        yRows[nextIdx], cbRows[nextIdx], crRows[nextIdx]
                    )
                }
            }
        }

        // 6. Fast edge-aware unsharp mask (halo-limited for crisp HP3 detail)
        if (sharpenStrength > 0.03f) {
            applySubtleUnsharpInPlace(output, sharpenStrength)
        }

        // 7. Portrait mode: DSLR-style background blur (subject kept sharp via segmentation)
        if (recipe.portraitFx > 0) {
            val blurred = PortraitBlurProcessor.apply(
                bitmap = output,
                fx = recipe.portraitFx,
                faceCount = faceCount,
                onFallback = onPortraitFallback
            )
            if (blurred !== output) {
                output.recycle()
                return blurred
            }
        }

        return output
    }

    private data class ClarityMask(val values: FloatArray, val gw: Int, val gh: Int)

    private fun buildClarityMask(source: Bitmap): ClarityMask {
        val w = source.width
        val h = source.height
        val gw = (w + 7) / 8
        val gh = (h + 7) / 8
        val sums = FloatArray(gw * gh)
        val counts = IntArray(gw * gh)
        val row = IntArray(w)
        for (y in 0 until h) {
            source.getPixels(row, 0, w, 0, y, w, 1)
            val gy = (y / 8).coerceAtMost(gh - 1)
            for (x in 0 until w) {
                val p = row[x]
                val r = (p shr 16) and 0xFF
                val g = (p shr 8) and 0xFF
                val b = p and 0xFF
                val idx = gy * gw + (x / 8).coerceAtMost(gw - 1)
                sums[idx] += 0.299f * r + 0.587f * g + 0.114f * b
                counts[idx]++
            }
        }
        val values = FloatArray(gw * gh) { i ->
            if (counts[i] > 0) sums[i] / counts[i] / 255f else 0.5f
        }
        return ClarityMask(values, gw, gh)
    }

    private fun fillYCbCrRow(
        source: Bitmap,
        y: Int,
        width: Int,
        scratch: IntArray,
        yOut: FloatArray,
        cbOut: FloatArray,
        crOut: FloatArray
    ) {
        synchronized(source) {
            source.getPixels(scratch, 0, width, 0, y, width, 1)
        }
        for (x in 0 until width) {
            val p = scratch[x]
            val r = (p shr 16) and 0xFF
            val g = (p shr 8) and 0xFF
            val b = p and 0xFF
            yOut[x] = 0.299f * r + 0.587f * g + 0.114f * b
            cbOut[x] = (128f - 0.168736f * r - 0.331264f * g + 0.5f * b).coerceIn(0f, 255f)
            crOut[x] = (128f + 0.5f * r - 0.418688f * g - 0.081312f * b).coerceIn(0f, 255f)
        }
    }

    /** Approximate normalized hue (0..1) from RGB values (all 0..255 as Float). */
    private fun hueOf(r: Float, g: Float, b: Float): Float {
        val rn = r / 255f
        val gn = g / 255f
        val bn = b / 255f
        val maxC = max(rn, max(gn, bn))
        val minC = min(rn, min(gn, bn))
        val d = maxC - minC
        if (d <= 0.0001f) return 0.5f
        return when (maxC) {
            rn -> {
                var h = ((gn - bn) / d) % 6f
                if (h < 0f) h += 6f
                h / 6f
            }
            gn -> ((bn - rn) / d + 2f) / 6f
            else -> ((rn - gn) / d + 4f) / 6f
        }
    }

    private fun buildToneLut(recipe: EnhancementRecipe): IntArray {
        val lut = IntArray(256)
        for (i in 0..255) {
            val v = ToneMath.exposureChannel(i / 255f, recipe.exposureEv).coerceIn(0f, 1f)
            lut[i] = (v * 255f).roundToInt().coerceIn(0, 255)
        }
        return lut
    }

    /**
     * Lightweight 3-row rolling Unsharp Mask so we never duplicate the full 12.5MP buffer.
     * Uses soft coring + clamping to avoid sharpening noise or creating white halos.
     */
    private fun applySubtleUnsharpInPlace(bitmap: Bitmap, strength: Float) {
        val w = bitmap.width
        val h = bitmap.height
        if (w < 3 || h < 3) return

        val amount = strength * 0.58f
        var prevRow = IntArray(w)
        var currRow = IntArray(w)
        var nextRow = IntArray(w)
        val outRow = IntArray(w)

        bitmap.getPixels(prevRow, 0, w, 0, 0, w, 1)
        bitmap.getPixels(currRow, 0, w, 0, 1, w, 1)

        for (y in 1 until h - 1) {
            bitmap.getPixels(nextRow, 0, w, 0, y + 1, w, 1)
            outRow[0] = currRow[0]
            outRow[w - 1] = currRow[w - 1]

            for (x in 1 until w - 1) {
                val c = currRow[x]
                val cr = (c shr 16) and 0xFF
                val cg = (c shr 8) and 0xFF
                val cb = c and 0xFF

                val l = currRow[x - 1]
                val r = currRow[x + 1]
                val u = prevRow[x]
                val d = nextRow[x]

                val avgR = (((l shr 16) and 0xFF) + ((r shr 16) and 0xFF) + ((u shr 16) and 0xFF) + ((d shr 16) and 0xFF)) shr 2
                val avgG = (((l shr 8) and 0xFF) + ((r shr 8) and 0xFF) + ((u shr 8) and 0xFF) + ((d shr 8) and 0xFF)) shr 2
                val avgB = ((l and 0xFF) + (r and 0xFF) + (u and 0xFF) + (d and 0xFF)) shr 2

                val dr = cr - avgR
                val dg = cg - avgG
                val db = cb - avgB

                // Coring: ignore tiny noise fluctuations
                val edgeMag = abs(dr) + abs(dg) + abs(db)
                if (edgeMag < 10) {
                    outRow[x] = c
                } else {
                    val nr = (cr + (dr * amount).roundToInt().coerceIn(-14, 14)).coerceIn(0, 255)
                    val ng = (cg + (dg * amount).roundToInt().coerceIn(-14, 14)).coerceIn(0, 255)
                    val nb = (cb + (db * amount).roundToInt().coerceIn(-14, 14)).coerceIn(0, 255)
                    outRow[x] = (0xFF shl 24) or (nr shl 16) or (ng shl 8) or nb
                }
            }

            bitmap.setPixels(outRow, 0, w, 0, y, w, 1)
            val recycled = prevRow
            prevRow = currRow
            currRow = nextRow
            nextRow = recycled
        }
    }

    /**
     * Overlays a discreet Leica/Xiaomi-style signature footer onto the photo.
     */
    fun applySignatureStamp(
        bitmap: Bitmap,
        sourcePath: String,
        sceneLabel: String
    ): Bitmap {
        val out = bitmap.copy(Bitmap.Config.ARGB_8888, true)
        val w = out.width
        val h = out.height

        // Read basic EXIF to display focal length / aperture / ISO / shutter
        var focalMm = "27mm"
        var aperture = "f/1.65"
        var iso = "ISO"
        var shutter = ""
        runCatching {
            val exif = ExifInterface(sourcePath)
            focalMm = exif.getAttribute(ExifInterface.TAG_FOCAL_LENGTH)?.let { fmtFocal(it) } ?: "27mm"
            aperture = exif.getAttribute(ExifInterface.TAG_F_NUMBER)
                ?.let { raw -> IsoTuning.parseRational(raw)?.let { "f/%.2f".format(it) } }
                ?: "f/1.65"
            iso = exif.getAttribute(ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY)?.let { "ISO $it" } ?: "ISO"
            shutter = exif.getAttribute(ExifInterface.TAG_EXPOSURE_TIME)
                ?.let { raw -> IsoTuning.parseRational(raw)?.let { fmtShutter(it) } } ?: ""
        }

        val text = buildString {
            append("${focalMm}  ${aperture}")
            if (iso.isNotEmpty() && iso != "ISO") append("  $iso")
            if (shutter.isNotEmpty()) append("  $shutter")
            append("   camera")
        }

        val canvas = Canvas(out)
        val density = (2.4f * minOf(w, h) / 1080f).coerceAtLeast(0.5f)
        val textSizePx = (11f * density).roundToInt()
        val padPx = (12f * density).roundToInt()
        val footerH = (26f * density).roundToInt()

        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.textSize = textSizePx.toFloat()
            color = Color.WHITE
            typeface = Typeface.create("sans-serif", Typeface.BOLD)
        }
        val textW = paint.measureText(text)
        val bg = Paint().apply {
            color = Color.argb(150, 8, 11, 14)
        }

        // Semi-transparent footer bar at the bottom
        val barLeft = w / 2f - (textW + padPx * 2f) / 2f
        canvas.drawRoundRect(
            barLeft, h - footerH.toFloat() - 4f,
            barLeft + textW + padPx * 2f, h.toFloat() - 4f,
            6f * density, 6f * density, bg
        )
        canvas.drawText(
            text,
            barLeft + padPx,
            h - footerH / 2f + textSizePx / 2f - 4f * density,
            paint
        )
        return out
    }

    private fun fmtFocal(raw: String): String {
        val mm = IsoTuning.parseRational(raw)?.roundToInt() ?: 27
        return "${mm}mm"
    }

    private fun fmtShutter(sec: Float): String {
        return if (sec >= 1f) "${sec.roundToInt()}s"
        else if (sec > 0f) "1/${(1f / sec).roundToInt()}"
        else ""
    }

    /**
     * Mirrors a bitmap horizontally (used to save front-camera selfies as seen in the mirror).
     */
    fun mirrorHorizontal(bitmap: Bitmap): Bitmap {
        val matrix = Matrix().apply { postScale(-1f, 1f) }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }

    /**
     * Center-crops a bitmap to the requested output aspect ratio (the sensor captures
     * at 4:3 for max resolution, then this gives the user's chosen 16:9 / 1:1 frame).
     */
    fun cropDimensionsFor(width: Int, height: Int, aspect: CaptureAspectRatio): Pair<Int, Int> {
        if (width <= 0 || height <= 0) return width to height
        val ratio = aspect.ratioValue
        // 16:9 and 9:16 are explicit orientations; 4:3 and 1:1 follow the capture's
        // natural portrait/landscape orientation (4:3 -> 3:4 on upright photos).
        val target = when (aspect) {
            CaptureAspectRatio.RATIO_9_16 -> 9f / 16f
            CaptureAspectRatio.RATIO_16_9 -> 16f / 9f
            else -> if (height > width) 1f / ratio else ratio
        }
        val current = width.toFloat() / height.toFloat()
        if (abs(current - target) < 0.008f) return width to height
        return if (current > target) {
            (height * target).roundToInt().coerceIn(1, width) to height
        } else {
            width to (width / target).roundToInt().coerceIn(1, height)
        }
    }

    fun cropToAspectRatio(bitmap: Bitmap, aspect: CaptureAspectRatio): Bitmap {
        val w = bitmap.width
        val h = bitmap.height
        val (newW, newH) = cropDimensionsFor(w, h, aspect)
        if (newW == w && newH == h) return bitmap
        val x = ((w - newW) / 2).coerceAtLeast(0)
        val y = ((h - newH) / 2).coerceAtLeast(0)
        return Bitmap.createBitmap(bitmap, x, y, newW, newH)
    }

    /**
     * Rotates a bitmap by an arbitrary angle and crops to the largest inscribed
     * rectangle with the original aspect ratio, so no black corners ever appear.
     */
    fun rotateDegrees(bitmap: Bitmap, degrees: Float): Bitmap {
        if (abs(degrees) < 0.5f) return bitmap.copy(Bitmap.Config.ARGB_8888, false)
        val w = bitmap.width
        val h = bitmap.height
        val radians = Math.toRadians(degrees.toDouble())
        val cos = abs(kotlin.math.cos(radians)).toFloat()
        val sin = abs(kotlin.math.sin(radians)).toFloat()
        // Largest inscribed axis-aligned rectangle with the same aspect ratio
        val k1 = w / (w * cos + h * sin)
        val k2 = h / (w * sin + h * cos)
        val k = (minOf(k1, k2) * 0.996f).coerceIn(0.2f, 1f)
        val outW = (w * k).roundToInt().coerceAtLeast(1)
        val outH = (h * k).roundToInt().coerceAtLeast(1)
        val output = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        val matrix = Matrix().apply {
            postTranslate(-w / 2f, -h / 2f)
            postRotate(degrees)
            postScale(k, k)
            postTranslate(outW / 2f, outH / 2f)
        }
        canvas.drawBitmap(bitmap, matrix, paint)
        return output
    }

    /**
     * Rotates bitmap upright based on EXIF orientation tag.
     */
    fun applyExifOrientation(bitmap: Bitmap, filePath: String): Bitmap {
        val orientation = runCatching {
            ExifInterface(filePath).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL
            )
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.postRotate(90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.postRotate(-90f)
                matrix.postScale(-1f, 1f)
            }
            else -> return bitmap
        }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }

    /** Reads ISO and shutter speed written by CameraX into the captured JPEG. */
    fun readExifExposure(filePath: String): ExifExposure = runCatching {
        val exif = ExifInterface(filePath)
        ExifExposure(
            iso = IsoTuning.parseIso(exif.getAttribute(ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY)),
            shutterSec = IsoTuning.parseRational(exif.getAttribute(ExifInterface.TAG_EXPOSURE_TIME))
        )
    }.getOrDefault(ExifExposure())

    /**
     * Computes a fast LiveAnalysis snapshot directly from an Android Bitmap
     * (used by the Post-Photo Studio and PhotoEvaluator).
     */
    fun analyzeBitmap(bitmap: Bitmap, faceCount: Int = 0): LiveAnalysis {
        val w = bitmap.width
        val h = bitmap.height
        val stepX = max(1, w / 48)
        val stepY = max(1, h / 48)

        val bins = IntArray(32)
        var count = 0
        var sumY = 0.0
        var sumY2 = 0.0
        var centerY = 0.0
        var centerN = 0
        var borderY = 0.0
        var borderN = 0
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
        var clipped = 0
        var crushed = 0
        var upperBlue = 0
        var upperN = 0
        var edgeSum = 0.0
        var edgeN = 0

        val rowPixels = IntArray(w)
        var loadedY = -1
        var y = 0
        while (y < h) {
            if (loadedY != y) {
                synchronized(bitmap) {
                    bitmap.getPixels(rowPixels, 0, w, 0, y, w, 1)
                }
                loadedY = y
            }
            var x = 0
            while (x < w) {
                val c = rowPixels[x]
                val r = (c shr 16) and 0xFF
                val g = (c shr 8) and 0xFF
                val b = c and 0xFF
                val luma = 0.299f * r + 0.587f * g + 0.114f * b

                sumY += luma
                sumY2 += luma * luma
                sumR += r
                sumG += g
                sumB += b
                val warmthSample = (r - b) / 255f

                val maxC = max(r, max(g, b))
                val minC = min(r, min(g, b))
                if (maxC > 10) sumSat += (maxC - minC).toFloat() / maxC

                bins[((luma * 31f) / 255f).roundToInt().coerceIn(0, 31)]++
                if (luma >= 246f) clipped++
                if (luma <= 14f) crushed++

                val nx = x.toFloat() / w
                val ny = y.toFloat() / h
                if (nx in 0.28f..0.72f && ny in 0.25f..0.75f) {
                    centerY += luma
                    centerN++
                } else {
                    borderY += luma
                    borderN++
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

                if (ny < 0.38f) {
                    upperN++
                    if (b > r + 14 && b > g - 6 && luma > 95f) upperBlue++
                }

                if (x + stepX < w) {
                    val c2 = rowPixels[x + stepX]
                    val l2 = 0.299f * ((c2 shr 16) and 0xFF) +
                        0.587f * ((c2 shr 8) and 0xFF) +
                        0.114f * (c2 and 0xFF)
                    edgeSum += abs(l2 - luma)
                    edgeN++
                }

                count++
                x += stepX
            }
            y += stepY
        }

        if (count == 0) return LiveAnalysis()
        val meanY = (sumY / count).toFloat()
        val stdY = sqrt(max(0.0, (sumY2 / count) - meanY * meanY)).toFloat()
        val avgR = (sumR / count).toFloat()
        val avgG = (sumG / count).toFloat()
        val avgB = (sumB / count).toFloat()
        val warmth = ((avgR - avgB) / 255f).coerceIn(-1f, 1f)
        val centerWarmth = if (centerWarmN > 0) (centerWarmSum / centerWarmN).toFloat().coerceIn(-1f, 1f) else 0f
        val upperWarmth = if (upperWarmN > 0) (upperWarmSum / upperWarmN).toFloat().coerceIn(-1f, 1f) else 0f
        val lowerWarmth = if (lowerWarmN > 0) (lowerWarmSum / lowerWarmN).toFloat().coerceIn(-1f, 1f) else 0f
        val clippedPct = (clipped * 100f) / count
        val crushedPct = (crushed * 100f) / count
        val satMean = (sumSat / count).toFloat()
        val upperBlueScore = if (upperN > 0) upperBlue.toFloat() / upperN else 0f
        val sharp = if (edgeN > 0) ((edgeSum / edgeN) / 28f).toFloat().coerceIn(0f, 1f) else 0.5f

        val maxBin = (bins.maxOrNull() ?: 1).coerceAtLeast(1)
        val hist = FloatArray(32) { bins[it].toFloat() / maxBin }

        val cY = if (centerN > 0) (centerY / centerN).toFloat() else meanY
        val bY = if (borderN > 0) (borderY / borderN).toFloat() else meanY

        val scene = when {
            meanY < 68f || crushedPct > 28f -> SceneType.LOW_LIGHT
            bY - cY > 42f && clippedPct > 4f -> SceneType.BACKLIGHT
            clippedPct > 11f || meanY > 190f -> SceneType.HARSH_SUN
            stdY < 26f && sharp < 0.22f -> SceneType.HAZY_LENS
            upperBlueScore > 0.26f && meanY > 105f -> SceneType.LANDSCAPE
            meanY in 115f..248f && satMean < 0.20f && stdY > 34f &&
                sharp > 0.34f && clippedPct < 6f -> SceneType.DOCUMENT
            upperWarmth > 0.16f && warmth > 0.15f && meanY in 80f..195f &&
                satMean > 0.26f && upperBlueScore < 0.26f -> SceneType.SUNSET
            centerWarmth > 0.15f && lowerWarmth > 0.10f && warmth > 0.12f &&
                satMean > 0.24f && centerWarmth >= upperWarmth + 0.03f -> SceneType.FOOD_HOT
            warmth > 0.14f && satMean > 0.26f -> SceneType.FOOD_WARM
            else -> SceneType.BALANCED
        }

        return LiveAnalysis(
            meanLuma = meanY,
            stdLuma = stdY,
            centerLuma = cY,
            borderLuma = bY,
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
            upperBlueScore = upperBlueScore,
            sharpnessMetric = sharp,
            histogram = hist,
            scene = sceneWithPortrait(scene, faceCount),
            faceCount = faceCount
        )
    }

    private val PRESERVED_EXIF_TAGS = listOf(
        ExifInterface.TAG_MAKE,
        ExifInterface.TAG_MODEL,
        ExifInterface.TAG_LENS_MAKE,
        ExifInterface.TAG_LENS_MODEL,
        ExifInterface.TAG_DATETIME,
        ExifInterface.TAG_DATETIME_ORIGINAL,
        ExifInterface.TAG_DATETIME_DIGITIZED,
        ExifInterface.TAG_OFFSET_TIME,
        ExifInterface.TAG_OFFSET_TIME_ORIGINAL,
        ExifInterface.TAG_OFFSET_TIME_DIGITIZED,
        ExifInterface.TAG_EXPOSURE_TIME,
        ExifInterface.TAG_F_NUMBER,
        ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY,
        ExifInterface.TAG_FOCAL_LENGTH,
        ExifInterface.TAG_FOCAL_LENGTH_IN_35MM_FILM,
        ExifInterface.TAG_APERTURE_VALUE,
        ExifInterface.TAG_SHUTTER_SPEED_VALUE,
        ExifInterface.TAG_BRIGHTNESS_VALUE,
        ExifInterface.TAG_EXPOSURE_BIAS_VALUE,
        ExifInterface.TAG_EXPOSURE_MODE,
        ExifInterface.TAG_EXPOSURE_PROGRAM,
        ExifInterface.TAG_METERING_MODE,
        ExifInterface.TAG_LIGHT_SOURCE,
        ExifInterface.TAG_FLASH,
        ExifInterface.TAG_WHITE_BALANCE,
        ExifInterface.TAG_SCENE_CAPTURE_TYPE,
        ExifInterface.TAG_DIGITAL_ZOOM_RATIO,
        ExifInterface.TAG_MAX_APERTURE_VALUE,
        ExifInterface.TAG_SUBJECT_DISTANCE,
        ExifInterface.TAG_GPS_LATITUDE,
        ExifInterface.TAG_GPS_LATITUDE_REF,
        ExifInterface.TAG_GPS_LONGITUDE,
        ExifInterface.TAG_GPS_LONGITUDE_REF,
        ExifInterface.TAG_GPS_ALTITUDE,
        ExifInterface.TAG_GPS_ALTITUDE_REF,
        ExifInterface.TAG_GPS_TIMESTAMP,
        ExifInterface.TAG_GPS_DATESTAMP,
        ExifInterface.TAG_GPS_PROCESSING_METHOD
    )

    /**
     * Copies all photography EXIF tags (camera/exposure/GPS/lens/etc.) from source JPEG to
     * processed JPEG, normalizing orientation and writing the Camera catalog description.
     */
    fun copyExif(sourcePath: String, destPath: String, description: String) {
        runCatching {
            val dst = ExifInterface(destPath)
            runCatching {
                val src = ExifInterface(sourcePath)
                for (tag in PRESERVED_EXIF_TAGS) {
                    src.getAttribute(tag)?.let { value ->
                        if (value.isNotEmpty()) dst.setAttribute(tag, value)
                    }
                }
            }
            dst.setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL.toString())
            dst.setAttribute(ExifInterface.TAG_SOFTWARE, "camera (Motor Inteligente G99)")
            dst.setAttribute(ExifInterface.TAG_IMAGE_DESCRIPTION, description)
            dst.saveAttributes()
        }
    }

    /** Writes only catalog metadata when no source EXIF is available. */
    fun writeDescription(destPath: String, description: String) {
        runCatching {
            val dst = ExifInterface(destPath)
            dst.setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL.toString())
            dst.setAttribute(ExifInterface.TAG_SOFTWARE, "camera (Motor Inteligente G99)")
            dst.setAttribute(ExifInterface.TAG_IMAGE_DESCRIPTION, description)
            dst.saveAttributes()
        }
    }
}
