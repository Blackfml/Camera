package br.com.camera.app.model


import android.util.Size
import androidx.compose.runtime.Immutable

@Immutable
enum class CameraMode(val label: String) {
    NORMAL("FOTO"),
    AUTO_PRO("AUTO IA"),
    FIP("FIP"),
    PORTRAIT("RETRATO"),
    NIGHT("NOITE"),
    MANUAL("PRO"),
    VIDEO("VÍDEO")
}

enum class FipStyle(val label: String) {
    DEFAULT("Padrão"),
    RICH_CONTRAST("Contraste"),
    WARM("Quente"),
    COOL("Frio");

    /** Receita deliberadamente sutil usada apenas no preview ao vivo. */
    fun previewRecipe(): EnhancementRecipe = when (this) {
        DEFAULT -> EnhancementRecipe(
            contrast = 0.01f, highlights = -0.02f, shadows = 0.02f,
            vibrance = 0.02f, temperature = 0.01f
        )
        RICH_CONTRAST -> EnhancementRecipe(
            contrast = 0.035f, highlights = -0.03f, shadows = 0.02f,
            vibrance = 0.03f, temperature = 0.005f
        )
        WARM -> EnhancementRecipe(
            contrast = 0.01f, highlights = -0.02f, shadows = 0.02f,
            vibrance = 0.02f, temperature = 0.03f, tint = 0.006f
        )
        COOL -> EnhancementRecipe(
            contrast = 0.015f, highlights = -0.02f, shadows = 0.02f,
            vibrance = 0.02f, temperature = -0.028f, tint = -0.003f
        )
    }
}

enum class VideoCodec(val label: String, val mime: String) {
    H264("H.264", "video/avc"),
    HEVC("H.265/HEVC", "video/hevc")
}

enum class VideoStabilizationMode(val label: String) {
    OIS_EIS("OIS + EIS"),
    OIS_ONLY("Só OIS"),
    EIS_ONLY("Só EIS"),
    OFF("Desligada")
}

enum class LongExposureMode(val label: String, val durationSec: Int) {
    OFF("Desligada", 0),
    TRAILS_2S("Light Trails 2s", 2),
    TRAILS_4S("Light Trails 4s", 4),
    TRAILS_8S("Light Trails 8s", 8)
}

enum class TimelapseInterval(val label: String, val seconds: Int) {
    OFF("Desligado", 0),
    ONE("1s", 1),
    TWO("2s", 2),
    FIVE("5s", 5)
}

@Immutable
enum class VideoQuality(
    val label: String,
    val shortLabel: String,
    val bitrate: Int
) {
    UHD("4K · alta taxa", "4K", 42_000_000),
    FHD("Full HD · alta taxa", "1080p", 20_000_000),
    HD("HD · alta taxa", "720p", 10_000_000)
}

enum class CaptureAspectRatio(val label: String, val ratioValue: Float) {
    RATIO_4_3("4:3", 4f / 3f),     // Native full sensor area (best quality on HP3!)
    RATIO_16_9("16:9", 16f / 9f),  // Horizontal widescreen frame
    RATIO_9_16("9:16", 9f / 16f),  // Vertical full-screen frame (Reels/Shorts)
    RATIO_1_1("1:1", 1f)
}

enum class GridOverlayType(val label: String) {
    NONE("Sem grade"),
    THIRDS("Terços 3×3"),
    GOLDEN_SPIRAL("Proporção Áurea"),
    SYMMETRY("Simetria"),
    PORTRAIT("Rosto"),
    MEDIUM_FEMALE("Meio corpo"),
    MEDIUM_MALE("Meio corpo M"),
    FULL_BODY("Corpo inteiro"),
    COUPLE("Casal"),
    SELFIE_MIRROR("Selfie espelho"),
    PRODUCT("Produto"),
    FOOD_PLATE("Prato de comida"),
    FLAT_LAY("Mesa / Comida")
}

enum class FlashOption(val label: String) {
    OFF("Off"),
    AUTO("Auto"),
    ON("On")
}

