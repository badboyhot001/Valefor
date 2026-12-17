package io.valefor.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PostCopyTest {

    @Test
    fun `formatea arroba del creador y descarta nombres genericos`() {
        assertEquals("@natgeo", PostCopy.creatorHandle("natgeo", "sesión"))
        assertEquals("@natgeo", PostCopy.creatorHandle(" @natgeo ", "X"))
        assertEquals("@Mi Página", PostCopy.creatorHandle("Mi Página", "Facebook"))
        assertNull(PostCopy.creatorHandle("instagram", "sesión"))
        assertNull(PostCopy.creatorHandle("Facebook", "Facebook"))
        assertNull(PostCopy.creatorHandle("x", "X"))
        assertNull(PostCopy.creatorHandle("Telegram", "Telegram"))
        assertNull(PostCopy.creatorHandle("   "))
    }

    @Test
    fun `copiar texto incluye arroba del creador sin duplicarla`() {
        assertEquals(
            "@creador\nHola mundo",
            PostCopy.textWithCreator("creador", "  Hola mundo  ", "sesión"),
        )
        assertEquals(
            "@CREADOR hola",
            PostCopy.textWithCreator("creador", "@CREADOR hola", "X"),
        )
        assertEquals(
            "@creador\n@creador2 hola",
            PostCopy.textWithCreator("creador", "@creador2 hola", "X"),
        )
        assertEquals(
            "Solo texto",
            PostCopy.textWithCreator("Facebook", "Solo texto", "Facebook"),
        )
        assertEquals(
            "@creador",
            PostCopy.textWithCreator("creador", null, "sesión"),
        )
        assertNull(PostCopy.textWithCreator("Facebook", "   ", "Facebook"))
    }
}
