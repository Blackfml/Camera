package br.com.camera.app.processing

import br.com.camera.app.model.EnhancementRecipe
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.StringReader
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

data class XmpPresetParseResult(
    val name: String?,
    val recipe: EnhancementRecipe,
    val applied: List<String>,
    val ignored: List<String>,
    val warnings: List<String> = emptyList()
)

object XmpPresetParser {

    private val supported = setOf(
        "Exposure2012", "Contrast2012", "Highlights2012", "Shadows2012", "Saturation",
        "Vibrance", "Clarity2012", "Dehaze", "IncrementalTemperature", "Temperature",
        "IncrementalTint", "Tint", "GrainAmount", "PostCropVignetteAmount",
        "SplitToningShadowHue", "SplitToningShadowSaturation", "SplitToningHighlightHue",
        "SplitToningHighlightSaturation", "Sharpness", "LuminanceSmoothing", "NoiseReduction",
        "HueTarget", "HueSat", "HueLum", "PortraitFx", "CurveShadows", "CurveMids", "CurveHighlights"
    )

    private val supportedByLower = supported.associateBy { it.lowercase() }

    private val metadataNames = setOf(
        "presetsettings", "presetname", "version", "processversion", "whitebalance",
        "clustername", "uuid", "supportsamount", "supportscolor", "supportscolormonochrome",
        "supportscolorgray", "supportsmonochrome", "supportshighdynamicrange",
        "supportsnormaldynamicrange", "cameramodelrestriction", "alreadyapplied", "hascrop",
        "hassettings", "presettype", "copyright", "contactinfo", "authorsposition",
        "captionwriter", "credit", "source", "instructions", "title", "description", "rating",
        "creator", "creatorcity", "creatorcountry", "creatoraddress", "creatorpostalcode",
        "creatorregion", "creatorworkemail", "creatorworktelephone", "creatorworkurl", "rights",
        "marker", "format", "rawfilename", "cameraprofile", "tonecurvename", "tonecurvename2012",
        "tonecurvepv2012", "tonecurvepv2012red", "tonecurvepv2012green", "tonecurvepv2012blue",
        "converter", "metadatadate", "datecreated", "modifydate", "creatortool", "label",
        "colorlabels", "index", "cameraprofiledigest", "xmpmeta", "rdf", "description",
        "type", "value", "li", "seq", "bag", "alt"
    )

    fun parse(
        text: String,
        newParser: () -> XmlPullParser = { XmlPullParserFactory.newInstance().newPullParser() }
    ): XmpPresetParseResult {
        if (text.isBlank()) throw IllegalArgumentException("Arquivo XMP vazio")
        val head = text.take(8192).lowercase()
        if (head.contains("<!doctype") || head.contains("<!entity")) {
            throw IllegalArgumentException("XMP inválido: DTD não permitido")
        }
        val state = try {
            val parser = newParser()
            parser.setInput(StringReader(text))
            read(parser)
        } catch (e: IllegalArgumentException) {
            throw e
        } catch (e: Exception) {
            throw IllegalArgumentException("Arquivo XMP inválido", e)
        }
        if (state.values.isEmpty()) {
            throw IllegalArgumentException("Nenhum ajuste compatível encontrado no XMP")
        }
        val recipe = buildRecipe(state.values)
        return XmpPresetParseResult(
            name = state.name,
            recipe = recipe,
            applied = state.values.keys.toList(),
            ignored = state.ignored.toList(),
            warnings = state.warnings
        )
    }

    private data class State(
        var name: String? = null,
        val values: LinkedHashMap<String, Float> = LinkedHashMap(),
        val ignored: LinkedHashSet<String> = LinkedHashSet(),
        val warnings: ArrayList<String> = ArrayList()
    )

