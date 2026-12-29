package br.com.camera.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ProTipsLibraryTest {
    @Test fun allTipIdsAreUniqueAndNonBlank() {
        val ids = ProTipsLibrary.allTips.map { it.id }
        assertTrue(ids.all { it.isNotBlank() })
        assertEquals(ids.size, ids.toSet().size)
    }
}
