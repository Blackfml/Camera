package br.com.camera.app.data

import br.com.camera.app.model.EnhancementRecipe
import br.com.camera.app.model.NamedRecipe
import br.com.camera.app.model.PortablePreset
import br.com.camera.app.model.PresetType
import br.com.camera.app.model.SavedPreset

object PresetJsonCodec {

    fun recipeToMap(r: EnhancementRecipe): Map<String, Any> = linkedMapOf(
        "exposureEv" to r.exposureEv.toDouble(),
        "contrast" to r.contrast.toDouble(),
        "highlights" to r.highlights.toDouble(),
        "shadows" to r.shadows.toDouble(),
        "saturation" to r.saturation.toDouble(),
        "vibrance" to r.vibrance.toDouble(),
        "temperature" to r.temperature.toDouble(),
        "tint" to r.tint.toDouble(),
        "sharpness" to r.sharpness.toDouble(),
        "vignette" to r.vignette.toDouble(),
        "grain" to r.grain.toDouble(),
        "dehaze" to r.dehaze.toDouble(),
        "clarity" to r.clarity.toDouble(),
        "hueTarget" to r.hueTarget.toDouble(),
        "hueSat" to r.hueSat.toDouble(),
        "hueLum" to r.hueLum.toDouble(),
        "noiseReduction" to r.noiseReduction.toDouble(),
        "portraitFx" to r.portraitFx,
        "splitShadowHue" to r.splitShadowHue.toDouble(),
        "splitShadowSat" to r.splitShadowSat.toDouble(),
        "splitHighlightHue" to r.splitHighlightHue.toDouble(),
        "splitHighlightSat" to r.splitHighlightSat.toDouble(),
        "curveShadows" to r.curveShadows.toDouble(),
        "curveMids" to r.curveMids.toDouble(),
        "curveHighlights" to r.curveHighlights.toDouble()
    )

    fun recipeFromMap(o: Map<String, Any?>): EnhancementRecipe {
        val r = EnhancementRecipe(
            exposureEv = number(o, "exposureEv", 0f),
            contrast = number(o, "contrast", 0f),
            highlights = number(o, "highlights", 0f),
            shadows = number(o, "shadows", 0f),
            saturation = number(o, "saturation", 0f),
            vibrance = number(o, "vibrance", 0f),
            temperature = number(o, "temperature", 0f),
            tint = number(o, "tint", 0f),
            sharpness = number(o, "sharpness", 0f),
            vignette = number(o, "vignette", 0f),
            grain = number(o, "grain", 0f),
            dehaze = number(o, "dehaze", 0f),
            clarity = number(o, "clarity", 0f),
            hueTarget = number(o, "hueTarget", 0f),
            hueSat = number(o, "hueSat", 0f),
            hueLum = number(o, "hueLum", 0f),
            noiseReduction = number(o, "noiseReduction", 0f),
            portraitFx = number(o, "portraitFx", 0f).toInt().coerceIn(0, 16),
            splitShadowHue = number(o, "splitShadowHue", 0.55f),
            splitShadowSat = number(o, "splitShadowSat", 0f),
            splitHighlightHue = number(o, "splitHighlightHue", 0.09f),
            splitHighlightSat = number(o, "splitHighlightSat", 0f),
            curveShadows = number(o, "curveShadows", 0f),
            curveMids = number(o, "curveMids", 0f),
            curveHighlights = number(o, "curveHighlights", 0f)
        )
        return r
    }

    fun recipeToJson(r: EnhancementRecipe): String = MiniJson.write(recipeToMap(r))

    fun decodeRecipe(text: String): EnhancementRecipe {
        val root = MiniJson.parse(text)
        val obj = root as? Map<*, *> ?: throw IllegalArgumentException("Receita JSON inválida")
        return recipeFromMap(stringKeyMap(obj))
    }

    fun encodeRecipeBackup(entries: List<NamedRecipe>): String {
        val arr = entries.map { entry ->
            linkedMapOf<String, Any>(
                "name" to entry.name,
                "recipe" to recipeToMap(entry.recipe)
            )
        }
        return MiniJson.write(arr)
    }