enum class TimerOption(val seconds: Int, val label: String) {
    OFF(0, "Off"),
    THREE(3, "3s"),
    TEN(10, "10s")
}

enum class WhiteBalanceMode(val label: String) {
    AUTO("AWB"),
    DAYLIGHT("Sol"),
    CLOUDY("Nublado"),
    TUNGSTEN("Quente"),
    FLUORESCENT("Fria")
}

enum class SceneType(val label: String) {
    BALANCED("Luz Equilibrada"),
    BACKLIGHT("Contra-luz"),
    LOW_LIGHT("Pouca Luz"),
    HARSH_SUN("Sol Forte"),
    PORTRAIT("Retrato"),
    LANDSCAPE("Paisagem / Céu"),
    SUNSET("Pôr do sol"),
    FOOD_HOT("Comida quente"),
    DOCUMENT("Documento / Texto"),
    FOOD_WARM("Comida / Quente"),
    HAZY_LENS("Lente / Neblina")
}

enum class TipSeverity {
    GOOD,     // Emerald: ready to shoot!
    ADJUST,   // Amber: quick fix recommended
    CREATIVE  // Cyan: framing / artistic suggestion
}

enum class PhotoPreset(
    val id: String,
    val label: String,
    val subtitle: String,
    val baseRecipe: EnhancementRecipe
) {
    AUTO_AI(
        id = "auto_ai",
        label = "Auto IA",
        subtitle = "Adapta luz, cor e nitidez conforme a cena",
        baseRecipe = EnhancementRecipe(
            exposureEv = 0f,
            contrast = 0.06f,
            highlights = -0.10f,
            shadows = 0.12f,
            saturation = 0.01f,
            vibrance = 0.11f,
            temperature = 0.01f,
            tint = 0f,
            sharpness = 0.12f,
            vignette = 0.03f,
            grain = 0f,
            dehaze = 0.05f,
            clarity = 0.04f
        )
    ),
    NATURAL_PRO(
        id = "natural_pro",
        label = "Natural",
        subtitle = "Cores fiéis e nitidez suave, estilo DSLR",
        baseRecipe = EnhancementRecipe(
            contrast = 0.04f,
            highlights = -0.06f,
            shadows = 0.06f,
            saturation = 0f,
            vibrance = 0.06f,
            sharpness = 0.10f
        )
    ),
    FIP_NATURAL(
        id = "fip_natural",
        label = "FIP Natural",
        subtitle = "Fusão HDR, luz limpa e cor natural de iPhone",
        baseRecipe = EnhancementRecipe(
            contrast = 0.02f,
            highlights = -0.04f,
            shadows = 0.04f,
            saturation = 0f,
            vibrance = 0.03f,
            temperature = 0.015f,
            sharpness = 0.10f
        )
    ),
    PORTRAIT_WARM(
        id = "portrait_warm",
        label = "Retrato",
        subtitle = "Pele saudável, contraste macio e calor leve",
        baseRecipe = EnhancementRecipe(
            contrast = -0.02f,
            highlights = -0.12f,
            shadows = 0.18f,
            saturation = -0.04f,
            vibrance = 0.12f,
            temperature = 0.10f,
            tint = 0.04f,
            sharpness = 0.12f,
            vignette = 0.12f
        )
    ),
    VIVID_LANDSCAPE(
        id = "vivid_landscape",
        label = "Paisagem",
        subtitle = "Céu profundo, verdes vivos e micro-contraste",
        baseRecipe = EnhancementRecipe(
            contrast = 0.16f,
            highlights = -0.22f,
            shadows = 0.16f,
            saturation = 0.08f,
            vibrance = 0.24f,
            temperature = -0.03f,
            sharpness = 0.30f,
            vignette = 0.08f
        )
    ),
    CLEAN_NIGHT(
        id = "clean_night",
        label = "Noite",
        subtitle = "Controla luzes fortes e abre sombras sem lavar",
        baseRecipe = EnhancementRecipe(
            exposureEv = 0.10f,
            contrast = 0.06f,
            highlights = -0.22f,
            shadows = 0.20f,
            saturation = 0f,
            vibrance = 0.08f,
            temperature = -0.01f,
            sharpness = 0.03f,
            vignette = 0.08f,
            dehaze = 0.02f,
            clarity = 0.02f,
            noiseReduction = 0.40f
        )
    ),
    FOOD_APPETITE(
        id = "food_appetite",
        label = "Comida",
        subtitle = "Calor apetitoso, detalhes nítidos e brilho limpo",
        baseRecipe = EnhancementRecipe(
            exposureEv = 0.08f,
            contrast = 0.12f,
            highlights = -0.10f,
            shadows = 0.14f,
            saturation = 0.06f,
            vibrance = 0.22f,
            temperature = 0.14f,
            tint = 0.02f,
            sharpness = 0.28f,
            vignette = 0.10f
        )
    ),
    FILM_35MM(
        id = "film_35mm",
        label = "Filme 35mm",
        subtitle = "Realces macios, toque quente e grão sutil",
        baseRecipe = EnhancementRecipe(
            contrast = 0.06f,
            highlights = -0.18f,
            shadows = 0.12f,
            saturation = -0.08f,
            vibrance = 0.10f,
            temperature = 0.12f,
            tint = -0.03f,
            sharpness = 0.08f,
            vignette = 0.20f,
            grain = 0.22f
        )
    ),
    BW_EDITORIAL(
        id = "bw_editorial",
        label = "P&B Pro",
        subtitle = "Preto e branco dramático de alto contraste",
        baseRecipe = EnhancementRecipe(
            contrast = 0.28f,
            highlights = -0.12f,
            shadows = 0.10f,
            saturation = -1.0f,
            vibrance = 0f,
            sharpness = 0.26f,
            vignette = 0.18f,
            grain = 0.12f
        )
    );

    val isMonochrome: Boolean get() = this == BW_EDITORIAL
}

