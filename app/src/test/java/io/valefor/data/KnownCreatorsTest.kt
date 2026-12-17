package io.valefor.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class KnownCreatorsTest {

    @Test
    fun `recuerda y olvida busquedas manuales sin duplicados`() {
        var list = StorySuggestions.rememberManual(emptyList(), "@cavalo_bodybuilder")
        list = StorySuggestions.rememberManual(list, "otra_cuenta")
        list = StorySuggestions.rememberManual(list, "CAVALO_BODYBUILDER")
        assertEquals(listOf("CAVALO_BODYBUILDER", "otra_cuenta"), list)

        val encoded = StorySuggestions.encodeManual(list)
        assertEquals(list, StorySuggestions.decodeManual(encoded))

        val afterForget = StorySuggestions.forgetManual(list, "cavalo_bodybuilder")
        assertEquals(listOf("otra_cuenta"), afterForget)
        assertNull(StorySuggestions.cleanUsername("con espacios"))
    }

    @Test
    fun `sugiere cuentas recordadas y excluye las ya visibles en bandeja`() {
        val manual = listOf("cavalo_bodybuilder", "manual_en_bandeja")
        val favorites = listOf(Favorite(username = "fav_gym", fullName = "Gimnasio Favorito"))
        val history = listOf("hist_atleta", "cavalo_bodybuilder")
        val seen = listOf(
            CreatorSuggestion("cavalo_oficial", "Cavalo Oficial"),
            CreatorSuggestion("visible_hoy", "Visible Hoy"),
        )

        // Sin consulta: solo las buscadas manualmente (con botón de olvidar).
        val recents = StorySuggestions.suggest(
            query = "",
            manual = manual,
            favorites = favorites,
            historyOwners = history,
            seenTray = seen,
            visibleInTray = setOf("manual_en_bandeja"),
        )
        assertEquals(listOf("cavalo_bodybuilder", "manual_en_bandeja"), recents.map { it.username })
        assertTrue(recents.all { it.removable })

        // Con consulta parcial "cav": sugiere manual primero y luego vistas antes, sin repetir visibles.
        val filtered = StorySuggestions.suggest(
            query = "cav",
            manual = manual,
            favorites = favorites,
            historyOwners = history,
            seenTray = seen,
            visibleInTray = setOf("visible_hoy"),
        )
        assertEquals(listOf("cavalo_bodybuilder", "cavalo_oficial"), filtered.map { it.username })
        assertTrue(filtered[0].removable)
        assertFalse(filtered[1].removable)

        // Si ya está visible en la bandeja activa, no se duplica como sugerencia.
        val hiddenWhenVisible = StorySuggestions.suggest(
            query = "visible",
            manual = manual,
            favorites = favorites,
            historyOwners = history,
            seenTray = seen,
            visibleInTray = setOf("visible_hoy"),
        )
        assertTrue(hiddenWhenVisible.isEmpty())
    }

    @Test
    fun `fusiona y serializa cuentas vistas en bandeja`() {
        val prev = listOf(CreatorSuggestion("vieja", "Vieja"))
        val tray = listOf(StoryReel("1", "nueva_uno", null, 100, false, 1, fullName = "Nueva Uno"))
        val merged = StorySuggestions.mergeSeen(prev, tray)
        assertEquals(listOf("nueva_uno", "vieja"), merged.map { it.username })
        assertEquals(merged, StorySuggestions.decodeSeen(StorySuggestions.encodeSeen(merged)))
    }
}
