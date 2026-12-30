package br.com.camera.app.processing

import br.com.camera.app.data.PresetJsonCodec
import br.com.camera.app.model.EnhancementRecipe
import br.com.camera.app.model.NamedRecipe
import br.com.camera.app.model.PresetType
import br.com.camera.app.model.SavedPreset
import br.com.camera.app.model.StudioLookPreset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.xmlpull.v1.XmlPullParserFactory

class StudioPresetFeaturesTest {

    @Test
    fun studioLooksAreUniqueAndSeeded() {
        val looks = StudioLookPreset.entries
        assertEquals(9, looks.size)
        assertEquals(9, looks.map { it.id }.toSet().size)
        assertEquals(9, looks.map { it.label }.toSet().size)
        val teal = looks.first { it.id == "estrada_teal" }
        assertTrue(teal.recipe.splitShadowSat > 0f)
        assertTrue(teal.recipe.splitHighlightSat > 0f)
        assertTrue(teal.recipe.splitShadowHue in 0f..1f)
        for (look in looks) {
            assertTrue(look.recipe.exposureEv.isFinite())
            assertTrue(look.recipe.grain.isFinite())
            assertTrue(look.recipe.portraitFx in 0..16)
            assertTrue(look.label.isNotBlank() && look.subtitle.isNotBlank())
        }
    }

    @Test
    fun splitToneVectorKeepsLumaAndTintsWithoutWashing() {
        for (hue in listOf(0f, 0.09f, 0.33f, 0.55f, 0.62f, 0.83f)) {
            val v = ToneMath.splitToneVector(hue)
            val luma = 0.299f * v[0] + 0.587f * v[1] + 0.114f * v[2]
            assertEquals("luma drift for hue $hue", 0f, luma, 0.0002f)
        }
        val dark = ToneMath.applySplitTone(20f, 20f, 20f, 0f, 0.2f, 0.09f, 0f)
        assertTrue("warm shadow should raise red", dark[0] > dark[2])
        val darkLuma = 0.299f * dark[0] + 0.587f * dark[1] + 0.114f * dark[2]
        assertEquals(20f, darkLuma, 0.05f)

        val bright = ToneMath.applySplitTone(220f, 220f, 220f, 0.55f, 0f, 0.09f, 0.2f)
        assertTrue("warm highlight should raise red", bright[0] > bright[2])
        val brightLuma = 0.299f * bright[0] + 0.587f * bright[1] + 0.114f * bright[2]
        assertEquals(220f, brightLuma, 0.05f)
    }

    @Test
    fun lutIntensityBlendsLinearlyAndClamps() {
        assertEquals(0.25f, CubeLutProcessor.blendChannel(0.25f, 0.75f, 0f), 0.0001f)
        assertEquals(0.50f, CubeLutProcessor.blendChannel(0.25f, 0.75f, 0.5f), 0.0001f)
        assertEquals(0.75f, CubeLutProcessor.blendChannel(0.25f, 0.75f, 1f), 0.0001f)
        assertEquals(0.25f, CubeLutProcessor.blendChannel(0.25f, 0.75f, -2f), 0.0001f)
        assertEquals(0.75f, CubeLutProcessor.blendChannel(0.25f, 0.75f, 3f), 0.0001f)
        assertEquals(1f, CubeLutProcessor.blendChannel(0.8f, 1.4f, 1f), 0.0001f)
        assertEquals(0f, CubeLutProcessor.blendChannel(0.2f, -0.4f, 1f), 0.0001f)
    }

    @Test
    fun backupJsonRoundTripsMoreThanSixRecipes() {
        val entries = (1..8).map { i ->
            NamedRecipe(
                name = "Preset $i",
                recipe = EnhancementRecipe(
                    exposureEv = (i - 4) * 0.1f,
                    contrast = 0.05f * i,
                    temperature = -0.02f * i,
                    tint = 0.01f * i,
                    grain = 0.01f * i,
                    splitShadowHue = 0.5f,
                    splitHighlightHue = 0.09f,
                    portraitFx = i
                )
            )
        }
        val decoded = PresetJsonCodec.decodeRecipeBackup(PresetJsonCodec.encodeRecipeBackup(entries))
        assertEquals(8, decoded.size)
        assertEquals(entries.map { it.name }, decoded.map { it.name })
        decoded.forEachIndexed { index, item ->
            val expected = entries[index].recipe
            assertEquals(expected.exposureEv, item.recipe.exposureEv, 1e-5f)
            assertEquals(expected.contrast, item.recipe.contrast, 1e-5f)
            assertEquals(expected.temperature, item.recipe.temperature, 1e-5f)
            assertEquals(expected.portraitFx, item.recipe.portraitFx)
        }
    }

