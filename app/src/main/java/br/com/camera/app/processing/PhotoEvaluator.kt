package br.com.camera.app.processing

import android.graphics.Bitmap
import br.com.camera.app.model.PhotoEvaluation
import br.com.camera.app.model.PhotoPreset

/**
 * Evaluates a captured or imported photo like a photography mentor:
 * returns a 0..100 score, strengths, practical improvements, and a smart 1-tap recipe.
 */
object PhotoEvaluator {

    fun evaluate(
        bitmap: Bitmap,
        analysis: br.com.camera.app.model.LiveAnalysis = ImageEnhancer.analyzeBitmap(bitmap)
    ): PhotoEvaluation {
        var score = 78
        val strengths = mutableListOf<String>()
        val improvements = mutableListOf<String>()

        // Exposure check
        when {
            analysis.meanLuma in 92f..162f -> {
                score += 8
                strengths.add("Exposição bem equilibrada")
            }
            analysis.meanLuma < 68f -> {
                score -= 10
                improvements.add("Foto escura: abra sombras ou suba exposição (+0.3 EV)")
            }
            analysis.meanLuma > 188f -> {
                score -= 10
                improvements.add("Foto muito clara: baixe realces para recuperar textura")
            }
        }

        // Highlights check
        when {
            analysis.clippedHighlightsPct < 2.5f -> {
                score += 5
                strengths.add("Realces protegidos sem estouro")
            }
            analysis.clippedHighlightsPct > 10f -> {
                score -= 9
                improvements.add("Pontos brancos estourados (${analysis.clippedHighlightsPct.toInt()}% da foto)")
            }
        }

        // Contrast / dynamic range
        when {
            analysis.stdLuma in 44f..72f -> {
                score += 5
                strengths.add("Bom contraste e profundidade")
            }
            analysis.stdLuma < 30f -> {
                score -= 8
                improvements.add("Baixo contraste: limpe a lente ou suba contraste levemente")
            }
        }

        // Sharpness
        when {
            analysis.sharpnessMetric >= 0.42f -> {
                score += 4
                strengths.add("Boa nitidez de detalhes")
            }
            analysis.sharpnessMetric < 0.22f -> {
                score -= 8
                improvements.add("Nitidez baixa: toque para focar e segure firme ao clicar")
            }
        }

        // Color & warmth
        if (analysis.warmthScore > 0.22f) {
            improvements.add("Dominante amarelada: esfrie levemente a temperatura")
        } else if (analysis.warmthScore < -0.18f) {
            improvements.add("Tons frios/azulados: aqueça um pouco para pele natural")
        } else {
            strengths.add("Balanço de cores natural")
        }

        if (analysis.saturationMean < 0.16f) {
            improvements.add("Cores discretas: suba Vibrância (+15% a +25%)")
        } else if (analysis.saturationMean > 0.56f) {
            improvements.add("Cores muito fortes: recue um pouco a Saturação")
        }

        val finalScore = score.coerceIn(42, 99)
        val verdict = when {
            finalScore >= 90 -> "Foto excelente! Nível profissional."
            finalScore >= 80 -> "Ótima foto! Pequenos ajustes deixam incrível."
            finalScore >= 68 -> "Boa base! Use 'Auto Melhorar' para dar vida."
            else -> "Vale o ajuste rápido abaixo para salvar a foto."
        }

        val suggested = ImageEnhancer.buildSmartRecipe(
            preset = PhotoPreset.AUTO_AI,
            analysis = analysis,
            enableSmartSceneTuning = true
        )

        if (strengths.isEmpty()) strengths.add("Boa ideia e enquadramento inicial")
        if (improvements.isEmpty()) improvements.add("Se quiser estilo, teste os perfis Retrato ou Filme 35mm")

        return PhotoEvaluation(
            score = finalScore,
            verdict = verdict,
            strengths = strengths.take(3),
            improvements = improvements.take(3),
            suggestedRecipe = suggested
        )
    }
}