    private fun read(parser: XmlPullParser): State {
        val state = State()
        var textField: String? = null
        var textFieldRaw: String? = null
        val text = StringBuilder()
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    val rawTag = parser.name.orEmpty()
                    val local = rawTag.substringAfter(':')
                    val prefix = tagPrefix(parser, rawTag)
                    recordAttributes(parser, state)
                    if (local.lowercase() == "presetname") {
                        textFieldRaw = "PresetName"
                        textField = local
                        text.setLength(0)
                    } else if (local.lowercase() in supportedByLower) {
                        textFieldRaw = supportedByLower.getValue(local.lowercase())
                        textField = local
                        text.setLength(0)
                    } else {
                        textField = null
                        textFieldRaw = null
                        if (isIgnorableNamespace(prefix) && local.lowercase() !in metadataNames) {
                            state.ignored += local
                        }
                    }
                }
                XmlPullParser.TEXT -> {
                    if (textField != null) text.append(parser.text.orEmpty())
                }
                XmlPullParser.END_TAG -> {
                    val local = parser.name.orEmpty().substringAfter(':')
                    if (textField != null && local.equals(textField, ignoreCase = true)) {
                        val raw = text.toString().trim()
                        if (raw.isNotEmpty()) {
                            val rawField = textFieldRaw
                            if (rawField == "PresetName") {
                                state.name = raw
                            } else if (rawField != null) {
                                recordValue(state, rawField, raw)
                            }
                        }
                        textField = null
                        textFieldRaw = null
                        text.setLength(0)
                    }
                }
            }
            event = parser.next()
        }
        return state
    }

    private fun recordAttributes(parser: XmlPullParser, state: State) {
        for (i in 0 until parser.attributeCount) {
            val rawName = parser.getAttributeName(i).orEmpty()
            val local = rawName.substringAfter(':')
            val prefix = parser.getAttributePrefix(i).orEmpty().ifEmpty {
                rawName.substringBefore(':', "")
            }.ifEmpty {
                if (parser.getAttributeNamespace(i).orEmpty().contains("camera-raw", ignoreCase = true)) "crs" else ""
            }
            if (prefix.equals("xmlns", true) || prefix.equals("xml", true) || rawName == "xmlns") continue
            if (local.startsWith("xmlns", ignoreCase = true)) continue
            if (local.equals("PresetName", ignoreCase = true)) {
                parser.getAttributeValue(i)?.trim()?.takeIf { it.isNotEmpty() }?.let { state.name = it }
                continue
            }
            val canonical = supportedByLower[local.lowercase()]
            if (canonical != null) {
                recordValue(state, canonical, parser.getAttributeValue(i).orEmpty())
            } else if (isIgnorableNamespace(prefix) && local.lowercase() !in metadataNames) {
                state.ignored += local
            }
        }
    }

    private fun recordValue(state: State, canonical: String, raw: String) {
        val value = raw.trim().toFloatOrNull()
        if (value == null || !value.isFinite()) {
            state.warnings += "$canonical inválido: ${raw.take(24)}"
            state.ignored += canonical
            return
        }
        state.values[canonical] = value
    }

    private fun tagPrefix(parser: XmlPullParser, rawTag: String): String {
        return parser.prefix.orEmpty().ifEmpty { rawTag.substringBefore(':', "") }
    }

    private fun isIgnorableNamespace(prefix: String): Boolean {
        return prefix.equals("crs", ignoreCase = true) || prefix.equals("camera", ignoreCase = true) ||
            prefix.equals("xmp", ignoreCase = true) || prefix.equals("xmpMM", ignoreCase = true) ||
            prefix.equals("xmpRights", ignoreCase = true)
    }

    private fun buildRecipe(values: Map<String, Float>): EnhancementRecipe {
        val incTemp = values["IncrementalTemperature"]
        val temp = values["Temperature"]
        val temperature = when {
            incTemp != null && abs(incTemp) > 0.0001f -> incTemp / 200f
            temp != null && abs(temp) <= 100f -> temp / 200f
            temp != null -> (temp - 6500f) / 11000f
            incTemp != null -> incTemp / 200f
            else -> 0f
        }.coerceIn(-0.5f, 0.5f)

        val incTint = values["IncrementalTint"]
        val tint = when {
            incTint != null && abs(incTint) > 0.0001f -> incTint / 200f
            values["Tint"] != null -> values.getValue("Tint") / 200f
            incTint != null -> incTint / 200f
            else -> 0f
        }.coerceIn(-0.5f, 0.5f)

        return EnhancementRecipe(
            exposureEv = (values["Exposure2012"] ?: 0f).coerceIn(-1f, 1f),
            contrast = ((values["Contrast2012"] ?: 0f) / 100f).coerceIn(-0.5f, 0.5f),
            highlights = ((values["Highlights2012"] ?: 0f) / 100f).coerceIn(-0.5f, 0.5f),
            shadows = ((values["Shadows2012"] ?: 0f) / 100f).coerceIn(-0.5f, 0.5f),
            saturation = ((values["Saturation"] ?: 0f) / 100f).coerceIn(-1f, 0.5f),
            vibrance = ((values["Vibrance"] ?: 0f) / 100f).coerceIn(-0.5f, 0.5f),
            temperature = temperature,
            tint = tint,
            sharpness = ((values["Sharpness"] ?: 0f) / 100f).coerceIn(0f, 0.8f),
            vignette = (-(values["PostCropVignetteAmount"] ?: 0f) / 100f).coerceIn(0f, 0.6f),
            grain = ((values["GrainAmount"] ?: 0f) / 100f).coerceIn(0f, 0.5f),
            dehaze = ((values["Dehaze"] ?: 0f) / 100f).coerceIn(0f, 0.8f),
            clarity = ((values["Clarity2012"] ?: 0f) / 100f).coerceIn(-0.5f, 0.5f),
            splitShadowHue = normalizeHue(values["SplitToningShadowHue"]) ?: 0.55f,
            splitShadowSat = ((values["SplitToningShadowSaturation"] ?: 0f) / 100f).coerceIn(-0.5f, 0.5f),
            splitHighlightHue = normalizeHue(values["SplitToningHighlightHue"]) ?: 0.09f,
            splitHighlightSat = ((values["SplitToningHighlightSaturation"] ?: 0f) / 100f).coerceIn(-0.5f, 0.5f),
            noiseReduction = ((values["NoiseReduction"] ?: values["LuminanceSmoothing"] ?: 0f) / 100f)
                .coerceIn(0f, 0.7f),
            portraitFx = (values["PortraitFx"] ?: 0f).roundToInt().coerceIn(0, 16),
            hueTarget = (values["HueTarget"] ?: 0f).coerceIn(-1f, 1f),
            hueSat = (values["HueSat"] ?: 0f).coerceIn(-0.5f, 0.5f),
            hueLum = (values["HueLum"] ?: 0f).coerceIn(-0.5f, 0.5f),
            curveShadows = (values["CurveShadows"] ?: 0f).coerceIn(-0.5f, 0.5f),
            curveMids = (values["CurveMids"] ?: 0f).coerceIn(-0.5f, 0.5f),
            curveHighlights = (values["CurveHighlights"] ?: 0f).coerceIn(-0.5f, 0.5f)
        )
    }

    fun encode(name: String, recipe: EnhancementRecipe): String {
        val attrs = linkedMapOf(
            "crs:PresetName" to xmlEscape(name.trim().ifBlank { "Preset" }),
            "crs:Version" to "17.0",
            "crs:ProcessVersion" to "15.0",
            "crs:HasSettings" to "True",
            "crs:Exposure2012" to num(recipe.exposureEv),
            "crs:Contrast2012" to num(recipe.contrast * 100f),
            "crs:Highlights2012" to num(recipe.highlights * 100f),
            "crs:Shadows2012" to num(recipe.shadows * 100f),
            "crs:Saturation" to num(recipe.saturation * 100f),
            "crs:Vibrance" to num(recipe.vibrance * 100f),
            "crs:IncrementalTemperature" to num(recipe.temperature * 200f),
            "crs:IncrementalTint" to num(recipe.tint * 200f),
            "crs:Sharpness" to num(recipe.sharpness * 100f),
            "crs:LuminanceSmoothing" to num(recipe.noiseReduction * 100f),
            "crs:PostCropVignetteAmount" to num(-recipe.vignette * 100f),
            "crs:GrainAmount" to num(recipe.grain * 100f),
            "crs:Dehaze" to num(recipe.dehaze * 100f),
            "crs:Clarity2012" to num(recipe.clarity * 100f),
            "crs:SplitToningShadowHue" to num(recipe.splitShadowHue * 360f),
            "crs:SplitToningShadowSaturation" to num(recipe.splitShadowSat * 100f),
            "crs:SplitToningHighlightHue" to num(recipe.splitHighlightHue * 360f),
            "crs:SplitToningHighlightSaturation" to num(recipe.splitHighlightSat * 100f),
            "camera:HueTarget" to num(recipe.hueTarget),
            "camera:HueSat" to num(recipe.hueSat),
            "camera:HueLum" to num(recipe.hueLum),
            "camera:PortraitFx" to recipe.portraitFx.coerceIn(0, 16).toString(),
            "camera:CurveShadows" to num(recipe.curveShadows),
            "camera:CurveMids" to num(recipe.curveMids),
            "camera:CurveHighlights" to num(recipe.curveHighlights)
        )
        return buildString {
            append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
            append("<x:xmpmeta xmlns:x=\"adobe:ns:meta/\">\n")
            append("  <rdf:RDF xmlns:rdf=\"http://www.w3.org/1999/02/22-rdf-syntax-ns#\">\n")
            append("    <rdf:Description rdf:about=\"\"\n")
            append("      xmlns:crs=\"http://ns.adobe.com/camera-raw-settings/1.0/\"\n")
            append("      xmlns:camera=\"http://ns.camera.app/preset/1.0/\"")
            for ((key, value) in attrs) {
                append("\n      ").append(key).append("=\"").append(value).append("\"")
            }
            append("/>\n  </rdf:RDF>\n</x:xmpmeta>\n")
        }
    }

    private fun num(value: Float): String {
        if (!value.isFinite()) return "0"
        val formatted = String.format(Locale.US, "%.6f", value.toDouble())
        return formatted.trimEnd('0').trimEnd('.').let { if (it == "-0") "0" else it }
    }

    private fun xmlEscape(value: String): String = buildString(value.length) {
        for (ch in value) {
            when (ch) {
                '&' -> append("&amp;")
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                '"' -> append("&quot;")
                '\'' -> append("&apos;")
                else -> append(ch)
            }
        }
    }

    private fun normalizeHue(raw: Float?): Float? {
        if (raw == null) return null
        val wrapped = ((raw % 360f) + 360f) % 360f
        return (wrapped / 360f).coerceIn(0f, 1f)
    }
}
