package br.com.camera.app.camera

import br.com.camera.app.model.CameraMode
import br.com.camera.app.model.CoachingTip
import br.com.camera.app.model.GridOverlayType
import br.com.camera.app.model.LiveAnalysis
import br.com.camera.app.model.PhotoPreset
import br.com.camera.app.model.SceneType
import br.com.camera.app.model.TipSeverity
import kotlin.math.abs

/**
 * Fabiano Martins / Editaí-inspired real-time photography coach.
 * Turns live luminance, color balance, face count, and accelerometer data
 * into one clear, encouraging, actionable tip in Brazilian Portuguese.
 */
object SmartCoach {

    fun generateTip(
        analysis: LiveAnalysis,
        level: LevelState,
        mode: CameraMode,
        currentZoom: Float,
        currentPreset: PhotoPreset,
        currentGrid: GridOverlayType,
        smartAutoEvEnabled: Boolean
    ): CoachingTip {
        val absRoll = abs(level.rollDegrees)
        val presetsAllowed = mode != CameraMode.NORMAL && mode != CameraMode.FIP && mode != CameraMode.VIDEO

        // 1. Hand shake warning in low light
        if (analysis.scene == SceneType.LOW_LIGHT && !level.isSteady) {
            return CoachingTip(
                id = "steady_night",
                headline = "Firme a mão antes de clicar",
                detail = "Pouca luz exige mais tempo do obturador. Apoie os cotovelos no corpo — o OIS da lente principal ajuda, mas segurar firme evita borrões.",
                severity = TipSeverity.ADJUST
            )
        }

        // 2. Dirty lens / low contrast haze detection (requires 5 consecutive frames)
        if (analysis.scene == SceneType.HAZY_LENS && isDirtyLensConfirmed(5, analysis)) {
            return CoachingTip(
                id = "clean_lens",
                headline = "Lente pode estar com gordura",
                detail = "Notei baixo contraste e pouca nitidez. Passe uma camiseta de algodão limpa no vidro da câmera de 200MP — faz milagres!",
                severity = TipSeverity.ADJUST
            )
        }

        // 3. Backlight warning
        if (analysis.scene == SceneType.BACKLIGHT) {
            return CoachingTip(
                id = "backlight",
                headline = "Contra-luz! Toque no assunto",
                detail = "O fundo está muito mais claro que o centro. Gire um pouco para a luz bater de lado ou suba a exposição para iluminar quem você está fotografando.",
                actionLabel = "Subir +0.7 EV",
                suggestedEvOffset = 0.7f,
                severity = TipSeverity.ADJUST
            )
        }

        // 4. Blown highlights protection
        if (analysis.clippedHighlightsPct > 10f) {
            return CoachingTip(
                id = "highlights_clip",
                headline = if (smartAutoEvEnabled) "Luz forte — baixando EV p/ salvar céu" else "Céu estourando! Baixe a luz",
                detail = "Áreas totalmente brancas não voltam na edição. Um toque em -0.7 EV protege nuvens e rostos sem perder qualidade no Helio G99.",
                actionLabel = "Aplicar -0.7 EV",
                suggestedEvOffset = -0.7f,
                severity = TipSeverity.ADJUST
            )
        }

        // 5. Tilted horizon
        if (absRoll >= 3.2f && level.pitchDegrees > 25f) {
            val deg = String.format("%.0f°", absRoll)
            return CoachingTip(
                id = "horizon_tilt",
                headline = "Horizonte inclinado ($deg)",
                detail = "Alinhe o celular até a barra central ficar verde. Fotos retas instantaneamente parecem mais profissionais!",
                severity = TipSeverity.ADJUST
            )
        }

        // 6. Portrait coaching
        if (analysis.scene == SceneType.PORTRAIT || mode == CameraMode.PORTRAIT) {
            if (currentZoom < 1.6f) {
                return CoachingTip(
                    id = "portrait_zoom",
                    headline = "Experimente o zoom 2× para retratos",
                    detail = "Dê dois passos para trás e use 2× (recorte lossless do sensor de 200MP). O rosto fica mais proporcional e o fundo mais suave!",
                    actionLabel = if (presetsAllowed && currentPreset != PhotoPreset.PORTRAIT_WARM) "Modo Retrato" else null,
                    suggestedPreset = if (presetsAllowed && currentPreset != PhotoPreset.PORTRAIT_WARM) PhotoPreset.PORTRAIT_WARM else null,
                    suggestedGrid = if (currentGrid != GridOverlayType.PORTRAIT) GridOverlayType.PORTRAIT else null,
                    severity = TipSeverity.CREATIVE
                )
            }
            return CoachingTip(
                id = "portrait_ready",
                headline = "Retrato ótimo! Olhos na linha de cima",
                detail = "Peça para a pessoa girar os ombros levemente a 45° e deixar o queixo um pouquinho para frente. Quando o nível ficar verde, clique!",
                severity = TipSeverity.GOOD
            )
        }

        // 7. Night / Low light coaching
        if (analysis.scene == SceneType.LOW_LIGHT || mode == CameraMode.NIGHT) {
            if (currentZoom < 0.9f) {
                return CoachingTip(
                    id = "night_avoid_uw",
                    headline = "Prefira 1× à noite (tem OIS)",
                    detail = "A lente 0.6× do Redmi Note 13 Pro não tem estabilização óptica e gera mais ruído no escuro. Use 1× para fotos muito mais limpas.",
                    severity = TipSeverity.ADJUST
                )
            }
            return CoachingTip(
                id = "night_ready",
                headline = "Cena noturna: mantenha firme 1s",
                detail = "A abertura f/1.65 com Super Pixel está captando bastante luz. Toque no ponto mais brilhante se as luzes estiverem estourando.",
                actionLabel = if (presetsAllowed && currentPreset != PhotoPreset.CLEAN_NIGHT) "Perfil Noite" else null,
                suggestedPreset = if (presetsAllowed && currentPreset != PhotoPreset.CLEAN_NIGHT) PhotoPreset.CLEAN_NIGHT else null,
                severity = TipSeverity.CREATIVE
            )
        }

        // 8. Landscape / Sky
        if (analysis.scene == SceneType.LANDSCAPE) {
            return CoachingTip(
                id = "landscape_sky",
                headline = "Céu bonito! Alinhe na grade",
                detail = "Coloque o horizonte na linha inferior se o céu for o destaque, ou na superior se quiser mostrar mais o chão.",
                actionLabel = if (presetsAllowed && currentPreset != PhotoPreset.VIVID_LANDSCAPE) "Perfil Paisagem" else null,
                suggestedPreset = if (presetsAllowed && currentPreset != PhotoPreset.VIVID_LANDSCAPE) PhotoPreset.VIVID_LANDSCAPE else null,
                severity = TipSeverity.CREATIVE
            )
        }

        // 8b. Sunset / golden sky
        if (analysis.scene == SceneType.SUNSET) {
            return CoachingTip(
                id = "sunset_ready",
                headline = "Pôr do sol detectado! Proteja o céu",
                detail = "Toque no céu e deslize o EV para -0.3 ou -0.7 para manter o laranja sem estourar os realces.",
                actionLabel = if (presetsAllowed && currentPreset != PhotoPreset.VIVID_LANDSCAPE) "Perfil Paisagem" else null,
                suggestedPreset = if (presetsAllowed && currentPreset != PhotoPreset.VIVID_LANDSCAPE) PhotoPreset.VIVID_LANDSCAPE else null,
                severity = TipSeverity.CREATIVE
            )
        }

        // 8c. Document / text
        if (analysis.scene == SceneType.DOCUMENT) {
            return CoachingTip(
                id = "document_ready",
                headline = "Documento detectado: alinhe e evite sombra",
                detail = "Enquadre as quatro bordas na grade e toque para focar no texto. Use luz lateral suave para não refletir.",
                actionLabel = if (currentGrid != GridOverlayType.THIRDS) "Grade 3×3" else null,
                suggestedGrid = if (currentGrid != GridOverlayType.THIRDS) GridOverlayType.THIRDS else null,
                severity = TipSeverity.GOOD
            )
        }

        // 9. Warm / Food scene
        if (analysis.scene == SceneType.FOOD_HOT || analysis.scene == SceneType.FOOD_WARM) {
            return CoachingTip(
                id = "food_tip",
                headline = "Luz quente ótima p/ comida ou produto",
                detail = "Pratos altos brilham a 45°. Pizzas e mesas completas ficam incríveis de cima (90°) — use 2× para não fazer sombra!",
                actionLabel = if (presetsAllowed && currentPreset != PhotoPreset.FOOD_APPETITE) "Perfil Comida" else null,
                suggestedPreset = if (presetsAllowed && currentPreset != PhotoPreset.FOOD_APPETITE) PhotoPreset.FOOD_APPETITE else null,
                suggestedGrid = if (currentGrid != GridOverlayType.FLAT_LAY) GridOverlayType.FLAT_LAY else null,
                severity = TipSeverity.CREATIVE
            )
        }

        // 10. Excessively cool or warm color cast check
        if (analysis.warmthScore > 0.20f) {
            return CoachingTip(
                id = "warm_cast",
                headline = "Luz bem amarelada detectada",
                detail = "Lâmpadas amarelas deixam a pele alaranjada. Se quiser cores mais naturais, o Motor Inteligente vai equilibrar a temperatura na captura.",
                severity = TipSeverity.CREATIVE
            )
        }

        // 11. Balanced and steady — golden moment!
        return CoachingTip(
            id = "ready_pro",
            headline = "Luz equilibrada! Pronto para clicar",
            detail = "Exposição, contraste e estabilidade estão ótimos. Confirme se o fundo está limpo e aperte o obturador suavemente.",
            severity = TipSeverity.GOOD
        )
    }

