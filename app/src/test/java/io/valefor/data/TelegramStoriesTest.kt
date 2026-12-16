package io.valefor.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TelegramStoriesTest {

    @Test
    fun `safeOwner limpia caracteres prohibidos y usa Telegram si viene vacio`() {
        assertEquals("Telegram", TgRules.safeOwner("   "))
        assertEquals("Canal Oficial", TgRules.safeOwner("Canal / Oficial: \n"))
    }

    @Test
    fun `fileName genera nombres estables por medio y extension correcta`() {
        val v1 = TgRules.fileName("Juan Perez", "blob:https://web.telegram.org/abc", isVideo = true, rawMime = "video/mp4")
        val v2 = TgRules.fileName("Juan Perez", "blob:https://web.telegram.org/abc", isVideo = true, rawMime = "video/mp4")
        val v3 = TgRules.fileName("Juan Perez", "blob:https://web.telegram.org/xyz", isVideo = true, rawMime = "video/mp4")
        assertEquals(v1, v2)
        assertNotEquals(v1, v3)
        assertTrue(v1.startsWith("Juan Perez_estado_"))
        assertTrue(v1.endsWith(".mp4"))

        val img = TgRules.fileName("Ana", "blob:1", isVideo = false, rawMime = "image/webp; charset=binary")
        assertTrue(img.endsWith(".webp"))
        assertEquals("image/jpeg", TgRules.mimeFor(isVideo = false, rawMime = null))
    }
}
