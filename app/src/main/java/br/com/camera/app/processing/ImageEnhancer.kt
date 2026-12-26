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
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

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
        enableSmartSceneTuning: Boolean
    ): EnhancementRecipe {
        val base = preset.baseRecipe
        if (!enableSmartSceneTuning || analysis == null || preset.isMonochrome) return base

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
        if (analysis.warmthScore > 0.15f && scene != SceneType.FOOD_WARM) {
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

        return EnhancementRecipe(
            exposureEv = ev.coerceIn(-0.8f, 0.8f),
            contrast = contrast.coerceIn(-0.30f, 0.25f),
            highlights = highlights.coerceIn(-0.35f, 0.35f),
            shadows = shadows.coerceIn(-0.35f, 0.35f),
            saturation = saturation.coerceIn(-1f, 0.25f),
            vibrance = vibrance.coerceIn(-0.3f, 0.26f),
            temperature = temp.coerceIn(-0.25f, 0.25f),
            tint = tint.coerceIn(-0.25f, 0.25f),
            sharpness = sharpness.coerceIn(0f, 0.35f),
            vignette = vignette.coerceIn(0f, 0.25f),
            grain = grain.coerceIn(0f, 0.45f),
            dehaze = dehaze.coerceIn(0f, 0.42f),
            clarity = clarity.coerceIn(-0.3f, 0.22f),
            noiseReduction = noiseReduction.coerceIn(0f, 0.7f)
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

        return listOf(
            StudioVariation(
                id = "ia_natural",
                label = "IA Natural",
                subtitle = "Equilíbrio fiel à cena",
                recipe = clamp(base)
            ),
            StudioVariation(
                id = "ia_viva",
                label = "IA Cor Viva",
                subtitle = "Mais cor e saturação",
                recipe = clamp(
                    base.copy(
                        vibrance = base.vibrance + 0.11f,
                        saturation = base.saturation + 0.05f,
                        contrast = base.contrast + 0.03f,
                        clarity = base.clarity + 0.03f,
                        dehaze = base.dehaze + 0.03f
                    )
                )
            ),
            StudioVariation(
                id = "ia_quente",
                label = "IA Quente",
                subtitle = "Balanço de branco dourado",
                recipe = clamp(
                    base.copy(
                        temperature = base.temperature + 0.11f,
                        tint = base.tint + 0.03f,
                        highlights = base.highlights - 0.02f,
                        vibrance = base.vibrance + 0.03f
                    )
                )
            ),
            StudioVariation(
                id = "ia_fria",
                label = "IA Frio Cinema",
                subtitle = "WB frio e contraste",
                recipe = clamp(
                    base.copy(
                        temperature = base.temperature - 0.10f,
                        tint = base.tint - 0.02f,
                        contrast = base.contrast + 0.05f,
                        highlights = base.highlights - 0.04f,
                        shadows = base.shadows + 0.04f,
                        vignette = base.vignette + 0.07f,
                        saturation = base.saturation - 0.02f
                    )
                )
            ),
            StudioVariation(
                id = "ia_noturna",
                label = "IA Noturno (ISO)",
                subtitle = if (lowLight) "Sombras + limpeza de ruído" else "Limpeza de ruído e luz suave",
                recipe = clamp(
                    base.copy(
                        exposureEv = base.exposureEv + if (lowLight) 0.16f else 0.06f,
                        shadows = base.shadows + 0.14f,
                        highlights = base.highlights - 0.10f,
                        noiseReduction = 0.45f,
                        clarity = base.clarity - 0.02f,
                        sharpness = base.sharpness - 0.03f,
                        temperature = base.temperature + 0.02f
                    )
                )
            )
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
        onPortraitFallback: (() -> Unit)? = null
    ): Bitmap {
        val width = source.width
        val height = source.height
        val output = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)

        // Precompute 256-entry tonal LUT (Exposure + Shadows + Highlights + S-curve Contrast)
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
        val doNoise = recipe.noiseReduction > 0.02f
        val noiseK = (recipe.noiseReduction * 0.9f).coerceIn(0f, 0.85f)
        val doHsl = abs(recipe.hueSat) > 0.01f || abs(recipe.hueLum) > 0.01f
        val hueCenter = recipe.hueTarget * 0.5f + 0.5f // normalize to 0..1 (0=red, 1/6..= yellow..)
        val doSplit = abs(recipe.splitShadowSat) > 0.005f || abs(recipe.splitHighlightSat) > 0.005f
        val doCurve = abs(recipe.curveShadows) > 0.005f || abs(recipe.curveMids) > 0.005f || abs(recipe.curveHighlights) > 0.005f

        val halfW = width * 0.5f
        val halfH = height * 0.5f
        val invMaxDist2 = 1f / (halfW * halfW + halfH * halfH).coerceAtLeast(1f)

        val rowPixels = IntArray(width)
        var rngState = 133791L

        val prevRow = IntArray(width)
        val nextRow = IntArray(width)

        for (y in 0 until height) {
            source.getPixels(rowPixels, 0, width, 0, y, width, 1)
            val dy = y - halfH
            val dy2 = dy * dy

            // Clarity/denoise neighbours: copy edge rows inward when at the image border
            if (doClarity || doNoise) {
                if (y > 0) source.getPixels(prevRow, 0, width, 0, y - 1, width, 1)
                else System.arraycopy(rowPixels, 0, prevRow, 0, width)
                if (y + 1 < height) source.getPixels(nextRow, 0, width, 0, y + 1, width, 1)
                else System.arraycopy(rowPixels, 0, nextRow, 0, width)
            }

            for (x in 0 until width) {
                val p = rowPixels[x]
                var r = (p shr 16) and 0xFF
                var g = (p shr 8) and 0xFF
                var b = p and 0xFF

                // 0. Clarity: local micro-contrast using simple 4-neighbour average (pre-LUT)
                //    + optional edge-preserving noise cleanup for high-ISO / night shots
                if (doClarity || doNoise) {
                    var avgR = 0
                    var avgG = 0
                    var avgB = 0
                    var n = 0
                    if (x > 0) { val q = rowPixels[x - 1]; avgR += (q shr 16) and 0xFF; avgG += (q shr 8) and 0xFF; avgB += q and 0xFF; n++ }
                    if (x + 1 < width) { val q = rowPixels[x + 1]; avgR += (q shr 16) and 0xFF; avgG += (q shr 8) and 0xFF; avgB += q and 0xFF; n++ }
                    if (y > 0) { val q = prevRow[x]; avgR += (q shr 16) and 0xFF; avgG += (q shr 8) and 0xFF; avgB += q and 0xFF; n++ }
                    if (y + 1 < height) { val q = nextRow[x]; avgR += (q shr 16) and 0xFF; avgG += (q shr 8) and 0xFF; avgB += q and 0xFF; n++ }
                    if (n > 0) {
                        avgR /= n; avgG /= n; avgB /= n
                        if (doClarity) {
                            val amount = clarityK
                            r = (r + (r - avgR) * amount).roundToInt().coerceIn(0, 255)
                            g = (g + (g - avgG) * amount).roundToInt().coerceIn(0, 255)
                            b = (b + (b - avgB) * amount).roundToInt().coerceIn(0, 255)
                        }
                        if (doNoise) {
                            // Edge-preserving blend: smooth low-contrast (noise) areas, keep edges
                            val diff = abs(r - avgR) + abs(g - avgG) + abs(b - avgB)
                            val w = noiseK * (1f - (diff / 64f)).coerceIn(0f, 1f)
                            if (w > 0.01f) {
                                r = (r + (avgR - r) * w).roundToInt().coerceIn(0, 255)
                                g = (g + (avgG - g) * w).roundToInt().coerceIn(0, 255)
                                b = (b + (avgB - b) * w).roundToInt().coerceIn(0, 255)
                            }
                        }
                    }
                }

                // 1. Tone LUT per channel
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
                    // 2. White balance
                    rf = r * rMult
                    gf = g * gMult
                    bf = b * bMult

                    // 3. Saturation + skin-safe Vibrance
                    val luma = 0.299f * rf + 0.587f * gf + 0.114f * bf
                    val maxC = max(rf, max(gf, bf))
                    val minC = min(rf, min(gf, bf))
                    val curSat = if (maxC > 1f) (maxC - minC) / maxC else 0f

                    // Skin tone protection mask (warm orange/peach hues get gentler vibrance)
                    val isWarmSkin = rf > gf && gf > bf && (rf - bf) > 15f && (rf - bf) < 110f
                    val skinDamp = if (isWarmSkin) 0.42f else 1.0f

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
                    rngState = rngState xor (rngState shl 13)
                    rngState = rngState xor (rngState shr 7)
                    rngState = rngState xor (rngState shl 17)
                    val n = (((rngState and 0xFFL).toFloat() / 255f) - 0.5f) * grainAmp
                    rf += n
                    gf += n
                    bf += n
                }

                if (doSplit) {
                    val lumN = (0.299f * rf + 0.587f * gf + 0.114f * bf) / 255f
                    val shadowMask = (1f - lumN).coerceIn(0f, 1f).let { it * it }
                    val highMask = lumN.coerceIn(0f, 1f).let { it * it }
                    if (abs(recipe.splitShadowSat) > 0.005f) {
                        val s = recipe.splitShadowSat * shadowMask * 70f
                        val h = recipe.splitShadowHue
                        rf += (0.5f + 0.5f * kotlin.math.cos(6.2831853f * (h - 0.0f))) * s
                        gf += (0.5f + 0.5f * kotlin.math.cos(6.2831853f * (h - 0.333f))) * s
                        bf += (0.5f + 0.5f * kotlin.math.cos(6.2831853f * (h - 0.667f))) * s
                    }
                    if (abs(recipe.splitHighlightSat) > 0.005f) {
                        val s = recipe.splitHighlightSat * highMask * 70f
                        val h = recipe.splitHighlightHue
                        rf += (0.5f + 0.5f * kotlin.math.cos(6.2831853f * (h - 0.0f))) * s
                        gf += (0.5f + 0.5f * kotlin.math.cos(6.2831853f * (h - 0.333f))) * s
                        bf += (0.5f + 0.5f * kotlin.math.cos(6.2831853f * (h - 0.667f))) * s
                    }
                }
                if (doCurve) {
                    val lumN = (0.299f * rf + 0.587f * gf + 0.114f * bf) / 255f
                    val n = lumN.coerceIn(0f, 1f)
                    val lift = (recipe.curveShadows * (1f - n) * (1f - n) +
                        recipe.curveMids * 4f * n * (1f - n) +
                        recipe.curveHighlights * n * n) * 58f
                    rf += lift; gf += lift; bf += lift
                }

                val ri = rf.roundToInt().coerceIn(0, 255)
                val gi = gf.roundToInt().coerceIn(0, 255)
                val bi = bf.roundToInt().coerceIn(0, 255)
                rowPixels[x] = (0xFF shl 24) or (ri shl 16) or (gi shl 8) or bi
            }

            output.setPixels(rowPixels, 0, width, 0, y, width, 1)
        }

        // 6. Fast edge-aware unsharp mask (halo-limited for crisp HP3 detail)
        if (recipe.sharpness > 0.03f) {
            applySubtleUnsharpInPlace(output, recipe.sharpness)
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
        val evGain = 2.0.pow(recipe.exposureEv.toDouble() * 0.85).toFloat()
        val contrastK = recipe.contrast * 0.85f
        val shadowLift = recipe.shadows * 0.36f
        val highlightRecover = recipe.highlights * 0.38f
        val dehaze = recipe.dehaze.coerceIn(0f, 0.8f)
        val dehazeBlack = dehaze * 0.045f

        for (i in 0..255) {
            var v = (i / 255f) * evGain
            v = v.coerceIn(0f, 1f)

            // Shadow lift affects darker tones smoothly
            val shadowMask = (1f - v) * (1f - v)
            v += shadowLift * shadowMask * v.coerceAtLeast(0.08f) * 2.1f

            // Highlight recovery compresses bright tones gently without graying mids
            val highlightMask = v * v
            v += highlightRecover * highlightMask * (1f - v * 0.15f)
            v = v.coerceIn(0f, 1f)

            // Smooth S-curve contrast around mid-gray
            if (abs(contrastK) > 0.005f) {
                val centered = v - 0.5f
                val s = v + contrastK * centered * (1f - 4f * centered * centered) * 1.45f
                v = s.coerceIn(0f, 1f)
            }

            // Dehaze: remove atmospheric veil (raise black point) + S-curve contrast
            if (dehaze > 0.005f) {
                v = ((v - dehazeBlack) / (1f - dehazeBlack)).coerceIn(0f, 1f)
                val centered = v - 0.5f
                v = (v + dehaze * 0.26f * centered * (1f - 4f * centered * centered) * 1.45f).coerceIn(0f, 1f)
            }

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
            aperture = exif.getAttribute(ExifInterface.TAG_F_NUMBER)?.let { "f/%.2f".format(it.toFloat()) } ?: "f/1.65"
            iso = exif.getAttribute(ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY)?.let { "ISO $it" } ?: "ISO"
            shutter = exif.getAttribute(ExifInterface.TAG_EXPOSURE_TIME)?.let { fmtShutter(it.toFloat()) } ?: ""
        }

        val text = buildString {
            append("${focalMm}  ${aperture}")
            if (iso.isNotEmpty() && iso != "ISO") append("  $iso")
            if (shutter.isNotEmpty()) append("  $shutter")
            append("   camera")
        }

        val canvas = Canvas(out)
        val density = 2.4f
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
        val mm = raw.toFloatOrNull()?.roundToInt() ?: 27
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
    fun cropToAspectRatio(bitmap: Bitmap, aspect: CaptureAspectRatio): Bitmap {
        val ratio = aspect.ratioValue
        val w = bitmap.width
        val h = bitmap.height
        val target = if (h > w) 1f / ratio else ratio
        val current = w.toFloat() / h.toFloat()
        if (abs(current - target) < 0.008f) return bitmap
        val newW: Int
        val newH: Int
        if (current > target) {
            newH = h
            newW = (h * target).roundToInt().coerceIn(1, w)
        } else {
            newW = w
            newH = (w / target).roundToInt().coerceIn(1, h)
        }
        val x = ((w - newW) / 2).coerceAtLeast(0)
        val y = ((h - newH) / 2).coerceAtLeast(0)
        val cropped = Bitmap.createBitmap(bitmap, x, y, newW, newH)
        if (cropped !== bitmap) {
            bitmap.recycle()
            return cropped
        }
        return bitmap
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
            else -> return bitmap
        }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }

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
        var clipped = 0
        var crushed = 0
        var upperBlue = 0
        var upperN = 0
        var edgeSum = 0.0
        var edgeN = 0

        var y = 0
        while (y < h) {
            var x = 0
            while (x < w) {
                val c = bitmap.getPixel(x, y)
                val r = Color.red(c)
                val g = Color.green(c)
                val b = Color.blue(c)
                val luma = 0.299f * r + 0.587f * g + 0.114f * b

                sumY += luma
                sumY2 += luma * luma
                sumR += r
                sumG += g
                sumB += b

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

                if (ny < 0.38f) {
                    upperN++
                    if (b > r + 14 && b > g - 6 && luma > 95f) upperBlue++
                }

                if (x + stepX < w) {
                    val c2 = bitmap.getPixel(x + stepX, y)
                    val l2 = 0.299f * Color.red(c2) + 0.587f * Color.green(c2) + 0.114f * Color.blue(c2)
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
            saturationMean = satMean,
            upperBlueScore = upperBlueScore,
            sharpnessMetric = sharp,
            histogram = hist,
            scene = if (faceCount > 0) SceneType.PORTRAIT else scene,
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