enum class StudioLookPreset(
    val id: String,
    val label: String,
    val subtitle: String,
    val recipe: EnhancementRecipe
) {
    ESTRADA_TEAL(
        id = "estrada_teal",
        label = "Estrada Teal",
        subtitle = "Céu ciano profundo, sombras frias e nitidez limpa",
        recipe = EnhancementRecipe(
            contrast = 0.14f, highlights = -0.18f, shadows = 0.06f, dehaze = 0.14f,
            clarity = 0.08f, saturation = 0.06f, vibrance = 0.18f, temperature = -0.06f,
            tint = -0.03f, sharpness = 0.16f, vignette = 0.08f,
            splitShadowHue = 0.56f, splitShadowSat = 0.18f,
            splitHighlightHue = 0.53f, splitHighlightSat = 0.06f,
            curveShadows = -0.06f
        )
    ),
    TEMPESTADE_AMBAR(
        id = "tempestade_ambar",
        label = "Tempestade Âmbar",
        subtitle = "Nuvens densas e pôr do sol dourado dramático",
        recipe = EnhancementRecipe(
            contrast = 0.12f, highlights = -0.26f, shadows = 0.10f, dehaze = 0.16f,
            clarity = 0.10f, saturation = 0.04f, vibrance = 0.16f, temperature = 0.14f,
            tint = 0.02f, sharpness = 0.14f, vignette = 0.14f,
            splitShadowHue = 0.65f, splitShadowSat = 0.08f,
            splitHighlightHue = 0.08f, splitHighlightSat = 0.20f,
            curveShadows = -0.04f, curveHighlights = -0.08f
        )
    ),
    GOLDEN_RETRATO(
        id = "golden_retrato",
        label = "Golden Retrato",
        subtitle = "Luz dourada de janela, sombras quentes e grão sutil",
        recipe = EnhancementRecipe(
            exposureEv = -0.06f, contrast = 0.10f, highlights = -0.14f, shadows = -0.06f,
            saturation = 0.02f, vibrance = 0.12f, temperature = 0.18f, tint = 0.03f,
            clarity = -0.04f, sharpness = 0.08f, vignette = 0.18f, grain = 0.10f,
            splitShadowHue = 0.07f, splitShadowSat = 0.10f,
            splitHighlightHue = 0.09f, splitHighlightSat = 0.16f,
            curveShadows = -0.08f, curveMids = 0.04f
        )
    ),
    EDITORIAL_NUBLADO(
        id = "editorial_nublado",
        label = "Editorial Nublado",
        subtitle = "Fílmico suave, baixa saturação e verdes frios",
        recipe = EnhancementRecipe(
            contrast = -0.04f, highlights = -0.16f, shadows = 0.14f, dehaze = 0.04f,
            saturation = -0.28f, vibrance = 0.04f, temperature = -0.03f, tint = -0.04f,
            clarity = 0.04f, sharpness = 0.08f, vignette = 0.08f, grain = 0.08f,
            splitShadowHue = 0.36f, splitShadowSat = 0.06f,
            curveShadows = 0.06f, curveHighlights = -0.06f
        )
    ),
    NOITE_PRATA(
        id = "noite_prata",
        label = "Noite Prata",
        subtitle = "Alto contraste noturno, quase P&B com nuvens prateadas",
        recipe = EnhancementRecipe(
            exposureEv = -0.12f, contrast = 0.26f, highlights = -0.28f, shadows = -0.16f,
            dehaze = 0.18f, clarity = 0.14f, saturation = -0.78f, vibrance = -0.08f,
            temperature = 0.02f, sharpness = 0.14f, vignette = 0.20f,
            splitHighlightHue = 0.10f, splitHighlightSat = 0.08f,
            curveShadows = -0.14f, curveHighlights = -0.10f
        )
    ),
    CREPUSCULO_CORAL(
        id = "crepusculo_coral",
        label = "Crepúsculo Coral",
        subtitle = "Sombras roxo-azuladas e realces coral/magenta",
        recipe = EnhancementRecipe(
            contrast = 0.16f, highlights = -0.22f, shadows = 0.04f, dehaze = 0.14f,
            clarity = 0.08f, saturation = 0.08f, vibrance = 0.20f, temperature = 0.10f,
            tint = 0.10f, sharpness = 0.14f, vignette = 0.16f,
            splitShadowHue = 0.72f, splitShadowSat = 0.18f,
            splitHighlightHue = 0.04f, splitHighlightSat = 0.22f,
            curveShadows = -0.08f
        )
    ),
    MIRANTE_FILME(
        id = "mirante_filme",
        label = "Mirante Filme",
        subtitle = "Outdoor matte, sombras quentes e céu azul pastel",
        recipe = EnhancementRecipe(
            exposureEv = 0.04f, contrast = 0.02f, highlights = -0.18f, shadows = 0.16f,
            saturation = -0.12f, vibrance = 0.08f, temperature = 0.02f, tint = 0.02f,
            clarity = 0.02f, sharpness = 0.10f, vignette = 0.06f, grain = 0.08f,
            splitShadowHue = 0.05f, splitShadowSat = 0.08f,
            splitHighlightHue = 0.56f, splitHighlightSat = 0.08f,
            curveShadows = 0.08f, curveHighlights = -0.06f
        )
    ),
    CEU_DOURADO_AZUL(
        id = "ceu_dourado_azul",
        label = "Céu Dourado Azul",
        subtitle = "Céu azul cobalto, nuvens douradas e silhuetas marcadas",
        recipe = EnhancementRecipe(
            contrast = 0.16f, highlights = -0.16f, shadows = -0.12f, dehaze = 0.14f,
            clarity = 0.10f, saturation = 0.06f, vibrance = 0.22f, temperature = 0.03f,
            sharpness = 0.14f, vignette = 0.10f,
            splitShadowHue = 0.62f, splitShadowSat = 0.10f,
            splitHighlightHue = 0.09f, splitHighlightSat = 0.14f,
            curveShadows = -0.12f, curveHighlights = -0.04f
        )
    ),
    PRAIA_TURQUESA(
        id = "praia_turquesa",
        label = "Praia Turquesa",
        subtitle = "Tropical claro, céu turquesa, areia quente e alta claridade",
        recipe = EnhancementRecipe(
            exposureEv = 0.06f, contrast = 0.12f, highlights = -0.20f, shadows = 0.22f,
            dehaze = 0.16f, clarity = 0.16f, saturation = 0.10f, vibrance = 0.22f,
            temperature = 0.02f, tint = -0.04f, sharpness = 0.18f, vignette = 0.04f,
            splitShadowHue = 0.48f, splitShadowSat = 0.10f,
            splitHighlightHue = 0.08f, splitHighlightSat = 0.08f,
            curveShadows = 0.06f, curveHighlights = -0.04f
        )
    )
}

