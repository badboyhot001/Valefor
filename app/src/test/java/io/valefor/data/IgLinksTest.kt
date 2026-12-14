package io.valefor.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigInteger
import java.util.Base64

class IgLinksTest {

    @Test
    fun `reconoce posts, reels y tv`() {
        assertEquals(IgLinks.Link.Post("C1a2B3c4D5e"), IgLinks.parse("https://www.instagram.com/p/C1a2B3c4D5e/?igsh=abc"))
        assertEquals(IgLinks.Link.Post("DAbc_12-xyZ"), IgLinks.parse("https://instagram.com/reel/DAbc_12-xyZ/"))
        assertEquals(IgLinks.Link.Post("DAbc12xyZ00"), IgLinks.parse("https://www.instagram.com/reels/DAbc12xyZ00"))
        assertEquals(IgLinks.Link.Post("Bxyz123abcd"), IgLinks.parse("https://www.instagram.com/tv/Bxyz123abcd/"))
        // Formato nuevo con el usuario delante
        assertEquals(IgLinks.Link.Post("C9zzzzzzzzz"), IgLinks.parse("https://www.instagram.com/natgeo/p/C9zzzzzzzzz/"))
        assertEquals(IgLinks.Link.Post("C9yyyyyyyyy"), IgLinks.parse("https://www.instagram.com/natgeo/reel/C9yyyyyyyyy/"))
    }

    @Test
    fun `distingue enlaces de compartir e historias`() {
        assertTrue(IgLinks.parse("https://www.instagram.com/share/reel/BAabc123/") is IgLinks.Link.Share)
        assertEquals(
            IgLinks.Link.Story("usuario.uno", "3456789012345678901"),
            IgLinks.parse("https://www.instagram.com/stories/usuario.uno/3456789012345678901/?igsh=abc"),
        )
        assertEquals(IgLinks.Link.Story("usuario_dos", null), IgLinks.parse("https://www.instagram.com/stories/usuario_dos/"))
        assertEquals(IgLinks.Link.Profile("usuario"), IgLinks.parse("https://www.instagram.com/usuario/"))
        assertEquals(IgLinks.Link.Profile("otro.user"), IgLinks.parse("https://instagram.com/otro.user?igsh=abc"))
        assertEquals(IgLinks.Link.Unknown, IgLinks.parse("https://www.instagram.com/explore/"))
        assertEquals(IgLinks.Link.Unknown, IgLinks.parse("https://www.instagram.com/usuario/tagged/"))
    }

    @Test
    fun `destacadas y arroba`() {
        assertEquals(IgLinks.Link.Highlight("17900000000000001"), IgLinks.parse("https://www.instagram.com/stories/highlights/17900000000000001/"))
        val code = Base64.getUrlEncoder().withoutPadding().encodeToString("highlight:17900000000000002".toByteArray())
        assertEquals(IgLinks.Link.Highlight("17900000000000002"), IgLinks.parse("https://www.instagram.com/s/$code?story_media_id=1"))
        assertEquals(IgLinks.Link.Profile("alguien.x"), IgLinks.parse("@alguien.x"))
        assertEquals(IgLinks.Link.Profile("alguien"), IgLinks.parse("  @alguien "))
        assertEquals(IgLinks.Link.Unknown, IgLinks.parse("@con espacios"))
    }

    @Test
    fun `extrae el enlace de un texto compartido`() {
        val text = "Mira este reel de @alguien https://www.instagram.com/reel/DAbc12xyZ00/?igsh=MTc4 ¡buenísimo!"
        assertEquals("https://www.instagram.com/reel/DAbc12xyZ00/?igsh=MTc4", IgLinks.findUrl(text))
        assertEquals(null, IgLinks.findUrl("sin enlaces aquí"))
    }

    @Test
    fun `convierte shortcode a id`() {
        assertEquals(BigInteger.ZERO, IgLinks.shortcodeToPk("A"))
        assertEquals(BigInteger.ONE, IgLinks.shortcodeToPk("B"))
        assertEquals(BigInteger.valueOf(64), IgLinks.shortcodeToPk("BA"))
        assertEquals(BigInteger.valueOf(63), IgLinks.shortcodeToPk("_"))
        // Los códigos de cuentas privadas son más largos: solo cuentan los 11 primeros.
        assertEquals(IgLinks.shortcodeToPk("CuXfY9Nr_dA"), IgLinks.shortcodeToPk("CuXfY9Nr_dAxxxxxxxxxxxxxxxx"))
        // 11 caracteres superan Long: BigInteger no se desborda.
        assertTrue(IgLinks.shortcodeToPk("___________") > BigInteger.valueOf(Long.MAX_VALUE))
    }
}