    fun decodeRecipeBackup(text: String): List<NamedRecipe> {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return emptyList()
        if (!trimmed.startsWith("[") && !trimmed.startsWith("{")) {
            return decodeLegacy(trimmed)
        }
        val root = MiniJson.parse(trimmed)
        val items: List<*> = when (root) {
            is List<*> -> root
            is Map<*, *> -> {
                val presets = root["presets"]
                if (presets is List<*>) presets else listOf(root)
            }
            else -> throw IllegalArgumentException("Backup JSON inválido")
        }
        val result = ArrayList<NamedRecipe>()
        for (item in items) {
            val obj = item as? Map<*, *> ?: continue
            val recipeObj = obj["recipe"] as? Map<*, *> ?: if (isRecipeMap(obj)) obj else null
            if (recipeObj == null) continue
            val name = (obj["name"] as? String)?.trim().orEmpty().ifBlank { "Receita importada" }
            val recipe = runCatching { recipeFromMap(stringKeyMap(recipeObj)) }.getOrNull() ?: continue
            result += NamedRecipe(name, recipe)
        }
        if (result.isEmpty()) throw IllegalArgumentException("Nenhuma receita válida encontrada no JSON")
        return result
    }

    fun encodePresetExport(preset: SavedPreset, cubeText: String? = null): String =
        MiniJson.write(portablePresetMap(preset, cubeText))

    fun encodePortableBackup(entries: List<Pair<SavedPreset, String?>>): String =
        MiniJson.write(entries.map { (preset, cube) -> portablePresetMap(preset, cube) })

    private fun portablePresetMap(preset: SavedPreset, cubeText: String?): Map<String, Any> {
        val obj = linkedMapOf<String, Any>(
            "name" to preset.name,
            "type" to preset.type.name
        )
        when (preset.type) {
            PresetType.RECIPE -> {
                preset.recipe?.let { obj["recipe"] = recipeToMap(it) }
                if (!cubeText.isNullOrBlank()) {
                    obj["cube"] = cubeText
                    preset.lutTitle?.let { obj["lutTitle"] = it }
                    obj["lutIntensity"] = preset.lutIntensity.coerceIn(0f, 1f).toDouble()
                }
            }
            PresetType.CUBE_LUT -> {
                preset.lutTitle?.let { obj["lutTitle"] = it }
                cubeText?.let { obj["cube"] = it }
            }
        }
        return obj
    }

