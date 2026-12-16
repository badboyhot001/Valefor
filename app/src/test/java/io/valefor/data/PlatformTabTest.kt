package io.valefor.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlatformTabTest {
    @Test
    fun fromKeyResolvesAllAndFallsBackToInstagram() {
        assertEquals(PlatformTab.Instagram, PlatformTab.fromKey("ig"))
        assertEquals(PlatformTab.Facebook, PlatformTab.fromKey("fb"))
        assertEquals(PlatformTab.X, PlatformTab.fromKey("x"))
        assertEquals(PlatformTab.WhatsApp, PlatformTab.fromKey("wa"))
        assertEquals(PlatformTab.Telegram, PlatformTab.fromKey("tg"))
        assertEquals(PlatformTab.Instagram, PlatformTab.fromKey(null))
        assertEquals(PlatformTab.Instagram, PlatformTab.fromKey("desconocida"))
    }

    @Test
    fun forLinkDetectsInstagramFacebookAndX() {
        assertEquals(PlatformTab.Instagram, PlatformTab.forLink("https://www.instagram.com/p/ABC123/"))
        assertEquals(PlatformTab.Instagram, PlatformTab.forLink("Mira esto https://instagram.com/reel/XYZ/"))
        assertEquals(PlatformTab.Instagram, PlatformTab.forLink("@usuario_ig"))
        assertEquals(PlatformTab.Facebook, PlatformTab.forLink("https://www.facebook.com/share/p/1FffJSZQpE/"))
        assertEquals(PlatformTab.Facebook, PlatformTab.forLink("https://fb.watch/abc123/"))
        assertEquals(PlatformTab.X, PlatformTab.forLink("https://x.com/user/status/123456789"))
        assertEquals(PlatformTab.X, PlatformTab.forLink("https://twitter.com/user/status/123456789"))
        assertNull(PlatformTab.forLink(""))
        assertNull(PlatformTab.forLink("https://example.com/otro"))
    }

    @Test
    fun forPostMapsSourceToPlatform() {
        fun post(source: String) = IgPost(
            shortcode = "abc",
            owner = "autor",
            ownerPic = null,
            caption = null,
            takenAt = 0L,
            items = emptyList(),
            source = source,
        )
        assertEquals(PlatformTab.Instagram, PlatformTab.forPost(post("sesión")))
        assertEquals(PlatformTab.Instagram, PlatformTab.forPost(post("perfil")))
        assertEquals(PlatformTab.Facebook, PlatformTab.forPost(post("Facebook")))
        assertEquals(PlatformTab.X, PlatformTab.forPost(post("X")))
    }

    @Test
    fun forHistoryFiltersCurrentAndLegacyEntries() {
        fun entry(owner: String, code: String, source: String?) = HistoryEntry(
            uri = "content://media/1",
            name = "f.jpg",
            mime = "image/jpeg",
            owner = owner,
            shortcode = code,
            isVideo = false,
            time = 1000L,
            source = source,
        )
        assertEquals(PlatformTab.Instagram, PlatformTab.forHistory(entry("juan", "ABC", "sesión")))
        assertEquals(PlatformTab.Instagram, PlatformTab.forHistory(entry("juan", "ABC", null)))
        assertEquals(PlatformTab.Facebook, PlatformTab.forHistory(entry("Juan Pérez", "fb1", "Facebook")))
        assertEquals(PlatformTab.X, PlatformTab.forHistory(entry("elonmusk", "123", "X")))
        assertEquals(PlatformTab.WhatsApp, PlatformTab.forHistory(entry("WhatsApp", "wa:1", "WhatsApp")))
        assertEquals(PlatformTab.WhatsApp, PlatformTab.forHistory(entry("WhatsApp", "wa:1", null)))
        assertEquals(PlatformTab.WhatsApp, PlatformTab.forHistory(entry("WhatsApp Business", "abc", null)))
        assertEquals(PlatformTab.Telegram, PlatformTab.forHistory(entry("Ana", "tg:1", "Telegram")))
        assertEquals(PlatformTab.Telegram, PlatformTab.forHistory(entry("Ana", "tg:1", null)))
    }
}