    @Test
    fun portableAndLibraryJsonPreserveRecipeAndLutMetadata() {
        val recipe = EnhancementRecipe(contrast = 0.12f, shadows = 0.2f, grain = 0.08f)
        val recipePreset = SavedPreset(
            id = "p1", name = "Receita", type = PresetType.RECIPE, recipe = recipe, createdAt = 123L
        )
        val lutPreset = SavedPreset(
            id = "l1", name = "Minha LUT", type = PresetType.CUBE_LUT,
            filePath = "luts/l1.cube", lutTitle = "Teal", lutSize = 17, createdAt = 456L
        )
        val decodedLibrary = PresetJsonCodec.decodeLibrary(
            PresetJsonCodec.encodeLibrary(listOf(recipePreset, lutPreset))
        )
        assertEquals(2, decodedLibrary.size)
        assertEquals("p1", decodedLibrary[0].id)
        assertEquals(0.12f, decodedLibrary[0].recipe!!.contrast, 1e-5f)
        assertEquals(123L, decodedLibrary[0].createdAt)
        assertEquals("l1", decodedLibrary[1].id)
        assertEquals(PresetType.CUBE_LUT, decodedLibrary[1].type)
        assertEquals("luts/l1.cube", decodedLibrary[1].filePath)
        assertEquals(17, decodedLibrary[1].lutSize)

        val portableLut = PresetJsonCodec.decodePortablePresets(
            PresetJsonCodec.encodePresetExport(lutPreset, "TITLE \"Teal\"\nLUT_3D_SIZE 2\n")
        )
        assertEquals(1, portableLut.size)
        assertEquals(PresetType.CUBE_LUT, portableLut[0].type)
        assertNotNull(portableLut[0].cubeText)
        assertTrue(portableLut[0].cubeText!!.contains("LUT_3D_SIZE"))

        val portableRecipe = PresetJsonCodec.decodePortablePresets(
            PresetJsonCodec.encodePresetExport(recipePreset)
        )
        assertEquals(PresetType.RECIPE, portableRecipe[0].type)
        assertEquals(0.12f, portableRecipe[0].recipe!!.contrast, 1e-5f)
    }

    @Test
    fun portableBackupAndLibraryPreserveAttachedLut() {
        val recipe = EnhancementRecipe(contrast = 0.15f, shadows = 0.1f)
        val cube = "TITLE \"Teal\"\nLUT_3D_SIZE 2\n0 0 0\n1 0 0\n0 1 0\n1 1 0\n0 0 1\n1 0 1\n0 1 1\n1 1 1\n"
        val attached = SavedPreset(
            id = "p1",
            name = "Receita com LUT",
            type = PresetType.RECIPE,
            recipe = recipe,
            filePath = "/data/luts/p1.cube",
            lutTitle = "Teal",
            lutSize = 2,
            lutIntensity = 0.35f,
            createdAt = 10L
        )
        val lut = SavedPreset(
            id = "l1",
            name = "LUT pura",
            type = PresetType.CUBE_LUT,
            filePath = "/data/luts/l1.cube",
            lutTitle = "Teal",
            lutSize = 2,
            createdAt = 20L
        )
        val plain = SavedPreset(
            id = "p2",
            name = "Receita simples",
            type = PresetType.RECIPE,
            recipe = recipe,
            createdAt = 30L
        )

        val decodedLibrary = PresetJsonCodec.decodeLibrary(PresetJsonCodec.encodeLibrary(listOf(attached, lut, plain)))
        assertEquals(3, decodedLibrary.size)
        assertEquals("/data/luts/p1.cube", decodedLibrary[0].filePath)
        assertEquals("Teal", decodedLibrary[0].lutTitle)
        assertEquals(0.35f, decodedLibrary[0].lutIntensity, 0.0001f)
        assertTrue(decodedLibrary[0].hasAttachedLut)
        assertFalse(decodedLibrary[2].hasAttachedLut)

        val backup = PresetJsonCodec.encodePortableBackup(
            listOf(attached to cube, lut to cube, plain to null)
        )
        val decoded = PresetJsonCodec.decodePortablePresets(backup)
        assertEquals(3, decoded.size)
        assertEquals(PresetType.RECIPE, decoded[0].type)
        assertEquals(cube, decoded[0].cubeText)
        assertEquals("Teal", decoded[0].lutTitle)
        assertEquals(0.35f, decoded[0].lutIntensity, 0.0001f)
        assertEquals(PresetType.CUBE_LUT, decoded[1].type)
        assertEquals(cube, decoded[1].cubeText)
        assertEquals(PresetType.RECIPE, decoded[2].type)
        assertEquals(null, decoded[2].cubeText)
        assertEquals(1f, decoded[2].lutIntensity, 0.0001f)
    }