    /** Contextual hints for the video mode before recording starts. */
    fun generateVideoTip(
        analysis: LiveAnalysis,
        currentZoom: Float,
        videoFps: Int
    ): CoachingTip {
        if (analysis.scene == SceneType.LOW_LIGHT && videoFps >= 60) {
            return CoachingTip(
                id = "video_lowlight_60",
                headline = "Pouca luz em 60fps",
                detail = "Use 1080p a 30fps para captar mais luz e reduzir o ruído do sensor.",
                severity = TipSeverity.ADJUST
            )
        }
        if (analysis.scene == SceneType.LOW_LIGHT && currentZoom > 2f) {
            return CoachingTip(
                id = "video_night_zoom",
                headline = "Evite zoom digital > 2× à noite",
                detail = "A partir de 2× o zoom digital perde nitidez no escuro. Aproxime-se ou volte para 1×.",
                severity = TipSeverity.ADJUST
            )
        }
        if ((analysis.scene == SceneType.LOW_LIGHT || analysis.scene == SceneType.BACKLIGHT) && analysis.stdLuma > 40f) {
            return CoachingTip(
                id = "video_smooth_pan",
                headline = "Movimentos bem suaves",
                detail = "Grave panorâmicas lentas, com os cotovelos apoiados, para evitar trepidação e efeito gelatina.",
                severity = TipSeverity.CREATIVE
            )
        }
        return CoachingTip(
            id = "video_ready",
            headline = "Vídeo pronto para gravar",
            detail = "Toque para iniciar. Use a barra de zoom suave e mantenha o foco no assunto.",
            severity = TipSeverity.GOOD
        )
    }

