package io.valefor.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FacebookParsersTest {

    private val videoHtml = """
    <html><head>
    <meta property="og:title" content="Cuenta de Prueba" />
    <meta property="og:description" content="Una publicación de prueba" />
    <meta property="og:image" content="https://scontent.fcdn.net/thumb.jpg" />
    </head><body><script type="application/json">
    {"representations":[
      {"codecs":"avc1.4d401f","height":480,"base_url":"https:\/\/video.fcdn.net\/v1.mp4?a=1&amp;b=2","mime_type":"video\/mp4","segments":[],"representation_id":"1","bandwidth":500000,"width":270},
      {"codecs":"avc1.4d401f","height":1280,"base_url":"https:\/\/video.fcdn.net\/v2.mp4?a=1&amp;b=2","mime_type":"video\/mp4","segments":[],"representation_id":"2","bandwidth":1500000,"width":720},
      {"codecs":"mp4a.40.2","base_url":"https:\/\/video.fcdn.net\/a1.m4a?a=1&amp;b=2","mime_type":"audio\/mp4","segments":[],"representation_id":"3","bandwidth":128000}
    ]}
    </script></body></html>
    """.trimIndent()

    /**
     * Como sirve Facebook la página real de un reel: sin meta og: (esa vista no las trae) y el JSON de las
     * representaciones dentro de un atributo, tal como lo serializa el propio navegador al leer outerHTML
     * (cada comilla del JSON sale escapada como `&quot;`, y el `&` de la URL como `&amp;`).
     */
    private val videoHtmlEscaped = """
    <html><body><div data-sjs="{&quot;representations&quot;:[
      {&quot;codecs&quot;:&quot;avc1.4d401f&quot;,&quot;height&quot;:480,&quot;base_url&quot;:&quot;https://video.fcdn.net/v1.mp4?a=1&amp;b=2&quot;,&quot;mime_type&quot;:&quot;video/mp4&quot;,&quot;segments&quot;:[],&quot;representation_id&quot;:&quot;1&quot;,&quot;bandwidth&quot;:500000,&quot;width&quot;:270},
      {&quot;codecs&quot;:&quot;avc1.4d401f&quot;,&quot;height&quot;:1280,&quot;base_url&quot;:&quot;https://video.fcdn.net/v2.mp4?a=1&amp;b=2&quot;,&quot;mime_type&quot;:&quot;video/mp4&quot;,&quot;segments&quot;:[],&quot;representation_id&quot;:&quot;2&quot;,&quot;bandwidth&quot;:1500000,&quot;width&quot;:720},
      {&quot;codecs&quot;:&quot;mp4a.40.2&quot;,&quot;base_url&quot;:&quot;https://video.fcdn.net/a1.m4a?a=1&amp;b=2&quot;,&quot;mime_type&quot;:&quot;audio/mp4&quot;,&quot;segments&quot;:[],&quot;representation_id&quot;:&quot;3&quot;,&quot;bandwidth&quot;:128000}
    ]}"></div></body></html>
    """.trimIndent()

    private val photoHtml = """
    <html><head>
    <meta property="og:title" content="Otra Cuenta" />
    <meta property="og:image" content="https://scontent.fcdn.net/foto.jpg" />
    </head><body></body></html>
    """.trimIndent()

    private val loginWallHtml = """
    <html><body><form><input name="email"><input name="pass"></form></body></html>
    """.trimIndent()

    /**
     * Como sirve Facebook "facebook.com/<id>" (el propio perfil): sin og:title ni og:image (esta vista no
     * es ni un vídeo ni una foto compartible), el nombre va en el &lt;title&gt; y la foto grande de la
     * cabecera es la única imagen con "t1.6435-9" en toda la página; las demás (amigos, anuncios, "t1.6435-1")
     * no llevan ese sufijo.
     */
    private val profileHtml = """
    <html><head><title>Nombre De Prueba</title></head><body>
    <img src="https://static.fcdn.net/icon.webp">
    <img src="https://scontent.fcdn.net/v/t1.6435-1/amigo_pequeno.jpg">
    <img src="https://scontent.fcdn.net/v/t1.6435-9/foto_grande_del_perfil.jpg?stp=dst-webp">
    <img src="https://scontent.fcdn.net/v/t39.30808-1/foto_de_un_post.jpg">
    </body></html>
    """.trimIndent()

    @Test
    fun `video - arma el manifiesto DASH y elige la mejor calidad`() {
        val post = FacebookParsers.parse(videoHtml, "https://www.facebook.com/reel/123456789/")
        assertEquals("123456789", post.shortcode)
        assertEquals("Cuenta de Prueba", post.owner)
        assertEquals("Facebook", post.source)
        assertEquals("Una publicación de prueba", post.caption)
        assertEquals(1, post.items.size)
        val item = post.items[0]
        assertTrue(item.isVideo)
        assertTrue(item.requiresDash)
        assertNotNull(item.dash)

        val pick = Dash.best(item.dash!!, 0)
        assertNotNull(pick)
        assertEquals(720, pick!!.video.width)
        assertEquals("https://video.fcdn.net/v2.mp4?a=1&b=2", pick.video.url)
        assertNotNull(pick.audio)
        assertEquals("https://video.fcdn.net/a1.m4a?a=1&b=2", pick.audio!!.url)
    }

    @Test
    fun `video real de Facebook - comillas y amp escapados como los sirve el navegador`() {
        val post = FacebookParsers.parse(videoHtmlEscaped, "https://www.facebook.com/reel/123456789/")
        assertEquals("Facebook", post.owner)
        assertNull(post.caption)
        val item = post.items[0]
        assertTrue(item.isVideo)
        val pick = Dash.best(item.dash!!, 0)
        assertNotNull(pick)
        assertEquals(720, pick!!.video.width)
        assertEquals("https://video.fcdn.net/v2.mp4?a=1&b=2", pick.video.url)
        assertNotNull(pick.audio)
    }

    @Test
    fun `foto - sin representaciones de vídeo usa la imagen de og-image`() {
        val post = FacebookParsers.parse(photoHtml, "https://www.facebook.com/photo/?fbid=987654321")
        assertEquals("987654321", post.shortcode)
        assertEquals("Otra Cuenta", post.owner)
        assertNull(post.caption)
        val item = post.items[0]
        assertTrue(!item.isVideo)
        assertEquals("https://scontent.fcdn.net/foto.jpg", item.url)
    }

    @Test(expected = FbException.NeedsLogin::class)
    fun `pagina de login - pide iniciar sesion`() {
        FacebookParsers.parse(loginWallHtml, "https://www.facebook.com/login/")
    }

    @Test(expected = FbException.NotFound::class)
    fun `sin video ni foto - no encontrado`() {
        FacebookParsers.parse("<html><body>nada por aquí</body></html>", "https://www.facebook.com/x/")
    }

    @Test
    fun `perfil propio - nombre del title y foto grande, no la de un amigo o un post`() {
        val (name, pic) = FacebookParsers.parseOwnProfile(profileHtml)
        assertEquals("Nombre De Prueba", name)
        assertEquals("https://scontent.fcdn.net/v/t1.6435-9/foto_grande_del_perfil.jpg?stp=dst-webp", pic)
    }
}
