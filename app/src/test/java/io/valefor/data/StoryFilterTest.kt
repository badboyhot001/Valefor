package io.valefor.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StoryFilterTest {
    private val tray = listOf(
        StoryReel("1", "ana_garcia", null, 300, false, 2, fullName = "Ana María García"),
        StoryReel("2", "carlos.dev", null, 200, false, 1, fullName = "Carlos Núñez"),
        StoryReel("3", "José Pérez", null, 100, true, 3),
    )

    @Test
    fun `consulta vacia devuelve toda la bandeja`() {
        assertEquals(tray, StoryFilter.filter(tray, ""))
        assertEquals(tray, StoryFilter.filter(tray, "   @  "))
    }

    @Test
    fun `busca por usuario con o sin arroba e ignorando mayusculas`() {
        assertEquals(listOf("carlos.dev"), StoryFilter.filter(tray, "@CARLOS").map { it.username })
        assertEquals(listOf("ana_garcia"), StoryFilter.filter(tray, "garcia").map { it.username })
    }

    @Test
    fun `busca por nombre real e ignora tildes`() {
        assertEquals(listOf("José Pérez"), StoryFilter.filter(tray, "jose perez").map { it.username })
        assertEquals(listOf("carlos.dev"), StoryFilter.filter(tray, "nunez").map { it.username })
        assertEquals(listOf("ana_garcia"), StoryFilter.filter(tray, "ana maria").map { it.username })
    }

    @Test
    fun `sin coincidencias devuelve lista vacia`() {
        assertTrue(StoryFilter.filter(tray, "inexistente").isEmpty())
    }
}