    private var hazyStreak = 0
    private var lastHazeFrameMs = 0L

    /** Only confirms a dirty lens after 5 consecutive low-contrast + low-edge frames. */
    fun isDirtyLensConfirmed(required: Int = 5, analysis: LiveAnalysis, nowMs: Long = System.currentTimeMillis()): Boolean {
        if (nowMs - lastHazeFrameMs > 1500L) hazyStreak = 0
        lastHazeFrameMs = nowMs
        val suspect = analysis.stdLuma < 26f && analysis.sharpnessMetric < 0.22f &&
            analysis.meanLuma in 75f..210f && analysis.clippedHighlightsPct < 8f
        hazyStreak = if (suspect) hazyStreak + 1 else 0
        return hazyStreak >= required
    }

    /** Smooths Auto EV targets by alpha 0.28 with a small deadband to avoid flicker. */
    fun smoothAutoEv(target: Float, current: Float, alpha: Float = 0.28f, deadband: Float = 0.06f): Float {
        val delta = target - current
        if (abs(delta) < deadband) return current
        return current + delta * alpha
    }

    /**
     * Calculates smart EV compensation offset (in stops) for Auto IA mode.
     */
    fun computeAutoEvStops(analysis: LiveAnalysis): Float {
        return when {
            analysis.clippedHighlightsPct > 14f -> -0.7f
            analysis.clippedHighlightsPct > 7f -> -0.4f
            analysis.scene == SceneType.BACKLIGHT -> 0.5f
            analysis.meanLuma < 52f && analysis.clippedHighlightsPct < 1.5f -> 0.4f
            analysis.meanLuma > 188f -> -0.5f
            else -> 0f
        }
    }
}