    @Test
    fun xmpEncodeRoundTripsFullRecipeAndEscapesName() {
        val recipe = EnhancementRecipe(
            exposureEv = 0.25f,
            contrast = -0.2f,
            highlights = 0.3f,
            shadows = -0.1f,
            saturation = 0.15f,
            vibrance = -0.2f,
            temperature = 0.1f,
            tint = -0.05f,
            sharpness = 0.3f,
            vignette = 0.2f,
            grain = 0.1f,
            dehaze = 0.2f,
            clarity = 0.1f,
            splitShadowHue = 0.55f,
            splitShadowSat = 0.2f,
            splitHighlightHue = 0.09f,
            splitHighlightSat = 0.15f,
            noiseReduction = 0.35f,
            portraitFx = 10,
            hueTarget = 0.2f,
            hueSat = -0.1f,
            hueLum = 0.15f,
            curveShadows = 0.1f,
            curveMids = -0.1f,
            curveHighlights = 0.2f
        )
        val name = "A&B <\"Teste\"> 'x'"
        val xml = XmpPresetParser.encode(name, recipe)
        val result = XmpPresetParser.parse(xml, ::newPullParser)
        assertEquals(name, result.name)
        assertTrue(result.ignored.isEmpty())
        assertTrue(result.warnings.isEmpty())
        assertEquals(recipe.exposureEv, result.recipe.exposureEv, 1e-4f)
        assertEquals(recipe.contrast, result.recipe.contrast, 1e-4f)
        assertEquals(recipe.highlights, result.recipe.highlights, 1e-4f)
        assertEquals(recipe.shadows, result.recipe.shadows, 1e-4f)
        assertEquals(recipe.saturation, result.recipe.saturation, 1e-4f)
        assertEquals(recipe.vibrance, result.recipe.vibrance, 1e-4f)
        assertEquals(recipe.temperature, result.recipe.temperature, 1e-4f)
        assertEquals(recipe.tint, result.recipe.tint, 1e-4f)
        assertEquals(recipe.sharpness, result.recipe.sharpness, 1e-4f)
        assertEquals(recipe.vignette, result.recipe.vignette, 1e-4f)
        assertEquals(recipe.grain, result.recipe.grain, 1e-4f)
        assertEquals(recipe.dehaze, result.recipe.dehaze, 1e-4f)
        assertEquals(recipe.clarity, result.recipe.clarity, 1e-4f)
        assertEquals(recipe.splitShadowHue, result.recipe.splitShadowHue, 1e-4f)
        assertEquals(recipe.splitShadowSat, result.recipe.splitShadowSat, 1e-4f)
        assertEquals(recipe.splitHighlightHue, result.recipe.splitHighlightHue, 1e-4f)
        assertEquals(recipe.splitHighlightSat, result.recipe.splitHighlightSat, 1e-4f)
        assertEquals(recipe.noiseReduction, result.recipe.noiseReduction, 1e-4f)
        assertEquals(recipe.portraitFx, result.recipe.portraitFx)
        assertEquals(recipe.hueTarget, result.recipe.hueTarget, 1e-4f)
        assertEquals(recipe.hueSat, result.recipe.hueSat, 1e-4f)
        assertEquals(recipe.hueLum, result.recipe.hueLum, 1e-4f)
        assertEquals(recipe.curveShadows, result.recipe.curveShadows, 1e-4f)
        assertEquals(recipe.curveMids, result.recipe.curveMids, 1e-4f)
        assertEquals(recipe.curveHighlights, result.recipe.curveHighlights, 1e-4f)
    }