@Immutable
data class EnhancementRecipe(
    val exposureEv: Float = 0f,      // -1.0 .. +1.0 (mapped to gain)
    val contrast: Float = 0f,        // -0.5 .. +0.5
    val highlights: Float = 0f,      // -0.5 .. +0.5 (negative recovers bright sky)
    val shadows: Float = 0f,         // -0.5 .. +0.5 (positive lifts shadows)
    val saturation: Float = 0f,      // -1.0 .. +0.5 (-1 = B&W)
    val vibrance: Float = 0f,        // -0.5 .. +0.5 (protects skin tones)
    val temperature: Float = 0f,     // -0.5 (cool) .. +0.5 (warm)
    val tint: Float = 0f,            // -0.5 (green) .. +0.5 (magenta)
    val sharpness: Float = 0f,       // 0.0 .. +0.8
    val vignette: Float = 0f,        // 0.0 .. +0.6
    val grain: Float = 0f,           // 0.0 .. +0.5
    val dehaze: Float = 0f,          // 0.0 .. +0.8 (removes gray/mist)
    val clarity: Float = 0f,         // -0.5 .. +0.5 (local micro-contrast)
    val hueTarget: Float = 0f,       // -1.0 .. +1.0 hue selector (0=off/skin, 0.66=green, 0.22=sky blue)
    val hueSat: Float = 0f,          // -0.5 .. +0.5 selective saturation on hueTarget
    val hueLum: Float = 0f,          // -0.5 .. +0.5 selective luminance on hueTarget
    val noiseReduction: Float = 0f,  // 0.0 .. +0.7 edge-preserving noise cleanup (high ISO / night)
    val portraitFx: Int = 0,         // 0..16 portrait background blur strength (0 = off)
    val splitShadowHue: Float = 0.55f,    // split toning: shadow hue 0..1
    val splitShadowSat: Float = 0f,       // split toning: shadow strength -0.5..0.5
    val splitHighlightHue: Float = 0.09f, // split toning: highlight hue 0..1
    val splitHighlightSat: Float = 0f,    // split toning: highlight strength -0.5..0.5
    val curveShadows: Float = 0f,         // tone curve 5-point offsets -0.5..0.5
    val curveMids: Float = 0f,
    val curveHighlights: Float = 0f
)