    fun decodePortablePresets(text: String): List<PortablePreset> {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) throw IllegalArgumentException("Arquivo JSON vazio")
        if (!trimmed.startsWith("[") && !trimmed.startsWith("{")) {
            return decodeLegacy(trimmed).map {
                PortablePreset(name = it.name, type = PresetType.RECIPE, recipe = it.recipe)
            }
        }
        val root = MiniJson.parse(trimmed)
        val items: List<*> = when (root) {
            is List<*> -> root
            is Map<*, *> -> {
                val presets = root["presets"]
                if (presets is List<*>) presets else listOf(root)
            }
            else -> throw IllegalArgumentException("JSON de preset inválido")
        }
        val result = ArrayList<PortablePreset>()
        for (item in items) {
            val obj = item as? Map<*, *> ?: continue
            val name = (obj["name"] as? String)?.trim().orEmpty().ifBlank { "Preset importado" }
            val typeName = (obj["type"] as? String)?.trim()?.uppercase()
            val type = when (typeName) {
                "CUBE_LUT", "LUT" -> PresetType.CUBE_LUT
                else -> PresetType.RECIPE
            }
            if (type == PresetType.CUBE_LUT) {
                val cube = obj["cube"] as? String ?: obj["cubeText"] as? String
                if (!cube.isNullOrBlank()) {
                    result += PortablePreset(
                        name = name,
                        type = PresetType.CUBE_LUT,
                        cubeText = cube,
                        lutTitle = (obj["lutTitle"] as? String)?.trim()?.ifBlank { null }
                    )
                }
                continue
            }
            val recipeObj = obj["recipe"] as? Map<*, *> ?: if (isRecipeMap(obj)) obj else null
            if (recipeObj != null) {
                val cube = (obj["cube"] as? String ?: obj["cubeText"] as? String)?.takeIf { it.isNotBlank() }
                val lutIntensity = ((obj["lutIntensity"] as? Number)?.toFloat() ?: 1f).coerceIn(0f, 1f)
                result += PortablePreset(
                    name = name,
                    type = PresetType.RECIPE,
                    recipe = recipeFromMap(stringKeyMap(recipeObj)),
                    cubeText = cube,
                    lutTitle = (obj["lutTitle"] as? String)?.trim()?.ifBlank { null },
                    lutIntensity = lutIntensity
                )
            }
        }
        if (result.isEmpty()) throw IllegalArgumentException("Nenhum preset válido encontrado no JSON")
        return result
    }

    fun encodeLibrary(presets: List<SavedPreset>): String {
        val arr = presets.map { p ->
            val obj = linkedMapOf<String, Any>(
                "id" to p.id,
                "name" to p.name,
                "type" to p.type.name,
                "createdAt" to p.createdAt
            )
            when (p.type) {
                PresetType.RECIPE -> {
                    p.recipe?.let { obj["recipe"] = recipeToMap(it) }
                    if (!p.filePath.isNullOrBlank()) {
                        obj["filePath"] = p.filePath
                        p.lutTitle?.let { obj["lutTitle"] = it }
                        p.lutSize?.let { obj["lutSize"] = it }
                        obj["lutIntensity"] = p.lutIntensity.coerceIn(0f, 1f).toDouble()
                    }
                }
                PresetType.CUBE_LUT -> {
                    p.filePath?.let { obj["filePath"] = it }
                    p.lutTitle?.let { obj["lutTitle"] = it }
                    p.lutSize?.let { obj["lutSize"] = it }
                }
            }
            obj
        }
        return MiniJson.write(linkedMapOf("version" to 1, "presets" to arr))
    }

    fun decodeLibrary(text: String): List<SavedPreset> {
        if (text.isBlank()) return emptyList()
        val root = MiniJson.parse(text) as? Map<*, *> ?: throw IllegalArgumentException("Biblioteca de presets inválida")
        val items = root["presets"] as? List<*> ?: throw IllegalArgumentException("Biblioteca de presets inválida")
        val result = ArrayList<SavedPreset>()
        for (item in items) {
            val obj = item as? Map<*, *> ?: continue
            val id = (obj["id"] as? String)?.trim().orEmpty()
            if (id.isBlank()) continue
            val name = (obj["name"] as? String)?.trim().orEmpty()
            if (name.isBlank()) continue
            val type = when ((obj["type"] as? String)?.uppercase()) {
                "CUBE_LUT" -> PresetType.CUBE_LUT
                "RECIPE" -> PresetType.RECIPE
                else -> continue
            }
            val createdAt = (obj["createdAt"] as? Number)?.toLong() ?: 0L
            if (type == PresetType.RECIPE) {
                val recipeObj = obj["recipe"] as? Map<*, *> ?: continue
                val recipe = recipeFromMap(stringKeyMap(recipeObj))
                val attachedPath = (obj["filePath"] as? String)?.trim()?.ifBlank { null }
                result += SavedPreset(
                    id = id,
                    name = name,
                    type = type,
                    recipe = recipe,
                    filePath = attachedPath,
                    lutTitle = (obj["lutTitle"] as? String)?.trim()?.ifBlank { null },
                    lutSize = (obj["lutSize"] as? Number)?.toInt(),
                    lutIntensity = ((obj["lutIntensity"] as? Number)?.toFloat() ?: 1f).coerceIn(0f, 1f),
                    createdAt = createdAt
                )
            } else {
                val filePath = (obj["filePath"] as? String)?.trim().orEmpty()
                if (filePath.isBlank()) continue
                result += SavedPreset(
                    id = id,
                    name = name,
                    type = type,
                    filePath = filePath,
                    lutTitle = (obj["lutTitle"] as? String)?.trim()?.ifBlank { null },
                    lutSize = (obj["lutSize"] as? Number)?.toInt(),
                    createdAt = createdAt
                )
            }
        }
        return result
    }

    private val recipeKeys = setOf(
        "exposureEv", "contrast", "highlights", "shadows", "saturation", "vibrance",
        "temperature", "tint", "sharpness", "vignette", "grain", "dehaze", "clarity",
        "hueTarget", "hueSat", "hueLum", "noiseReduction", "portraitFx", "splitShadowHue",
        "splitShadowSat", "splitHighlightHue", "splitHighlightSat", "curveShadows",
        "curveMids", "curveHighlights"
    )

    private fun isRecipeMap(obj: Map<*, *>): Boolean = obj.keys.any { it is String && it in recipeKeys }

    private fun stringKeyMap(obj: Map<*, *>): Map<String, Any?> {
        val out = LinkedHashMap<String, Any?>(obj.size)
        for ((k, v) in obj) if (k is String) out[k] = v
        return out
    }

    private fun number(o: Map<*, *>, key: String, default: Float): Float {
        val v = o[key] as? Number ?: return default
        val f = v.toFloat()
        return if (f.isFinite()) f else default
    }

    private fun decodeLegacy(text: String): List<NamedRecipe> {
        val result = ArrayList<NamedRecipe>()
        for (raw in text.split("||")) {
            val idx = raw.indexOf("::")
            if (idx <= 0) continue
            val name = raw.substring(0, idx).trim()
            val parts = raw.substring(idx + 2).trim().split(",").mapNotNull { it.trim().toFloatOrNull() }
            if (name.isEmpty() || parts.size < 16 || parts.any { !it.isFinite() }) continue
            result += NamedRecipe(
                name = name,
                recipe = EnhancementRecipe(
                    exposureEv = parts[0], contrast = parts[1], highlights = parts[2],
                    shadows = parts[3], saturation = parts[4], vibrance = parts[5],
                    temperature = parts[6], tint = parts[7], sharpness = parts[8],
                    vignette = parts[9], grain = parts[10], dehaze = parts[11],
                    clarity = parts[12], hueTarget = parts[13], hueSat = parts[14],
                    hueLum = parts[15], noiseReduction = parts.getOrNull(16) ?: 0f,
                    portraitFx = parts.getOrNull(17)?.toInt()?.coerceIn(0, 16) ?: 0
                )
            )
        }
        return result
    }
}