    @Test
    fun xmpParserMapsAndClampsExtendedFields() {
        val xml = """
            <x:xmpmeta xmlns:x="adobe:ns:meta/">
              <rdf:RDF xmlns:rdf="http://www.w3.org/1999/02/22-rdf-syntax-ns#">
                <rdf:Description rdf:about=""
                  xmlns:crs="http://ns.adobe.com/camera-raw-settings/1.0/"
                  xmlns:camera="http://ns.camera.app/preset/1.0/"
                  crs:LuminanceSmoothing="120"
                  camera:PortraitFx="25"
                  camera:HueTarget="-3"
                  camera:HueSat="0.9"
                  camera:HueLum="-0.9"
                  camera:CurveShadows="0.9"
                  camera:CurveMids="-0.9"
                  camera:CurveHighlights="0.2"/>
              </rdf:RDF>
            </x:xmpmeta>
        """.trimIndent()
        val result = XmpPresetParser.parse(xml, ::newPullParser)
        assertEquals(0.7f, result.recipe.noiseReduction, 1e-4f)
        assertEquals(16, result.recipe.portraitFx)
        assertEquals(-1f, result.recipe.hueTarget, 1e-4f)
        assertEquals(0.5f, result.recipe.hueSat, 1e-4f)
        assertEquals(-0.5f, result.recipe.hueLum, 1e-4f)
        assertEquals(0.5f, result.recipe.curveShadows, 1e-4f)
        assertEquals(-0.5f, result.recipe.curveMids, 1e-4f)
        assertEquals(0.2f, result.recipe.curveHighlights, 1e-4f)
        assertFalse(result.ignored.contains("PortraitFx"))
        assertFalse(result.ignored.contains("HueTarget"))
    }

    @Test
    fun studioHistoryRestoresRecipeLutAndIntensity() {
        val history = StudioHistory(StudioEditSnapshot())
        assertFalse(history.canUndo)
        assertFalse(history.canRedo)
        val cube = "TITLE \"Teal\"\nLUT_3D_SIZE 2\n"
        val first = StudioEditSnapshot(
            recipe = EnhancementRecipe(contrast = 0.2f),
            lutCubeText = cube,
            lutName = "Teal",
            lutIntensity = 0.4f
        )
        history.push(first)
        history.push(first)
        assertEquals(2, history.size)
        val second = StudioEditSnapshot(recipe = EnhancementRecipe(shadows = 0.3f))
        history.push(second)
        assertEquals(3, history.size)
        assertTrue(history.canUndo)
        assertFalse(history.canRedo)

        val back = history.undo()
        assertNotNull(back)
        assertEquals(0.2f, back!!.recipe.contrast, 1e-4f)
        assertEquals(cube, back.lutCubeText)
        assertEquals("Teal", back.lutName)
        assertEquals(0.4f, back.lutIntensity, 1e-4f)
        assertNotNull(history.undo())
        org.junit.Assert.assertNull(history.undo())
        val forward = history.redo()
        assertEquals(first, forward)
        assertEquals(second, history.redo())
        org.junit.Assert.assertNull(history.redo())

        history.undo()
        val branch = StudioEditSnapshot(recipe = EnhancementRecipe(contrast = -0.1f))
        history.push(branch)
        assertEquals(3, history.size)
        assertFalse(history.canRedo)
        assertEquals(branch, history.current)
    }

    private fun newPullParser(): org.xmlpull.v1.XmlPullParser {
        val factory = XmlPullParserFactory.newInstance()
        factory.isNamespaceAware = true
        return factory.newPullParser()
    }