@Immutable
data class StudioVariation(
    val id: String,
    val label: String,
    val subtitle: String,
    val recipe: EnhancementRecipe
)

@Immutable
data class TrackedFace(
    val id: Int,
    val bounds: android.graphics.RectF,
    val score: Int = 1
)

@Immutable
data class LiveAnalysis(
    val meanLuma: Float = 128f,            // 0..255
    val stdLuma: Float = 50f,              // contrast indicator
    val centerLuma: Float = 128f,          // center subject luminance
    val borderLuma: Float = 128f,          // edge / sky / background luminance
    val clippedHighlightsPct: Float = 0f,  // % pixels >= 246
    val crushedShadowsPct: Float = 0f,     // % pixels <= 14
    val avgR: Float = 128f,
    val avgG: Float = 128f,
    val avgB: Float = 128f,
    val warmthScore: Float = 0f,           // > 0 warm/yellow cast, < 0 cool/blue cast
    val centerWarmth: Float = 0f,          // warmth in the central subject area
    val upperWarmth: Float = 0f,           // warm sky / sunset signal in the upper third
    val lowerWarmth: Float = 0f,           // warm lower region (food / table)
    val saturationMean: Float = 0.25f,     // 0..1
    val upperBlueScore: Float = 0f,        // sky detection 0..1
    val sharpnessMetric: Float = 0.5f,     // 0..1 relative Laplacian energy
    val histogram: FloatArray = FloatArray(32),
    val balanceX: Float = 0.5f,            // 0..1 visual weight horizontal centroid
    val balanceY: Float = 0.5f,            // 0..1 visual weight vertical centroid
    val scene: SceneType = SceneType.BALANCED,
    val faceCount: Int = 0,
    val maskWidth: Int = 0,
    val maskHeight: Int = 0,
    val zebraMask: BooleanArray = BooleanArray(0),
    val peakingMask: BooleanArray = BooleanArray(0)
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is LiveAnalysis) return false
        return meanLuma == other.meanLuma &&
            stdLuma == other.stdLuma &&
            scene == other.scene &&
            faceCount == other.faceCount &&
            histogram.contentEquals(other.histogram) &&
            maskWidth == other.maskWidth &&
            maskHeight == other.maskHeight &&
            zebraMask.contentEquals(other.zebraMask) &&
            peakingMask.contentEquals(other.peakingMask)
    }

    override fun hashCode(): Int {
        var result = meanLuma.hashCode()
        result = 31 * result + scene.hashCode()
        result = 31 * result + histogram.contentHashCode()
        result = 31 * result + maskWidth
        result = 31 * result + maskHeight
        result = 31 * result + zebraMask.contentHashCode()
        result = 31 * result + peakingMask.contentHashCode()
        return result
    }
}

