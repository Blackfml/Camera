package br.com.camera.app.data

import br.com.camera.app.model.EnhancementRecipe
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsStorePureLogicTest {
    @Test fun uniqueFavoriteNameKeepsBaseWhenFree() {
        assertEquals("Receita", uniqueFavoriteName("Receita", emptyList()))
        assertEquals("Receita", uniqueFavoriteName("Receita", listOf("Outra")))
    }

    @Test fun uniqueFavoriteNameAddsStableSuffix() {
        assertEquals("Receita (2)", uniqueFavoriteName("Receita", listOf("Receita")))
        assertEquals("Receita (3)", uniqueFavoriteName("Receita", listOf("Receita", "Receita (2)")))
        assertEquals("Receita (2)", uniqueFavoriteName("Receita", listOf("Receita", "Receita (3)")))
    }

    @Test fun parseValidJsonBackup() {
        val recipe = EnhancementRecipe(
            exposureEv = 0.5f,
            contrast = -0.2f,
            saturation = 0.3f,
            portraitFx = 4
        )
        val json = serializeFavorites(listOf(FavoriteEntry("Minha receita", recipe)))
        val parsed = parseFavoritesBackup(json)
        assertTrue(parsed is FavoritesBackupParse.Valid)
        val entry = (parsed as FavoritesBackupParse.Valid).entries.single()
        assertEquals("Minha receita", entry.name)
        assertEquals(0.5f, entry.recipe.exposureEv, 0.0001f)
        assertEquals(-0.2f, entry.recipe.contrast, 0.0001f)
        assertEquals(0.3f, entry.recipe.saturation, 0.0001f)
        assertEquals(4, entry.recipe.portraitFx)
    }

    @Test fun parseValidEmptyJsonArray() {
        val parsed = parseFavoritesBackup("[]")
        assertTrue(parsed is FavoritesBackupParse.Valid)
        assertTrue((parsed as FavoritesBackupParse.Valid).entries.isEmpty())
    }

    @Test fun parseRejectsInvalidBackups() {
        assertTrue(parseFavoritesBackup("") is FavoritesBackupParse.Invalid)
        assertTrue(parseFavoritesBackup("   ") is FavoritesBackupParse.Invalid)
        assertTrue(parseFavoritesBackup("[{\"name\":\"A\",\"recipe\":") is FavoritesBackupParse.Invalid)
        assertTrue(parseFavoritesBackup("[{\"name\":\"A\"}]") is FavoritesBackupParse.Invalid)
        assertTrue(parseFavoritesBackup("[{\"name\":\"\",\"recipe\":{}}]") is FavoritesBackupParse.Invalid)
        assertTrue(parseFavoritesBackup("[1,2,3]") is FavoritesBackupParse.Invalid)
        assertTrue(parseFavoritesBackup("texto qualquer") is FavoritesBackupParse.Invalid)
    }

    @Test fun parseLegacyBackup() {
        val recipe = "0.25,0.1,0.0,0.0,0.0,0.0,0.0,0.0,0.0,0.0,0.0,0.0,0.0,0.0,0.0,0.0,0.0,2.0"
        val parsed = parseFavoritesBackup("Antiga::$recipe")
        assertTrue(parsed is FavoritesBackupParse.Valid)
        val entry = (parsed as FavoritesBackupParse.Valid).entries.single()
        assertEquals("Antiga", entry.name)
        assertEquals(0.25f, entry.recipe.exposureEv, 0.0001f)
        assertEquals(2, entry.recipe.portraitFx)
    }
}