    @Test
    fun xmpAttributesAreMappedClampedAndReported() {
        val xml = """
            <x:xmpmeta xmlns:x="adobe:ns:meta/">
              <rdf:RDF xmlns:rdf="http://www.w3.org/1999/02/22-rdf-syntax-ns#">
                <rdf:Description rdf:about=""
                  xmlns:crs="http://ns.adobe.com/camera-raw-settings/1.0/"
                  crs:PresetName="Cinema Quente"
                  crs:Version="17.0"
                  crs:Exposure2012="2.5"
                  crs:Contrast2012="-80"
                  crs:Highlights2012="-40"
                  crs:Shadows2012="35"
                  crs:Saturation="-12"
                  crs:Vibrance="20"
                  crs:Clarity2012="15"
                  crs:Dehaze="25"
                  crs:IncrementalTemperature="30"
                  crs:IncrementalTint="-20"
                  crs:GrainAmount="100"
                  crs:PostCropVignetteAmount="-50"
                  crs:SplitToningShadowHue="210"
                  crs:SplitToningShadowSaturation="25"
                  crs:SplitToningHighlightHue="40"
                  crs:SplitToningHighlightSaturation="18"
                  crs:Sharpness="60"
                  crs:UnknownSlider="42"/>
              </rdf:RDF>
            </x:xmpmeta>
        """.trimIndent()

        val result = XmpPresetParser.parse(xml, ::newPullParser)
        assertEquals("Cinema Quente", result.name)
        assertEquals(1f, result.recipe.exposureEv, 0.0001f)
        assertEquals(-0.5f, result.recipe.contrast, 0.0001f)
        assertEquals(-0.4f, result.recipe.highlights, 0.0001f)
        assertEquals(0.35f, result.recipe.shadows, 0.0001f)
        assertEquals(-0.12f, result.recipe.saturation, 0.0001f)
        assertEquals(0.2f, result.recipe.vibrance, 0.0001f)
        assertEquals(0.15f, result.recipe.clarity, 0.0001f)
        assertEquals(0.25f, result.recipe.dehaze, 0.0001f)
        assertEquals(0.15f, result.recipe.temperature, 0.0001f)
        assertEquals(-0.1f, result.recipe.tint, 0.0001f)
        assertEquals(0.5f, result.recipe.grain, 0.0001f)
        assertEquals(0.5f, result.recipe.vignette, 0.0001f)
        assertEquals(210f / 360f, result.recipe.splitShadowHue, 0.0001f)
        assertEquals(0.25f, result.recipe.splitShadowSat, 0.0001f)
        assertEquals(40f / 360f, result.recipe.splitHighlightHue, 0.0001f)
        assertEquals(0.18f, result.recipe.splitHighlightSat, 0.0001f)
        assertEquals(0.6f, result.recipe.sharpness, 0.0001f)
        assertTrue(result.applied.contains("Exposure2012"))
        assertTrue(result.ignored.contains("UnknownSlider"))
        assertFalse(result.ignored.contains("Version"))
    }

    @Test
    fun xmpElementsAndKelvinTemperatureAreSupported() {
        val xml = """
            <rdf:RDF xmlns:rdf="http://www.w3.org/1999/02/22-rdf-syntax-ns#"
                     xmlns:crs="http://ns.adobe.com/camera-raw-settings/1.0/">
              <rdf:Description rdf:about="">
                <crs:PresetName>Elementos</crs:PresetName>
                <crs:Exposure2012>0.25</crs:Exposure2012>
                <crs:Temperature>7600</crs:Temperature>
                <crs:Tint>10</crs:Tint>
                <crs:Sharpness>1.5</crs:Sharpness>
                <crs:Dehaze>-0.5</crs:Dehaze>
              </rdf:Description>
            </rdf:RDF>
        """.trimIndent()
        val result = XmpPresetParser.parse(xml, ::newPullParser)
        assertEquals("Elementos", result.name)
        assertEquals(0.25f, result.recipe.exposureEv, 0.0001f)
        assertEquals(0.1f, result.recipe.temperature, 0.0001f)
        assertEquals(0.05f, result.recipe.tint, 0.0001f)
        assertEquals(0.015f, result.recipe.sharpness, 0.0001f)
        assertEquals(0f, result.recipe.dehaze, 0.0001f)
    }

    @Test
    fun xmpRejectsDtdAndEmptySupportedSettings() {
        try {
            XmpPresetParser.parse("<!DOCTYPE foo [<!ENTITY xxe 'x'>]><x:xmpmeta/>", ::newPullParser)
            fail("DTD should be rejected")
        } catch (expected: IllegalArgumentException) {
            assertTrue(expected.message.orEmpty().contains("DTD"))
        }
        try {
            XmpPresetParser.parse(
                "<x:xmpmeta xmlns:x=\"adobe:ns:meta/\"><rdf:RDF xmlns:rdf=\"http://www.w3.org/1999/02/22-rdf-syntax-ns#\"><rdf:Description xmlns:crs=\"http://ns.adobe.com/camera-raw-settings/1.0/\" crs:Version=\"17.0\"/></rdf:RDF></x:xmpmeta>",
                ::newPullParser
            )
            fail("Empty settings should be rejected")
        } catch (expected: IllegalArgumentException) {
            assertTrue(expected.message.orEmpty().contains("Nenhum ajuste"))
        }
    }
}