data class CoachingTip(
    val id: String,
    val headline: String,
    val detail: String,
    val actionLabel: String? = null,
    val suggestedEvOffset: Float? = null,
    val suggestedGrid: GridOverlayType? = null,
    val suggestedPreset: PhotoPreset? = null,
    val severity: TipSeverity = TipSeverity.GOOD
)

@Immutable
data class ManualSettings(
    val evIndex: Int = 0,
    val evMinIndex: Int = -6,
    val evMaxIndex: Int = 6,
    val evStep: Float = 1f / 3f,
    val iso: Int? = null,                   // null = Auto
    val isoMin: Int = 100,
    val isoMax: Int = 3200,
    val shutterSpeedNs: Long? = null,       // null = Auto
    val shutterMinNs: Long = 1_000_000L,    // 1/1000s
    val shutterMaxNs: Long = 250_000_000L,  // 1/4s
    val wbMode: WhiteBalanceMode = WhiteBalanceMode.AUTO,
    val kelvin: Int? = null,                // null = Auto; manual WB temperature
    val manualFocus: Float? = null,         // null = Auto; diopters (0 = infinity)
    val manualFocusMax: Float = 0f,         // max diopters exposed by the active lens
    val focusLocked: Boolean = false
)

@Immutable
data class PhotoEvaluation(
    val score: Int,                 // 0..100
    val verdict: String,
    val strengths: List<String>,
    val improvements: List<String>,
    val suggestedRecipe: EnhancementRecipe
)

data class ProTipItem(
    val id: String,
    val category: TipCategory,
    val title: String,
    val summary: String,
    val howTo: String,
    val redmiNote: String? = null,
    val tryMode: CameraMode? = null,
    val tryGrid: GridOverlayType? = null,
    val tryPreset: PhotoPreset? = null,
    val tryZoom: Float? = null
)

enum class TipCategory(val label: String) {
    ALL("Todas"),
    REDMI("Redmi Note 13 Pro"),
    LIGHT("Luz & Exposição"),
    PORTRAIT("Retratos & Poses"),
    COMPOSITION("Composição"),
    FOOD("Comida & Produto"),
    EDITING("Edição Natural")
}