internal object MiniJson {

    fun parse(text: String): Any? = Parser(text).parse()

    fun write(value: Any?): String = buildString { writeValue(this, value, 0) }

    private fun Number.clean(): Number = when (this) {
        is Float -> {
            if (!isFinite()) throw IllegalArgumentException("Número JSON inválido")
            if (this == 0f) 0.0 else toDouble()
        }
        is Double -> {
            if (!isFinite()) throw IllegalArgumentException("Número JSON inválido")
            if (this == 0.0) 0.0 else this
        }
        else -> this
    }

    private fun writeValue(sb: StringBuilder, value: Any?, depth: Int) {
        if (depth > 64) throw IllegalArgumentException("JSON muito aninhado")
        when (value) {
            null -> sb.append("null")
            is Boolean -> sb.append(if (value) "true" else "false")
            is Number -> sb.append(value.clean().toString())
            is String -> writeString(sb, value)
            is Map<*, *> -> {
                sb.append('{')
                var first = true
                for ((k, v) in value) {
                    if (k !is String) throw IllegalArgumentException("Chave JSON deve ser texto")
                    if (!first) sb.append(',')
                    first = false
                    writeString(sb, k)
                    sb.append(':')
                    writeValue(sb, v, depth + 1)
                }
                sb.append('}')
            }
            is Iterable<*> -> {
                sb.append('[')
                var first = true
                for (v in value) {
                    if (!first) sb.append(',')
                    first = false
                    writeValue(sb, v, depth + 1)
                }
                sb.append(']')
            }
            else -> throw IllegalArgumentException("Tipo não suportado em JSON: ${value::class.java.simpleName}")
        }
    }

    private fun writeString(sb: StringBuilder, s: String) {
        sb.append('"')
        for (c in s) {
            when (c) {
                '"' -> sb.append("\\\"")
                '\\' -> sb.append("\\\\")
                '\b' -> sb.append("\\b")
                '\u000C' -> sb.append("\\f")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                else -> {
                    if (c.code < 0x20) sb.append("\\u").append(c.code.toString(16).padStart(4, '0'))
                    else sb.append(c)
                }
            }
        }
        sb.append('"')
    }

    private class Parser(private val s: String) {
        private var i = 0

        fun parse(): Any? {
            skipWs()
            val value = parseValue(0)
            skipWs()
            if (i != s.length) fail("caractere inesperado na posição $i")
            return value
        }

        private fun parseValue(depth: Int): Any? {
            if (depth > 64) fail("JSON muito aninhado")
            skipWs()
            if (i >= s.length) fail("fim inesperado")
            return when (val c = s[i]) {
                '{' -> parseObject(depth + 1)
                '[' -> parseArray(depth + 1)
                '"' -> parseString()
                't' -> { expectWord("true"); true }
                'f' -> { expectWord("false"); false }
                'n' -> { expectWord("null"); null }
                '-', in '0'..'9' -> parseNumber()
                else -> fail("caractere '$c' inválido na posição $i")
            }
        }

        private fun parseObject(depth: Int): Map<String, Any?> {
            i++
            val out = LinkedHashMap<String, Any?>()
            skipWs()
            if (peek() == '}') { i++; return out }
            while (true) {
                skipWs()
                if (peek() != '"') fail("esperava chave string na posição $i")
                val key = parseString()
                skipWs()
                if (peek() != ':') fail("esperava ':' na posição $i")
                i++
                out[key] = parseValue(depth)
                skipWs()
                when (peek()) {
                    ',' -> { i++; continue }
                    '}' -> { i++; return out }
                    else -> fail("esperava ',' ou '}' na posição $i")
                }
            }
        }

        private fun parseArray(depth: Int): List<Any?> {
            i++
            val out = ArrayList<Any?>()
            skipWs()
            if (peek() == ']') { i++; return out }
            while (true) {
                out += parseValue(depth)
                skipWs()
                when (peek()) {
                    ',' -> { i++; continue }
                    ']' -> { i++; return out }
                    else -> fail("esperava ',' ou ']' na posição $i")
                }
            }
        }

        private fun parseString(): String {
            i++
            val sb = StringBuilder()
            while (i < s.length) {
                val c = s[i++]
                when (c) {
                    '"' -> return sb.toString()
                    '\\' -> {
                        if (i >= s.length) fail("escape incompleto")
                        when (val e = s[i++]) {
                            '"' -> sb.append('"')
                            '\\' -> sb.append('\\')
                            '/' -> sb.append('/')
                            'b' -> sb.append('\b')
                            'f' -> sb.append('\u000C')
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'u' -> {
                                if (i + 4 > s.length) fail("unicode incompleto")
                                val hex = s.substring(i, i + 4)
                                val code = hex.toIntOrNull(16) ?: fail("unicode inválido")
                                sb.append(code.toChar())
                                i += 4
                            }
                            else -> fail("escape inválido '\\$e'")
                        }
                    }
                    else -> {
                        if (c.code < 0x20) fail("controle inválido em string")
                        sb.append(c)
                    }
                }
            }
            fail("string sem fechamento")
        }

        private fun parseNumber(): Number {
            val start = i
            if (s[i] == '-') i++
            if (i >= s.length) fail("número inválido")
            if (s[i] == '0') {
                i++
            } else if (s[i] in '1'..'9') {
                while (i < s.length && s[i].isDigit()) i++
            } else {
                fail("número inválido na posição $start")
            }
            if (i < s.length && s[i] == '.') {
                i++
                if (i >= s.length || !s[i].isDigit()) fail("decimal inválido")
                while (i < s.length && s[i].isDigit()) i++
            }
            if (i < s.length && (s[i] == 'e' || s[i] == 'E')) {
                i++
                if (i < s.length && (s[i] == '+' || s[i] == '-')) i++
                if (i >= s.length || !s[i].isDigit()) fail("expoente inválido")
                while (i < s.length && s[i].isDigit()) i++
            }
            val token = s.substring(start, i)
            val d = token.toDoubleOrNull() ?: fail("número inválido '$token'")
            if (!d.isFinite()) fail("número fora do intervalo")
            return if (token.contains('.') || token.contains('e', true)) d else (token.toLongOrNull() ?: d)
        }

        private fun expectWord(word: String) {
            if (i + word.length > s.length) fail("fim inesperado")
            if (!s.regionMatches(i, word, 0, word.length)) fail("literal inválido na posição $i")
            i += word.length
        }

        private fun peek(): Char = if (i < s.length) s[i] else '\u0000'

        private fun skipWs() {
            while (i < s.length && (s[i] == ' ' || s[i] == '\t' || s[i] == '\n' || s[i] == '\r')) i++
        }

        private fun fail(msg: String): Nothing = throw IllegalArgumentException("JSON inválido: $msg")
    }
}