@Immutable
data class CameraSettings(
    val gridOverlay: GridOverlayType = GridOverlayType.THIRDS,
    val showLevel: Boolean = true,
    val showHistogram: Boolean = false,
    val smartAutoEv: Boolean = true,
    val smartPostProcess: Boolean = true,
    val saveOriginalToo: Boolean = false,
    val coachingEnabled: Boolean = true,
    val aspectRatio: CaptureAspectRatio = CaptureAspectRatio.RATIO_4_3,
    val jpegQuality: Int = 95,
    val colorProfile: br.com.camera.app.processing.ColorProfile = br.com.camera.app.processing.ColorProfile.SRGB,
    val fipStyle: FipStyle = FipStyle.DEFAULT,
    val autoOpenStudio: Boolean = false,
    val hapticFeedback: Boolean = true,
    val shutterSound: Boolean = false,
    val mirrorFront: Boolean = true,
    val signatureStamp: Boolean = false,
    val voiceCoaching: Boolean = false,
    val autoLevelCapture: Boolean = false,
    val smartAutoCapture: Boolean = false,
    val portraitFx: Int = 10,
    val videoFps: Int = 30,
    val videoStabilization: VideoStabilizationMode = VideoStabilizationMode.OIS_EIS,
    val videoHevc: Boolean = false,
    val videoMuted: Boolean = false,
    val torchStrengthLevel: Int = 2,
    val agslPreview: Boolean = true,
    val hdrPlusEnabled: Boolean = false,
    val nightMultiFrameEnabled: Boolean = true,
    val rawDngEnabled: Boolean = false,
    val oneHandMode: Boolean = false,
    val showZebraStripes: Boolean = false,
    val showFocusPeaking: Boolean = false,
    val handFreeCapture: Boolean = false,
    val voiceCommands: Boolean = false,
    val saveLocationExif: Boolean = false,
    val faceTrackingEnabled: Boolean = true,
    val faceAutoFocus: Boolean = true
)

data class LensInfoItem(
    val id: String,
    val label: String,
    val isFront: Boolean,
    val focalLengthMm: Float,
    val aperture: Float,
    val maxJpegSize: Size,
    val supportsOis: Boolean,
    val supportsRaw: Boolean,
    val highResJpegSizes: List<Size> = emptyList(),
    val maximumResolutionJpegSizes: List<Size> = emptyList(),
    val rawSizes: List<Size> = emptyList(),
    val maximumResolutionRawSizes: List<Size> = emptyList(),
    val pixelArraySize: Size = Size(0, 0),
    val supportsUltraHighResolution: Boolean = false,
    val physicalCameraIds: List<String> = emptyList(),
    val minZoomRatio: Float = 1f,
    val diagnostic: String = ""
)

@Immutable
data class DeviceDiagnostics(
    val manufacturer: String = android.os.Build.MANUFACTURER,
    val model: String = android.os.Build.MODEL,
    val androidVersion: String = android.os.Build.VERSION.RELEASE,
    val hardwareLevel: String = "Desconhecido",
    val supportsRawDng: Boolean = false,
    val supportsOis: Boolean = false,
    val supportsManualSensor: Boolean = false,
    val supportsHdrExtension: Boolean = false,
    val supportsNightExtension: Boolean = false,
    val supportsBokehExtension: Boolean = false,
    val maxJpegResolution: String = "-",
    val resolutionDiagnostics: List<String> = emptyList(),
    val auxiliaryDiagnostics: String = "-",
    val wideDiagnostic: String = "-",
    val availableLenses: List<LensInfoItem> = emptyList(),
    val isRedmiNote13Pro: Boolean = false,
    val supportsHevc: Boolean = false,
    val supportedVideoFps: List<Int> = listOf(30),
    val supportedVideoCodecs: List<VideoCodec> = listOf(VideoCodec.H264)
)
